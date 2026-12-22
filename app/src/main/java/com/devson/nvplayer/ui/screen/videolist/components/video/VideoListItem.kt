package com.devson.nvplayer.ui.screen.videolist.components.video

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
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
import androidx.compose.ui.unit.sp
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.domain.model.ViewSettings
import com.devson.nvplayer.ui.screen.videolist.components.common.VideoMetadataChips
import com.devson.nvplayer.ui.screen.videolist.components.common.VideoWatchState
import com.devson.nvplayer.ui.screen.videolist.components.common.WatchProgressBar
import com.devson.nvplayer.ui.screen.videolist.components.common.WatchStateBadge
import com.devson.nvplayer.ui.screen.videolist.components.common.getWatchState
import com.devson.nvplayer.ui.theme.appSurfaces

private val ItemCardShape = RoundedCornerShape(20.dp)
private val ThumbnailCardShape = RoundedCornerShape(10.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListItem(
    video: Video,
    settings: ViewSettings,
    isSelected: Boolean = false,
    isRecentlyPlayed: Boolean = false,
    isFavorite: Boolean = false,
    isWatchLater: Boolean = false,
    lastPositionMs: Long = 0L,
    onClick: (Video) -> Unit,
    onLongClick: (Video) -> Unit,
    onInfoClick: (() -> Unit)? = null,
    onToggleFavorite: ((Video) -> Unit)? = null,
    onToggleWatchLater: ((Video) -> Unit)? = null,
    onAddToPlaylist: ((Video) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
 
    // Smooth background colour transition on select and recent play highlight
    val normalBg = MaterialTheme.appSurfaces.cardContainer
    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            isRecentlyPlayed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f).compositeOver(normalBg)
            else -> normalBg
        },
        animationSpec = tween(180),
        label = "listItemBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isRecentlyPlayed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "listItemBorder"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(ItemCardShape)
            .combinedClickable(
                onClick    = { onClick(video) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick(video)
                }
            ),
        shape     = ItemCardShape,
        colors    = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(
            defaultElevation  = 0.dp,
            pressedElevation  = 0.dp
        ),
        border = if (isSelected || isRecentlyPlayed) {
            BorderStroke(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = borderColor
            )
        } else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            //  Thumbnail 
            val watchState = remember(lastPositionMs, video.duration, video.dateAdded, settings.newVideoDaysThreshold) {
                getWatchState(lastPositionMs, video.duration, video.dateAdded, settings.newVideoDaysThreshold)
            }
            Card(
                modifier = Modifier
                    .size(width = 100.dp, height = 60.dp)
                    .clip(ThumbnailCardShape)
                    .then(if (settings.selectByThumbnail) Modifier.clickable { onLongClick(video) } else Modifier)
                    .then(if (watchState is VideoWatchState.Completed) Modifier.alpha(0.6f) else Modifier),
                shape = ThumbnailCardShape,
                colors = CardDefaults.cardColors(
                    containerColor = if (watchState is VideoWatchState.InProgress)
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                    else
                        Color.Transparent
                ),
                elevation = CardDefaults.cardElevation(0.dp)
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(ThumbnailCardShape)
            ) {
                if (settings.showThumbnail) {
                    VideoThumbnail(
                        uri = video.uri,
                        modifier = Modifier.fillMaxSize(),
                        showPlayIcon = !isSelected
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.appSurfaces.nestedContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        )
                    }
                }

                // Watch state badge (top-left): NEW / Running / Ended
                if (!isSelected) {
                    WatchStateBadge(watchState, isLarge = false)
                }

                // Favorite heart badge (top-right)
                if (isFavorite && !isSelected) {
                    Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = Color.Black.copy(alpha = 0.6f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(20.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = "Favorite",
                                tint = Color(0xFFFF4D6D),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                // Duration badge (shown only when displayLengthOverThumbnail is true)
                if (settings.showLength && settings.displayLengthOverThumbnail && !isSelected) {
                    DurationBadge(video.duration, isGrid = false)
                }
 
                // Watch-progress bar
                WatchProgressBar(lastPositionMs, video.duration)
 
                // Selection overlay (animated)
                ThumbnailSelectionOverlay(isSelected, isDense = true)
            }
            }
 
            Spacer(modifier = Modifier.width(14.dp))
 
            //  Text section 
            Column(modifier = Modifier.weight(1f)) {
                val displayTitle = remember(video.title, settings.showFileExtension) {
                    if (settings.showFileExtension) video.title
                    else video.title.substringBeforeLast(".")
                }
                Text(
                    text = displayTitle,
                    style     = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines  = 2,
                    overflow  = TextOverflow.Ellipsis,
                    color     = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        isRecentlyPlayed -> MaterialTheme.colorScheme.primary
                        watchState is VideoWatchState.Completed -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )
 
                if (settings.showPath) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = video.path,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = if (isSelected)
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                        else
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
 
                Spacer(modifier = Modifier.height(5.dp))
 
                VideoMetadataChips(video, settings, lastPositionMs)
            }

            // Info icon – only shown when caller provides onInfoClick
            if (onInfoClick != null) {
                IconButton(
                    onClick = onInfoClick,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Video Info",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (onToggleFavorite != null || onToggleWatchLater != null || onAddToPlaylist != null) {
                var menuExpanded by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "More options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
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
        }
    }
}
