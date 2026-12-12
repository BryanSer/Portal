package app.samedream.nana.core.engine

import app.samedream.nana.core.model.*
import kotlin.math.abs
import kotlin.random.Random

data class DealLayout(
    val maxCardValue: Int,
    val handSize: Int,
    val centerSize: Int,
)

data class WinEvaluation(
    val reason: WinReason,
    val winningTrios: List<Int>,
)

object NanaRules {
    const val MIN_PLAYERS = 2
    const val MAX_PLAYERS = 6
    const val TRIO_SIZE = 3
    const val MAGIC_SEVEN = 7

    fun layoutForPlayerCount(playerCount: Int): DealLayout = when (playerCount) {
        2 -> DealLayout(maxCardValue = 10, handSize = 10, centerSize = 10)
        3 -> DealLayout(maxCardValue = 12, handSize = 9, centerSize = 9)
        4 -> DealLayout(maxCardValue = 12, handSize = 7, centerSize = 8)
        5 -> DealLayout(maxCardValue = 12, handSize = 6, centerSize = 6)
        6 -> DealLayout(maxCardValue = 12, handSize = 5, centerSize = 6)
        else -> error("Nana 仅支持 2 至 6 名玩家（当前 $playerCount 人）")
    }

    /**
     * Returns all partner numbers in 1..maxCardValue whose sum or absolute difference with [value] equals 7.
     */
    fun connectedNumbers(value: Int, maxCardValue: Int = 12): List<Int> {
        if (value == MAGIC_SEVEN) return emptyList()
        val result = mutableListOf<Int>()
        val sumPartner = MAGIC_SEVEN - value
        if (sumPartner in 1..maxCardValue && sumPartner != value) {
            result += sumPartner
        }
        val diffUp = value + MAGIC_SEVEN
        if (diffUp in 1..maxCardValue) {
            result += diffUp
        }
        val diffDown = value - MAGIC_SEVEN
        if (diffDown in 1..maxCardValue) {
            result += diffDown
        }
        return result.distinct().sorted()
    }

    fun areConnectedBySeven(a: Int, b: Int): Boolean {
        if (a == b) return false
        return (a + b == MAGIC_SEVEN) || (abs(a - b) == MAGIC_SEVEN)
    }

    fun formatConnectionBadge(value: Int, maxCardValue: Int = 12): String {
        if (value == MAGIC_SEVEN) return "★ 即胜"
        val partners = connectedNumbers(value, maxCardValue)
        if (partners.isEmpty()) return ""
        return partners.joinToString(" / ") { p ->
            if (value + p == MAGIC_SEVEN) "+$p" else "-$p"
        }
    }

    /**
     * Evaluates whether a player's [claimedTrios] immediately wins under [mode].
     */
    fun evaluateWin(claimedTrios: List<Int>, mode: GameMode): WinEvaluation? {
        if (MAGIC_SEVEN in claimedTrios) {
            return WinEvaluation(WinReason.SEVEN_TRIO, listOf(MAGIC_SEVEN))
        }

        if (mode == GameMode.CLASSIC_NANA || mode == GameMode.SPICY_SEVEN) {
            for (i in claimedTrios.indices) {
                for (j in i + 1 until claimedTrios.size) {
                    val a = claimedTrios[i]
                    val b = claimedTrios[j]
                    if (areConnectedBySeven(a, b)) {
                        return WinEvaluation(WinReason.CONNECTED_SEVEN, listOf(a, b).sorted())
                    }
                }
            }
        }

        if ((mode == GameMode.CLASSIC_NANA || mode == GameMode.SIMPLE_TRIO) && claimedTrios.size >= 3) {
            return WinEvaluation(WinReason.THREE_TRIOS, claimedTrios.take(3))
        }

        return null
    }

    fun buildShuffledDeck(maxCardValue: Int, seed: Long): List<Card> {
        val cards = mutableListOf<Card>()
        for (value in 1..maxCardValue) {
            for (copy in 0 until TRIO_SIZE) {
                cards += Card(id = "c_${value}_$copy", value = value)
            }
        }
        val rng = Random(seed)
        cards.shuffle(rng)
        return cards
    }
}
