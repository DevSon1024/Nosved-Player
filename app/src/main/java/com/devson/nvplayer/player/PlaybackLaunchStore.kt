package com.devson.nvplayer.player

import com.devson.nvplayer.domain.model.Video
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PlaybackLaunchPayload(
    val queue: List<Video>,
    val startIndex: Int = 0,
    val isVaultVideo: Boolean = false,
    val isFolderMode: Boolean = false,
    val folderName: String? = null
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

    private val store = ConcurrentHashMap<String, PlaybackLaunchPayload>()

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
