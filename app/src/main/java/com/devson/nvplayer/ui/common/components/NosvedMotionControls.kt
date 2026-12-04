package com.devson.nvplayer.ui.common.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.devson.nvplayer.ui.theme.NosvedMotion

/**
 * Material 3 Expressive Switch with spring-driven thumb travel, tactile squash-and-stretch
 * on press, no-bounce color transitions, and subtle haptic feedback.
 */
@Composable
fun NosvedSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() }
) {
    val haptic = LocalHapticFeedback.current
    val isPressed by interactionSource.collectIsPressedAsState()

    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = NosvedMotion.toggleSpatialSpec(),
        label = "nosvedSwitchProgress"
    )

    val thumbDiameter by animateDpAsState(
        targetValue = when {
            isPressed && enabled -> 28.dp
            checked -> 24.dp
            thumbContent != null -> 24.dp
            else -> 16.dp
        },
        animationSpec = NosvedMotion.toggleSpatialSpec(),
        label = "nosvedSwitchThumbSize"
    )

    val thumbWidthStretch by animateFloatAsState(
        targetValue = if (isPressed && enabled) 1.14f else 1f,
        animationSpec = NosvedMotion.pressScaleSpec(),
        label = "nosvedSwitchStretch"
    )

    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled && checked -> colors.disabledCheckedTrackColor
            !enabled -> colors.disabledUncheckedTrackColor
            checked -> colors.checkedTrackColor
            else -> colors.uncheckedTrackColor
        },
        animationSpec = NosvedMotion.fastEffectsSpec(),
        label = "nosvedSwitchTrackColor"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled && checked -> colors.disabledCheckedBorderColor
            !enabled -> colors.disabledUncheckedBorderColor
            checked -> colors.checkedBorderColor
            else -> colors.uncheckedBorderColor
        },
        animationSpec = NosvedMotion.fastEffectsSpec(),
        label = "nosvedSwitchBorderColor"
    )

    val thumbColor by animateColorAsState(
        targetValue = when {
            !enabled && checked -> colors.disabledCheckedThumbColor
            !enabled -> colors.disabledUncheckedThumbColor
            checked -> colors.checkedThumbColor
            else -> colors.uncheckedThumbColor
        },
        animationSpec = NosvedMotion.fastEffectsSpec(),
        label = "nosvedSwitchThumbColor"
    )

    val iconColor by animateColorAsState(
        targetValue = when {
            !enabled && checked -> colors.disabledCheckedIconColor
            !enabled -> colors.disabledUncheckedIconColor
            checked -> colors.checkedIconColor
            else -> colors.uncheckedIconColor
        },
        animationSpec = NosvedMotion.fastEffectsSpec(),
        label = "nosvedSwitchIconColor"
    )

    val trackWidth = 52.dp
    val trackHeight = 32.dp
    val borderWidth = if (checked) 0.dp else 2.dp

    val toggleModifier = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            interactionSource = interactionSource,
            indication = ripple(bounded = false, radius = 24.dp),
            onValueChange = { next ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(next)
            }
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(borderWidth, borderColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .then(toggleModifier)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val uncheckedCenterOffset = 4.dp.toPx()
                    val checkedCenterOffset = 20.dp.toPx()
                    val currentThumbPx = thumbDiameter.toPx()
                    val startOffset = uncheckedCenterOffset - (currentThumbPx - 16.dp.toPx()) / 2f
                    val endOffset = checkedCenterOffset - (currentThumbPx - 24.dp.toPx()) / 2f
                    translationX = startOffset + (endOffset - startOffset) * thumbProgress
                    scaleX = thumbWidthStretch
                    scaleY = if (isPressed && enabled) 0.94f else 1f
                }
                .size(thumbDiameter)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center
        ) {
            if (thumbContent != null) {
                CompositionLocalProvider(LocalContentColor provides iconColor) {
                    thumbContent()
                }
            }
        }
    }
}
