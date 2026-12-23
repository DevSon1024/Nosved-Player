package com.devson.nvplayer.data.repository

import android.content.Context
import com.devson.nvplayer.data.database.AppDatabase
import com.devson.nvplayer.data.database.PlaylistDao
import com.devson.nvplayer.data.database.PlaylistEntity
import com.devson.nvplayer.data.database.PlaylistVideoEntity
import com.devson.nvplayer.data.database.PlaylistWithCount
import com.devson.nvplayer.data.media.MediaStoreHelper
import com.devson.nvplayer.domain.model.Playlist
import com.devson.nvplayer.domain.model.PlaylistType
import com.devson.nvplayer.domain.model.PlaylistVideoItem
import com.devson.nvplayer.domain.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class PlaylistRepository private constructor(
    private val context: Context,
    private val playlistDao: PlaylistDao
) {
    private val systemSeedMutex = Mutex()

    val playlists: Flow<List<Playlist>> = playlistDao.observeAllPlaylistsWithCounts()
        .map { rows -> rows.map { it.toDomain() } }

    val favoriteUris: Flow<Set<String>> = playlistDao
        .observeVideoUrisInSystemPlaylist(PlaylistEntity.SYSTEM_TYPE_FAVORITES)
        .map { it.toHashSet() }

    val watchLaterUris: Flow<Set<String>> = playlistDao
        .observeVideoUrisInSystemPlaylist(PlaylistEntity.SYSTEM_TYPE_WATCH_LATER)
        .map { it.toHashSet() }

    fun observePlaylistIdsContainingVideo(videoUri: String): Flow<Set<Long>> =
        playlistDao.observePlaylistIdsContainingVideo(videoUri).map { it.toHashSet() }

    fun observeResolvedPlaylistVideos(
        playlistId: Long,
        allVideosFlow: Flow<List<Video>>
    ): Flow<List<PlaylistVideoItem>> {
        return combine(
            playlistDao.observePlaylistVideos(playlistId),
            allVideosFlow
        ) { entries, allVideos ->
            val byId = HashMap<Long, Video>(allVideos.size)
            val byUri = HashMap<String, Video>(allVideos.size)
            val byPath = HashMap<String, Video>(allVideos.size)

            for (video in allVideos) {
                byUri[video.uri] = video
                if (video.path.isNotBlank()) {
                    byPath[video.path] = video
                }
                val mediaId = extractMediaStoreId(video.uri)
                if (mediaId > 0L) {
                    byId[mediaId] = video
                }
            }

            entries.map { entry ->
                val matched = (entry.videoId.takeIf { it > 0L }?.let { byId[it] })
                    ?: byUri[entry.videoUri]
                    ?: entry.videoPath.takeIf { it.isNotBlank() }?.let { byPath[it] }

                PlaylistVideoItem(
                    id = entry.id,
                    playlistId = entry.playlistId,
                    videoUri = entry.videoUri,
                    videoId = entry.videoId,
                    videoPath = entry.videoPath,
                    displayName = matched?.title ?: entry.displayName.ifBlank { "Missing video" },
                    durationMs = matched?.duration?.takeIf { it > 0L } ?: entry.durationMs,
                    position = entry.position,
                    addedAt = entry.addedAt,
                    resolvedVideo = matched,
                    isMissing = matched == null
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    suspend fun ensureSystemPlaylistsExist() = withContext(Dispatchers.IO) {
        systemSeedMutex.withLock {
            val now = System.currentTimeMillis()
            if (playlistDao.getSystemPlaylistByType(PlaylistEntity.SYSTEM_TYPE_FAVORITES) == null) {
                playlistDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Favorites",
                        description = "Your favorite videos",
                        systemType = PlaylistEntity.SYSTEM_TYPE_FAVORITES,
                        createdAt = now,
                        updatedAt = now,
                        isPinned = true
                    )
                )
            }
            if (playlistDao.getSystemPlaylistByType(PlaylistEntity.SYSTEM_TYPE_WATCH_LATER) == null) {
                playlistDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Watch Later",
                        description = "Videos saved to watch later",
                        systemType = PlaylistEntity.SYSTEM_TYPE_WATCH_LATER,
                        createdAt = now,
                        updatedAt = now,
                        isPinned = true
                    )
                )
            }
        }
    }

    suspend fun toggleFavorite(video: Video): Boolean =
        toggleSystemPlaylistVideo(PlaylistEntity.SYSTEM_TYPE_FAVORITES, video)

    suspend fun toggleWatchLater(video: Video): Boolean =
        toggleSystemPlaylistVideo(PlaylistEntity.SYSTEM_TYPE_WATCH_LATER, video)

    private suspend fun toggleSystemPlaylistVideo(systemType: String, video: Video): Boolean =
        withContext(Dispatchers.IO) {
            ensureSystemPlaylistsExist()
            val systemPlaylist = playlistDao.getSystemPlaylistByType(systemType)
                ?: return@withContext false

            val exists = playlistDao.isVideoInPlaylist(systemPlaylist.id, video.uri)
            if (exists) {
                playlistDao.removeVideo(systemPlaylist.id, video.uri)
                playlistDao.touchPlaylistUpdatedAt(systemPlaylist.id)
                false
            } else {
                val nextPos = (playlistDao.getMaxPosition(systemPlaylist.id) ?: -1) + 1
                val rowId = playlistDao.insertVideo(video.toEntity(systemPlaylist.id, nextPos))
                if (rowId != -1L) {
                    playlistDao.touchPlaylistUpdatedAt(systemPlaylist.id)
                }
                true
            }
        }

    suspend fun createPlaylist(
        name: String,
        description: String = "",
        initialVideos: List<Video> = emptyList()
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifEmpty { "Untitled Playlist" }
        val now = System.currentTimeMillis()
        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = cleanName,
                description = description.trim(),
                systemType = PlaylistEntity.SYSTEM_TYPE_CUSTOM,
                createdAt = now,
                updatedAt = now,
                isPinned = false
            )
        )
        if (initialVideos.isNotEmpty()) {
            addVideosToPlaylist(playlistId, initialVideos)
        }
        playlistId
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) = withContext(Dispatchers.IO) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@withContext
        val existing = playlistDao.getPlaylistById(playlistId) ?: return@withContext
        if (existing.systemType != PlaylistEntity.SYSTEM_TYPE_CUSTOM) return@withContext
        playlistDao.updatePlaylist(
            existing.copy(
                name = cleanName,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        playlistDao.deleteCustomPlaylist(playlistId)
    }

    suspend fun addVideosToPlaylist(playlistId: Long, videos: List<Video>): Int =
        withContext(Dispatchers.IO) {
            if (videos.isEmpty()) return@withContext 0
            val startPos = (playlistDao.getMaxPosition(playlistId) ?: -1) + 1
            val now = System.currentTimeMillis()
            val entities = videos.mapIndexed { index, video ->
                video.toEntity(
                    playlistId = playlistId,
                    position = startPos + index,
                    addedAt = now
                )
            }
            val results = playlistDao.insertVideos(entities)
            val addedCount = results.count { it != -1L }
            if (addedCount > 0) {
                playlistDao.touchPlaylistUpdatedAt(playlistId, now)
            }
            addedCount
        }

    suspend fun removeVideoFromPlaylist(playlistId: Long, videoUri: String) =
        withContext(Dispatchers.IO) {
            val removed = playlistDao.removeVideo(playlistId, videoUri)
            if (removed > 0) {
                playlistDao.touchPlaylistUpdatedAt(playlistId)
            }
        }

    suspend fun reorderPlaylist(playlistId: Long, orderedUris: List<String>) =
        withContext(Dispatchers.IO) {
            if (orderedUris.isEmpty()) return@withContext
            playlistDao.reorderVideos(playlistId, orderedUris)
        }

    suspend fun pruneMissingVideos(
        playlistId: Long,
        knownVideos: List<Video>? = null
    ): Int = withContext(Dispatchers.IO) {
        val entries = playlistDao.getPlaylistVideosOnce(playlistId)
        if (entries.isEmpty()) return@withContext 0

        val activeUris: Set<String>
        val activePaths: Set<String>
        val activeIds: Set<Long>

        if (knownVideos != null) {
            activeUris = knownVideos.mapTo(HashSet(knownVideos.size)) { it.uri }
            activePaths = knownVideos.mapNotNullTo(HashSet(knownVideos.size)) { it.path.takeIf { p -> p.isNotBlank() } }
            activeIds = knownVideos.mapNotNullTo(HashSet(knownVideos.size)) {
                extractMediaStoreId(it.uri).takeIf { id -> id > 0L }
            }
        } else {
            val scanned = VideoRepository(MediaStoreHelper(context), context).getAllVideos()
            activeUris = scanned.mapTo(HashSet(scanned.size)) { it.uri.toString() }
            activePaths = scanned.mapNotNullTo(HashSet(scanned.size)) { it.path.takeIf { p -> p.isNotBlank() } }
            activeIds = scanned.mapNotNullTo(HashSet(scanned.size)) {
                extractMediaStoreId(it.uri.toString()).takeIf { id -> id > 0L }
            }
        }

        var pruned = 0
        for (entry in entries) {
            val exists = entry.videoUri in activeUris ||
                (entry.videoId > 0L && entry.videoId in activeIds) ||
                (entry.videoPath.isNotBlank() && entry.videoPath in activePaths)
            if (!exists) {
                pruned += playlistDao.removeVideo(playlistId, entry.videoUri)
            }
        }
        if (pruned > 0) {
            playlistDao.touchPlaylistUpdatedAt(playlistId)
        }
        pruned
    }

    private fun PlaylistWithCount.toDomain(): Playlist {
        return Playlist(
            id = playlist.id,
            name = playlist.name,
            description = playlist.description,
            type = PlaylistType.fromSystemType(playlist.systemType),
            coverUri = playlist.coverUri?.takeIf { it.isNotBlank() } ?: firstVideoUri,
            videoCount = videoCount,
            totalDurationMs = totalDurationMs,
            createdAt = playlist.createdAt,
            updatedAt = playlist.updatedAt,
            isPinned = playlist.isPinned
        )
    }

    private fun Video.toEntity(
        playlistId: Long,
        position: Int,
        addedAt: Long = System.currentTimeMillis()
    ): PlaylistVideoEntity {
        return PlaylistVideoEntity(
            playlistId = playlistId,
            videoUri = uri,
            videoId = extractMediaStoreId(uri),
            videoPath = path,
            displayName = title,
            durationMs = duration,
            position = position,
            addedAt = addedAt
        )
    }

    private fun extractMediaStoreId(uriString: String): Long {
        if (!uriString.startsWith("content://")) return -1L
        return uriString.substringAfterLast('/').toLongOrNull() ?: -1L
    }

    companion object {
        @Volatile
        private var INSTANCE: PlaylistRepository? = null

        fun getInstance(context: Context): PlaylistRepository {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                val dao = AppDatabase.getDatabase(appContext).playlistDao()
                INSTANCE ?: PlaylistRepository(appContext, dao).also { INSTANCE = it }
            }
        }
    }
}
