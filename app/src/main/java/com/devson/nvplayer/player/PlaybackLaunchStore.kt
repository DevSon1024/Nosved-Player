package com.devson.nvplayer.player

import com.devson.nvplayer.domain.model.Video
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class LastPlayedVideoToken(
    val uri: String,
    val path: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PlaybackLaunchPayload(
    val queue: List<Video>,
    val startIndex: Int = 0,
    val isVaultVideo: Boolean = false,
    val isFolderMode: Boolean = false,
    val folderName: String? = null,
    val playlistId: Long? = null,
    val playlistName: String? = null,
    val isShuffled: Boolean = false
)

/**
 * In-memory token store for passing large playback queues between Activities
 * without exceeding Binder IPC limits (TransactionTooLargeException).
 */
object PlaybackLaunchStore {
    const val EXTRA_VIDEO_URI = "extra_video_uri"
    const val EXTRA_START_POSITION_MS = "extra_start_position_ms"
    const val EXTRA_QUEUE_TOKEN = "extra_queue_token"
    const val EXTRA_IS_VAULT_VIDEO = "extra_is_vault_video"
    const val EXTRA_INITIAL_WIDTH = "extra_initial_width"
    const val EXTRA_INITIAL_HEIGHT = "extra_initial_height"
    const val EXTRA_INITIAL_ROTATION = "extra_initial_rotation"
    const val EXTRA_PLAYLIST_ID = "extra_playlist_id"
    const val EXTRA_PLAYLIST_NAME = "extra_playlist_name"

    private val store = ConcurrentHashMap<String, PlaybackLaunchPayload>()

    private val _lastPlayedFlow = MutableStateFlow<LastPlayedVideoToken?>(null)
    val lastPlayedFlow: StateFlow<LastPlayedVideoToken?> = _lastPlayedFlow.asStateFlow()

    fun markLastPlayed(uri: String, path: String? = null) {
        if (uri.isBlank()) return
        _lastPlayedFlow.value = LastPlayedVideoToken(
            uri = uri,
            path = path,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun put(payload: PlaybackLaunchPayload): String {
        val token = UUID.randomUUID().toString()
        store[token] = payload
        return token
    }

    fun consume(token: String?): PlaybackLaunchPayload? {
        if (token.isNullOrBlank()) return null
        return store.remove(token)
    }

    fun peek(token: String?): PlaybackLaunchPayload? {
        if (token.isNullOrBlank()) return null
        return store[token]
    }
}
