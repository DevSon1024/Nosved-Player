package com.devson.nvplayer.ui.screen.player

import android.content.Context
import android.content.res.Configuration
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.player.engine.PlayerState
import com.devson.nvplayer.player.model.AspectMode
import com.devson.nvplayer.ui.common.components.DeviceStatsOverlay
import com.devson.nvplayer.ui.common.formatTime
import com.devson.nvplayer.ui.common.icons.AspectIcons
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BoxScope.PlayerHudOverlays(
    isInPipMode: Boolean,
    controlsVisible: Boolean,
    isPlaying: Boolean,
    isLocked: Boolean,
    isAnySideSheetVisible: Boolean,
    isDynamicSpeedActive: Boolean,
    playbackSpeed: Float,
    playbackSettings: PlaybackSettings,
    playbackState: PlayerState,
    duration: Long,
    positionProvider: () -> Long,
    showStatsOverlay: Boolean,
    onDismissStatsOverlay: () -> Unit,
    aspectOverlayText: String?,
    isNetworkStream: Boolean,
    networkSpeedBytesPerSec: Long,
    bufferDurationSeconds: Double,
    networkSpeedBpsProvider: (() -> Long)?,
    bufferDurationSecProvider: (() -> Double)?
) {
    if (!isInPipMode) {
        // Top overlays: PersistentTopBar and/or SpeedSliderHUD
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = !controlsVisible && (playbackSettings.showRemainingTime || playbackSettings.showBatteryClockOverlay),
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
            ) {
                PersistentTopBar(
                    duration = duration,
                    positionProvider = positionProvider,
                    showRemainingTime = playbackSettings.showRemainingTime,
                    showBatteryClock = playbackSettings.showBatteryClockOverlay
                )
            }

            AnimatedVisibility(
                visible = isDynamicSpeedActive && isPlaying,
                enter = fadeIn(animationSpec = tween(150)) +
                    scaleIn(initialScale = 0.8f, animationSpec = tween(150)),
                exit = fadeOut(animationSpec = tween(150)) +
                    scaleOut(targetScale = 0.8f, animationSpec = tween(150))
            ) {
                SpeedSliderHUD(playbackSpeed = playbackSpeed)
            }
        }

        val configuration = LocalConfiguration.current
        DeviceStatsOverlay(
            visible = showStatsOverlay || playbackSettings.showStatsOverlay,
            decoderMode = playbackSettings.decoderMode,
            useSwAudioDecoder = playbackSettings.useSwAudioDecoder,
            onDismiss = onDismissStatsOverlay,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    top = if (configuration.orientation == Configuration.ORIENTATION_PORTRAIT) 72.dp else 24.dp,
                    start = 16.dp
                )
        )
    }

    // Separate Buffering overlay if video stalls during playback
    if (playbackState is PlayerState.Loading) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 4.dp,
            modifier = Modifier
                .size(56.dp)
                .align(Alignment.Center)
        )
    }

    // Aspect Ratio Overlay HUD
    AnimatedVisibility(
        visible = aspectOverlayText != null,
        enter = fadeIn(animationSpec = tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = tween(150)),
        exit = fadeOut(animationSpec = tween(150)) + scaleOut(targetScale = 0.8f, animationSpec = tween(150)),
        modifier = Modifier.align(Alignment.Center)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.75f))
                .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val overlayIcon = when (playbackSettings.aspectMode) {
                    AspectMode.FIT -> AspectIcons.Fit
                    AspectMode.STRETCH -> AspectIcons.Stretch
                    AspectMode.CROP -> AspectIcons.Crop
                    AspectMode.ORIGINAL -> AspectIcons.Original
                }
                Icon(
                    imageVector = overlayIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = aspectOverlayText ?: "",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (!isInPipMode && isNetworkStream) {
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !isAnySideSheetVisible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 70.dp, end = 16.dp)
        ) {
            StreamingDataPanel(
                speedBps = networkSpeedBytesPerSec,
                bufferSec = bufferDurationSeconds,
                speedBpsProvider = networkSpeedBpsProvider,
                bufferSecProvider = bufferDurationSecProvider
            )
        }
    }
}

@Composable
private fun RemainingTimeText(
    positionProvider: () -> Long,
    duration: Long,
    modifier: Modifier = Modifier
) {
    var pos by remember { mutableLongStateOf(positionProvider()) }
    LaunchedEffect(positionProvider) {
        while (true) {
            val newPos = positionProvider()
            if (pos != newPos) {
                pos = newPos
            }
            delay(500L)
        }
    }
    val remainingMs = (duration - pos).coerceAtLeast(0L)
    Text(
        text = "-${formatTime(remainingMs)}",
        color = Color.White.copy(alpha = 0.85f),
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
    )
}

@Composable
private fun PersistentTopBar(
    duration: Long,
    currentPosition: Long = 0L,
    positionProvider: (() -> Long)? = null,
    showRemainingTime: Boolean,
    showBatteryClock: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var batteryPercentage by remember { mutableIntStateOf(100) }
    var currentTime by remember { mutableStateOf("") }
    val posProvider = positionProvider ?: { currentPosition }

    LaunchedEffect(showBatteryClock) {
        if (showBatteryClock) {
            val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (true) {
                batteryPercentage = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
                currentTime = timeFormat.format(Date())
                delay(10000L)
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showRemainingTime) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HourglassBottom,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp)
                    )
                    RemainingTimeText(
                        positionProvider = posProvider,
                        duration = duration
                    )
                }
            }

            if (showRemainingTime && showBatteryClock) {
                Spacer(
                    modifier = Modifier
                        .width(1.dp)
                        .height(10.dp)
                        .background(Color.White.copy(alpha = 0.2f))
                )
            }

            if (showBatteryClock) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "$batteryPercentage%",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = currentTime,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun StreamingDataPanel(
    speedBps: Long = 0L,
    bufferSec: Double = 0.0,
    speedBpsProvider: (() -> Long)? = null,
    bufferSecProvider: (() -> Double)? = null,
    modifier: Modifier = Modifier
) {
    var polledSpeed by remember { mutableLongStateOf(speedBpsProvider?.invoke() ?: speedBps) }
    var polledBuffer by remember { mutableDoubleStateOf(bufferSecProvider?.invoke() ?: bufferSec) }

    if (speedBpsProvider != null || bufferSecProvider != null) {
        LaunchedEffect(speedBpsProvider, bufferSecProvider) {
            while (true) {
                polledSpeed = speedBpsProvider?.invoke() ?: speedBps
                polledBuffer = bufferSecProvider?.invoke() ?: bufferSec
                delay(500L)
            }
        }
    } else {
        polledSpeed = speedBps
        polledBuffer = bufferSec
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = Color.Black.copy(alpha = 0.6f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Speed: ${formatSpeed(polledSpeed)}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.HourglassBottom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Buffer: ${String.format(Locale.US, "%.1fs", polledBuffer)}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    val kb = bytesPerSec / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB/s", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB/s", kb)
        else -> "$bytesPerSec B/s"
    }
}

@Composable
private fun SpeedSliderHUD(
    playbackSpeed: Float,
    modifier: Modifier = Modifier
) {
    val speedSteps = remember { listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f) }
    val activeIndex = remember(playbackSpeed) {
        val exactIndex = speedSteps.indexOfFirst { it == playbackSpeed }
        if (exactIndex != -1) exactIndex else {
            speedSteps.mapIndexed { idx, v -> idx to Math.abs(v - playbackSpeed) }
                .minByOrNull { it.second }?.first ?: 4
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "speedPulse")
    val c1 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, delayMillis = 0, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "c1"
    )
    val c2 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, delayMillis = 140, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "c2"
    )
    val c3 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, delayMillis = 280, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "c3"
    )

    Box(
        modifier = modifier
            .width(380.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                val density = LocalDensity.current
                val startPadding = 20.dp
                val endPadding = 20.dp
                val startPaddingPx = with(density) { startPadding.toPx() }
                val endPaddingPx = with(density) { endPadding.toPx() }
                val widthPx = constraints.maxWidth.toFloat()
                val trackWidthPx = widthPx - startPaddingPx - endPaddingPx

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    val centerY = size.height / 2f
                    drawLine(
                        color = Color.White.copy(alpha = 0.15f),
                        start = Offset(startPaddingPx, centerY),
                        end = Offset(widthPx - endPaddingPx, centerY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    val activeThumbX = startPaddingPx + trackWidthPx * (activeIndex.toFloat() / 8f)
                    drawLine(
                        color = Color(0xFF3B82F6),
                        start = Offset(startPaddingPx, centerY),
                        end = Offset(activeThumbX, centerY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                speedSteps.forEachIndexed { index, step ->
                    val fraction = index.toFloat() / 8f
                    val stepXPx = startPaddingPx + trackWidthPx * fraction
                    val stepXDp = with(density) { stepXPx.toDp() }
                    val isActive = index == activeIndex

                    Box(
                        modifier = Modifier
                            .absoluteOffset(x = stepXDp - 20.dp, y = 2.dp)
                            .width(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2f", step).removeSuffix("0").removeSuffix(".0") + "x",
                            color = if (isActive) Color(0xFF3B82F6) else Color.White.copy(alpha = 0.6f),
                            fontSize = if (isActive) 11.sp else 9.sp,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }

                    val dotColor = if (isActive) Color(0xFF3B82F6) else Color.White
                    val dotRadius = if (isActive) 5.dp else 2.5.dp
                    Box(
                        modifier = Modifier
                            .absoluteOffset(x = stepXDp - dotRadius, y = 22.dp - dotRadius)
                            .size(dotRadius * 2)
                            .clip(CircleShape)
                            .background(dotColor)
                            .border(
                                width = if (isActive) 1.5.dp else 0.dp,
                                color = if (isActive) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy((-4).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = c1),
                        modifier = Modifier.size(14.dp)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = c2),
                        modifier = Modifier.size(16.dp)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = c3),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = String.format(Locale.US, "%.2fx Speed Playing", playbackSpeed),
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp
                )
            }
        }
    }
}
