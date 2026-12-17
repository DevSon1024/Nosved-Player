package com.devson.nvplayer.data.database

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(
    tableName = "playlist_videos",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["videoUri"]),
        Index(value = ["playlistId", "videoUri"], unique = true)
    ]
)
data class PlaylistVideoEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val playlistId: Long,
    val videoUri: String,
    val videoId: Long = -1L,
    val videoPath: String = "",
    val displayName: String = "",
    val durationMs: Long = 0L,
    val position: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)
