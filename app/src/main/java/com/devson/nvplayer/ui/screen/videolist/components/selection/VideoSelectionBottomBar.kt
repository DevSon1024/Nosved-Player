package com.devson.nvplayer.ui.screens.videolist.components.selection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.ui.common.components.LiquidGlassBarBackground
import com.devson.nvplayer.ui.common.components.rememberLiquidGlassBorderBrush
import com.devson.nvplayer.ui.theme.LocalMotionConfig
import com.devson.nvplayer.ui.theme.NosvedMotion
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.util.TagStatusDialog

@Composable
fun VideoSelectionBottomBar(
    selectedVideos: Set<Video>,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMarkStatus: (String) -> Unit,
    onAddToVault: (() -> Unit)? = null,
    onExtractSubtitles: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    liquidGlassEnabled: Boolean = true,
    backdropLayer: GraphicsLayer? = null,
    containerOffsetInRoot: Offset = Offset.Zero
) {
    VideoSelectionBottomBar(
        selectedVideos = selectedVideos,
        onMove = onMove,
        onCopy = onCopy,
        onDelete = onDelete,
        onRename = onRename,
        onShare = onShare,
        onMarkStatus = onMarkStatus,
        onAddToVault = onAddToVault,
        onExtractSubtitles = onExtractSubtitles,
        onAddToPlaylist = onAddToPlaylist,
        liquidGlassEnabled = liquidGlassEnabled,
        backdropLayer = backdropLayer,
        containerOffsetInRoot = containerOffsetInRoot,
        showTagAndShare = true
    )
}

@Composable
fun VideoSelectionBottomBar(
    selectedVideos: Set<Video>,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMarkStatus: (String) -> Unit,
    onAddToVault: (() -> Unit)? = null,
    onExtractSubtitles: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    liquidGlassEnabled: Boolean = true,
    backdropLayer: GraphicsLayer? = null,
    containerOffsetInRoot: Offset = Offset.Zero,
    showTagAndShare: Boolean
) {
    var showTagDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val motionConfig = LocalMotionConfig.current
    val effectiveLiquidGlass = liquidGlassEnabled && motionConfig.enableBlurEffects
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var pillOffsetInRoot by remember { mutableStateOf(Offset.Zero) }
    var pillSizePx by remember { mutableStateOf(IntSize.Zero) }
    val barBorderBrush = rememberLiquidGlassBorderBrush(
        isDark = isDark,
        liquidGlassEnabled = effectiveLiquidGlass
    )

    if (showTagDialog) {
        TagStatusDialog(
            onDismiss = { showTagDialog = false },
            onConfirm = { status ->
                showTagDialog = false
                onMarkStatus(status)
            }
        )
    }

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
            border = BorderStroke(
                1.dp,
                if (effectiveLiquidGlass) barBorderBrush else SolidColor(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
            ),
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = NosvedMotion.spatialOrReduced(
                                motionConfig.reducedMotion,
                                NosvedMotion.spatialDefault()
                            )
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. Move
                    ActionColumn(
                        icon = Icons.AutoMirrored.Filled.DriveFileMove,
                        label = "Move",
                        onClick = onMove,
                        modifier = Modifier.weight(1f)
                    )
                    // 2. Share
                    if (showTagAndShare) {
                        ActionColumn(
                            icon = Icons.Filled.Share,
                            label = "Share",
                            onClick = onShare,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // 3. Delete
                    ActionColumn(
                        icon = Icons.Filled.Delete,
                        label = "Delete",
                        onClick = onDelete,
                        modifier = Modifier.weight(1f)
                    )
                    // 4. Rename with spring transition
                    if (selectedVideos.size == 1) {
                        ActionColumn(
                            icon = Icons.Filled.DriveFileRenameOutline,
                            label = "Rename",
                            onClick = onRename,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // 5. Playlist
                    if (onAddToPlaylist != null) {
                        ActionColumn(
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            label = "Playlist",
                            onClick = onAddToPlaylist,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // 6. More (Tag, Copy, Subtitle Extraction & Add to Vault)
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ActionColumn(
                            icon = Icons.Default.MoreVert,
                            label = "More",
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
                        ) {
                            if (showTagAndShare) {
                                DropdownMenuItem(
                                    text = { Text("Tag", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Label,
                                            contentDescription = "Tag",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        showTagDialog = true
                                    }
                                )
                            }
                            if (selectedVideos.size == 1 && onExtractSubtitles != null) {
                                DropdownMenuItem(
                                    text = { Text("Subtitle Extraction", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Subtitles,
                                            contentDescription = "Subtitle Extraction",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onExtractSubtitles()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Copy", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onCopy()
                                }
                            )
                            if (onAddToVault != null) {
                                DropdownMenuItem(
                                    text = { Text(if (selectedVideos.size > 1) "Add all to Vault (${selectedVideos.size})" else "Add to Vault", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = "Add to Vault",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onAddToVault()
                                    }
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
private fun ActionColumn(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    ActionColumn(
        icon = icon,
        label = label,
        onClick = onClick,
        modifier = Modifier
    )
}

@Composable
private fun ActionColumn(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true)
            ) { onClick() }
            .padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
