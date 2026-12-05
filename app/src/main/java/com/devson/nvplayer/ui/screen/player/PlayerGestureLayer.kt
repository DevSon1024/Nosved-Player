package com.devson.nvplayer.ui.screen.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.player.model.TrackInfo
import com.devson.nvplayer.ui.common.GestureOverlay
import com.devson.nvplayer.ui.screen.PlayerSettingsActions
import com.devson.nvplayer.ui.screen.PlayerSubtitleActions
import com.devson.nvplayer.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay

@Composable
fun PlayerGestureLayer(
    isInPipMode: Boolean,
    isLocked: Boolean,
    isFrameCaptureMode: Boolean,
    isPlaying: Boolean,
    posProvider: () -> Long,
    effectiveDuration: Long,
    effectivePlaybackSpeed: Float,
    savedBrightness: Float,
    savedVolume: Int,
    onPlayPauseToggle: () -> Unit,
    onSeek: (Long, Boolean) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSaveBrightness: (Float) -> Unit,
    onSaveVolume: (Int) -> Unit,
    controlsVisible: Boolean,
    onControlsVisibleChanged: (Boolean) -> Unit,
    playbackSettings: PlaybackSettings,
    onTakeVideoScreenshot: () -> Unit,
    onZoomChange: (Float, Offset) -> Unit,
    effectiveAudioBoosterEnabled: Boolean,
    effectiveAudioBoostVolume: Int,
    onSetAudioBoostVolume: (Int) -> Unit,
    effectiveIsDynamicSpeedActive: Boolean,
    onSetDynamicSpeedActive: (Boolean) -> Unit,
    settingsActions: PlayerSettingsActions,
    subtitleActions: PlayerSubtitleActions,
    effectiveSubtitleTracks: List<TrackInfo>,
    activeViewModel: PlayerViewModel?
) {
    if (!isInPipMode && !isLocked && !isFrameCaptureMode) {
        GestureOverlay(
            isPlaying = isPlaying,
            currentPosition = 0L,
            currentPositionProvider = posProvider,
            duration = effectiveDuration,
            playbackSpeed = effectivePlaybackSpeed,
            savedBrightness = savedBrightness,
            savedVolume = savedVolume,
            onPlayPauseToggle = onPlayPauseToggle,
            onSeek = onSeek,
            onSetPlaybackSpeed = onSetPlaybackSpeed,
            onSaveBrightness = onSaveBrightness,
            onSaveVolume = onSaveVolume,
            controlsVisible = controlsVisible,
            onControlsVisibleChanged = onControlsVisibleChanged,
            customPlaybackSpeed = playbackSettings.customPlaybackSpeed,
            tapAndHoldSpeed = playbackSettings.tapAndHoldSpeed,
            doubleTapSeekDurationMs = playbackSettings.doubleTapSeekDuration,
            playbackSettings = playbackSettings,
            onShowMuteIcon = {},
            onTakeVideoScreenshot = onTakeVideoScreenshot,
            onZoomChange = onZoomChange,
            audioBoosterEnabled = effectiveAudioBoosterEnabled,
            audioBoostVolume = effectiveAudioBoostVolume,
            onSetAudioBoostVolume = onSetAudioBoostVolume,
            isDynamicSpeedActive = effectiveIsDynamicSpeedActive,
            onSetDynamicSpeedActive = onSetDynamicSpeedActive,
            onSaveTapAndHoldSpeed = settingsActions.onUpdateTapAndHoldSpeed,
            hasActiveSubtitle = effectiveSubtitleTracks.any { it.selected && it.id != -1 },
            onSubtitleVerticalOffsetChange = { offset ->
                activeViewModel?.setSubtitleVerticalOffsetLive(offset)
                    ?: subtitleActions.onUpdateSubtitleVerticalOffset(offset)
            },
            onSubtitleVerticalOffsetCommit = subtitleActions.onUpdateSubtitleVerticalOffset
        )
    }
}

@Composable
fun LockedControlsOverlay(
    showUnlockButton: Boolean,
    onToggleUnlockButton: () -> Unit,
    onDismissUnlockButton: () -> Unit,
    onUnlock: () -> Unit
) {
    LaunchedEffect(showUnlockButton) {
        if (showUnlockButton) {
            delay(3000L)
            onDismissUnlockButton()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (showUnlockButton) 0.35f else 0.01f))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onToggleUnlockButton()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = showUnlockButton,
            enter = fadeIn(animationSpec = tween(300)) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(animationSpec = tween(300)) + scaleOut(targetScale = 0.8f)
        ) {
            FloatingActionButton(
                onClick = onUnlock,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = CircleShape,
                modifier = Modifier
                    .size(72.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = "Unlock Controls",
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}
