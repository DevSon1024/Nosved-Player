package com.devson.nvplayer.player.delegate

import android.app.Application
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import com.devson.nvplayer.data.repository.EnhanceMode
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.player.engine.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class VisualEffectsController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val playerEngine: PlayerEngine,
    private val settingsRepo: PlaybackSettingsRepository,
    private val isVideoLoaded: () -> Boolean,
    private val currentUri: () -> Uri?
) {
    private val _isFrameCaptureMode = MutableStateFlow(false)
    val isFrameCaptureMode: StateFlow<Boolean> = _isFrameCaptureMode.asStateFlow()

    private val _currentFrame = MutableStateFlow(0L)
    val currentFrame: StateFlow<Long> = _currentFrame.asStateFlow()

    private val _totalFrames = MutableStateFlow(0L)
    val totalFrames: StateFlow<Long> = _totalFrames.asStateFlow()

    private var previousMuteState: Boolean = false
    private var frameScrubJob: Job? = null
    private var lastScrubTimeMs: Long = 0L

    private val screenshotMutex = Mutex()
    private val screenshotSequence = AtomicLong(0L)

    init {
        // Observe Ambient Mode setting and style changes and pass to native MPV engine
        scope.launch {
            settingsRepo.playbackSettingsFlow
                .map { Pair(it.isAmbientModeEnabled, it.ambientBlurStyle) }
                .distinctUntilChanged()
                .collect { (isEnabled, style) ->
                    playerEngine.setAmbientMode(isEnabled, style)
                }
        }

        // Suppress Ambient Mode bars during Frame Capture UI
        scope.launch {
            _isFrameCaptureMode.collect { isFcVisible ->
                playerEngine.setAmbientSuppression(isFcVisible)
            }
        }

        // Observe Smart Enhance settings and apply immediately if video is active
        scope.launch {
            var lastMode: EnhanceMode? = null
            var lastSat: Int? = null
            var lastCon: Int? = null
            var lastBright: Int? = null
            var lastGam: Int? = null
            var lastHue: Int? = null

            settingsRepo.playbackSettingsFlow.collect { settings ->
                val changed = lastMode != settings.enhanceMode ||
                    lastSat != settings.enhanceSaturation ||
                    lastCon != settings.enhanceContrast ||
                    lastBright != settings.enhanceBrightness ||
                    lastGam != settings.enhanceGamma ||
                    lastHue != settings.enhanceHue

                if (changed) {
                    lastMode = settings.enhanceMode
                    lastSat = settings.enhanceSaturation
                    lastCon = settings.enhanceContrast
                    lastBright = settings.enhanceBrightness
                    lastGam = settings.enhanceGamma
                    lastHue = settings.enhanceHue

                    if (isVideoLoaded()) {
                        applyEnhanceSettings(settings)
                    }
                }
            }
        }
    }

    fun onPlaybackStarted() {
        val settings = settingsRepo.playbackSettingsFlow.value
        if (settings.isAmbientModeEnabled) {
            playerEngine.setAmbientMode(true, settings.ambientBlurStyle)
        }
    }

    fun applyOnVideoLoad(settings: PlaybackSettings) {
        applyEnhanceSettings(settings)
    }

    fun updateEnhanceMode(mode: EnhanceMode) {
        scope.launch {
            settingsRepo.updateEnhanceMode(mode)
        }
    }

    fun updateEnhanceSaturation(value: Int) {
        scope.launch {
            settingsRepo.updateEnhanceSaturation(value)
        }
    }

    fun updateEnhanceContrast(value: Int) {
        scope.launch {
            settingsRepo.updateEnhanceContrast(value)
        }
    }

    fun updateEnhanceBrightness(value: Int) {
        scope.launch {
            settingsRepo.updateEnhanceBrightness(value)
        }
    }

    fun updateEnhanceGamma(value: Int) {
        scope.launch {
            settingsRepo.updateEnhanceGamma(value)
        }
    }

    fun updateEnhanceHue(value: Int) {
        scope.launch {
            settingsRepo.updateEnhanceHue(value)
        }
    }

    fun takeVideoScreenshot() {
        scope.launch {
            val location = settingsRepo.playbackSettingsFlow.value.screenshotLocation
            val resolvedPath = getPhysicalPathFromTreeUri(application, location)
            val dir = File(resolvedPath)
            if (!dir.exists()) {
                dir.mkdirs()
            }

            var rawTitle = playerEngine.mediaTitle.value.trim()
            if (rawTitle.isBlank() || rawTitle.all { it.isDigit() } || rawTitle.startsWith("content://")) {
                val resolved = getDisplayNameFromUri(application, currentUri())
                if (!resolved.isNullOrBlank()) {
                    rawTitle = resolved
                }
            }

            // Strip video extension if present
            val dotIdx = rawTitle.lastIndexOf('.')
            if (dotIdx > 0 && dotIdx < rawTitle.length - 1) {
                rawTitle = rawTitle.substring(0, dotIdx)
            }

            if (rawTitle.isBlank() || rawTitle.all { it.isDigit() }) {
                rawTitle = "Video"
            }

            val sanitizedTitle = rawTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(60)
            val posMs = playerEngine.currentPosition.value
            val seq = screenshotSequence.incrementAndGet()
            val timestamp = System.currentTimeMillis()

            val fileName = "NVPlayerScreenshot_${sanitizedTitle}_${posMs}_${timestamp}_${seq}.png"
            val outputFile = File(dir, fileName)

            try {
                val success = withContext(NonCancellable + Dispatchers.IO) {
                    screenshotMutex.withLock {
                        playerEngine.takeScreenshot(outputFile)
                    }
                }

                if (!success || !outputFile.exists() || outputFile.length() == 0L) {
                    throw IllegalStateException("Screenshot file was not generated")
                }

                withContext(NonCancellable + Dispatchers.IO) {
                    MediaScannerConnection.scanFile(
                        application,
                        arrayOf(outputFile.absolutePath),
                        arrayOf("image/png")
                    ) { path, uri ->
                        Log.d(TAG, "Screenshot indexed into MediaStore: $path -> $uri")
                    }
                }

                Toast.makeText(application, "Screenshot saved to: ${outputFile.name}", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to take video screenshot", e)
                Toast.makeText(application, "Screenshot failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun enterFrameCaptureMode() {
        playerEngine.pause()
        previousMuteState = playerEngine.isMuted()
        playerEngine.setMute(true)
        playerEngine.setAmbientSuppression(true)

        val total = playerEngine.getEstimatedFrameCount()
        val current = playerEngine.getEstimatedFrameNumber()
        _totalFrames.value = total
        _currentFrame.value = current
        _isFrameCaptureMode.value = true
    }

    fun exitFrameCaptureMode() {
        playerEngine.setAmbientSuppression(false)
        playerEngine.setMute(previousMuteState)
        _isFrameCaptureMode.value = false
    }

    fun stepFrameForward() {
        playerEngine.stepFrameForward()
        _currentFrame.value = playerEngine.getEstimatedFrameNumber()
    }

    fun stepFrameBackward() {
        playerEngine.stepFrameBackward()
        _currentFrame.value = playerEngine.getEstimatedFrameNumber()
    }

    fun onFrameSliderScrubbing(targetFrame: Long) {
        _currentFrame.value = targetFrame
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastScrubTimeMs >= 150L) {
            lastScrubTimeMs = currentTime
            frameScrubJob?.cancel()
            frameScrubJob = scope.launch {
                playerEngine.seekToFrame(targetFrame)
            }
        }
    }

    fun onFrameSliderReleased(targetFrame: Long) {
        _currentFrame.value = targetFrame
        frameScrubJob?.cancel()
        frameScrubJob = scope.launch {
            playerEngine.seekToFrame(targetFrame)
        }
    }

    fun clear() {
        frameScrubJob?.cancel()
        frameScrubJob = null
        if (_isFrameCaptureMode.value) {
            _isFrameCaptureMode.value = false
            playerEngine.setAmbientSuppression(false)
        }
    }

    private fun applyEnhanceSettings(settings: PlaybackSettings) {
        val sat: Int
        val con: Int
        val bright: Int
        val gam: Int
        val hue: Int
        when (settings.enhanceMode) {
            EnhanceMode.OFF -> {
                sat = 0
                con = 0
                bright = 0
                gam = 0
                hue = 0
            }
            EnhanceMode.DEFAULT -> {
                sat = 25
                con = 8
                bright = 0
                gam = 3
                hue = 0
            }
            EnhanceMode.CUSTOM -> {
                sat = settings.enhanceSaturation
                con = settings.enhanceContrast
                bright = settings.enhanceBrightness
                gam = settings.enhanceGamma
                hue = settings.enhanceHue
            }
        }
        try {
            Log.d(TAG, "Applying enhance settings: mode=${settings.enhanceMode}, sat=$sat, con=$con, bright=$bright, gam=$gam, hue=$hue")
            playerEngine.setSmartEnhance(sat, con, bright, gam, hue)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply enhance settings", e)
        }
    }

    private fun getDisplayNameFromUri(context: Context, uri: Uri?): String? {
        if (uri == null) return null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val colIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        if (colIdx >= 0) {
                            val displayName = cursor.getString(colIdx)
                            if (!displayName.isNullOrBlank()) {
                                return displayName
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error querying display name from ContentResolver", e)
            }
        }
        val path = uri.path
        if (path != null) {
            val file = File(path)
            if (file.name.isNotBlank() && !file.name.all { it.isDigit() }) {
                return file.name
            }
        }
        val lastSegment = uri.lastPathSegment
        if (lastSegment != null && !lastSegment.all { it.isDigit() }) {
            return lastSegment
        }
        return null
    }

    private fun getPhysicalPathFromTreeUri(context: Context, uriString: String): String {
        if (!uriString.startsWith("content://")) {
            val extDir = Environment.getExternalStorageDirectory()
            val file = File(extDir, uriString)
            if (!file.exists()) {
                file.mkdirs()
            }
            return file.absolutePath
        }

        try {
            val uri = Uri.parse(uriString)
            if (uri.authority == "com.android.externalstorage.documents") {
                val docId = DocumentsContract.getTreeDocumentId(uri)
                val split = docId.split(":")
                if (split.size >= 2) {
                    val type = split[0]
                    val relativePath = split[1]
                    if ("primary".equals(type, ignoreCase = true)) {
                        val file = File(Environment.getExternalStorageDirectory(), relativePath)
                        if (!file.exists()) {
                            file.mkdirs()
                        }
                        return file.absolutePath
                    } else {
                        val extDirs = context.getExternalFilesDirs(null)
                        for (extDir in extDirs) {
                            if (extDir != null) {
                                val path = extDir.absolutePath
                                val index = path.indexOf("/Android/data")
                                if (index != -1) {
                                    val root = path.substring(0, index)
                                    val file = File(root, relativePath)
                                    if (!file.exists()) {
                                        file.mkdirs()
                                    }
                                    return file.absolutePath
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error resolving SAF URI: $uriString", e)
        }

        val defaultDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "Nosved Player/Screenshot"
        )
        if (!defaultDir.exists()) {
            defaultDir.mkdirs()
        }
        return defaultDir.absolutePath
    }

    private companion object {
        const val TAG = "VisualEffectsController"
    }
}
