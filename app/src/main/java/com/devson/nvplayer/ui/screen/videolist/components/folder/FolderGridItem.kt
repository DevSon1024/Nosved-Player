package com.devson.nvplayer.ui.screen.videolist.components.folder

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devson.nvplayer.R
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.domain.model.VideoFolder
import com.devson.nvplayer.domain.model.isPathHidden
import com.devson.nvplayer.domain.model.ViewSettings
import com.devson.nvplayer.domain.model.WatchHistory
import com.devson.nvplayer.ui.common.shapes.DefaultFolderShape
import com.devson.nvplayer.ui.common.shapes.FolderShape
import com.devson.nvplayer.ui.screen.videolist.components.common.VideoWatchState
import com.devson.nvplayer.ui.screen.videolist.components.common.getWatchState
import com.devson.nvplayer.ui.screens.videolist.components.selection.SelectionCheckmarkOverlay
import com.devson.nvplayer.ui.theme.appSurfaces

private val SingleColumnFolderCardShape = RoundedCornerShape(18.dp)
private val TwoColumnFolderCardShape = RoundedCornerShape(14.dp)
private val FolderOverlayScrim = Brush.verticalGradient(
    0.40f to Color.Transparent,
    1.0f  to Color.Black.copy(alpha = 0.72f)
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderGridItem(
    folder: VideoFolder,
    videos: List<Video>,
    settings: ViewSettings,
    isSelected: Boolean = false,
    isRecentlyPlayed: Boolean = false,
    historyMap: Map<String, WatchHistory> = emptyMap(),
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val isHidden = folder.isPathHidden
    val isDense = settings.gridColumns >= 3
    val newCount = remember(videos, historyMap, settings.newVideoDaysThreshold) {
        videos.count { v -> getWatchState(
            historyMap[v.uri]?.lastPositionMs ?: 0L,
            v.duration,
            v.dateAdded,
            settings.newVideoDaysThreshold
        ) is VideoWatchState.New }
    }
 
    val normalBg = MaterialTheme.appSurfaces.cardContainer
    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            isRecentlyPlayed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f).compositeOver(normalBg)
            else -> normalBg
        },
        animationSpec = tween(180),
        label = "folderGridBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            isRecentlyPlayed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "folderGridBorder"
    )

    // 1-column: wide landscape card
    if (settings.gridColumns == 1) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(SingleColumnFolderCardShape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            shape     = SingleColumnFolderCardShape,
            colors    = CardDefaults.cardColors(containerColor = bgColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            border    = if (isSelected || isRecentlyPlayed) BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor) else null
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(width = 124.dp, height = 82.dp)) {
                        FolderMediaPreview(
                            videos = videos,
                            isSelected = false,
                            settings = settings,
                            modifier = Modifier.fillMaxSize(),
                            isHidden = isHidden,
                            hiddenIconSize = 22.dp
                        )
                        if (newCount > 0) {
                            NewCountBadge(
                                count = newCount,
                                isSelected = isSelected,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset(x = (-3).dp, y = (-3).dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text       = folder.name,
                                style      = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines   = 2,
                                overflow   = TextOverflow.Ellipsis,
                                modifier   = Modifier.weight(1f, fill = false),
                                color      = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                    isRecentlyPlayed -> MaterialTheme.colorScheme.primary
                                    else       -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            if (isHidden) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Outlined.VisibilityOff,
                                    contentDescription = "Hidden folder",
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        if (settings.showPath) {
                            val folderPath = remember(folder.id, videos) {
                                videos.firstOrNull()?.path?.substringBeforeLast('/') ?: folder.id
                            }
                            if (folderPath.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = folderPath,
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
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        FolderMetadataChips(videos, settings, isGrid = false)
                    }
                }
                SelectionCheckmarkOverlay(visible = isSelected)
            }
        }
        return
    }

    // 2-column: thumbnail + label strip
    if (settings.gridColumns == 2) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.88f)
                .clip(TwoColumnFolderCardShape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            shape     = TwoColumnFolderCardShape,
            colors    = CardDefaults.cardColors(containerColor = bgColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            border    = if (isSelected || isRecentlyPlayed) BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor) else null
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                    ) {
                        FolderMediaPreview(
                            videos = videos,
                            isSelected = false,
                            settings = settings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxSize(),
                            isHidden = isHidden,
                            hiddenIconSize = 20.dp
                        )
                        if (newCount > 0) {
                            NewCountBadge(
                                count = newCount,
                                isSelected = isSelected,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 6.dp, top = 6.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text       = folder.name,
                                style      = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines   = 1,
                                overflow   = TextOverflow.Ellipsis,
                                modifier   = Modifier.weight(1f, fill = false),
                                color      = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                    isRecentlyPlayed -> MaterialTheme.colorScheme.primary
                                    else       -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            if (isHidden) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Outlined.VisibilityOff,
                                    contentDescription = "Hidden folder",
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        if (settings.showPath) {
                            val folderPath = remember(folder.id, videos) {
                                videos.firstOrNull()?.path?.substringBeforeLast('/') ?: folder.id
                            }
                            if (folderPath.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = folderPath,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 10.sp,
                                    color = if (isSelected)
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                    else
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        FolderMetadataChips(videos, settings, isGrid = true)
                    }
                }
                SelectionCheckmarkOverlay(visible = isSelected)
            }
        }
        return
    }

    val isVeryDense = settings.gridColumns >= 4

    // 3+ columns: full-bleed thumbnail with overlay label
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .clip(DefaultFolderShape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            shape     = DefaultFolderShape,
            colors    = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border    = null
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                FolderMediaPreview(
                    videos = videos,
                    isSelected = false,
                    settings = settings,
                    modifier = Modifier.fillMaxSize(),
                    isHidden = isHidden,
                    hiddenIconSize = if (isVeryDense) 16.dp else 20.dp
                )

                // Gradient scrim for label legibility
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(DefaultFolderShape)
                        .background(FolderOverlayScrim)
                )

                // Selected or Recently played highlight conforming to FolderShape
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(DefaultFolderShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, DefaultFolderShape)
                    )
                } else if (isRecentlyPlayed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(DefaultFolderShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f), DefaultFolderShape)
                    )
                }

                // Label strip at bottom
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = if (isVeryDense) 4.dp else 6.dp, vertical = if (isVeryDense) 3.dp else 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text       = folder.name,
                            color      = when {
                                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                isRecentlyPlayed -> MaterialTheme.colorScheme.primaryContainer
                                else -> Color.White
                            },
                            style      = MaterialTheme.typography.labelSmall,
                            fontSize   = if (isVeryDense) 9.sp else 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines   = 1,
                            overflow   = TextOverflow.Ellipsis,
                            modifier   = Modifier.weight(1f, fill = false)
                        )
                        if (isHidden) {
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.Outlined.VisibilityOff,
                                contentDescription = "Hidden folder",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(if (isVeryDense) 10.dp else 12.dp)
                            )
                        }
                    }
                    Text(
                        text  = stringResource(R.string.folder_videos_count, videos.size),
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = if (isVeryDense) 8.sp else 9.5.sp
                    )
                }
            }
        }

        // Unclipped outer badge layer
        if (newCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = if (isVeryDense) 4.dp else 6.dp, top = if (isVeryDense) 4.dp else 6.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(20.dp)
                    )
                    .padding(
                        horizontal = if (isVeryDense) 4.dp else 5.dp,
                        vertical = if (isVeryDense) 1.dp else 2.dp
                    )
            ) {
                Text(
                    text       = stringResource(R.string.folder_new_badge, newCount),
                    color      = MaterialTheme.colorScheme.onPrimary,
                    style      = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize   = if (isVeryDense) 7.5.sp else 8.5.sp
                )
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(if (isVeryDense) 3.dp else 5.dp)
                    .size(if (isVeryDense) 18.dp else 22.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.appearance_selected),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(if (isVeryDense) 11.dp else 13.dp)
                )
            }
        }
    }
}
