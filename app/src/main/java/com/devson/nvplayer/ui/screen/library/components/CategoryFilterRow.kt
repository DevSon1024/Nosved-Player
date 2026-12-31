package com.devson.nvplayer.ui.screen.library.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devson.nvplayer.data.model.LibraryCategory
import com.devson.nvplayer.ui.common.components.LiquidGlassBarBackground
import com.devson.nvplayer.ui.common.components.rememberLiquidGlassBorderBrush
import com.devson.nvplayer.ui.theme.LocalMotionConfig
import com.devson.nvplayer.ui.theme.NosvedMotion
import com.devson.nvplayer.ui.theme.appSurfaces
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tanh

@Composable
fun CategoryFilterRow(
    selectedCategory: LibraryCategory,
    onSelectCategory: (LibraryCategory) -> Unit,
    modifier: Modifier = Modifier,
    pagerState: PagerState? = null,
    liquidGlassEnabled: Boolean = true,
    backdropLayer: GraphicsLayer? = null,
    containerOffsetInRoot: Offset = Offset.Zero
) {
    val motionConfig = LocalMotionConfig.current
    val reducedMotion = motionConfig.reducedMotion
    val isDark = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val effectiveLiquidGlass = liquidGlassEnabled
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val categories = LibraryCategory.entries
    val selectedIndex = categories.indexOf(selectedCategory).coerceAtLeast(0)
    val currentOnSelectCategory by rememberUpdatedState(onSelectCategory)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)

    var pillOffsetInRoot by remember { mutableStateOf(Offset.Zero) }
    var pillSizePx by remember { mutableStateOf(IntSize.Zero) }
    var rowWidthPx by remember { mutableIntStateOf(0) }
    var rowHeightPx by remember { mutableIntStateOf(0) }

    var isDragging by remember { mutableStateOf(false) }
    var hoverIndex by remember { mutableIntStateOf(selectedIndex) }
    var movingForward by remember { mutableStateOf(true) }
    var dragCenterPx by remember { mutableFloatStateOf(0f) }
    var rawOvershootPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(selectedIndex) {
        if (!isDragging && hoverIndex != selectedIndex) {
            movingForward = selectedIndex > hoverIndex
            hoverIndex = selectedIndex
        }
    }

    val tabWidthPx = if (rowWidthPx > 0) rowWidthPx.toFloat() / categories.size else 0f
    val maxRubberBandPx = with(density) { 8.dp.toPx() }

    val overshootState = animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) {
            tanh(rawOvershootPx / (maxRubberBandPx * 4f)) * maxRubberBandPx
        } else {
            0f
        },
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "category_rubber_band"
    )

    val isPagerDriven = pagerState != null && !isDragging && tabWidthPx > 0f
    val pagerContinuousPos = if (pagerState != null) {
        (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, categories.lastIndex.toFloat())
    } else {
        selectedIndex.toFloat()
    }

    val leftTargetPx = when {
        isDragging && tabWidthPx > 0f ->
            (dragCenterPx - tabWidthPx / 2f).coerceIn(0f, (rowWidthPx - tabWidthPx).coerceAtLeast(0f))
        isPagerDriven -> pagerContinuousPos * tabWidthPx
        else -> tabWidthPx * selectedIndex
    }
    val rightTargetPx = leftTargetPx + tabWidthPx

    val leadingSpring = remember(reducedMotion) {
        if (reducedMotion) tween<Float>(120) else spring(dampingRatio = 0.76f, stiffness = 1600f)
    }
    val trailingSpring = remember(reducedMotion) {
        if (reducedMotion) tween<Float>(120) else spring(dampingRatio = 0.82f, stiffness = 1100f)
    }
    val dragTrackingSpring = remember(reducedMotion) {
        if (reducedMotion) tween<Float>(120) else spring(dampingRatio = 0.88f, stiffness = 3600f)
    }

    val animatedLeftState = animateFloatAsState(
        targetValue = leftTargetPx,
        animationSpec = when {
            isDragging -> dragTrackingSpring
            movingForward -> trailingSpring
            else -> leadingSpring
        },
        label = "category_pill_left"
    )
    val animatedRightState = animateFloatAsState(
        targetValue = rightTargetPx,
        animationSpec = when {
            isDragging -> dragTrackingSpring
            movingForward -> leadingSpring
            else -> trailingSpring
        },
        label = "category_pill_right"
    )
    val dragFractionState = animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1f else 0f,
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "category_pill_drag_lift"
    )

    val barBorderBrush = rememberLiquidGlassBorderBrush(
        isDark = isDark,
        liquidGlassEnabled = effectiveLiquidGlass
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val glassPillBorder = remember(isDark, primaryColor) {
        Brush.verticalGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.45f),
                    primaryColor.copy(alpha = 0.24f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.80f),
                    primaryColor.copy(alpha = 0.26f)
                )
            }
        )
    }

    Surface(
        shape = CircleShape,
        color = if (effectiveLiquidGlass) Color.Transparent else MaterialTheme.appSurfaces.navChromeContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = 1.dp,
            brush = if (effectiveLiquidGlass) {
                barBorderBrush
            } else {
                SolidColor(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
            }
        ),
        tonalElevation = if (effectiveLiquidGlass) 0.dp else 4.dp,
        shadowElevation = if (effectiveLiquidGlass) 10.dp else 8.dp,
        modifier = modifier
            .widthIn(max = 312.dp)
            .fillMaxWidth()
            .graphicsLayer {
                translationX = overshootState.value
            }
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                val sz = coords.size
                if (pillOffsetInRoot != pos) pillOffsetInRoot = pos
                if (pillSizePx != sz) pillSizePx = sz
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
        ) {
            LiquidGlassBarBackground(
                liquidGlassEnabled = effectiveLiquidGlass,
                isDark = isDark,
                backdropLayer = if (motionConfig.enableBlurEffects) backdropLayer else null,
                pillOffsetInRoot = pillOffsetInRoot,
                containerOffsetInRoot = containerOffsetInRoot,
                pillSizePx = pillSizePx
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
                    .pointerInput(rowWidthPx) {
                        if (rowWidthPx <= 0 || tabWidthPx <= 0f) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downX = down.position.x
                            val downY = down.position.y
                            val downIndex = (downX / tabWidthPx).toInt().coerceIn(0, categories.lastIndex)
                            val longPressTimeout = viewConfiguration.longPressTimeoutMillis.coerceAtMost(220L)
                            val touchSlop = viewConfiguration.touchSlop

                            var isScrubbing = false
                            var pointerReleased = false
                            var currentHoverIndex = downIndex

                            withTimeoutOrNull(longPressTimeout) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || !change.pressed) {
                                        pointerReleased = true
                                        change?.consume()
                                        break
                                    }
                                    val dx = abs(change.position.x - downX)
                                    val dy = abs(change.position.y - downY)
                                    if (dx > touchSlop && dx >= dy) {
                                        isScrubbing = true
                                        isDragging = true
                                        dragCenterPx = change.position.x.coerceIn(
                                            tabWidthPx / 2f,
                                            (rowWidthPx - tabWidthPx / 2f).coerceAtLeast(tabWidthPx / 2f)
                                        )
                                        currentHoverIndex = (change.position.x / tabWidthPx).toInt()
                                            .coerceIn(0, categories.lastIndex)
                                        hoverIndex = currentHoverIndex
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        change.consume()
                                        break
                                    }
                                }
                            }

                            if (pointerReleased) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (downIndex != currentSelectedIndex) {
                                    movingForward = downIndex > currentSelectedIndex
                                    currentOnSelectCategory(categories[downIndex])
                                }
                                return@awaitEachGesture
                            }

                            if (!isScrubbing) {
                                isScrubbing = true
                                isDragging = true
                                dragCenterPx = downX.coerceIn(
                                    tabWidthPx / 2f,
                                    (rowWidthPx - tabWidthPx / 2f).coerceAtLeast(tabWidthPx / 2f)
                                )
                                currentHoverIndex = downIndex
                                hoverIndex = downIndex
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    isDragging = false
                                    rawOvershootPx = 0f
                                    change?.consume()
                                    if (currentHoverIndex != currentSelectedIndex) {
                                        movingForward = currentHoverIndex > currentSelectedIndex
                                        currentOnSelectCategory(categories[currentHoverIndex])
                                    }
                                    break
                                }
                                change.consume()
                                val rawX = change.position.x
                                rawOvershootPx = when {
                                    rawX < 0f -> rawX
                                    rawX > rowWidthPx.toFloat() -> rawX - rowWidthPx.toFloat()
                                    else -> 0f
                                }
                                dragCenterPx = rawX.coerceIn(
                                    tabWidthPx / 2f,
                                    (rowWidthPx - tabWidthPx / 2f).coerceAtLeast(tabWidthPx / 2f)
                                )
                                val nextIndex = (rawX / tabWidthPx).toInt().coerceIn(0, categories.lastIndex)
                                if (nextIndex != currentHoverIndex) {
                                    currentHoverIndex = nextIndex
                                    hoverIndex = nextIndex
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    }
            ) {
                // GPU-only sliding active pill indicator (zero relayout during drag/swipe)
                if (tabWidthPx > 0f && rowHeightPx > 0) {
                    val tabWidthDp = with(density) { tabWidthPx.toDp() }
                    val pillHeightDp = with(density) { rowHeightPx.toDp() }

                    Box(
                        modifier = Modifier
                            .width(tabWidthDp)
                            .height(pillHeightDp)
                            .graphicsLayer {
                                val left = if (isPagerDriven) leftTargetPx else animatedLeftState.value
                                val right = if (isPagerDriven) rightTargetPx else animatedRightState.value
                                val dragFrac = dragFractionState.value
                                val widthRatio = ((right - left) / tabWidthPx).coerceIn(0.45f, 1.8f)
                                val pagerStretch = if (pagerState != null && !reducedMotion) {
                                    val f = abs(pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                                    sin(f * Math.PI).toFloat()
                                } else {
                                    0f
                                }
                                val liftScale = 1f + (0.06f * dragFrac)
                                translationX = left + ((right - left) - tabWidthPx) * 0.5f
                                scaleX = (widthRatio + pagerStretch * 0.10f) * liftScale
                                scaleY = (1f - pagerStretch * 0.04f) * liftScale
                            }
                            .clip(CircleShape)
                            .drawBehind {
                                val dragFrac = dragFractionState.value
                                if (effectiveLiquidGlass) {
                                    val topColor = if (isDark) {
                                        Color.White.copy(alpha = 0.22f + 0.08f * dragFrac)
                                    } else {
                                        primaryColor.copy(alpha = 0.18f + 0.06f * dragFrac)
                                    }
                                    val bottomColor = if (isDark) {
                                        primaryColor.copy(alpha = 0.16f + 0.06f * dragFrac)
                                    } else {
                                        primaryColor.copy(alpha = 0.10f + 0.04f * dragFrac)
                                    }
                                    drawRect(
                                        brush = Brush.verticalGradient(listOf(topColor, bottomColor))
                                    )
                                } else {
                                    drawRect(color = primaryColor)
                                }
                            }
                            .then(
                                if (effectiveLiquidGlass) {
                                    Modifier.border(0.75.dp, glassPillBorder, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .selectableGroup()
                        .onSizeChanged { size ->
                            if (rowWidthPx != size.width) rowWidthPx = size.width
                            if (rowHeightPx != size.height) rowHeightPx = size.height
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val activeIndex = if (isDragging) hoverIndex else selectedIndex
                    val effectsSpec = remember(reducedMotion) {
                        if (reducedMotion) tween<Float>(120) else NosvedMotion.effectsFast()
                    }
                    categories.forEachIndexed { index, category ->
                        val isSelected = index == activeIndex
                        val icon = when (category) {
                            LibraryCategory.ALL -> Icons.Filled.VideoLibrary
                            LibraryCategory.MOVIES -> Icons.Filled.Movie
                            LibraryCategory.SHOWS -> Icons.Filled.Tv
                        }

                        val targetContentColor = when {
                            isSelected && effectiveLiquidGlass -> MaterialTheme.colorScheme.primary
                            isSelected -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val contentColor by animateColorAsState(
                            targetValue = targetContentColor,
                            animationSpec = if (reducedMotion) tween(120) else NosvedMotion.effectsFast(),
                            label = "category_content_color_${category.name}"
                        )

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = category.displayName,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp
                                ),
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (index < categories.lastIndex) {
                            val showDivider = index != activeIndex && (index + 1) != activeIndex
                            val dividerAlpha = animateFloatAsState(
                                targetValue = if (showDivider) 0.32f else 0f,
                                animationSpec = effectsSpec,
                                label = "category_divider_alpha_$index"
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight(0.48f)
                                    .graphicsLayer { alpha = dividerAlpha.value }
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }
                }
            }
        }
    }
}
