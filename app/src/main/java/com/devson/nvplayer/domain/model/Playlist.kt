package com.devson.nvplayer.domain.model

import androidx.compose.runtime.Immutable
import com.devson.nvplayer.data.database.PlaylistEntity

enum class PlaylistType {
    FAVORITES,
    WATCH_LATER,
    CUSTOM;

    companion object {
        fun fromSystemType(value: String): PlaylistType = when (value) {
            PlaylistEntity.SYSTEM_TYPE_FAVORITES -> FAVORITES
            PlaylistEntity.SYSTEM_TYPE_WATCH_LATER -> WATCH_LATER
            else -> CUSTOM
        }
    }
}

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val description: String = "",
    val type: PlaylistType = PlaylistType.CUSTOM,
    val coverUri: String? = null,
    val videoCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isPinned: Boolean = false
) {
    val isSystem: Boolean
        get() = type != PlaylistType.CUSTOM
}

@Immutable
data class PlaylistVideoItem(
    val id: Long,
    val playlistId: Long,
    val videoUri: String,
    val videoId: Long,
    val videoPath: String,
    val displayName: String,
    val durationMs: Long,
    val position: Int,
    val addedAt: Long,
    val resolvedVideo: Video?,
    val isMissing: Boolean
)
