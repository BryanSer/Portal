package app.samedream.nana.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object NanaJson {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        classDiscriminator = "type"
    }
}

@Serializable
enum class GameMode(
    val titleZh: String,
    val shortTitleZh: String,
    val descriptionZh: String,
) {
    CLASSIC_NANA(
        titleZh = "经典七巧 (Nana 原版)",
        shortTitleZh = "经典七巧",
        descriptionZh = "集齐任意 3 组三连、或 2 组和/差为 7 的三连、或三张 7 即刻获胜",
    ),
    SIMPLE_TRIO(
        titleZh = "轻松三连 (Simple)",
        shortTitleZh = "轻松三连",
        descriptionZh = "新手友好：集齐任意 3 组三连、或三张 7 即刻获胜",
    ),
    SPICY_SEVEN(
        titleZh = "火辣七巧 (Spicy)",
        shortTitleZh = "火辣七巧",
        descriptionZh = "进阶烧脑：仅限 2 组和/差为 7 的关联三连、或三张 7 才能获胜",
    ),
}

@Serializable
enum class GamePhase {
    LOBBY,
    PLAYING,
    RESOLVING_MISMATCH,
    RESOLVING_TRIO,
    FINISHED,
}

@Serializable
enum class WinReason(val labelZh: String) {
    SEVEN_TRIO("集齐幸运 7 三连，绝杀获胜！"),
    CONNECTED_SEVEN("集齐两组和/差为 7 的七巧三连！"),
    THREE_TRIOS("率先集齐 3 组三连！"),
    DECK_EXHAUSTED("所有牌组已清空，三连数最多获胜！"),
}

@Serializable
enum class QuickEmote(val labelZh: String, val glyph: String) {
    THINKING("沉思中", "思"),
    AHA("记住了！", "记"),
    SWEAT("差点就中", "汗"),
    SUSPICIOUS("你手里有7吧", "盯"),
    CELEBRATE("漂亮！", "赞"),
}

@Serializable
data class Card(
    val id: String,
    val value: Int,
) : Comparable<Card> {
    override fun compareTo(other: Card): Int {
        val cmp = value.compareTo(other.value)
        return if (cmp != 0) cmp else id.compareTo(other.id)
    }
}

@Serializable
sealed interface RevealAction {
    @Serializable
    @SerialName("REVEAL_CENTER")
    data class RevealCenter(val slotIndex: Int) : RevealAction

    @Serializable
    @SerialName("REVEAL_HAND_MIN")
    data class RevealHandMin(val targetPlayerId: String) : RevealAction

    @Serializable
    @SerialName("REVEAL_HAND_MAX")
    data class RevealHandMax(val targetPlayerId: String) : RevealAction
}

@Serializable
sealed interface RevealSource {
    @Serializable
    @SerialName("FROM_CENTER")
    data class FromCenter(val slotIndex: Int) : RevealSource

    @Serializable
    @SerialName("FROM_HAND")
    data class FromHand(
        val ownerPlayerId: String,
        val ownerNickname: String,
        val isMin: Boolean,
    ) : RevealSource
}

@Serializable
data class RevealedCard(
    val card: Card,
    val source: RevealSource,
)

@Serializable
data class CenterSlot(
    val slotIndex: Int,
    val card: Card?,
)

@Serializable
data class PlayerSlot(
    val playerId: String,
    val nickname: String,
    val seatIndex: Int,
    val isBot: Boolean = false,
    val isReady: Boolean = false,
    val isConnected: Boolean = true,
    val hand: List<Card> = emptyList(),
    val claimedTrios: List<Int> = emptyList(),
)

@Serializable
data class NanaMatchState(
    val roomCode: String,
    val version: Long = 1L,
    val hostPlayerId: String,
    val mode: GameMode = GameMode.CLASSIC_NANA,
    val extraTurnOnTrio: Boolean = false,
    val phase: GamePhase = GamePhase.LOBBY,
    val players: List<PlayerSlot> = emptyList(),
    val centerSlots: List<CenterSlot> = emptyList(),
    val maxCardValue: Int = 12,
    val turnNumber: Int = 1,
    val activeSeatIndex: Int = 0,
    val currentReveals: List<RevealedCard> = emptyList(),
    val resolutionConfirmedPlayerIds: Set<String> = emptySet(),
    val winnerId: String? = null,
    val winReason: WinReason? = null,
    val winningTrioValues: List<Int> = emptyList(),
    /** Publicly revealed center slots & player ends remembered by AI bots (never exposed in client projections). */
    val botMemoryCenter: Map<Int, Int> = emptyMap(),
    val botMemoryPlayerMin: Map<String, Int> = emptyMap(),
    val botMemoryPlayerMax: Map<String, Int> = emptyMap(),
    val rngSeed: Long = 20261211L,
) {
    val activePlayer: PlayerSlot?
        get() = players.getOrNull(activeSeatIndex)
}

@Serializable
data class PublicPlayerView(
    val playerId: String,
    val nickname: String,
    val seatIndex: Int,
    val isBot: Boolean,
    val isReady: Boolean,
    val isConnected: Boolean,
    val claimedTrios: List<Int>,
    val totalHandCount: Int,
    val remainingHandCount: Int,
    val revealedMinCards: List<Card>,
    val revealedMaxCards: List<Card>,
    /** Only populated for the viewing player themselves, or after the game has finished. */
    val visibleHand: List<Card>? = null,
)

@Serializable
data class PublicCenterSlot(
    val slotIndex: Int,
    val isEmpty: Boolean,
    /** Only populated when currently revealed during this turn or when game has finished. */
    val revealedCard: Card? = null,
)

@Serializable
data class ProjectedNanaView(
    val roomCode: String,
    val version: Long,
    val hostPlayerId: String,
    val viewerId: String,
    val mode: GameMode,
    val extraTurnOnTrio: Boolean,
    val phase: GamePhase,
    val maxCardValue: Int,
    val turnNumber: Int,
    val activeSeatIndex: Int,
    val activePlayerId: String,
    val players: List<PublicPlayerView>,
    val centerSlots: List<PublicCenterSlot>,
    val currentReveals: List<RevealedCard>,
    val resolutionConfirmedPlayerIds: Set<String> = emptySet(),
    val expectedMatchValue: Int? = null,
    val winnerId: String? = null,
    val winnerNickname: String? = null,
    val winReason: WinReason? = null,
    val winningTrioValues: List<Int> = emptyList(),
)
