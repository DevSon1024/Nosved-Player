package com.devson.nvplayer.player.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.devson.nvplayer.data.repository.AmbientBlurStyle
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.player.model.AspectMode
import com.devson.nvplayer.player.model.AudioDecoderMode
import com.devson.nvplayer.player.model.StereoMode
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.HdrType
import com.devson.nvplayer.player.model.TrackInfo
import com.devson.nvplayer.util.DeviceCapabilityHelper
import com.devson.nvplayer.util.PerfTracer
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class MPVPlayerEngine(private val context: Context) : PlayerEngine, MPVLib.EventObserver {

    companion object {
        private const val TAG = "MPVPlayerEngine"

        @Volatile
        var isInitialized = false

        @Volatile
        var activeInstance: MPVPlayerEngine? = null

        fun isAviPathOrName(pathOrUriString: String): Boolean {
            val lower = pathOrUriString.lowercase()
            return lower.endsWith(".avi") ||
                lower.contains(".avi?") ||
                lower.contains(".avi#") ||
                lower.contains(".avi/") ||
                lower.contains(".avi&")
        }

        fun isKnownNonAviPathOrName(pathOrUriString: String): Boolean {
            val lower = pathOrUriString.lowercase()
            return lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                lower.endsWith(".webm") || lower.endsWith(".mov") ||
                lower.endsWith(".ts") || lower.endsWith(".flv") ||
                lower.endsWith(".3gp") || lower.endsWith(".m4v") ||
                lower.endsWith(".wmv") || lower.endsWith(".mpg") ||
                lower.endsWith(".mpeg") || lower.endsWith(".m4a") ||
                lower.endsWith(".mp3") || lower.endsWith(".opus") ||
                lower.endsWith(".aac") || lower.endsWith(".flac")
        }

        fun isAviHeader(headerBytes: ByteArray): Boolean {
            if (headerBytes.size < 12) return false
            val isRiff = headerBytes[0] == 'R'.code.toByte() &&
                headerBytes[1] == 'I'.code.toByte() &&
                headerBytes[2] == 'F'.code.toByte() &&
                headerBytes[3] == 'F'.code.toByte()
            val isAvi = headerBytes[8] == 'A'.code.toByte() &&
                headerBytes[9] == 'V'.code.toByte() &&
                headerBytes[10] == 'I'.code.toByte() &&
                headerBytes[11] == ' '.code.toByte()
            return isRiff && isAvi
        }
    }

    private val settingsRepo = PlaybackSettingsRepository(context)
    private val configBridge = MPVConfigBridge(context)

    private var loadStartTimeMs: Long = 0L
    private var currentLoadingUri: String = ""

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    override val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    override val duration: StateFlow<Long> = _duration.asStateFlow()

    private val loadGeneration = AtomicInteger(0)

    @Volatile
    private var activeLoadedGeneration: Int = -1

    private val _seekbarState = MutableStateFlow(SeekbarState())
    override val seekbarState: StateFlow<SeekbarState> = _seekbarState.asStateFlow()

    private val _playbackState = MutableStateFlow<PlayerState>(PlayerState.Idle)
    override val playbackState: StateFlow<PlayerState> = _playbackState.asStateFlow()

    private val _videoWidth = MutableStateFlow(0L)
    override val videoWidth: StateFlow<Long> = _videoWidth.asStateFlow()

    private val _videoHeight = MutableStateFlow(0L)
    override val videoHeight: StateFlow<Long> = _videoHeight.asStateFlow()

    private val _videoRotation = MutableStateFlow(0L)
    override val videoRotation: StateFlow<Long> = _videoRotation.asStateFlow()

    private val _currentSubtitleText = MutableStateFlow("")
    override val currentSubtitleText: StateFlow<String> = _currentSubtitleText.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    override val subtitleTracks: StateFlow<List<TrackInfo>> = _subtitleTracks.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    override val audioTracks: StateFlow<List<TrackInfo>> = _audioTracks.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterInfo>>(emptyList())
    override val chapters: StateFlow<List<ChapterInfo>> = _chapters.asStateFlow()

    private val _hwdecCurrent = MutableStateFlow("no")
    override val hwdecCurrent: StateFlow<String> = _hwdecCurrent.asStateFlow()

    private var requestedAudioDecoderMode: AudioDecoderMode = AudioDecoderMode.AUTOMATIC
    private val _audioDecoderMode = MutableStateFlow(AudioDecoderMode.AUTOMATIC)
    override val audioDecoderMode: StateFlow<AudioDecoderMode> = _audioDecoderMode.asStateFlow()

    private val _activeAudioDecoder = MutableStateFlow("")
    override val activeAudioDecoder: StateFlow<String> = _activeAudioDecoder.asStateFlow()

    private val _audioDecoderError = MutableStateFlow<String?>(null)
    override val audioDecoderError: StateFlow<String?> = _audioDecoderError.asStateFlow()

    private val _networkSpeedBytesPerSec = MutableStateFlow(0L)
    override val networkSpeedBytesPerSec: StateFlow<Long> = _networkSpeedBytesPerSec.asStateFlow()

    private val _bufferDurationSeconds = MutableStateFlow(0.0)
    override val bufferDurationSeconds: StateFlow<Double> = _bufferDurationSeconds.asStateFlow()

    private val _bufferedPosition = MutableStateFlow(0L)
    override val bufferedPosition: StateFlow<Long> = _bufferedPosition.asStateFlow()

    private val _mediaTitle = MutableStateFlow("")
    override val mediaTitle: StateFlow<String> = _mediaTitle.asStateFlow()

    private val _hdrType = MutableStateFlow(HdrType.NONE)
    override val hdrType: StateFlow<HdrType> = _hdrType.asStateFlow()

    private val _frameDropCount = MutableStateFlow(0L)
    override val frameDropCount: StateFlow<Long> = _frameDropCount.asStateFlow()

    private val _decoderFrameDropCount = MutableStateFlow(0L)
    override val decoderFrameDropCount: StateFlow<Long> = _decoderFrameDropCount.asStateFlow()

    private val _isFirstFrameRendered = MutableStateFlow(false)
    override val isFirstFrameRendered: StateFlow<Boolean> = _isFirstFrameRendered.asStateFlow()

    private var lastTimePosDispatchMs = 0L

    @Volatile
    private var isScrubbingOrSeeking = false

    // HDR property cache to eliminate redundant JNI calls
    private var cachedGamma: String? = null
    private var cachedColormatrix: String? = null
    private var cachedPrimaries: String? = null
    private var cachedSigPeak: Double = 0.0
    private var cachedPixelFormat: String? = null

    // Audio decoder property cache
    private var cachedAudioCodecName: String = ""
    private var cachedAudioCodecDesc: String = ""

    // EOF tracking to avoid JNI getPropertyBoolean on pause
    private var isEofReached = false

    private var requestedDecoderMode: DecoderMode = DecoderMode.HW
    private var isSoftwareSubActive: Boolean = false
    private var areFiltersOrShadersActive: Boolean = false

    private val shaderBridge = MPVShaderBridge(
        context = context,
        videoWidthProvider = { _videoWidth.value },
        videoHeightProvider = { _videoHeight.value },
        videoRotationProvider = { _videoRotation.value },
        onFilterStateChanged = { _, _ -> checkAndUpdateFilterState() }
    )

    private val trackBridge = MPVTrackBridge(
        settingsRepo = settingsRepo,
        subtitleTracksFlow = _subtitleTracks,
        audioTracksFlow = _audioTracks,
        chaptersFlow = _chapters,
        currentSubtitleTextFlow = _currentSubtitleText,
        onApplyEffectiveAudioDecoder = { applyEffectiveAudioDecoder() },
        onUpdateActiveAudioDecoderInfo = { updateActiveAudioDecoderInfo() },
        onSoftwareSubActiveChanged = { active ->
            isSoftwareSubActive = active
            checkAndUpdateFilterState()
        }
    )

    init {
        PerfTracer.markMpvInitStart()
        PerfTracer.traceSection("MPVPlayerEngine.init") {
            try {
                if (isInitialized) {
                    Log.w(TAG, "MPVLib already initialized - destroying old instance before re-init")
                    activeInstance?.let { oldInstance ->
                        try {
                            MPVLib.removeObserver(oldInstance)
                        } catch (_: Exception) {}
                    }
                    MPVLib.destroy()
                    isInitialized = false
                }

                Log.d(TAG, "Initializing MPVLib instance")
                MPVLib.create(context.applicationContext)

                configBridge.applyInitialOptions()

                val settings = settingsRepo.playbackSettingsFlow.value

                MPVLib.init()
                isInitialized = true
                activeInstance = this

                MPVLib.addObserver(this)

                MPVLib.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
                MPVLib.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
                MPVLib.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
                MPVLib.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)

                MPVLib.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                MPVLib.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                MPVLib.observeProperty("video-params/rotate", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                MPVLib.observeProperty("osd-width", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                MPVLib.observeProperty("osd-height", MPVLib.MpvFormat.MPV_FORMAT_INT64)

                MPVLib.observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("media-title", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("hwdec-current", MPVLib.MpvFormat.MPV_FORMAT_STRING)

                MPVLib.observeProperty("audio-codec-name", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("audio-codec", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("aid", MPVLib.MpvFormat.MPV_FORMAT_INT64)

                MPVLib.observeProperty("video-params/gamma", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("video-params/colormatrix", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("video-params/primaries", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                MPVLib.observeProperty("video-params/sig-peak", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
                MPVLib.observeProperty("video-params/pixelformat", MPVLib.MpvFormat.MPV_FORMAT_STRING)

                MPVLib.observeProperty("frame-drop-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                MPVLib.observeProperty("decoder-frame-drop-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)

                MPVLib.observeProperty("cache-speed", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                MPVLib.observeProperty("demux-cache-duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
                MPVLib.setOptionString("glsl-shaders", "")
                MPVLib.setPropertyString("glsl-shaders", "")
                MPVLib.setPropertyDouble("video-scale-x", 1.0)
                MPVLib.setPropertyDouble("video-scale-y", 1.0)
                MPVLib.setPropertyString("sub-visibility", "yes")
                MPVLib.setPropertyString("secondary-sid", "no")

                val initialAudioDecoder = settings.audioDecoderMode
                requestedAudioDecoderMode = initialAudioDecoder
                _audioDecoderMode.value = initialAudioDecoder
                applyEffectiveAudioDecoder()

                Log.d(TAG, "MPVLib initialized successfully")
                PerfTracer.markMpvInitEnd()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize MPVLib", e)
                _playbackState.value = PlayerState.Error("Initialization error: ${e.localizedMessage}")
            }
        }
    }

    fun isAviMedia(uri: Uri, displayName: String? = null, filePath: String? = null): Boolean {
        if (displayName != null) {
            if (isAviPathOrName(displayName)) return true
            if (isKnownNonAviPathOrName(displayName)) return false
        }
        if (filePath != null) {
            if (isAviPathOrName(filePath)) return true
            if (isKnownNonAviPathOrName(filePath)) return false
        }
        val uriStr = uri.toString()
        if (isAviPathOrName(uriStr)) return true
        if (isKnownNonAviPathOrName(uriStr)) return false

        val path = uri.path
        if (path != null) {
            if (isAviPathOrName(path)) return true
            if (isKnownNonAviPathOrName(path)) return false
        }
        val lastSegment = uri.lastPathSegment
        if (lastSegment != null) {
            if (isAviPathOrName(lastSegment)) return true
            if (isKnownNonAviPathOrName(lastSegment)) return false
        }

        if (uri.scheme == "content") {
            try {
                val mime = context.contentResolver.getType(uri)?.lowercase()
                if (mime != null) {
                    if (mime.contains("avi") || mime.contains("msvideo")) return true
                    if (mime.startsWith("video/")) return false
                }
            } catch (_: Exception) {}
        }
        return false
    }

    override fun prepareMediaSession(mediaId: String) {
        val gen = loadGeneration.incrementAndGet()
        activeLoadedGeneration = -1
        _seekbarState.value = SeekbarState(
            mediaId = "$mediaId#$gen",
            positionMs = 0L,
            durationMs = 0L,
            isMediaLoaded = false
        )
        resetInternalPlaybackProperties()
    }

    override fun resetMediaState() {
        val gen = loadGeneration.incrementAndGet()
        activeLoadedGeneration = -1
        _seekbarState.value = SeekbarState(
            mediaId = "reset#$gen",
            positionMs = 0L,
            durationMs = 0L,
            isMediaLoaded = false
        )
        resetInternalPlaybackProperties()
    }

    private fun resetInternalPlaybackProperties() {
        _playbackState.value = PlayerState.Idle
        _isPlaying.value = false
        _currentPosition.value = 0L
        _duration.value = 0L
        _bufferedPosition.value = 0L
        _isFirstFrameRendered.value = false
        _mediaTitle.value = ""
    }

    override fun loadVideo(uri: Uri, isAviHint: Boolean?) {
        loadStartTimeMs = System.currentTimeMillis()
        val uriString = uri.toString()
        currentLoadingUri = uriString
        val gen = loadGeneration.incrementAndGet()
        activeLoadedGeneration = -1
        _seekbarState.value = SeekbarState(
            mediaId = "$uriString#$gen",
            positionMs = 0L,
            durationMs = 0L,
            isMediaLoaded = false
        )
        Log.d(TAG, "[TIMING] loadVideo started for: $uriString (gen=$gen) at $loadStartTimeMs")

        _playbackState.value = PlayerState.Loading
        _mediaTitle.value = ""
        _currentPosition.value = 0L
        _duration.value = 0L
        _videoWidth.value = 0L
        _videoHeight.value = 0L
        _videoRotation.value = 0L
        _chapters.value = emptyList()
        _networkSpeedBytesPerSec.value = 0L
        _bufferDurationSeconds.value = 0.0
        _bufferedPosition.value = 0L
        _hdrType.value = HdrType.NONE
        _frameDropCount.value = 0L
        _decoderFrameDropCount.value = 0L
        _isFirstFrameRendered.value = false
        _subtitleTracks.value = emptyList()
        _audioTracks.value = emptyList()
        trackBridge.resetForNewVideo()

        cachedGamma = null
        cachedColormatrix = null
        cachedPrimaries = null
        cachedSigPeak = 0.0
        cachedPixelFormat = null
        cachedAudioCodecName = ""
        cachedAudioCodecDesc = ""
        isEofReached = false

        val isAvi = isAviHint ?: isAviMedia(uri)
        if (isAvi) {
            Log.d(TAG, "Enabling optimized fast path for AVI container: probe-info=no, analyzeduration=0, probesize=32768")
            try { MPVLib.setPropertyString("demuxer-lavf-probe-info", "no") } catch (e: Exception) { Log.w(TAG, "Failed to set demuxer-lavf-probe-info", e) }
            try { MPVLib.setPropertyString("demuxer-lavf-analyzeduration", "0") } catch (e: Exception) { Log.w(TAG, "Failed to set demuxer-lavf-analyzeduration", e) }
            try { MPVLib.setPropertyString("demuxer-lavf-probesize", "32768") } catch (e: Exception) { Log.w(TAG, "Failed to set demuxer-lavf-probesize", e) }
        } else {
            try { MPVLib.setPropertyString("demuxer-lavf-probe-info", configBridge.baseProbeInfo) } catch (_: Exception) {}
            try { MPVLib.setPropertyString("demuxer-lavf-analyzeduration", configBridge.baseAnalyzeDuration) } catch (_: Exception) {}
            try { MPVLib.setPropertyString("demuxer-lavf-probesize", configBridge.baseProbeSize) } catch (_: Exception) {}
        }

        val isLowRam = DeviceCapabilityHelper.isLowRamDevice(context)
        try {
            if (isLowRam) {
                MPVLib.setPropertyString("demuxer-max-bytes", "16MiB")
                MPVLib.setPropertyString("demuxer-max-back-bytes", "8MiB")
                MPVLib.setPropertyString("hr-seek", "no")
            } else {
                MPVLib.setPropertyString("demuxer-max-bytes", "64MiB")
                MPVLib.setPropertyString("demuxer-max-back-bytes", "32MiB")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply hardware-aware demuxer configuration", e)
        }
        applyEffectiveDecoder()
        applyEffectiveAudioDecoder()
        _audioDecoderError.value = null

        try {
            val loadfileStart = System.currentTimeMillis()
            val loadTarget = if (uri.scheme == "file") (uri.path ?: uriString) else uriString
            PerfTracer.markMpvLoadfileInvoked()
            MPVLib.command("loadfile", loadTarget)
            Log.d(TAG, "[TIMING] loadfile command dispatched in ${System.currentTimeMillis() - loadfileStart}ms")
            MPVLib.setPropertyBoolean("pause", false)
            MPVLib.setPropertyString("secondary-sid", "no")
            val settings = settingsRepo.playbackSettingsFlow.value
            setAmbientMode(settings.isAmbientModeEnabled, settings.ambientBlurStyle)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load file via MPVLib", e)
            _playbackState.value = PlayerState.Error("Load error: ${e.localizedMessage}")
        }
    }

    override fun play() {
        try {
            MPVLib.setPropertyBoolean("pause", false)
            _isPlaying.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resume playback", e)
        }
    }

    override fun pause() {
        try {
            MPVLib.setPropertyBoolean("pause", true)
            _isPlaying.value = false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pause playback", e)
        }
    }

    override fun togglePlayback() {
        try {
            val isCurrentlyPaused = MPVLib.getPropertyBoolean("pause") ?: false
            MPVLib.setPropertyBoolean("pause", !isCurrentlyPaused)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle playback", e)
        }
    }

    override fun seekTo(position: Long, precise: Boolean) {
        lastTimePosDispatchMs = SystemClock.uptimeMillis()
        _currentPosition.value = position
        val seconds = position / 1000.0
        val isLowRam = DeviceCapabilityHelper.isLowRamDevice(context)
        val usePrecise = precise && !isLowRam
        Log.d(TAG, "Seeking to position: $position ms ($seconds s), precise: $usePrecise (isLowRam=$isLowRam)")
        try {
            val mode = if (usePrecise) "absolute+exact" else "absolute+keyframes"
            MPVLib.command("seek", seconds.toString(), mode)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to seek to position", e)
        }
    }

    override fun setScrubbing(isScrubbing: Boolean) {
        isScrubbingOrSeeking = isScrubbing
        if (!isScrubbing) {
            lastTimePosDispatchMs = 0L
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        Log.d(TAG, "Setting playback speed to: $speed")
        try {
            MPVLib.setPropertyDouble("speed", speed.toDouble())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set playback speed", e)
        }
    }

    override fun cycleSubtitle() = trackBridge.cycleSubtitle()

    override fun cycleAudio() = trackBridge.cycleAudio()

    override fun selectSubtitleTrack(id: Int) = trackBridge.selectSubtitleTrack(id)

    override fun addExternalSubtitle(path: String, select: Boolean) = trackBridge.addExternalSubtitle(path, select)

    override fun selectAudioTrack(id: Int) = trackBridge.selectAudioTrack(id)

    override fun selectChapter(index: Int) = trackBridge.selectChapter(index)

    override fun setSubtitleDelay(delayMs: Long) = trackBridge.setSubtitleDelay(delayMs)

    override fun setSubtitleStyle(scale: Float, font: String, bold: Boolean) =
        trackBridge.setSubtitleStyle(scale, font, bold)

    override fun setSubtitleVerticalOffset(offset: Float) = trackBridge.setSubtitleVerticalOffset(offset)

    override fun applySubtitleSettings(settings: PlaybackSettings) = trackBridge.applySubtitleSettings(settings)

    override fun seekNextSubtitle() = trackBridge.seekNextSubtitle()

    override fun seekPrevSubtitle() = trackBridge.seekPrevSubtitle()

    override fun setAudioBoost(boost: Boolean) {
        Log.d(TAG, "Setting audio boost: $boost")
        try {
            val volumeValue = if (boost) 200.0 else 100.0
            MPVLib.setPropertyDouble("volume", volumeValue)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set audio boost property", e)
        }
    }

    override fun setMpvVolume(volume: Double) {
        Log.d(TAG, "Setting MPV volume: $volume")
        try {
            MPVLib.setPropertyDouble("volume", volume)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set MPV volume", e)
        }
    }

    override fun setDecoder(mode: DecoderMode) {
        PerfTracer.markDecoderConfigStart()
        Log.d(TAG, "Setting decoder mode request: ${mode.displayName} (${mode.value})")
        requestedDecoderMode = mode
        applyEffectiveDecoder()
        PerfTracer.markDecoderConfigEnd(mode.name)
    }

    override fun setSmartEnhance(saturation: Int, contrast: Int, brightness: Int, gamma: Int, hue: Int) =
        shaderBridge.setSmartEnhance(saturation, contrast, brightness, gamma, hue)

    private fun checkAndUpdateFilterState() {
        val active = shaderBridge.isSmartEnhanceActive || shaderBridge.isAmbientShaderActive
        if (areFiltersOrShadersActive != active) {
            areFiltersOrShadersActive = active
            applyEffectiveDecoder()
        }
    }

    private fun applyEffectiveDecoder() {
        val targetHwdec = when (requestedDecoderMode) {
            DecoderMode.SW -> "no"
            DecoderMode.HW_PLUS -> "mediacodec-copy"
            DecoderMode.HW -> {
                if (areFiltersOrShadersActive) "mediacodec-copy" else "mediacodec"
            }
        }
        Log.d(TAG, "Applying effective hwdec: $targetHwdec (requested: ${requestedDecoderMode.displayName}, filtersActive: $areFiltersOrShadersActive)")
        try {
            MPVLib.setPropertyString("hwdec", targetHwdec)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set effective hwdec to $targetHwdec", e)
        }
    }

    override fun setAudioDecoder(mode: AudioDecoderMode) {
        Log.d(TAG, "Setting audio decoder mode request: ${mode.displayName} (${mode.id})")
        requestedAudioDecoderMode = mode
        _audioDecoderMode.value = mode
        applyEffectiveAudioDecoder()
        if (_playbackState.value is PlayerState.Playing || _playbackState.value is PlayerState.Paused) {
            try {
                MPVLib.command("audio-reload")
            } catch (e: Exception) {
                Log.w(TAG, "audio-reload command failed, falling back to aid refresh", e)
                try {
                    val currentAid = MPVLib.getPropertyInt("aid") ?: 1
                    if (currentAid > 0) {
                        MPVLib.setPropertyInt("aid", currentAid)
                    }
                } catch (ex: Exception) {
                    Log.e(TAG, "Failed to refresh aid", ex)
                }
            }
        }
        updateActiveAudioDecoderInfo()
    }

    override fun setUseSwAudioDecoder(enabled: Boolean) {
        setAudioDecoder(if (enabled) AudioDecoderMode.SOFTWARE else AudioDecoderMode.AUTOMATIC)
    }

    override fun setAudioDelay(delayMs: Long) {
        if (!isInitialized) return
        try {
            MPVLib.setPropertyDouble("audio-delay", delayMs / 1000.0)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set audio-delay to ${delayMs}ms", e)
        }
    }

    override fun setAvSyncEnabled(enabled: Boolean) {
        if (!isInitialized) return
        try {
            val mode = if (enabled) "audio" else "desync"
            MPVLib.setPropertyString("video-sync", mode)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set video-sync mode", e)
        }
    }

    override fun setStereoMode(mode: StereoMode, videoRotation: Long) {
        if (!isInitialized) return
        try {
            val filter = when (mode) {
                StereoMode.STEREO -> ""
                StereoMode.MONO -> "lavfi=[pan=mono|c0=0.5*c0+0.5*c1]"
                StereoMode.REVERSE_STEREO -> "lavfi=[pan=stereo|c0=c1|c1=c0]"
                StereoMode.AUTO_REVERSE_STEREO -> {
                    if (videoRotation == 180L) "lavfi=[pan=stereo|c0=c1|c1=c0]" else ""
                }
            }
            MPVLib.setPropertyString("af", filter)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set stereo mode $mode", e)
        }
    }

    private fun applyEffectiveAudioDecoder() {
        val targetAd = when (requestedAudioDecoderMode) {
            AudioDecoderMode.SOFTWARE -> "lavc:*"
            AudioDecoderMode.AUTOMATIC -> "all"
        }
        Log.d(TAG, "Applying effective audio decoder 'ad': $targetAd (requested: ${requestedAudioDecoderMode.displayName})")
        try {
            MPVLib.setPropertyString("ad", targetAd)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set audio decoder property 'ad' to $targetAd", e)
        }
    }

    private fun updateActiveAudioDecoderInfo() {
        try {
            val codecName = cachedAudioCodecName.ifEmpty {
                MPVLib.getPropertyString("audio-codec-name") ?: ""
            }
            val codecDesc = cachedAudioCodecDesc.ifEmpty {
                MPVLib.getPropertyString("audio-codec") ?: ""
            }
            val currentAid = MPVLib.getPropertyInt("aid") ?: -1

            if (currentAid <= 0 || (codecName.isEmpty() && codecDesc.isEmpty())) {
                val hasAudioTracks = _audioTracks.value.any { it.id != -1 }
                if (currentAid <= 0 && hasAudioTracks) {
                    _audioDecoderError.value = null
                    if (_activeAudioDecoder.value != "Audio Disabled") {
                        _activeAudioDecoder.value = "Audio Disabled"
                    }
                    return
                }
                if (hasAudioTracks && (_playbackState.value is PlayerState.Playing || _playbackState.value is PlayerState.Paused)) {
                    if (requestedAudioDecoderMode == AudioDecoderMode.SOFTWARE) {
                        _audioDecoderError.value = "Software audio decoder failed or codec unsupported"
                        if (_activeAudioDecoder.value != "SW Decoder Unavailable") {
                            _activeAudioDecoder.value = "SW Decoder Unavailable"
                        }
                    } else {
                        _audioDecoderError.value = null
                        if (_activeAudioDecoder.value != "Unavailable") {
                            _activeAudioDecoder.value = "Unavailable"
                        }
                    }
                } else {
                    _audioDecoderError.value = null
                    val fallback = if (!hasAudioTracks) "No Audio Track" else ""
                    if (_activeAudioDecoder.value != fallback) {
                        _activeAudioDecoder.value = fallback
                    }
                }
                return
            }

            val displayCodec = if (codecName.isNotEmpty()) codecName.uppercase() else codecDesc
            val isSwMode = requestedAudioDecoderMode == AudioDecoderMode.SOFTWARE

            val activeDesc = if (isSwMode) {
                "SW (FFmpeg) • $displayCodec"
            } else {
                "Auto • $displayCodec"
            }

            _audioDecoderError.value = null
            if (_activeAudioDecoder.value != activeDesc) {
                _activeAudioDecoder.value = activeDesc
                Log.d(TAG, "Active audio decoder updated: $activeDesc (codec=$codecName)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying audio decoder info", e)
        }
    }

    @Suppress("DEPRECATION")
    override fun trimMemory(level: Int) {
        if (!isInitialized) return
        Log.w(TAG, "trimMemory called with level: $level")
        try {
            val isCritical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE

            MPVLib.setPropertyString("demuxer-max-back-bytes", "0")

            val maxBytes = if (isCritical) "8MiB" else "16MiB"
            val readaheadSecs = if (isCritical) "10" else "20"
            MPVLib.setPropertyString("demuxer-max-bytes", maxBytes)
            MPVLib.setPropertyString("demuxer-readahead-secs", readaheadSecs)

            val restoreBackBytes = if (isCritical) "1MiB" else "4MiB"
            MPVLib.setPropertyString("demuxer-max-back-bytes", restoreBackBytes)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to trim MPV memory", e)
        }
    }

    override fun setAspectMode(mode: AspectMode) {
        Log.d(TAG, "Setting aspect mode to: ${mode.name}")
        try {
            when (mode) {
                AspectMode.FIT -> {
                    MPVLib.setPropertyString("keepaspect", "yes")
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyString("video-unscaled", "no")
                }
                AspectMode.STRETCH -> {
                    MPVLib.setPropertyString("keepaspect", "no")
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyString("video-unscaled", "no")
                }
                AspectMode.CROP -> {
                    MPVLib.setPropertyString("keepaspect", "yes")
                    MPVLib.setPropertyDouble("panscan", 1.0)
                    MPVLib.setPropertyString("video-unscaled", "no")
                }
                AspectMode.ORIGINAL -> {
                    MPVLib.setPropertyString("keepaspect", "yes")
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyString("video-unscaled", "yes")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set aspect mode", e)
        }
    }

    override fun setVideoTrackEnabled(enabled: Boolean) {
        Log.d(TAG, "Setting video track enabled: $enabled")
        try {
            MPVLib.setPropertyString("vid", if (enabled) "auto" else "no")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set video track enabled", e)
        }
    }

    override fun stepFrameForward() {
        try {
            Log.d(TAG, "Stepping frame forward")
            MPVLib.command("frame-step")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to step frame forward", e)
        }
    }

    override fun stepFrameBackward() {
        try {
            Log.d(TAG, "Stepping frame backward")
            MPVLib.command("frame-back-step")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to step frame backward", e)
        }
    }

    override fun setMute(isMuted: Boolean) {
        try {
            MPVLib.setPropertyBoolean("mute", isMuted)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set mute state", e)
        }
    }

    override fun isMuted(): Boolean {
        return try {
            MPVLib.getPropertyBoolean("mute") ?: false
        } catch (_: Exception) {
            false
        }
    }

    override fun getEstimatedFrameCount(): Long {
        try {
            val count = MPVLib.getPropertyInt("estimated-frame-count")
            if (count != null && count > 0) {
                return count.toLong()
            }
            val fps = getFps()
            val durSec = duration.value / 1000.0
            if (fps > 0.0 && durSec > 0.0) {
                return (durSec * fps).toLong()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get estimated frame count", e)
        }
        return 0L
    }

    override fun getEstimatedFrameNumber(): Long {
        try {
            val num = MPVLib.getPropertyInt("estimated-frame-number")
            if (num != null && num >= 0) {
                return num.toLong()
            }
            val fps = getFps()
            val posSec = currentPosition.value / 1000.0
            if (fps > 0.0 && posSec >= 0.0) {
                return (posSec * fps).toLong()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get estimated frame number", e)
        }
        return 0L
    }

    private fun getFps(): Double {
        try {
            val fps = MPVLib.getPropertyDouble("container-fps")
                ?: MPVLib.getPropertyDouble("fps")
            if (fps != null && fps > 0.0) {
                return fps
            }
        } catch (_: Exception) {}
        return 24.0
    }

    override fun seekToFrame(targetFrame: Long) {
        try {
            val fps = getFps()
            if (fps > 0.0) {
                val targetTimeSec = targetFrame / fps
                Log.d(TAG, "Seeking to frame $targetFrame at time $targetTimeSec s (fps=$fps)")
                MPVLib.command("seek", targetTimeSec.toString(), "absolute+exact")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to seek to frame $targetFrame", e)
        }
    }

    override fun takeScreenshot(outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val savedScaleX = try { MPVLib.getPropertyDouble("video-scale-x") ?: 1.0 } catch (_: Exception) { 1.0 }
            val savedScaleY = try { MPVLib.getPropertyDouble("video-scale-y") ?: 1.0 } catch (_: Exception) { 1.0 }
            val savedShaders = try { MPVLib.getPropertyString("glsl-shaders") ?: "" } catch (_: Exception) { "" }

            val needsReset = shaderBridge.isAmbientShaderActive || savedScaleX != 1.0 || savedScaleY != 1.0 || savedShaders.isNotBlank()
            if (needsReset) {
                MPVLib.setPropertyDouble("video-scale-x", 1.0)
                MPVLib.setPropertyDouble("video-scale-y", 1.0)
                MPVLib.setPropertyString("glsl-shaders", "")
            }
            try {
                MPVLib.command("screenshot-to-file", outputFile.absolutePath, "video")
            } finally {
                if (needsReset) {
                    MPVLib.setPropertyDouble("video-scale-x", savedScaleX)
                    MPVLib.setPropertyDouble("video-scale-y", savedScaleY)
                    MPVLib.setPropertyString("glsl-shaders", savedShaders)
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to take video screenshot via MPVLib", e)
            false
        }
    }

    override fun setAmbientMode(isEnabled: Boolean, style: AmbientBlurStyle) =
        shaderBridge.setAmbientMode(isEnabled, style)

    override fun setAmbientSuppression(isSuppressed: Boolean) =
        shaderBridge.setAmbientSuppression(isSuppressed)

    fun updateAmbientStretch() = shaderBridge.updateAmbientStretch()

    override fun release() {
        Log.d(TAG, "Releasing MPVPlayerEngine resources")
        if (activeInstance === this) {
            activeInstance = null
        }
        try {
            shaderBridge.release()
            // Instantly stop playback, force hardware decoder release and detach surface
            MPVLib.command("stop")
            MPVLib.setOptionString("hwdec", "no")
            MPVLib.setPropertyString("hwdec", "no")
            MPVLib.setPropertyString("vo", "null")
            MPVLib.detachSurface()

            MPVLib.removeObserver(this)
            MPVLib.destroy()
            isInitialized = false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release MPVLib resources", e)
        }
    }

    override fun eventProperty(property: String) {
        // No-op for empty property triggers
    }

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> {
                if (_videoWidth.value != value) {
                    _videoWidth.value = value
                    shaderBridge.onVideoSizeChanged()
                }
            }
            "video-params/h" -> {
                if (_videoHeight.value != value) {
                    _videoHeight.value = value
                    shaderBridge.onVideoSizeChanged()
                }
            }
            "osd-width" -> shaderBridge.onOsdWidthChanged(value)
            "osd-height" -> shaderBridge.onOsdHeightChanged(value)
            "video-params/rotate" -> {
                if (_videoRotation.value != value) {
                    _videoRotation.value = value
                }
            }
            "cache-speed" -> {
                if (_networkSpeedBytesPerSec.value != value) {
                    _networkSpeedBytesPerSec.value = value
                }
            }
            "frame-drop-count" -> {
                if (_frameDropCount.value != value) {
                    _frameDropCount.value = value
                }
            }
            "decoder-frame-drop-count" -> {
                if (_decoderFrameDropCount.value != value) {
                    _decoderFrameDropCount.value = value
                }
            }
            "aid" -> {
                val now = SystemClock.uptimeMillis()
                if (now - trackBridge.getLastTracksUpdateTimeMs() >= 150L) {
                    trackBridge.updateTracks()
                    updateActiveAudioDecoderInfo()
                }
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        if (property == "pause") {
            _isPlaying.value = !value
            val targetState = if (isEofReached) {
                PlayerState.Ended
            } else {
                if (value) PlayerState.Paused else PlayerState.Playing
            }
            if (_playbackState.value != targetState) {
                _playbackState.value = targetState
            }
        } else if (property == "eof-reached") {
            isEofReached = value
            if (value) {
                _playbackState.value = PlayerState.Ended
                _isPlaying.value = false
            }
        }
    }

    override fun eventProperty(property: String, value: String) {
        val safeVal: String? = value
        when (property) {
            "sub-text" -> {
                val str = safeVal ?: ""
                if (_currentSubtitleText.value != str) {
                    _currentSubtitleText.value = str
                }
            }
            "media-title" -> {
                val str = safeVal ?: ""
                if (_mediaTitle.value != str) {
                    _mediaTitle.value = str
                    evaluateHdrType()
                }
            }
            "hwdec-current" -> {
                val newVal = safeVal ?: "no"
                if (_hwdecCurrent.value != newVal) {
                    _hwdecCurrent.value = newVal
                    Log.d(TAG, "Active hardware decoder changed: $newVal")
                }
            }
            "audio-codec-name" -> {
                val name = (safeVal ?: "").lowercase()
                if (cachedAudioCodecName != name) {
                    cachedAudioCodecName = name
                    updateActiveAudioDecoderInfo()
                }
            }
            "audio-codec" -> {
                val desc = safeVal ?: ""
                if (cachedAudioCodecDesc != desc) {
                    cachedAudioCodecDesc = desc
                    updateActiveAudioDecoderInfo()
                }
            }
            "video-params/gamma" -> {
                val g = safeVal?.lowercase()
                if (cachedGamma != g) {
                    cachedGamma = g
                    evaluateHdrType()
                }
            }
            "video-params/colormatrix" -> {
                val cm = safeVal?.lowercase()
                if (cachedColormatrix != cm) {
                    cachedColormatrix = cm
                    evaluateHdrType()
                }
            }
            "video-params/primaries" -> {
                val p = safeVal?.lowercase()
                if (cachedPrimaries != p) {
                    cachedPrimaries = p
                    evaluateHdrType()
                }
            }
            "video-params/pixelformat" -> {
                val pf = safeVal?.lowercase()
                if (cachedPixelFormat != pf) {
                    cachedPixelFormat = pf
                    evaluateHdrType()
                }
            }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos" -> {
                if (activeLoadedGeneration != loadGeneration.get() || !_seekbarState.value.isMediaLoaded) {
                    return
                }
                if (value > 0.0) {
                    PerfTracer.markFirstVideoFrameRendered("time_pos")
                    if (!_isFirstFrameRendered.value) {
                        _isFirstFrameRendered.value = true
                    }
                }
                val now = SystemClock.uptimeMillis()
                val targetMs = (value * 1000).toLong().coerceAtLeast(0L)
                if (isScrubbingOrSeeking || !_isPlaying.value || (now - lastTimePosDispatchMs >= 200L)) {
                    lastTimePosDispatchMs = now
                    if (_currentPosition.value != targetMs) {
                        _currentPosition.value = targetMs
                    }
                    if (_seekbarState.value.positionMs != targetMs) {
                        _seekbarState.value = _seekbarState.value.copy(positionMs = targetMs)
                    }
                }
            }
            "duration" -> {
                if (activeLoadedGeneration != loadGeneration.get() || !_seekbarState.value.isMediaLoaded) {
                    return
                }
                val durMs = (value * 1000).toLong().coerceAtLeast(0L)
                if (_duration.value != durMs) {
                    _duration.value = durMs
                }
                if (_seekbarState.value.durationMs != durMs) {
                    _seekbarState.value = _seekbarState.value.copy(durationMs = durMs)
                }
            }
            "demux-cache-duration" -> {
                if (_bufferDurationSeconds.value != value) {
                    _bufferDurationSeconds.value = value
                }
            }
            "demuxer-cache-duration" -> {
                val newBuf = _currentPosition.value + (value * 1000).toLong()
                if (Math.abs(newBuf - _bufferedPosition.value) >= 500L) {
                    _bufferedPosition.value = newBuf
                }
            }
            "video-params/sig-peak" -> {
                if (cachedSigPeak != value) {
                    cachedSigPeak = value
                    evaluateHdrType()
                }
            }
        }
    }

    override fun eventProperty(property: String, value: MPVNode) {
        // No-op for complex MPVNode properties
    }

    override fun event(eventId: Int, node: MPVNode) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                Log.d(TAG, "[TIMING] MPV_EVENT_START_FILE at ${System.currentTimeMillis() - loadStartTimeMs}ms from loadVideo")
                activeLoadedGeneration = -1
                _seekbarState.value = _seekbarState.value.copy(
                    positionMs = 0L,
                    durationMs = 0L,
                    isMediaLoaded = false
                )
                _playbackState.value = PlayerState.Loading
            }
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                PerfTracer.markMpvFileLoaded()
                val currentGen = loadGeneration.get()
                activeLoadedGeneration = currentGen
                val initialDurationMs = runCatching {
                    ((MPVLib.getPropertyDouble("duration") ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                }.getOrDefault(0L)
                if (initialDurationMs > 0L) {
                    _duration.value = initialDurationMs
                }
                _seekbarState.value = _seekbarState.value.copy(
                    positionMs = 0L,
                    durationMs = initialDurationMs,
                    isMediaLoaded = true
                )
                val elapsed = System.currentTimeMillis() - loadStartTimeMs
                Log.d(TAG, "[TIMING] MPV_EVENT_FILE_LOADED: Media ready and playing in ${elapsed}ms for $currentLoadingUri")
                _playbackState.value = PlayerState.Playing
                _isPlaying.value = true
                trackBridge.updateTracks()
                updateActiveAudioDecoderInfo()
                trackBridge.applyDefaultLanguagePreferences()
                trackBridge.updateChapters()
                configBridge.togglePerformanceOverlayFromConf()
                evaluateHdrType()
                val settings = settingsRepo.playbackSettingsFlow.value
                setAmbientMode(settings.isAmbientModeEnabled, settings.ambientBlurStyle)
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                PerfTracer.markFirstVideoFrameRendered("playback_restart")
                if (!_isFirstFrameRendered.value) {
                    _isFirstFrameRendered.value = true
                }
            }
            16 -> { // MPV_EVENT_TRACKS_CHANGED
                Log.d(TAG, "Tracks changed event received ($eventId)")
                val now = SystemClock.uptimeMillis()
                if (now - trackBridge.getLastTracksUpdateTimeMs() >= 150L) {
                    trackBridge.updateTracks()
                    updateActiveAudioDecoderInfo()
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                activeLoadedGeneration = -1
                _seekbarState.value = _seekbarState.value.copy(
                    positionMs = 0L,
                    isMediaLoaded = false
                )
                _playbackState.value = PlayerState.Ended
                _isPlaying.value = false
                _currentPosition.value = 0L
            }
        }
    }

    fun reloadMpvConfig() = configBridge.reloadMpvConfig()

    private fun evaluateHdrType() {
        val gamma = cachedGamma
        val colormatrix = cachedColormatrix
        val primaries = cachedPrimaries
        val sigPeak = cachedSigPeak
        val codec = runCatching { MPVLib.getPropertyString("video-codec")?.lowercase() }.getOrNull()
        val format = runCatching { MPVLib.getPropertyString("video-format")?.lowercase() }.getOrNull()
        val titleAndUri = ((_mediaTitle.value.ifBlank { "" }) + " " + currentLoadingUri).lowercase()

        val detected = when {
            (colormatrix != null && (colormatrix.contains("dolby") || colormatrix.contains("dovi"))) ||
                (codec != null && (codec.startsWith("dvh") || codec.startsWith("dva") || codec == "dvav" || codec == "dav1")) ||
                (format != null && (format.startsWith("dvh") || format.startsWith("dva"))) ||
                Regex("""\b(dovi|dv|dolby[.\s-]?vision)\b""").containsMatchIn(titleAndUri) -> HdrType.DOLBY_VISION
            Regex("""\b(hdr10\+|hdr10plus)\b""").containsMatchIn(titleAndUri) -> HdrType.HDR10_PLUS
            gamma == "hlg" || gamma == "arib-std-b67" || Regex("""\bhlg\b""").containsMatchIn(titleAndUri) -> HdrType.HLG
            gamma == "pq" || gamma == "smpte2084" || Regex("""\bhdr10\b""").containsMatchIn(titleAndUri) -> HdrType.HDR10
            primaries == "bt.2020" || sigPeak > 1.0 || Regex("""\bhdr\b""").containsMatchIn(titleAndUri) -> HdrType.HDR
            else -> HdrType.NONE
        }

        if (detected != HdrType.NONE || _hdrType.value == HdrType.NONE) {
            _hdrType.value = detected
        }
    }
}
