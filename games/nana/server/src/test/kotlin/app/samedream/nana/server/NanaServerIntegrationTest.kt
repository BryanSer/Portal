package app.samedream.nana.server

import app.samedream.nana.core.model.*
import app.samedream.nana.protocol.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientCN
import io.ktor.client.plugins.websocket.WebSockets as ClientWS
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import kotlinx.serialization.encodeToString
import kotlin.test.*

class NanaServerIntegrationTest {

    @Test
    fun twoPlayersCreateJoinStartAndPreserveZeroLeakPrivacy() = testApplication {
        application { nanaModule() }
        val client = createClient {
            install(ClientCN) { json(NanaJson.codec) }
            install(ClientWS)
        }

        val createRes = client.post("/api/rooms") {
            contentType(ContentType.Application.Json)
            setBody(CreateRoomRequest(nickname = "阿七", mode = GameMode.CLASSIC_NANA))
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val host = createRes.body<RoomJoinResponse>()

        val joinRes = client.post("/api/rooms/${host.roomCode}/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinRoomRequest(nickname = "小茶"))
        }
        assertEquals(HttpStatusCode.OK, joinRes.status)
        val guest = joinRes.body<RoomJoinResponse>()

        // 1. Guest connects and marks ready
        client.webSocket("/ws/room/${host.roomCode}?token=${guest.sessionToken}") {
            val lobbySnap = NanaJson.codec.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText())
            assertTrue(lobbySnap is ServerPacket.Snapshot)
            assertEquals(2, lobbySnap.view.players.size)

            send(Frame.Text(NanaJson.codec.encodeToString<ClientPacket>(ClientPacket.SetReady(true))))
            val readySnap = NanaJson.codec.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText())
            assertTrue(readySnap is ServerPacket.Snapshot)
            assertTrue(readySnap.view.players.first { it.playerId == guest.playerId }.isReady)
        }

        // 2. Host connects, starts match, verifies zero-leak privacy & 2P deal layout
        client.webSocket("/ws/room/${host.roomCode}?token=${host.sessionToken}") {
            val lobbySnap = NanaJson.codec.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText())
            assertTrue(lobbySnap is ServerPacket.Snapshot)

            send(Frame.Text(NanaJson.codec.encodeToString<ClientPacket>(ClientPacket.StartGame)))
            val started = NanaJson.codec.decodeFromString<ServerPacket>((incoming.receive() as Frame.Text).readText()) as ServerPacket.Snapshot
            assertEquals(GamePhase.PLAYING, started.view.phase)
            assertEquals(10, started.view.maxCardValue)
            assertEquals(10, started.view.centerSlots.size)
            assertEquals(10, started.view.players.first { it.playerId == host.playerId }.visibleHand?.size)
            // Zero-leak: guest's hand and unrevealed center cards MUST be hidden from host!
            assertNull(started.view.players.first { it.playerId == guest.playerId }.visibleHand)
            assertTrue(started.view.centerSlots.all { it.revealedCard == null })
        }

        // 3. Verify global stats counters (PV, online+solo matches, agent visits)
        val pvRes = client.post("/api/stats/pv") { header("X-Nana-Client", "web") }
        assertEquals(HttpStatusCode.OK, pvRes.status)
        val soloRes = client.post("/api/stats/match") {
            header("X-Nana-Client", "web")
            contentType(ContentType.Application.Json)
            setBody(RecordMatchStatRequest(mode = "solo"))
        }
        assertEquals(HttpStatusCode.OK, soloRes.status)
        val stats = client.get("/api/stats").body<GlobalStatsResponse>()
        assertEquals(1L, stats.sitePv)
        assertEquals(1L, stats.onlineMatches)
        assertEquals(1L, stats.soloMatches)
        assertEquals(2L, stats.totalMatches)
        // Both create & join lacked X-Nana-Client: web, so they count as external agent visits
        assertEquals(2L, stats.agentVisits)
    }
}
