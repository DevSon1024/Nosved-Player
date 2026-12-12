package com.devson.nvplayer.player.state

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

@Immutable
data class SeekPreviewState(
    val isVisible: Boolean = false,
    val targetPositionMs: Long = 0L,
    val deltaMs: Long = 0L,
    val thumbFraction: Float = 0f,
    val thumbnail: Bitmap? = null,
    val showThumbnailBox: Boolean = false,
    val chapterTitle: String? = null
)
