package app.samedream.platform.networking

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keep the heartbeat scoped to the active room. Each game owns its packet codec. */
suspend fun HttpClient.roomSocket(
    httpBase: String,
    roomCode: String,
    sessionToken: String,
    connected: (DefaultClientWebSocketSession) -> Unit,
    ping: suspend () -> Unit,
    onText: (String) -> Unit,
) {
    val base = httpBase.trimEnd('/')
    val socketBase = when {
        base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
        base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
        else -> "wss://$base"
    }
    webSocket(urlString = "$socketBase/ws/room/$roomCode?token=$sessionToken") {
        connected(this)
        val heartbeat = launch {
            while (isActive) {
                delay(20_000)
                ping()
            }
        }
        try {
            for (frame in incoming) {
                if (frame is Frame.Text) onText(frame.readText())
            }
        } finally {
            heartbeat.cancel()
        }
    }
}
