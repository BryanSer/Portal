@file:OptIn(ExperimentalJsExport::class)

package app.samedream.nana.core.jsbridge

import app.samedream.nana.core.engine.*
import app.samedream.nana.core.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

@Serializable
data class BridgeResult(
    val ok: Boolean,
    val stateJson: String? = null,
    val error: String? = null,
)

@JsExport
object NanaEngineBridge {

    fun createLobbyJson(
        roomCode: String,
        hostPlayerId: String,
        hostNickname: String,
        modeName: String?,
        extraTurnOnTrio: Boolean,
        seed: Double,
    ): String {
        val mode = modeName?.let { runCatching { GameMode.valueOf(it) }.getOrNull() } ?: GameMode.CLASSIC_NANA
        val state = NanaEngine.createLobby(
            roomCode = roomCode,
            hostPlayerId = hostPlayerId,
            hostNickname = hostNickname,
            mode = mode,
            extraTurnOnTrio = extraTurnOnTrio,
            seed = seed.toLong(),
        )
        return NanaJson.codec.encodeToString(state)
    }

    fun updateSettingsJson(
        stateJson: String,
        requesterId: String,
        modeName: String,
        extraTurnOnTrio: Boolean,
    ): String = runOutcome(stateJson) { st ->
        val mode = runCatching { GameMode.valueOf(modeName) }.getOrDefault(st.mode)
        NanaEngine.updateSettings(st, requesterId, mode, extraTurnOnTrio)
    }

    fun setReadyJson(stateJson: String, playerId: String, ready: Boolean): String = runOutcome(stateJson) { st ->
        NanaEngine.setReady(st, playerId, ready)
    }

    fun addBotJson(stateJson: String, requesterId: String): String = runOutcome(stateJson) { st ->
        NanaEngine.addBot(st, requesterId)
    }

    fun removeBotJson(stateJson: String, requesterId: String, botPlayerId: String): String = runOutcome(stateJson) { st ->
        NanaEngine.removeBot(st, requesterId, botPlayerId)
    }

    fun startMatchJson(stateJson: String, requesterId: String, seed: Double): String = runOutcome(stateJson) { st ->
        NanaEngine.startMatch(st, requesterId, seed.toLong())
    }

    fun revealCardJson(stateJson: String, playerId: String, actionJson: String): String = runOutcome(stateJson) { st ->
        val action = NanaJson.codec.decodeFromString<RevealAction>(actionJson)
        NanaEngine.revealCard(st, playerId, action)
    }

    fun confirmResolutionJson(stateJson: String, playerId: String): String = runOutcome(stateJson) { st ->
        NanaEngine.confirmResolution(st, playerId)
    }

    fun recheckResolutionJson(stateJson: String): String {
        return try {
            val st = NanaJson.codec.decodeFromString<NanaMatchState>(stateJson)
            val updated = NanaEngine.recheckResolutionOnConnectivityChange(st)
            NanaJson.codec.encodeToString(
                BridgeResult(ok = true, stateJson = NanaJson.codec.encodeToString(updated))
            )
        } catch (e: Throwable) {
            NanaJson.codec.encodeToString(BridgeResult(ok = false, error = e.message ?: "状态校验失败"))
        }
    }

    fun returnToLobbyJson(stateJson: String, requesterId: String): String = runOutcome(stateJson) { st ->
        NanaEngine.returnToLobby(st, requesterId)
    }

    fun stepBotJson(stateJson: String): String = runOutcome(stateJson) { st ->
        when (st.phase) {
            GamePhase.PLAYING -> {
                val active = st.activePlayer
                if (active == null || !active.isBot) {
                    EngineOutcome.Rejected("当前并非 AI 回合")
                } else {
                    val action = NanaAiAgent.chooseNextReveal(st)
                        ?: return@runOutcome EngineOutcome.Rejected("AI 无合法翻牌动作")
                    NanaEngine.revealCard(st, active.playerId, action)
                }
            }
            GamePhase.RESOLVING_MISMATCH, GamePhase.RESOLVING_TRIO -> {
                // Only auto-finalize if there are NO connected human players watching
                if (NanaEngine.requiredConfirmationPlayerIds(st).isEmpty()) {
                    NanaEngine.finalizeResolution(st)
                } else {
                    EngineOutcome.Rejected("等待真人玩家确认")
                }
            }
            else -> EngineOutcome.Rejected("当前阶段 AI 无需行动")
        }
    }

    fun projectForPlayerJson(stateJson: String, viewerId: String): String {
        val st = NanaJson.codec.decodeFromString<NanaMatchState>(stateJson)
        val view = NanaStateProjector.projectFor(st, viewerId)
        return NanaJson.codec.encodeToString(view)
    }

    private fun runOutcome(stateJson: String, block: (NanaMatchState) -> EngineOutcome): String {
        return try {
            val st = NanaJson.codec.decodeFromString<NanaMatchState>(stateJson)
            when (val out = block(st)) {
                is EngineOutcome.Ok -> NanaJson.codec.encodeToString(
                    BridgeResult(ok = true, stateJson = NanaJson.codec.encodeToString(out.state))
                )
                is EngineOutcome.Rejected -> NanaJson.codec.encodeToString(
                    BridgeResult(ok = false, error = out.reason)
                )
            }
        } catch (e: Throwable) {
            NanaJson.codec.encodeToString(BridgeResult(ok = false, error = e.message ?: "引擎执行异常"))
        }
    }
}
