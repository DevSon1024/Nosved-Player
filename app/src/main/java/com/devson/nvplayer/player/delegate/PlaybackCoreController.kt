package com.devson.nvplayer.player.delegate

import android.app.Application
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.devson.nvplayer.data.database.AppDatabase
import com.devson.nvplayer.data.database.WatchHistoryEntity
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.player.engine.PlayerEngine
import com.devson.nvplayer.player.engine.PlayerState
import com.devson.nvplayer.player.model.AspectMode
import com.devson.nvplayer.player.model.AudioDecoderMode
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.StereoMode
import com.devson.nvplayer.player.state.PreFetchedVideoMetadata
import com.devson.nvplayer.player.tracker.WatchTracker
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackCoreController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val playerEngine: PlayerEngine,
    private val settingsRepo: PlaybackSettingsRepository,
    private val watchTracker: WatchTracker,
    private val isVideoLoaded: () -> Boolean,
    private val currentUri: () -> Uri?,
    private val onSaveProgress: () -> Unit
) {
    @Volatile
    var lastSeekActionTimeMs: Long = 0L

    val networkSpeedBytesPerSec = MutableStateFlow(0L)
    val bufferDurationSeconds = MutableStateFlow(0.0)

    private val _isHwSupported = MutableStateFlow(true)
    val isHwSupported: StateFlow<Boolean> = _isHwSupported.asStateFlow()

    // Tracks whether the HW decoder was confirmed active at least once for the current video.
    // Prevents false fallback detection from the initial "no" value or end-of-file teardown.
    private var hwdecEverActiveForCurrentVideo = false

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _isDynamicSpeedActive = MutableStateFlow(false)
    val isDynamicSpeedActive: StateFlow<Boolean> = _isDynamicSpeedActive.asStateFlow()

    private val playerPrefs by lazy {
        application.getSharedPreferences("player_settings_prefs", Context.MODE_PRIVATE)
    }

    private val _savedBrightness = MutableStateFlow(0.5f)
    val savedBrightness: StateFlow<Float> = _savedBrightness.asStateFlow()

    private val _savedVolume = MutableStateFlow(-1)
    val savedVolume: StateFlow<Int> = _savedVolume.asStateFlow()

    private val _audioBoosterEnabled = MutableStateFlow(false)
    val audioBoosterEnabled: StateFlow<Boolean> = _audioBoosterEnabled.asStateFlow()

    private val _audioBoostVolume = MutableStateFlow(100)
    val audioBoostVolume: StateFlow<Int> = _audioBoostVolume.asStateFlow()

    private val _audioDelayMs = MutableStateFlow(0L)
    val audioDelayMs: StateFlow<Long> = _audioDelayMs.asStateFlow()

    init {
        val playbackSettings = settingsRepo.playbackSettingsFlow
        _savedBrightness.value = if (playbackSettings.value.saveBrightnessLevel) {
            playerPrefs.getFloat("brightness", -1.0f)
        } else {
            -1.0f
        }
        _savedVolume.value = playerPrefs.getInt("volume", -1)
        _audioBoosterEnabled.value = playerPrefs.getBoolean("audio_booster_enabled", false)
        _audioBoostVolume.value = playerPrefs.getInt("audio_boost_volume", 200)

        scope.launch {
            playbackSettings.collectLatest { settings ->
                if (!settings.saveBrightnessLevel) {
                    _savedBrightness.value = -1.0f
                } else if (_savedBrightness.value < 0f) {
                    _savedBrightness.value = playerPrefs.getFloat("brightness", -1.0f)
                }
            }
        }

        // Observe decoder and aspect mode changes from settings and apply immediately if video is active
        scope.launch {
            var lastDecoderMode: DecoderMode? = null
            var lastAudioDecoderMode: AudioDecoderMode? = null
            var lastAspectMode: AspectMode? = null
            playbackSettings.collect { settings ->
                if (lastDecoderMode != settings.decoderMode) {
                    lastDecoderMode = settings.decoderMode
                    if (isVideoLoaded()) {
                        Log.d(TAG, "Applying decoder change immediately: ${settings.decoderMode}")
                        playerEngine.setDecoder(settings.decoderMode)
                    }
                }
                if (lastAudioDecoderMode != settings.audioDecoderMode) {
                    lastAudioDecoderMode = settings.audioDecoderMode
                    if (isVideoLoaded()) {
                        Log.d(TAG, "Applying audio decoder change immediately: ${settings.audioDecoderMode}")
                        playerEngine.setAudioDecoder(settings.audioDecoderMode)
                        applySwAudioFeatures(settings)
                    }
                }
                if (lastAspectMode != settings.aspectMode) {
                    lastAspectMode = settings.aspectMode
                    if (isVideoLoaded()) {
                        Log.d(TAG, "Applying aspect mode change immediately: ${settings.aspectMode}")
                        playerEngine.setAspectMode(settings.aspectMode)
                    }
                }
            }
        }

        // Coroutine 1: Detect RUNTIME fallback (HW was active, then dropped to SW mid-playback).
        scope.launch {
            playerEngine.hwdecCurrent.collectLatest { actual ->
                val preferred = playbackSettings.value.decoderMode
                val preferredIsHw = preferred == DecoderMode.HW || preferred == DecoderMode.HW_PLUS

                if (preferredIsHw && actual != "no") {
                    if (!hwdecEverActiveForCurrentVideo) {
                        Log.d(TAG, "HW decoder confirmed active: $actual")
                        hwdecEverActiveForCurrentVideo = true
                    }
                    _isHwSupported.value = true
                } else if (preferredIsHw && actual == "no" && hwdecEverActiveForCurrentVideo) {
                    val state = playerEngine.playbackState.value
                    if (!isVideoLoaded() || state !is PlayerState.Playing) return@collectLatest

                    delay(1500L)

                    if (!isVideoLoaded()) return@collectLatest
                    if (playerEngine.playbackState.value !is PlayerState.Playing) return@collectLatest
                    if (playerEngine.hwdecCurrent.value != "no") return@collectLatest
                    val prefNow = playbackSettings.value.decoderMode
                    val prefNowIsHw = prefNow == DecoderMode.HW || prefNow == DecoderMode.HW_PLUS
                    if (!prefNowIsHw) return@collectLatest

                    Log.w(TAG, "Runtime HW->SW fallback detected after 1.5s confirmation.")
                    triggerSwFallback()
                }
            }
        }

        // Coroutine 2: Detect INITIAL failure (HW decoder never became active for this video).
        scope.launch {
            var prevState: PlayerState = PlayerState.Idle
            playerEngine.playbackState.collect { state ->
                if (state is PlayerState.Playing && prevState !is PlayerState.Playing) {
                    scope.launch {
                        delay(2500L)

                        if (!isVideoLoaded()) return@launch
                        if (hwdecEverActiveForCurrentVideo) return@launch
                        if (playerEngine.playbackState.value !is PlayerState.Playing) return@launch

                        val actual = playerEngine.hwdecCurrent.value
                        val preferred = playbackSettings.value.decoderMode
                        val preferredIsHw = preferred == DecoderMode.HW || preferred == DecoderMode.HW_PLUS

                        if (preferredIsHw && actual == "no") {
                            Log.w(TAG, "HW decoder never became active after 2.5s of playback. Marking unsupported.")
                            triggerSwFallback()
                        }
                    }
                }
                prevState = state
            }
        }

        // Coroutine 3: Active Decoder Health & Stutter Monitor.
        scope.launch {
            var lastEvaluatedUri: String? = null
            var hasFallenBackForCurrentVideo = false

            playerEngine.playbackState.collectLatest { state ->
                val uriStr = currentUri()?.toString()
                if (uriStr != lastEvaluatedUri) {
                    lastEvaluatedUri = uriStr
                    hasFallenBackForCurrentVideo = false
                }

                if (state !is PlayerState.Playing || hasFallenBackForCurrentVideo) return@collectLatest

                val preferred = playbackSettings.value.decoderMode
                val preferredIsHw = preferred == DecoderMode.HW || preferred == DecoderMode.HW_PLUS
                if (!preferredIsHw) return@collectLatest
                if (playerEngine.hwdecCurrent.value == "no") return@collectLatest

                delay(1200L)

                var sampleStartWallMs = SystemClock.uptimeMillis()
                var sampleStartPosMs = playerEngine.currentPosition.value
                var sampleStartDrops = playerEngine.frameDropCount.value + playerEngine.decoderFrameDropCount.value

                while (this@launch.isActive && isVideoLoaded() && playerEngine.playbackState.value is PlayerState.Playing && !hasFallenBackForCurrentVideo) {
                    delay(1500L)

                    if (!isVideoLoaded() || playerEngine.playbackState.value !is PlayerState.Playing) break
                    if (playerEngine.hwdecCurrent.value == "no") break

                    val now = SystemClock.uptimeMillis()
                    if (now - lastSeekActionTimeMs < 2000L) {
                        sampleStartWallMs = now
                        sampleStartPosMs = playerEngine.currentPosition.value
                        sampleStartDrops = playerEngine.frameDropCount.value + playerEngine.decoderFrameDropCount.value
                        continue
                    }

                    val totalDur = playerEngine.duration.value
                    val currentPos = playerEngine.currentPosition.value
                    if (totalDur > 0L && totalDur - currentPos < 1500L) break

                    val wallElapsed = now - sampleStartWallMs
                    if (wallElapsed >= 1500L) {
                        val posElapsed = currentPos - sampleStartPosMs
                        val speed = _playbackSpeed.value.coerceAtLeast(0.25f)
                        val expectedPosElapsed = (wallElapsed * speed).toLong()
                        val currentDrops = playerEngine.frameDropCount.value + playerEngine.decoderFrameDropCount.value
                        val newDrops = currentDrops - sampleStartDrops

                        val isSevereSlowdown = posElapsed >= 0 && posElapsed < (expectedPosElapsed * 0.40f)
                        val isExcessiveDrops = newDrops >= 15L

                        if (isSevereSlowdown || isExcessiveDrops) {
                            Log.w(
                                TAG,
                                "Hardware playback stutter/corrupt frames detected: wallElapsed=${wallElapsed}ms, posElapsed=${posElapsed}ms (expected=${expectedPosElapsed}ms), newDrops=$newDrops. Triggering SW fallback."
                            )
                            hasFallenBackForCurrentVideo = true
                            triggerSwFallback("Hardware playback stutter/corrupt frames detected. Switched to Software decoding.")
                            break
                        }

                        sampleStartWallMs = now
                        sampleStartPosMs = currentPos
                        sampleStartDrops = currentDrops
                    }
                }
            }
        }

        scope.launch {
            playerEngine.networkSpeedBytesPerSec.collect { speed ->
                networkSpeedBytesPerSec.value = speed
            }
        }
        scope.launch {
            playerEngine.bufferDurationSeconds.collect { buffer ->
                bufferDurationSeconds.value = buffer
            }
        }
    }

    fun resetForNewVideo() {
        _isHwSupported.value = true
        hwdecEverActiveForCurrentVideo = false
        lastSeekActionTimeMs = 0L
        resetAudioSyncForNewVideo()
    }

    fun applyOnVideoLoad(settings: PlaybackSettings) {
        // 1. Apply saved decoder setting BEFORE loadfile to prevent decoder teardown and re-creation
        playerEngine.setDecoder(settings.decoderMode)

        // 2. Set playback speed to customPlaybackSpeed preference value
        setPlaybackSpeed(settings.customPlaybackSpeed)

        // 3. Apply saved audio boost / volume
        if (_audioBoosterEnabled.value) {
            playerEngine.setMpvVolume(_audioBoostVolume.value.toDouble())
        } else {
            playerEngine.setMpvVolume(100.0)
        }

        // 4. Apply saved aspect mode
        playerEngine.setAspectMode(settings.aspectMode)
    }

    fun setDynamicSpeedActive(active: Boolean) {
        _isDynamicSpeedActive.value = active
    }

    fun saveBrightness(brightness: Float) {
        if (settingsRepo.playbackSettingsFlow.value.saveBrightnessLevel) {
            playerPrefs.edit().putFloat("brightness", brightness).apply()
            _savedBrightness.value = brightness
        }
    }

    fun saveVolume(volume: Int) {
        playerPrefs.edit().putInt("volume", volume).apply()
        _savedVolume.value = volume
    }

    fun toggleAudioBooster(enabled: Boolean) {
        _audioBoosterEnabled.value = enabled
        playerPrefs.edit().putBoolean("audio_booster_enabled", enabled).apply()
        if (enabled) {
            playerEngine.setMpvVolume(_audioBoostVolume.value.toDouble())
        } else {
            playerEngine.setMpvVolume(100.0)
        }
    }

    fun setAudioBoostVolume(volume: Int) {
        val clamped = volume.coerceIn(100, 200)
        _audioBoostVolume.value = clamped
        playerPrefs.edit().putInt("audio_boost_volume", clamped).apply()
        if (_audioBoosterEnabled.value) {
            playerEngine.setMpvVolume(clamped.toDouble())
        }
    }

    fun cycleAspectMode() {
        val current = settingsRepo.playbackSettingsFlow.value.aspectMode
        val nextMode = current.next()
        scope.launch {
            settingsRepo.updateAspectMode(nextMode)
        }
    }

    fun play() {
        if (playerEngine.playbackState.value is PlayerState.Ended) {
            seekTo(0L)
        }
        playerEngine.play()
    }

    fun pause() {
        playerEngine.pause()
        onSaveProgress()
        watchTracker.onPause(playerEngine.currentPosition.value)
    }

    fun togglePlayback() {
        if (playerEngine.playbackState.value is PlayerState.Ended) {
            seekTo(0L)
            play()
        } else {
            playerEngine.togglePlayback()
        }
    }

    fun seekTo(position: Long, precise: Boolean = true) {
        lastSeekActionTimeMs = SystemClock.uptimeMillis()
        watchTracker.onSeek(position)
        playerEngine.seekTo(position, precise)
    }

    fun setScrubbing(isScrubbing: Boolean) {
        if (!isScrubbing) {
            lastSeekActionTimeMs = SystemClock.uptimeMillis()
        }
        playerEngine.setScrubbing(isScrubbing)
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        playerEngine.setPlaybackSpeed(speed)
    }

    fun cycleAudio() {
        playerEngine.cycleAudio()
    }

    fun selectAudioTrack(id: Int) {
        playerEngine.selectAudioTrack(id)
    }

    fun toggleUseSwAudioDecoder(enabled: Boolean) {
        Log.d(TAG, "Toggling Use SW audio decoder: $enabled")
        scope.launch {
            settingsRepo.updateUseSwAudioDecoder(enabled)
        }
        playerEngine.setUseSwAudioDecoder(enabled)
        val settings = settingsRepo.playbackSettingsFlow.value
        if (enabled) {
            playerEngine.setAudioDelay(_audioDelayMs.value)
            playerEngine.setAvSyncEnabled(settings.avSyncEnabled)
            playerEngine.setStereoMode(settings.stereoMode, playerEngine.videoRotation.value)
        } else {
            playerEngine.setAudioDelay(0L)
            playerEngine.setAvSyncEnabled(true)
            playerEngine.setStereoMode(StereoMode.STEREO)
        }
    }

    fun setAudioDelay(delayMs: Long) {
        val settings = settingsRepo.playbackSettingsFlow.value
        if (!settings.useSwAudioDecoder) return
        val clamped = delayMs.coerceIn(-10_000L, 10_000L)
        _audioDelayMs.value = clamped
        playerEngine.setAudioDelay(clamped)
    }

    fun adjustAudioDelay(deltaMs: Long) {
        setAudioDelay(_audioDelayMs.value + deltaMs)
    }

    fun toggleAvSync(enabled: Boolean) {
        scope.launch {
            settingsRepo.updateAvSyncEnabled(enabled)
        }
        if (settingsRepo.playbackSettingsFlow.value.useSwAudioDecoder) {
            playerEngine.setAvSyncEnabled(enabled)
        }
    }

    fun setStereoMode(mode: StereoMode) {
        scope.launch {
            settingsRepo.updateStereoMode(mode)
        }
        if (settingsRepo.playbackSettingsFlow.value.useSwAudioDecoder) {
            playerEngine.setStereoMode(mode, playerEngine.videoRotation.value)
        }
    }

    private fun applySwAudioFeatures(settings: com.devson.nvplayer.data.repository.PlaybackSettings) {
        if (settings.useSwAudioDecoder) {
            playerEngine.setAudioDelay(_audioDelayMs.value)
            playerEngine.setAvSyncEnabled(settings.avSyncEnabled)
            playerEngine.setStereoMode(settings.stereoMode, playerEngine.videoRotation.value)
        } else {
            playerEngine.setAudioDelay(0L)
            playerEngine.setAvSyncEnabled(true)
            playerEngine.setStereoMode(StereoMode.STEREO)
        }
    }

    fun resetAudioSyncForNewVideo() {
        _audioDelayMs.value = 0L
        applySwAudioFeatures(settingsRepo.playbackSettingsFlow.value)
    }

    fun setAudioDecoderMode(mode: AudioDecoderMode) {
        Log.d(TAG, "Setting audio decoder mode: $mode")
        scope.launch {
            settingsRepo.updateAudioDecoderMode(mode)
        }
        playerEngine.setAudioDecoder(mode)
    }

    fun selectChapter(index: Int) {
        playerEngine.selectChapter(index)
    }

    fun toggleDataSaver(
        enabled: Boolean,
        isNetworkStream: Boolean,
        onResetPositionRestored: () -> Unit
    ) {
        scope.launch {
            settingsRepo.updateDataSaverEnabled(enabled)
            val uri = currentUri()
            if (uri != null && isNetworkStream) {
                val currentPos = playerEngine.currentPosition.value
                val isPlayingBefore = playerEngine.isPlaying.value

                Log.d(TAG, "Reloading stream with Data Saver = $enabled at pos: $currentPos")

                withContext(Dispatchers.IO) {
                    val dao = AppDatabase.getDatabase(application).watchHistoryDao()
                    val existing = dao.getHistory(uri.toString())
                    dao.insert(
                        WatchHistoryEntity(
                            uri = uri.toString(),
                            lastPositionMs = currentPos,
                            lastPlayedAt = System.currentTimeMillis(),
                            isNetworkStream = existing?.isNetworkStream ?: true,
                            videoTitle = existing?.videoTitle ?: playerEngine.mediaTitle.value
                        )
                    )
                }

                onResetPositionRestored()

                try {
                    val readaheadSecs = if (enabled) 60 else 300
                    val maxBytes = if (enabled) 50 * 1024 * 1024 else 400 * 1024 * 1024
                    MPVLib.setPropertyString("demuxer-readahead-secs", "$readaheadSecs")
                    MPVLib.setPropertyString("demuxer-max-bytes", "$maxBytes")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to update demuxer cache options dynamically", e)
                }

                playerEngine.loadVideo(uri)

                if (isPlayingBefore) {
                    playerEngine.play()
                }
            }
        }
    }

    fun cycleDecoder() {
        val currentMode = settingsRepo.playbackSettingsFlow.value.decoderMode
        var nextMode = currentMode.next()
        if (!_isHwSupported.value && (nextMode == DecoderMode.HW || nextMode == DecoderMode.HW_PLUS)) {
            nextMode = DecoderMode.SW
            Toast.makeText(application, "HW skipped (Unsupported)", Toast.LENGTH_SHORT).show()
        }
        if (nextMode == DecoderMode.SW) {
            hwdecEverActiveForCurrentVideo = false
        }
        playerEngine.setDecoder(nextMode)
        scope.launch {
            settingsRepo.updateDecoderMode(nextMode)
        }
    }

    fun updateDecoderMode(mode: DecoderMode) {
        if (!_isHwSupported.value && (mode == DecoderMode.HW || mode == DecoderMode.HW_PLUS)) {
            Toast.makeText(
                application,
                "Hardware decoding not supported for this video",
                Toast.LENGTH_LONG
            ).show()
            scope.launch {
                settingsRepo.updateDecoderMode(DecoderMode.SW)
            }
        } else {
            if (mode == DecoderMode.SW) {
                hwdecEverActiveForCurrentVideo = false
            }
            scope.launch {
                settingsRepo.updateDecoderMode(mode)
            }
        }
    }

    fun updateCustomPlaybackSpeed(speed: Float) {
        scope.launch {
            settingsRepo.updateCustomPlaybackSpeed(speed)
            setPlaybackSpeed(speed)
        }
    }

    fun updateIsBottomLayoutEnabled(enabled: Boolean) {
        scope.launch {
            settingsRepo.updateIsBottomLayoutEnabled(enabled)
        }
    }

    fun updateShowControlGradients(show: Boolean) {
        scope.launch {
            settingsRepo.updateShowControlGradients(show)
        }
    }

    fun updateTapAndHoldSpeed(speed: Float) {
        scope.launch {
            settingsRepo.updateTapAndHoldSpeed(speed)
        }
    }

    fun updateDoubleTapSeekDuration(durationMs: Long) {
        scope.launch {
            settingsRepo.updateDoubleTapSeekDuration(durationMs)
        }
    }

    suspend fun preFetchVideoMetadata(uri: Uri): PreFetchedVideoMetadata = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(application, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            PreFetchedVideoMetadata(width, height, rotation)
        } catch (e: Exception) {
            Log.e(TAG, "Error pre-fetching video metadata: ${e.localizedMessage}")
            PreFetchedVideoMetadata(0, 0, 0)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    private suspend fun triggerSwFallback(customMessage: String? = null) {
        val wasHwSupported = _isHwSupported.value
        _isHwSupported.value = false
        playerEngine.setDecoder(DecoderMode.SW)
        if (wasHwSupported) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    application,
                    customMessage ?: "Hardware decoding is not supported for this video. Falling back to Software decoding.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private companion object {
        const val TAG = "PlaybackCoreController"
    }
}
