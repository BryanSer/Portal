package app.samedream.nana.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.nana.core.engine.NanaRules
import app.samedream.nana.core.model.GameMode
import app.samedream.nana.core.model.ProjectedNanaView
import app.samedream.nana.ui.platform.buildAgentInviteUrl
import app.samedream.nana.ui.platform.PlayerText
import app.samedream.nana.ui.platform.buildInviteUrl
import app.samedream.nana.ui.platform.copyTextToClipboard
import app.samedream.nana.ui.theme.NanaButtonStyles
import app.samedream.nana.ui.theme.NanaColors

@Composable
fun WaitingRoomScreen(
    view: ProjectedNanaView,
    myPlayerId: String,
    errorBanner: String?,
    infoBanner: String?,
    onToggleReady: (Boolean) -> Unit,
    onUpdateSettings: (GameMode, Boolean) -> Unit,
    onAddBot: () -> Unit,
    onRemoveBot: (String) -> Unit,
    onStartGame: () -> Unit,
    onLeave: () -> Unit,
    onCopiedInvite: (String) -> Unit,
    onShowRules: () -> Unit,
) {
    val isHost = view.hostPlayerId == myPlayerId
    val me = view.players.firstOrNull { it.playerId == myPlayerId }
    val inviteUrl = remember(view.roomCode) { buildInviteUrl(view.roomCode) }
    val agentInviteUrl = remember(view.roomCode) { buildAgentInviteUrl(view.roomCode) }
    val allHumansReady = view.players.all { it.playerId == view.hostPlayerId || it.isBot || it.isReady }
    val canStart = isHost && view.players.size in NanaRules.MIN_PLAYERS..NanaRules.MAX_PLAYERS && allHumansReady

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(NanaColors.WashiBg),
    ) {
        val isMobile = maxWidth < 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isMobile) 12.dp else 20.dp, vertical = if (isMobile) 14.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isMobile) 12.dp else 16.dp),
            ) {
                // Top bar (2 compact rows on mobile so nothing clips!)
                if (isMobile) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Nana · 准备厅",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                color = NanaColors.InkDark,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = NanaColors.GoldSevenBg,
                                border = BorderStroke(1.5.dp, NanaColors.GoldSeven),
                            ) {
                                Text(
                                    text = "房间 ${view.roomCode}",
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    color = NanaColors.GoldSeven,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onShowRules,
                                modifier = Modifier.weight(1f).height(38.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("玩法说明", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onLeave,
                                modifier = Modifier.weight(1f).height(38.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("离开房间", fontSize = 12.5.sp, color = NanaColors.AlertRed, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Nana · 联机准备厅",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                color = NanaColors.InkDark,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = NanaColors.GoldSevenBg,
                                border = BorderStroke(1.5.dp, NanaColors.GoldSeven),
                            ) {
                                Text(
                                    text = "房间 ${view.roomCode}",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    color = NanaColors.GoldSeven,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onShowRules,
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("玩法说明", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onLeave,
                                colors = NanaButtonStyles.secondary(),
                                border = NanaButtonStyles.secondaryBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("离开房间", fontSize = 13.sp, color = NanaColors.AlertRed, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (errorBanner != null) {
                    BannerStrip(text = errorBanner, isError = true)
                } else if (infoBanner != null) {
                    BannerStrip(text = infoBanner, isError = false)
                }

                // Invite links card (Human + AI Agent, stacked cleanly on mobile!)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NanaColors.PaperSurface,
                    border = BorderStroke(1.5.dp, NanaColors.BorderWarm),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InviteLinkBlock(
                            isMobile = isMobile,
                            title = "邀请人类好友加入（免注册）",
                            url = inviteUrl,
                            accent = NanaColors.CobaltBlue,
                            buttonLabel = "复制好友链接",
                            onCopy = {
                                copyTextToClipboard(inviteUrl)
                                onCopiedInvite("已复制好友邀请链接：$inviteUrl")
                            },
                        )

                        HorizontalDivider(color = NanaColors.TableMatBorder)

                        InviteLinkBlock(
                            isMobile = isMobile,
                            title = "邀请外部 AI Agent 参战（含完整玩法与 REST 接口）",
                            url = agentInviteUrl,
                            accent = NanaColors.SageGreen,
                            buttonLabel = "复制 Agent 链接",
                            onCopy = {
                                copyTextToClipboard(agentInviteUrl)
                                onCopiedInvite("已复制 Agent 邀请链接（可直接发给任意 AI Agent）：$agentInviteUrl")
                            },
                        )
                    }
                }

                // Players list
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NanaColors.PaperSurface,
                    border = BorderStroke(1.5.dp, NanaColors.BorderWarm),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(if (isMobile) 12.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val dealHint = if (view.players.size in 2..6) {
                            val lay = NanaRules.layoutForPlayerCount(view.players.size)
                            "当前发牌：1~${lay.maxCardValue} · 每人 ${lay.handSize} 张 + 桌面 ${lay.centerSize} 张"
                        } else {
                            "至少需要 2 名玩家（最多 6 人）"
                        }
                        if (isMobile) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "已落座玩家 (${view.players.size}/${NanaRules.MAX_PLAYERS})",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NanaColors.InkDark,
                                )
                                Text(dealHint, fontSize = 11.5.sp, color = NanaColors.InkMuted)
                                if (isHost && view.players.size < NanaRules.MAX_PLAYERS) {
                                    OutlinedButton(
                                        onClick = onAddBot,
                                        modifier = Modifier.fillMaxWidth().height(38.dp),
                                        colors = NanaButtonStyles.secondary(),
                                        border = NanaButtonStyles.secondaryBorder(),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("+ 添加 AI 牌友", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = NanaColors.SageGreen)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "已落座玩家 (${view.players.size}/${NanaRules.MAX_PLAYERS})",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = NanaColors.InkDark,
                                    )
                                    Text(dealHint, fontSize = 12.sp, color = NanaColors.InkMuted)
                                }
                                if (isHost && view.players.size < NanaRules.MAX_PLAYERS) {
                                    OutlinedButton(
                                        onClick = onAddBot,
                                        colors = NanaButtonStyles.secondary(),
                                        border = NanaButtonStyles.secondaryBorder(),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("+ 添加 AI 牌友", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = NanaColors.SageGreen)
                                    }
                                }
                            }
                        }

                        view.players.forEach { p ->
                            val isMe = p.playerId == myPlayerId
                            val pIsHost = p.playerId == view.hostPlayerId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isMe) NanaColors.GoldSevenBg.copy(alpha = 0.55f) else NanaColors.PaperSoft)
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(if (p.isConnected) NanaColors.SageGreen else NanaColors.InkLight)
                                    )
                                    PlayerText(
                                        text = "${p.seatIndex + 1}号 · ${p.nickname}${if (isMe) "(你)" else ""}",
                                        fontSize = if (isMobile) 13.sp else 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NanaColors.InkDark,
                                        singleLine = true,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (pIsHost) {
                                        TagChip("房主", NanaColors.Terracotta, Color.White)
                                    }
                                    if (p.isBot) {
                                        TagChip("AI", NanaColors.CobaltBlue, Color.White)
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (pIsHost || p.isBot || p.isReady) {
                                        TagChip("已准备", NanaColors.SageBg, NanaColors.SageGreen)
                                    } else {
                                        TagChip("未准备", NanaColors.DisabledSurface, NanaColors.InkMuted)
                                    }
                                    if (isHost && p.isBot) {
                                        TextButton(
                                            onClick = { onRemoveBot(p.playerId) },
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                            modifier = Modifier.height(28.dp),
                                        ) {
                                            Text("移除", color = NanaColors.AlertRed, fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Rules / Mode settings
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NanaColors.PaperSurface,
                    border = BorderStroke(1.5.dp, NanaColors.BorderWarm),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(if (isMobile) 12.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (isHost) "对局规则设置（房主可调）" else "当前对局规则",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NanaColors.InkDark,
                        )
                        GameMode.entries.forEach { mode ->
                            val selected = view.mode == mode
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isHost) Modifier.clickable { onUpdateSettings(mode, view.extraTurnOnTrio) }
                                        else Modifier
                                    ),
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) NanaColors.GoldSevenBg else NanaColors.PaperSoft,
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) NanaColors.GoldSeven else NanaColors.BorderWarm,
                                ),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = mode.titleZh,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) NanaColors.GoldSeven else NanaColors.InkDark,
                                    )
                                    Text(mode.descriptionZh, fontSize = 11.5.sp, color = NanaColors.InkMuted)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("连击奖励（凑成三连再走一回合）", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = NanaColors.InkDark)
                                Text("默认关闭以贴合日版 Nana 原版节奏", fontSize = 11.5.sp, color = NanaColors.InkMuted)
                            }
                            Switch(
                                checked = view.extraTurnOnTrio,
                                enabled = isHost,
                                onCheckedChange = { checked -> onUpdateSettings(view.mode, checked) },
                            )
                        }
                    }
                }

                // Action footer
                if (isHost) {
                    Button(
                        onClick = onStartGame,
                        enabled = canStart,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = NanaButtonStyles.primary(NanaColors.Terracotta),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        val label = when {
                            view.players.size < NanaRules.MIN_PLAYERS -> "至少需要 2 名玩家（可邀请好友或添加 AI）"
                            !allHumansReady -> "等待其他玩家点击「准备」..."
                            else -> "开始洗牌发牌！（${view.players.size} 人局）"
                        }
                        Text(label, fontSize = if (isMobile) 13.5.sp else 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                } else if (me != null) {
                    Button(
                        onClick = { onToggleReady(!me.isReady) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = NanaButtonStyles.primary(
                            if (me.isReady) NanaColors.InkMuted else NanaColors.SageGreen
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = if (me.isReady) "已准备（点击取消准备）" else "点击准备，等待房主开局",
                            fontSize = if (isMobile) 14.sp else 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                OpenSourceFooter(compact = true, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            }
        }
    }
}

@Composable
private fun InviteLinkBlock(
    isMobile: Boolean,
    title: String,
    url: String,
    accent: Color,
    buttonLabel: String,
    onCopy: () -> Unit,
) {
    if (isMobile) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = accent)
            Text(url, fontSize = 11.5.sp, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button(
                onClick = onCopy,
                modifier = Modifier.fillMaxWidth().height(38.dp),
                colors = NanaButtonStyles.primary(accent),
                shape = RoundedCornerShape(9.dp),
            ) {
                Text(buttonLabel, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
                Text(url, fontSize = 12.sp, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onCopy,
                colors = NanaButtonStyles.primary(accent),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(buttonLabel, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
internal fun BannerStrip(text: String, isError: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = if (isError) NanaColors.AlertRedBg else NanaColors.SageBg,
        border = BorderStroke(1.dp, if (isError) NanaColors.AlertRed else NanaColors.SageGreen),
    ) {
        PlayerText(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            color = if (isError) NanaColors.AlertRed else NanaColors.SageGreen,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun TagChip(text: String, bg: Color, fg: Color, playerLabel: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        if (playerLabel) {
            PlayerText(text = text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, singleLine = true)
        } else {
            Text(text = text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
