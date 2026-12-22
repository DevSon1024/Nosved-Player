package com.devson.nvplayer.ui.screen.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devson.nvplayer.domain.model.Playlist
import com.devson.nvplayer.domain.model.PlaylistType
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.ui.common.components.CustomEmptyStateView
import com.devson.nvplayer.ui.common.components.ExpressiveScaffold
import com.devson.nvplayer.ui.common.components.ExpressiveSectionHeader
import com.devson.nvplayer.ui.screen.PlayerActivity
import com.devson.nvplayer.ui.screen.videolist.components.video.VideoThumbnail
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.ui.theme.expressivePressScale
import com.devson.nvplayer.viewmodel.PlaylistViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    playlistViewModel: PlaylistViewModel,
    allVideosFlow: StateFlow<List<Video>>,
    onPlaylistClick: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val playlists by playlistViewModel.playlistsState.collectAsStateWithLifecycle()
    val favoritesPlaylist = remember(playlists) {
        playlists.firstOrNull { it.type == PlaylistType.FAVORITES }
    }
    val watchLaterPlaylist = remember(playlists) {
        playlists.firstOrNull { it.type == PlaylistType.WATCH_LATER }
    }
    val customPlaylists = remember(playlists) {
        playlists.filter { !it.isSystem }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }

    LaunchedEffect(playlistViewModel) {
        playlistViewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun launchPlaylistPlayback(playlist: Playlist, shuffle: Boolean) {
        scope.launch {
            val items = playlistViewModel.observePlaylistVideos(playlist.id, allVideosFlow).first()
            val (queue, startIndex) = playlistViewModel.buildPlayableQueue(
                items = items,
                startIndex = 0,
                shuffle = shuffle
            )
            if (queue.isEmpty()) {
                snackbarHostState.showSnackbar("No playable videos in ${playlist.name}")
            } else {
                PlayerActivity.launchPlaylist(
                    context = context,
                    videos = queue,
                    startIndex = startIndex,
                    playlistId = playlist.id,
                    playlistName = playlist.name,
                    isShuffled = shuffle
                )
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description ->
                showCreateDialog = false
                playlistViewModel.createPlaylist(name, description)
            }
        )
    }

    renameTarget?.let { target ->
        RenamePlaylistDialog(
            currentName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                playlistViewModel.renamePlaylist(target.id, newName)
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.appSurfaces.cardContainer,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Delete \"${target.name}\"?") },
            text = {
                Text("This removes the playlist only. Your video files on device storage will not be deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        playlistViewModel.deletePlaylist(target.id, target.name)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    ExpressiveScaffold(
        title = "Playlists",
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                shape = CircleShape,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null
                    )
                },
                text = { Text("New Playlist", fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 164.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 112.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Pinned Expressive Hero Row
            item(
                key = "system_hero_row",
                contentType = "system_hero_row",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SystemPlaylistHeroCard(
                        title = "Favorites",
                        videoCount = favoritesPlaylist?.videoCount ?: 0,
                        totalDurationMs = favoritesPlaylist?.totalDurationMs ?: 0L,
                        icon = Icons.Filled.Favorite,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        showQuickPlay = (favoritesPlaylist?.videoCount ?: 0) > 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            favoritesPlaylist?.let { onPlaylistClick(it.id) }
                        },
                        onQuickPlay = {
                            favoritesPlaylist?.let { launchPlaylistPlayback(it, shuffle = false) }
                        }
                    )

                    SystemPlaylistHeroCard(
                        title = "Watch Later",
                        videoCount = watchLaterPlaylist?.videoCount ?: 0,
                        totalDurationMs = watchLaterPlaylist?.totalDurationMs ?: 0L,
                        icon = Icons.Filled.WatchLater,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        showQuickPlay = (watchLaterPlaylist?.videoCount ?: 0) > 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            watchLaterPlaylist?.let { onPlaylistClick(it.id) }
                        },
                        onQuickPlay = {
                            watchLaterPlaylist?.let { launchPlaylistPlayback(it, shuffle = false) }
                        }
                    )
                }
            }

            // Section Header
            item(
                key = "custom_header",
                contentType = "section_header",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpressiveSectionHeader(
                            title = "Your Playlists",
                            modifier = Modifier.padding(horizontal = 0.dp)
                        )
                        if (customPlaylists.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.appSurfaces.cardContainer
                            ) {
                                Text(
                                    text = "${customPlaylists.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = { showCreateDialog = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "New",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (customPlaylists.isEmpty()) {
                item(
                    key = "custom_empty",
                    contentType = "empty_state",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.appSurfaces.cardContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                        ) {
                            CustomEmptyStateView(
                                heading = "No custom playlists yet",
                                subtext = "Group your favorite movies, clips, or series into custom playlists.",
                                ctaLabel = "Create Playlist",
                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                onCtaClick = { showCreateDialog = true }
                            )
                        }
                    }
                }
            } else {
                items(
                    items = customPlaylists,
                    key = { it.id },
                    contentType = { "custom_playlist" }
                ) { playlist ->
                    CustomPlaylistCard(
                        playlist = playlist,
                        modifier = Modifier.animateItem(),
                        onClick = { onPlaylistClick(playlist.id) },
                        onPlayAll = { launchPlaylistPlayback(playlist, shuffle = false) },
                        onShuffle = { launchPlaylistPlayback(playlist, shuffle = true) },
                        onRename = { renameTarget = playlist },
                        onDelete = { deleteTarget = playlist }
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemPlaylistHeroCard(
    title: String,
    videoCount: Int,
    totalDurationMs: Long,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    showQuickPlay: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onQuickPlay: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = modifier
            .expressivePressScale(pressedScale = 0.97f)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = contentColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (showQuickPlay) {
                    Surface(
                        shape = CircleShape,
                        color = contentColor.copy(alpha = 0.16f),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onQuickPlay)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play $title",
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatPlaylistSummary(videoCount, totalDurationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CustomPlaylistCard(
    playlist: Playlist,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .expressivePressScale(pressedScale = 0.97f)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.appSurfaces.cardContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(MaterialTheme.appSurfaces.nestedContainer)
            ) {
                val cover = playlist.coverUri
                if (!cover.isNullOrBlank()) {
                    VideoThumbnail(
                        uri = cover,
                        modifier = Modifier.fillMaxSize(),
                        showPlayIcon = false
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                                )
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${playlist.videoCount}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatPlaylistSummary(playlist.videoCount, playlist.totalDurationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Playlist options",
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = MaterialTheme.appSurfaces.cardContainer
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play All") },
                            leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onPlayAll()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Shuffle") },
                            leadingIcon = { Icon(Icons.Rounded.Shuffle, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShuffle()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

internal fun formatPlaylistSummary(videoCount: Int, totalDurationMs: Long): String {
    val countText = if (videoCount == 1) "1 video" else "$videoCount videos"
    if (totalDurationMs <= 0L) return countText
    val totalMinutes = totalDurationMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    val durationText = when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m"
        else -> "< 1m"
    }
    return "$countText • $durationText"
}
