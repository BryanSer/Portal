package app.samedream.nana.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.nana.core.engine.NanaRules
import app.samedream.nana.ui.theme.NanaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class CardHighlightState {
    NORMAL,
    PLAYABLE_END,
    ACTIVE_MATCH,
    MISMATCH,
    TRIO_SUCCESS,
    ALREADY_REVEALED,
}

/**
 * Tactile hover + press spring bounce modifier for clickable buttons, chips, and seats.
 */
fun Modifier.tactileSelectAnimation(
    enabled: Boolean = true,
    hoverScale: Float = 1.04f,
    pressScale: Float = 0.94f,
    hoverLiftDp: Dp = 2.dp,
    interactionSource: MutableInteractionSource? = null,
): Modifier = composed {
    val src = interactionSource ?: remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val pressed by src.collectIsPressedAsState()
    val targetScale = when {
        !enabled -> 1f
        pressed -> pressScale
        hovered -> hoverScale
        else -> 1f
    }
    val targetLift = when {
        !enabled -> 0.dp
        pressed -> 0.dp
        hovered -> -hoverLiftDp
        else -> 0.dp
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
    )
    val liftY by animateDpAsState(
        targetValue = targetLift,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
    )
    this
        .hoverable(interactionSource = src, enabled = enabled)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationY = liftY.toPx()
        }
}

/**
 * Center table card with full 3D Y-axis flip animation (both revealing face-up AND flipping back face-down),
 * playable golden pulse glow, hover lift, press bounce, mismatch shake, and trio pop!
 */
@Composable
fun NanaFlippableCenterCard(
    slotLabel: String,
    revealedValue: Int?,
    maxCardValue: Int = 12,
    width: Dp = 74.dp,
    height: Dp = 102.dp,
    highlight: CardHighlightState = CardHighlightState.ACTIVE_MATCH,
    playable: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isFaceUp = revealedValue != null
    var lastKnownValue by remember { mutableStateOf(revealedValue ?: 7) }
    if (revealedValue != null) {
        lastKnownValue = revealedValue
    }

    val rotationY by animateFloatAsState(
        targetValue = if (isFaceUp) 180f else 0f,
        animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing),
    )

    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    val hoverScale by animateFloatAsState(
        targetValue = when {
            !playable || isFaceUp -> 1f
            pressed -> 0.93f
            hovered -> 1.07f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
    )
    val hoverLiftY by animateDpAsState(
        targetValue = if (playable && !isFaceUp && hovered && !pressed) (-7).dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
    )

    // Mismatch damped shake + Trio joyful scale pop
    val shakeX = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    LaunchedEffect(highlight, isFaceUp) {
        if (isFaceUp && highlight == CardHighlightState.MISMATCH) {
            shakeX.snapTo(0f)
            shakeX.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 360
                    -7f at 60
                    7f at 120
                    -5f at 180
                    5f at 240
                    -2f at 300
                    0f at 360
                },
            )
        } else if (isFaceUp && highlight == CardHighlightState.TRIO_SUCCESS) {
            popScale.snapTo(1f)
            popScale.animateTo(1.11f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
            popScale.animateTo(1.03f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow))
        } else {
            popScale.animateTo(1f, tween(180))
        }
    }

    // Subtle lift during mid-flip (90 degrees)
    val flipLiftScale = 1f + 0.08f * sin(rotationY * PI / 180.0).toFloat()
    val combinedScale = hoverScale * flipLiftScale * popScale.value

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .hoverable(interactionSource = interactionSource, enabled = playable && !isFaceUp)
            .then(
                if (playable && !isFaceUp && onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                this.rotationY = rotationY
                cameraDistance = 14f * density
                scaleX = combinedScale
                scaleY = combinedScale
                translationY = hoverLiftY.toPx()
                translationX = shakeX.value * density
            },
    ) {
        if (rotationY <= 90f) {
            NanaFaceDownCard(
                slotLabel = slotLabel,
                width = width,
                height = height,
                playable = playable,
                isHovered = hovered && playable,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.rotationY = 180f },
            ) {
                NanaFaceUpCard(
                    value = lastKnownValue,
                    maxCardValue = maxCardValue,
                    width = width,
                    height = height,
                    highlight = highlight,
                    cornerTag = slotLabel,
                )
            }
        }
    }
}

/**
 * Flips open from card back (0 deg) to card face (180 deg) whenever a new [cardId] appears
 * (used in Opponent seat reveals and the Current Turn Reveal Tray!).
 */
@Composable
fun NanaRevealFlipInCard(
    cardId: String,
    value: Int,
    maxCardValue: Int = 12,
    width: Dp = 54.dp,
    height: Dp = 76.dp,
    highlight: CardHighlightState = CardHighlightState.ACTIVE_MATCH,
    cornerTag: String? = null,
    modifier: Modifier = Modifier,
) {
    val flipAnim = remember(cardId) { Animatable(0f) }
    val shakeX = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }

    LaunchedEffect(cardId) {
        flipAnim.animateTo(
            targetValue = 180f,
            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        )
    }
    LaunchedEffect(highlight) {
        if (highlight == CardHighlightState.MISMATCH) {
            shakeX.snapTo(0f)
            shakeX.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 340
                    -6f at 55
                    6f at 110
                    -4f at 170
                    4f at 230
                    0f at 340
                },
            )
        } else if (highlight == CardHighlightState.TRIO_SUCCESS) {
            popScale.animateTo(1.10f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
            popScale.animateTo(1.03f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow))
        } else {
            popScale.animateTo(1f, tween(160))
        }
    }

    val rot = flipAnim.value
    val midFlipScale = (1f + 0.08f * sin(rot * PI / 180.0).toFloat()) * popScale.value

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .graphicsLayer {
                rotationY = rot
                cameraDistance = 13f * density
                scaleX = midFlipScale
                scaleY = midFlipScale
                translationX = shakeX.value * density
            },
    ) {
        if (rot <= 90f) {
            NanaFaceDownCard(width = width, height = height)
        } else {
            Box(modifier = Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                NanaFaceUpCard(
                    value = value,
                    maxCardValue = maxCardValue,
                    width = width,
                    height = height,
                    highlight = highlight,
                    cornerTag = cornerTag,
                )
            }
        }
    }
}

@Composable
fun NanaFaceUpCard(
    value: Int,
    maxCardValue: Int = 12,
    width: Dp = 74.dp,
    height: Dp = 104.dp,
    highlight: CardHighlightState = CardHighlightState.NORMAL,
    cornerTag: String? = null,
    enabled: Boolean = false,
    lifted: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val style = NanaColors.cardStyleFor(value)
    val isSeven = value == NanaRules.MAGIC_SEVEN
    val shape = RoundedCornerShape(12.dp)

    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    val targetScale = when {
        enabled && pressed -> 0.93f
        enabled && hovered -> 1.07f
        lifted -> 1.03f
        else -> 1f
    }
    val targetOffsetY = when {
        lifted -> (-10).dp
        enabled && hovered && !pressed -> (-8).dp
        else -> 0.dp
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
    )
    val offsetY by animateDpAsState(
        targetValue = targetOffsetY,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
    )

    val targetBorderColor = when (highlight) {
        CardHighlightState.MISMATCH -> NanaColors.AlertRed
        CardHighlightState.TRIO_SUCCESS -> NanaColors.GoldSevenBright
        CardHighlightState.ACTIVE_MATCH -> NanaColors.SageGreen
        CardHighlightState.PLAYABLE_END -> if (hovered) NanaColors.GoldSevenBright else if (isSeven) NanaColors.GoldSeven else style.primary
        CardHighlightState.ALREADY_REVEALED -> NanaColors.SageGreen
        CardHighlightState.NORMAL -> if (isSeven) NanaColors.GoldSeven else style.border
    }
    val borderColor by animateColorAsState(targetValue = targetBorderColor, animationSpec = tween(220))

    val borderWidth = when (highlight) {
        CardHighlightState.MISMATCH, CardHighlightState.TRIO_SUCCESS, CardHighlightState.ACTIVE_MATCH -> 3.dp
        CardHighlightState.PLAYABLE_END -> if (hovered) 3.dp else 2.4.dp
        CardHighlightState.ALREADY_REVEALED -> 2.dp
        else -> if (isSeven) 2.2.dp else 1.5.dp
    }
    val elevation = when {
        enabled && hovered -> 9.dp
        highlight == CardHighlightState.TRIO_SUCCESS || highlight == CardHighlightState.ACTIVE_MATCH -> 8.dp
        highlight == CardHighlightState.PLAYABLE_END -> 5.dp
        else -> 2.dp
    }
    val contentAlpha by animateFloatAsState(
        targetValue = if (highlight == CardHighlightState.ALREADY_REVEALED) 0.62f else 1f,
        animationSpec = tween(220),
    )
    val compact = width < 54.dp
    val showSubtitle = width >= 66.dp
    val showBottomBadge = width >= 54.dp

    Surface(
        modifier = modifier
            .size(width = width, height = height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = offsetY.toPx()
            }
            .alpha(contentAlpha)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .then(
                if (enabled && onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = style.surface,
        shadowElevation = elevation,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isSeven) {
                        Brush.verticalGradient(listOf(Color(0xFFFFFCEB), Color(0xFFFFF0BC)))
                    } else {
                        Brush.verticalGradient(listOf(Color.White, style.surface))
                    }
                )
                .padding(if (compact) 4.dp else 6.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val inset = 2.dp.toPx()
                drawRoundRect(
                    color = style.primary.copy(alpha = if (isSeven) 0.35f else 0.16f),
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )

                val cx = size.width / 2f
                val cy = size.height * 0.50f
                val radius = minOf(size.width, size.height) * 0.24f

                if (isSeven) {
                    val path = Path()
                    val points = 14
                    for (i in 0 until points) {
                        val angle = -PI / 2.0 + i * PI / 7.0
                        val r = if (i % 2 == 0) radius * 1.25f else radius * 0.68f
                        val x = cx + (r * cos(angle)).toFloat()
                        val y = cy + (r * sin(angle)).toFloat()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    drawPath(path, color = NanaColors.GoldSevenBright.copy(alpha = 0.28f))
                } else {
                    val dotCount = value.coerceIn(1, 12)
                    val ringRadius = radius * 1.05f
                    for (i in 0 until dotCount) {
                        val angle = -PI / 2.0 + i * (2.0 * PI / dotCount)
                        val x = cx + (ringRadius * cos(angle)).toFloat()
                        val y = cy + (ringRadius * sin(angle)).toFloat()
                        drawCircle(
                            color = style.primary.copy(alpha = 0.17f),
                            radius = (if (compact) 2.2.dp else 3.dp).toPx(),
                            center = Offset(x, y),
                        )
                    }
                }
            }

            Text(
                text = value.toString(),
                color = style.primary,
                fontSize = if (compact) 10.sp else 12.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.TopStart),
            )

            if (cornerTag != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when (highlight) {
                                CardHighlightState.MISMATCH -> NanaColors.AlertRed
                                CardHighlightState.TRIO_SUCCESS -> NanaColors.GoldSeven
                                CardHighlightState.ALREADY_REVEALED -> NanaColors.SageGreen
                                else -> style.primary
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = cornerTag,
                        color = Color.White,
                        fontSize = if (compact) 8.sp else 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = value.toString(),
                    color = style.primary,
                    fontSize = if (compact) 20.sp else if (!showSubtitle) 24.sp else 30.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = if (compact) 22.sp else if (!showSubtitle) 26.sp else 32.sp,
                )
                if (showSubtitle) {
                    Text(
                        text = style.motifName,
                        color = style.primary.copy(alpha = 0.72f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            val connBadge = NanaRules.formatConnectionBadge(value, maxCardValue)
            if (connBadge.isNotEmpty() && showBottomBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSeven) NanaColors.GoldSeven else style.primary.copy(alpha = 0.12f))
                        .padding(horizontal = if (!showSubtitle) 3.dp else 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = connBadge,
                        color = if (isSeven) Color.White else style.primary,
                        fontSize = if (!showSubtitle) 8.sp else 9.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun NanaFaceDownCard(
    slotLabel: String? = null,
    width: Dp = 74.dp,
    height: Dp = 104.dp,
    playable: Boolean = false,
    isHovered: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val compact = width < 56.dp

    // Gentle breathing golden rim when playable
    val pulse = if (playable) {
        val infinite = rememberInfiniteTransition()
        infinite.animateFloat(
            initialValue = 0.55f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        ).value
    } else {
        0.55f
    }

    val borderColor = when {
        isHovered -> Color(0xFFFFE184)
        playable -> NanaColors.GoldSevenBright.copy(alpha = pulse)
        else -> NanaColors.CardBackGold.copy(alpha = 0.6f)
    }

    Surface(
        modifier = modifier
            .size(width = width, height = height)
            .then(if (playable && onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = NanaColors.CardBackDeep,
        shadowElevation = if (isHovered) 9.dp else if (playable) 5.dp else 2.dp,
        border = BorderStroke(
            width = if (isHovered) 2.8.dp else if (playable) 2.2.dp else 1.5.dp,
            color = borderColor,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        if (isHovered) {
                            listOf(Color(0xFF335E53), Color(0xFF477E70), Color(0xFF2D534A))
                        } else {
                            listOf(NanaColors.CardBackDeep, NanaColors.CardBackAccent, NanaColors.CardBackDeep)
                        }
                    )
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(if (compact) 3.dp else 5.dp)) {
                val w = size.width
                val h = size.height
                drawRoundRect(
                    color = NanaColors.CardBackGold.copy(alpha = if (isHovered) 0.8f else 0.45f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
                val diamond = Path().apply {
                    moveTo(w / 2f, h * 0.22f)
                    lineTo(w * 0.78f, h / 2f)
                    lineTo(w / 2f, h * 0.78f)
                    lineTo(w * 0.22f, h / 2f)
                    close()
                }
                drawPath(
                    path = diamond,
                    color = NanaColors.CardBackGold.copy(alpha = if (isHovered) 0.34f else 0.22f),
                )
                drawPath(
                    path = diamond,
                    color = NanaColors.CardBackGold.copy(alpha = 0.6f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            if (!compact) {
                Text(
                    text = "7",
                    color = NanaColors.CardBackGold.copy(alpha = if (isHovered) 1f else 0.85f),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (slotLabel != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.32f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = slotLabel,
                        color = NanaColors.GoldSevenBg,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun NanaEmptySlot(
    slotLabel: String,
    width: Dp = 74.dp,
    height: Dp = 104.dp,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(12.dp))
            .background(NanaColors.TableMatInner.copy(alpha = 0.45f))
            .border(1.dp, NanaColors.TableMatBorder.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$slotLabel\n已收走",
            color = NanaColors.InkLight,
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            lineHeight = 13.sp,
        )
    }
}

@Composable
fun NanaTrioBadge(
    value: Int,
    highlighted: Boolean = false,
) {
    val style = NanaColors.cardStyleFor(value)
    val isSeven = value == NanaRules.MAGIC_SEVEN
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted || isSeven) NanaColors.GoldSevenBg else style.surface,
        border = BorderStroke(
            width = if (highlighted || isSeven) 2.dp else 1.2.dp,
            color = if (highlighted || isSeven) NanaColors.GoldSeven else style.primary,
        ),
        shadowElevation = if (highlighted || isSeven) 3.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isSeven) NanaColors.GoldSeven else style.primary)
            )
            Text(
                text = "${value}×3",
                color = if (isSeven) NanaColors.GoldSeven else style.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}
