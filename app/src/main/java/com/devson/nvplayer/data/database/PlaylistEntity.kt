package com.devson.nvplayer.data.database

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val systemType: String = SYSTEM_TYPE_CUSTOM,
    val coverUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
) {
    companion object {
        const val SYSTEM_TYPE_FAVORITES = "FAVORITES"
        const val SYSTEM_TYPE_WATCH_LATER = "WATCH_LATER"
        const val SYSTEM_TYPE_CUSTOM = "CUSTOM"
    }
}
