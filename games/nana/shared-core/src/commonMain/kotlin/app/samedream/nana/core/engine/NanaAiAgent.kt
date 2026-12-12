package app.samedream.nana.core.engine

import app.samedream.nana.core.model.*
import kotlin.math.min
import kotlin.random.Random

/**
 * Fair, strategic memory-and-deduction AI opponent for Nana.
 *
 * Core strategic principles (100% fair — only inspects own hand + publicly revealed information):
 * 1. NEVER leak own hand cards prematurely: when holding 2 identical cards at an accessible end
 *    (or 1 copy while hunting for the remaining copies), hunt the missing card EXTERNALLY first
 *    (opponents / center) before revealing own hand cards.
 * 2. Guaranteed Trio Sweep: only reveal own cards early when a full 3-of-a-kind is already
 *    100% secured (e.g., holding all 3 copies, or already hit externally + own hand completes it,
 *    or own hand + remembered public locations >= 3 copies).
 * 3. Dynamic Board-Openness Weighting for 7 & Middle Numbers:
 *    - When most cards on the board are still unrevealed/unclaimed and opponents hold large hands,
 *      middle numbers like 7 are buried deep inside sorted hands and very unlikely to appear at
 *      opponents' Min/Max ends. Thus unconfirmed 7-hunting is down-weighted in favor of high-probability
 *      edge numbers (1..3, 10..12) until the board opens up or the 3rd 7 is spotted!
 *    - A 100% guaranteed 7 Trio (all 3 copies known/held) ALWAYS keeps top instant-win priority.
 * 4. Range & Bound Deduction: uses remembered opponent Min/Max bounds to eliminate impossible
 *    targets (e.g., if Bob's Min is known to be 5, Bob cannot hold 1..4 at all!).
 * 5. Information Gathering on Mismatched 3rd Flip: once a turn already has 2 differing cards,
 *    NEVER expose own hand on the mandatory 3rd flip — probe unknown external cards instead.
 */
object NanaAiAgent {

    fun chooseNextReveal(
        state: NanaMatchState,
        knownCenterValues: Map<Int, Int> = state.botMemoryCenter,
        knownPlayerMin: Map<String, Int> = state.botMemoryPlayerMin,
        knownPlayerMax: Map<String, Int> = state.botMemoryPlayerMax,
    ): RevealAction? {
        if (state.phase != GamePhase.PLAYING) return null
        val bot = state.activePlayer ?: return null
        val revealedIds = state.currentReveals.map { it.card.id }.toSet()
        val rng = Random(state.rngSeed xor (state.version * 31L) xor (state.turnNumber * 131L))

        val legalActions = collectLegalActions(state, revealedIds)
        if (legalActions.isEmpty()) return null

        val myRemaining = bot.hand.filterNot { it.id in revealedIds }
        val myAccessibleMin = countConsecutiveFromMin(myRemaining)
        val myAccessibleMax = countConsecutiveFromMax(myRemaining)

        // Compute public board openness metrics (zero hidden info used!)
        val opponents = state.players.filter { it.playerId != bot.playerId }
        val totalCards = state.maxCardValue * NanaRules.TRIO_SIZE
        val claimedCards = state.players.sumOf { it.claimedTrios.size * NanaRules.TRIO_SIZE }
        val clearedRatio = if (totalCards > 0) claimedCards.toDouble() / totalCards else 0.0
        val knownInfoCount = knownCenterValues.size + knownPlayerMin.size + knownPlayerMax.size
        val unknownCenterCount = state.centerSlots.count { it.card != null && it.card.id !in revealedIds && it.slotIndex !in knownCenterValues }
        val opponentRemainingCounts = opponents.map { p -> p.hand.count { it.id !in revealedIds } }
        val avgOppHandSize = if (opponentRemainingCounts.isNotEmpty()) opponentRemainingCounts.average() else 0.0

        // Helper: how many copies of `value` are immediately accessible from own hand right now
        fun ownAccessibleCount(value: Int): Int {
            var total = 0
            if (myAccessibleMin?.first == value) total += myAccessibleMin.second
            if (myAccessibleMax?.first == value && myAccessibleMin?.first != value) {
                total += myAccessibleMax.second
            }
            return total
        }

        // Helper: action to reveal `value` from own hand (if accessible)
        fun ownRevealAction(value: Int): RevealAction? = when {
            myAccessibleMin?.first == value -> RevealAction.RevealHandMin(bot.playerId)
            myAccessibleMax?.first == value -> RevealAction.RevealHandMax(bot.playerId)
            else -> null
        }

        // Helper: known external actions currently matching `value` (opponent ends + center slots)
        fun knownExternalMatches(value: Int): List<RevealAction> {
            val out = mutableListOf<RevealAction>()
            for (p in opponents) {
                val rem = p.hand.filterNot { it.id in revealedIds }
                if (rem.isEmpty()) continue
                val peeledMin = alreadyPeeledEnd(state.currentReveals, p.playerId, isMin = true)
                val peeledMax = alreadyPeeledEnd(state.currentReveals, p.playerId, isMin = false)
                if (!peeledMin && knownPlayerMin[p.playerId] == value) {
                    out += RevealAction.RevealHandMin(p.playerId)
                }
                if (!peeledMax && rem.size > 1 && knownPlayerMax[p.playerId] == value) {
                    out += RevealAction.RevealHandMax(p.playerId)
                }
            }
            for (slot in state.centerSlots) {
                if (slot.card != null && slot.card.id !in revealedIds && knownCenterValues[slot.slotIndex] == value) {
                    out += RevealAction.RevealCenter(slot.slotIndex)
                }
            }
            return out
        }

        /**
         * Estimates how realistic it is to find an UNKNOWN copy of `value` externally right now (0.0..1.0).
         * Edge numbers (1, 2, max-1, max) are highly exposed on opponent ends from Turn 1.
         * Middle numbers (like 7) are buried inside large unrevealed hands early in the game,
         * and become much more accessible as hands shrink or opponent bounds narrow near `value`.
         */
        fun externalHitFeasibility(value: Int): Double {
            val edgeDist = min(value - 1, state.maxCardValue - value) // 0 for 1/max, up to 5 for 6/7 in 1..12
            val isEdge = edgeDist <= 1
            val isNearEdge = edgeDist == 2

            // Count opponents who could plausibly expose `value` on an end
            var strongOppCandidates = 0
            var weakOppCandidates = 0
            for (p in opponents) {
                val remSize = p.hand.count { it.id !in revealedIds }
                if (remSize == 0) continue
                val kMin = knownPlayerMin[p.playerId]
                val kMax = knownPlayerMax[p.playerId]
                if ((kMin != null && kMin > value) || (kMax != null && kMax < value)) continue

                val narrowedNearValue =
                    remSize <= 3 ||
                        (kMin != null && value - kMin in 0..2) ||
                        (kMax != null && kMax - value in 0..2)

                if (isEdge || narrowedNearValue) {
                    strongOppCandidates++
                } else {
                    weakOppCandidates++
                }
            }

            // Base feasibility from edge proximity + board openness
            val openness = (clearedRatio * 1.15 + (knownInfoCount / 12.0) * 0.45).coerceIn(0.0, 1.0)
            val handTightness = ((6.0 - avgOppHandSize) / 4.0).coerceIn(0.0, 1.0)

            var score = when {
                isEdge -> 0.85
                isNearEdge -> 0.58 + 0.25 * openness
                else -> {
                    // Middle numbers (e.g. 5, 6, 7, 8): low feasibility on a fresh, mostly hidden board!
                    val baseMiddle = 0.14 + 0.42 * openness + 0.30 * handTightness
                    // If many center cards are still unknown, center gives a small chance; if center is mostly gone & hands are huge, very low
                    val centerBonus = if (unknownCenterCount > 0) 0.08 else -0.05
                    (baseMiddle + centerBonus).coerceIn(0.08, 0.92)
                }
            }

            if (strongOppCandidates > 0 && !isEdge) {
                score = (score + 0.18).coerceAtMost(0.95)
            } else if (strongOppCandidates == 0 && weakOppCandidates == 0 && unknownCenterCount == 0) {
                score = 0.02
            }
            return score
        }

        /**
         * Dynamic hunting priority for an UNCONFIRMED target `value` (when missing 1+ copies).
         * Combines strategic reward (7-win / 7-connect / 3rd trio) with actual external hit probability!
         */
        fun unconfirmedHuntScore(value: Int): Double {
            val feasibility = externalHitFeasibility(value)
            val baseReward = when {
                value == NanaRules.MAGIC_SEVEN -> {
                    // Instant win reward, scaled down heavily when most cards are unrevealed & hands are full!
                    val openness = (clearedRatio * 1.1 + (knownInfoCount / 12.0) * 0.4).coerceIn(0.0, 1.0)
                    52.0 + 48.0 * openness
                }
                (state.mode == GameMode.CLASSIC_NANA || state.mode == GameMode.SPICY_SEVEN) &&
                    bot.claimedTrios.any { NanaRules.areConnectedBySeven(it, value) } -> 95.0
                (state.mode == GameMode.CLASSIC_NANA || state.mode == GameMode.SIMPLE_TRIO) &&
                    bot.claimedTrios.size >= 2 -> 85.0
                state.mode == GameMode.SPICY_SEVEN -> {
                    if (NanaRules.connectedNumbers(value, state.maxCardValue).isNotEmpty()) 62.0 else 18.0
                }
                else -> 64.0
            }
            return baseReward * feasibility
        }

        // Helper: smart external hunt for an UNKNOWN copy of `value` using range, hand size & remembered bounds!
        fun huntExternalFor(value: Int): RevealAction? {
            val highProbOppEnds = mutableListOf<RevealAction>()
            val lowProbOppEnds = mutableListOf<RevealAction>()
            val unknownCenters = mutableListOf<RevealAction>()

            val edgeDist = min(value - 1, state.maxCardValue - value)
            val isLowEdge = value <= 4
            val isHighEdge = value >= state.maxCardValue - 3
            val isMiddle = !isLowEdge && !isHighEdge

            for (p in opponents) {
                val rem = p.hand.filterNot { it.id in revealedIds }
                if (rem.isEmpty()) continue
                val kMin = knownPlayerMin[p.playerId]
                val kMax = knownPlayerMax[p.playerId]
                val peeledMin = alreadyPeeledEnd(state.currentReveals, p.playerId, isMin = true)
                val peeledMax = alreadyPeeledEnd(state.currentReveals, p.playerId, isMin = false)

                // Bound deduction: impossible if opponent's known Min > value or known Max < value
                if ((kMin != null && kMin > value) || (kMax != null && kMax < value)) continue

                val minEligible = peeledMin || kMin == null || kMin == value
                val maxEligible = rem.size > 1 && (peeledMax || kMax == null || kMax == value)
                val narrowedOrSmall =
                    rem.size <= 3 ||
                        (kMin != null && value - kMin in 0..2) ||
                        (kMax != null && kMax - value in 0..2)

                if (minEligible) {
                    val act = RevealAction.RevealHandMin(p.playerId)
                    if (isLowEdge || (isMiddle && narrowedOrSmall)) highProbOppEnds += act
                    else lowProbOppEnds += act
                }
                if (maxEligible) {
                    val act = RevealAction.RevealHandMax(p.playerId)
                    if (isHighEdge || (isMiddle && narrowedOrSmall)) highProbOppEnds += act
                    else lowProbOppEnds += act
                }
            }

            for (slot in state.centerSlots) {
                if (slot.card != null && slot.card.id !in revealedIds && slot.slotIndex !in knownCenterValues) {
                    unknownCenters += RevealAction.RevealCenter(slot.slotIndex)
                }
            }

            // For middle numbers (like 7), when opponent hands are still full (no narrowed/small hands),
            // search unknown center cards BEFORE fishing full opponent hands!
            val pools = when {
                edgeDist <= 2 -> listOf(highProbOppEnds, unknownCenters, lowProbOppEnds)
                else -> listOf(highProbOppEnds, unknownCenters, lowProbOppEnds)
            }
            for (pool in pools) {
                if (pool.isNotEmpty()) return pool[rng.nextInt(pool.size)]
            }
            return null
        }

        // Helper: pure external info gathering (never expose own hand if any external card is available)
        fun gatherExternalInfo(): RevealAction? {
            val unknownCenters = state.centerSlots
                .filter { it.card != null && it.card.id !in revealedIds && it.slotIndex !in knownCenterValues }
                .map { RevealAction.RevealCenter(it.slotIndex) }

            val unknownOppEnds = mutableListOf<RevealAction>()
            for (p in opponents) {
                val rem = p.hand.filterNot { it.id in revealedIds }
                if (rem.isEmpty()) continue
                if (p.playerId !in knownPlayerMin) unknownOppEnds += RevealAction.RevealHandMin(p.playerId)
                if (rem.size > 1 && p.playerId !in knownPlayerMax) unknownOppEnds += RevealAction.RevealHandMax(p.playerId)
            }

            val freshPool = unknownCenters + unknownOppEnds
            if (freshPool.isNotEmpty()) return freshPool[rng.nextInt(freshPool.size)]

            val anyExternal = legalActions.filter { act ->
                when (act) {
                    is RevealAction.RevealCenter -> true
                    is RevealAction.RevealHandMin -> act.targetPlayerId != bot.playerId
                    is RevealAction.RevealHandMax -> act.targetPlayerId != bot.playerId
                }
            }
            return if (anyExternal.isNotEmpty()) anyExternal[rng.nextInt(anyExternal.size)] else null
        }

        // ==================== CASE 1: Mid-Turn (Flip #2 or Flip #3) ====================
        val revealCount = state.currentReveals.size
        if (revealCount > 0) {
            val targetValue = state.currentReveals.first().card.value
            val allMatchedSoFar = state.currentReveals.all { it.card.value == targetValue }

            // Subcase 1A: Already mismatched -> use mandatory 3rd flip purely to gather external info!
            if (!allMatchedSoFar) {
                return gatherExternalInfo() ?: legalActions[rng.nextInt(legalActions.size)]
            }

            val needed = NanaRules.TRIO_SIZE - revealCount
            val extKnown = knownExternalMatches(targetValue)
            val ownCount = ownAccessibleCount(targetValue)
            val ownAct = ownRevealAction(targetValue)

            // Subcase 1B: On Flip #3 (only 1 card needed to win the Trio right now!)
            if (needed == 1) {
                if (extKnown.isNotEmpty()) return extKnown.first()
                if (ownAct != null) return ownAct
                return huntExternalFor(targetValue) ?: gatherExternalInfo() ?: legalActions[rng.nextInt(legalActions.size)]
            }

            // Subcase 1C: On Flip #2 (2 more matching cards needed)
            if (extKnown.size + ownCount >= 2) {
                return extKnown.firstOrNull() ?: ownAct!!
            }

            // Don't expose own single card before finding the other missing copy!
            return extKnown.firstOrNull()
                ?: huntExternalFor(targetValue)
                ?: gatherExternalInfo()
                ?: legalActions[rng.nextInt(legalActions.size)]
        }

        // ==================== CASE 2: Start of Turn (Flip #1) ====================
        // Priority 1: 100% Guaranteed Trio right now! (ownAccessible + knownExternal >= 3)
        // For GUARANTEED trios, 7-trio and 7-connected instant wins ALWAYS rank #1!
        val guaranteedCandidates = (1..state.maxCardValue)
            .filter { v -> knownExternalMatches(v).size + ownAccessibleCount(v) >= NanaRules.TRIO_SIZE }
            .sortedByDescending { guaranteedWinPriority(it, bot.claimedTrios, state.mode) }
        for (v in guaranteedCandidates) {
            val ext = knownExternalMatches(v)
            return ext.firstOrNull() ?: ownRevealAction(v)!!
        }

        // Priority 2: We know 2 copies of `v` (2 in own hand, or 1 own + 1 external, or 2 external).
        // Rank by dynamic probability-weighted `unconfirmedHuntScore(v)` so early-game unrevealed 7s
        // don't override high-probability edge pairs (1, 2, 11, 12)!
        // NEVER expose own hand first — hunt the 3rd copy EXTERNALLY!
        val pairCandidates = (1..state.maxCardValue)
            .filter { v -> knownExternalMatches(v).size + ownAccessibleCount(v) == 2 }
            .sortedByDescending { unconfirmedHuntScore(it) }
        for (v in pairCandidates) {
            val hunt = huntExternalFor(v)
            if (hunt != null) return hunt
        }

        // Priority 3: We hold 1 copy of `v` at an accessible end -> hunt externally, ranked by
        // dynamic feasibility-weighted score (prefers high-probability edge cards early game!)
        val ownEndValues = listOfNotNull(myAccessibleMin?.first, myAccessibleMax?.first)
            .distinct()
            .sortedByDescending { unconfirmedHuntScore(it) }
        for (v in ownEndValues) {
            val hunt = huntExternalFor(v)
            if (hunt != null) return hunt
        }

        // Priority 4: Pure external information gathering
        return gatherExternalInfo() ?: legalActions[rng.nextInt(legalActions.size)]
    }

    private fun guaranteedWinPriority(value: Int, claimedTrios: List<Int>, mode: GameMode): Int {
        if (value == NanaRules.MAGIC_SEVEN) return 1000
        if ((mode == GameMode.CLASSIC_NANA || mode == GameMode.SPICY_SEVEN) &&
            claimedTrios.any { NanaRules.areConnectedBySeven(it, value) }
        ) {
            return 950
        }
        if ((mode == GameMode.CLASSIC_NANA || mode == GameMode.SIMPLE_TRIO) && claimedTrios.size >= 2) {
            return 900
        }
        return 500
    }

    private fun countConsecutiveFromMin(sortedHand: List<Card>): Pair<Int, Int>? {
        val firstVal = sortedHand.firstOrNull()?.value ?: return null
        val cnt = sortedHand.takeWhile { it.value == firstVal }.size
        return firstVal to cnt
    }

    private fun countConsecutiveFromMax(sortedHand: List<Card>): Pair<Int, Int>? {
        val lastVal = sortedHand.lastOrNull()?.value ?: return null
        val cnt = sortedHand.takeLastWhile { it.value == lastVal }.size
        return lastVal to cnt
    }

    private fun alreadyPeeledEnd(reveals: List<RevealedCard>, playerId: String, isMin: Boolean): Boolean =
        reveals.any { r ->
            val s = r.source
            s is RevealSource.FromHand && s.ownerPlayerId == playerId && s.isMin == isMin
        }

    private fun collectLegalActions(state: NanaMatchState, revealedIds: Set<String>): List<RevealAction> {
        val actions = mutableListOf<RevealAction>()
        state.centerSlots.forEach { slot ->
            if (slot.card != null && slot.card.id !in revealedIds) {
                actions += RevealAction.RevealCenter(slot.slotIndex)
            }
        }
        state.players.forEach { p ->
            val rem = p.hand.filterNot { it.id in revealedIds }
            if (rem.isNotEmpty()) {
                actions += RevealAction.RevealHandMin(p.playerId)
                if (rem.size > 1) {
                    actions += RevealAction.RevealHandMax(p.playerId)
                }
            }
        }
        return actions
    }
}
