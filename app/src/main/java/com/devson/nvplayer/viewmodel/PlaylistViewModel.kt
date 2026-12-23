package com.devson.nvplayer.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.devson.nvplayer.data.repository.PlaylistRepository
import com.devson.nvplayer.domain.model.Playlist
import com.devson.nvplayer.domain.model.PlaylistVideoItem
import com.devson.nvplayer.domain.model.Video
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PlaylistRepository.getInstance(application)

    val playlistsState: StateFlow<List<Playlist>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteUris: StateFlow<Set<String>> = repository.favoriteUris
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val watchLaterUris: StateFlow<Set<String>> = repository.watchLaterUris
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _activePlaylistId = MutableStateFlow<Long?>(null)
    private val _libraryVideos = MutableStateFlow<List<Video>>(emptyList())

    val activePlaylistVideos: StateFlow<List<PlaylistVideoItem>> = _activePlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(emptyList())
            } else {
                repository.observeResolvedPlaylistVideos(playlistId, _libraryVideos)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            runCatching { repository.ensureSystemPlaylistsExist() }
        }
    }

    fun updateLibraryVideos(videos: List<Video>) {
        _libraryVideos.value = videos
    }

    fun loadPlaylist(playlistId: Long) {
        _activePlaylistId.value = playlistId
    }

    fun observePlaylistVideos(
        playlistId: Long,
        allVideosFlow: Flow<List<Video>>
    ): Flow<List<PlaylistVideoItem>> = repository.observeResolvedPlaylistVideos(playlistId, allVideosFlow)

    fun observePlaylistIdsForVideo(videoUri: String): Flow<Set<Long>> =
        repository.observePlaylistIdsContainingVideo(videoUri)

    fun toggleFavorite(video: Video) {
        viewModelScope.launch {
            runCatching { repository.toggleFavorite(video) }
                .onSuccess { isFavorite ->
                    _snackbarEvents.tryEmit(
                        if (isFavorite) "Added to Favorites" else "Removed from Favorites"
                    )
                }
        }
    }

    fun toggleWatchLater(video: Video) {
        viewModelScope.launch {
            runCatching { repository.toggleWatchLater(video) }
                .onSuccess { isWatchLater ->
                    _snackbarEvents.tryEmit(
                        if (isWatchLater) "Added to Watch Later" else "Removed from Watch Later"
                    )
                }
        }
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        initialVideos: List<Video> = emptyList()
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifEmpty { "Untitled Playlist" }
            runCatching { repository.createPlaylist(cleanName, description, initialVideos) }
                .onSuccess {
                    _snackbarEvents.tryEmit("Created \"$cleanName\"")
                }
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            val cleanName = newName.trim()
            if (cleanName.isEmpty()) return@launch
            runCatching { repository.renamePlaylist(playlistId, cleanName) }
                .onSuccess {
                    _snackbarEvents.tryEmit("Renamed to \"$cleanName\"")
                }
        }
    }

    fun deletePlaylist(playlistId: Long, playlistName: String? = null) {
        viewModelScope.launch {
            runCatching { repository.deletePlaylist(playlistId) }
                .onSuccess {
                    val label = playlistName?.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: "playlist"
                    _snackbarEvents.tryEmit("Deleted $label")
                }
        }
    }

    fun addVideosToPlaylist(
        playlistId: Long,
        playlistName: String,
        videos: List<Video>
    ) {
        if (videos.isEmpty()) return
        viewModelScope.launch {
            runCatching { repository.addVideosToPlaylist(playlistId, videos) }
                .onSuccess { addedCount ->
                    val message = when (addedCount) {
                        0 -> "Already in $playlistName"
                        1 -> "1 video added to $playlistName"
                        else -> "$addedCount videos added to $playlistName"
                    }
                    _snackbarEvents.tryEmit(message)
                }
        }
    }

    fun removeVideoFromPlaylist(playlistId: Long, videoUri: String) {
        viewModelScope.launch {
            runCatching { repository.removeVideoFromPlaylist(playlistId, videoUri) }
                .onSuccess {
                    _snackbarEvents.tryEmit("Removed from playlist")
                }
        }
    }

    fun reorderPlaylist(playlistId: Long, orderedUris: List<String>) {
        viewModelScope.launch {
            runCatching { repository.reorderPlaylist(playlistId, orderedUris) }
        }
    }

    fun pruneMissingVideos(playlistId: Long) {
        viewModelScope.launch {
            val known = _libraryVideos.value.takeIf { it.isNotEmpty() }
            runCatching { repository.pruneMissingVideos(playlistId, known) }
                .onSuccess { prunedCount ->
                    val msg = if (prunedCount > 0) {
                        "Removed $prunedCount missing video(s)"
                    } else {
                        "No missing videos found"
                    }
                    _snackbarEvents.tryEmit(msg)
                }
        }
    }

    fun buildPlayableQueue(
        items: List<PlaylistVideoItem>,
        startIndex: Int = 0,
        shuffle: Boolean = false
    ): Pair<List<Video>, Int> {
        val playableWithOriginalIndex = items.mapIndexedNotNull { index, item ->
            val video = item.resolvedVideo
            if (!item.isMissing && video != null) index to video else null
        }
        if (playableWithOriginalIndex.isEmpty()) return emptyList<Video>() to 0

        if (shuffle) {
            val tapped = playableWithOriginalIndex.firstOrNull { it.first == startIndex }?.second
            val shuffled = playableWithOriginalIndex.map { it.second }.shuffled()
            if (tapped != null && startIndex in items.indices) {
                val reordered = listOf(tapped) + shuffled.filter { it.uri != tapped.uri }
                return reordered to 0
            }
            return shuffled to 0
        }

        val mappedStart = playableWithOriginalIndex.indexOfFirst { it.first >= startIndex }
            .takeIf { it >= 0 } ?: 0
        return playableWithOriginalIndex.map { it.second } to mappedStart
    }
}
