package com.devson.nvplayer.ui.screen.playlists

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import com.devson.nvplayer.domain.model.PlaylistType
import com.devson.nvplayer.domain.model.PlaylistVideoItem
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.PlaybackLaunchStore
import com.devson.nvplayer.ui.common.components.CustomEmptyStateView
import com.devson.nvplayer.ui.screen.PlayerActivity
import com.devson.nvplayer.ui.screen.videolist.components.common.PlayingIndicator
import com.devson.nvplayer.ui.screen.videolist.components.video.VideoThumbnail
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.ui.theme.expressivePressScale
import com.devson.nvplayer.viewmodel.PlaylistViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistViewModel: PlaylistViewModel,
    allVideosFlow: StateFlow<List<Video>>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val playlists by playlistViewModel.playlistsState.collectAsStateWithLifecycle()
    val playlist = remember(playlists, playlistId) {
        playlists.firstOrNull { it.id == playlistId }
    }
    val allVideos by allVideosFlow.collectAsStateWithLifecycle()
    val itemsFlow = remember(playlistId, allVideosFlow) {
        playlistViewModel.observePlaylistVideos(playlistId, allVideosFlow)
    }
    val items by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val lastPlayedToken by PlaybackLaunchStore.lastPlayedFlow.collectAsStateWithLifecycle()

    LaunchedEffect(allVideos) {
        playlistViewModel.updateLibraryVideos(allVideos)
    }

    LaunchedEffect(playlistViewModel) {
        playlistViewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val playableCount = remember(items) { items.count { !it.isMissing && it.resolvedVideo != null } }
    val missingCount = remember(items) { items.count { it.isMissing } }
    val totalDurationMs = playlist?.totalDurationMs ?: remember(items) { items.sumOf { it.durationMs } }
    val coverUri = playlist?.coverUri ?: remember(items) { items.firstOrNull { !it.isMissing }?.videoUri }
    val hasHeroBackdrop = items.isNotEmpty() && !coverUri.isNullOrBlank()

    val isScrolledPastBackdrop by remember(hasHeroBackdrop) {
        derivedStateOf {
            if (!hasHeroBackdrop) true else listState.firstVisibleItemIndex >= 1
        }
    }

    val showTopBarTitle by remember(hasHeroBackdrop) {
        derivedStateOf {
            if (!hasHeroBackdrop) {
                true
            } else {
                listState.firstVisibleItemIndex > 1 ||
                    (listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset > 80)
            }
        }
    }

    val topBarColor by animateColorAsState(
        targetValue = if (isScrolledPastBackdrop) {
            MaterialTheme.appSurfaces.scrolledTopBar
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 200),
        label = "playlistTopBarColor"
    )

    val view = LocalView.current
    val isDarkTheme = isSystemInDarkTheme()
    DisposableEffect(view, isScrolledPastBackdrop, isDarkTheme) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, view) }
        val originalLightStatusBars = controller?.isAppearanceLightStatusBars ?: !isDarkTheme

        controller?.isAppearanceLightStatusBars = if (isScrolledPastBackdrop) !isDarkTheme else false

        onDispose {
            controller?.isAppearanceLightStatusBars = originalLightStatusBars
        }
    }

    val heroImageRequest = remember(coverUri) {
        coverUri?.let { uri ->
            ImageRequest.Builder(context)
                .data(uri)
                .size(1280, 720)
                .precision(Precision.EXACT)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(false)
                .build()
        }
    }

    fun playFromIndex(index: Int, shuffle: Boolean) {
        val (queue, startIndex) = playlistViewModel.buildPlayableQueue(
            items = items,
            startIndex = index,
            shuffle = shuffle
        )
        if (queue.isEmpty()) {
            scope.launch {
                snackbarHostState.showSnackbar("No playable videos available")
            }
            return
        }
        PlayerActivity.launchPlaylist(
            context = context,
            videos = queue,
            startIndex = startIndex,
            playlistId = playlistId,
            playlistName = playlist?.name,
            isShuffled = shuffle
        )
    }

    fun removeWithUndo(item: PlaylistVideoItem) {
        playlistViewModel.removeVideoFromPlaylist(playlistId, item.videoUri)
        val resolved = item.resolvedVideo
        if (resolved != null) {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = "Removed ${item.displayName.substringBeforeLast('.')}",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) {
                    playlistViewModel.addVideosToPlaylist(
                        playlistId = playlistId,
                        playlistName = playlist?.name ?: "Playlist",
                        videos = listOf(resolved)
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.appSurfaces.pageBackground)
    ) {
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 56.dp)
            ) {
                CustomEmptyStateView(
                    heading = "Playlist is empty",
                    subtext = "Add videos from your library or player to watch them here.",
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 140.dp)
            ) {
                // 1. Collapsing Backdrop Header with Parallax / Fade (matching SeriesDetailScreen)
                item(key = "header_backdrop", contentType = "hero_backdrop") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                            .graphicsLayer {
                                val fade = if (listState.firstVisibleItemIndex == 0) {
                                    (1f - (listState.firstVisibleItemScrollOffset / 600f)).coerceIn(0.2f, 1f)
                                } else 0f
                                alpha = fade
                                translationY = -listState.firstVisibleItemScrollOffset * 0.3f
                            }
                    ) {
                        if (heroImageRequest != null) {
                            AsyncImage(
                                model = heroImageRequest,
                                contentDescription = playlist?.name ?: "Playlist cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                MaterialTheme.colorScheme.secondaryContainer
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (playlist?.type) {
                                        PlaylistType.FAVORITES -> Icons.Filled.Favorite
                                        PlaylistType.WATCH_LATER -> Icons.Filled.WatchLater
                                        else -> Icons.AutoMirrored.Rounded.PlaylistPlay
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.size(72.dp)
                                )
                            }
                        }

                        // Cinematic Gradient blending smoothly into pageBackground
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.42f),
                                            Color.Transparent,
                                            MaterialTheme.appSurfaces.pageBackground
                                        )
                                    )
                                )
                        )

                        // Quick Play FAB on Hero Backdrop
                        if (playableCount > 0) {
                            FilledIconButton(
                                onClick = { playFromIndex(0, shuffle = false) },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 20.dp, bottom = 12.dp)
                                    .size(56.dp),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play All",
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Metadata & Action Pills Section
                item(key = "playlist_metadata", contentType = "playlist_metadata") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = playlist?.name ?: "Playlist",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Badges Row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val typeLabel = when (playlist?.type) {
                                PlaylistType.FAVORITES -> "Favorites"
                                PlaylistType.WATCH_LATER -> "Watch Later"
                                else -> "Playlist"
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            Surface(
                                color = MaterialTheme.appSurfaces.cardContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (items.size == 1) "1 video" else "${items.size} videos",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            if (totalDurationMs > 0L) {
                                Surface(
                                    color = MaterialTheme.appSurfaces.cardContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = formatTotalDuration(totalDurationMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (!playlist?.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = playlist?.description.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 20.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Expressive Action Pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { playFromIndex(0, shuffle = false) },
                                enabled = playableCount > 0,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play All", fontWeight = FontWeight.SemiBold)
                            }

                            FilledTonalButton(
                                onClick = { playFromIndex(0, shuffle = true) },
                                enabled = playableCount > 0,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Shuffle", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            thickness = 1.dp
                        )
                    }
                }

                // 3. Missing items warning banner
                if (missingCount > 0) {
                    item(key = "missing_banner", contentType = "missing_banner") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "$missingCount unavailable file(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { playlistViewModel.pruneMissingVideos(playlistId) }
                                ) {
                                    Text(
                                        text = "Remove missing",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Videos Header
                item(key = "videos_header", contentType = "videos_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Videos (${items.size})",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // 5. Playlist Items
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.videoUri },
                    contentType = { _, _ -> "playlist_video_item" }
                ) { index, item ->
                    val isPlaying = lastPlayedToken?.uri == item.videoUri
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        PlaylistVideoRow(
                            item = item,
                            isPlaying = isPlaying,
                            canMoveUp = index > 0,
                            canMoveDown = index < items.lastIndex,
                            modifier = Modifier.animateItem(),
                            onClick = {
                                if (!item.isMissing && item.resolvedVideo != null) {
                                    playFromIndex(index, shuffle = false)
                                }
                            },
                            onMoveUp = {
                                if (index > 0) {
                                    val reordered = items.map { it.videoUri }.toMutableList()
                                    val swapped = reordered.removeAt(index)
                                    reordered.add(index - 1, swapped)
                                    playlistViewModel.reorderPlaylist(playlistId, reordered)
                                }
                            },
                            onMoveDown = {
                                if (index < items.lastIndex) {
                                    val reordered = items.map { it.videoUri }.toMutableList()
                                    val swapped = reordered.removeAt(index)
                                    reordered.add(index + 1, swapped)
                                    playlistViewModel.reorderPlaylist(playlistId, reordered)
                                }
                            },
                            onRemove = { removeWithUndo(item) }
                        )
                    }
                }
            }
        }

        // Top App Bar with back button covering status bar (matching SeriesDetailScreen)
        Surface(
            color = topBarColor,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!isScrolledPastBackdrop) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.5f),
                                        Color.Transparent
                                    )
                                )
                            )
                        } else Modifier
                    )
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledIconButton(
                        onClick = onBack,
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        colors = if (isScrolledPastBackdrop) {
                            IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.45f),
                                contentColor = Color.White
                            )
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = showTopBarTitle,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Text(
                            text = playlist?.name ?: "Playlist",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun PlaylistVideoRow(
    item: PlaylistVideoItem,
    isPlaying: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!item.isMissing) {
                    Modifier
                        .expressivePressScale(pressedScale = 0.98f)
                        .clip(shape)
                        .clickable(onClick = onClick)
                } else {
                    Modifier.alpha(0.62f)
                }
            ),
        shape = shape,
        color = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.appSurfaces.cardContainer
        },
        border = if (isPlaying) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
        } else null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 62.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.appSurfaces.nestedContainer),
                contentAlignment = Alignment.Center
            ) {
                if (item.isMissing) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    VideoThumbnail(
                        uri = item.videoUri,
                        modifier = Modifier.fillMaxSize(),
                        showPlayIcon = false
                    )
                    if (item.durationMs > 0L) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                        ) {
                            Text(
                                text = formatVideoDuration(item.durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isPlaying && !item.isMissing) {
                        PlayingIndicator(isPlaying = true)
                    }
                    Text(
                        text = item.displayName.substringBeforeLast('.'),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (item.isMissing) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "File unavailable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else if (isPlaying) {
                    Text(
                        text = "Last played",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Item options",
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.appSurfaces.cardContainer
                ) {
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text("Move up") },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            }
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text("Move down") },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Remove from playlist",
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
                            onRemove()
                        }
                    )
                }
            }
        }
    }
}

private fun formatTotalDuration(totalDurationMs: Long): String {
    val totalMinutes = totalDurationMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m"
        else -> "< 1m"
    }
}

private fun formatVideoDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}
