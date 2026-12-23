package com.devson.nvplayer.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.devson.nvplayer.util.DeviceCapabilityHelper

enum class NavAnimationStyle(val label: String) {
    EXPRESSIVE("Expressive"),
    PEEK("Peek"),
    SOFT_FADE("Soft fade");

    companion object {
        fun fromKey(key: String?): NavAnimationStyle =
            entries.firstOrNull { it.name == key } ?: EXPRESSIVE
    }
}

@Immutable
data class MotionConfig(
    val reducedMotion: Boolean = false,
    val navAnimationStyle: NavAnimationStyle = NavAnimationStyle.EXPRESSIVE,
    val enableBlurEffects: Boolean = false
)

val LocalMotionConfig = staticCompositionLocalOf { MotionConfig() }
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun rememberMotionConfig(
    navAnimationStyle: NavAnimationStyle = NavAnimationStyle.EXPRESSIVE,
    requestedBlur: Boolean = true
): MotionConfig {
    val context = LocalContext.current
    val reducedMotion = rememberSystemReducedMotion()
    val supportsBlur = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !DeviceCapabilityHelper.isLowRamDevice(context)
    }
    return remember(reducedMotion, navAnimationStyle, requestedBlur, supportsBlur) {
        MotionConfig(
            reducedMotion = reducedMotion,
            navAnimationStyle = navAnimationStyle,
            enableBlurEffects = requestedBlur && supportsBlur
        )
    }
}

/**
 * Custom Material 3 Expressive motion tokens and physics specs for Nosved Player.
 * Spatial specs use tuned springs for physical continuity; effects specs use
 * DampingRatioNoBouncy to prevent alpha/color overshoot.
 */
object NosvedMotion {
    const val FAB_MENU_STIFFNESS = 65f
    const val FAB_MENU_SECONDARY_STIFFNESS = 52f
    const val FAB_MENU_DAMPING = 0.76f

    const val FAB_MORPH_STIFFNESS = 95f
    const val FAB_MORPH_DAMPING = 0.72f

    const val TOGGLE_STIFFNESS = 380f
    const val TOGGLE_DAMPING = 0.70f

    const val PRESS_STIFFNESS = 500f
    const val PRESS_DAMPING = 0.78f

    // Material 3 Easing Tokens (m3.material.io/styles/motion/easing-and-duration/tokens-specs)
    val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val EmphasizedEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    val StandardDecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)
    val StandardAccelerateEasing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    // Material 3 Duration Scale Tokens (ms)
    const val DURATION_SHORT_1 = 50
    const val DURATION_SHORT_2 = 100
    const val DURATION_SHORT_3 = 150
    const val DURATION_SHORT_4 = 200
    const val DURATION_MEDIUM_1 = 250
    const val DURATION_MEDIUM_2 = 300
    const val DURATION_MEDIUM_3 = 350
    const val DURATION_MEDIUM_4 = 400
    const val DURATION_LONG_1 = 450
    const val DURATION_LONG_2 = 500
    const val DURATION_LONG_3 = 550
    const val DURATION_LONG_4 = 600

    fun <T> emphasizedEnterSpec(
        durationMillis: Int = DURATION_MEDIUM_4,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = EmphasizedDecelerateEasing
    )

    fun <T> emphasizedExitSpec(
        durationMillis: Int = DURATION_SHORT_4,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = EmphasizedAccelerateEasing
    )

    fun <T> emphasizedInScreenSpec(
        durationMillis: Int = DURATION_LONG_2,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = EmphasizedEasing
    )

    fun <T> standardEnterSpec(
        durationMillis: Int = DURATION_MEDIUM_1,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = StandardDecelerateEasing
    )

    fun <T> standardExitSpec(
        durationMillis: Int = DURATION_SHORT_4,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = StandardAccelerateEasing
    )

    fun <T> standardInScreenSpec(
        durationMillis: Int = DURATION_MEDIUM_2,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = delayMillis,
        easing = StandardEasing
    )

    fun <T> fabMenuSpatialSpec(
        stiffness: Float = FAB_MENU_STIFFNESS,
        dampingRatio: Float = FAB_MENU_DAMPING
    ): FiniteAnimationSpec<T> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    fun fabMenuOffsetSpec(
        stiffness: Float = FAB_MENU_STIFFNESS,
        dampingRatio: Float = FAB_MENU_DAMPING
    ): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness
    )

    fun <T> fabMorphSpatialSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = FAB_MORPH_DAMPING,
        stiffness = FAB_MORPH_STIFFNESS
    )

    fun <T> toggleSpatialSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = TOGGLE_DAMPING,
        stiffness = TOGGLE_STIFFNESS
    )

    fun <T> pressScaleSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = PRESS_DAMPING,
        stiffness = PRESS_STIFFNESS
    )

    fun expandableContentSpec(): FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow
    )

    fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessVeryLow
    )

    fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessLow
    )

    fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    // M3 Expressive Spatial Springs (subtle overshoot: position, scale, indicator, sheets, FAB)
    val SpatialFastSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMedium
    )

    val SpatialDefaultSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )

    val SpatialSlowSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow
    )

    // M3 Expressive Effects Springs (critically damped, zero overshoot: alpha, color, elevation)
    val EffectsFastSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessHigh
    )

    val EffectsDefaultSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> spatialFast(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> spatialDefault(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> spatialSlow(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessLow
    )

    fun <T> effectsFast(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessHigh
    )

    fun <T> effectsDefault(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> spatialOrReduced(
        reducedMotion: Boolean,
        spec: FiniteAnimationSpec<T> = spatialDefault()
    ): FiniteAnimationSpec<T> = if (reducedMotion) tween(120) else spec

    fun <T> effectsOrReduced(
        reducedMotion: Boolean,
        spec: FiniteAnimationSpec<T> = effectsDefault()
    ): FiniteAnimationSpec<T> = if (reducedMotion) tween(120) else spec
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object NosvedMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessLow
    )

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = spring(
        dampingRatio = NosvedMotion.FAB_MENU_DAMPING,
        stiffness = NosvedMotion.FAB_MENU_STIFFNESS
    )

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        NosvedMotion.defaultEffectsSpec()

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        NosvedMotion.fastEffectsSpec()

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        NosvedMotion.slowEffectsSpec()
}

/**
 * Applies a subtle tactile spring scale when pressed using [interactionSource].
 */
fun Modifier.pressSpringScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true
): Modifier = composed {
    val reducedMotion = LocalMotionConfig.current.reducedMotion || LocalReducedMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reducedMotion) pressedScale else 1f,
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "pressSpringScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * GPU-accelerated expressive press scale modifier using [graphicsLayer] only.
 */
fun Modifier.expressivePressScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null
): Modifier = composed {
    val reducedMotion = LocalMotionConfig.current.reducedMotion || LocalReducedMotion.current
    val resolvedSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by resolvedSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reducedMotion) pressedScale else 1f,
        animationSpec = NosvedMotion.spatialOrReduced(reducedMotion, NosvedMotion.spatialFast()),
        label = "expressivePressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
