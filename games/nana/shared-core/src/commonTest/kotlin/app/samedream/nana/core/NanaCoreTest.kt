package app.samedream.nana.core

import app.samedream.nana.core.engine.*
import app.samedream.nana.core.model.*
import kotlin.test.*

class NanaCoreTest {

    @Test
    fun dealLayoutsMatchOfficialNanaAndTrioRules() {
        for (p in 2..6) {
            val layout = NanaRules.layoutForPlayerCount(p)
            val totalDealt = p * layout.handSize + layout.centerSize
            assertEquals(layout.maxCardValue * 3, totalDealt, "Total dealt cards mismatch for $p players")
        }
        // 2P uses 1..10 (30 cards: 10 each + 10 center)
        assertEquals(DealLayout(10, 10, 10), NanaRules.layoutForPlayerCount(2))
        // 3P uses 1..12 (36 cards: 9 each + 9 center)
        assertEquals(DealLayout(12, 9, 9), NanaRules.layoutForPlayerCount(3))
        // 4P: 7 each + 8 center
        assertEquals(DealLayout(12, 7, 8), NanaRules.layoutForPlayerCount(4))
        // 5P: 6 each + 6 center
        assertEquals(DealLayout(12, 6, 6), NanaRules.layoutForPlayerCount(5))
        // 6P: 5 each + 6 center
        assertEquals(DealLayout(12, 5, 6), NanaRules.layoutForPlayerCount(6))
    }

    @Test
    fun winEvaluationAcrossAllThreeModes() {
        // 7 Trio always wins instantly in all modes
        for (mode in GameMode.entries) {
            val res = NanaRules.evaluateWin(listOf(7), mode)
            assertNotNull(res)
            assertEquals(WinReason.SEVEN_TRIO, res.reason)
        }

        // Connected 7 pair (2 + 5 = 7, 11 - 4 = 7)
        assertEquals(WinReason.CONNECTED_SEVEN, NanaRules.evaluateWin(listOf(2, 5), GameMode.CLASSIC_NANA)?.reason)
        assertEquals(WinReason.CONNECTED_SEVEN, NanaRules.evaluateWin(listOf(4, 11), GameMode.SPICY_SEVEN)?.reason)
        assertNull(NanaRules.evaluateWin(listOf(2, 5), GameMode.SIMPLE_TRIO))

        // 3 unrelated trios win in Classic and Simple, but NOT in Spicy
        assertEquals(WinReason.THREE_TRIOS, NanaRules.evaluateWin(listOf(1, 3, 12), GameMode.CLASSIC_NANA)?.reason)
        assertEquals(WinReason.THREE_TRIOS, NanaRules.evaluateWin(listOf(1, 3, 12), GameMode.SIMPLE_TRIO)?.reason)
        assertNull(NanaRules.evaluateWin(listOf(1, 3, 12), GameMode.SPICY_SEVEN))
    }

    @Test
    fun samePlayerCanBeRevealedMultipleTimesForDuplicateEnds() {
        val state = NanaMatchState(
            roomCode = "TEST01",
            hostPlayerId = "p1",
            phase = GamePhase.PLAYING,
            activeSeatIndex = 0,
            players = listOf(
                PlayerSlot(
                    playerId = "p1",
                    nickname = "Alice",
                    seatIndex = 0,
                    hand = listOf(Card("c_2_0", 2), Card("c_2_1", 2), Card("c_9_0", 9)),
                ),
                PlayerSlot(
                    playerId = "p2",
                    nickname = "Bob",
                    seatIndex = 1,
                    hand = listOf(Card("c_2_2", 2), Card("c_5_0", 5)),
                ),
            ),
            centerSlots = listOf(CenterSlot(0, Card("c_8_0", 8))),
        )

        val r1 = (NanaEngine.revealCard(state, "p1", RevealAction.RevealHandMin("p1")) as EngineOutcome.Ok).state
        assertEquals(GamePhase.PLAYING, r1.phase)
        assertEquals("c_2_0", r1.currentReveals[0].card.id)

        val r2 = (NanaEngine.revealCard(r1, "p1", RevealAction.RevealHandMin("p1")) as EngineOutcome.Ok).state
        assertEquals(GamePhase.PLAYING, r2.phase)
        assertEquals("c_2_1", r2.currentReveals[1].card.id)

        val r3 = (NanaEngine.revealCard(r2, "p1", RevealAction.RevealHandMin("p2")) as EngineOutcome.Ok).state
        assertEquals(GamePhase.RESOLVING_TRIO, r3.phase)

        // First human confirms -> must wait for second human!
        val afterP1 = (NanaEngine.confirmResolution(r3, "p1") as EngineOutcome.Ok).state
        assertEquals(GamePhase.RESOLVING_TRIO, afterP1.phase)
        assertEquals(setOf("p1"), afterP1.resolutionConfirmedPlayerIds)

        // Second human confirms -> now resolves and advances!
        val resolved = (NanaEngine.confirmResolution(afterP1, "p2") as EngineOutcome.Ok).state
        assertEquals(GamePhase.PLAYING, resolved.phase)
        assertTrue(resolved.resolutionConfirmedPlayerIds.isEmpty())
        assertEquals(listOf(2), resolved.players[0].claimedTrios)
        assertEquals(listOf(Card("c_9_0", 9)), resolved.players[0].hand)
        assertEquals(listOf(Card("c_5_0", 5)), resolved.players[1].hand)
        assertEquals(1, resolved.activeSeatIndex)
    }

    @Test
    fun mismatchWaitsForAllConnectedHumansAndUnblocksOnDisconnect() {
        val state = NanaMatchState(
            roomCode = "CONF01",
            hostPlayerId = "p1",
            phase = GamePhase.PLAYING,
            activeSeatIndex = 0,
            players = listOf(
                PlayerSlot("p1", "Alice", 0, isConnected = true, hand = listOf(Card("c_1_0", 1), Card("c_4_0", 4))),
                PlayerSlot("p2", "Bob", 1, isConnected = true, hand = listOf(Card("c_2_0", 2), Card("c_9_0", 9))),
                PlayerSlot("bot1", "小七(AI)", 2, isBot = true, isConnected = true, hand = listOf(Card("c_3_0", 3))),
            ),
            centerSlots = listOf(CenterSlot(0, Card("c_8_0", 8))),
        )

        val r1 = (NanaEngine.revealCard(state, "p1", RevealAction.RevealHandMin("p1")) as EngineOutcome.Ok).state
        assertEquals(GamePhase.PLAYING, r1.phase)
        val r2 = (NanaEngine.revealCard(r1, "p1", RevealAction.RevealHandMin("p2")) as EngineOutcome.Ok).state
        // Even though card 1 (1) != card 2 (2), player MUST complete 3rd reveal before resolving!
        assertEquals(GamePhase.PLAYING, r2.phase)
        assertEquals(2, r2.currentReveals.size)
        val r3 = (NanaEngine.revealCard(r2, "p1", RevealAction.RevealCenter(0)) as EngineOutcome.Ok).state
        assertEquals(GamePhase.RESOLVING_MISMATCH, r3.phase)
        assertEquals(3, r3.currentReveals.size)

        // Alice confirms -> still waiting on Bob (AI bot does not block)
        val waitBob = (NanaEngine.confirmResolution(r3, "p1") as EngineOutcome.Ok).state
        assertEquals(GamePhase.RESOLVING_MISMATCH, waitBob.phase)
        assertEquals(setOf("p1"), waitBob.resolutionConfirmedPlayerIds)

        // If Bob disconnects, recheck immediately advances turn so Alice isn't stuck
        val bobOffline = waitBob.copy(
            players = waitBob.players.map { if (it.playerId == "p2") it.copy(isConnected = false) else it }
        )
        val advanced = NanaEngine.recheckResolutionOnConnectivityChange(bobOffline)
        assertEquals(GamePhase.PLAYING, advanced.phase)
        assertEquals(1, advanced.activeSeatIndex)
        assertTrue(advanced.currentReveals.isEmpty())
    }

    @Test
    fun privacyProjectorNeverLeaksHiddenOpponentOrCenterCards() {
        var st = NanaEngine.createLobby("PRIV01", "p1", "Alice", GameMode.CLASSIC_NANA, seed = 42L)
        st = (NanaEngine.addBot(st, "p1") as EngineOutcome.Ok).state
        st = (NanaEngine.addBot(st, "p1") as EngineOutcome.Ok).state
        st = (NanaEngine.startMatch(st, "p1", nextSeed = 99L) as EngineOutcome.Ok).state

        val viewForP1 = NanaStateProjector.projectFor(st, "p1")
        val p1View = viewForP1.players.first { it.playerId == "p1" }
        val botViews = viewForP1.players.filter { it.playerId != "p1" }

        assertNotNull(p1View.visibleHand)
        assertEquals(9, p1View.visibleHand!!.size)
        assertTrue(botViews.all { it.visibleHand == null }, "Opponent hands must never be visible during play")
        assertTrue(viewForP1.centerSlots.all { it.revealedCard == null }, "Unrevealed center cards must be null")
    }

    @Test
    fun fullBotSimulationAlwaysTerminatesCleanly() {
        var st = NanaEngine.createLobby("SIM001", "host", "Host", GameMode.CLASSIC_NANA, seed = 777L)
        st = st.copy(players = st.players.map { it.copy(isBot = true) })
        st = (NanaEngine.addBot(st, "host") as EngineOutcome.Ok).state
        st = (NanaEngine.addBot(st, "host") as EngineOutcome.Ok).state
        st = (NanaEngine.startMatch(st, "host", nextSeed = 12345L) as EngineOutcome.Ok).state

        var steps = 0
        while (st.phase != GamePhase.FINISHED && steps < 400) {
            st = when (st.phase) {
                GamePhase.PLAYING -> {
                    val action = NanaAiAgent.chooseNextReveal(st, st.botMemoryCenter)
                    assertNotNull(action)
                    (NanaEngine.revealCard(st, st.activePlayer!!.playerId, action) as EngineOutcome.Ok).state
                }
                GamePhase.RESOLVING_MISMATCH, GamePhase.RESOLVING_TRIO -> {
                    (NanaEngine.finalizeResolution(st) as EngineOutcome.Ok).state
                }
                else -> error("Unexpected phase ${st.phase}")
            }
            steps++
        }
        assertEquals(GamePhase.FINISHED, st.phase, "Game should finish cleanly within 400 steps")
        assertNotNull(st.winnerId)
        assertNotNull(st.winReason)
    }

    @Test
    fun aiHuntsMissingThirdCardExternallyBeforeExposingOwnPair() {
        val state = NanaMatchState(
            roomCode = "AI0001",
            hostPlayerId = "human",
            phase = GamePhase.PLAYING,
            activeSeatIndex = 1,
            players = listOf(
                PlayerSlot("human", "阿七", 0, isBot = false, hand = listOf(Card("c_2_2", 2), Card("c_8_0", 8))),
                PlayerSlot(
                    "bot",
                    "小七(AI)",
                    1,
                    isBot = true,
                    hand = listOf(Card("c_2_0", 2), Card("c_2_1", 2), Card("c_10_0", 10)),
                ),
            ),
            centerSlots = listOf(CenterSlot(0, Card("c_6_0", 6))),
        )

        // Flip #1: AI holds [2, 2] at its Min end, but MUST NOT expose its own hand first!
        val flip1 = NanaAiAgent.chooseNextReveal(state)
        assertNotNull(flip1)
        assertFalse(
            flip1 is RevealAction.RevealHandMin && flip1.targetPlayerId == "bot",
            "AI must NOT expose its own pair before finding the 3rd copy! Got $flip1",
        )
        // Since 2 <= 4 and human's Min is unknown, AI should probe human's Min first!
        assertEquals(RevealAction.RevealHandMin("human"), flip1)

        // Execute Flip #1 -> hits human's 2!
        val after1 = (NanaEngine.revealCard(state, "bot", flip1) as EngineOutcome.Ok).state
        // Now Trio is 100% guaranteed (1 revealed + 2 in bot's own hand) -> Flip #2 & #3 reveal bot's own 2s!
        val flip2 = NanaAiAgent.chooseNextReveal(after1)
        assertEquals(RevealAction.RevealHandMin("bot"), flip2)
        val after2 = (NanaEngine.revealCard(after1, "bot", flip2!!) as EngineOutcome.Ok).state
        val flip3 = NanaAiAgent.chooseNextReveal(after2)
        assertEquals(RevealAction.RevealHandMin("bot"), flip3)
        val after3 = (NanaEngine.revealCard(after2, "bot", flip3!!) as EngineOutcome.Ok).state
        assertEquals(GamePhase.RESOLVING_TRIO, after3.phase)
    }

    @Test
    fun aiUsesRememberedOpponentBoundsToSkipImpossibleTargets() {
        val state = NanaMatchState(
            roomCode = "AI0002",
            hostPlayerId = "p1",
            phase = GamePhase.PLAYING,
            activeSeatIndex = 1,
            players = listOf(
                PlayerSlot("p1", "阿七", 0, hand = listOf(Card("c_5_0", 5), Card("c_9_0", 9))),
                PlayerSlot("bot", "小七(AI)", 1, isBot = true, hand = listOf(Card("c_2_0", 2), Card("c_2_1", 2), Card("c_10_0", 10))),
            ),
            centerSlots = listOf(CenterSlot(0, Card("c_2_2", 2))),
            // Bot remembers p1's Min is 5, so p1 CANNOT hold 2!
            botMemoryPlayerMin = mapOf("p1" to 5),
        )

        val flip1 = NanaAiAgent.chooseNextReveal(state)
        assertEquals(RevealAction.RevealCenter(0), flip1, "AI should skip p1 (Min=5 > 2) and hunt center slot 0!")
    }

    @Test
    fun aiSweepsImmediateOwnTripleWithoutDelay() {
        val state = NanaMatchState(
            roomCode = "AI0003",
            hostPlayerId = "p1",
            phase = GamePhase.PLAYING,
            activeSeatIndex = 1,
            players = listOf(
                PlayerSlot("p1", "阿七", 0, hand = listOf(Card("c_5_0", 5))),
                PlayerSlot(
                    "bot",
                    "小七(AI)",
                    1,
                    isBot = true,
                    hand = listOf(Card("c_3_0", 3), Card("c_3_1", 3), Card("c_3_2", 3), Card("c_9_0", 9)),
                ),
            ),
            centerSlots = listOf(CenterSlot(0, Card("c_6_0", 6))),
        )

        val flip1 = NanaAiAgent.chooseNextReveal(state)
        assertEquals(RevealAction.RevealHandMin("bot"), flip1, "AI holding all 3 copies should claim them immediately")
    }

    @Test
    fun aiDownWeightsBlindSevenChaseEarlyGameWhenBoardMostlyHidden() {
        // Early game: 0 trios claimed, 0 cards revealed, opponents hold 7 full cards each!
        // Bot holds BOTH pair of 1s (at Min) and pair of 7s (at Max): [1, 1, 4, 5, 6, 7, 7].
        // Because 7 is buried in full unrevealed hands, AI should prefer high-probability edge 1 (opponent Min)
        // over blindly chasing 7!
        val state = NanaMatchState(
            roomCode = "AI0004",
            hostPlayerId = "p1",
            phase = GamePhase.PLAYING,
            maxCardValue = 12,
            activeSeatIndex = 0,
            players = listOf(
                PlayerSlot(
                    "bot",
                    "小七(AI)",
                    0,
                    isBot = true,
                    hand = listOf(
                        Card("c_1_0", 1),
                        Card("c_1_1", 1),
                        Card("c_4_0", 4),
                        Card("c_5_0", 5),
                        Card("c_6_0", 6),
                        Card("c_7_0", 7),
                        Card("c_7_1", 7),
                    ),
                ),
                PlayerSlot(
                    "p1",
                    "阿七",
                    1,
                    hand = listOf(
                        Card("c_1_2", 1),
                        Card("c_2_0", 2),
                        Card("c_3_0", 3),
                        Card("c_7_2", 7),
                        Card("c_9_0", 9),
                        Card("c_10_0", 10),
                        Card("c_12_0", 12),
                    ),
                ),
                PlayerSlot(
                    "p2",
                    "小茶",
                    2,
                    hand = listOf(
                        Card("c_2_1", 2),
                        Card("c_3_1", 3),
                        Card("c_4_1", 4),
                        Card("c_8_0", 8),
                        Card("c_9_1", 9),
                        Card("c_11_0", 11),
                        Card("c_12_1", 12),
                    ),
                ),
            ),
            centerSlots = (0 until 8).map { CenterSlot(it, Card("c_${(it % 6) + 2}_2", (it % 6) + 2)) },
        )

        val flip1 = NanaAiAgent.chooseNextReveal(state)
        assertTrue(
            flip1 is RevealAction.RevealHandMin && flip1.targetPlayerId != "bot",
            "On a fresh hidden board, AI holding [1,1,...,7,7] should hunt edge 1 via opponent Min instead of blindly chasing 7! Got $flip1",
        )
    }

    @Test
    fun aiStillTakesGuaranteedSevenImmediatelyEvenEarlyGame() {
        // Same early-game board, EXCEPT center slot 3 is already remembered to be 7 -> guaranteed instant win!
        val state = NanaMatchState(
            roomCode = "AI0005",
            hostPlayerId = "p1",
            phase = GamePhase.PLAYING,
            maxCardValue = 12,
            activeSeatIndex = 0,
            players = listOf(
                PlayerSlot(
                    "bot",
                    "小七(AI)",
                    0,
                    isBot = true,
                    hand = listOf(Card("c_1_0", 1), Card("c_1_1", 1), Card("c_7_0", 7), Card("c_7_1", 7)),
                ),
                PlayerSlot("p1", "阿七", 1, hand = listOf(Card("c_1_2", 1), Card("c_12_0", 12))),
            ),
            centerSlots = listOf(CenterSlot(0, Card("c_7_2", 7))),
            botMemoryCenter = mapOf(0 to 7),
        )

        val flip1 = NanaAiAgent.chooseNextReveal(state)
        assertEquals(RevealAction.RevealCenter(0), flip1, "Guaranteed 7 Trio must always take #1 priority!")
    }
}
