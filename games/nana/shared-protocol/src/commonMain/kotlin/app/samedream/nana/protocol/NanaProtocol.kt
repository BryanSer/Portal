package app.samedream.nana.protocol

import app.samedream.nana.core.model.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CreateRoomRequest(
    val nickname: String,
    val mode: GameMode = GameMode.CLASSIC_NANA,
    val extraTurnOnTrio: Boolean = false,
)

@Serializable
data class JoinRoomRequest(
    val nickname: String,
    val takeoverOfflineSeat: Boolean = false,
)

@Serializable
data class RoomJoinResponse(
    val roomCode: String,
    val playerId: String,
    val sessionToken: String,
    val invitePath: String,
)

@Serializable
data class ErrorResponse(
    val error: String,
)

@Serializable
data class GlobalStatsResponse(
    val ok: Boolean = true,
    val sitePv: Long = 0,
    val totalMatches: Long = 0,
    val onlineMatches: Long = 0,
    val soloMatches: Long = 0,
    val agentVisits: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class RecordMatchStatRequest(
    val mode: String = "solo",
)

@Serializable
sealed interface ClientPacket {
    @Serializable
    @SerialName("PING")
    data object Ping : ClientPacket

    @Serializable
    @SerialName("SET_READY")
    data class SetReady(val ready: Boolean) : ClientPacket

    @Serializable
    @SerialName("UPDATE_SETTINGS")
    data class UpdateSettings(
        val mode: GameMode,
        val extraTurnOnTrio: Boolean,
    ) : ClientPacket

    @Serializable
    @SerialName("ADD_BOT")
    data object AddBot : ClientPacket

    @Serializable
    @SerialName("REMOVE_BOT")
    data class RemoveBot(val botPlayerId: String) : ClientPacket

    @Serializable
    @SerialName("START_GAME")
    data object StartGame : ClientPacket

    @Serializable
    @SerialName("REVEAL_CARD")
    data class RevealCard(
        val expectedVersion: Long,
        val action: RevealAction,
    ) : ClientPacket

    @Serializable
    @SerialName("CONFIRM_RESOLUTION")
    data class ConfirmResolution(
        val expectedVersion: Long,
    ) : ClientPacket

    @Serializable
    @SerialName("RETURN_TO_LOBBY")
    data object ReturnToLobby : ClientPacket

    @Serializable
    @SerialName("SEND_EMOTE")
    data class SendEmote(val emote: QuickEmote) : ClientPacket
}

@Serializable
sealed interface ServerPacket {
    @Serializable
    @SerialName("PONG")
    data object Pong : ServerPacket

    @Serializable
    @SerialName("SNAPSHOT")
    data class Snapshot(val view: ProjectedNanaView) : ServerPacket

    @Serializable
    @SerialName("EMOTE_BROADCAST")
    data class EmoteBroadcast(
        val playerId: String,
        val nickname: String,
        val emote: QuickEmote,
    ) : ServerPacket

    @Serializable
    @SerialName("ERROR")
    data class ErrorNotice(
        val code: String,
        val message: String,
    ) : ServerPacket
}
