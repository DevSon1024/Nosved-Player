package com.devson.nvplayer.ui.screen.videolist.components.video

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.domain.model.ViewSettings
import com.devson.nvplayer.ui.screen.videolist.components.common.VideoMetadataChips
import com.devson.nvplayer.ui.screen.videolist.components.common.VideoWatchState
import com.devson.nvplayer.ui.screen.videolist.components.common.WatchProgressBar
import com.devson.nvplayer.ui.screen.videolist.components.common.WatchStateBadge
import com.devson.nvplayer.ui.screen.videolist.components.common.getWatchState
import com.devson.nvplayer.ui.theme.appSurfaces

private val CinemaCardShape = RoundedCornerShape(18.dp)
private val GridCardShape = RoundedCornerShape(14.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoGridItem(
    video: Video,
    settings: ViewSettings,
    isSelected: Boolean = false,
    isRecentlyPlayed: Boolean = false,
    isFavorite: Boolean = false,
    isWatchLater: Boolean = false,
    lastPositionMs: Long = 0L,
    onClick: (Video) -> Unit,
    onLongClick: (Video) -> Unit,
    onToggleFavorite: ((Video) -> Unit)? = null,
    onToggleWatchLater: ((Video) -> Unit)? = null,
    onAddToPlaylist: ((Video) -> Unit)? = null
) {
    val haptic  = LocalHapticFeedback.current
    val isDense = settings.gridColumns >= 3
    val watchState = remember(lastPositionMs, video.duration, video.dateAdded, settings.newVideoDaysThreshold) {
        getWatchState(lastPositionMs, video.duration, video.dateAdded, settings.newVideoDaysThreshold)
    }
    val displayTitle = remember(video.title, settings.showFileExtension) {
        if (settings.showFileExtension) video.title
        else video.title.substringBeforeLast(".")
    }
 
    val normalBg = MaterialTheme.appSurfaces.cardContainer
    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            isRecentlyPlayed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f).compositeOver(normalBg)
            else -> normalBg
        },
        animationSpec = tween(180),
        label = "gridItemBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isRecentlyPlayed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "gridItemBorder"
    )

    // Single-column (full-width cinema card)
    if (settings.gridColumns == 1) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .clip(CinemaCardShape)
                .combinedClickable(
                    onClick    = { onClick(video) },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick(video)
                    }
                ),
            shape     = CinemaCardShape,
            colors    = CardDefaults.cardColors(containerColor = bgColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border    = if (isSelected || isRecentlyPlayed) BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor) else null
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Wide thumbnail
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .then(if (watchState is VideoWatchState.Completed) Modifier.alpha(0.6f) else Modifier)
                ) {
                    if (settings.showThumbnail) {
                        VideoThumbnail(
                            uri = video.uri,
                            modifier = Modifier.fillMaxSize(),
                            showPlayIcon = !isSelected
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(
                                if (watchState is VideoWatchState.InProgress)
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                                else
                                    MaterialTheme.appSurfaces.nestedContainer
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Movie, null, Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                        }
                    }
                    if (!isSelected) {
                        WatchStateBadge(watchState, isLarge = true)
                        VideoThumbnailBadges(video, settings, isGrid = true)
                        if (isFavorite) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Favorite,
                                        contentDescription = "Favorite",
                                        tint = Color(0xFFFF4D6D),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    WatchProgressBar(lastPositionMs, video.duration)
                    ThumbnailSelectionOverlay(isSelected)
                }
 
                // Info strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            style      = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines   = 2,
                            overflow   = TextOverflow.Ellipsis,
                            color      = when {
                                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                isRecentlyPlayed -> MaterialTheme.colorScheme.primary
                                watchState is VideoWatchState.Completed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        VideoMetadataChips(video, settings, lastPositionMs, isGrid = true)
                    }
                    if (onToggleFavorite != null || onToggleWatchLater != null || onAddToPlaylist != null) {
                        GridVideoOverflowMenu(
                            video = video,
                            isFavorite = isFavorite,
                            isWatchLater = isWatchLater,
                            onToggleFavorite = onToggleFavorite,
                            onToggleWatchLater = onToggleWatchLater,
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }
        return
    }
 
    // Multi-column compact card
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(if (isDense) 1f else 0.82f)
            .clip(GridCardShape)
            .combinedClickable(
                onClick    = { onClick(video) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick(video)
                }
            ),
        shape     = GridCardShape,
        colors    = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border    = if (isSelected || isRecentlyPlayed) BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor) else null
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Thumbnail fills most of the card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(if (watchState is VideoWatchState.Completed) Modifier.alpha(0.6f) else Modifier)
            ) {
                if (settings.showThumbnail) {
                    VideoThumbnail(
                        uri = video.uri,
                        modifier = Modifier.fillMaxSize(),
                        showPlayIcon = !isSelected && !isDense
                    )
                } else {
                    Box(
                        Modifier.fillMaxSize().background(
                            if (watchState is VideoWatchState.InProgress)
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                            else
                                MaterialTheme.appSurfaces.nestedContainer
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Movie, null, Modifier.size(if (isDense) 28.dp else 36.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                    }
                }

                if (!isSelected) {
                    WatchStateBadge(watchState, isLarge = settings.gridColumns <= 2)
                    VideoThumbnailBadges(video, settings, isGrid = true)
                    if (isFavorite) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(22.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = "Favorite",
                                    tint = Color(0xFFFF4D6D),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
 
                // Watch-progress bar
                WatchProgressBar(lastPositionMs, video.duration)
 
                // Selection overlay
                ThumbnailSelectionOverlay(isSelected, isDense)
            }
 
            // Bottom label (hidden in dense >=3 columns - too cramped)
            if (!isDense) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, top = 6.dp, end = 4.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            style      = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines   = 2,
                            overflow   = TextOverflow.Ellipsis,
                            color      = when {
                                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                isRecentlyPlayed -> MaterialTheme.colorScheme.primary
                                watchState is VideoWatchState.Completed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        VideoMetadataChips(video, settings, lastPositionMs, isGrid = true)
                    }
                    if (onToggleFavorite != null || onToggleWatchLater != null || onAddToPlaylist != null) {
                        GridVideoOverflowMenu(
                            video = video,
                            isFavorite = isFavorite,
                            isWatchLater = isWatchLater,
                            onToggleFavorite = onToggleFavorite,
                            onToggleWatchLater = onToggleWatchLater,
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GridVideoOverflowMenu(
    video: Video,
    isFavorite: Boolean,
    isWatchLater: Boolean,
    onToggleFavorite: ((Video) -> Unit)?,
    onToggleWatchLater: ((Video) -> Unit)?,
    onAddToPlaylist: ((Video) -> Unit)?
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = "More options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            if (onToggleFavorite != null) {
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "Unfavorite" else "Favorite") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isFavorite) Color(0xFFFF4D6D) else LocalContentColor.current
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onToggleFavorite(video)
                    }
                )
            }
            if (onToggleWatchLater != null) {
                DropdownMenuItem(
                    text = { Text(if (isWatchLater) "Remove from Watch Later" else "Add to Watch Later") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isWatchLater) Icons.Filled.WatchLater else Icons.Outlined.WatchLater,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onToggleWatchLater(video)
                    }
                )
            }
            if (onAddToPlaylist != null) {
                DropdownMenuItem(
                    text = { Text("Add to Playlist...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist(video)
                    }
                )
            }
        }
    }
}
