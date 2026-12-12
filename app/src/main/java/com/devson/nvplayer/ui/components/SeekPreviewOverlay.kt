package com.devson.nvplayer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devson.nvplayer.player.state.SeekPreviewState
import com.devson.nvplayer.ui.common.formatTime
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SeekPreviewOverlay(
    seekPreviewStateFlow: StateFlow<SeekPreviewState>,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    val state by seekPreviewStateFlow.collectAsStateWithLifecycle()

    AnimatedVisibility(
        visible = state.isVisible,
        enter = fadeIn(animationSpec = tween(100)) + scaleIn(initialScale = 0.92f, animationSpec = tween(100)),
        exit = fadeOut(animationSpec = tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120)),
        modifier = modifier
    ) {
        val thumb = state.thumbnail
        val hasThumbnail = state.showThumbnailBox && thumb != null && !thumb.isRecycled
        val hasChapterTitle = !state.chapterTitle.isNullOrBlank()
        val cardWidthDp = if (hasThumbnail || hasChapterTitle) 160.dp else 132.dp
        val density = LocalDensity.current

        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth()
        ) {
            val maxWidthPx = constraints.maxWidth.toFloat()
            val cardWidthPx = with(density) { cardWidthDp.toPx() }
            val edgePaddingPx = with(density) { 12.dp.toPx() }
            val minX = edgePaddingPx
            val maxX = (maxWidthPx - cardWidthPx - edgePaddingPx).coerceAtLeast(minX)
            val targetX = (state.thumbFraction * maxWidthPx - cardWidthPx / 2f).coerceIn(minX, maxX)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset { IntOffset(x = targetX.roundToInt(), y = 0) }
                    .width(cardWidthDp)
            ) {
                val bmp = state.thumbnail
                if (state.showThumbnailBox && bmp != null && !bmp.isRecycled) {
                    Box(
                        modifier = Modifier
                            .width(160.dp)
                            .height(90.dp)
                            .shadow(10.dp, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }

                val forceHours = durationMs >= 3600_000L
                val targetTimeText = formatTime(state.targetPositionMs, forceHours = forceHours)
                val deltaSign = if (state.deltaMs >= 0L) "+" else "-"
                val deltaText = "$deltaSign${formatTime(abs(state.deltaMs), forceHours = forceHours)}"

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = targetTimeText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "[$deltaText]",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                val chTitle = state.chapterTitle
                if (!chTitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = chTitle,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
