package app.samedream.nana.core.engine

import app.samedream.nana.core.model.*

sealed interface EngineOutcome {
    data class Ok(val state: NanaMatchState) : EngineOutcome
    data class Rejected(val reason: String) : EngineOutcome
}

object NanaEngine {

    private val BOT_NAMES = listOf("小七(AI)", "抹茶(AI)", "栗子(AI)", "桃子(AI)", "樱桃(AI)")

    fun createLobby(
        roomCode: String,
        hostPlayerId: String,
        hostNickname: String,
        mode: GameMode = GameMode.CLASSIC_NANA,
        extraTurnOnTrio: Boolean = false,
        seed: Long = 20261211L,
    ): NanaMatchState {
        val cleanNick = hostNickname.trim().take(14).ifBlank { "房主" }
        return NanaMatchState(
            roomCode = roomCode.trim().uppercase(),
            version = 1L,
            hostPlayerId = hostPlayerId,
            mode = mode,
            extraTurnOnTrio = extraTurnOnTrio,
            phase = GamePhase.LOBBY,
            players = listOf(
                PlayerSlot(
                    playerId = hostPlayerId,
                    nickname = cleanNick,
                    seatIndex = 0,
                    isBot = false,
                    isReady = true,
                    isConnected = false,
                )
            ),
            rngSeed = seed,
        )
    }

    fun addBot(state: NanaMatchState, requesterId: String): EngineOutcome {
        if (state.phase != GamePhase.LOBBY) return EngineOutcome.Rejected("对局已开始，无法添加 AI 玩家")
        if (requesterId != state.hostPlayerId) return EngineOutcome.Rejected("只有房主可以添加 AI 玩家")
        if (state.players.size >= NanaRules.MAX_PLAYERS) {
            return EngineOutcome.Rejected("房间已满（最多 ${NanaRules.MAX_PLAYERS} 人）")
        }
        val usedNames = state.players.map { it.nickname }.toSet()
        val botName = BOT_NAMES.firstOrNull { it !in usedNames } ?: "牌友AI-${state.players.size}"
        val botId = "bot_${state.version}_${state.players.size}"
        val updated = state.players + PlayerSlot(
            playerId = botId,
            nickname = botName,
            seatIndex = state.players.size,
            isBot = true,
            isReady = true,
            isConnected = true,
        )
        return EngineOutcome.Ok(state.copy(version = state.version + 1, players = updated))
    }

    fun removeBot(state: NanaMatchState, requesterId: String, botPlayerId: String): EngineOutcome {
        if (state.phase != GamePhase.LOBBY) return EngineOutcome.Rejected("对局已开始，无法移除 AI 玩家")
        if (requesterId != state.hostPlayerId) return EngineOutcome.Rejected("只有房主可以移除 AI 玩家")
        val target = state.players.firstOrNull { it.playerId == botPlayerId && it.isBot }
            ?: return EngineOutcome.Rejected("未找到该 AI 玩家")
        val remaining = state.players
            .filterNot { it.playerId == target.playerId }
            .mapIndexed { idx, p -> p.copy(seatIndex = idx) }
        return EngineOutcome.Ok(state.copy(version = state.version + 1, players = remaining))
    }

    fun updateSettings(
        state: NanaMatchState,
        requesterId: String,
        mode: GameMode,
        extraTurnOnTrio: Boolean,
    ): EngineOutcome {
        if (state.phase != GamePhase.LOBBY) return EngineOutcome.Rejected("仅准备阶段可修改规则")
        if (requesterId != state.hostPlayerId) return EngineOutcome.Rejected("只有房主可以修改规则")
        return EngineOutcome.Ok(
            state.copy(
                version = state.version + 1,
                mode = mode,
                extraTurnOnTrio = extraTurnOnTrio,
            )
        )
    }

    fun setReady(state: NanaMatchState, playerId: String, ready: Boolean): EngineOutcome {
        if (state.phase != GamePhase.LOBBY) return EngineOutcome.Rejected("对局已开始")
        if (state.players.none { it.playerId == playerId }) return EngineOutcome.Rejected("玩家不在房间中")
        val updated = state.players.map { p ->
            if (p.playerId == playerId) p.copy(isReady = ready) else p
        }
        return EngineOutcome.Ok(state.copy(version = state.version + 1, players = updated))
    }

    fun startMatch(state: NanaMatchState, requesterId: String, nextSeed: Long? = null): EngineOutcome {
        if (state.phase != GamePhase.LOBBY && state.phase != GamePhase.FINISHED) {
            return EngineOutcome.Rejected("当前状态无法开始对局")
        }
        if (requesterId != state.hostPlayerId) {
            return EngineOutcome.Rejected("只有房主可以开始对局")
        }
        val count = state.players.size
        if (count < NanaRules.MIN_PLAYERS || count > NanaRules.MAX_PLAYERS) {
            return EngineOutcome.Rejected("需要 ${NanaRules.MIN_PLAYERS} 至 ${NanaRules.MAX_PLAYERS} 名玩家才能开局（可添加 AI 凑齐人数）")
        }
        if (state.phase == GamePhase.LOBBY && state.players.any { it.playerId != state.hostPlayerId && !it.isBot && !it.isReady }) {
            return EngineOutcome.Rejected("还有玩家尚未准备")
        }

        val layout = NanaRules.layoutForPlayerCount(count)
        val seed = nextSeed ?: (state.rngSeed * 6364136223846793005L + 1442695040888963407L + state.version)
        val deck = NanaRules.buildShuffledDeck(layout.maxCardValue, seed)

        var cursor = 0
        val dealtPlayers = state.players.mapIndexed { idx, slot ->
            val hand = deck.subList(cursor, cursor + layout.handSize).sorted()
            cursor += layout.handSize
            slot.copy(
                seatIndex = idx,
                hand = hand,
                claimedTrios = emptyList(),
            )
        }
        val center = (0 until layout.centerSize).map { slotIdx ->
            val card = deck[cursor++]
            CenterSlot(slotIndex = slotIdx, card = card)
        }

        val firstSeat = ((seed ushr 16).toInt().let { if (it < 0) -it else it }) % count

        return EngineOutcome.Ok(
            state.copy(
                version = state.version + 1,
                phase = GamePhase.PLAYING,
                players = dealtPlayers,
                centerSlots = center,
                maxCardValue = layout.maxCardValue,
                turnNumber = 1,
                activeSeatIndex = firstSeat,
                currentReveals = emptyList(),
                resolutionConfirmedPlayerIds = emptySet(),
                winnerId = null,
                winReason = null,
                winningTrioValues = emptyList(),
                botMemoryCenter = emptyMap(),
                botMemoryPlayerMin = emptyMap(),
                botMemoryPlayerMax = emptyMap(),
                rngSeed = seed,
            )
        )
    }

    fun revealCard(state: NanaMatchState, playerId: String, action: RevealAction): EngineOutcome {
        if (state.phase != GamePhase.PLAYING) {
            return EngineOutcome.Rejected("当前阶段无法翻牌")
        }
        val active = state.activePlayer ?: return EngineOutcome.Rejected("当前无有效行动玩家")
        if (active.playerId != playerId) {
            return EngineOutcome.Rejected("还没轮到你行动，当前轮到 ${active.nickname}")
        }
        if (state.currentReveals.size >= NanaRules.TRIO_SIZE) {
            return EngineOutcome.Rejected("本回合已翻开 3 张牌")
        }

        val alreadyRevealedIds = state.currentReveals.map { it.card.id }.toSet()

        val revealed: RevealedCard = when (action) {
            is RevealAction.RevealCenter -> {
                val slot = state.centerSlots.getOrNull(action.slotIndex)
                    ?: return EngineOutcome.Rejected("无效的桌面牌位")
                val card = slot.card ?: return EngineOutcome.Rejected("该桌面牌位已被收走")
                if (card.id in alreadyRevealedIds) {
                    return EngineOutcome.Rejected("这张桌面牌本回合已经翻开了")
                }
                RevealedCard(card = card, source = RevealSource.FromCenter(slot.slotIndex))
            }

            is RevealAction.RevealHandMin -> {
                val target = state.players.firstOrNull { it.playerId == action.targetPlayerId }
                    ?: return EngineOutcome.Rejected("目标玩家不存在")
                val remaining = target.hand.filterNot { it.id in alreadyRevealedIds }
                val card = remaining.firstOrNull()
                    ?: return EngineOutcome.Rejected("${target.nickname} 已没有可翻开的手牌")
                RevealedCard(
                    card = card,
                    source = RevealSource.FromHand(
                        ownerPlayerId = target.playerId,
                        ownerNickname = target.nickname,
                        isMin = true,
                    ),
                )
            }

            is RevealAction.RevealHandMax -> {
                val target = state.players.firstOrNull { it.playerId == action.targetPlayerId }
                    ?: return EngineOutcome.Rejected("目标玩家不存在")
                val remaining = target.hand.filterNot { it.id in alreadyRevealedIds }
                val card = remaining.lastOrNull()
                    ?: return EngineOutcome.Rejected("${target.nickname} 已没有可翻开的手牌")
                RevealedCard(
                    card = card,
                    source = RevealSource.FromHand(
                        ownerPlayerId = target.playerId,
                        ownerNickname = target.nickname,
                        isMin = false,
                    ),
                )
            }
        }

        val nextReveals = state.currentReveals + revealed
        val nextRevealedIds = alreadyRevealedIds + revealed.card.id
        val remainingUnrevealed = state.centerSlots.count { it.card != null && it.card.id !in nextRevealedIds } +
            state.players.sumOf { p -> p.hand.count { it.id !in nextRevealedIds } }

        val expectedValue = nextReveals.first().card.value
        val allMatched = nextReveals.all { it.card.value == expectedValue }

        // Player MUST complete all 3 reveals before resolving the turn (even if the first 2 cards differ),
        // unless fewer than 3 cards remain unrevealed on the entire table.
        val nextPhase = when {
            nextReveals.size >= NanaRules.TRIO_SIZE && allMatched -> GamePhase.RESOLVING_TRIO
            nextReveals.size >= NanaRules.TRIO_SIZE || remainingUnrevealed == 0 -> GamePhase.RESOLVING_MISMATCH
            else -> GamePhase.PLAYING
        }

        val updatedMemory = state.botMemoryCenter.toMutableMap()
        val updatedPlayerMin = state.botMemoryPlayerMin.toMutableMap()
        val updatedPlayerMax = state.botMemoryPlayerMax.toMutableMap()
        when (val src = revealed.source) {
            is RevealSource.FromCenter -> {
                updatedMemory[src.slotIndex] = revealed.card.value
                while (updatedMemory.size > 8) {
                    val oldestKey = updatedMemory.keys.first()
                    updatedMemory.remove(oldestKey)
                }
            }
            is RevealSource.FromHand -> {
                // Only record the outermost end when it's the first card peeled from that player's end this turn
                val alreadyPeeledSameEnd = state.currentReveals.any { prev ->
                    val ps = prev.source
                    ps is RevealSource.FromHand && ps.ownerPlayerId == src.ownerPlayerId && ps.isMin == src.isMin
                }
                if (!alreadyPeeledSameEnd) {
                    if (src.isMin) {
                        updatedPlayerMin[src.ownerPlayerId] = revealed.card.value
                    } else {
                        updatedPlayerMax[src.ownerPlayerId] = revealed.card.value
                    }
                }
            }
        }

        return EngineOutcome.Ok(
            state.copy(
                version = state.version + 1,
                phase = nextPhase,
                currentReveals = nextReveals,
                resolutionConfirmedPlayerIds = emptySet(),
                botMemoryCenter = updatedMemory,
                botMemoryPlayerMin = updatedPlayerMin,
                botMemoryPlayerMax = updatedPlayerMax,
            )
        )
    }

    /**
     * Records a player's confirmation to advance past RESOLVING_MISMATCH or RESOLVING_TRIO.
     * The turn only advances once every connected human player has confirmed.
     */
    fun confirmResolution(state: NanaMatchState, playerId: String): EngineOutcome {
        if (state.phase != GamePhase.RESOLVING_MISMATCH && state.phase != GamePhase.RESOLVING_TRIO) {
            return EngineOutcome.Rejected("当前无需确认")
        }
        val player = state.players.firstOrNull { it.playerId == playerId }
            ?: return EngineOutcome.Rejected("玩家不在房间中")

        val updatedConfirmed = state.resolutionConfirmedPlayerIds + player.playerId
        val requiredHumanIds = requiredConfirmationPlayerIds(state)
        val allConfirmed = requiredHumanIds.all { it in updatedConfirmed }

        return if (allConfirmed) {
            finalizeResolution(state)
        } else {
            EngineOutcome.Ok(
                state.copy(
                    version = state.version + 1,
                    resolutionConfirmedPlayerIds = updatedConfirmed,
                )
            )
        }
    }

    /**
     * Called when a player disconnects during a resolution pause so remaining confirmed humans are not deadlocked.
     */
    fun recheckResolutionOnConnectivityChange(state: NanaMatchState): NanaMatchState {
        if (state.phase != GamePhase.RESOLVING_MISMATCH && state.phase != GamePhase.RESOLVING_TRIO) {
            return state
        }
        val requiredHumanIds = requiredConfirmationPlayerIds(state)
        if (requiredHumanIds.isNotEmpty() && requiredHumanIds.all { it in state.resolutionConfirmedPlayerIds }) {
            val out = finalizeResolution(state)
            if (out is EngineOutcome.Ok) return out.state
        }
        return state
    }

    fun requiredConfirmationPlayerIds(state: NanaMatchState): Set<String> =
        state.players
            .filter { !it.isBot && it.isConnected }
            .map { it.playerId }
            .toSet()

    /**
     * Immediately finalizes RESOLVING_MISMATCH or RESOLVING_TRIO (after all players confirm, or in pure-bot sims):
     * - Mismatch: flips cards back face-down and passes turn clockwise.
     * - Trio: removes the 3 cards from table/hands, awards the trio, checks victory, and advances turn.
     */
    fun finalizeResolution(state: NanaMatchState): EngineOutcome {
        val active = state.activePlayer ?: return EngineOutcome.Rejected("当前无有效行动玩家")
        return when (state.phase) {
            GamePhase.RESOLVING_MISMATCH -> {
                val nextSeat = (state.activeSeatIndex + 1) % state.players.size
                EngineOutcome.Ok(
                    state.copy(
                        version = state.version + 1,
                        phase = GamePhase.PLAYING,
                        turnNumber = state.turnNumber + 1,
                        activeSeatIndex = nextSeat,
                        currentReveals = emptyList(),
                        resolutionConfirmedPlayerIds = emptySet(),
                    )
                )
            }

            GamePhase.RESOLVING_TRIO -> {
                val trioValue = state.currentReveals.firstOrNull()?.card?.value
                    ?: return EngineOutcome.Rejected("没有可结算的三连")
                val claimedIds = state.currentReveals.map { it.card.id }.toSet()

                val updatedCenter = state.centerSlots.map { slot ->
                    if (slot.card != null && slot.card.id in claimedIds) slot.copy(card = null) else slot
                }
                val cleanedMemory = state.botMemoryCenter.filterKeys { idx ->
                    updatedCenter.getOrNull(idx)?.card != null
                }
                val affectedOwners = state.currentReveals
                    .mapNotNull { (it.source as? RevealSource.FromHand)?.ownerPlayerId }
                    .toSet()
                val cleanedPlayerMin = state.botMemoryPlayerMin.filter { (pid, v) ->
                    pid !in affectedOwners && v != trioValue
                }
                val cleanedPlayerMax = state.botMemoryPlayerMax.filter { (pid, v) ->
                    pid !in affectedOwners && v != trioValue
                }
                val updatedPlayers = state.players.map { p ->
                    val newHand = p.hand.filterNot { it.id in claimedIds }
                    val newTrios = if (p.playerId == active.playerId) p.claimedTrios + trioValue else p.claimedTrios
                    p.copy(hand = newHand, claimedTrios = newTrios)
                }

                val updatedActive = updatedPlayers[state.activeSeatIndex]

                val winEval = NanaRules.evaluateWin(updatedActive.claimedTrios, state.mode)
                if (winEval != null) {
                    return EngineOutcome.Ok(
                        state.copy(
                            version = state.version + 1,
                            phase = GamePhase.FINISHED,
                            players = updatedPlayers,
                            centerSlots = updatedCenter,
                            currentReveals = emptyList(),
                            resolutionConfirmedPlayerIds = emptySet(),
                            winnerId = updatedActive.playerId,
                            winReason = winEval.reason,
                            winningTrioValues = winEval.winningTrios,
                        )
                    )
                }

                // Check if all cards in deck are now gone (possible in Spicy Mode if no one connected to 7)
                val remainingCards = updatedCenter.count { it.card != null } + updatedPlayers.sumOf { it.hand.size }
                if (remainingCards < NanaRules.TRIO_SIZE) {
                    val best = updatedPlayers.maxWith(
                        compareBy<PlayerSlot> { it.claimedTrios.size }
                            .thenBy { it.claimedTrios.sum() }
                    )
                    return EngineOutcome.Ok(
                        state.copy(
                            version = state.version + 1,
                            phase = GamePhase.FINISHED,
                            players = updatedPlayers,
                            centerSlots = updatedCenter,
                            currentReveals = emptyList(),
                            resolutionConfirmedPlayerIds = emptySet(),
                            winnerId = best.playerId,
                            winReason = WinReason.DECK_EXHAUSTED,
                            winningTrioValues = best.claimedTrios,
                        )
                    )
                }

                val nextSeat = if (state.extraTurnOnTrio) {
                    state.activeSeatIndex
                } else {
                    (state.activeSeatIndex + 1) % updatedPlayers.size
                }

                EngineOutcome.Ok(
                    state.copy(
                        version = state.version + 1,
                        phase = GamePhase.PLAYING,
                        players = updatedPlayers,
                        centerSlots = updatedCenter,
                        turnNumber = state.turnNumber + 1,
                        activeSeatIndex = nextSeat,
                        currentReveals = emptyList(),
                        resolutionConfirmedPlayerIds = emptySet(),
                        botMemoryCenter = cleanedMemory,
                        botMemoryPlayerMin = cleanedPlayerMin,
                        botMemoryPlayerMax = cleanedPlayerMax,
                    )
                )
            }

            else -> EngineOutcome.Rejected("当前无需结算")
        }
    }

    fun returnToLobby(state: NanaMatchState, requesterId: String): EngineOutcome {
        if (requesterId != state.hostPlayerId) return EngineOutcome.Rejected("只有房主可以返回准备厅")
        return EngineOutcome.Ok(
            state.copy(
                version = state.version + 1,
                phase = GamePhase.LOBBY,
                players = state.players.map {
                    it.copy(
                        isReady = it.playerId == state.hostPlayerId || it.isBot,
                        hand = emptyList(),
                        claimedTrios = emptyList(),
                    )
                },
                centerSlots = emptyList(),
                currentReveals = emptyList(),
                resolutionConfirmedPlayerIds = emptySet(),
                winnerId = null,
                winReason = null,
                winningTrioValues = emptyList(),
                botMemoryCenter = emptyMap(),
                botMemoryPlayerMin = emptyMap(),
                botMemoryPlayerMax = emptyMap(),
            )
        )
    }
}
