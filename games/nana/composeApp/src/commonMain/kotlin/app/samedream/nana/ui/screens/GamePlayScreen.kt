package app.samedream.nana.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.nana.core.engine.NanaRules
import app.samedream.nana.core.model.*
import app.samedream.nana.ui.components.*
import app.samedream.nana.ui.platform.LocalPlayerTextVisible
import app.samedream.nana.ui.platform.PlayerText
import app.samedream.nana.ui.platform.buildInviteUrl
import app.samedream.nana.ui.platform.copyTextToClipboard
import app.samedream.nana.ui.session.FloatingEmote
import app.samedream.nana.ui.theme.NanaButtonStyles
import app.samedream.nana.ui.theme.NanaColors

@Composable
fun GamePlayScreen(
    view: ProjectedNanaView,
    myPlayerId: String,
    isSoloMode: Boolean,
    errorBanner: String?,
    infoBanner: String?,
    emotes: List<FloatingEmote>,
    onReveal: (RevealAction) -> Unit,
    onConfirmResolution: () -> Unit,
    onSendEmote: (QuickEmote) -> Unit,
    onPlayAgain: () -> Unit,
    onReturnToLobby: () -> Unit,
    onLeave: () -> Unit,
    onShowRules: () -> Unit,
    onCopiedInvite: (String) -> Unit,
    isOverlayOpen: Boolean,
) {
    val me = view.players.firstOrNull { it.playerId == myPlayerId }
    val opponents = remember(view.players, myPlayerId) {
        val myIdx = view.players.indexOfFirst { it.playerId == myPlayerId }.coerceAtLeast(0)
        (1 until view.players.size).map { offset ->
            view.players[(myIdx + offset) % view.players.size]
        }
    }
    val activePlayer = view.players.firstOrNull { it.playerId == view.activePlayerId }
    val isMyTurn = view.phase == GamePhase.PLAYING && view.activePlayerId == myPlayerId
    val revealedIds = remember(view.currentReveals) { view.currentReveals.map { it.card.id }.toSet() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(NanaColors.WashiBg)) {
        val isMobile = maxWidth < 600.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Compact Responsive Top Status Header
            Surface(
                color = NanaColors.PaperSurface,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, NanaColors.BorderWarm),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isMobile) 10.dp else 14.dp, vertical = if (isMobile) 6.dp else 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isMobile) 5.dp else 8.dp),
                    ) {
                        Text(
                            text = "Nana",
                            fontSize = if (isMobile) 16.sp else 18.sp,
                            fontWeight = FontWeight.Black,
                            color = NanaColors.GoldSeven,
                        )
                        if (!isMobile) {
                            TagChip(view.mode.shortTitleZh, NanaColors.GoldSevenBg, NanaColors.GoldSeven)
                        }
                        TagChip(
                            text = if (isMobile) "R${view.turnNumber}" else "第 ${view.turnNumber} 回合",
                            bg = NanaColors.TableMat,
                            fg = NanaColors.InkDark,
                        )
                        if (!isSoloMode) {
                            OutlinedButton(
                                onClick = {
                                    val url = buildInviteUrl(view.roomCode)
                                    copyTextToClipboard(url)
                                    onCopiedInvite("已复制房间 ${view.roomCode} 邀请链接")
                                },
                                contentPadding = PaddingValues(horizontal = if (isMobile) 6.dp else 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(if (isMobile) 26.dp else 28.dp),
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = if (isMobile) "${view.roomCode}·复制" else "房间 ${view.roomCode} · 复制",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isMobile) 4.dp else 6.dp),
                    ) {
                        OutlinedButton(
                            onClick = onShowRules,
                            contentPadding = PaddingValues(horizontal = if (isMobile) 7.dp else 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(if (isMobile) 26.dp else 28.dp),
                            colors = NanaButtonStyles.secondary(),
                            border = NanaButtonStyles.secondaryBorder(),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text("规则", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = onLeave,
                            contentPadding = PaddingValues(horizontal = if (isMobile) 6.dp else 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(if (isMobile) 26.dp else 28.dp),
                        ) {
                            Text("退出", fontSize = 11.sp, color = NanaColors.AlertRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Main scrollable tabletop body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isMobile) 8.dp else 14.dp, vertical = if (isMobile) 8.dp else 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isMobile) 8.dp else 10.dp),
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isMobile) 8.dp else 10.dp),
                ) {
                    if (errorBanner != null) BannerStrip(errorBanner, isError = true)
                    else if (infoBanner != null) BannerStrip(infoBanner, isError = false)

                    // 2. Turn Banner / Phase Callout
                    TurnCalloutBanner(
                        view = view,
                        myPlayerId = myPlayerId,
                        isMyTurn = isMyTurn,
                        isMobile = isMobile,
                        activePlayerName = activePlayer?.nickname ?: "",
                        onConfirmResolution = onConfirmResolution,
                    )

                    // 3. Opponents Seat Strip
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(if (isMobile) 8.dp else 10.dp),
                    ) {
                        opponents.forEach { opp ->
                            OpponentSeatCard(
                                player = opp,
                                isActiveTurn = opp.playerId == view.activePlayerId && view.phase != GamePhase.FINISHED,
                                canInteract = isMyTurn && opp.remainingHandCount > 0,
                                isMobile = isMobile,
                                maxCardValue = view.maxCardValue,
                                phase = view.phase,
                                onRevealMin = { onReveal(RevealAction.RevealHandMin(opp.playerId)) },
                                onRevealMax = { onReveal(RevealAction.RevealHandMax(opp.playerId)) },
                            )
                        }
                    }

                    // 4. Center Table Mat (Center Cards + Current Reveal Tray)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(if (isMobile) 14.dp else 18.dp),
                        color = NanaColors.TableMat,
                        border = BorderStroke(2.dp, NanaColors.TableMatBorder),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = if (isMobile) 8.dp else 14.dp, vertical = if (isMobile) 10.dp else 14.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isMobile) 8.dp else 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Current turn 3-slot revealed cards tray
                            if (view.phase != GamePhase.FINISHED) {
                                CurrentRevealsStrip(
                                    reveals = view.currentReveals,
                                    phase = view.phase,
                                    maxCardValue = view.maxCardValue,
                                    isMobile = isMobile,
                                )
                            }

                            Text(
                                text = if (isMyTurn) "桌面中央暗牌（点击翻开，每回合翻满 3 次）" else "桌面中央暗牌",
                                fontSize = if (isMobile) 11.sp else 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NanaColors.InkMuted,
                                textAlign = TextAlign.Center,
                            )

                            // Dynamically-sized Responsive Grid of Center Cards with full 3D Flip Animation!
                            val hasCurrentMismatch = view.currentReveals.map { it.card.value }.distinct().size > 1
                            val slots = view.centerSlots
                            val cols = if (slots.size <= 6) 3 else if (slots.size <= 8) 4 else 5
                            val rows = slots.chunked(cols)

                            BoxWithConstraints(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                val gap = if (isMobile) 5.dp else 8.dp
                                val computedW = ((maxWidth - gap * (cols - 1)) / cols).coerceIn(50.dp, 74.dp)
                                val computedH = (computedW * 1.38f).coerceIn(70.dp, 102.dp)

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(gap),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    rows.forEach { rowSlots ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(gap),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            rowSlots.forEach { slot ->
                                                val label = "#${slot.slotIndex + 1}"
                                                val revealed = slot.revealedCard
                                                if (slot.isEmpty) {
                                                    NanaEmptySlot(slotLabel = label, width = computedW, height = computedH)
                                                } else {
                                                    val hl = when {
                                                        view.phase == GamePhase.RESOLVING_MISMATCH -> CardHighlightState.MISMATCH
                                                        view.phase == GamePhase.RESOLVING_TRIO -> CardHighlightState.TRIO_SUCCESS
                                                        view.phase == GamePhase.FINISHED -> CardHighlightState.NORMAL
                                                        hasCurrentMismatch -> CardHighlightState.MISMATCH
                                                        else -> CardHighlightState.ACTIVE_MATCH
                                                    }
                                                    key(slot.slotIndex) {
                                                        NanaFlippableCenterCard(
                                                            slotLabel = label,
                                                            revealedValue = revealed?.value,
                                                            maxCardValue = view.maxCardValue,
                                                            width = computedW,
                                                            height = computedH,
                                                            highlight = hl,
                                                            playable = isMyTurn && revealed == null,
                                                            onClick = { onReveal(RevealAction.RevealCenter(slot.slotIndex)) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Bottom Personal Hand Dock + Quick Emotes
            if (me != null) {
                MyHandDock(
                    me = me,
                    view = view,
                    isMyTurn = isMyTurn,
                    isMobile = isMobile,
                    revealedIds = revealedIds,
                    onRevealMin = { onReveal(RevealAction.RevealHandMin(me.playerId)) },
                    onRevealMax = { onReveal(RevealAction.RevealHandMax(me.playerId)) },
                    onSendEmote = onSendEmote,
                )
            }
        }

        // Floating emotes toast (top-right)
        if (emotes.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = if (isMobile) 46.dp else 56.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                emotes.forEach { ev ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = NanaColors.PaperSurface,
                        border = BorderStroke(1.5.dp, NanaColors.GoldSeven),
                        shadowElevation = 4.dp,
                    ) {
                        PlayerText(
                            text = "${ev.emote.glyph} ${ev.nickname}: ${ev.emote.labelZh}",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            fontSize = if (isMobile) 11.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NanaColors.InkDark,
                            singleLine = true,
                        )
                    }
                }
            }
        }

        // Victory Celebration Overlay
        if (view.phase == GamePhase.FINISHED) {
            CompositionLocalProvider(LocalPlayerTextVisible provides !isOverlayOpen) {
                VictoryOverlay(
                    view = view,
                    isHost = view.hostPlayerId == myPlayerId || isSoloMode,
                    isSoloMode = isSoloMode,
                    isMobile = isMobile,
                    onPlayAgain = onPlayAgain,
                    onReturnToLobby = onReturnToLobby,
                    onLeave = onLeave,
                )
            }
        }
    }
}

@Composable
private fun TurnCalloutBanner(
    view: ProjectedNanaView,
    myPlayerId: String,
    isMyTurn: Boolean,
    isMobile: Boolean,
    activePlayerName: String,
    onConfirmResolution: () -> Unit,
) {
    val isResolving = view.phase == GamePhase.RESOLVING_MISMATCH || view.phase == GamePhase.RESOLVING_TRIO
    val bg = when (view.phase) {
        GamePhase.RESOLVING_MISMATCH -> NanaColors.AlertRedBg
        GamePhase.RESOLVING_TRIO -> NanaColors.GoldSevenBg
        GamePhase.FINISHED -> NanaColors.GoldSevenBg
        else -> if (isMyTurn) NanaColors.SageBg else NanaColors.PaperSurface
    }
    val border = when (view.phase) {
        GamePhase.RESOLVING_MISMATCH -> NanaColors.AlertRed
        GamePhase.RESOLVING_TRIO, GamePhase.FINISHED -> NanaColors.GoldSeven
        else -> if (isMyTurn) NanaColors.SageGreen else NanaColors.BorderWarm
    }
    val fg = when (view.phase) {
        GamePhase.RESOLVING_MISMATCH -> NanaColors.AlertRed
        GamePhase.RESOLVING_TRIO, GamePhase.FINISHED -> NanaColors.GoldSeven
        else -> if (isMyTurn) NanaColors.SageGreen else NanaColors.InkDark
    }

    val hasMismatchInTurn = view.currentReveals.map { it.card.value }.distinct().size > 1
    val message = when (view.phase) {
        GamePhase.RESOLVING_MISMATCH -> {
            val nums = view.currentReveals.joinToString(" · ") { "${it.card.value}" }
            "$activePlayerName 翻出【$nums】（未凑成三连，请全体确认）"
        }
        GamePhase.RESOLVING_TRIO -> {
            val v = view.currentReveals.firstOrNull()?.card?.value ?: 0
            "太棒了！$activePlayerName 集齐三张【$v】！（全体确认后继续）"
        }
        GamePhase.FINISHED -> {
            "对局结束！${view.winnerNickname ?: ""} 获胜 — ${view.winReason?.labelZh.orEmpty()}"
        }
        else -> {
            val stepNum = (view.currentReveals.size + 1).coerceAtMost(3)
            val target = view.expectedMatchValue
            if (isMyTurn) {
                when {
                    target == null -> "第 1/3 翻 · 轮到你了！翻桌面暗牌或任意玩家最小/最大牌"
                    hasMismatchInTurn -> {
                        val nums = view.currentReveals.joinToString(" / ") { "${it.card.value}" }
                        "第 $stepNum/3 翻 · 已翻 $nums（数字不同），完成第 3 翻探牌记位！"
                    }
                    else -> "第 $stepNum/3 翻 · 继续找【$target】！（差 ${3 - view.currentReveals.size} 张成三连）"
                }
            } else {
                when {
                    target == null -> "等待 $activePlayerName 进行第 1/3 翻..."
                    hasMismatchInTurn -> "$activePlayerName 正在进行第 $stepNum/3 翻（探牌记位）..."
                    else -> "$activePlayerName 正在寻找【$target】（第 $stepNum/3 翻）..."
                }
            }
        }
    }

    val requiredHumans = view.players.filter { !it.isBot && it.isConnected }
    val iConfirmed = myPlayerId in view.resolutionConfirmedPlayerIds
    val waitingNames = requiredHumans
        .filter { it.playerId !in view.resolutionConfirmedPlayerIds }
        .map { it.nickname }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.8.dp, border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isMobile) 10.dp else 14.dp, vertical = if (isMobile) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (isMobile) {
                PlayerText(
                    text = message,
                    color = fg,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (isResolving) {
                    if (!iConfirmed) {
                        Button(
                            onClick = onConfirmResolution,
                            modifier = Modifier.fillMaxWidth().height(38.dp).tactileSelectAnimation(enabled = true),
                            colors = NanaButtonStyles.primary(
                                if (view.phase == GamePhase.RESOLVING_MISMATCH) NanaColors.AlertRed else NanaColors.GoldSeven
                            ),
                            shape = RoundedCornerShape(9.dp),
                        ) {
                            val actionText = if (view.phase == GamePhase.RESOLVING_MISMATCH) {
                                "✓ 我已看清，进入下一回合"
                            } else {
                                "✓ 确认三连，继续下一回合"
                            }
                            Text(actionText, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(9.dp),
                            color = NanaColors.SageBg,
                            border = BorderStroke(1.2.dp, NanaColors.SageGreen),
                        ) {
                            PlayerText(
                                text = "✓ 你已确认（等待 ${waitingNames.joinToString("、")}）",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                color = NanaColors.SageGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerText(
                        text = message,
                        modifier = Modifier.weight(1f),
                        color = fg,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (isResolving) {
                        Spacer(Modifier.width(10.dp))
                        if (!iConfirmed) {
                            Button(
                                onClick = onConfirmResolution,
                                modifier = Modifier.tactileSelectAnimation(enabled = true),
                                colors = NanaButtonStyles.primary(
                                    if (view.phase == GamePhase.RESOLVING_MISMATCH) NanaColors.AlertRed else NanaColors.GoldSeven
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                shape = RoundedCornerShape(9.dp),
                            ) {
                                val actionText = if (view.phase == GamePhase.RESOLVING_MISMATCH) {
                                    "✓ 我已看清，继续"
                                } else {
                                    "✓ 确认三连，继续"
                                }
                                Text(actionText, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        } else {
                            Surface(
                                modifier = Modifier.widthIn(max = 260.dp),
                                shape = RoundedCornerShape(9.dp),
                                color = NanaColors.SageBg,
                                border = BorderStroke(1.2.dp, NanaColors.SageGreen),
                            ) {
                                PlayerText(
                                    text = "✓ 你已确认（等待 ${waitingNames.joinToString("、")}）",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    color = NanaColors.SageGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            if (isResolving && requiredHumans.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("确认：", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkMuted)
                    requiredHumans.forEach { p ->
                        val ok = p.playerId in view.resolutionConfirmedPlayerIds
                        TagChip(
                            playerLabel = true,
                            text = if (ok) "✓ ${p.nickname}" else "... ${p.nickname}",
                            bg = if (ok) NanaColors.SageBg else NanaColors.PaperSurface,
                            fg = if (ok) NanaColors.SageGreen else NanaColors.InkMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OpponentSeatCard(
    player: PublicPlayerView,
    isActiveTurn: Boolean,
    canInteract: Boolean,
    isMobile: Boolean,
    maxCardValue: Int,
    phase: GamePhase,
    onRevealMin: () -> Unit,
    onRevealMax: () -> Unit,
) {
    val cardBg by animateColorAsState(
        targetValue = if (isActiveTurn) NanaColors.GoldSevenBg.copy(alpha = 0.65f) else NanaColors.PaperSurface,
        animationSpec = tween(250),
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isActiveTurn) NanaColors.GoldSeven else NanaColors.BorderWarm,
        animationSpec = tween(250),
    )
    Surface(
        modifier = if (isMobile) Modifier.width(166.dp) else Modifier.widthIn(min = 210.dp, max = 270.dp),
        shape = RoundedCornerShape(13.dp),
        color = cardBg,
        border = BorderStroke(
            width = if (isActiveTurn) 2.2.dp else 1.2.dp,
            color = cardBorder,
        ),
        shadowElevation = if (isActiveTurn) 4.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(if (isMobile) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isMobile) 6.dp else 8.dp),
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (player.isConnected) NanaColors.SageGreen else NanaColors.InkLight)
                    )
                    PlayerText(
                        text = player.nickname,
                        fontSize = if (isMobile) 12.sp else 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NanaColors.InkDark,
                        singleLine = true,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (player.isBot && !isMobile) TagChip("AI", NanaColors.CobaltBg, NanaColors.CobaltBlue)
                }
                Text(
                    text = "${player.remainingHandCount}张",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = NanaColors.InkMuted,
                )
            }

            // Claimed trios row
            if (player.claimedTrios.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    player.claimedTrios.forEach { t ->
                        NanaTrioBadge(value = t)
                    }
                }
            } else {
                Text("暂无三连", fontSize = 10.5.sp, color = NanaColors.InkLight)
            }

            // Visual revealed cards from this opponent (if any this turn)
            val revealedCards = player.revealedMinCards.map { it to "最小" } + player.revealedMaxCards.map { it to "最大" }
            if (revealedCards.isNotEmpty()) {
                val hl = when (phase) {
                    GamePhase.RESOLVING_MISMATCH -> CardHighlightState.MISMATCH
                    GamePhase.RESOLVING_TRIO -> CardHighlightState.TRIO_SUCCESS
                    else -> CardHighlightState.ACTIVE_MATCH
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    revealedCards.forEach { (card, tag) ->
                        key(card.id) {
                            NanaRevealFlipInCard(
                                cardId = card.id,
                                value = card.value,
                                maxCardValue = maxCardValue,
                                width = if (isMobile) 42.dp else 50.dp,
                                height = if (isMobile) 58.dp else 70.dp,
                                highlight = hl,
                                cornerTag = tag,
                            )
                        }
                    }
                }
            } else {
                // Miniature face-down hand fan indicator
                Row(horizontalArrangement = Arrangement.spacedBy(if (isMobile) 2.dp else 3.dp)) {
                    val shown = player.remainingHandCount.coerceAtMost(if (isMobile) 6 else 8)
                    repeat(shown) {
                        NanaFaceDownCard(
                            width = if (isMobile) 15.dp else 18.dp,
                            height = if (isMobile) 22.dp else 26.dp,
                        )
                    }
                    if (player.remainingHandCount == 0) {
                        Text("手牌已空", fontSize = 10.5.sp, color = NanaColors.InkLight)
                    }
                }
            }

            // Reveal Min / Reveal Max buttons with tactile select animation
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Button(
                    onClick = onRevealMin,
                    enabled = canInteract,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (isMobile) 28.dp else 32.dp)
                        .tactileSelectAnimation(enabled = canInteract),
                    contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp),
                    colors = NanaButtonStyles.primary(NanaColors.CobaltBlue),
                    shape = RoundedCornerShape(7.dp),
                ) {
                    Text(if (isMobile) "< 最小" else "< 翻最小", fontSize = if (isMobile) 10.5.sp else 11.5.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onRevealMax,
                    enabled = canInteract,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (isMobile) 28.dp else 32.dp)
                        .tactileSelectAnimation(enabled = canInteract),
                    contentPadding = PaddingValues(horizontal = 3.dp, vertical = 0.dp),
                    colors = NanaButtonStyles.primary(NanaColors.Terracotta),
                    shape = RoundedCornerShape(7.dp),
                ) {
                    Text(if (isMobile) "最大 >" else "翻最大 >", fontSize = if (isMobile) 10.5.sp else 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CurrentRevealsStrip(
    reveals: List<RevealedCard>,
    phase: GamePhase,
    maxCardValue: Int,
    isMobile: Boolean,
) {
    val hasMismatch = reveals.map { it.card.value }.distinct().size > 1
    val hl = when {
        phase == GamePhase.RESOLVING_MISMATCH -> CardHighlightState.MISMATCH
        phase == GamePhase.RESOLVING_TRIO -> CardHighlightState.TRIO_SUCCESS
        hasMismatch -> CardHighlightState.MISMATCH
        else -> CardHighlightState.ACTIVE_MATCH
    }
    val cardW = if (isMobile) 46.dp else 52.dp
    val cardH = if (isMobile) 64.dp else 72.dp
    val slotColW = if (isMobile) 68.dp else 76.dp

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(NanaColors.PaperSurface.copy(alpha = 0.88f))
            .padding(horizontal = if (isMobile) 10.dp else 14.dp, vertical = if (isMobile) 6.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isMobile) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isMobile) {
            Text("本回合翻牌：", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkMuted)
        }
        for (slotIdx in 0 until 3) {
            val r = reveals.getOrNull(slotIdx)
            if (r != null) {
                val srcText = when (val s = r.source) {
                    is RevealSource.FromCenter -> "桌面#${s.slotIndex + 1}"
                    is RevealSource.FromHand -> "${s.ownerNickname}${if (s.isMin) "最小" else "最大"}"
                }
                Column(
                    modifier = Modifier.width(slotColW),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    key(r.card.id) {
                        NanaRevealFlipInCard(
                            cardId = r.card.id,
                            value = r.card.value,
                            maxCardValue = maxCardValue,
                            width = cardW,
                            height = cardH,
                            highlight = hl,
                            cornerTag = "${slotIdx + 1}",
                        )
                    }
                    PlayerText(
                        text = srcText,
                        fontSize = 9.5.sp,
                        color = NanaColors.InkMuted,
                        singleLine = true,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val isNextSlot = slotIdx == reveals.size && phase == GamePhase.PLAYING
                Column(
                    modifier = Modifier.width(slotColW),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = cardW, height = cardH)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isNextSlot) NanaColors.GoldSevenBg.copy(alpha = 0.5f) else NanaColors.TableMatInner.copy(alpha = 0.4f))
                            .border(
                                width = if (isNextSlot) 1.6.dp else 1.dp,
                                color = if (isNextSlot) NanaColors.GoldSeven else NanaColors.TableMatBorder,
                                shape = RoundedCornerShape(10.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "第${slotIdx + 1}翻",
                            fontSize = 10.5.sp,
                            fontWeight = if (isNextSlot) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (isNextSlot) NanaColors.GoldSeven else NanaColors.InkLight,
                        )
                    }
                    Text(
                        text = if (isNextSlot) "待选择" else "—",
                        fontSize = 9.5.sp,
                        color = if (isNextSlot) NanaColors.GoldSeven else NanaColors.InkLight,
                    )
                }
            }
        }
    }
}

@Composable
private fun MyHandDock(
    me: PublicPlayerView,
    view: ProjectedNanaView,
    isMyTurn: Boolean,
    isMobile: Boolean,
    revealedIds: Set<String>,
    onRevealMin: () -> Unit,
    onRevealMax: () -> Unit,
    onSendEmote: (QuickEmote) -> Unit,
) {
    val fullHand = me.visibleHand.orEmpty()
    val unrevealedHand = fullHand.filterNot { it.id in revealedIds }
    val minCardId = unrevealedHand.firstOrNull()?.id
    val maxCardId = unrevealedHand.lastOrNull()?.id
    var showMobileEmotes by remember { mutableStateOf(false) }

    val targetHints = remember(me.claimedTrios, view.mode, view.maxCardValue) {
        if (view.mode == GameMode.SIMPLE_TRIO) {
            if (me.claimedTrios.size == 2) "再集齐任意 1 组三连或【7】即胜！" else "集齐 3 组三连或三张【7】即胜"
        } else {
            val partners = me.claimedTrios
                .flatMap { NanaRules.connectedNumbers(it, view.maxCardValue) }
                .distinct()
                .filterNot { it in me.claimedTrios }
                .sorted()
            if (partners.isNotEmpty()) {
                "听牌：凑齐 ${partners.joinToString(" / ") { "【$it】" }} 或【7】即胜！"
            } else {
                "凑齐三张【7】或两组和/差为 7 的三连即胜"
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = NanaColors.PaperSurface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.5.dp, if (isMyTurn) NanaColors.SageGreen else NanaColors.BorderWarm),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isMobile) 10.dp else 14.dp, vertical = if (isMobile) 6.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isMobile) 5.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isMobile) {
                // Mobile Dock Header: My Hand + Claimed Trios + Collapsible Emote Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "我的手牌",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NanaColors.InkDark,
                        )
                        if (me.claimedTrios.isNotEmpty()) {
                            me.claimedTrios.forEach { NanaTrioBadge(it) }
                        } else {
                            Text(
                                text = targetHints,
                                fontSize = 10.5.sp,
                                color = NanaColors.GoldSeven,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (showMobileEmotes) NanaColors.GoldSevenBg else NanaColors.PaperSoft,
                        border = BorderStroke(1.dp, if (showMobileEmotes) NanaColors.GoldSeven else NanaColors.BorderWarm),
                        onClick = { showMobileEmotes = !showMobileEmotes },
                    ) {
                        Text(
                            text = if (showMobileEmotes) "收起表情" else "互动表情",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NanaColors.InkDark,
                        )
                    }
                }

                if (me.claimedTrios.isNotEmpty()) {
                    Text(
                        text = targetHints,
                        fontSize = 10.5.sp,
                        color = NanaColors.GoldSeven,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                AnimatedVisibility(visible = showMobileEmotes) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        QuickEmote.entries.forEach { em ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = NanaColors.PaperSoft,
                                border = BorderStroke(1.dp, NanaColors.BorderWarm),
                                onClick = {
                                    onSendEmote(em)
                                    showMobileEmotes = false
                                },
                            ) {
                                Text(
                                    text = "[${em.glyph}] ${em.labelZh}",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 11.sp,
                                    color = NanaColors.InkDark,
                                )
                            }
                        }
                    }
                }

                // Full-width horizontal scrollable hand cards (6 cards visible at once!)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (fullHand.isEmpty()) {
                        Text("你的手牌已全部凑成三连！可继续翻桌面和对手的牌。", fontSize = 11.5.sp, color = NanaColors.InkMuted)
                    } else {
                        fullHand.forEach { card ->
                            val isRevealed = card.id in revealedIds
                            val isMin = card.id == minCardId
                            val isMax = card.id == maxCardId
                            val playable = isMyTurn && !isRevealed && (isMin || isMax)
                            val tag = when {
                                isRevealed -> "已亮"
                                isMin && isMax -> "唯一"
                                isMin -> "最小"
                                isMax -> "最大"
                                else -> null
                            }
                            val hl = when {
                                isRevealed -> CardHighlightState.ALREADY_REVEALED
                                playable -> CardHighlightState.PLAYABLE_END
                                else -> CardHighlightState.NORMAL
                            }
                            key(card.id) {
                                NanaFaceUpCard(
                                    value = card.value,
                                    maxCardValue = view.maxCardValue,
                                    width = 56.dp,
                                    height = 78.dp,
                                    highlight = hl,
                                    cornerTag = tag,
                                    enabled = playable,
                                    lifted = isRevealed,
                                    onClick = {
                                        if (isMin) onRevealMin() else if (isMax) onRevealMax()
                                    },
                                )
                            }
                        }
                    }
                }

                // Thumb-friendly 2-button bar underneath the hand
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onRevealMin,
                        enabled = isMyTurn && unrevealedHand.isNotEmpty(),
                        modifier = Modifier.weight(1f).height(34.dp).tactileSelectAnimation(enabled = isMyTurn && unrevealedHand.isNotEmpty()),
                        colors = NanaButtonStyles.primary(NanaColors.CobaltBlue),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(9.dp),
                    ) {
                        Text("< 亮自己最小", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onRevealMax,
                        enabled = isMyTurn && unrevealedHand.isNotEmpty(),
                        modifier = Modifier.weight(1f).height(34.dp).tactileSelectAnimation(enabled = isMyTurn && unrevealedHand.isNotEmpty()),
                        colors = NanaButtonStyles.primary(NanaColors.Terracotta),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(9.dp),
                    ) {
                        Text("亮自己最大 >", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                // Desktop Dock Header
                Row(
                    modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "我的手牌（已从小到大排序）",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NanaColors.InkDark,
                        )
                        if (me.claimedTrios.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                me.claimedTrios.forEach { NanaTrioBadge(it) }
                            }
                        }
                        Text(
                            text = targetHints,
                            fontSize = 11.5.sp,
                            color = NanaColors.GoldSeven,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        QuickEmote.entries.forEach { em ->
                            Surface(
                                modifier = Modifier.clip(CircleShape),
                                color = NanaColors.PaperSoft,
                                border = BorderStroke(1.dp, NanaColors.BorderWarm),
                                onClick = { onSendEmote(em) },
                            ) {
                                Text(
                                    text = em.glyph,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NanaColors.InkDark,
                                )
                            }
                        }
                    }
                }

                // Desktop Hand cards row + side Min/Max buttons
                Row(
                    modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onRevealMin,
                        enabled = isMyTurn && unrevealedHand.isNotEmpty(),
                        modifier = Modifier.tactileSelectAnimation(enabled = isMyTurn && unrevealedHand.isNotEmpty()),
                        colors = NanaButtonStyles.primary(NanaColors.CobaltBlue),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("亮自己\n最小 <", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }

                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (fullHand.isEmpty()) {
                            Text("你的手牌已全部凑成三连！仍可翻开桌面和对手的牌继续游戏。", fontSize = 12.sp, color = NanaColors.InkMuted)
                        } else {
                            fullHand.forEach { card ->
                                val isRevealed = card.id in revealedIds
                                val isMin = card.id == minCardId
                                val isMax = card.id == maxCardId
                                val playable = isMyTurn && !isRevealed && (isMin || isMax)
                                val tag = when {
                                    isRevealed -> "已亮"
                                    isMin && isMax -> "唯一"
                                    isMin -> "最小"
                                    isMax -> "最大"
                                    else -> null
                                }
                                val hl = when {
                                    isRevealed -> CardHighlightState.ALREADY_REVEALED
                                    playable -> CardHighlightState.PLAYABLE_END
                                    else -> CardHighlightState.NORMAL
                                }
                                key(card.id) {
                                    NanaFaceUpCard(
                                        value = card.value,
                                        maxCardValue = view.maxCardValue,
                                        width = 68.dp,
                                        height = 96.dp,
                                        highlight = hl,
                                        cornerTag = tag,
                                        enabled = playable,
                                        lifted = isRevealed,
                                        onClick = {
                                            if (isMin) onRevealMin() else if (isMax) onRevealMax()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onRevealMax,
                        enabled = isMyTurn && unrevealedHand.isNotEmpty(),
                        modifier = Modifier.tactileSelectAnimation(enabled = isMyTurn && unrevealedHand.isNotEmpty()),
                        colors = NanaButtonStyles.primary(NanaColors.Terracotta),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("> 亮自己\n最大", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }

            OpenSourceFooter(compact = true)
        }
    }
}

@Composable
private fun VictoryOverlay(
    view: ProjectedNanaView,
    isHost: Boolean,
    isSoloMode: Boolean,
    isMobile: Boolean,
    onPlayAgain: () -> Unit,
    onReturnToLobby: () -> Unit,
    onLeave: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x88241A13)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .padding(if (isMobile) 14.dp else 24.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = NanaColors.PaperSurface,
            border = BorderStroke(3.dp, NanaColors.GoldSeven),
            shadowElevation = 16.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(if (isMobile) 16.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = NanaColors.GoldSevenBg,
                    border = BorderStroke(2.dp, NanaColors.GoldSeven),
                ) {
                    Text(
                        text = "★",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = if (isMobile) 26.sp else 32.sp,
                        fontWeight = FontWeight.Black,
                        color = NanaColors.GoldSeven,
                    )
                }
                PlayerText(
                    text = "${view.winnerNickname ?: "冠军"} 获胜！",
                    fontSize = if (isMobile) 20.sp else 24.sp,
                    fontWeight = FontWeight.Black,
                    color = NanaColors.GoldSeven,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = view.winReason?.labelZh.orEmpty(),
                    fontSize = if (isMobile) 13.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = NanaColors.InkDark,
                    textAlign = TextAlign.Center,
                )

                if (view.winningTrioValues.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        view.winningTrioValues.forEach { v ->
                            NanaFaceUpCard(
                                value = v,
                                maxCardValue = view.maxCardValue,
                                width = if (isMobile) 58.dp else 68.dp,
                                height = if (isMobile) 82.dp else 96.dp,
                                highlight = CardHighlightState.TRIO_SUCCESS,
                                cornerTag = "×3",
                            )
                        }
                    }
                }

                // All players' trios summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NanaColors.PaperSoft)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("本局三连战绩（共 ${view.turnNumber} 回合）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkMuted)
                    view.players.forEach { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerText(
                                text = p.nickname + if (p.playerId == view.winnerId) " ★" else "",
                                fontSize = 13.sp,
                                fontWeight = if (p.playerId == view.winnerId) FontWeight.ExtraBold else FontWeight.Medium,
                                color = if (p.playerId == view.winnerId) NanaColors.GoldSeven else NanaColors.InkDark,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (p.claimedTrios.isEmpty()) {
                                    Text("0 组", fontSize = 12.sp, color = NanaColors.InkLight)
                                } else {
                                    p.claimedTrios.forEach { t ->
                                        NanaTrioBadge(t, highlighted = p.playerId == view.winnerId && t in view.winningTrioValues)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isHost) {
                        Button(
                            onClick = onPlayAgain,
                            modifier = Modifier.weight(1f).height(44.dp),
                            colors = NanaButtonStyles.primary(NanaColors.Terracotta),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("再来一局！", fontWeight = FontWeight.ExtraBold)
                        }
                        if (!isSoloMode) {
                            OutlinedButton(
                                onClick = onReturnToLobby,
                                modifier = Modifier.weight(1f).height(44.dp),
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("回准备厅", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Text(
                            text = "等待房主开启下一局...",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            color = NanaColors.InkMuted,
                            fontSize = 13.sp,
                        )
                    }
                }
                TextButton(onClick = onLeave) {
                    Text("返回首页大厅", color = NanaColors.InkMuted, fontSize = 12.5.sp)
                }
            }
        }
    }
}
