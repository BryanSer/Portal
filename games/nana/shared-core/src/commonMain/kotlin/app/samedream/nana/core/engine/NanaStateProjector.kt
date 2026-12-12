package app.samedream.nana.core.engine

import app.samedream.nana.core.model.*

/**
 * Zero-Leak Privacy Projector:
 * Strips every hidden opponent hand card and face-down center card before sending state to a client.
 */
object NanaStateProjector {

    fun projectFor(state: NanaMatchState, viewerId: String): ProjectedNanaView {
        val revealedById = state.currentReveals.associateBy { it.card.id }
        val isFinished = state.phase == GamePhase.FINISHED

        val publicPlayers = state.players.map { slot ->
            val revealedFromSlot = state.currentReveals.filter { r ->
                val src = r.source
                src is RevealSource.FromHand && src.ownerPlayerId == slot.playerId
            }
            val minReveals = revealedFromSlot
                .filter { (it.source as RevealSource.FromHand).isMin }
                .map { it.card }
            val maxReveals = revealedFromSlot
                .filter { !(it.source as RevealSource.FromHand).isMin }
                .map { it.card }
            val remainingCount = slot.hand.count { it.id !in revealedById }
            val canSeeFullHand = isFinished || slot.playerId == viewerId

            PublicPlayerView(
                playerId = slot.playerId,
                nickname = slot.nickname,
                seatIndex = slot.seatIndex,
                isBot = slot.isBot,
                isReady = slot.isReady,
                isConnected = slot.isConnected,
                claimedTrios = slot.claimedTrios,
                totalHandCount = slot.hand.size,
                remainingHandCount = remainingCount,
                revealedMinCards = minReveals,
                revealedMaxCards = maxReveals,
                visibleHand = if (canSeeFullHand) slot.hand else null,
            )
        }

        val publicCenter = state.centerSlots.map { slot ->
            val card = slot.card
            val visibleCard = when {
                card == null -> null
                isFinished -> card
                card.id in revealedById -> card
                else -> null
            }
            PublicCenterSlot(
                slotIndex = slot.slotIndex,
                isEmpty = card == null,
                revealedCard = visibleCard,
            )
        }

        val activeId = state.activePlayer?.playerId ?: ""
        val winnerNick = state.winnerId?.let { wid ->
            state.players.firstOrNull { it.playerId == wid }?.nickname
        }

        return ProjectedNanaView(
            roomCode = state.roomCode,
            version = state.version,
            hostPlayerId = state.hostPlayerId,
            viewerId = viewerId,
            mode = state.mode,
            extraTurnOnTrio = state.extraTurnOnTrio,
            phase = state.phase,
            maxCardValue = state.maxCardValue,
            turnNumber = state.turnNumber,
            activeSeatIndex = state.activeSeatIndex,
            activePlayerId = activeId,
            players = publicPlayers,
            centerSlots = publicCenter,
            currentReveals = state.currentReveals,
            resolutionConfirmedPlayerIds = state.resolutionConfirmedPlayerIds,
            expectedMatchValue = state.currentReveals.firstOrNull()?.card?.value,
            winnerId = state.winnerId,
            winnerNickname = winnerNick,
            winReason = state.winReason,
            winningTrioValues = state.winningTrioValues,
        )
    }
}
