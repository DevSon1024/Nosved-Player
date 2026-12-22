package com.devson.nvplayer.ui.navigation.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devson.nvplayer.feature.vault.api.VaultFeatureProvider
import com.devson.nvplayer.ui.common.components.LiquidGlassBarBackground
import com.devson.nvplayer.ui.common.components.rememberLiquidGlassBorderBrush
import com.devson.nvplayer.ui.theme.LocalMotionConfig
import com.devson.nvplayer.ui.theme.LocalReducedMotion
import com.devson.nvplayer.ui.theme.NosvedMotion
import com.devson.nvplayer.ui.theme.appSurfaces
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

private const val LIQUID_CAPSULE_SHADER_SRC = """
    uniform float2 resolution;
    uniform float dragFraction;
    uniform float isDark;

    half4 main(float2 fragCoord) {
        float2 size = max(resolution, float2(1.0));
        float2 uv = fragCoord / size;
        float radius = size.y * 0.5;
        float2 center = size * 0.5;
        float2 p = fragCoord - center;
        float2 halfBox = max(size * 0.5 - float2(radius), float2(0.0));
        float2 q = abs(p) - halfBox;
        float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;

        float topHighlight = pow(clamp(1.0 - uv.y, 0.0, 1.0), 1.6);
        float edgeGlow = smoothstep(-10.0, 0.0, dist);
        float centerSheen = exp(-pow((uv.x - 0.5) * 1.9, 2.0)) * topHighlight;

        half3 baseCol = isDark > 0.5 ? half3(0.90, 0.93, 1.0) : half3(1.0, 1.0, 1.0);
        float baseAlpha = isDark > 0.5
            ? (0.14 + 0.08 * topHighlight + 0.06 * edgeGlow + 0.08 * dragFraction)
            : (0.42 + 0.20 * topHighlight + 0.12 * edgeGlow + 0.10 * dragFraction);

        float finalAlpha = clamp(baseAlpha + centerSheen * (0.08 + 0.06 * dragFraction), 0.0, 0.90);
        return half4(baseCol * finalAlpha, finalAlpha);
    }
"""

@Immutable
data class NavigationTabItem(
    val route: String,
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

/**
 * Lightweight, zero-jank collapse-on-scroll controller for [CapsuleNavigationBar].
 * Updates [collapseFraction] (0f = expanded, 1f = collapsed) in a snapshot float state
 * that should be read strictly inside [graphicsLayer] to avoid Scaffold relayout.
 */
class FloatingNavScrollBehavior(
    private val collapseRangePx: Float = 240f
) {
    var collapseFraction by mutableFloatStateOf(0f)
        private set

    fun expand() {
        collapseFraction = 0f
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val delta = available.y
            if (delta < -1f) {
                // Scrolling down -> hide dock smoothly
                collapseFraction = (collapseFraction + (-delta) / collapseRangePx).coerceIn(0f, 1f)
            } else if (delta > 1f) {
                // Scrolling up -> reveal dock immediately
                collapseFraction = (collapseFraction - (delta * 1.35f) / collapseRangePx).coerceIn(0f, 1f)
            }
            return Offset.Zero
        }
    }
}

@Composable
fun rememberFloatingNavScrollBehavior(
    enabled: Boolean = true
): FloatingNavScrollBehavior {
    val density = LocalDensity.current
    val rangePx = with(density) { 120.dp.toPx() }
    return remember(rangePx, enabled) {
        FloatingNavScrollBehavior(collapseRangePx = rangePx)
    }.also { behavior ->
        if (!enabled && behavior.collapseFraction != 0f) {
            behavior.expand()
        }
    }
}

@Composable
fun CapsuleNavigationBar(
    visible: Boolean,
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onTabReselect: ((String) -> Unit)? = null,
    liquidGlassEnabled: Boolean = true,
    backdropLayer: GraphicsLayer? = null,
    containerOffsetInRoot: Offset = Offset.Zero,
    pagerState: PagerState? = null,
    scrollBehavior: FloatingNavScrollBehavior? = null,
    autoHideOnScroll: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val motionConfig = LocalMotionConfig.current
    val reducedMotion = motionConfig.reducedMotion || LocalReducedMotion.current
    val effectiveLiquidGlass = liquidGlassEnabled && motionConfig.enableBlurEffects
    var lastClickTime by remember { mutableLongStateOf(0L) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isImeOpen = WindowInsets.ime.getBottom(density) > 0
    val effectiveVisible = visible && !isImeOpen

    val showVaultTab = remember { VaultFeatureProvider.get().isEnabled }
    val items = remember(showVaultTab) {
        buildList {
            add(
                NavigationTabItem(
                    route = "library",
                    title = "Library",
                    selectedIcon = Icons.Filled.VideoLibrary,
                    unselectedIcon = Icons.Outlined.VideoLibrary
                )
            )
            add(
                NavigationTabItem(
                    route = "video_list",
                    title = "Folders",
                    selectedIcon = Icons.Filled.Folder,
                    unselectedIcon = Icons.Outlined.Folder
                )
            )
            if (showVaultTab) {
                add(
                    NavigationTabItem(
                        route = "vault",
                        title = "Vault",
                        selectedIcon = Icons.Filled.Lock,
                        unselectedIcon = Icons.Outlined.Lock
                    )
                )
            }
            add(
                NavigationTabItem(
                    route = "settings",
                    title = "Settings",
                    selectedIcon = Icons.Filled.Settings,
                    unselectedIcon = Icons.Outlined.Settings
                )
            )
        }
    }

    val activeIndex = items.indexOfFirst { it.route == currentRoute }
    val currentActiveIndex by rememberUpdatedState(activeIndex)
    val currentOnNavigate by rememberUpdatedState(onNavigate)
    val currentOnTabReselect by rememberUpdatedState(onTabReselect)
    var targetIndex by remember {
        mutableIntStateOf(if (activeIndex >= 0) activeIndex else 0)
    }
    var movingForward by remember { mutableStateOf(true) }
    var isDragging by remember { mutableStateOf(false) }
    var dragCenterPx by remember { mutableFloatStateOf(0f) }
    var rawOvershootPx by remember { mutableFloatStateOf(0f) }
    val maxRubberBandPx = with(density) { 10.dp.toPx() }
    val animatedOvershootPx by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) {
            tanh(rawOvershootPx / (maxRubberBandPx * 4f)) * maxRubberBandPx
        } else {
            0f
        },
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "dock_rubber_band"
    )

    // Keep target index in sync with external navigation (e.g. back press or deep link)
    LaunchedEffect(currentRoute) {
        scrollBehavior?.expand()
        if (!isDragging && activeIndex >= 0 && activeIndex != targetIndex) {
            movingForward = activeIndex > targetIndex
            targetIndex = activeIndex
        }
    }

    var barWidthPx by remember { mutableIntStateOf(0) }
    var barHeightPx by remember { mutableIntStateOf(0) }
    var pillOffsetInRoot by remember { mutableStateOf(Offset.Zero) }
    var pillSizePx by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    val tabWidthPx = if (items.isNotEmpty() && barWidthPx > 0) {
        barWidthPx.toFloat() / items.size
    } else {
        0f
    }

    val isPagerDriven = pagerState != null && !isDragging && tabWidthPx > 0f
    val pagerContinuousPos = if (pagerState != null) {
        (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, (items.size - 1).coerceAtLeast(0).toFloat())
    } else {
        targetIndex.toFloat()
    }
    val pagerStretchFactor = if (pagerState != null && !reducedMotion) {
        val frac = pagerState.currentPageOffsetFraction.let { abs(it) }.coerceIn(0f, 1f)
        sin(frac * Math.PI).toFloat()
    } else {
        0f
    }

    val leftTargetPx = when {
        isDragging && tabWidthPx > 0f ->
            (dragCenterPx - tabWidthPx / 2f).coerceIn(0f, (barWidthPx - tabWidthPx).coerceAtLeast(0f))
        isPagerDriven -> pagerContinuousPos * tabWidthPx
        else -> tabWidthPx * targetIndex
    }
    val rightTargetPx = when {
        isDragging && tabWidthPx > 0f -> leftTargetPx + tabWidthPx
        isPagerDriven -> leftTargetPx + tabWidthPx
        else -> tabWidthPx * (targetIndex + 1)
    }

    val leadingSpring = remember(reducedMotion) {
        if (reducedMotion) NosvedMotion.effectsOrReduced(true)
        else spring<Float>(dampingRatio = 0.76f, stiffness = 1600f)
    }
    val trailingSpring = remember(reducedMotion) {
        if (reducedMotion) NosvedMotion.effectsOrReduced(true)
        else spring<Float>(dampingRatio = 0.82f, stiffness = 1100f)
    }
    val dragTrackingSpring = remember(reducedMotion) {
        if (reducedMotion) NosvedMotion.effectsOrReduced(true)
        else spring<Float>(dampingRatio = 0.88f, stiffness = 3600f)
    }

    val animatedLeftPx by animateFloatAsState(
        targetValue = leftTargetPx,
        animationSpec = when {
            isDragging -> dragTrackingSpring
            movingForward -> trailingSpring
            else -> leadingSpring
        },
        label = "liquid_pill_left"
    )

    val animatedRightPx by animateFloatAsState(
        targetValue = rightTargetPx,
        animationSpec = when {
            isDragging -> dragTrackingSpring
            movingForward -> leadingSpring
            else -> trailingSpring
        },
        label = "liquid_pill_right"
    )

    val effectiveLeftPx = if (isPagerDriven) leftTargetPx else animatedLeftPx
    val effectiveRightPx = if (isPagerDriven) rightTargetPx else animatedRightPx

    val dragFraction by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1f else 0f,
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "liquid_pill_drag_lift"
    )

    val barBorderBrush = rememberLiquidGlassBorderBrush(
        isDark = isDark,
        liquidGlassEnabled = effectiveLiquidGlass
    )

    val collapseOffsetPx = with(density) { 116.dp.toPx() }
    val collapseAnim = remember(reducedMotion) { if (reducedMotion) 0f else 1f }

    AnimatedVisibility(
        visible = effectiveVisible,
        enter = if (reducedMotion) {
            fadeIn(animationSpec = NosvedMotion.effectsOrReduced(true))
        } else {
            slideInVertically(
                animationSpec = NosvedMotion.spatialDefault(),
                initialOffsetY = { it * 2 }
            ) + fadeIn(
                animationSpec = NosvedMotion.effectsDefault()
            )
        },
        exit = if (reducedMotion) {
            fadeOut(animationSpec = NosvedMotion.effectsOrReduced(true))
        } else {
            slideOutVertically(
                animationSpec = NosvedMotion.spatialDefault(),
                targetOffsetY = { it * 2 }
            ) + fadeOut(
                animationSpec = NosvedMotion.effectsFast()
            )
        },
        modifier = modifier.graphicsLayer {
            val collapse = if (autoHideOnScroll) (scrollBehavior?.collapseFraction ?: 0f) else 0f
            translationY = collapse * collapseOffsetPx * collapseAnim
            translationX = animatedOvershootPx
            alpha = (1f - collapse * 0.25f).coerceIn(0f, 1f)
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = if (effectiveLiquidGlass) Color.Transparent else MaterialTheme.appSurfaces.navChromeContainer.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, if (effectiveLiquidGlass) barBorderBrush else androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))),
                tonalElevation = if (effectiveLiquidGlass) 0.dp else 6.dp,
                shadowElevation = if (effectiveLiquidGlass) 12.dp else 10.dp,
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        pillOffsetInRoot = coords.positionInRoot()
                        pillSizePx = coords.size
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
                        backdropLayer = backdropLayer,
                        pillOffsetInRoot = pillOffsetInRoot,
                        containerOffsetInRoot = containerOffsetInRoot,
                        pillSizePx = pillSizePx
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .pointerInput(items.size, barWidthPx) {
                                if (barWidthPx <= 0 || tabWidthPx <= 0f) return@pointerInput
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downX = down.position.x
                                    val downY = down.position.y
                                    val downIndex = (downX / tabWidthPx).toInt().coerceIn(0, items.lastIndex)
                                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis.coerceAtMost(220L)
                                    val touchSlop = viewConfiguration.touchSlop

                                    var isScrubbing = false
                                    var pointerReleased = false
                                    var currentHoverIndex = downIndex

                                    // Wait briefly to distinguish tap from long-press or immediate horizontal slide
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
                                                    (barWidthPx - tabWidthPx / 2f).coerceAtLeast(tabWidthPx / 2f)
                                                )
                                                currentHoverIndex = (change.position.x / tabWidthPx).toInt()
                                                    .coerceIn(0, items.lastIndex)
                                                targetIndex = currentHoverIndex
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                change.consume()
                                                break
                                            }
                                        }
                                    }

                                    if (pointerReleased) {
                                        val now = System.currentTimeMillis()
                                        if (downIndex == targetIndex) {
                                            if (now - lastClickTime > 150L) {
                                                lastClickTime = now
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                currentOnTabReselect?.invoke(items[downIndex].route)
                                            }
                                        } else {
                                            lastClickTime = now
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            movingForward = downIndex > targetIndex
                                            targetIndex = downIndex
                                            currentOnNavigate(items[downIndex].route)
                                        }
                                        return@awaitEachGesture
                                    }

                                    // Long-press timeout elapsed while finger stayed down
                                    if (!isScrubbing) {
                                        isScrubbing = true
                                        isDragging = true
                                        dragCenterPx = downX.coerceIn(
                                            tabWidthPx / 2f,
                                            (barWidthPx - tabWidthPx / 2f).coerceAtLeast(tabWidthPx / 2f)
                                        )
                                        currentHoverIndex = downIndex
                                        targetIndex = downIndex
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }

                                    // Track continuous sliding across options until finger lifts
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null) {
                                            isDragging = false
                                            rawOvershootPx = 0f
                                            if (currentActiveIndex >= 0) targetIndex = currentActiveIndex
                                            break
                                        }
                                        if (!change.pressed) {
                                            change.consume()
                                            isDragging = false
                                            rawOvershootPx = 0f
                                            val finalIndex = currentHoverIndex
                                            val now = System.currentTimeMillis()
                                            lastClickTime = now
                                            if (finalIndex != currentActiveIndex) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                movingForward = finalIndex > currentActiveIndex
                                                targetIndex = finalIndex
                                                currentOnNavigate(items[finalIndex].route)
                                            } else {
                                                targetIndex = finalIndex
                                            }
                                            break
                                        }

                                        change.consume()
                                        val minCenter = tabWidthPx / 2f
                                        val maxCenter = (barWidthPx - tabWidthPx / 2f).coerceAtLeast(minCenter)
                                        rawOvershootPx = when {
                                            change.position.x < minCenter -> change.position.x - minCenter
                                            change.position.x > maxCenter -> change.position.x - maxCenter
                                            else -> 0f
                                        }
                                        val clampedX = change.position.x.coerceIn(minCenter, maxCenter)
                                        dragCenterPx = clampedX
                                        val nextIndex = (change.position.x / tabWidthPx).toInt()
                                            .coerceIn(0, items.lastIndex)
                                        if (nextIndex != currentHoverIndex) {
                                            currentHoverIndex = nextIndex
                                            targetIndex = nextIndex
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            }
                    ) {
                        LiquidIndicatorPill(
                            leftPx = effectiveLeftPx,
                            rightPx = effectiveRightPx,
                            barHeightPx = barHeightPx,
                            tabWidthPx = tabWidthPx,
                            dragFraction = dragFraction,
                            extraStretchFactor = pagerStretchFactor,
                            isDark = isDark,
                            liquidGlassEnabled = effectiveLiquidGlass
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { size ->
                                    barWidthPx = size.width
                                    barHeightPx = size.height
                                },
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items.forEachIndexed { index, item ->
                                val isSelected = (index == targetIndex)
                                CapsuleNavItem(
                                    item = item,
                                    isSelected = isSelected,
                                    isScrubbing = isDragging && isSelected,
                                    liquidGlassEnabled = effectiveLiquidGlass,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidIndicatorPill(
    leftPx: Float,
    rightPx: Float,
    barHeightPx: Int,
    tabWidthPx: Float,
    dragFraction: Float,
    extraStretchFactor: Float = 0f,
    isDark: Boolean,
    liquidGlassEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (tabWidthPx <= 0f || barHeightPx <= 0) return

    val density = LocalDensity.current
    val minWidthPx = tabWidthPx * 0.45f
    val currentWidthPx = maxOf(rightPx - leftPx, minWidthPx)
    val widthDp = with(density) { currentWidthPx.toDp() }
    val heightDp = with(density) { barHeightPx.toDp() }

    val stretchFactor = ((currentWidthPx - tabWidthPx) / tabWidthPx).coerceIn(0f, 1f)
    val liftScale = 1f + (0.07f * dragFraction)
    val scaleY = (1f - (stretchFactor * 0.08f) - (extraStretchFactor * 0.04f)) * liftScale
    val scaleX = (1f + (stretchFactor * 0.03f) + (extraStretchFactor * 0.12f)) * liftScale

    val capsuleShader = remember(liquidGlassEnabled) {
        if (liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_CAPSULE_SHADER_SRC) }.getOrNull()
        } else {
            null
        }
    }

    val primaryTint = MaterialTheme.colorScheme.primary
    val fallbackBrush = remember(isDark, dragFraction, primaryTint) {
        Brush.verticalGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.22f + 0.08f * dragFraction),
                    primaryTint.copy(alpha = 0.16f + 0.06f * dragFraction)
                )
            } else {
                listOf(
                    primaryTint.copy(alpha = 0.16f + 0.06f * dragFraction),
                    primaryTint.copy(alpha = 0.09f + 0.05f * dragFraction)
                )
            }
        )
    }

    val solidPillColor = MaterialTheme.colorScheme.secondaryContainer
    val solidPillBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val rimBrush = remember(isDark, dragFraction, liquidGlassEnabled, solidPillBorderColor, primaryTint) {
        if (!liquidGlassEnabled) {
            Brush.verticalGradient(listOf(solidPillBorderColor, solidPillBorderColor))
        } else {
            Brush.verticalGradient(
                colors = if (isDark) {
                    listOf(
                        Color.White.copy(alpha = 0.48f + 0.18f * dragFraction),
                        primaryTint.copy(alpha = 0.24f)
                    )
                } else {
                    listOf(
                        primaryTint.copy(alpha = 0.34f + 0.12f * dragFraction),
                        primaryTint.copy(alpha = 0.14f)
                    )
                }
            )
        }
    }

    Box(
        modifier = modifier
            .width(widthDp)
            .height(heightDp)
            .graphicsLayer {
                translationX = leftPx
                this.scaleY = scaleY
                this.scaleX = scaleX
            }
            .padding(horizontal = 2.dp)
            .clip(CircleShape)
            .drawBehind {
                if (!liquidGlassEnabled) {
                    drawRect(color = solidPillColor)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && capsuleShader != null) {
                    capsuleShader.setFloatUniform("resolution", size.width, size.height)
                    capsuleShader.setFloatUniform("dragFraction", dragFraction)
                    capsuleShader.setFloatUniform("isDark", if (isDark) 1f else 0f)
                    drawRect(brush = ShaderBrush(capsuleShader))
                    drawRect(
                        color = primaryTint.copy(
                            alpha = if (isDark) (0.14f + 0.05f * dragFraction) else (0.15f + 0.06f * dragFraction)
                        )
                    )
                } else {
                    drawRect(brush = fallbackBrush)
                }
            }
            .border(
                width = if (liquidGlassEnabled) (0.75 + 0.35 * dragFraction).dp else 0.5.dp,
                brush = rimBrush,
                shape = CircleShape
            )
    )
}

@Composable
private fun CapsuleNavItem(
    item: NavigationTabItem,
    isSelected: Boolean,
    isScrubbing: Boolean,
    liquidGlassEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalMotionConfig.current.reducedMotion || LocalReducedMotion.current
    val selectionFraction by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "nav_item_selection"
    )

    val iconPop = remember { Animatable(1f) }
    var wasSelected by remember { mutableStateOf(isSelected) }
    LaunchedEffect(isSelected, reducedMotion) {
        if (isSelected && !wasSelected && !reducedMotion) {
            iconPop.snapTo(0.92f)
            iconPop.animateTo(1.12f, NosvedMotion.spatialFast())
            iconPop.animateTo(1f, NosvedMotion.spatialDefault())
        } else if (!isSelected) {
            iconPop.snapTo(1f)
        }
        wasSelected = isSelected
    }

    val iconColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (liquidGlassEnabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            }
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = NosvedMotion.effectsOrReduced(reducedMotion, NosvedMotion.effectsFast()),
        label = "nav_icon_color"
    )

    val textColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = NosvedMotion.effectsOrReduced(reducedMotion, NosvedMotion.effectsFast()),
        label = "nav_text_color"
    )

    val scale = iconPop.value + (if (isScrubbing && !reducedMotion) 0.04f else 0f)

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selectionFraction < 0.99f) {
                    Icon(
                        imageVector = item.unselectedIcon,
                        contentDescription = item.title,
                        tint = iconColor,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = 1f - selectionFraction
                                scaleX = 1f - (0.08f * selectionFraction)
                                scaleY = 1f - (0.08f * selectionFraction)
                            }
                    )
                }
                if (selectionFraction > 0.01f) {
                    Icon(
                        imageVector = item.selectedIcon,
                        contentDescription = item.title,
                        tint = iconColor,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = selectionFraction
                                scaleX = 0.92f + (0.08f * selectionFraction)
                                scaleY = 0.92f + (0.08f * selectionFraction)
                            }
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.title,
                fontSize = 11.sp,
                fontWeight = if (selectionFraction >= 0.5f) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
                maxLines = 1
            )
        }
    }
}
