package com.devson.nvplayer.ui.screen.player

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.devson.nvplayer.data.repository.EnhanceMode
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.data.repository.PlaylistRepository
import com.devson.nvplayer.domain.model.PlayerButton
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.engine.SeekbarState
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.HdrType
import com.devson.nvplayer.ui.common.FrameCaptureOverlay
import com.devson.nvplayer.ui.common.PlayerControls
import com.devson.nvplayer.ui.screen.PlayerSettingsActions
import com.devson.nvplayer.ui.screen.playlists.AddToPlaylistBottomSheet
import com.devson.nvplayer.viewmodel.PlayerViewModel
import com.devson.nvplayer.viewmodel.PlaylistViewModel
import kotlinx.coroutines.launch

@Composable
fun PlayerErrorOverlay(
    message: String,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Error",
                tint = Color(0xFFFF5252),
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Playback Error",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                fontSize = 14.sp,
                color = Color.Gray,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(modifier = Modifier.height(32.dp))
            Button(
                onClick = onBack,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Go Back")
            }
        }
    }
}

@Composable
fun PlayerControlsOverlay(
    controlsVisible: Boolean,
    isLocked: Boolean,
    isFrameCaptureMode: Boolean,
    currentFrame: Long,
    totalFrames: Long,
    videoTitle: String,
    isPlaying: Boolean,
    playbackSettings: PlaybackSettings,
    showStatsOverlay: Boolean,
    posProvider: () -> Long,
    bufProvider: () -> Long,
    effectiveIsNetworkStream: Boolean,
    effectiveDuration: Long,
    seekbarState: SeekbarState,
    isDragging: Boolean,
    onDraggingChanged: (Boolean) -> Unit,
    onPlayPauseToggle: () -> Unit,
    onSeek: (Long, Boolean) -> Unit,
    onShowSettingsSheet: () -> Unit,
    onShowEnhanceSheet: () -> Unit,
    onShowChaptersSheet: () -> Unit,
    effectiveChapters: List<ChapterInfo>,
    effectiveCurrentDecoder: String,
    onShowDecoderSheet: () -> Unit,
    onShowSubtitleSheet: () -> Unit,
    onShowAudioSheet: () -> Unit,
    onBackClick: () -> Unit,
    effectivePlaybackSpeed: Float,
    seekBarStyle: String,
    effectiveHasNext: Boolean,
    effectiveHasPrevious: Boolean,
    onNextClick: () -> Unit,
    onPrevClick: () -> Unit,
    topLeftButtons: List<PlayerButton>,
    topRightButtons: List<PlayerButton>,
    bottomLeftButtons: List<PlayerButton>,
    bottomRightButtons: List<PlayerButton>,
    portraitTopLeftButtons: List<PlayerButton>,
    portraitTopRightButtons: List<PlayerButton>,
    portraitBottomButtons: List<PlayerButton>,
    onLockClick: () -> Unit,
    onAspectClick: () -> Unit,
    onPipClick: () -> Unit,
    settingsActions: PlayerSettingsActions,
    context: Context,
    onQueueVisibleChange: (Boolean) -> Unit,
    onToggleStats: () -> Unit,
    resolutionLabel: String,
    videoCodecLabel: String?,
    fileSizeLabel: String,
    effectiveHdrType: HdrType,
    activeViewModel: PlayerViewModel?
) {
    AnimatedVisibility(
        visible = controlsVisible && !isLocked && !isFrameCaptureMode,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        PlayerControls(
            title = videoTitle,
            isPlaying = isPlaying,
            isBottomLayoutEnabled = playbackSettings.isBottomLayoutEnabled,
            showControlGradients = playbackSettings.showControlGradients,
            isSmartEnhanceEnabled = playbackSettings.enhanceMode != EnhanceMode.OFF,
            isStatsOverlayActive = showStatsOverlay || playbackSettings.showStatsOverlay,
            currentPositionProvider = posProvider,
            bufferedPositionProvider = bufProvider,
            isNetworkStream = effectiveIsNetworkStream,
            duration = effectiveDuration,
            seekbarState = seekbarState,
            isDragging = isDragging,
            onDraggingChanged = onDraggingChanged,
            onPlayPauseToggle = onPlayPauseToggle,
            onSeek = onSeek,
            onSpeedClick = onShowSettingsSheet,
            onEnhanceClick = onShowEnhanceSheet,
            onShowChapters = onShowChaptersSheet,
            hasChapters = effectiveChapters.isNotEmpty(),
            chapters = effectiveChapters,
            currentDecoder = effectiveCurrentDecoder,
            onShowDecoder = onShowDecoderSheet,
            onCycleSubtitle = onShowSubtitleSheet,
            onCycleAudio = onShowAudioSheet,
            onBackClick = onBackClick,
            playbackSpeed = effectivePlaybackSpeed,
            seekBarStyle = seekBarStyle,
            hasNext = effectiveHasNext,
            hasPrevious = effectiveHasPrevious,
            onNextClick = onNextClick,
            onPrevClick = onPrevClick,
            showSeekButtons = playbackSettings.showSeekButtons,
            showNextPrevButtons = playbackSettings.showNextPrevButtons,
            showRemainingTime = playbackSettings.showRemainingTime,
            showBatteryClockOverlay = playbackSettings.showBatteryClockOverlay,
            seekDurationSeconds = playbackSettings.seekDurationSeconds,
            controlIconSize = playbackSettings.controlIconSize,
            topLeftButtons = topLeftButtons,
            topRightButtons = topRightButtons,
            bottomLeftButtons = bottomLeftButtons,
            bottomRightButtons = bottomRightButtons,
            portraitTopLeftButtons = portraitTopLeftButtons,
            portraitTopRightButtons = portraitTopRightButtons,
            portraitBottomButtons = portraitBottomButtons,
            onLockClick = onLockClick,
            onAspectClick = onAspectClick,
            onPipClick = onPipClick,
            currentAspectMode = playbackSettings.aspectMode,
            isBackgroundPlayEnabled = playbackSettings.backgroundPlayEnabled,
            onBackgroundPlayClick = {
                val newVal = !playbackSettings.backgroundPlayEnabled
                settingsActions.onUpdateBackgroundPlayEnabled(newVal)
                Toast.makeText(
                    context,
                    if (newVal) "Background play enabled" else "Background play disabled",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onTitleClick = {
                if (playbackSettings.showUpNextQueue) {
                    onQueueVisibleChange(true)
                }
            },
            onScreenshotClick = {
                activeViewModel?.enterFrameCaptureMode()
            },
            onToggleStats = onToggleStats,
            resolutionLabel = resolutionLabel,
            videoCodecLabel = videoCodecLabel,
            fileSizeLabel = fileSizeLabel,
            hdrType = effectiveHdrType,
            seekPreviewStateFlow = activeViewModel?.seekPreviewState,
            onScrubStart = { startPos -> activeViewModel?.onSeekDragStart(startPos) },
            onScrubUpdate = { targetPos, fraction -> activeViewModel?.onSeekDragUpdate(targetPos, fraction) },
            onScrubEnd = { finalPos -> activeViewModel?.onSeekDragEnd(finalPos) },
            onScrubCancel = { activeViewModel?.onSeekDragCancel() },
            onSeekTap = { tappedPos -> activeViewModel?.onSeekTap(tappedPos) },
            onToggleRemainingTime = {
                settingsActions.onUpdateShowRemainingTime(!playbackSettings.showRemainingTime)
            },
            topBarPlaylistSlot = {
                PlayerPlaylistQuickActions(
                    activeViewModel = activeViewModel,
                    videoTitle = videoTitle,
                    effectiveDuration = effectiveDuration,
                    isNetworkStream = effectiveIsNetworkStream,
                    context = context
                )
            },
            modifier = Modifier
        )
    }

    if (isFrameCaptureMode) {
        FrameCaptureOverlay(
            currentFrame = currentFrame,
            totalFrames = totalFrames,
            onStepBackward = { activeViewModel?.stepFrameBackward() },
            onStepForward = { activeViewModel?.stepFrameForward() },
            onSliderScrubbing = { activeViewModel?.onFrameSliderScrubbing(it) },
            onSliderReleased = { activeViewModel?.onFrameSliderReleased(it) },
            onCapture = { activeViewModel?.takeVideoScreenshot() },
            onExit = { activeViewModel?.exitFrameCaptureMode() }
        )
    }
}

@Composable
private fun PlayerPlaylistQuickActions(
    activeViewModel: PlayerViewModel?,
    videoTitle: String,
    effectiveDuration: Long,
    isNetworkStream: Boolean,
    context: Context
) {
    if (isNetworkStream || activeViewModel == null) return

    val currentVideoUri by activeViewModel.currentVideoId.collectAsStateWithLifecycle()
    val queueList by activeViewModel.queueList.collectAsStateWithLifecycle()
    val uriStr = currentVideoUri ?: return

    val currentVideo = remember(uriStr, queueList, videoTitle, effectiveDuration) {
        queueList.firstOrNull { it.uri == uriStr } ?: Video(
            uri = uriStr,
            title = videoTitle.ifBlank { "Video" },
            duration = effectiveDuration,
            folderName = "",
            path = "",
            size = 0L,
            width = 0,
            height = 0
        )
    }

    val playlistRepo = remember(context) { PlaylistRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var showAddToPlaylistSheet by remember { mutableStateOf(false) }

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerFavoriteHeartButton(
            videoUri = uriStr,
            playlistRepo = playlistRepo,
            onToggle = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    val isFav = playlistRepo.toggleFavorite(currentVideo)
                    Toast.makeText(
                        context,
                        if (isFav) "Added to Favorites" else "Removed from Favorites",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color(0xFF121316).copy(alpha = 0.68f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable { showAddToPlaylistSheet = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = "Add to Playlist",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }

    if (showAddToPlaylistSheet) {
        val playlistViewModel: PlaylistViewModel = viewModel()
        AddToPlaylistBottomSheet(
            videos = listOf(currentVideo),
            playlistViewModel = playlistViewModel,
            onDismiss = { showAddToPlaylistSheet = false }
        )
    }
}

@Composable
private fun PlayerFavoriteHeartButton(
    videoUri: String,
    playlistRepo: PlaylistRepository,
    onToggle: () -> Unit
) {
    val favoriteUris by playlistRepo.favoriteUris.collectAsStateWithLifecycle(initialValue = emptySet())
    val isFavorite = videoUri in favoriteUris
    val scale by animateFloatAsState(
        targetValue = if (isFavorite) 1.15f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "favoriteScale"
    )
    val tint by animateColorAsState(
        targetValue = if (isFavorite) Color(0xFFFF4D6D) else Color.White,
        label = "favoriteTint"
    )

    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(0xFF121316).copy(alpha = 0.68f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
            tint = tint,
            modifier = Modifier
                .size(18.dp)
                .scale(scale)
        )
    }
}
