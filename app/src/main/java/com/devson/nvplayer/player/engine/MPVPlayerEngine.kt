package com.devson.nvplayer.player.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.util.Log
import com.devson.nvplayer.util.DeviceCapabilityHelper
import com.devson.nvplayer.util.PerfTracer
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.player.model.AspectMode
import com.devson.nvplayer.player.model.AudioDecoderMode
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.HdrType
import com.devson.nvplayer.player.model.TrackInfo
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

class MPVPlayerEngine(private val context: Context) : PlayerEngine, MPVLib.EventObserver {

    companion object {
        @Volatile
        var isInitialized = false

        @Volatile
        var activeInstance: MPVPlayerEngine? = null

        @Volatile
        private var assetsCopied = false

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

    private var baseProbeInfo: String = "auto"
    private var baseAnalyzeDuration: String = "0"
    private var baseProbeSize: String = "0"
    private var showPerformanceOverlayFromConf: Boolean = false
    private var loadStartTimeMs: Long = 0L
    private var currentLoadingUri: String = ""
    private val loadedExternalSubPaths = mutableSetOf<String>()


    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    override val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    override val duration: StateFlow<Long> = _duration.asStateFlow()

    private val loadGeneration = java.util.concurrent.atomic.AtomicInteger(0)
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

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val ambientStretchRunnable = Runnable { updateAmbientStretch() }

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

    // Ambient sizing cache
    private var lastOsdWidth: Long = 0L
    private var lastOsdHeight: Long = 0L
    private var lastScaleX: Double = 1.0
    private var lastScaleY: Double = 1.0
    private var lastAmbientStyleInternal: com.devson.nvplayer.data.repository.AmbientBlurStyle? = null

    // Tracks update debouncing
    private var lastTracksUpdateTimeMs = 0L
    private var isSubtitleHiddenByUser = false

    // EOF tracking to avoid JNI getPropertyBoolean on pause
    private var isEofReached = false

    init {
        PerfTracer.markMpvInitStart()
        PerfTracer.traceSection("MPVPlayerEngine.init") {
        try {
            if (isInitialized) {
                // Process was reused (activity recreation, PiP, back-stack pop).
                // MPVLib is a C++ singleton - calling create() twice without destroy() is UB/crash.
                // Destroy the old instance cleanly before re-creating.
                Log.w("MPVPlayerEngine", "MPVLib already initialized - destroying old instance before re-init")
                activeInstance?.let { oldInstance ->
                    try {
                        MPVLib.removeObserver(oldInstance)
                    } catch (_: Exception) {}
                }
                MPVLib.destroy()
                isInitialized = false
            }

            Log.d("MPVPlayerEngine", "Initializing MPVLib instance")
            MPVLib.create(context.applicationContext)

            // Configure MPV config directory
            MPVLib.setOptionString("config-dir", context.filesDir.path)
            MPVLib.setOptionString("config", "yes")

            // Configure standard MPV playback options for modern android
            MPVLib.setOptionString("vo", "gpu")
            MPVLib.setOptionString("gpu-context", "android")
            MPVLib.setOptionString("force-window", "yes")

            val isLowRam = DeviceCapabilityHelper.isLowRamDevice(context)
            Log.d("MPVPlayerEngine", "Device capability detected: isLowRam=$isLowRam")

            // Default to zero-copy mediacodec instead of mediacodec-copy to avoid GPU-to-CPU copy overhead
            MPVLib.setOptionString("hwdec", "mediacodec")
            MPVLib.setOptionString("profile", "fast")

            // Subtitle rendering options: render natively on MPV surface and disable secondary-sid mirroring
            MPVLib.setOptionString("sub-visibility", "yes")
            MPVLib.setOptionString("secondary-sid", "no")
            // Subtitle auto-loading is handled per-video in PlayerViewModel to prevent cross-video leakage
            MPVLib.setOptionString("sub-auto", "no")
            val mpvFontsDir = File(context.filesDir, "mpv_fonts").apply { mkdirs() }
            MPVLib.setOptionString("sub-fonts-dir", mpvFontsDir.absolutePath)
            MPVLib.setOptionString("sub-ass-override", "scale")

            // Keep native player responsive and smooth
            MPVLib.setOptionString("keep-open", "yes")

            // Ensure required assets (subfont.ttf, cacert.pem) are copied for subtitles and TLS
            copyRequiredAssets(context)

            val cacertFile = File(context.filesDir, "cacert.pem")
            // Configure TLS options
            MPVLib.setOptionString("tls-verify", "yes")
            MPVLib.setOptionString("tls-ca-file", cacertFile.absolutePath)

            // Set up yt-dlp environment and options
            val settings = settingsRepo.playbackSettingsFlow.value

            // Enable cache
            MPVLib.setOptionString("cache", "yes")

            // Hardware-aware demuxer buffer and decoder thread configuration
            if (isLowRam) {
                MPVLib.setOptionString("demuxer-max-bytes", "16MiB")
                MPVLib.setOptionString("demuxer-max-back-bytes", "8MiB")
                MPVLib.setOptionString("vd-lavc-threads", "2")
                MPVLib.setOptionString("hr-seek", "no")
                MPVLib.setOptionString("demuxer-readahead-secs", "30")
            } else {
                MPVLib.setOptionString("demuxer-max-bytes", "64MiB")
                MPVLib.setOptionString("demuxer-max-back-bytes", "32MiB")
                MPVLib.setOptionString("demuxer-readahead-secs", "120")
            }

            // Native HLS, DASH, and network streaming optimizations
            MPVLib.setOptionString("ytdl", "no")
            MPVLib.setOptionString("demuxer-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5")

            // Load and apply custom options from mpv.conf if it exists
            val mpvConfFile = File(context.filesDir, "mpv.conf")
            if (mpvConfFile.exists()) {
                try {
                    mpvConfFile.forEachLine { line ->
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                            val eqIdx = trimmed.indexOf('=')
                            if (eqIdx != -1) {
                                val key = trimmed.substring(0, eqIdx).trim()
                                val value = trimmed.substring(eqIdx + 1).trim()
                                if (key.isNotEmpty()) {
                                    if (key == "demuxer-lavf-probe-info") {
                                        baseProbeInfo = value
                                    } else if (key == "demuxer-lavf-analyzeduration") {
                                        baseAnalyzeDuration = value
                                    } else if (key == "demuxer-lavf-probesize") {
                                        baseProbeSize = value
                                    } else if (key == "stats-ring" && value == "yes") {
                                        showPerformanceOverlayFromConf = true
                                    }
                                    Log.d("MPVPlayerEngine", "Applying custom mpv option from mpv.conf: $key = $value")
                                    try {
                                        MPVLib.setOptionString(key, value)
                                    } catch (e: Exception) {
                                        Log.e("MPVPlayerEngine", "Failed to set custom option $key = $value", e)
                                    }
                                }
                            } else {
                                val key = trimmed
                                if (key == "stats-ring") {
                                    showPerformanceOverlayFromConf = true
                                }
                                Log.d("MPVPlayerEngine", "Applying custom mpv flag option from mpv.conf: $key")
                                try {
                                    MPVLib.setOptionString(key, "yes")
                                } catch (e: Exception) {
                                    try {
                                        MPVLib.setOptionString(key, "")
                                    } catch (ex: Exception) {
                                        Log.e("MPVPlayerEngine", "Failed to set custom flag option $key", ex)
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("MPVPlayerEngine", "Error reading or applying mpv.conf", e)
                }
            }

            MPVLib.init()
            isInitialized = true
            activeInstance = this

            // Register event listener
            MPVLib.addObserver(this)

            MPVLib.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            MPVLib.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            MPVLib.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            MPVLib.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)

            // Observe video dimension properties as standard long integers
            MPVLib.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            MPVLib.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            MPVLib.observeProperty("video-params/rotate", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            MPVLib.observeProperty("osd-width", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            MPVLib.observeProperty("osd-height", MPVLib.MpvFormat.MPV_FORMAT_INT64)

            // Observe subtitle text changes
            MPVLib.observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING)

            // Observe media title changes
            MPVLib.observeProperty("media-title", MPVLib.MpvFormat.MPV_FORMAT_STRING)

            // Observe active hardware decoder changes
            MPVLib.observeProperty("hwdec-current", MPVLib.MpvFormat.MPV_FORMAT_STRING)

            // Observe audio decoder and track properties
            MPVLib.observeProperty("audio-codec-name", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            MPVLib.observeProperty("audio-codec", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            MPVLib.observeProperty("aid", MPVLib.MpvFormat.MPV_FORMAT_INT64)

            // Observe HDR and color properties
            MPVLib.observeProperty("video-params/gamma", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            MPVLib.observeProperty("video-params/colormatrix", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            MPVLib.observeProperty("video-params/primaries", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            MPVLib.observeProperty("video-params/sig-peak", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            MPVLib.observeProperty("video-params/pixelformat", MPVLib.MpvFormat.MPV_FORMAT_STRING)

            // Observe frame drop properties for Auto decoder health monitoring
            MPVLib.observeProperty("frame-drop-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            MPVLib.observeProperty("decoder-frame-drop-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)

            // Observe cache and network properties for streaming statistics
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

            Log.d("MPVPlayerEngine", "MPVLib initialized successfully")
            PerfTracer.markMpvInitEnd()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to initialize MPVLib", e)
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
        Log.d("MPVPlayerEngine", "[TIMING] loadVideo started for: $uriString (gen=$gen) at $loadStartTimeMs")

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
        loadedExternalSubPaths.clear()
        isSubtitleHiddenByUser = false

        cachedGamma = null
        cachedColormatrix = null
        cachedPrimaries = null
        cachedSigPeak = 0.0
        cachedPixelFormat = null
        cachedAudioCodecName = ""
        cachedAudioCodecDesc = ""
        isEofReached = false
        lastTracksUpdateTimeMs = 0L

        val isNetworkStream = uriString.startsWith("http://", ignoreCase = true) ||
            uriString.startsWith("https://", ignoreCase = true) ||
            uriString.startsWith("rtmp://", ignoreCase = true) ||
            uriString.startsWith("rtsp://", ignoreCase = true)

        val isAvi = isAviHint ?: isAviMedia(uri)
        if (isAvi) {
            Log.d("MPVPlayerEngine", "Enabling optimized fast path for AVI container: probe-info=no, analyzeduration=0, probesize=32768")
            try { MPVLib.setPropertyString("demuxer-lavf-probe-info", "no") } catch (e: Exception) { Log.w("MPVPlayerEngine", "Failed to set demuxer-lavf-probe-info", e) }
            try { MPVLib.setPropertyString("demuxer-lavf-analyzeduration", "0") } catch (e: Exception) { Log.w("MPVPlayerEngine", "Failed to set demuxer-lavf-analyzeduration", e) }
            try { MPVLib.setPropertyString("demuxer-lavf-probesize", "32768") } catch (e: Exception) { Log.w("MPVPlayerEngine", "Failed to set demuxer-lavf-probesize", e) }
        } else {
            try { MPVLib.setPropertyString("demuxer-lavf-probe-info", baseProbeInfo) } catch (_: Exception) {}
            try { MPVLib.setPropertyString("demuxer-lavf-analyzeduration", baseAnalyzeDuration) } catch (_: Exception) {}
            try { MPVLib.setPropertyString("demuxer-lavf-probesize", baseProbeSize) } catch (_: Exception) {}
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
            Log.w("MPVPlayerEngine", "Failed to apply hardware-aware demuxer configuration", e)
        }
        applyEffectiveDecoder()
        applyEffectiveAudioDecoder()
        _audioDecoderError.value = null

        try {
            val loadfileStart = System.currentTimeMillis()
            val loadTarget = if (uri.scheme == "file") (uri.path ?: uriString) else uriString
            PerfTracer.markMpvLoadfileInvoked()
            MPVLib.command("loadfile", loadTarget)
            Log.d("MPVPlayerEngine", "[TIMING] loadfile command dispatched in ${System.currentTimeMillis() - loadfileStart}ms")
            MPVLib.setPropertyBoolean("pause", false) // Auto-play the loaded media file
            MPVLib.setPropertyString("secondary-sid", "no")
            val settings = settingsRepo.playbackSettingsFlow.value
            setAmbientMode(settings.isAmbientModeEnabled, settings.ambientBlurStyle)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to load file via MPVLib", e)
            _playbackState.value = PlayerState.Error("Load error: ${e.localizedMessage}")
        }
    }

    override fun play() {
        try {
            MPVLib.setPropertyBoolean("pause", false)
            _isPlaying.value = true
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to resume playback", e)
        }
    }

    override fun pause() {
        try {
            MPVLib.setPropertyBoolean("pause", true)
            _isPlaying.value = false
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to pause playback", e)
        }
    }

    override fun togglePlayback() {
        try {
            val isCurrentlyPaused = MPVLib.getPropertyBoolean("pause") ?: false
            MPVLib.setPropertyBoolean("pause", !isCurrentlyPaused)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to toggle playback", e)
        }
    }

    override fun seekTo(position: Long, precise: Boolean) {
        lastTimePosDispatchMs = android.os.SystemClock.uptimeMillis()
        _currentPosition.value = position
        val seconds = position / 1000.0
        val isLowRam = DeviceCapabilityHelper.isLowRamDevice(context)
        val usePrecise = precise && !isLowRam
        Log.d("MPVPlayerEngine", "Seeking to position: $position ms ($seconds s), precise: $usePrecise (isLowRam=$isLowRam)")
        try {
            val mode = if (usePrecise) "absolute+exact" else "absolute+keyframes"
            MPVLib.command("seek", seconds.toString(), mode)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to seek to position", e)
        }
    }

    override fun setScrubbing(isScrubbing: Boolean) {
        isScrubbingOrSeeking = isScrubbing
        if (!isScrubbing) {
            lastTimePosDispatchMs = 0L // Force immediate update on next incoming tick
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        Log.d("MPVPlayerEngine", "Setting playback speed to: $speed")
        try {
            MPVLib.setPropertyDouble("speed", speed.toDouble())
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set playback speed", e)
        }
    }

    override fun cycleSubtitle() {
        Log.d("MPVPlayerEngine", "Cycling subtitle")
        try {
            MPVLib.setPropertyString("secondary-sid", "no")
            MPVLib.command("cycle", "sid")
            val currentSid = MPVLib.getPropertyString("sid")
            if (currentSid == "no" || currentSid.isNullOrEmpty()) {
                MPVLib.setPropertyString("sub-visibility", "no")
            } else {
                MPVLib.setPropertyString("sub-visibility", "yes")
            }
            updateTracks()
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to cycle subtitle", e)
        }
    }

    override fun cycleAudio() {
        Log.d("MPVPlayerEngine", "Cycling audio")
        try {
            MPVLib.command("cycle", "aid")
            updateTracks()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to cycle audio", e)
        }
    }

    override fun selectSubtitleTrack(id: Int) {
        Log.d("MPVPlayerEngine", "Selecting subtitle track ID: $id")
        try {
            MPVLib.setPropertyString("secondary-sid", "no")
            if (id == -1) {
                isSubtitleHiddenByUser = true
                MPVLib.setPropertyString("sub-visibility", "no")
                _currentSubtitleText.value = ""
            } else {
                isSubtitleHiddenByUser = false
                val currentSid = MPVLib.getPropertyInt("sid") ?: -1
                if (currentSid != id) {
                    MPVLib.setPropertyInt("sid", id)
                }
                MPVLib.setPropertyString("sub-visibility", "yes")
            }
            updateTracks()
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to select subtitle track: $id", e)
        }
    }

    override fun addExternalSubtitle(path: String, select: Boolean) {
        Log.d("MPVPlayerEngine", "Adding external subtitle: $path, select: $select")
        try {
            val file = java.io.File(path)
            val normalizedPath = file.absolutePath
            val title = file.name.substringBeforeLast('.')
            val existing = _subtitleTracks.value.firstOrNull {
                it.isExternal && (it.name.equals(title, ignoreCase = true) ||
                    it.name.substringBeforeLast(" (").equals(title, ignoreCase = true))
            }
            if (loadedExternalSubPaths.contains(normalizedPath) || existing != null) {
                Log.d("MPVPlayerEngine", "Skipping duplicate external subtitle: $normalizedPath")
                if (select && existing != null) {
                    selectSubtitleTrack(existing.id)
                }
                return
            }
            loadedExternalSubPaths.add(normalizedPath)
            val flag = if (select) "select" else "auto"
            MPVLib.setPropertyString("secondary-sid", "no")
            MPVLib.command("sub-add", path, flag, title)
            if (select) {
                MPVLib.setPropertyString("secondary-sid", "no")
                MPVLib.setPropertyString("sub-visibility", "yes")
            }
            updateTracks()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to add external subtitle: $path", e)
        }
    }

    override fun selectAudioTrack(id: Int) {
        Log.d("MPVPlayerEngine", "Selecting audio track ID: $id")
        try {
            if (id == -1) {
                MPVLib.setPropertyString("aid", "no")
            } else {
                MPVLib.setPropertyInt("aid", id)
            }
            applyEffectiveAudioDecoder()
            updateTracks()
            updateActiveAudioDecoderInfo()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to select audio track: $id", e)
        }
    }

    override fun selectChapter(index: Int) {
        Log.d("MPVPlayerEngine", "Selecting chapter index: $index")
        try {
            MPVLib.setPropertyInt("chapter", index)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to select chapter: $index", e)
        }
    }

    override fun setSubtitleDelay(delayMs: Long) {
        Log.d("MPVPlayerEngine", "Setting subtitle delay: $delayMs ms")
        try {
            MPVLib.setPropertyDouble("sub-delay", delayMs / 1000.0)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set subtitle delay: $delayMs", e)
        }
    }

    override fun setSubtitleStyle(scale: Float, font: String, bold: Boolean) {
        Log.d("MPVPlayerEngine", "Setting subtitle style: scale=$scale, font=$font, bold=$bold")
        try {
            MPVLib.setPropertyDouble("sub-scale", scale.toDouble())
            if (font.isNotEmpty()) {
                MPVLib.setPropertyString("sub-font", font)
            }
            MPVLib.setPropertyString("sub-bold", if (bold) "yes" else "no")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set subtitle style", e)
        }
    }

    private fun safeSetPropertyString(property: String, value: String) {
        try {
            MPVLib.setPropertyString(property, value)
        } catch (e: Exception) {
            Log.w("MPVPlayerEngine", "Failed to set MPV property string $property = $value: ${e.message}")
        }
    }

    private fun safeSetPropertyDouble(property: String, value: Double) {
        try {
            MPVLib.setPropertyDouble(property, value)
        } catch (e: Exception) {
            Log.w("MPVPlayerEngine", "Failed to set MPV property double $property = $value: ${e.message}")
        }
    }

    private fun safeSetPropertyInt(property: String, value: Int) {
        try {
            MPVLib.setPropertyInt(property, value)
        } catch (e: Exception) {
            Log.w("MPVPlayerEngine", "Failed to set MPV property int $property = $value: ${e.message}")
        }
    }

    private val systemFontFiles: Set<String> by lazy {
        try {
            File("/system/fonts").list()?.toSet() ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun resolveSystemFontName(font: com.devson.nvplayer.data.repository.SubtitleFont): String {
        return when (font) {
            com.devson.nvplayer.data.repository.SubtitleFont.DEFAULT -> ""
            com.devson.nvplayer.data.repository.SubtitleFont.SANS_SERIF -> {
                when {
                    systemFontFiles.contains("Roboto-Regular.ttf") -> "Roboto"
                    else -> "sans-serif"
                }
            }
            com.devson.nvplayer.data.repository.SubtitleFont.SERIF -> {
                when {
                    systemFontFiles.contains("NotoSerif-Regular.ttf") -> "Noto Serif"
                    systemFontFiles.contains("DroidSerif-Regular.ttf") -> "Droid Serif"
                    else -> "serif"
                }
            }
            com.devson.nvplayer.data.repository.SubtitleFont.MONOSPACE -> {
                when {
                    systemFontFiles.contains("DroidSansMono.ttf") -> "Droid Sans Mono"
                    systemFontFiles.contains("CutiveMono.ttf") -> "Cutive Mono"
                    else -> "monospace"
                }
            }
        }
    }

    override fun setSubtitleVerticalOffset(offset: Float) {
        val pos = (100 - (offset * 100).toInt()).coerceIn(0, 120)
        safeSetPropertyInt("sub-pos", pos)
    }

    override fun applySubtitleSettings(settings: com.devson.nvplayer.data.repository.PlaybackSettings) {
        Log.d("MPVPlayerEngine", "Applying subtitle settings to native MPV engine: $settings")
        try {
            // Subtitle size scaling
            safeSetPropertyDouble("sub-scale", settings.subtitleTextSizeScale.toDouble())
            safeSetPropertyDouble("sub-font-size", 55.0)

            // Subtitle delay
            safeSetPropertyDouble("sub-delay", settings.subtitleDelayMs / 1000.0)

            // Subtitle vertical position (-0.20 = lower 120%, 0.0 = bottom 100%, 0.85 = top 15%)
            val pos = (100 - (settings.subtitleVerticalOffset * 100).toInt()).coerceIn(0, 120)
            safeSetPropertyInt("sub-pos", pos)

            // Subtitle font family
            val fontName = resolveSystemFontName(settings.subtitleFont)
            if (fontName.isNotEmpty()) {
                safeSetPropertyString("sub-font", fontName)
            } else {
                safeSetPropertyString("sub-font", "sans-serif")
            }

            // Subtitle bold weight
            safeSetPropertyString("sub-bold", if (settings.isSubtitleBold) "yes" else "no")

            // Subtitle text color (White)
            safeSetPropertyString("sub-color", "#FFFFFFFF")

            // Subtitle background and border styling for plain text / mpv native renderer
            when (settings.subtitleBgStyle) {
                0 -> {
                    // None (transparent background with standard outline & shadow)
                    safeSetPropertyString("sub-border-style", "outline-and-shadow")
                    safeSetPropertyString("sub-back-color", "#00000000")
                    safeSetPropertyString("sub-border-color", "#FF000000")
                    safeSetPropertyString("sub-outline-color", "#FF000000")
                    safeSetPropertyDouble("sub-border-size", 2.5)
                    safeSetPropertyDouble("sub-outline-size", 2.5)
                    safeSetPropertyDouble("sub-shadow-offset", 1.0)
                    safeSetPropertyString("sub-shadow-color", "#80000000")
                }
                1 -> {
                    // Glass / Translucent black background box (~55% opacity)
                    try {
                        MPVLib.command("apply-profile", "sub-box")
                    } catch (_: Exception) {}
                    safeSetPropertyString("sub-border-style", "background-box")
                    safeSetPropertyString("sub-back-color", "#8C000000")
                    safeSetPropertyDouble("sub-shadow-offset", 3.0)
                    safeSetPropertyDouble("sub-border-size", 0.0)
                    safeSetPropertyDouble("sub-outline-size", 0.0)
                    safeSetPropertyString("sub-border-color", "#00000000")
                    safeSetPropertyString("sub-outline-color", "#00000000")
                }
                2 -> {
                    // Solid black background box (100% opacity)
                    try {
                        MPVLib.command("apply-profile", "sub-box")
                    } catch (_: Exception) {}
                    safeSetPropertyString("sub-border-style", "background-box")
                    safeSetPropertyString("sub-back-color", "#FF000000")
                    safeSetPropertyDouble("sub-shadow-offset", 3.0)
                    safeSetPropertyDouble("sub-border-size", 0.0)
                    safeSetPropertyDouble("sub-outline-size", 0.0)
                    safeSetPropertyString("sub-border-color", "#00000000")
                    safeSetPropertyString("sub-outline-color", "#00000000")
                }
            }

            // ASS style overrides for SSA/ASS and converted subtitles
            // Note: In ASS format &HAABBGGRR, Alpha is inverted: &H00 is fully opaque, &HFF is fully transparent.
            val forceStyleList = mutableListOf<String>()
            if (fontName.isNotEmpty()) {
                forceStyleList.add("FontName=$fontName")
            }
            forceStyleList.add("Bold=${if (settings.isSubtitleBold) 1 else 0}")
            forceStyleList.add("PrimaryColour=&H00FFFFFF")

            when (settings.subtitleBgStyle) {
                0 -> {
                    forceStyleList.add("BorderStyle=1")
                    forceStyleList.add("Outline=2")
                    forceStyleList.add("Shadow=1")
                    forceStyleList.add("OutlineColour=&H00000000")
                    forceStyleList.add("BackColour=&H80000000")
                }
                1 -> {
                    // In ASS BorderStyle=3, OutlineColour acts as the box color and Outline defines box padding
                    forceStyleList.add("BorderStyle=3")
                    forceStyleList.add("Outline=3")
                    forceStyleList.add("Shadow=0")
                    forceStyleList.add("OutlineColour=&H73000000") // ~55% dark translucent box
                    forceStyleList.add("BackColour=&H73000000")
                }
                2 -> {
                    forceStyleList.add("BorderStyle=3")
                    forceStyleList.add("Outline=3")
                    forceStyleList.add("Shadow=0")
                    forceStyleList.add("OutlineColour=&H00000000") // 100% opaque black box
                    forceStyleList.add("BackColour=&H00000000")
                }
            }

            val styleOverrideString = forceStyleList.joinToString(",")
            safeSetPropertyString("sub-ass-force-style", styleOverrideString)
            safeSetPropertyString("sub-ass-style-overrides", styleOverrideString)

            // Subtitle force ASS / SSA override
            val shouldOverride = settings.forceAssSubtitleOverride ||
                settings.subtitleBgStyle != 0 ||
                settings.subtitleFont != com.devson.nvplayer.data.repository.SubtitleFont.DEFAULT ||
                settings.isSubtitleBold

            safeSetPropertyString("sub-ass-override", if (shouldOverride) "force" else "scale")

            // Reload subtitle rendering so background style change takes effect immediately on screen
            try {
                MPVLib.command("sub-reload")
            } catch (e: Exception) {
                Log.d("MPVPlayerEngine", "sub-reload not applicable: ${e.message}")
            }
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to apply subtitle settings to MPVLib", e)
        }
    }

    override fun seekNextSubtitle() {
        Log.d("MPVPlayerEngine", "Seeking to next subtitle")
        try {
            MPVLib.command("sub-seek", "1")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to seek to next subtitle", e)
        }
    }

    override fun seekPrevSubtitle() {
        Log.d("MPVPlayerEngine", "Seeking to previous subtitle")
        try {
            MPVLib.command("sub-seek", "-1")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to seek to previous subtitle", e)
        }
    }

    private fun updateTracks() {
        lastTracksUpdateTimeMs = android.os.SystemClock.uptimeMillis()
        try {
            val count = MPVLib.getPropertyInt("track-list/count") ?: 0
            val subs = mutableListOf<TrackInfo>()
            val audios = mutableListOf<TrackInfo>()

            // Add fallback/disable option for subtitle
            subs.add(TrackInfo(-1, "sub", "None (Disabled)", false, isExternal = false))

            for (i in 0 until count) {
                val type = MPVLib.getPropertyString("track-list/$i/type") ?: ""
                val id = MPVLib.getPropertyInt("track-list/$i/id") ?: -1
                val title = MPVLib.getPropertyString("track-list/$i/title") ?: ""
                val lang = MPVLib.getPropertyString("track-list/$i/lang") ?: ""
                val rawSelected = MPVLib.getPropertyBoolean("track-list/$i/selected") ?: false
                val selected = if (type == "sub" && isSubtitleHiddenByUser) false else rawSelected
                val external = MPVLib.getPropertyBoolean("track-list/$i/external") ?: false
                val codec = MPVLib.getPropertyString("track-list/$i/codec") ?: ""

                val trackName = when {
                    title.isNotEmpty() && lang.isNotEmpty() -> "$title ($lang)"
                    title.isNotEmpty() -> title
                    lang.isNotEmpty() -> lang
                    external -> "External Subtitle #$id"
                    else -> "${type.replaceFirstChar { it.uppercaseChar() }} Track #$id"
                }

                val track = TrackInfo(id, type, trackName, selected, isExternal = external, lang = lang, codec = codec)
                if (type == "sub") {
                    subs.add(track)
                } else if (type == "audio") {
                    audios.add(track)
                }
            }

            // Set "None" selected status if no other subtitle track is active or hidden by user
            val anySubSelected = subs.filter { it.id != -1 }.any { it.selected }
            if ((isSubtitleHiddenByUser || !anySubSelected) && subs.isNotEmpty()) {
                subs[0] = subs[0].copy(selected = true)
                _currentSubtitleText.value = ""
            }

            // Add fallback/disable option for audio
            if (audios.isNotEmpty()) {
                val anyAudioSelected = audios.any { it.selected }
                audios.add(0, TrackInfo(-1, "audio", "Disable Audio", !anyAudioSelected, isExternal = false))
            }

            _subtitleTracks.value = subs
            _audioTracks.value = audios
            Log.d("MPVPlayerEngine", "Tracks updated. Subs: ${subs.size}, Audios: ${audios.size}")
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to update track list", e)
        }
    }

    private fun updateChapters() {
        try {
            val count = MPVLib.getPropertyInt("chapter-list/count") ?: 0
            val list = mutableListOf<ChapterInfo>()
            for (i in 0 until count) {
                val title = MPVLib.getPropertyString("chapter-list/$i/title") ?: "Chapter ${i + 1}"
                val timeSecStr = MPVLib.getPropertyString("chapter-list/$i/time") ?: "0.0"
                val timeSec = timeSecStr.toDoubleOrNull() ?: 0.0
                list.add(ChapterInfo(i, title, (timeSec * 1000).toLong()))
            }
            _chapters.value = list
            Log.d("MPVPlayerEngine", "Chapters updated: ${list.size}")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to update chapters", e)
        }
    }

    private fun applyDefaultLanguagePreferences() {
        try {
            val audioLangPref = settingsRepo.defaultAudioLangFlow.value.trim().lowercase()
            val subLangPref = settingsRepo.defaultSubtitleLangFlow.value.trim().lowercase()
            var tracksChanged = false

            if (audioLangPref.isNotEmpty()) {
                val audios = _audioTracks.value.filter { it.id != -1 }
                val match = audios.firstOrNull { track ->
                    langMatches(track.lang, audioLangPref)
                }
                if (match != null && !match.selected) {
                    Log.d("MPVPlayerEngine", "Auto-selecting audio track: ${match.name} (lang=${match.lang}) for pref=$audioLangPref")
                    MPVLib.setPropertyInt("aid", match.id)
                    applyEffectiveAudioDecoder()
                    tracksChanged = true
                }
            }

            if (subLangPref.isNotEmpty()) {
                val subs = _subtitleTracks.value.filter { it.id != -1 }
                val match = subs.firstOrNull { track ->
                    langMatches(track.lang, subLangPref)
                }
                if (match != null && !match.selected) {
                    Log.d("MPVPlayerEngine", "Auto-selecting subtitle track: ${match.name} (lang=${match.lang}) for pref=$subLangPref")
                    MPVLib.setPropertyString("secondary-sid", "no")
                    MPVLib.setPropertyInt("sid", match.id)
                    MPVLib.setPropertyString("sub-visibility", "yes")
                    tracksChanged = true
                }
            }
            if (tracksChanged) {
                updateTracks()
                updateActiveAudioDecoderInfo()
            }
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to apply default language preferences", e)
        }
    }

    private fun langMatches(trackLang: String, pref: String): Boolean {
        if (trackLang.isBlank() || pref.isBlank()) return false
        val t = trackLang.trim().lowercase()
        val p = pref.trim().lowercase()
        return t == p || t.startsWith("$p-") || p.startsWith("$t-") ||
            t.take(2) == p.take(2)
    }



    override fun setAudioBoost(boost: Boolean) {
        Log.d("MPVPlayerEngine", "Setting audio boost: $boost")
        try {
            val volumeValue = if (boost) 200.0 else 100.0
            MPVLib.setPropertyDouble("volume", volumeValue)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set audio boost property", e)
        }
    }

    override fun setMpvVolume(volume: Double) {
        Log.d("MPVPlayerEngine", "Setting MPV volume: $volume")
        try {
            MPVLib.setPropertyDouble("volume", volume)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set MPV volume", e)
        }
    }

    private var requestedDecoderMode: DecoderMode = DecoderMode.HW
    private var isSmartEnhanceActive: Boolean = false
    private var isAmbientShaderActive: Boolean = false
    private var isSoftwareSubActive: Boolean = false
    private var areFiltersOrShadersActive: Boolean = false

    override fun setDecoder(mode: DecoderMode) {
        PerfTracer.markDecoderConfigStart()
        Log.d("MPVPlayerEngine", "Setting decoder mode request: ${mode.displayName} (${mode.value})")
        requestedDecoderMode = mode
        applyEffectiveDecoder()
        PerfTracer.markDecoderConfigEnd(mode.name)
    }

    override fun setSmartEnhance(saturation: Int, contrast: Int, brightness: Int, gamma: Int, hue: Int) {
        val isNonNeutral = saturation != 0 || contrast != 0 || brightness != 0 || gamma != 0 || hue != 0
        isSmartEnhanceActive = isNonNeutral
        checkAndUpdateFilterState()
        try {
            MPVLib.setPropertyInt("saturation", saturation)
            MPVLib.setPropertyInt("contrast", contrast)
            MPVLib.setPropertyInt("brightness", brightness)
            MPVLib.setPropertyInt("gamma", gamma)
            MPVLib.setPropertyInt("hue", hue)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set smart enhance properties", e)
        }
    }

    private fun checkAndUpdateFilterState() {
        val active = isSmartEnhanceActive || isAmbientShaderActive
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
        Log.d("MPVPlayerEngine", "Applying effective hwdec: $targetHwdec (requested: ${requestedDecoderMode.displayName}, filtersActive: $areFiltersOrShadersActive)")
        try {
            MPVLib.setPropertyString("hwdec", targetHwdec)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set effective hwdec to $targetHwdec", e)
        }
    }

    override fun setAudioDecoder(mode: AudioDecoderMode) {
        Log.d("MPVPlayerEngine", "Setting audio decoder mode request: ${mode.displayName} (${mode.id})")
        requestedAudioDecoderMode = mode
        _audioDecoderMode.value = mode
        applyEffectiveAudioDecoder()
        if (_playbackState.value is PlayerState.Playing || _playbackState.value is PlayerState.Paused) {
            try {
                MPVLib.command("audio-reload")
            } catch (e: Exception) {
                Log.w("MPVPlayerEngine", "audio-reload command failed, falling back to aid refresh", e)
                try {
                    val currentAid = MPVLib.getPropertyInt("aid") ?: 1
                    if (currentAid > 0) {
                        MPVLib.setPropertyInt("aid", currentAid)
                    }
                } catch (ex: Exception) {
                    Log.e("MPVPlayerEngine", "Failed to refresh aid", ex)
                }
            }
        }
        updateActiveAudioDecoderInfo()
    }

    override fun setUseSwAudioDecoder(enabled: Boolean) {
        setAudioDecoder(if (enabled) AudioDecoderMode.SOFTWARE else AudioDecoderMode.AUTOMATIC)
    }

    private fun applyEffectiveAudioDecoder() {
        val targetAd = when (requestedAudioDecoderMode) {
            AudioDecoderMode.SOFTWARE -> "lavc:*"
            AudioDecoderMode.AUTOMATIC -> "all"
        }
        Log.d("MPVPlayerEngine", "Applying effective audio decoder 'ad': $targetAd (requested: ${requestedAudioDecoderMode.displayName})")
        try {
            MPVLib.setPropertyString("ad", targetAd)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set audio decoder property 'ad' to $targetAd", e)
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
                Log.d("MPVPlayerEngine", "Active audio decoder updated: $activeDesc (codec=$codecName)")
            }
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Error querying audio decoder info", e)
        }
    }

    private fun evaluateSubtitleFilterState() {
        val settings = settingsRepo.playbackSettingsFlow.value
        val currentSubTrack = _subtitleTracks.value.firstOrNull { it.selected && it.id != -1 }
        val isSubActive = currentSubTrack != null
        val codec = currentSubTrack?.codec?.lowercase() ?: ""
        val isAssOrSoftware = isSubActive && (
            codec.contains("ass") ||
            codec.contains("ssa") ||
            codec.contains("pgs") ||
            codec.contains("dvb") ||
            settings.forceAssSubtitleOverride ||
            settings.subtitleBgStyle != 0 ||
            settings.subtitleFont != com.devson.nvplayer.data.repository.SubtitleFont.DEFAULT ||
            settings.isSubtitleBold
        )
        isSoftwareSubActive = isAssOrSoftware
        checkAndUpdateFilterState()
    }

    @Suppress("DEPRECATION")
    override fun trimMemory(level: Int) {
        if (!isInitialized) return
        Log.w("MPVPlayerEngine", "trimMemory called with level: $level")
        try {
            val isCritical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                    level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE

            // 1. Immediately drop backward demuxer cache to free native memory
            MPVLib.setPropertyString("demuxer-max-back-bytes", "0")

            // 2. Reduce forward demuxer cache size
            val maxBytes = if (isCritical) "8MiB" else "16MiB"
            val readaheadSecs = if (isCritical) "10" else "20"
            MPVLib.setPropertyString("demuxer-max-bytes", maxBytes)
            MPVLib.setPropertyString("demuxer-readahead-secs", readaheadSecs)

            // 3. Restore small back buffer
            val restoreBackBytes = if (isCritical) "1MiB" else "4MiB"
            MPVLib.setPropertyString("demuxer-max-back-bytes", restoreBackBytes)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to trim MPV memory", e)
        }
    }

    override fun setAspectMode(mode: AspectMode) {
        Log.d("MPVPlayerEngine", "Setting aspect mode to: ${mode.name}")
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
            Log.e("MPVPlayerEngine", "Failed to set aspect mode", e)
        }
    }

    override fun setVideoTrackEnabled(enabled: Boolean) {
        Log.d("MPVPlayerEngine", "Setting video track enabled: $enabled")
        try {
            if (enabled) {
                MPVLib.setPropertyString("vid", "auto")
            } else {
                MPVLib.setPropertyString("vid", "no")
            }
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set video track enabled", e)
        }
    }

    override fun stepFrameForward() {
        try {
            Log.d("MPVPlayerEngine", "Stepping frame forward")
            MPVLib.command("frame-step")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to step frame forward", e)
        }
    }

    override fun stepFrameBackward() {
        try {
            Log.d("MPVPlayerEngine", "Stepping frame backward")
            MPVLib.command("frame-back-step")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to step frame backward", e)
        }
    }

    override fun setMute(isMuted: Boolean) {
        try {
            MPVLib.setPropertyBoolean("mute", isMuted)
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to set mute state", e)
        }
    }

    override fun isMuted(): Boolean {
        return try {
            MPVLib.getPropertyBoolean("mute") ?: false
        } catch (e: Exception) {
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
            Log.e("MPVPlayerEngine", "Failed to get estimated frame count", e)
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
            Log.e("MPVPlayerEngine", "Failed to get estimated frame number", e)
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
                Log.d("MPVPlayerEngine", "Seeking to frame $targetFrame at time $targetTimeSec s (fps=$fps)")
                MPVLib.command("seek", targetTimeSec.toString(), "absolute+exact")
            }
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to seek to frame $targetFrame", e)
        }
    }

    override fun takeScreenshot(outputFile: File): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val wasAmbient = isAmbientEnabledInternal && isAmbientShaderActive
            val savedScaleX = try { MPVLib.getPropertyDouble("video-scale-x") ?: 1.0 } catch (_: Exception) { 1.0 }
            val savedScaleY = try { MPVLib.getPropertyDouble("video-scale-y") ?: 1.0 } catch (_: Exception) { 1.0 }
            val savedShaders = try { MPVLib.getPropertyString("glsl-shaders") ?: "" } catch (_: Exception) { "" }

            val needsReset = wasAmbient || savedScaleX != 1.0 || savedScaleY != 1.0 || savedShaders.isNotBlank()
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
            Log.e("MPVPlayerEngine", "Failed to take video screenshot via MPVLib", e)
            false
        }
    }

    private var ambientShaderFile: File? = null
    private var ambientShaderSeq = 0
    private var lastCompiledShaderCode: String? = null
    private var isAmbientEnabledInternal = false
    private var isAmbientSuppressed = false
    private var ambientStyleInternal = com.devson.nvplayer.data.repository.AmbientBlurStyle.GLOW

    override fun setAmbientMode(
        isEnabled: Boolean,
        style: com.devson.nvplayer.data.repository.AmbientBlurStyle
    ) {
        isAmbientEnabledInternal = isEnabled
        ambientStyleInternal = style
        applyEffectiveAmbientMode()
    }

    override fun setAmbientSuppression(isSuppressed: Boolean) {
        if (isAmbientSuppressed != isSuppressed) {
            isAmbientSuppressed = isSuppressed
            applyEffectiveAmbientMode()
        }
    }

    private fun applyEffectiveAmbientMode() {
        val effectiveEnabled = isAmbientEnabledInternal && !isAmbientSuppressed
        isAmbientShaderActive = effectiveEnabled
        checkAndUpdateFilterState()
        if (!effectiveEnabled) {
            clearAmbientShader()
        } else {
            updateAmbientStretch()
        }
    }

    fun updateAmbientStretch() {
        if (!isAmbientEnabledInternal || isAmbientSuppressed) {
            clearAmbientShader()
            return
        }

        try {
            var osdW = try { MPVLib.getPropertyInt("osd-width") ?: 0 } catch (e: Exception) { 0 }
            var osdH = try { MPVLib.getPropertyInt("osd-height") ?: 0 } catch (e: Exception) { 0 }
            var vidW = _videoWidth.value.toDouble()
            var vidH = _videoHeight.value.toDouble()

            // Fallback to display metrics if OSD dimensions are not yet reported by MPVLib
            if (osdW <= 0 || osdH <= 0) {
                val metrics = context.resources.displayMetrics
                osdW = metrics.widthPixels.coerceAtLeast(1)
                osdH = metrics.heightPixels.coerceAtLeast(1)
            }

            // Do not compute scale distortion if video or viewport dimensions are uninitialized
            if (osdW <= 0 || osdH <= 0 || vidW <= 0.0 || vidH <= 0.0) {
                return
            }

            val rot = _videoRotation.value
            if (rot == 90L || rot == 270L) {
                val tmp = vidW
                vidW = vidH
                vidH = tmp
            }

            val screenAr = osdW.toDouble() / osdH.toDouble()
            val vidAr = vidW / vidH

            val scaleX = if (screenAr > vidAr) screenAr / vidAr else 1.0
            val scaleY = if (vidAr > screenAr) vidAr / screenAr else 1.0

            if (lastScaleX == scaleX && lastScaleY == scaleY &&
                lastAmbientStyleInternal == ambientStyleInternal &&
                ambientShaderFile?.exists() == true) {
                return
            }
            lastScaleX = scaleX
            lastScaleY = scaleY
            lastAmbientStyleInternal = ambientStyleInternal

            MPVLib.setPropertyDouble("video-scale-x", scaleX)
            MPVLib.setPropertyDouble("video-scale-y", scaleY)

            val renderContext = com.devson.nvplayer.player.ambient.AmbientRenderContext(scaleX = scaleX, scaleY = scaleY)
            val sharedConfig = com.devson.nvplayer.player.ambient.AmbientSharedShaderConfig(
                bezelDepth = 0f,
                vignetteStrength = 0.55f,
                opacity = 1.0f
            )

            val spec: com.devson.nvplayer.player.ambient.AmbientShaderSpec = when (ambientStyleInternal.visualMode) {
                com.devson.nvplayer.player.ambient.AmbientVisualMode.GLOW ->
                    com.devson.nvplayer.player.ambient.AmbientGlowShaderSpec(
                        context = renderContext,
                        shared = sharedConfig,
                        blurSamples = 18,
                        maxRadius = 0.28f,
                        glowIntensity = 1.45f,
                        satBoost = 1.25f,
                        warmth = 0.0f,
                        fadeCurve = 1.7f
                    )
                com.devson.nvplayer.player.ambient.AmbientVisualMode.FRAME_EXTEND ->
                    com.devson.nvplayer.player.ambient.AmbientFrameExtendShaderSpec(
                        context = renderContext,
                        shared = sharedConfig,
                        sampleBudget = 24,
                        extendStrength = 0.70f,
                        detailProtection = 0.72f,
                        glowMix = 0.12f,
                        ditherNoise = 0.020f
                    )
            }

            val shaderCode = com.devson.nvplayer.player.ambient.AmbientShaderBuilder.build(spec)
            if (shaderCode == lastCompiledShaderCode && ambientShaderFile?.exists() == true) {
                return
            }
            lastCompiledShaderCode = shaderCode

            val newFile = File(context.cacheDir, "ambient_${++ambientShaderSeq}.glsl")
            newFile.writeText(shaderCode)
            ambientShaderFile?.delete()
            ambientShaderFile = newFile

            MPVLib.setOptionString("glsl-shaders", newFile.absolutePath)
            MPVLib.setPropertyString("glsl-shaders", newFile.absolutePath)
            Log.d("MPVPlayerEngine", "Applied True Ambient Mode shader (${ambientStyleInternal.displayName}) successfully (scaleX=$scaleX, scaleY=$scaleY)")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to update ambient stretch", e)
        }
    }

    private fun scheduleDebouncedAmbientStretch() {
        if (!isAmbientEnabledInternal || isAmbientSuppressed) return
        mainHandler.removeCallbacks(ambientStretchRunnable)
        mainHandler.postDelayed(ambientStretchRunnable, 120L)
    }

    private fun clearAmbientShader() {
        mainHandler.removeCallbacks(ambientStretchRunnable)
        try {
            MPVLib.setPropertyDouble("video-scale-x", 1.0)
            MPVLib.setPropertyDouble("video-scale-y", 1.0)
            MPVLib.setOptionString("glsl-shaders", "")
            MPVLib.setPropertyString("glsl-shaders", "")
            ambientShaderFile?.delete()
            ambientShaderFile = null
            lastCompiledShaderCode = null
            lastScaleX = 1.0
            lastScaleY = 1.0
            lastAmbientStyleInternal = null
            Log.d("MPVPlayerEngine", "Cleared ambient mode GLSL shaders successfully")
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Failed to clear ambient shader", e)
        }
    }

    override fun release() {
        Log.d("MPVPlayerEngine", "Releasing MPVPlayerEngine resources")
        mainHandler.removeCallbacks(ambientStretchRunnable)
        if (activeInstance === this) {
            activeInstance = null
        }
        try {
            clearAmbientShader()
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
            Log.e("MPVPlayerEngine", "Failed to release MPVLib resources", e)
        }
    }

    // EventObserver Implementations
    override fun eventProperty(property: String) {
        // No-op for empty property triggers
    }

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "video-params/w" -> {
                if (_videoWidth.value != value) {
                    _videoWidth.value = value
                    if (isAmbientEnabledInternal && !isAmbientSuppressed) updateAmbientStretch()
                }
            }
            "video-params/h" -> {
                if (_videoHeight.value != value) {
                    _videoHeight.value = value
                    if (isAmbientEnabledInternal && !isAmbientSuppressed) updateAmbientStretch()
                }
            }
            "osd-width" -> {
                if (lastOsdWidth != value) {
                    lastOsdWidth = value
                    scheduleDebouncedAmbientStretch()
                }
            }
            "osd-height" -> {
                if (lastOsdHeight != value) {
                    lastOsdHeight = value
                    scheduleDebouncedAmbientStretch()
                }
            }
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
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastTracksUpdateTimeMs >= 150L) {
                    updateTracks()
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
                    Log.d("MPVPlayerEngine", "Active hardware decoder changed: $newVal")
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
                val now = android.os.SystemClock.uptimeMillis()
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
                Log.d("MPVPlayerEngine", "[TIMING] MPV_EVENT_START_FILE at ${System.currentTimeMillis() - loadStartTimeMs}ms from loadVideo")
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
                Log.d("MPVPlayerEngine", "[TIMING] MPV_EVENT_FILE_LOADED: Media ready and playing in ${elapsed}ms for $currentLoadingUri")
                _playbackState.value = PlayerState.Playing
                _isPlaying.value = true
                updateTracks()
                updateActiveAudioDecoderInfo()
                applyDefaultLanguagePreferences()
                updateChapters()
                togglePerformanceOverlayFromConf()
                evaluateHdrType()
                val settings = settingsRepo.playbackSettingsFlow.value
                setAmbientMode(settings.isAmbientModeEnabled, settings.ambientBlurStyle)
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                PerfTracer.markFirstVideoFrameRendered("playback_restart")
                if (!_isFirstFrameRendered.value) {
                    _isFirstFrameRendered.value = true
                }
                // Do not re-query track lists during seek / playback restart.
            }
            16 -> { // MPV_EVENT_TRACKS_CHANGED
                Log.d("MPVPlayerEngine", "Tracks changed event received ($eventId)")
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastTracksUpdateTimeMs >= 150L) {
                    updateTracks()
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

    fun reloadMpvConfig() {
        val mpvConfFile = File(context.filesDir, "mpv.conf")
        if (!mpvConfFile.exists()) return
        Log.d("MPVPlayerEngine", "Reloading mpv.conf options")
        try {
            showPerformanceOverlayFromConf = false
            mpvConfFile.forEachLine { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    val eqIdx = trimmed.indexOf('=')
                    if (eqIdx != -1) {
                        val key = trimmed.substring(0, eqIdx).trim()
                        val value = trimmed.substring(eqIdx + 1).trim()
                        if (key.isNotEmpty()) {
                            if (key == "demuxer-lavf-probe-info") baseProbeInfo = value
                            if (key == "demuxer-lavf-analyzeduration") baseAnalyzeDuration = value
                            if (key == "demuxer-lavf-probesize") baseProbeSize = value
                            if (key == "stats-ring" && value == "yes") showPerformanceOverlayFromConf = true
                            try {
                                MPVLib.setPropertyString(key, value)
                            } catch (_: Exception) {
                                try {
                                    MPVLib.setOptionString(key, value)
                                } catch (_: Exception) {}
                            }
                        }
                    } else {
                        val key = trimmed
                        if (key == "stats-ring") showPerformanceOverlayFromConf = true
                        try {
                            MPVLib.setPropertyString(key, "yes")
                        } catch (_: Exception) {
                            try {
                                MPVLib.setOptionString(key, "yes")
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MPVPlayerEngine", "Error reloading mpv.conf", e)
        }
    }

    private fun togglePerformanceOverlayFromConf() {
        if (showPerformanceOverlayFromConf) {
            try {
                MPVLib.command("script-binding", "stats/display-stats")
                Log.d("MPVPlayerEngine", "Performance overlay displayed via script-binding")
            } catch (e: Exception) {
                Log.e("MPVPlayerEngine", "Failed to toggle performance overlay", e)
            }
        }
    }

    private fun copyRequiredAssets(context: Context) {
        val mpvFontsDir = File(context.filesDir, "mpv_fonts").apply { mkdirs() }
        val subfontFile = File(context.filesDir, "subfont.ttf")
        val cacertFile = File(context.filesDir, "cacert.pem")
        if (!assetsCopied || !subfontFile.exists() || subfontFile.length() == 0L ||
            !cacertFile.exists() || cacertFile.length() == 0L
        ) {
            try {
                `is`.xyz.mpv.Utils.copyAssets(context)
            } catch (e: Exception) {
                Log.e("MPVPlayerEngine", "Utils.copyAssets failed, falling back to manual copy", e)
            }

            listOf(subfontFile to "subfont.ttf", cacertFile to "cacert.pem").forEach { (destFile, fileName) ->
                if (!destFile.exists() || destFile.length() == 0L) {
                    try {
                        context.assets.open(fileName).use { input ->
                            FileOutputStream(destFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        Log.d("MPVPlayerEngine", "Copied asset $fileName to ${destFile.absolutePath}")
                    } catch (e: Exception) {
                        Log.e("MPVPlayerEngine", "Failed to copy asset: $fileName", e)
                    }
                }
            }
        }

        // Seed minimal font directory for libass so it does not scan 200+ fonts in /system/fonts
        val neededFonts = listOf(
            "Roboto-Regular.ttf",
            "Roboto-Bold.ttf",
            "NotoSerif-Regular.ttf",
            "DroidSansMono.ttf"
        )
        for (fontName in neededFonts) {
            val dest = File(mpvFontsDir, fontName)
            if (!dest.exists()) {
                val src = File("/system/fonts", fontName)
                if (src.exists() && src.canRead()) {
                    try {
                        src.copyTo(dest, overwrite = false)
                    } catch (_: Exception) {}
                }
            }
        }
        val fallbackFontDest = File(mpvFontsDir, "subfont.ttf")
        if (!fallbackFontDest.exists() && subfontFile.exists()) {
            try {
                subfontFile.copyTo(fallbackFontDest, overwrite = false)
            } catch (_: Exception) {}
        }

        assetsCopied = true
    }

    private fun evaluateHdrType() {
        val gamma = cachedGamma
        val colormatrix = cachedColormatrix
        val primaries = cachedPrimaries
        val sigPeak = cachedSigPeak
        val codec = runCatching { MPVLib.getPropertyString("video-codec")?.lowercase() }.getOrNull()
        val format = runCatching { MPVLib.getPropertyString("video-format")?.lowercase() }.getOrNull()
        val titleAndUri = ((_mediaTitle.value.ifBlank { "" }) + " " + (currentLoadingUri ?: "")).lowercase()

        val detected = when {
            // 1. Dolby Vision detection
            (colormatrix != null && (colormatrix.contains("dolby") || colormatrix.contains("dovi"))) ||
            (codec != null && (codec.startsWith("dvh") || codec.startsWith("dva") || codec == "dvav" || codec == "dav1")) ||
            (format != null && (format.startsWith("dvh") || format.startsWith("dva"))) ||
            Regex("""\b(dovi|dv|dolby[.\s-]?vision)\b""").containsMatchIn(titleAndUri) -> {
                HdrType.DOLBY_VISION
            }
            // 2. HDR10+ detection
            Regex("""\b(hdr10\+|hdr10plus)\b""").containsMatchIn(titleAndUri) -> {
                HdrType.HDR10_PLUS
            }
            // 3. HLG detection
            gamma == "hlg" || gamma == "arib-std-b67" || Regex("""\bhlg\b""").containsMatchIn(titleAndUri) -> {
                HdrType.HLG
            }
            // 4. HDR10 detection (PQ transfer curve)
            gamma == "pq" || gamma == "smpte2084" || Regex("""\bhdr10\b""").containsMatchIn(titleAndUri) -> {
                HdrType.HDR10
            }
            // 5. Generic HDR (BT.2020 WCG or signal peak > 1.0)
            primaries == "bt.2020" || sigPeak > 1.0 || Regex("""\bhdr\b""").containsMatchIn(titleAndUri) -> {
                HdrType.HDR
            }
            else -> HdrType.NONE
        }

        if (detected != HdrType.NONE || _hdrType.value == HdrType.NONE) {
            _hdrType.value = detected
        }
    }
}