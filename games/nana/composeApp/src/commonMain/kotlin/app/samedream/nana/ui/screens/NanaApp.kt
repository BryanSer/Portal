package app.samedream.nana.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.nana.core.model.GameMode
import app.samedream.nana.core.model.GamePhase
import app.samedream.nana.protocol.GlobalStatsResponse
import app.samedream.nana.ui.components.CardHighlightState
import app.samedream.nana.ui.components.NanaFaceUpCard
import app.samedream.nana.ui.components.tactileSelectAnimation
import app.samedream.nana.ui.platform.WebHtmlBlock
import app.samedream.nana.ui.platform.LocalPlayerTextVisible
import app.samedream.nana.ui.platform.NicknameInput
import app.samedream.nana.ui.platform.buildAgentGuideUrl
import app.samedream.nana.ui.platform.defaultServerBaseUrl
import app.samedream.nana.ui.platform.openExternalUrl
import app.samedream.nana.ui.session.NanaSessionController
import app.samedream.nana.ui.theme.NanaButtonStyles
import app.samedream.nana.ui.theme.NanaColors
import app.samedream.nana.ui.theme.NanaTheme
import app.samedream.platform.web.PortalHeader

@Composable
fun NanaApp(
    initialJoinRoomCode: String? = null,
) {
    NanaTheme {
        val scope = rememberCoroutineScope()
        val controller = remember { NanaSessionController(scope) }
        val uiState by controller.state.collectAsState()
        val serverBaseUrl = remember { defaultServerBaseUrl() }
        var showRules by remember { mutableStateOf(false) }

        LaunchedEffect(serverBaseUrl) {
            controller.recordSitePvAndLoadStats(serverBaseUrl)
        }

        val view = uiState.view
        val showTableText = !showRules && view?.phase != GamePhase.FINISHED
        CompositionLocalProvider(LocalPlayerTextVisible provides showTableText) {
            when {
                view == null -> HomeLobbyScreen(
                    initialJoinRoomCode = initialJoinRoomCode,
                    savedNickname = remember { controller.loadSavedNickname() },
                    savedSessionRoomCode = uiState.savedSession?.roomCode,
                    globalStats = uiState.globalStats,
                    isConnecting = uiState.isConnecting,
                    errorBanner = uiState.errorBanner,
                    onCreateOnline = { nick, mode ->
                        controller.createOnlineRoom(serverBaseUrl, nick, mode)
                    },
                    onJoinOnline = { code, nick, takeover ->
                        controller.joinOnlineRoom(serverBaseUrl, code, nick, takeover)
                    },
                    onReconnectSaved = {
                        controller.reconnectSavedSession(serverBaseUrl)
                    },
                    onDismissSaved = {
                        controller.clearSavedSession()
                    },
                    onStartSolo = { nick, playerCount, mode ->
                        controller.startSoloPractice(nick, playerCount, mode)
                    },
                    onShowRules = { showRules = true },
                    isOverlayOpen = showRules,
                )

                view.phase == GamePhase.LOBBY -> WaitingRoomScreen(
                    view = view,
                    myPlayerId = uiState.myPlayerId,
                    errorBanner = uiState.errorBanner,
                    infoBanner = uiState.infoBanner,
                    onToggleReady = controller::setReady,
                    onUpdateSettings = controller::updateSettings,
                    onAddBot = controller::addBot,
                    onRemoveBot = controller::removeBot,
                    onStartGame = controller::startGame,
                    onLeave = controller::leaveRoom,
                    onCopiedInvite = controller::showInfo,
                    onShowRules = { showRules = true },
                )

                else -> GamePlayScreen(
                    view = view,
                    myPlayerId = uiState.myPlayerId,
                    isSoloMode = uiState.isSoloMode,
                    isOverlayOpen = showRules,
                    errorBanner = uiState.errorBanner,
                    infoBanner = uiState.infoBanner,
                    emotes = uiState.emotes,
                    onReveal = controller::revealCard,
                    onConfirmResolution = controller::confirmResolution,
                    onSendEmote = controller::sendEmote,
                    onPlayAgain = controller::startGame,
                    onReturnToLobby = controller::returnToLobby,
                    onLeave = controller::leaveRoom,
                    onShowRules = { showRules = true },
                    onCopiedInvite = controller::showInfo,
                )
            }
        }

        if (showRules) {
            RulesDialog(onDismiss = { showRules = false })
        }
    }
}

@Composable
private fun HomeLobbyScreen(
    initialJoinRoomCode: String?,
    savedNickname: String,
    savedSessionRoomCode: String?,
    globalStats: GlobalStatsResponse?,
    isConnecting: Boolean,
    errorBanner: String?,
    onCreateOnline: (String, GameMode) -> Unit,
    onJoinOnline: (String, String, Boolean) -> Unit,
    onReconnectSaved: () -> Unit,
    onDismissSaved: () -> Unit,
    onStartSolo: (String, Int, GameMode) -> Unit,
    onShowRules: () -> Unit,
    isOverlayOpen: Boolean = false,
) {
    var nickname by remember { mutableStateOf(savedNickname) }
    var joinCode by remember { mutableStateOf(initialJoinRoomCode.orEmpty()) }
    var onlineMode by remember { mutableStateOf(GameMode.CLASSIC_NANA) }
    var soloMode by remember { mutableStateOf(GameMode.CLASSIC_NANA) }
    var soloPlayers by remember { mutableStateOf(3) }
    var takeoverOffline by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(NanaColors.WashiBg),
    ) {
        val isMobile = maxWidth < 600.dp
        val isWide = maxWidth >= 680.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isMobile) 12.dp else 20.dp, vertical = if (isMobile) 14.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isMobile) 12.dp else 18.dp),
            ) {
                PortalHeader(showLink = !isOverlayOpen) {
                    // Hero fan of 2 - 7 - 5 cards
                    Box(
                        modifier = Modifier.height(if (isMobile) 100.dp else 126.dp).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val sideW = if (isMobile) 60.dp else 74.dp
                        val sideH = if (isMobile) 84.dp else 104.dp
                        val midW = if (isMobile) 66.dp else 82.dp
                        val midH = if (isMobile) 92.dp else 114.dp
                        val offsetX = if (isMobile) 50.dp else 62.dp
                        NanaFaceUpCard(
                            value = 2,
                            width = sideW,
                            height = sideH,
                            modifier = Modifier.offset(x = -offsetX, y = 6.dp).rotate(-11f),
                        )
                        NanaFaceUpCard(
                            value = 5,
                            width = sideW,
                            height = sideH,
                            modifier = Modifier.offset(x = offsetX, y = 6.dp).rotate(11f),
                        )
                        NanaFaceUpCard(
                            value = 7,
                            width = midW,
                            height = midH,
                            highlight = CardHighlightState.TRIO_SUCCESS,
                            modifier = Modifier.offset(y = (-4).dp),
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Nana · 七巧记忆",
                        fontSize = if (isMobile) 24.sp else 30.sp,
                        fontWeight = FontWeight.Black,
                        color = NanaColors.InkDark,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        text = "经典推理记忆桌游 Web 联机版 · 支持 2–6 人在线对战与 AI 演练",
                        fontSize = if (isMobile) 12.sp else 13.5.sp,
                        color = NanaColors.InkMuted,
                        textAlign = TextAlign.Center,
                    )
                }

                GlobalStatsBar(
                    stats = globalStats,
                    isMobile = isMobile,
                )

                // Reconnect banner if previous session exists
                if (savedSessionRoomCode != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = NanaColors.GoldSevenBg,
                        border = BorderStroke(1.8.dp, NanaColors.GoldSeven),
                    ) {
                        if (isMobile) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "检测到上次联机房间 $savedSessionRoomCode，可一键断点重连",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NanaColors.InkDark,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = onReconnectSaved,
                                        enabled = !isConnecting,
                                        modifier = Modifier.weight(1f),
                                        colors = NanaButtonStyles.primary(NanaColors.GoldSeven),
                                        shape = RoundedCornerShape(9.dp),
                                    ) {
                                        Text("重连房间", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    }
                                    OutlinedButton(
                                        onClick = onDismissSaved,
                                        colors = NanaButtonStyles.secondary(),
                                        border = NanaButtonStyles.secondaryBorder(),
                                        shape = RoundedCornerShape(9.dp),
                                    ) {
                                        Text("忽略", color = NanaColors.InkMuted, fontSize = 12.sp)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "检测到上次联机房间 $savedSessionRoomCode，可一键断点重连",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NanaColors.InkDark,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onReconnectSaved,
                                        enabled = !isConnecting,
                                        colors = NanaButtonStyles.primary(NanaColors.GoldSeven),
                                        shape = RoundedCornerShape(9.dp),
                                    ) {
                                        Text("重连房间", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    }
                                    TextButton(onClick = onDismissSaved) {
                                        Text("忽略", color = NanaColors.InkMuted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (errorBanner != null) {
                    BannerStrip(errorBanner, isError = true)
                }

                // Nickname bar + Rules & Agent buttons (stacked on mobile so text field stays full-width!)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = NanaColors.PaperSurface,
                    border = BorderStroke(1.5.dp, NanaColors.BorderWarm),
                ) {
                    if (isMobile) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            NicknameInput(
                                value = nickname,
                                onValueChange = { if (it.length <= 14) nickname = it },
                                isVisible = !isOverlayOpen,
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onShowRules,
                                    modifier = Modifier.weight(1f).height(42.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    colors = NanaButtonStyles.secondary(),
                                    border = NanaButtonStyles.secondaryBorder(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("玩法说明", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                                OutlinedButton(
                                    onClick = { openExternalUrl(buildAgentGuideUrl()) },
                                    modifier = Modifier.weight(1f).height(42.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    colors = NanaButtonStyles.secondary(),
                                    border = NanaButtonStyles.secondaryBorder(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Agent 接口", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = NanaColors.SageGreen)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NicknameInput(
                                value = nickname,
                                onValueChange = { if (it.length <= 14) nickname = it },
                                isVisible = !isOverlayOpen,
                                modifier = Modifier.weight(1f).height(56.dp),
                            )
                            OutlinedButton(
                                onClick = onShowRules,
                                modifier = Modifier.height(52.dp),
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("玩法说明", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            OutlinedButton(
                                onClick = { openExternalUrl(buildAgentGuideUrl()) },
                                modifier = Modifier.height(52.dp),
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Agent 接口", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = NanaColors.SageGreen)
                            }
                        }
                    }
                }

                // Highlighted Join Card when opened via invite link
                if (!initialJoinRoomCode.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = NanaColors.SageBg,
                        border = BorderStroke(2.dp, NanaColors.SageGreen),
                    ) {
                        if (isMobile) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "收到好友房间邀请：${initialJoinRoomCode.uppercase()}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NanaColors.SageGreen,
                                )
                                Text("输入上方昵称后，点击按钮直接落座！", fontSize = 12.sp, color = NanaColors.InkMuted)
                                Button(
                                    onClick = { onJoinOnline(joinCode, nickname, takeoverOffline) },
                                    enabled = !isConnecting,
                                    modifier = Modifier.fillMaxWidth().height(44.dp),
                                    colors = NanaButtonStyles.primary(NanaColors.SageGreen),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(if (isConnecting) "加入中..." else "立即加入房间", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "收到好友房间邀请：${initialJoinRoomCode.uppercase()}",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NanaColors.SageGreen,
                                    )
                                    Text("输入昵称后点击右侧按钮直接落座！", fontSize = 12.5.sp, color = NanaColors.InkMuted)
                                }
                                Button(
                                    onClick = { onJoinOnline(joinCode, nickname, takeoverOffline) },
                                    enabled = !isConnecting,
                                    colors = NanaButtonStyles.primary(NanaColors.SageGreen),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(if (isConnecting) "加入中..." else "立即加入房间", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }

                // Two main panels: Online Multiplayer + Solo AI Practice
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        OnlineMultiplayerCard(
                            modifier = Modifier.weight(1f),
                            joinCode = joinCode,
                            onJoinCodeChange = { joinCode = it.uppercase().take(8) },
                            selectedMode = onlineMode,
                            onSelectMode = { onlineMode = it },
                            takeoverOffline = takeoverOffline,
                            onTakeoverChange = { takeoverOffline = it },
                            isConnecting = isConnecting,
                            onCreate = { onCreateOnline(nickname, onlineMode) },
                            onJoin = { onJoinOnline(joinCode, nickname, takeoverOffline) },
                        )
                        SoloAiPracticeCard(
                            modifier = Modifier.weight(1f),
                            selectedPlayers = soloPlayers,
                            onSelectPlayers = { soloPlayers = it },
                            selectedMode = soloMode,
                            onSelectMode = { soloMode = it },
                            onStartSolo = { onStartSolo(nickname, soloPlayers, soloMode) },
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OnlineMultiplayerCard(
                            modifier = Modifier.fillMaxWidth(),
                            joinCode = joinCode,
                            onJoinCodeChange = { joinCode = it.uppercase().take(8) },
                            selectedMode = onlineMode,
                            onSelectMode = { onlineMode = it },
                            takeoverOffline = takeoverOffline,
                            onTakeoverChange = { takeoverOffline = it },
                            isConnecting = isConnecting,
                            onCreate = { onCreateOnline(nickname, onlineMode) },
                            onJoin = { onJoinOnline(joinCode, nickname, takeoverOffline) },
                        )
                        SoloAiPracticeCard(
                            modifier = Modifier.fillMaxWidth(),
                            selectedPlayers = soloPlayers,
                            onSelectPlayers = { soloPlayers = it },
                            selectedMode = soloMode,
                            onSelectMode = { soloMode = it },
                            onStartSolo = { onStartSolo(nickname, soloPlayers, soloMode) },
                        )
                    }
                }

                if (!isOverlayOpen) {
                    NativeTributeFooter(
                        isMobile = isMobile,
                        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                    )
                } else {
                    Spacer(Modifier.height(if (isMobile) 72.dp else 56.dp))
                }
            }
        }
    }
}

@Composable
private fun NativeTributeFooter(
    isMobile: Boolean,
    modifier: Modifier = Modifier,
) {
    val html = remember {
        """
        <div style="text-align:center;font-size:12px;line-height:1.65;color:#7A6656;padding:2px 4px;">
          <div>致敬实体桌游《Nana / Trio》（设计师：<strong style="color:#2F241D;">宮野華也</strong> Kaya Miyano）· 基于 Kotlin Multiplatform + Compose WebAssembly 构建</div>
          <div style="margin-top:3px;">
            <a href="$NANA_GITHUB_URL" target="_blank" rel="noopener noreferrer" style="color:#2F64A6;font-weight:700;text-decoration:none;">GitHub: BryanSer/Portal</a>
            <span style="margin:0 8px;color:#978475;">·</span>
            <a href="$NANA_LICENSE_URL" target="_blank" rel="noopener noreferrer" style="color:#6B594B;font-weight:700;text-decoration:none;">开源协议：CC BY-SA 4.0</a>
          </div>
        </div>
        """.trimIndent()
    }
    WebHtmlBlock(
        html = html,
        modifier = modifier
            .fillMaxWidth()
            .height(if (isMobile) 76.dp else 54.dp),
    )
}

internal const val NANA_GITHUB_URL = "https://github.com/BryanSer/Portal/tree/main/games/nana"
internal const val NANA_LICENSE_URL = "https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans"

private fun formatStatCount(value: Long): String {
    val s = value.coerceAtLeast(0L).toString()
    if (s.length <= 3) return s
    val out = StringBuilder()
    for (i in s.indices) {
        if (i > 0 && (s.length - i) % 3 == 0) out.append(',')
        out.append(s[i])
    }
    return out.toString()
}

@Composable
private fun GlobalStatsBar(
    stats: GlobalStatsResponse?,
    isMobile: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        color = NanaColors.PaperSoft,
        border = BorderStroke(1.2.dp, NanaColors.TableMatBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isMobile) 8.dp else 18.dp, vertical = if (isMobile) 8.dp else 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatMetricItem(
                label = "网站访问 PV",
                valueText = stats?.let { formatStatCount(it.sitePv) } ?: "--",
                accent = NanaColors.Terracotta,
                isMobile = isMobile,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(if (isMobile) 24.dp else 28.dp)
                    .background(NanaColors.TableMatBorder),
            )
            StatMetricItem(
                label = "累计对局",
                valueText = stats?.let { formatStatCount(it.totalMatches) } ?: "--",
                accent = NanaColors.CobaltBlue,
                isMobile = isMobile,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(if (isMobile) 24.dp else 28.dp)
                    .background(NanaColors.TableMatBorder),
            )
            StatMetricItem(
                label = "Agent 访问",
                valueText = stats?.let { formatStatCount(it.agentVisits) } ?: "--",
                accent = NanaColors.SageGreen,
                isMobile = isMobile,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatMetricItem(
    label: String,
    valueText: String,
    accent: androidx.compose.ui.graphics.Color,
    isMobile: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = valueText,
            fontSize = if (isMobile) 16.sp else 19.sp,
            fontWeight = FontWeight.Black,
            color = accent,
            maxLines = 1,
        )
        Text(
            text = label,
            fontSize = if (isMobile) 10.5.sp else 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = NanaColors.InkMuted,
            maxLines = 1,
        )
    }
}

@Composable
internal fun OpenSourceFooter(
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
    ) {
        if (!compact) {
            Text(
                text = "致敬实体桌游《Nana / Trio》（设计师：宫野华也 Kaya Miyano）· 基于 Kotlin Multiplatform + Compose WebAssembly 构建",
                fontSize = 11.5.sp,
                color = NanaColors.InkLight,
                textAlign = TextAlign.Center,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "GitHub: BryanSer/Portal",
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = NanaColors.CobaltBlue,
                modifier = Modifier.clickable { openExternalUrl(NANA_GITHUB_URL) },
            )
            Text(
                text = "·",
                fontSize = if (compact) 11.sp else 12.sp,
                color = NanaColors.InkLight,
            )
            Text(
                text = "开源协议：CC BY-SA 4.0",
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = NanaColors.InkMuted,
                modifier = Modifier.clickable { openExternalUrl(NANA_LICENSE_URL) },
            )
        }
    }
}

@Composable
private fun OnlineMultiplayerCard(
    modifier: Modifier,
    joinCode: String,
    onJoinCodeChange: (String) -> Unit,
    selectedMode: GameMode,
    onSelectMode: (GameMode) -> Unit,
    takeoverOffline: Boolean,
    onTakeoverChange: (Boolean) -> Unit,
    isConnecting: Boolean,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = NanaColors.PaperSurface,
        border = BorderStroke(1.8.dp, NanaColors.BorderWarm),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("在线好友联机（2–6 人）", fontSize = 17.sp, fontWeight = FontWeight.Black, color = NanaColors.InkDark)
            Text("一键建房生成邀请链接，支持中途断线重连与 AI 补位", fontSize = 12.sp, color = NanaColors.InkMuted)

            ModeChipSelector(selected = selectedMode, onSelect = onSelectMode)

            Button(
                onClick = onCreate,
                enabled = !isConnecting,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = NanaButtonStyles.primary(NanaColors.Terracotta),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(if (isConnecting) "正在连接..." else "创建联机房间", fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
            }

            HorizontalDivider(color = NanaColors.TableMatBorder)

            Text("已有房间码？直接加入：", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkDark)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = onJoinCodeChange,
                    placeholder = { Text("输入6位房间码", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                )
                Button(
                    onClick = onJoin,
                    enabled = !isConnecting && joinCode.trim().length >= 4,
                    modifier = Modifier.height(52.dp),
                    colors = NanaButtonStyles.primary(NanaColors.CobaltBlue),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("加入", fontWeight = FontWeight.Bold)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { onTakeoverChange(!takeoverOffline) },
            ) {
                Checkbox(checked = takeoverOffline, onCheckedChange = onTakeoverChange)
                Text("允许中途接管离线席位", fontSize = 12.sp, color = NanaColors.InkMuted)
            }
        }
    }
}

@Composable
private fun SoloAiPracticeCard(
    modifier: Modifier,
    selectedPlayers: Int,
    onSelectPlayers: (Int) -> Unit,
    selectedMode: GameMode,
    onSelectMode: (GameMode) -> Unit,
    onStartSolo: () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = NanaColors.PaperSurface,
        border = BorderStroke(1.8.dp, NanaColors.BorderWarm),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("单人 AI 演练", fontSize = 17.sp, fontWeight = FontWeight.Black, color = NanaColors.InkDark)
            Text("无需等待好友，立即与具备记忆推理能力的 AI 牌友来一局！", fontSize = 12.sp, color = NanaColors.InkMuted)

            Text("选择局数人数：", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkDark)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(2, 3, 4, 5).forEach { cnt ->
                    val sel = selectedPlayers == cnt
                    val chipBg by animateColorAsState(if (sel) NanaColors.SageGreen else NanaColors.PaperSoft, tween(180))
                    val chipBorder by animateColorAsState(if (sel) NanaColors.SageGreen else NanaColors.BorderWarm, tween(180))
                    Surface(
                        modifier = Modifier.weight(1f).tactileSelectAnimation().clickable { onSelectPlayers(cnt) },
                        shape = RoundedCornerShape(9.dp),
                        color = chipBg,
                        border = BorderStroke(1.2.dp, chipBorder),
                    ) {
                        Text(
                            text = "${cnt}人局",
                            modifier = Modifier.padding(vertical = 8.dp),
                            textAlign = TextAlign.Center,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) androidx.compose.ui.graphics.Color.White else NanaColors.InkDark,
                        )
                    }
                }
            }

            ModeChipSelector(selected = selectedMode, onSelect = onSelectMode)

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onStartSolo,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = NanaButtonStyles.primary(NanaColors.SageGreen),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("立即开练（${selectedPlayers}人 · ${selectedMode.shortTitleZh}）", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ModeChipSelector(
    selected: GameMode,
    onSelect: (GameMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("选择胜利模式：", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkDark)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GameMode.entries.forEach { mode ->
                val sel = selected == mode
                val chipBg by animateColorAsState(if (sel) NanaColors.GoldSevenBg else NanaColors.PaperSoft, tween(180))
                val chipBorder by animateColorAsState(if (sel) NanaColors.GoldSeven else NanaColors.BorderWarm, tween(180))
                Surface(
                    modifier = Modifier.weight(1f).tactileSelectAnimation().clickable { onSelect(mode) },
                    shape = RoundedCornerShape(9.dp),
                    color = chipBg,
                    border = BorderStroke(
                        width = if (sel) 1.8.dp else 1.dp,
                        color = chipBorder,
                    ),
                ) {
                    Text(
                        text = mode.shortTitleZh,
                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) NanaColors.GoldSeven else NanaColors.InkDark,
                    )
                }
            }
        }
        Text(selected.descriptionZh, fontSize = 11.5.sp, color = NanaColors.InkMuted)
    }
}
