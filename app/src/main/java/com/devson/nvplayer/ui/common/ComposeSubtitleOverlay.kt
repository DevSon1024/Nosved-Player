package com.devson.nvplayer.ui.common

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.devson.nvplayer.data.repository.SubtitleFont
import kotlinx.coroutines.delay

// Gesture tuning constants
private const val HORIZONTAL_THRESHOLD_PX = 80f
private const val AXIS_LOCK_THRESHOLD_PX = 8f

// Arrow feedback state
private enum class SwipeHint { None, Left, Right }

@Composable
fun ComposeSubtitleOverlay(
    subtitleText: String,
    textSizeScale: Float,
    bgStyle: Int,
    cornerRadiusDp: Float = 8f,
    horizontalPaddingDp: Float = 12f,
    verticalPaddingDp: Float = 4f,
    subtitleFont: SubtitleFont = SubtitleFont.DEFAULT,
    isSubtitleBold: Boolean = false,
    isSubtitleGestureEnabled: Boolean = true,
    verticalOffsetFraction: Float = 0f,
    onVerticalOffsetFractionChanged: (Float) -> Unit,
    onSeekNext: () -> Unit,
    onSeekPrev: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()

    //  Vertical position drag offset state 
    var rawOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = rawOffsetY,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 320f),
        label = "subtitleOffsetY"
    )

    //  Gesture state 
    var lockedVertical by remember { mutableStateOf<Boolean?>(null) }
    var xAccumulator by remember { mutableFloatStateOf(0f) }
    var seekFired by remember { mutableStateOf(false) }

    //  Arrow / highlight feedback 
    var swipeHint by remember { mutableStateOf(SwipeHint.None) }
    // Progress 0..1 while dragging horizontally (before threshold)
    var dragProgress by remember { mutableFloatStateOf(0f) }
    // Fired = show the "committed" pulse then fade
    var seekJustFired by remember { mutableStateOf(false) }

    // Animated values driven by dragProgress / seekJustFired
    val arrowAlpha by animateFloatAsState(
        targetValue = when {
            swipeHint == SwipeHint.None -> 0f
            seekJustFired -> 1f
            else -> 0.4f + dragProgress * 0.6f   // dims → full as thumb moves
        },
        animationSpec = tween(120),
        label = "arrowAlpha"
    )
    val arrowScale by animateFloatAsState(
        targetValue = when {
            swipeHint == SwipeHint.None -> 0.6f
            seekJustFired -> 1.25f
            else -> 0.75f + dragProgress * 0.4f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "arrowScale"
    )
    // Plate highlight border opacity (only during horizontal drag)
    val highlightAlpha by animateFloatAsState(
        targetValue = if (swipeHint != SwipeHint.None && lockedVertical == false) {
            0.25f + dragProgress * 0.55f
        } else 0f,
        animationSpec = tween(150),
        label = "plateHighlight"
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        val maxHeightPx = constraints.maxHeight.toFloat()
        // Offset fraction starts at bottom screen boundary (e.g. 0 = bottom, 0.5 = middle)
        val externalOffsetPx = -verticalOffsetFraction * maxHeightPx

        if (subtitleText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, (animatedOffsetY + externalOffsetPx).roundToInt()) }
                    .padding(bottom = 48.dp, start = 16.dp, end = 16.dp)
                    .wrapContentSize()
                    .pointerInput(isSubtitleGestureEnabled) {
                        if (!isSubtitleGestureEnabled) return@pointerInput
                        detectDragGestures(
                            onDragStart = {
                                lockedVertical = null
                                xAccumulator = 0f
                                seekFired = false
                                seekJustFired = false
                                swipeHint = SwipeHint.None
                                dragProgress = 0f
                            },
                            onDragEnd = {
                                if (lockedVertical == true) {
                                    val deltaFraction = -rawOffsetY / maxHeightPx
                                    val newFraction = (verticalOffsetFraction + deltaFraction).coerceIn(0f, 0.85f)
                                    onVerticalOffsetFractionChanged(newFraction)
                                    rawOffsetY = 0f
                                }
                                // Fade out arrow after a short hold if seek fired
                                coroutineScope.launch {
                                    if (seekJustFired) {
                                        delay(350)
                                    }
                                    swipeHint = SwipeHint.None
                                    dragProgress = 0f
                                    seekJustFired = false
                                }
                                lockedVertical = null
                                xAccumulator = 0f
                                seekFired = false
                            },
                            onDragCancel = {
                                if (lockedVertical == true) {
                                    val deltaFraction = -rawOffsetY / maxHeightPx
                                    val newFraction = (verticalOffsetFraction + deltaFraction).coerceIn(0f, 0.85f)
                                    onVerticalOffsetFractionChanged(newFraction)
                                    rawOffsetY = 0f
                                }
                                swipeHint = SwipeHint.None
                                dragProgress = 0f
                                seekJustFired = false
                                lockedVertical = null
                                xAccumulator = 0f
                                seekFired = false
                            }
                        ) { change, dragAmount ->
                            change.consume()

                            val dx = dragAmount.x
                            val dy = dragAmount.y

                            //  1. Axis detection 
                            if (lockedVertical == null) {
                                if (abs(dx) + abs(dy) > AXIS_LOCK_THRESHOLD_PX) {
                                    lockedVertical = abs(dy) >= abs(dx)
                                    // Only show hint once we've committed horizontally
                                    if (lockedVertical == false) {
                                        swipeHint = if (dx < 0) SwipeHint.Left else SwipeHint.Right
                                    }
                                }
                                return@detectDragGestures
                            }

                            //  2a. Vertical → reposition 
                            if (lockedVertical == true) {
                                // Allow vertical offset up to 85% of screen height
                                rawOffsetY = (rawOffsetY + dy).coerceIn(
                                    -maxHeightPx * 0.85f,
                                    maxHeightPx * 0.30f
                                )
                                return@detectDragGestures
                            }

                            //  2b. Horizontal → navigate dialog 
                            if (seekFired) return@detectDragGestures

                            xAccumulator += dx

                            // Keep hint direction tracking live even before threshold
                            swipeHint = if (xAccumulator < 0) SwipeHint.Left else SwipeHint.Right
                            dragProgress = (abs(xAccumulator) / HORIZONTAL_THRESHOLD_PX).coerceIn(0f, 1f)

                            if (abs(xAccumulator) < HORIZONTAL_THRESHOLD_PX) return@detectDragGestures

                            // Threshold crossed → fire seek
                            if (xAccumulator > 0) {
                                onSeekPrev()
                            } else {
                                onSeekNext()
                            }
                            seekFired = true
                            seekJustFired = true
                            dragProgress = 1f
                        }
                    }
            ) {
                //  Plate container with highlight border + arrows 
                Box(
                    contentAlignment = Alignment.Center
                ) {
                    // Scoped highlight ring - wraps snugly around the plate
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 2.dp,
                                color = Color.White.copy(alpha = highlightAlpha),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(
                                Color.White.copy(alpha = highlightAlpha * 0.08f),
                                shape = RoundedCornerShape(12.dp)
                            )
                    )

                    //  Subtitle text column 
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // LEFT arrow (shown on swipe-left = next subtitle)
                        AnimatedArrow(
                            visible = swipeHint == SwipeHint.Left,
                            pointLeft = true,
                            alpha = arrowAlpha,
                            scale = arrowScale,
                            pulsing = seekJustFired
                        )

                        val bgColor = when (bgStyle) {
                            0 -> Color.Transparent
                            1 -> Color(0x8C000000)
                            2 -> Color.Black
                            else -> Color(0x8C000000)
                        }
                        val targetFontFamily = when (subtitleFont) {
                            SubtitleFont.DEFAULT -> FontFamily.Default
                            SubtitleFont.MONOSPACE -> FontFamily.Monospace
                            SubtitleFont.SANS_SERIF -> FontFamily.SansSerif
                            SubtitleFont.SERIF -> FontFamily.Serif
                        }
                        val targetFontWeight = if (isSubtitleBold) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        }
                        val cornerRadius = cornerRadiusDp.coerceIn(0f, 24f).dp
                        val horizontalPad = horizontalPaddingDp.coerceIn(0f, 28f).dp
                        val verticalPad = verticalPaddingDp.coerceIn(0f, 14f).dp
                        Surface(
                            shape = RoundedCornerShape(cornerRadius),
                            color = bgColor,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = subtitleText,
                                fontSize = (16 * textSizeScale).sp,
                                color = Color.White,
                                fontFamily = targetFontFamily,
                                fontWeight = targetFontWeight,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = horizontalPad, vertical = verticalPad)
                            )
                        }

                        // RIGHT arrow (shown on swipe-right = prev subtitle)
                        AnimatedArrow(
                            visible = swipeHint == SwipeHint.Right,
                            pointLeft = false,
                            alpha = arrowAlpha,
                            scale = arrowScale,
                            pulsing = seekJustFired
                        )
                    }
                }
            }
        }
    }
}

//  Arrow chip composable 
@Composable
private fun AnimatedArrow(
    visible: Boolean,
    pointLeft: Boolean,
    alpha: Float,
    scale: Float,
    pulsing: Boolean
) {
    if (!visible) return

    val pulseOffset = if (pulsing) {
        val infiniteTransition = rememberInfiniteTransition(label = "arrowPulse")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = if (pointLeft) -6f else 6f,
            animationSpec = infiniteRepeatable(
                animation = tween(260, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseOffset"
        ).value
    } else {
        0f
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .alpha(alpha)
            .scale(scale)
            .offset(x = pulseOffset.dp)
            .size(28.dp)
            .background(
                color = Color.White.copy(alpha = 0.18f),
                shape = CircleShape
            )
    ) {
        Text(
            text = if (pointLeft) "‹" else "›",
            fontSize = 18.sp,
            color = Color.White,
            textAlign = TextAlign.Center
        )
    }
}