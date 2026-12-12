package app.samedream.nana.ui.session

import app.samedream.nana.core.engine.*
import app.samedream.nana.core.model.*
import app.samedream.nana.protocol.*
import app.samedream.nana.ui.platform.*
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlin.random.Random

private const val KEY_NICKNAME = "nana_nickname_v1"
private const val KEY_SESSION = "nana_active_session_v1"

data class SavedOnlineSession(
    val roomCode: String,
    val playerId: String,
    val sessionToken: String,
)

data class FloatingEmote(
    val id: Long,
    val playerId: String,
    val nickname: String,
    val emote: QuickEmote,
)

data class NanaUiState(
    val myPlayerId: String = "",
    val view: ProjectedNanaView? = null,
    val isSoloMode: Boolean = false,
    val isConnecting: Boolean = false,
    val errorBanner: String? = null,
    val infoBanner: String? = null,
    val emotes: List<FloatingEmote> = emptyList(),
    val savedSession: SavedOnlineSession? = null,
    val globalStats: GlobalStatsResponse? = null,
)

class NanaSessionController(
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(NanaUiState(savedSession = readSavedSession()))
    val state: StateFlow<NanaUiState> = _state.asStateFlow()

    private val httpClient = HttpClient {
        install(ContentNegotiation) { json(NanaJson.codec) }
        install(WebSockets)
    }

    private var wsJob: Job? = null
    private var wsSession: DefaultClientWebSocketSession? = null
    private var soloState: NanaMatchState? = null
    private var soloBotJob: Job? = null
    private var nextEmoteId: Long = 1L
    private var statsBaseUrl: String = ""
    private var pvRecorded: Boolean = false

    fun recordSitePvAndLoadStats(serverBaseUrl: String) {
        val base = serverBaseUrl.trimEnd('/')
        statsBaseUrl = base
        if (pvRecorded) {
            refreshGlobalStats(base)
            return
        }
        pvRecorded = true
        scope.launch {
            runCatching {
                val res = httpClient.post("$base/api/stats/pv") {
                    header("X-Nana-Client", "web")
                }
                if (res.status.isSuccess()) {
                    val stats = res.body<GlobalStatsResponse>()
                    _state.value = _state.value.copy(globalStats = stats)
                }
            }
        }
    }

    fun refreshGlobalStats(serverBaseUrl: String = statsBaseUrl) {
        val base = serverBaseUrl.trimEnd('/')
        if (base.isBlank()) return
        scope.launch {
            runCatching {
                val res = httpClient.get("$base/api/stats") {
                    header("X-Nana-Client", "web")
                }
                if (res.status.isSuccess()) {
                    val stats = res.body<GlobalStatsResponse>()
                    _state.value = _state.value.copy(globalStats = stats)
                }
            }
        }
    }

    private fun recordSoloMatchStat() {
        val base = statsBaseUrl
        if (base.isBlank()) return
        scope.launch {
            runCatching {
                val res = httpClient.post("$base/api/stats/match") {
                    header("X-Nana-Client", "web")
                    contentType(ContentType.Application.Json)
                    setBody(RecordMatchStatRequest(mode = "solo"))
                }
                if (res.status.isSuccess()) {
                    val stats = res.body<GlobalStatsResponse>()
                    _state.value = _state.value.copy(globalStats = stats)
                }
            }
        }
    }

    fun loadSavedNickname(): String = loadLocalStorage(KEY_NICKNAME)?.trim().orEmpty()

    fun saveNickname(nickname: String) {
        val clean = nickname.trim().take(14)
        if (clean.isNotEmpty()) saveLocalStorage(KEY_NICKNAME, clean)
    }

    private fun readSavedSession(): SavedOnlineSession? {
        val raw = loadLocalStorage(KEY_SESSION) ?: return null
        val parts = raw.split("|")
        if (parts.size != 3 || parts.any { it.isBlank() }) return null
        return SavedOnlineSession(parts[0], parts[1], parts[2])
    }

    private fun persistSession(join: RoomJoinResponse) {
        saveLocalStorage(KEY_SESSION, "${join.roomCode}|${join.playerId}|${join.sessionToken}")
        _state.value = _state.value.copy(
            savedSession = SavedOnlineSession(join.roomCode, join.playerId, join.sessionToken)
        )
    }

    fun clearSavedSession() {
        removeLocalStorage(KEY_SESSION)
        _state.value = _state.value.copy(savedSession = null)
    }

    fun dismissBanners() {
        _state.value = _state.value.copy(errorBanner = null, infoBanner = null)
    }

    fun showInfo(msg: String) {
        _state.value = _state.value.copy(infoBanner = msg)
    }

    // ==================== Solo vs AI Local Mode ====================

    fun startSoloPractice(nickname: String, totalPlayers: Int, mode: GameMode) {
        disconnect(clearSaved = false)
        saveNickname(nickname)
        val humanId = "solo_human"
        val nick = nickname.trim().take(14).ifBlank { "牌手" }
        val seed = Random.nextLong()
        var st = NanaEngine.createLobby(
            roomCode = "SOLO",
            hostPlayerId = humanId,
            hostNickname = nick,
            mode = mode,
            seed = seed,
        ).let { s ->
            s.copy(players = s.players.map { it.copy(isConnected = true, isReady = true) })
        }
        val botCount = (totalPlayers - 1).coerceIn(1, NanaRules.MAX_PLAYERS - 1)
        repeat(botCount) {
            st = (NanaEngine.addBot(st, humanId) as EngineOutcome.Ok).state
        }
        st = (NanaEngine.startMatch(st, humanId, nextSeed = Random.nextLong()) as EngineOutcome.Ok).state
        soloState = st
        val projected = NanaStateProjector.projectFor(st, humanId)
        _state.value = _state.value.copy(
            myPlayerId = humanId,
            view = projected,
            isSoloMode = true,
            isConnecting = false,
            errorBanner = null,
            infoBanner = null,
        )
        recordSoloMatchStat()
        scheduleSoloBotOrTimer()
    }

    private fun updateSoloState(next: NanaMatchState) {
        soloState = next
        val humanId = _state.value.myPlayerId
        val projected = NanaStateProjector.projectFor(next, humanId)
        _state.value = _state.value.copy(view = projected, errorBanner = null)
        scheduleSoloBotOrTimer()
    }

    private fun scheduleSoloBotOrTimer() {
        soloBotJob?.cancel()
        val st = soloState ?: return

        // Never auto-advance RESOLVING_MISMATCH or RESOLVING_TRIO: always wait for human confirmation!
        if (st.phase == GamePhase.PLAYING) {
            val active = st.activePlayer
            if (active != null && active.isBot) {
                soloBotJob = scope.launch {
                    delay(1050)
                    val cur = soloState ?: return@launch
                    if (cur.phase != GamePhase.PLAYING || cur.activePlayer?.isBot != true) return@launch
                    val action = NanaAiAgent.chooseNextReveal(cur) ?: return@launch
                    val out = NanaEngine.revealCard(cur, cur.activePlayer!!.playerId, action)
                    if (out is EngineOutcome.Ok) {
                        updateSoloState(out.state)
                    }
                }
            }
        }
    }

    // ==================== Online Multiplayer Mode ====================

    fun createOnlineRoom(
        serverBaseUrl: String,
        nickname: String,
        mode: GameMode,
        extraTurnOnTrio: Boolean = false,
    ) {
        disconnect(clearSaved = false)
        saveNickname(nickname)
        _state.value = _state.value.copy(isConnecting = true, errorBanner = null, isSoloMode = false)
        scope.launch {
            runCatching {
                val base = serverBaseUrl.trimEnd('/')
                val response = httpClient.post("$base/api/rooms") {
                    header("X-Nana-Client", "web")
                    contentType(ContentType.Application.Json)
                    setBody(
                        CreateRoomRequest(
                            nickname = nickname.trim().ifBlank { "房主" },
                            mode = mode,
                            extraTurnOnTrio = extraTurnOnTrio,
                        )
                    )
                }
                if (!response.status.isSuccess()) {
                    val err = runCatching { response.body<ErrorResponse>().error }.getOrNull()
                    error(err ?: "创建房间失败（HTTP ${response.status.value}）")
                }
                val res = response.body<RoomJoinResponse>()
                persistSession(res)
                setUrlHash("#/join/${res.roomCode}")
                connectWebSocket(base, res)
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isConnecting = false,
                    errorBanner = "创建房间失败：${err.message ?: "请检查网络"}",
                )
            }
        }
    }

    fun joinOnlineRoom(
        serverBaseUrl: String,
        roomCode: String,
        nickname: String,
        takeoverOffline: Boolean = false,
    ) {
        disconnect(clearSaved = false)
        saveNickname(nickname)
        val cleanCode = roomCode.trim().uppercase()
        if (cleanCode.length < 4) {
            _state.value = _state.value.copy(errorBanner = "请输入有效的房间码")
            return
        }
        _state.value = _state.value.copy(isConnecting = true, errorBanner = null, isSoloMode = false)
        scope.launch {
            runCatching {
                val base = serverBaseUrl.trimEnd('/')
                val response = httpClient.post("$base/api/rooms/$cleanCode/join") {
                    header("X-Nana-Client", "web")
                    contentType(ContentType.Application.Json)
                    setBody(JoinRoomRequest(nickname.trim().ifBlank { "新牌友" }, takeoverOffline))
                }
                if (!response.status.isSuccess()) {
                    val err = runCatching { response.body<ErrorResponse>().error }.getOrNull()
                    error(err ?: "无法加入房间（可能不存在或已开局）")
                }
                val res = response.body<RoomJoinResponse>()
                persistSession(res)
                setUrlHash("#/join/${res.roomCode}")
                connectWebSocket(base, res)
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isConnecting = false,
                    errorBanner = "加入房间失败：${err.message ?: "请核对房间码"}",
                )
            }
        }
    }

    fun reconnectSavedSession(serverBaseUrl: String) {
        val saved = _state.value.savedSession ?: return
        disconnect(clearSaved = false)
        _state.value = _state.value.copy(isConnecting = true, errorBanner = null, isSoloMode = false)
        connectWebSocket(
            serverBaseUrl.trimEnd('/'),
            RoomJoinResponse(saved.roomCode, saved.playerId, saved.sessionToken, "/#/join/${saved.roomCode}"),
        )
    }

    private fun connectWebSocket(httpBase: String, join: RoomJoinResponse) {
        val wsBase = when {
            httpBase.startsWith("https://") -> "wss://" + httpBase.removePrefix("https://")
            httpBase.startsWith("http://") -> "ws://" + httpBase.removePrefix("http://")
            else -> "wss://$httpBase"
        }
        val url = "$wsBase/ws/room/${join.roomCode}?token=${join.sessionToken}"
        wsJob = scope.launch {
            try {
                httpClient.webSocket(urlString = url) {
                    wsSession = this
                    _state.value = _state.value.copy(
                        myPlayerId = join.playerId,
                        isConnecting = false,
                        errorBanner = null,
                        infoBanner = "已进入房间 ${join.roomCode}，可复制邀请链接给好友加入！",
                    )
                    val pingJob = launch {
                        while (isActive) {
                            delay(20_000)
                            sendPacket(ClientPacket.Ping)
                        }
                    }
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val pkt = runCatching {
                                    NanaJson.codec.decodeFromString<ServerPacket>(frame.readText())
                                }.getOrNull() ?: continue
                                handleServerPacket(pkt)
                            }
                        }
                    } finally {
                        pingJob.cancel()
                    }
                }
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    _state.value = _state.value.copy(
                        isConnecting = false,
                        errorBanner = "联机连接断开：${e.message ?: "房间可能已过期"}",
                    )
                }
            } finally {
                wsSession = null
            }
        }
    }

    private fun handleServerPacket(packet: ServerPacket) {
        when (packet) {
            ServerPacket.Pong -> Unit
            is ServerPacket.Snapshot -> {
                _state.value = _state.value.copy(
                    view = packet.view,
                    errorBanner = null,
                )
            }

            is ServerPacket.EmoteBroadcast -> {
                pushEmote(packet.playerId, packet.nickname, packet.emote)
            }

            is ServerPacket.ErrorNotice -> {
                _state.value = _state.value.copy(errorBanner = packet.message)
            }
        }
    }

    // ==================== Unified Player Actions ====================

    fun setReady(ready: Boolean) {
        if (_state.value.isSoloMode) return
        sendPacketAsync(ClientPacket.SetReady(ready))
    }

    fun updateSettings(mode: GameMode, extraTurnOnTrio: Boolean) {
        if (_state.value.isSoloMode) {
            val st = soloState ?: return
            val out = NanaEngine.updateSettings(st, _state.value.myPlayerId, mode, extraTurnOnTrio)
            if (out is EngineOutcome.Ok) updateSoloState(out.state)
            return
        }
        sendPacketAsync(ClientPacket.UpdateSettings(mode, extraTurnOnTrio))
    }

    fun addBot() {
        if (_state.value.isSoloMode) return
        sendPacketAsync(ClientPacket.AddBot)
    }

    fun removeBot(botPlayerId: String) {
        if (_state.value.isSoloMode) return
        sendPacketAsync(ClientPacket.RemoveBot(botPlayerId))
    }

    fun startGame() {
        if (_state.value.isSoloMode) {
            val st = soloState ?: return
            val out = NanaEngine.startMatch(st, _state.value.myPlayerId, nextSeed = Random.nextLong())
            if (out is EngineOutcome.Ok) {
                recordSoloMatchStat()
                updateSoloState(out.state)
            } else if (out is EngineOutcome.Rejected) {
                _state.value = _state.value.copy(errorBanner = out.reason)
            }
            return
        }
        sendPacketAsync(ClientPacket.StartGame)
    }

    fun revealCard(action: RevealAction) {
        val view = _state.value.view ?: return
        if (_state.value.isSoloMode) {
            val st = soloState ?: return
            val out = NanaEngine.revealCard(st, _state.value.myPlayerId, action)
            when (out) {
                is EngineOutcome.Ok -> updateSoloState(out.state)
                is EngineOutcome.Rejected -> _state.value = _state.value.copy(errorBanner = out.reason)
            }
            return
        }
        sendPacketAsync(ClientPacket.RevealCard(expectedVersion = view.version, action = action))
    }

    fun confirmResolution() {
        val view = _state.value.view ?: return
        if (_state.value.isSoloMode) {
            val st = soloState ?: return
            val out = NanaEngine.confirmResolution(st, _state.value.myPlayerId)
            if (out is EngineOutcome.Ok) updateSoloState(out.state)
            return
        }
        sendPacketAsync(ClientPacket.ConfirmResolution(expectedVersion = view.version))
    }

    fun returnToLobby() {
        if (_state.value.isSoloMode) {
            leaveRoom()
            return
        }
        sendPacketAsync(ClientPacket.ReturnToLobby)
    }

    fun sendEmote(emote: QuickEmote) {
        val view = _state.value.view ?: return
        val me = view.players.firstOrNull { it.playerId == _state.value.myPlayerId }
        if (_state.value.isSoloMode) {
            pushEmote(_state.value.myPlayerId, me?.nickname ?: "我", emote)
            return
        }
        sendPacketAsync(ClientPacket.SendEmote(emote))
    }

    fun leaveRoom() {
        disconnect(clearSaved = true)
        setUrlHash("")
        refreshGlobalStats()
    }

    private fun disconnect(clearSaved: Boolean) {
        wsJob?.cancel()
        wsJob = null
        wsSession = null
        soloBotJob?.cancel()
        soloBotJob = null
        soloState = null
        if (clearSaved) clearSavedSession()
        _state.value = _state.value.copy(
            myPlayerId = "",
            view = null,
            isSoloMode = false,
            isConnecting = false,
            errorBanner = null,
            infoBanner = null,
            emotes = emptyList(),
        )
    }

    private fun sendPacketAsync(packet: ClientPacket) {
        scope.launch { sendPacket(packet) }
    }

    private suspend fun sendPacket(packet: ClientPacket) {
        val session = wsSession ?: return
        val text = NanaJson.codec.encodeToString<ClientPacket>(packet)
        runCatching { session.send(Frame.Text(text)) }
    }

    private fun pushEmote(playerId: String, nickname: String, emote: QuickEmote) {
        val id = nextEmoteId++
        val item = FloatingEmote(id, playerId, nickname, emote)
        _state.value = _state.value.copy(emotes = (_state.value.emotes + item).takeLast(4))
        scope.launch {
            delay(3200)
            _state.value = _state.value.copy(emotes = _state.value.emotes.filterNot { it.id == id })
        }
    }
}
