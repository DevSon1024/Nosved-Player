package com.devson.nvplayer.player.state

import androidx.compose.runtime.Immutable

@Immutable
data class PreFetchedVideoMetadata(
    val width: Int,
    val height: Int,
    val rotation: Int
)
