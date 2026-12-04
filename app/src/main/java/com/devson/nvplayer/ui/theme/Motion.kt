package com.devson.nvplayer.ui.theme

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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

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
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = NosvedMotion.pressScaleSpec(),
        label = "pressSpringScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
