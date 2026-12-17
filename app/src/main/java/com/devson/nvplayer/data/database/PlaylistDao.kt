package com.devson.nvplayer.data.database

import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Immutable
data class PlaylistWithCount(
    @Embedded val playlist: PlaylistEntity,
    val videoCount: Int,
    val firstVideoUri: String?,
    val totalDurationMs: Long
)

@Dao
interface PlaylistDao {

    @Query(
        """
        SELECT p.*,
               COUNT(pv.id) AS videoCount,
               (SELECT pv2.videoUri
                FROM playlist_videos pv2
                WHERE pv2.playlistId = p.id
                ORDER BY pv2.position ASC, pv2.addedAt DESC
                LIMIT 1) AS firstVideoUri,
               COALESCE(SUM(pv.durationMs), 0) AS totalDurationMs
        FROM playlists p
        LEFT JOIN playlist_videos pv ON p.id = pv.playlistId
        GROUP BY p.id
        ORDER BY
            CASE p.systemType
                WHEN 'FAVORITES' THEN 0
                WHEN 'WATCH_LATER' THEN 1
                ELSE 2
            END ASC,
            p.isPinned DESC,
            p.updatedAt DESC
        """
    )
    fun observeAllPlaylistsWithCounts(): Flow<List<PlaylistWithCount>>

    @Query(
        """
        SELECT * FROM playlist_videos
        WHERE playlistId = :playlistId
        ORDER BY position ASC, addedAt DESC
        """
    )
    fun observePlaylistVideos(playlistId: Long): Flow<List<PlaylistVideoEntity>>

    @Query(
        """
        SELECT * FROM playlist_videos
        WHERE playlistId = :playlistId
        ORDER BY position ASC, addedAt DESC
        """
    )
    suspend fun getPlaylistVideosOnce(playlistId: Long): List<PlaylistVideoEntity>

    @Query(
        """
        SELECT pv.videoUri
        FROM playlist_videos pv
        INNER JOIN playlists p ON pv.playlistId = p.id
        WHERE p.systemType = :systemType
        """
    )
    fun observeVideoUrisInSystemPlaylist(systemType: String): Flow<List<String>>

    @Query(
        """
        SELECT playlistId
        FROM playlist_videos
        WHERE videoUri = :videoUri
        """
    )
    fun observePlaylistIdsContainingVideo(videoUri: String): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId AND systemType = 'CUSTOM'")
    suspend fun deleteCustomPlaylist(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVideo(video: PlaylistVideoEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVideos(videos: List<PlaylistVideoEntity>): List<Long>

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId AND videoUri = :videoUri")
    suspend fun removeVideo(playlistId: Long, videoUri: String): Int

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId")
    suspend fun clearPlaylist(playlistId: Long)

    @Query("SELECT MAX(position) FROM playlist_videos WHERE playlistId = :playlistId")
    suspend fun getMaxPosition(playlistId: Long): Int?

    @Query("UPDATE playlist_videos SET position = :position WHERE playlistId = :playlistId AND videoUri = :videoUri")
    suspend fun updateVideoPosition(playlistId: Long, videoUri: String, position: Int)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylistUpdatedAt(playlistId: Long, updatedAt: Long = System.currentTimeMillis())

    @Transaction
    suspend fun reorderVideos(playlistId: Long, orderedVideoUris: List<String>) {
        orderedVideoUris.forEachIndexed { index, uri ->
            updateVideoPosition(playlistId, uri, index)
        }
        touchPlaylistUpdatedAt(playlistId)
    }

    @Query("SELECT * FROM playlists WHERE systemType = :systemType LIMIT 1")
    suspend fun getSystemPlaylistByType(systemType: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_videos WHERE playlistId = :playlistId AND videoUri = :videoUri)")
    suspend fun isVideoInPlaylist(playlistId: Long, videoUri: String): Boolean
}
