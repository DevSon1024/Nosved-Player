package com.devson.nvplayer.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Session-based, zero-stutter keyframe thumbnail extractor for seekbar scrubbing.
 * Uses a single-threaded serial dispatcher, timestamp bucketing, and a 4 MB LruCache
 * of RGB_565 bitmaps bounded to 240x135, without interfering with active MPV playback.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SeekThumbnailExtractor(
    private val scope: CoroutineScope,
    private val onThumbnailReady: (Bitmap) -> Unit
) {
    private val extractorDispatcher = Dispatchers.IO.limitedParallelism(1)

    // 4 MB in-memory cache measured in KB
    private val cache = object : LruCache<Long, Bitmap>(4 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    private val requestedTimestampMs = MutableStateFlow<Long?>(null)
    private var collectorJob: Job? = null

    @Volatile
    private var retriever: MediaMetadataRetriever? = null

    @Volatile
    private var isSessionOpen = false

    @Volatile
    private var sessionDurationMs = 0L

    @Volatile
    private var targetWidth = MAX_WIDTH

    @Volatile
    private var targetHeight = MAX_HEIGHT

    fun openSession(context: Context, uri: Uri, durationMs: Long) {
        if (isNetworkUri(uri)) {
            closeSession()
            return
        }

        closeSession()
        isSessionOpen = true
        sessionDurationMs = durationMs.coerceAtLeast(0L)
        requestedTimestampMs.value = null

        val appContext = context.applicationContext
        collectorJob = scope.launch(extractorDispatcher) {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(appContext, uri)
                val rawW = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val rawH = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val displayW = if (rot == 90 || rot == 270) rawH else rawW
                val displayH = if (rot == 90 || rot == 270) rawW else rawH
                computeTargetDimensions(displayW, displayH)
                if (!isSessionOpen) {
                    runCatching { mmr.release() }
                    return@launch
                }
                retriever = mmr
            } catch (e: Exception) {
                Log.w(TAG, "Failed to open MediaMetadataRetriever session for $uri: ${e.message}")
                runCatching { mmr.release() }
                return@launch
            }

            requestedTimestampMs.collectLatest { rawPosMs ->
                if (!isSessionOpen || rawPosMs == null) return@collectLatest
                val bucketMs = quantizeTimestamp(rawPosMs, sessionDurationMs)
                val cached = cache.get(bucketMs)
                if (cached != null && !cached.isRecycled) {
                    onThumbnailReady(cached)
                    return@collectLatest
                }

                val activeMmr = retriever ?: return@collectLatest
                val bmp = withTimeoutOrNull(DECODE_TIMEOUT_MS) {
                    extractFrame(activeMmr, bucketMs * 1000L)
                }
                if (bmp != null && isSessionOpen) {
                    cache.put(bucketMs, bmp)
                    onThumbnailReady(bmp)
                }
            }
        }
    }

    fun getCachedThumbnail(targetPosMs: Long, durationMs: Long): Bitmap? {
        val bucketMs = quantizeTimestamp(targetPosMs, durationMs)
        val cached = cache.get(bucketMs)
        return if (cached != null && !cached.isRecycled) cached else null
    }

    fun requestThumbnail(targetPosMs: Long) {
        if (!isSessionOpen) return
        requestedTimestampMs.value = targetPosMs
    }

    fun closeSession() {
        isSessionOpen = false
        requestedTimestampMs.value = null
        collectorJob?.cancel()
        collectorJob = null
        val mmrToRelease = retriever
        retriever = null
        if (mmrToRelease != null) {
            kotlinx.coroutines.CoroutineScope(extractorDispatcher).launch {
                runCatching { mmrToRelease.release() }
            }
        }
    }

    fun clearCache() {
        cache.evictAll()
    }

    private fun extractFrame(mmr: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        return try {
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                mmr.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetWidth,
                    targetHeight
                )
            } else {
                val full = mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (full != null && (full.width > targetWidth || full.height > targetHeight)) {
                    val scaled = Bitmap.createScaledBitmap(full, targetWidth, targetHeight, true)
                    if (scaled != full) full.recycle()
                    scaled
                } else {
                    full
                }
            } ?: return null

            if (rawBitmap.config == Bitmap.Config.RGB_565) {
                rawBitmap
            } else {
                val rgb565 = rawBitmap.copy(Bitmap.Config.RGB_565, false)
                rawBitmap.recycle()
                rgb565
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame extraction failed at ${timeUs}us: ${e.message}")
            null
        }
    }

    private fun computeTargetDimensions(videoW: Int, videoH: Int) {
        if (videoW <= 0 || videoH <= 0) {
            targetWidth = MAX_WIDTH
            targetHeight = MAX_HEIGHT
            return
        }
        val aspect = videoW.toFloat() / videoH.toFloat()
        val maxAspect = MAX_WIDTH.toFloat() / MAX_HEIGHT.toFloat()
        if (aspect >= maxAspect) {
            targetWidth = MAX_WIDTH
            targetHeight = (MAX_WIDTH / aspect).roundToInt().coerceAtLeast(1)
        } else {
            targetHeight = MAX_HEIGHT
            targetWidth = (MAX_HEIGHT * aspect).roundToInt().coerceAtLeast(1)
        }
    }

    private fun quantizeTimestamp(targetPosMs: Long, durationMs: Long): Long {
        val safePos = targetPosMs.coerceAtLeast(0L)
        val bucketSizeMs = max(1000L, durationMs / 120L)
        return (safePos / bucketSizeMs) * bucketSizeMs
    }

    private fun isNetworkUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        return scheme == "http" || scheme == "https" || scheme == "rtsp" || scheme == "rtmp"
    }

    private companion object {
        const val TAG = "SeekThumbnailExtractor"
        const val MAX_WIDTH = 240
        const val MAX_HEIGHT = 135
        const val DECODE_TIMEOUT_MS = 400L
    }
}
