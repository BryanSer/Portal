package app.samedream.nana.server

import app.samedream.nana.core.engine.*
import app.samedream.nana.core.model.*
import app.samedream.nana.protocol.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.seconds

private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private val secureRng = SecureRandom()

private fun genRoomCode(): String = buildString {
    repeat(6) { append(CODE_CHARS[secureRng.nextInt(CODE_CHARS.length)]) }
}

private fun genId(prefix: String): String = prefix + UUID.randomUUID().toString().replace("-", "").take(10)

class NanaRoomActor(
    initialState: NanaMatchState,
    hostToken: String,
    private val scope: CoroutineScope,
    private val onMatchStarted: () -> Unit = {},
) {
    private val mutex = Mutex()
    private var state: NanaMatchState = initialState
    private val tokenToPlayer = ConcurrentHashMap<String, String>().apply {
        put(hostToken, initialState.hostPlayerId)
    }
    private val sockets = ConcurrentHashMap<String, MutableSet<WebSocketSession>>()
    private var botJob: Job? = null

    fun resolvePlayerByToken(token: String): String? = tokenToPlayer[token]

    suspend fun join(req: JoinRoomRequest): Result<RoomJoinResponse> = mutex.withLock {
        val nick = req.nickname.trim().take(14).ifBlank { "新牌友" }
        if (state.phase != GamePhase.LOBBY) {
            val offline = state.players.firstOrNull { !it.isBot && !it.isConnected }
            if (req.takeoverOfflineSeat && offline != null) {
                tokenToPlayer.entries.removeIf { it.value == offline.playerId }
                val newToken = genId("t_")
                tokenToPlayer[newToken] = offline.playerId
                state = state.copy(
                    version = state.version + 1,
                    players = state.players.map {
                        if (it.playerId == offline.playerId) it.copy(nickname = nick) else it
                    },
                )
                broadcastSnapshotsLocked()
                return Result.success(
                    RoomJoinResponse(state.roomCode, offline.playerId, newToken, "/#/join/${state.roomCode}")
                )
            }
            return Result.failure(IllegalStateException("对局已开始，且无离线空位可接管"))
        }

        if (state.players.size >= NanaRules.MAX_PLAYERS) {
            return Result.failure(IllegalStateException("房间已满（最多 ${NanaRules.MAX_PLAYERS} 人）"))
        }

        val playerId = genId("p_")
        val token = genId("t_")
        tokenToPlayer[token] = playerId
        state = state.copy(
            version = state.version + 1,
            players = state.players + PlayerSlot(
                playerId = playerId,
                nickname = nick,
                seatIndex = state.players.size,
                isBot = false,
                isReady = false,
                isConnected = false,
            ),
        )
        broadcastSnapshotsLocked()
        Result.success(RoomJoinResponse(state.roomCode, playerId, token, "/#/join/${state.roomCode}"))
    }

    suspend fun onConnect(playerId: String, session: WebSocketSession) = mutex.withLock {
        sockets.computeIfAbsent(playerId) { ConcurrentHashMap.newKeySet() }.add(session)
        syncConnectivityLocked()
        broadcastSnapshotsLocked()
    }

    suspend fun onDisconnect(playerId: String, session: WebSocketSession) = mutex.withLock {
        sockets[playerId]?.remove(session)
        syncConnectivityLocked()
        state = NanaEngine.recheckResolutionOnConnectivityChange(state)
        broadcastSnapshotsLocked()
        scheduleBotIfNeededLocked()
    }

    suspend fun onPacket(playerId: String, session: WebSocketSession, packet: ClientPacket) = mutex.withLock {
        when (packet) {
            ClientPacket.Ping -> {
                sendPacket(session, ServerPacket.Pong)
            }

            is ClientPacket.SetReady -> applyOutcomeLocked(session, NanaEngine.setReady(state, playerId, packet.ready))

            is ClientPacket.UpdateSettings -> applyOutcomeLocked(
                session,
                NanaEngine.updateSettings(state, playerId, packet.mode, packet.extraTurnOnTrio),
            )

            ClientPacket.AddBot -> applyOutcomeLocked(session, NanaEngine.addBot(state, playerId))

            is ClientPacket.RemoveBot -> applyOutcomeLocked(session, NanaEngine.removeBot(state, playerId, packet.botPlayerId))

            ClientPacket.StartGame -> {
                val started = applyOutcomeLocked(
                    session,
                    NanaEngine.startMatch(state, playerId, System.currentTimeMillis()),
                )
                if (started) onMatchStarted()
            }

            is ClientPacket.RevealCard -> {
                if (packet.expectedVersion != state.version) {
                    sendPacket(session, ServerPacket.ErrorNotice("STALE_VERSION", "状态已更新，请重试"))
                    sendSnapshotLocked(session, playerId)
                    return@withLock
                }
                applyOutcomeLocked(session, NanaEngine.revealCard(state, playerId, packet.action))
            }

            is ClientPacket.ConfirmResolution -> {
                if (state.phase != GamePhase.RESOLVING_MISMATCH && state.phase != GamePhase.RESOLVING_TRIO) {
                    sendSnapshotLocked(session, playerId)
                    return@withLock
                }
                if (packet.expectedVersion + state.players.size < state.version) {
                    sendSnapshotLocked(session, playerId)
                    return@withLock
                }
                applyOutcomeLocked(session, NanaEngine.confirmResolution(state, playerId))
            }

            ClientPacket.ReturnToLobby -> applyOutcomeLocked(session, NanaEngine.returnToLobby(state, playerId))

            is ClientPacket.SendEmote -> {
                val sender = state.players.firstOrNull { it.playerId == playerId } ?: return@withLock
                val event = ServerPacket.EmoteBroadcast(playerId, sender.nickname, packet.emote)
                val encoded = NanaJson.codec.encodeToString<ServerPacket>(event)
                sockets.values.flatten().forEach { ws ->
                    runCatching { ws.send(Frame.Text(encoded)) }
                }
            }
        }
    }

    private suspend fun applyOutcomeLocked(session: WebSocketSession, outcome: EngineOutcome): Boolean {
        return when (outcome) {
            is EngineOutcome.Ok -> {
                state = outcome.state
                syncConnectivityLocked()
                broadcastSnapshotsLocked()
                scheduleBotIfNeededLocked()
                true
            }

            is EngineOutcome.Rejected -> {
                sendPacket(session, ServerPacket.ErrorNotice("REJECTED", outcome.reason))
                false
            }
        }
    }

    private fun scheduleBotIfNeededLocked() {
        botJob?.cancel()
        val shouldBotAct = state.phase == GamePhase.PLAYING && state.activePlayer?.isBot == true
        if (!shouldBotAct) return

        botJob = scope.launch {
            delay(1050L)
            mutex.withLock {
                val active = state.activePlayer ?: return@withLock
                if (state.phase != GamePhase.PLAYING || !active.isBot) return@withLock
                val act = NanaAiAgent.chooseNextReveal(state) ?: return@withLock
                val outcome = NanaEngine.revealCard(state, active.playerId, act)
                if (outcome is EngineOutcome.Ok) {
                    state = outcome.state
                    syncConnectivityLocked()
                    broadcastSnapshotsLocked()
                    scheduleBotIfNeededLocked()
                }
            }
        }
    }

    private fun syncConnectivityLocked() {
        state = state.copy(
            players = state.players.map { p ->
                if (p.isBot) p.copy(isConnected = true)
                else p.copy(isConnected = !sockets[p.playerId].isNullOrEmpty())
            }
        )
    }

    private suspend fun broadcastSnapshotsLocked() {
        sockets.forEach { (pid, sessions) ->
            val view = NanaStateProjector.projectFor(state, pid)
            val text = NanaJson.codec.encodeToString<ServerPacket>(ServerPacket.Snapshot(view))
            sessions.forEach { ws -> runCatching { ws.send(Frame.Text(text)) } }
        }
    }

    private suspend fun sendSnapshotLocked(session: WebSocketSession, playerId: String) {
        val view = NanaStateProjector.projectFor(state, playerId)
        sendPacket(session, ServerPacket.Snapshot(view))
    }

    private suspend fun sendPacket(session: WebSocketSession, packet: ServerPacket) {
        val text = NanaJson.codec.encodeToString<ServerPacket>(packet)
        runCatching { session.send(Frame.Text(text)) }
    }
}

fun Application.nanaModule() {
    val rooms = ConcurrentHashMap<String, NanaRoomActor>()
    val sitePvCounter = AtomicLong(0L)
    val onlineMatchesCounter = AtomicLong(0L)
    val soloMatchesCounter = AtomicLong(0L)
    val agentVisitsCounter = AtomicLong(0L)
    fun snapshotStats(): GlobalStatsResponse {
        val online = onlineMatchesCounter.get()
        val solo = soloMatchesCounter.get()
        return GlobalStatsResponse(
            ok = true,
            sitePv = sitePvCounter.get(),
            totalMatches = online + solo,
            onlineMatches = online,
            soloMatches = solo,
            agentVisits = agentVisitsCounter.get(),
            updatedAt = System.currentTimeMillis(),
        )
    }

    val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    monitor.subscribe(ApplicationStopped) { serverScope.cancel() }

    install(ContentNegotiation) {
        json(NanaJson.codec)
    }
    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.ContentType)
        allowHeader("X-Nana-Client")
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
    }
    install(WebSockets) {
        pingPeriod = 20.seconds
        timeout = 60.seconds
    }

    routing {
        get("/api/health") {
            call.respond(mapOf("status" to "ok", "service" to "nana-ktor-jvm"))
        }

        get("/api/stats") {
            call.respond(HttpStatusCode.OK, snapshotStats())
        }

        post("/api/stats/pv") {
            sitePvCounter.incrementAndGet()
            call.respond(HttpStatusCode.OK, snapshotStats())
        }

        post("/api/stats/match") {
            val req = runCatching { call.receive<RecordMatchStatRequest>() }.getOrDefault(RecordMatchStatRequest())
            if (req.mode.equals("solo", ignoreCase = true)) {
                soloMatchesCounter.incrementAndGet()
            }
            call.respond(HttpStatusCode.OK, snapshotStats())
        }

        post("/api/rooms") {
            if (!call.request.headers["X-Nana-Client"].equals("web", ignoreCase = true)) {
                agentVisitsCounter.incrementAndGet()
            }
            val req = call.receive<CreateRoomRequest>()
            var code = genRoomCode()
            while (rooms.containsKey(code)) code = genRoomCode()
            val hostId = genId("p_")
            val token = genId("t_")
            val init = NanaEngine.createLobby(
                roomCode = code,
                hostPlayerId = hostId,
                hostNickname = req.nickname,
                mode = req.mode,
                extraTurnOnTrio = req.extraTurnOnTrio,
                seed = System.currentTimeMillis(),
            )
            rooms[code] = NanaRoomActor(init, token, serverScope) {
                onlineMatchesCounter.incrementAndGet()
            }
            call.respond(
                HttpStatusCode.Created,
                RoomJoinResponse(code, hostId, token, "/#/join/$code"),
            )
        }

        post("/api/rooms/{code}/join") {
            if (!call.request.headers["X-Nana-Client"].equals("web", ignoreCase = true)) {
                agentVisitsCounter.incrementAndGet()
            }
            val code = call.parameters["code"]?.uppercase() ?: return@post call.respond(
                HttpStatusCode.BadRequest,
                ErrorResponse("房间码无效"),
            )
            val actor = rooms[code] ?: return@post call.respond(
                HttpStatusCode.NotFound,
                ErrorResponse("房间不存在或已过期"),
            )
            val req = call.receive<JoinRoomRequest>()
            val joined = actor.join(req)
            joined.fold(
                onSuccess = { call.respond(HttpStatusCode.OK, it) },
                onFailure = { call.respond(HttpStatusCode.Conflict, ErrorResponse(it.message ?: "无法加入房间")) },
            )
        }

        webSocket("/ws/room/{code}") {
            val code = call.parameters["code"]?.uppercase()
            val token = call.request.queryParameters["token"].orEmpty()
            val actor = code?.let { rooms[it] }
            val playerId = actor?.resolvePlayerByToken(token)
            if (actor == null || playerId == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "房间或会话鉴权失败"))
                return@webSocket
            }
            actor.onConnect(playerId, this)
            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val pkt = runCatching {
                            NanaJson.codec.decodeFromString<ClientPacket>(frame.readText())
                        }.getOrNull() ?: continue
                        actor.onPacket(playerId, this, pkt)
                    }
                }
            } finally {
                actor.onDisconnect(playerId, this)
            }
        }
    }
}

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, host = "0.0.0.0", module = Application::nanaModule)
        .start(wait = true)
}
