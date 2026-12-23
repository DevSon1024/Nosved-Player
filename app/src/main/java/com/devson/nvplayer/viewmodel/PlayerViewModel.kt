package com.devson.nvplayer.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.devson.nvplayer.data.database.AppDatabase
import com.devson.nvplayer.data.repository.EnhanceMode
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.delegate.PlaybackCoreController
import com.devson.nvplayer.player.delegate.QueueHistoryController
import com.devson.nvplayer.player.delegate.SubtitleController
import com.devson.nvplayer.player.delegate.VisualEffectsController
import com.devson.nvplayer.player.engine.MPVPlayerEngine
import com.devson.nvplayer.player.engine.PlayerEngine
import com.devson.nvplayer.player.engine.PlayerState
import com.devson.nvplayer.player.engine.SeekbarState
import com.devson.nvplayer.player.model.AudioDecoderMode
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.HdrType
import com.devson.nvplayer.player.model.StereoMode
import com.devson.nvplayer.player.model.TrackInfo
import com.devson.nvplayer.player.state.PreFetchedVideoMetadata
import com.devson.nvplayer.player.state.SeekPreviewState
import com.devson.nvplayer.data.media.SeekThumbnailExtractor
import com.devson.nvplayer.player.tracker.WatchTracker
import com.devson.nvplayer.util.PerfTracer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Thin coordinator ViewModel managing media playback state and delegating domain logic
 * to focused feature controllers under [com.devson.nvplayer.player.delegate].
 */
class PlayerViewModel(
    application: Application,
    private val playerEngine: PlayerEngine,
    val watchTracker: WatchTracker = WatchTracker(
        AppDatabase.getDatabase(application)
    )
) : AndroidViewModel(application) {

    // Expose flows from the MPV player engine
    val isPlaying: StateFlow<Boolean> = playerEngine.isPlaying
    val currentPosition: StateFlow<Long> = playerEngine.currentPosition
    val duration: StateFlow<Long> = playerEngine.duration
    val seekbarState: StateFlow<SeekbarState> = playerEngine.seekbarState
    val playbackState: StateFlow<PlayerState> = playerEngine.playbackState
    val videoWidth: StateFlow<Long> = playerEngine.videoWidth
    val videoHeight: StateFlow<Long> = playerEngine.videoHeight
    val videoRotation: StateFlow<Long> = playerEngine.videoRotation
    val currentSubtitleText: StateFlow<String> = playerEngine.currentSubtitleText
    val subtitleTracks: StateFlow<List<TrackInfo>> = playerEngine.subtitleTracks
    val audioTracks: StateFlow<List<TrackInfo>> = playerEngine.audioTracks
    val chapters: StateFlow<List<ChapterInfo>> = playerEngine.chapters
    val hwdecCurrent: StateFlow<String> = playerEngine.hwdecCurrent
    val activeAudioDecoder: StateFlow<String> = playerEngine.activeAudioDecoder
    val audioDecoderError: StateFlow<String?> = playerEngine.audioDecoderError
    val audioDecoderMode: StateFlow<AudioDecoderMode> = playerEngine.audioDecoderMode
    val bufferedPosition: StateFlow<Long> = playerEngine.bufferedPosition
    val mediaTitle: StateFlow<String> = playerEngine.mediaTitle
    val hdrType: StateFlow<HdrType> = playerEngine.hdrType
    val frameDropCount: StateFlow<Long> = playerEngine.frameDropCount
    val decoderFrameDropCount: StateFlow<Long> = playerEngine.decoderFrameDropCount
    val isFirstFrameRendered: StateFlow<Boolean> = playerEngine.isFirstFrameRendered

    val isNetworkStream = MutableStateFlow(false)

    private val _currentUri = MutableStateFlow<Uri?>(null)
    val currentUri: StateFlow<Uri?> = _currentUri.asStateFlow()

    private val _preFetchedMetadata = MutableStateFlow<PreFetchedVideoMetadata?>(null)
    val preFetchedMetadata: StateFlow<PreFetchedVideoMetadata?> = _preFetchedMetadata.asStateFlow()

    private val _seekPreviewState = MutableStateFlow(SeekPreviewState())
    val seekPreviewState: StateFlow<SeekPreviewState> = _seekPreviewState.asStateFlow()

    private var dragStartPositionMs: Long = 0L
    private var isScrubbing: Boolean = false
    private var scrubPositionMs: Long = 0L
    private var lastLiveSeekTimeMs: Long = 0L

    @Volatile
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekTimeoutJob: Job? = null

    private val seekThumbnailExtractor = SeekThumbnailExtractor(viewModelScope) { bitmap ->
        val current = _seekPreviewState.value
        if (current.isVisible && current.showThumbnailBox) {
            _seekPreviewState.value = current.copy(thumbnail = bitmap)
        }
    }

    private var isVideoLoaded = false

    private val settingsRepo = PlaybackSettingsRepository(application.applicationContext)
    val playbackSettings = settingsRepo.playbackSettingsFlow

    private val playbackCoreController: PlaybackCoreController = PlaybackCoreController(
        application = application,
        scope = viewModelScope,
        playerEngine = playerEngine,
        settingsRepo = settingsRepo,
        watchTracker = watchTracker,
        isVideoLoaded = { isVideoLoaded },
        currentUri = { _currentUri.value },
        onSaveProgress = { savePlaybackProgress() }
    )

    private val visualEffectsController = VisualEffectsController(
        application = application,
        scope = viewModelScope,
        playerEngine = playerEngine,
        settingsRepo = settingsRepo,
        isVideoLoaded = { isVideoLoaded },
        currentUri = { _currentUri.value }
    )

    private val queueHistoryController = QueueHistoryController(
        application = application,
        scope = viewModelScope,
        playerEngine = playerEngine,
        watchTracker = watchTracker,
        currentUriFlow = currentUri,
        isNetworkStreamFlow = isNetworkStream,
        playbackSpeedProvider = { playbackCoreController.playbackSpeed.value },
        onSeekTo = { pos -> seekTo(pos) }
    )

    private val subtitleController = SubtitleController(
        application = application,
        scope = viewModelScope,
        playerEngine = playerEngine,
        settingsRepo = settingsRepo,
        isVideoLoaded = { isVideoLoaded },
        currentUri = { _currentUri.value },
        queueList = { queueHistoryController.queueList.value }
    )

    val networkSpeedBytesPerSec: MutableStateFlow<Long> = playbackCoreController.networkSpeedBytesPerSec
    val bufferDurationSeconds: MutableStateFlow<Double> = playbackCoreController.bufferDurationSeconds
    val isHwSupported: StateFlow<Boolean> = playbackCoreController.isHwSupported
    val playbackSpeed: StateFlow<Float> = playbackCoreController.playbackSpeed
    val isDynamicSpeedActive: StateFlow<Boolean> = playbackCoreController.isDynamicSpeedActive
    val savedBrightness: StateFlow<Float> = playbackCoreController.savedBrightness
    val savedVolume: StateFlow<Int> = playbackCoreController.savedVolume
    val audioBoosterEnabled: StateFlow<Boolean> = playbackCoreController.audioBoosterEnabled
    val audioBoostVolume: StateFlow<Int> = playbackCoreController.audioBoostVolume
    val audioDelayMs: StateFlow<Long> = playbackCoreController.audioDelayMs
    val isHybridSubtitleActive: StateFlow<Boolean> = subtitleController.isHybridSubtitleActive

    val isFrameCaptureMode: StateFlow<Boolean> = visualEffectsController.isFrameCaptureMode
    val currentFrame: StateFlow<Long> = visualEffectsController.currentFrame
    val totalFrames: StateFlow<Long> = visualEffectsController.totalFrames

    val playlist: StateFlow<List<Uri>> = queueHistoryController.playlist
    val hasNext: StateFlow<Boolean> = queueHistoryController.hasNext
    val hasPrevious: StateFlow<Boolean> = queueHistoryController.hasPrevious
    val queueList: StateFlow<List<Video>> = queueHistoryController.queueList
    val isQueueVisible: StateFlow<Boolean> = queueHistoryController.isQueueVisible
    val currentVideoId: StateFlow<String?> = queueHistoryController.currentVideoId
    val activePlaylistId: StateFlow<Long?> = queueHistoryController.activePlaylistId
    val activePlaylistName: StateFlow<String?> = queueHistoryController.activePlaylistName

    init {
        viewModelScope.launch {
            playbackState.collect { state ->
                if (state is PlayerState.Playing) {
                    queueHistoryController.restorePlaybackProgressIfNeeded()
                    subtitleController.autoDetectAndLoadSubtitlesIfNeeded()
                    visualEffectsController.onPlaybackStarted()
                } else if (state is PlayerState.Ended) {
                    queueHistoryController.clearPlaybackProgress()
                }
            }
        }

        // Auto-play next video when current finishes, if setting is enabled
        viewModelScope.launch {
            playbackState.collect { state ->
                if (state is PlayerState.Ended && playbackSettings.value.autoPlayEnabled) {
                    playNext()
                }
            }
        }

        // Anti-snap-back lock release when MPV catches up to pending seek target
        viewModelScope.launch {
            playerEngine.currentPosition.collect { mpvPosMs ->
                val pending = pendingSeekTargetMs
                if (pending != null && abs(mpvPosMs - pending) <= 1200L) {
                    pendingSeekTargetMs = null
                    pendingSeekTimeoutJob?.cancel()
                    pendingSeekTimeoutJob = null
                }
            }
        }
    }

    fun setDynamicSpeedActive(active: Boolean) = playbackCoreController.setDynamicSpeedActive(active)

    fun setQueue(queue: List<Video>) = queueHistoryController.setQueue(queue)

    fun setQueueVisible(visible: Boolean) = queueHistoryController.setQueueVisible(visible)

    fun setPlaylistContext(playlistId: Long?, playlistName: String?) =
        queueHistoryController.setPlaylistContext(playlistId, playlistName)

    fun selectQueueVideo(video: Video) {
        changeVideo(Uri.parse(video.uri))
        play()
    }

    fun saveBrightness(brightness: Float) = playbackCoreController.saveBrightness(brightness)

    fun saveVolume(volume: Int) = playbackCoreController.saveVolume(volume)

    fun toggleAudioBooster(enabled: Boolean) = playbackCoreController.toggleAudioBooster(enabled)

    fun setAudioBoostVolume(volume: Int) = playbackCoreController.setAudioBoostVolume(volume)

    fun cycleAspectMode() = playbackCoreController.cycleAspectMode()

    /**
     * Prepares media Uri and SAF permissions in advance before loading file in the native engine.
     */
    fun prepareVideo(
        uri: Uri,
        playlistUris: List<Uri> = emptyList(),
        initialWidth: Int = 0,
        initialHeight: Int = 0,
        initialRotation: Int = 0,
        initialPositionMs: Long = 0L
    ) {
        PerfTracer.markPrepareVideoStart()
        val prepStartTime = System.currentTimeMillis()
        Log.d(TAG, "[TIMING] prepareVideo started for URI: $uri, playlist size: ${playlistUris.size} at $prepStartTime")
        if (isFrameCaptureMode.value) {
            exitFrameCaptureMode()
        }
        playerEngine.prepareMediaSession(uri.toString())
        _currentUri.value = uri
        queueHistoryController.setPlaylist(playlistUris)
        queueHistoryController.resetForNewVideo(initialPositionMs)

        val initialMatchedVideo = queueList.value.firstOrNull { it.uri == uri.toString() }
        val effectiveWidth = if (initialWidth > 0) initialWidth else (initialMatchedVideo?.width ?: 0)
        val effectiveHeight = if (initialHeight > 0) initialHeight else (initialMatchedVideo?.height ?: 0)

        if (effectiveWidth > 0 && effectiveHeight > 0) {
            _preFetchedMetadata.value = PreFetchedVideoMetadata(effectiveWidth, effectiveHeight, initialRotation)
        } else {
            _preFetchedMetadata.value = null
            viewModelScope.launch(Dispatchers.IO) {
                val cached = try {
                    AppDatabase.getDatabase(getApplication()).videoMetadataDao().getMetadataByUri(uri.toString())
                } catch (_: Exception) { null }
                if (cached != null && cached.width > 0 && cached.height > 0) {
                    _preFetchedMetadata.value = PreFetchedVideoMetadata(cached.width, cached.height, initialRotation)
                } else {
                    val meta = playbackCoreController.preFetchVideoMetadata(uri)
                    if (meta.width > 0 && meta.height > 0) {
                        _preFetchedMetadata.value = meta
                    }
                    Log.d(TAG, "Pre-fetched metadata for $uri: w=${meta.width}, h=${meta.height}, r=${meta.rotation}")
                }
            }
        }

        queueHistoryController.updateNavigationStates(uri)
        queueHistoryController.syncQueueWithPlaylist(playlistUris)

        isVideoLoaded = false
        seekThumbnailExtractor.closeSession()
        seekThumbnailExtractor.clearCache()
        _seekPreviewState.value = SeekPreviewState()
        subtitleController.resetForNewVideo()
        playbackCoreController.resetForNewVideo()
        val scheme = uri.scheme
        isNetworkStream.value = scheme == "http" || scheme == "https"

        queueHistoryController.recordVideoPrepared(uri, fallbackTitle = null)

        try {
            val contentResolver = getApplication<Application>().contentResolver
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Log.d(TAG, "Successfully persisted URI read permission")
        } catch (e: Exception) {
            Log.w(TAG, "Could not persist URI read permission: ${e.localizedMessage}")
        }
        PerfTracer.markPrepareVideoEnd()
    }

    /**
     * Triggers active native video file loading once rendering surface is created and attached.
     */
    fun loadVideoIfNeeded() {
        val uri = _currentUri.value
        if (uri != null && !isVideoLoaded) {
            val loadStart = System.currentTimeMillis()
            Log.d(TAG, "[TIMING] loadVideoIfNeeded started for: $uri at $loadStart")
            val settings = playbackSettings.value

            playbackCoreController.applyOnVideoLoad(settings)
            visualEffectsController.applyOnVideoLoad(settings)
            playerEngine.applySubtitleSettings(settings)

            val matchedVideo = queueList.value.firstOrNull { it.uri == uri.toString() }
            val isAviHint = when {
                matchedVideo != null -> {
                    val isAvi = MPVPlayerEngine.isAviPathOrName(matchedVideo.path) ||
                        MPVPlayerEngine.isAviPathOrName(matchedVideo.title)
                    val isKnownNonAvi = MPVPlayerEngine.isKnownNonAviPathOrName(matchedVideo.path) ||
                        MPVPlayerEngine.isKnownNonAviPathOrName(matchedVideo.title)
                    if (isAvi) true else if (isKnownNonAvi) false else null
                }
                else -> null
            }
            playerEngine.loadVideo(uri, isAviHint)
            isVideoLoaded = true
            Log.d(TAG, "[TIMING] loadVideoIfNeeded pre-configuration dispatched in ${System.currentTimeMillis() - loadStart}ms")
        }
    }

    /**
     * Persists URI read permission for Storage Access Framework and plays the file directly.
     */
    fun loadVideo(uri: Uri, playlistUris: List<Uri> = emptyList()) {
        prepareVideo(uri, playlistUris)
        loadVideoIfNeeded()
    }

    fun playNext() {
        val nextUri = queueHistoryController.getNextUri(_currentUri.value) ?: return
        changeVideo(nextUri)
        play()
    }

    fun playPrevious() {
        val prevUri = queueHistoryController.getPreviousUri(_currentUri.value) ?: return
        changeVideo(prevUri)
        play()
    }

    private fun changeVideo(uri: Uri) {
        savePlaybackProgress()
        Log.d(TAG, "Changing video to: $uri")
        _currentUri.value = uri

        val matchedVideo = queueList.value.firstOrNull { it.uri == uri.toString() }
        if (matchedVideo != null && matchedVideo.width > 0 && matchedVideo.height > 0) {
            _preFetchedMetadata.value = PreFetchedVideoMetadata(matchedVideo.width, matchedVideo.height, 0)
        } else {
            _preFetchedMetadata.value = null
        }
        viewModelScope.launch {
            val meta = playbackCoreController.preFetchVideoMetadata(uri)
            if (meta.width > 0 && meta.height > 0) {
                _preFetchedMetadata.value = meta
            }
            Log.d(TAG, "Pre-fetched metadata for $uri: w=${meta.width}, h=${meta.height}, r=${meta.rotation}")
        }

        isVideoLoaded = false
        seekThumbnailExtractor.closeSession()
        seekThumbnailExtractor.clearCache()
        _seekPreviewState.value = SeekPreviewState()
        queueHistoryController.resetForNewVideo()
        subtitleController.resetForNewVideo()
        playbackCoreController.resetForNewVideo()
        val scheme = uri.scheme
        isNetworkStream.value = scheme == "http" || scheme == "https"

        queueHistoryController.recordVideoPrepared(uri, fallbackTitle = mediaTitle.value.ifBlank { null })

        try {
            val contentResolver = getApplication<Application>().contentResolver
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            Log.w(TAG, "Could not persist URI permission: ${e.localizedMessage}")
        }
        loadVideoIfNeeded()
        queueHistoryController.updateNavigationStates(uri)
    }

    fun isVaultMedia(uri: String?, path: String?, folderName: String?): Boolean =
        queueHistoryController.isVaultMedia(uri, path, folderName)

    fun play() = playbackCoreController.play()

    fun savePlaybackProgress(): Unit = queueHistoryController.savePlaybackProgress()

    fun insertOrUpdateHistory(video: Video) = queueHistoryController.insertOrUpdateHistory(video)

    fun clearPlaybackProgress() = queueHistoryController.clearPlaybackProgress()

    fun pause() = playbackCoreController.pause()

    fun togglePlayback() = playbackCoreController.togglePlayback()

    fun seekTo(position: Long, precise: Boolean = true): Unit = playbackCoreController.seekTo(position, precise)

    fun setScrubbing(isScrubbing: Boolean) = playbackCoreController.setScrubbing(isScrubbing)

    fun resolveDisplayedPositionMs(): Long {
        return when {
            isScrubbing -> scrubPositionMs
            pendingSeekTargetMs != null -> pendingSeekTargetMs ?: playerEngine.currentPosition.value
            else -> playerEngine.currentPosition.value
        }
    }

    private fun resolveChapterTitle(positionMs: Long): String? {
        return chapters.value.lastOrNull { it.timeMs <= positionMs }?.title?.takeIf { it.isNotBlank() }
    }

    fun onSeekDragStart(currentPositionMs: Long) {
        pendingSeekTimeoutJob?.cancel()
        pendingSeekTimeoutJob = null
        pendingSeekTargetMs = null
        dragStartPositionMs = currentPositionMs
        isScrubbing = true
        scrubPositionMs = currentPositionMs
        lastLiveSeekTimeMs = 0L

        if (!playbackSettings.value.isSeekThumbnailEnabled) {
            _seekPreviewState.value = SeekPreviewState()
            return
        }

        val uri = _currentUri.value
        val showThumb = !isNetworkStream.value
        if (showThumb && uri != null) {
            seekThumbnailExtractor.openSession(getApplication(), uri, duration.value)
        }
        val maxDur = duration.value.coerceAtLeast(1L)
        val startFraction = (currentPositionMs.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f)
        val cached = if (showThumb) {
            seekThumbnailExtractor.getCachedThumbnail(currentPositionMs, duration.value)
        } else {
            null
        }
        _seekPreviewState.value = SeekPreviewState(
            isVisible = true,
            targetPositionMs = currentPositionMs,
            deltaMs = 0L,
            thumbFraction = startFraction,
            thumbnail = cached,
            showThumbnailBox = showThumb,
            chapterTitle = resolveChapterTitle(currentPositionMs)
        )
    }

    fun onSeekDragUpdate(targetPositionMs: Long, fraction: Float) {
        val maxDur = duration.value.coerceAtLeast(0L)
        val clampedPos = if (maxDur > 0L) targetPositionMs.coerceIn(0L, maxDur) else targetPositionMs.coerceAtLeast(0L)
        val clampedFraction = fraction.coerceIn(0f, 1f)
        scrubPositionMs = clampedPos

        if (!playbackSettings.value.isSeekThumbnailEnabled) {
            _seekPreviewState.value = SeekPreviewState()
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastLiveSeekTimeMs >= 65L) {
                lastLiveSeekTimeMs = now
                seekTo(clampedPos, precise = false)
            }
            return
        }

        val showThumb = !isNetworkStream.value
        val cached = if (showThumb) {
            seekThumbnailExtractor.getCachedThumbnail(clampedPos, duration.value)
        } else {
            null
        }

        if (showThumb && cached == null) {
            seekThumbnailExtractor.requestThumbnail(clampedPos)
        }

        val previousThumb = if (showThumb) _seekPreviewState.value.thumbnail else null
        _seekPreviewState.value = SeekPreviewState(
            isVisible = true,
            targetPositionMs = clampedPos,
            deltaMs = clampedPos - dragStartPositionMs,
            thumbFraction = clampedFraction,
            thumbnail = cached ?: previousThumb,
            showThumbnailBox = showThumb,
            chapterTitle = resolveChapterTitle(clampedPos)
        )
    }

    fun onSeekDragEnd(finalPositionMs: Long) {
        val maxDur = duration.value.coerceAtLeast(0L)
        val clampedFinal = if (maxDur > 0L) finalPositionMs.coerceIn(0L, maxDur) else finalPositionMs.coerceAtLeast(0L)
        pendingSeekTargetMs = clampedFinal
        isScrubbing = false
        _seekPreviewState.value = SeekPreviewState()
        seekThumbnailExtractor.closeSession()
        seekTo(clampedFinal, precise = true)
        pendingSeekTimeoutJob?.cancel()
        pendingSeekTimeoutJob = viewModelScope.launch {
            delay(300L)
            pendingSeekTargetMs = null
        }
    }

    fun onSeekDragCancel() {
        isScrubbing = false
        pendingSeekTargetMs = null
        pendingSeekTimeoutJob?.cancel()
        pendingSeekTimeoutJob = null
        _seekPreviewState.value = SeekPreviewState()
        seekThumbnailExtractor.closeSession()
    }

    fun onSeekTap(tappedPositionMs: Long) {
        val maxDur = duration.value.coerceAtLeast(0L)
        val clampedTarget = if (maxDur > 0L) tappedPositionMs.coerceIn(0L, maxDur) else tappedPositionMs.coerceAtLeast(0L)
        pendingSeekTargetMs = clampedTarget
        isScrubbing = false
        seekTo(clampedTarget, precise = true)
        pendingSeekTimeoutJob?.cancel()
        pendingSeekTimeoutJob = viewModelScope.launch {
            delay(300L)
            pendingSeekTargetMs = null
        }
    }

    fun setPlaybackSpeed(speed: Float) = playbackCoreController.setPlaybackSpeed(speed)

    fun cycleSubtitle() = subtitleController.cycleSubtitle()

    fun cycleAudio() = playbackCoreController.cycleAudio()

    fun selectSubtitleTrack(id: Int) = subtitleController.selectSubtitleTrack(id)

    fun importSubtitle(uri: Uri, select: Boolean = true) = subtitleController.importSubtitle(uri, select)

    fun selectAudioTrack(id: Int) = playbackCoreController.selectAudioTrack(id)

    fun toggleUseSwAudioDecoder(enabled: Boolean) = playbackCoreController.toggleUseSwAudioDecoder(enabled)

    fun setAudioDelay(delayMs: Long) = playbackCoreController.setAudioDelay(delayMs)

    fun adjustAudioDelay(deltaMs: Long) = playbackCoreController.adjustAudioDelay(deltaMs)

    fun toggleAvSync(enabled: Boolean) = playbackCoreController.toggleAvSync(enabled)

    fun setStereoMode(mode: StereoMode) = playbackCoreController.setStereoMode(mode)

    fun setAudioDecoderMode(mode: AudioDecoderMode) = playbackCoreController.setAudioDecoderMode(mode)

    fun selectChapter(index: Int) = playbackCoreController.selectChapter(index)

    fun toggleDataSaver(enabled: Boolean) = playbackCoreController.toggleDataSaver(
        enabled = enabled,
        isNetworkStream = isNetworkStream.value,
        onResetPositionRestored = { queueHistoryController.isPositionRestored = false }
    )

    fun cycleDecoder() = playbackCoreController.cycleDecoder()

    fun updateDecoderMode(mode: DecoderMode) = playbackCoreController.updateDecoderMode(mode)

    fun setSubtitleDelay(delayMs: Long) = subtitleController.setSubtitleDelay(delayMs)

    fun setSubtitleVerticalOffsetLive(offset: Float) = subtitleController.setSubtitleVerticalOffsetLive(offset)

    fun setSubtitleStyle(scale: Float, font: String, bold: Boolean) =
        subtitleController.setSubtitleStyle(scale, font, bold)

    fun seekNextSubtitle() = subtitleController.seekNextSubtitle()

    fun seekPrevSubtitle() = subtitleController.seekPrevSubtitle()

    fun updateCustomPlaybackSpeed(speed: Float) = playbackCoreController.updateCustomPlaybackSpeed(speed)

    fun updateIsBottomLayoutEnabled(enabled: Boolean) = playbackCoreController.updateIsBottomLayoutEnabled(enabled)

    fun updateShowControlGradients(show: Boolean) = playbackCoreController.updateShowControlGradients(show)

    fun updateTapAndHoldSpeed(speed: Float) = playbackCoreController.updateTapAndHoldSpeed(speed)

    fun updateDoubleTapSeekDuration(durationMs: Long) = playbackCoreController.updateDoubleTapSeekDuration(durationMs)

    fun updateEnhanceMode(mode: EnhanceMode) = visualEffectsController.updateEnhanceMode(mode)

    fun updateEnhanceSaturation(value: Int) = visualEffectsController.updateEnhanceSaturation(value)

    fun updateEnhanceContrast(value: Int) = visualEffectsController.updateEnhanceContrast(value)

    fun updateEnhanceBrightness(value: Int) = visualEffectsController.updateEnhanceBrightness(value)

    fun updateEnhanceGamma(value: Int) = visualEffectsController.updateEnhanceGamma(value)

    fun updateEnhanceHue(value: Int) = visualEffectsController.updateEnhanceHue(value)

    fun takeVideoScreenshot() = visualEffectsController.takeVideoScreenshot()

    fun enterFrameCaptureMode() = visualEffectsController.enterFrameCaptureMode()

    fun exitFrameCaptureMode() = visualEffectsController.exitFrameCaptureMode()

    fun stepFrameForward() = visualEffectsController.stepFrameForward()

    fun stepFrameBackward() = visualEffectsController.stepFrameBackward()

    fun onFrameSliderScrubbing(targetFrame: Long) = visualEffectsController.onFrameSliderScrubbing(targetFrame)

    fun onFrameSliderReleased(targetFrame: Long) = visualEffectsController.onFrameSliderReleased(targetFrame)

    override fun onCleared() {
        pendingSeekTimeoutJob?.cancel()
        pendingSeekTargetMs = null
        isScrubbing = false
        seekThumbnailExtractor.closeSession()
        seekThumbnailExtractor.clearCache()
        visualEffectsController.clear()
        subtitleController.clear()
        queueHistoryController.flushOnCleared()
        super.onCleared()
        Log.d(TAG, "PlayerViewModel cleared, releasing resources")
        // RELEASE FIX: Unregister the SharedPreferences listener to break the strong reference
        // that SharedPreferences holds to the repository lambda (prevents GC leak in release).
        settingsRepo.close()
        playerEngine.release()
    }

    /**
     * Custom Factory to instantiate PlayerViewModel without dependency injection frameworks (Hilt).
     */
    class Factory(
        private val application: Application,
        private val playerEngine: PlayerEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(PlayerViewModel::class.java)) {
                return PlayerViewModel(application, playerEngine) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private companion object {
        const val TAG = "PlayerViewModel"
    }
}
