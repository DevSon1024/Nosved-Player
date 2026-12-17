package com.devson.nvplayer.player.delegate

import android.app.Application
import android.net.Uri
import android.util.Log
import com.devson.nvplayer.data.database.AppDatabase
import com.devson.nvplayer.data.database.CachedVideoMetadata
import com.devson.nvplayer.data.database.WatchHistoryEntity
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.PlaybackLaunchStore
import com.devson.nvplayer.player.engine.PlayerEngine
import com.devson.nvplayer.player.tracker.WatchTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(FlowPreview::class)
class QueueHistoryController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val playerEngine: PlayerEngine,
    private val watchTracker: WatchTracker,
    private val currentUriFlow: StateFlow<Uri?>,
    private val isNetworkStreamFlow: StateFlow<Boolean>,
    private val playbackSpeedProvider: () -> Float,
    private val onSeekTo: (Long) -> Unit
) {
    private val _playlist = MutableStateFlow<List<Uri>>(emptyList())
    val playlist: StateFlow<List<Uri>> = _playlist.asStateFlow()

    private val _hasNext = MutableStateFlow(false)
    val hasNext: StateFlow<Boolean> = _hasNext.asStateFlow()

    private val _hasPrevious = MutableStateFlow(false)
    val hasPrevious: StateFlow<Boolean> = _hasPrevious.asStateFlow()

    private val _queueList = MutableStateFlow<List<Video>>(emptyList())
    val queueList: StateFlow<List<Video>> = _queueList.asStateFlow()

    private val _isQueueVisible = MutableStateFlow(false)
    val isQueueVisible: StateFlow<Boolean> = _isQueueVisible.asStateFlow()

    private val _activePlaylistId = MutableStateFlow<Long?>(null)
    val activePlaylistId: StateFlow<Long?> = _activePlaylistId.asStateFlow()

    private val _activePlaylistName = MutableStateFlow<String?>(null)
    val activePlaylistName: StateFlow<String?> = _activePlaylistName.asStateFlow()

    val currentVideoId: StateFlow<String?> = currentUriFlow
        .map { it?.toString() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

    var isPositionRestored: Boolean = false
    private var initialResumePositionMs: Long = 0L

    init {
        // Observe mediaTitle changes to update the network stream history title in the database
        scope.launch {
            (playerEngine.mediaTitle as Flow<String>)
                .distinctUntilChanged()
                .debounce(500L)
                .collectLatest { title ->
                    val uri = currentUriFlow.value
                    if (uri != null && title.isNotBlank() && isNetworkStreamFlow.value) {
                        watchTracker.updateVideoMetadata(
                            title = title,
                            folderName = null,
                            durationMs = playerEngine.duration.value
                        )
                        withContext(Dispatchers.IO) {
                            val dao = AppDatabase.getDatabase(application).watchHistoryDao()
                            dao.insertOrUpdateStream(uri.toString(), title)
                        }
                    }
                }
        }

        // Observe playback position and progress to feed the watch tracker
        scope.launch {
            combine(
                playerEngine.currentPosition,
                playerEngine.duration,
                playerEngine.isPlaying
            ) { pos, dur, playing ->
                Triple(pos, dur, playing)
            }.collect { (pos, dur, playing) ->
                watchTracker.onPlaybackTick(
                    positionMs = pos,
                    durationMs = dur,
                    isPlaying = playing,
                    playbackSpeed = playbackSpeedProvider()
                )
            }
        }

        // Observe duration changes to ensure watchTracker always has accurate video duration
        scope.launch {
            playerEngine.duration.collect { dur ->
                if (dur > 0L) {
                    watchTracker.updateVideoMetadata(
                        title = null,
                        folderName = null,
                        durationMs = dur,
                        path = null
                    )
                }
            }
        }
    }

    fun setQueue(queue: List<Video>) {
        _queueList.value = queue
    }

    fun setQueueVisible(visible: Boolean) {
        _isQueueVisible.value = visible
    }

    fun setPlaylistContext(playlistId: Long?, playlistName: String?) {
        _activePlaylistId.value = playlistId
        _activePlaylistName.value = playlistName
    }

    fun setPlaylist(playlistUris: List<Uri>) {
        _playlist.value = playlistUris
    }

    fun syncQueueWithPlaylist(playlistUris: List<Uri>) {
        val currentQueue = _queueList.value
        val queueMatches = currentQueue.isNotEmpty() &&
            currentQueue.size == playlistUris.size &&
            currentQueue.indices.all { currentQueue[it].uri == playlistUris[it].toString() }
        if (!queueMatches) {
            _queueList.value = playlistUris.map { u ->
                Video(
                    uri = u.toString(),
                    title = u.lastPathSegment?.substringBeforeLast('.') ?: "Video",
                    duration = 0L,
                    folderName = "",
                    path = u.path ?: "",
                    size = 0L,
                    width = 0,
                    height = 0
                )
            }
        }
    }

    fun resetForNewVideo(initialPositionMs: Long = 0L) {
        isPositionRestored = false
        initialResumePositionMs = initialPositionMs
    }

    fun updateNavigationStates(currentUri: Uri?) {
        val list = _playlist.value
        if (currentUri == null || list.isEmpty()) {
            _hasNext.value = false
            _hasPrevious.value = false
            return
        }
        val index = list.indexOfFirst { it.toString() == currentUri.toString() }
        if (index == -1) {
            _hasNext.value = false
            _hasPrevious.value = false
        } else {
            _hasNext.value = index < list.size - 1
            _hasPrevious.value = index > 0
        }
    }

    fun getNextUri(currentUri: Uri?): Uri? {
        if (currentUri == null) return null
        val list = _playlist.value
        if (list.isEmpty()) return null
        val index = list.indexOfFirst { it.toString() == currentUri.toString() }
        return if (index != -1 && index < list.size - 1) list[index + 1] else null
    }

    fun getPreviousUri(currentUri: Uri?): Uri? {
        if (currentUri == null) return null
        val list = _playlist.value
        if (list.isEmpty()) return null
        val index = list.indexOfFirst { it.toString() == currentUri.toString() }
        return if (index > 0) list[index - 1] else null
    }

    fun restorePlaybackProgressIfNeeded() {
        if (isPositionRestored) return
        val uri = currentUriFlow.value ?: return
        val directPos = initialResumePositionMs
        if (directPos > 0L) {
            Log.d(TAG, "Restoring direct initial progress: $directPos for URI: $uri")
            onSeekTo(directPos)
            isPositionRestored = true
            initialResumePositionMs = 0L
            return
        }
        scope.launch(Dispatchers.IO) {
            val dao = AppDatabase.getDatabase(application).watchHistoryDao()
            val uriStr = uri.toString()
            val matchedVideo = _queueList.value.firstOrNull { it.uri == uriStr }
            val resolvedPath = matchedVideo?.path ?: uri.path
            val entity = dao.findExistingHistory(uriStr, resolvedPath)
            val savedPos = entity?.lastPositionMs ?: 0L
            if (savedPos > 0) {
                Log.d(TAG, "Restoring saved progress: $savedPos for URI: $uri")
                onSeekTo(savedPos)
            }
            isPositionRestored = true
        }
    }

    fun recordVideoPrepared(uri: Uri, fallbackTitle: String?) {
        val matchedVideo = _queueList.value.firstOrNull { it.uri == uri.toString() }
        val resolvedTitle = matchedVideo?.title ?: fallbackTitle ?: uri.lastPathSegment?.substringBeforeLast('.')
        val resolvedDuration = if ((matchedVideo?.duration ?: 0L) > 0L) {
            (matchedVideo?.duration ?: 0L)
        } else {
            playerEngine.duration.value
        }
        val resolvedPath = matchedVideo?.path ?: uri.path
        val resolvedFolder = matchedVideo?.folderName

        val isVault = isVaultMedia(uri.toString(), resolvedPath, resolvedFolder)
        if (isVault) return

        PlaybackLaunchStore.markLastPlayed(uri.toString(), resolvedPath)

        val isNetwork = isNetworkStreamFlow.value
        watchTracker.onVideoChanged(
            uri = uri.toString(),
            title = resolvedTitle,
            folderName = resolvedFolder,
            durationMs = resolvedDuration,
            isNetworkStream = isNetwork,
            originalPath = resolvedPath
        )

        // Save progress as 0 if not already present, and update timestamp
        scope.launch(Dispatchers.IO) {
            val dao = AppDatabase.getDatabase(application).watchHistoryDao()
            if (isNetwork) {
                dao.insertOrUpdateStream(uri.toString(), resolvedTitle)
            } else {
                val uriStr = uri.toString()
                val existing = dao.findExistingHistory(uriStr, resolvedPath)
                if (existing == null) {
                    dao.insert(
                        WatchHistoryEntity(
                            uri = uriStr,
                            lastPositionMs = 0L,
                            lastPlayedAt = System.currentTimeMillis(),
                            isNetworkStream = false,
                            videoTitle = resolvedTitle,
                            originalPath = resolvedPath,
                            folderName = resolvedFolder,
                            durationMs = resolvedDuration
                        )
                    )
                } else {
                    if (existing.uri != uriStr) {
                        try {
                            dao.deleteHistory(existing.uri)
                        } catch (_: Exception) {}
                    }
                    dao.insert(
                        existing.copy(
                            uri = uriStr,
                            lastPlayedAt = System.currentTimeMillis(),
                            videoTitle = existing.videoTitle ?: resolvedTitle,
                            originalPath = existing.originalPath ?: resolvedPath,
                            folderName = existing.folderName ?: resolvedFolder,
                            durationMs = if (existing.durationMs > 0L) existing.durationMs else resolvedDuration
                        )
                    )
                }
            }
        }
    }

    fun isVaultMedia(uri: String?, path: String?, folderName: String?): Boolean {
        if (folderName.equals("Vault", ignoreCase = true)) return true
        val u = uri.orEmpty()
        val p = path.orEmpty()
        return u.contains(".vault_secure_media") ||
            u.contains("vault_playback") ||
            u.contains("playback_") ||
            p.contains(".vault_secure_media") ||
            p.contains("vault_playback") ||
            p.contains("playback_")
    }

    fun savePlaybackProgress() {
        val uri = currentUriFlow.value ?: return
        val matchedVideo = _queueList.value.firstOrNull { it.uri == uri.toString() }
        val resolvedPath = matchedVideo?.path ?: uri.path
        val resolvedFolder = matchedVideo?.folderName
        if (isVaultMedia(uri.toString(), resolvedPath, resolvedFolder)) return

        PlaybackLaunchStore.markLastPlayed(uri.toString(), resolvedPath)

        var pos = playerEngine.currentPosition.value
        val dur = playerEngine.duration.value

        // If the video is close to the end (e.g. less than 5 seconds remaining, or past 98% of duration),
        // clear the progress so that it starts from the beginning next time.
        val isNearEnd = dur > 0 && (dur - pos < 5000 || pos > dur * 0.98f)
        if (isNearEnd) {
            clearPlaybackProgress()
            return
        }

        if (dur > 0 && pos > dur * 0.95) {
            pos = 0L
        }

        if (pos >= 0L) {
            watchTracker.flush(pos)
            Log.d(TAG, "Saved progress: $pos for URI: $uri")
        }
    }

    fun insertOrUpdateHistory(video: Video) {
        if (isVaultMedia(video.uri, video.path, video.folderName)) return
        scope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getDatabase(application)
                val dao = db.watchHistoryDao()
                val metadataDao = db.videoMetadataDao()

                metadataDao.insertOrUpdate(
                    CachedVideoMetadata(
                        uri = video.uri,
                        size = video.size,
                        dateModified = video.dateModified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                        duration = video.duration
                    )
                )

                val existing = dao.findExistingHistory(video.uri, video.path)
                watchTracker.updateVideoMetadata(
                    title = video.title,
                    folderName = video.folderName,
                    durationMs = video.duration,
                    path = video.path
                )
                if (existing != null && existing.uri != video.uri) {
                    try {
                        dao.deleteHistory(existing.uri)
                    } catch (_: Exception) {}
                }
                dao.insert(
                    (existing ?: WatchHistoryEntity(uri = video.uri)).copy(
                        uri = video.uri,
                        lastPositionMs = existing?.lastPositionMs ?: 0L,
                        lastPlayedAt = System.currentTimeMillis(),
                        isNetworkStream = false,
                        videoTitle = video.title,
                        historyId = video.uri,
                        originalPath = video.path,
                        folderName = video.folderName,
                        durationMs = video.duration,
                        totalPlaybackTimeMs = existing?.totalPlaybackTimeMs ?: 0L,
                        firstWatchedAt = existing?.firstWatchedAt ?: System.currentTimeMillis(),
                        watchDate = existing?.watchDate ?: ""
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to insert or update history", e)
            }
        }
    }

    fun clearPlaybackProgress() {
        val uri = currentUriFlow.value ?: return
        val matchedVideo = _queueList.value.firstOrNull { it.uri == uri.toString() }
        val resolvedPath = matchedVideo?.path ?: uri.path
        val resolvedFolder = matchedVideo?.folderName
        if (isVaultMedia(uri.toString(), resolvedPath, resolvedFolder)) return
        scope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(application)
            val dao = db.watchHistoryDao()
            val dailyDao = db.dailyWatchDao()
            val uriStr = uri.toString()
            val matched = _queueList.value.firstOrNull { it.uri == uriStr }
            val path = matched?.path ?: uri.path
            val existing = dao.findExistingHistory(uriStr, path)
            val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            if (existing != null) {
                val finalWatchDate = existing.watchDate.ifBlank { today }
                dao.updatePlaybackProgress(
                    uri = existing.uri,
                    positionMs = 0L,
                    progress = 1.0f,
                    isCompleted = true,
                    totalPlaybackTimeMs = existing.totalPlaybackTimeMs,
                    lastPlayedAt = existing.lastPlayedAt,
                    watchDate = finalWatchDate
                )
                if (existing.uri != uriStr) {
                    dao.updatePlaybackProgress(
                        uri = uriStr,
                        positionMs = 0L,
                        progress = 1.0f,
                        isCompleted = true,
                        totalPlaybackTimeMs = existing.totalPlaybackTimeMs,
                        lastPlayedAt = existing.lastPlayedAt,
                        watchDate = finalWatchDate
                    )
                }
                dailyDao.recordQualifyingWatch(today, existing.uri)
            } else {
                dailyDao.recordQualifyingWatch(today, uriStr)
            }
            Log.d(TAG, "Cleared watch progress for URI: $uri")
        }
    }

    fun flushOnCleared() {
        val uri = currentUriFlow.value
        val matchedVideo = _queueList.value.firstOrNull { it.uri == uri?.toString() }
        val resolvedPath = matchedVideo?.path ?: uri?.path
        val resolvedFolder = matchedVideo?.folderName
        if (!isVaultMedia(uri?.toString(), resolvedPath, resolvedFolder)) {
            watchTracker.flush(playerEngine.currentPosition.value)
            savePlaybackProgress()
        }
    }

    private companion object {
        const val TAG = "QueueHistoryController"
    }
}
