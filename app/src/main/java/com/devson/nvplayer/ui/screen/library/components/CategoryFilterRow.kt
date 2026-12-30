package com.devson.nvplayer.ui.screen.library.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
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
import com.devson.nvplayer.ui.theme.expressivePressScale

@Composable
fun CategoryFilterRow(
    selectedCategory: LibraryCategory,
    onSelectCategory: (LibraryCategory) -> Unit,
    modifier: Modifier = Modifier,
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

    var pillOffsetInRoot by remember { mutableStateOf(Offset.Zero) }
    var pillSizePx by remember { mutableStateOf(IntSize.Zero) }
    var rowHeightPx by remember { mutableStateOf(0) }

    // Track each segment's (leftPx, widthPx) inside the inner Row for smooth sliding pill
    val segmentBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val activeBounds = segmentBounds[selectedIndex]

    val spatialSpec = remember(reducedMotion) {
        if (reducedMotion) tween<Float>(120) else NosvedMotion.spatialFast()
    }
    val effectsSpec = remember(reducedMotion) {
        if (reducedMotion) tween<Float>(120) else NosvedMotion.effectsFast()
    }

    val animatedPillLeft by animateFloatAsState(
        targetValue = activeBounds?.first ?: 0f,
        animationSpec = spatialSpec,
        label = "category_pill_left"
    )
    val animatedPillWidth by animateFloatAsState(
        targetValue = activeBounds?.second ?: 0f,
        animationSpec = spatialSpec,
        label = "category_pill_width"
    )

    val barBorderBrush = rememberLiquidGlassBorderBrush(
        isDark = isDark,
        liquidGlassEnabled = effectiveLiquidGlass
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val glassPillFill = remember(isDark, primaryColor) {
        Brush.verticalGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.22f),
                    primaryColor.copy(alpha = 0.16f)
                )
            } else {
                listOf(
                    primaryColor.copy(alpha = 0.18f),
                    primaryColor.copy(alpha = 0.10f)
                )
            }
        )
    }
    val glassPillBorder = remember(isDark, primaryColor) {
        Brush.verticalGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.42f),
                    primaryColor.copy(alpha = 0.20f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.78f),
                    primaryColor.copy(alpha = 0.24f)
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
            .wrapContentWidth()
            .widthIn(max = 360.dp)
            .onGloballyPositioned { coords ->
                pillOffsetInRoot = coords.positionInRoot()
                pillSizePx = coords.size
            }
    ) {
        Box(
            modifier = Modifier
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
                    .padding(4.dp)
            ) {
                // Sliding active pill indicator
                if (activeBounds != null && animatedPillWidth > 0f && rowHeightPx > 0) {
                    val pillWidthDp = with(density) { animatedPillWidth.toDp() }
                    val pillHeightDp = with(density) { rowHeightPx.toDp() }

                    Box(
                        modifier = Modifier
                            .width(pillWidthDp)
                            .height(pillHeightDp)
                            .graphicsLayer {
                                translationX = animatedPillLeft
                            }
                            .clip(CircleShape)
                            .drawBehind {
                                if (effectiveLiquidGlass) {
                                    drawRect(brush = glassPillFill)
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
                        .height(IntrinsicSize.Min)
                        .selectableGroup()
                        .onGloballyPositioned { coords ->
                            rowHeightPx = coords.size.height
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    categories.forEachIndexed { index, category ->
                        val isSelected = index == selectedIndex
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
                                .onGloballyPositioned { coords ->
                                    segmentBounds[index] =
                                        coords.positionInParent().x to coords.size.width.toFloat()
                                }
                                .expressivePressScale(pressedScale = 0.96f)
                                .clip(CircleShape)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.Tab,
                                    onClick = {
                                        if (!isSelected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectCategory(category)
                                        }
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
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
                            val showDivider = index != selectedIndex && (index + 1) != selectedIndex
                            val dividerAlpha by animateFloatAsState(
                                targetValue = if (showDivider) 0.32f else 0f,
                                animationSpec = effectsSpec,
                                label = "category_divider_alpha_$index"
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight(0.48f)
                                    .graphicsLayer { alpha = dividerAlpha }
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }
                }
            }
        }
    }
}
