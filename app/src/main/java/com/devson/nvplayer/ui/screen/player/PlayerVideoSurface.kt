package com.devson.nvplayer.ui.screen.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.devson.nvplayer.player.engine.MPVSurfaceView
import com.devson.nvplayer.player.engine.PlayerState

@Composable
fun PlayerVideoSurface(
    onSurfaceReady: () -> Unit,
    videoScale: Float,
    videoOffset: Offset,
    playbackState: PlayerState,
    isFirstFrameRendered: Boolean
) {
    val currentOnSurfaceReady by rememberUpdatedState(onSurfaceReady)

    // Keep AndroidView isolated from UI/metadata recompositions so surface stays stable during startup & rotation.
    AndroidView(
        factory = { ctx ->
            MPVSurfaceView(ctx).apply {
                onSurfaceCreatedListener = {
                    currentOnSurfaceReady()
                }
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
                scaleX = videoScale,
                scaleY = videoScale,
                translationX = videoOffset.x,
                translationY = videoOffset.y
            )
    )

    // Cover unscaled/black surface frames until the first video frame renders
    val showSurfaceCover = playbackState is PlayerState.Idle ||
        (playbackState is PlayerState.Loading && !isFirstFrameRendered)
    AnimatedVisibility(
        visible = showSurfaceCover,
        enter = EnterTransition.None,
        exit = fadeOut(animationSpec = tween(150))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (playbackState is PlayerState.Idle) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(52.dp)
                )
            }
        }
    }
}
