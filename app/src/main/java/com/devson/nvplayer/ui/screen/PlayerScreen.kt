package com.devson.nvplayer.ui.screen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devson.nvplayer.data.repository.OrientationMode
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.data.repository.SoftButtonMode
import com.devson.nvplayer.domain.model.LayoutMode
import com.devson.nvplayer.domain.model.PlayerButton
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.engine.PlayerState
import com.devson.nvplayer.player.engine.SeekbarState
import com.devson.nvplayer.player.model.AspectMode
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.HdrType
import com.devson.nvplayer.player.model.TrackInfo
import com.devson.nvplayer.player.service.MediaPlaybackService
import com.devson.nvplayer.player.state.PreFetchedVideoMetadata
import com.devson.nvplayer.ui.common.ComposeSubtitleOverlay
import com.devson.nvplayer.ui.screen.player.LockedControlsOverlay
import com.devson.nvplayer.ui.screen.player.PlayerControlsOverlay
import com.devson.nvplayer.ui.screen.player.PlayerErrorOverlay
import com.devson.nvplayer.ui.screen.player.PlayerGestureLayer
import com.devson.nvplayer.ui.screen.player.PlayerHudOverlays
import com.devson.nvplayer.ui.screen.player.PlayerSheetsHost
import com.devson.nvplayer.ui.screen.player.PlayerVideoSurface
import com.devson.nvplayer.util.OpenDocumentWithInitialUri
import com.devson.nvplayer.util.PerfTracer
import com.devson.nvplayer.util.findActivity
import com.devson.nvplayer.util.formatResolutionCompact
import com.devson.nvplayer.util.formatSize
import com.devson.nvplayer.viewmodel.PlayerViewModel
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

@Composable
fun PlayerScreen(
    playbackState: PlayerState,
    isPlaying: Boolean,
    currentPosition: Long = 0L,
    duration: Long,
    currentUri: Uri?,
    preFetchedMetadata: PreFetchedVideoMetadata? = null,
    videoWidth: Long,
    videoHeight: Long,
    videoRotation: Long,
    playbackSpeed: Float,
    savedBrightness: Float,
    savedVolume: Int,
    onPlayPauseToggle: () -> Unit,
    onSeek: (Long, Boolean) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onCycleSubtitle: () -> Unit,
    onCycleAudio: () -> Unit,
    onBackClick: () -> Unit,
    onSurfaceReady: () -> Unit,
    onSaveBrightness: (Float) -> Unit,
    onSaveVolume: (Int) -> Unit,
    modifier: Modifier = Modifier,
    seekBarStyle: String = "standard",
    hasNext: Boolean = false,
    hasPrevious: Boolean = false,
    onNextClick: () -> Unit = {},
    onPrevClick: () -> Unit = {},
    currentSubtitleText: String = "",
    subtitleTracks: List<TrackInfo> = emptyList(),
    audioTracks: List<TrackInfo> = emptyList(),
    audioBoosterEnabled: Boolean = false,
    audioBoostVolume: Int = 100,
    onToggleAudioBooster: (Boolean) -> Unit = {},
    onSetAudioBoostVolume: (Int) -> Unit = {},
    playbackSettings: PlaybackSettings = PlaybackSettings(),
    settingsActions: PlayerSettingsActions = PlayerSettingsActions(),
    subtitleActions: PlayerSubtitleActions = PlayerSubtitleActions(),
    enhanceActions: PlayerEnhanceActions = PlayerEnhanceActions(),
    chapters: List<ChapterInfo> = emptyList(),
    onSelectChapter: (Int) -> Unit = {},
    currentDecoder: String = "HW",
    onUpdateDecoderMode: (DecoderMode) -> Unit = {},
    isHwSupported: Boolean = true,
    onTakeVideoScreenshot: () -> Unit = {},
    onCycleAspectMode: () -> Unit = {},
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    networkSpeedBytesPerSec: Long = 0L,
    bufferDurationSeconds: Double = 0.0,
    networkSpeedBpsProvider: (() -> Long)? = null,
    bufferDurationSecProvider: (() -> Double)? = null,
    engineMediaTitle: String = "",
    isNetworkStream: Boolean = false,
    bufferedPosition: Long = 0L,
    currentPositionProvider: (() -> Long)? = null,
    bufferedPositionProvider: (() -> Long)? = null,
    isDynamicSpeedActive: Boolean = false,
    onSetDynamicSpeedActive: (Boolean) -> Unit = {},
    viewModel: PlayerViewModel? = null,
    queueList: List<Video> = emptyList(),
    currentVideoId: String? = null,
    isQueueVisible: Boolean = false,
    onQueueVisibleChange: (Boolean) -> Unit = {},
    onQueueVideoClick: (Video) -> Unit = {},
    onUpdateQueueLayoutMode: (LayoutMode) -> Unit = {},
    hdrType: HdrType = HdrType.NONE
) {
    PerfTracer.markPlayerScreenComposition()
    val localContext = LocalContext.current
    val owner = localContext.findActivity() as? ViewModelStoreOwner
    val resolvedViewModel = remember(owner) {
        owner?.let { ViewModelProvider(it)[PlayerViewModel::class.java] }
    }
    val activeViewModel = viewModel ?: resolvedViewModel
    val posProvider: () -> Long = currentPositionProvider
        ?: activeViewModel?.let { vm -> { vm.resolveDisplayedPositionMs() } }
        ?: { currentPosition }
    val bufProvider: () -> Long = bufferedPositionProvider
        ?: activeViewModel?.let { vm -> { vm.bufferedPosition.value } }
        ?: { bufferedPosition }

    val resolvedDuration by (activeViewModel?.duration ?: remember(duration) { MutableStateFlow(duration) }).collectAsStateWithLifecycle()
    val effectiveDuration = if (duration > 0L) duration else resolvedDuration
    val resolvedPlaybackSpeed by (activeViewModel?.playbackSpeed ?: remember(playbackSpeed) { MutableStateFlow(playbackSpeed) }).collectAsStateWithLifecycle()
    val effectivePlaybackSpeed = if (activeViewModel != null) resolvedPlaybackSpeed else playbackSpeed
    val resolvedHasNext by (activeViewModel?.hasNext ?: remember(hasNext) { MutableStateFlow(hasNext) }).collectAsStateWithLifecycle()
    val effectiveHasNext = if (activeViewModel != null) resolvedHasNext else hasNext
    val resolvedHasPrevious by (activeViewModel?.hasPrevious ?: remember(hasPrevious) { MutableStateFlow(hasPrevious) }).collectAsStateWithLifecycle()
    val effectiveHasPrevious = if (activeViewModel != null) resolvedHasPrevious else hasPrevious
    val resolvedIsHwSupported by (activeViewModel?.isHwSupported ?: remember(isHwSupported) { MutableStateFlow(isHwSupported) }).collectAsStateWithLifecycle()
    val effectiveIsHwSupported = if (activeViewModel != null) resolvedIsHwSupported else isHwSupported
    val effectiveCurrentDecoder = if (!effectiveIsHwSupported) DecoderMode.SW.displayName else if (activeViewModel != null) playbackSettings.decoderMode.displayName else currentDecoder
    val resolvedMediaTitle by (activeViewModel?.mediaTitle ?: remember(engineMediaTitle) { MutableStateFlow(engineMediaTitle) }).collectAsStateWithLifecycle()
    val effectiveMediaTitle = engineMediaTitle.ifBlank { resolvedMediaTitle }
    val resolvedSubtitleTracks by (activeViewModel?.subtitleTracks ?: remember(subtitleTracks) { MutableStateFlow(subtitleTracks) }).collectAsStateWithLifecycle()
    val effectiveSubtitleTracks = if (activeViewModel != null) resolvedSubtitleTracks else subtitleTracks
    val resolvedAudioTracks by (activeViewModel?.audioTracks ?: remember(audioTracks) { MutableStateFlow(audioTracks) }).collectAsStateWithLifecycle()
    val effectiveAudioTracks = if (activeViewModel != null) resolvedAudioTracks else audioTracks
    val resolvedAudioBoosterEnabled by (activeViewModel?.audioBoosterEnabled ?: remember(audioBoosterEnabled) { MutableStateFlow(audioBoosterEnabled) }).collectAsStateWithLifecycle()
    val effectiveAudioBoosterEnabled = if (activeViewModel != null) resolvedAudioBoosterEnabled else audioBoosterEnabled
    val resolvedAudioBoostVolume by (activeViewModel?.audioBoostVolume ?: remember(audioBoostVolume) { MutableStateFlow(audioBoostVolume) }).collectAsStateWithLifecycle()
    val effectiveAudioBoostVolume = if (activeViewModel != null) resolvedAudioBoostVolume else audioBoostVolume
    val resolvedChapters by (activeViewModel?.chapters ?: remember(chapters) { MutableStateFlow(chapters) }).collectAsStateWithLifecycle()
    val effectiveChapters = if (activeViewModel != null) resolvedChapters else chapters
    val resolvedIsNetworkStream by (activeViewModel?.isNetworkStream ?: remember(isNetworkStream) { MutableStateFlow(isNetworkStream) }).collectAsStateWithLifecycle()
    val effectiveIsNetworkStream = if (activeViewModel != null) resolvedIsNetworkStream else isNetworkStream
    val resolvedHdrType by (activeViewModel?.hdrType ?: remember(hdrType) { MutableStateFlow(hdrType) }).collectAsStateWithLifecycle()
    val effectiveHdrType = if (activeViewModel != null) resolvedHdrType else hdrType
    val resolvedIsDynamicSpeedActive by (activeViewModel?.isDynamicSpeedActive ?: remember(isDynamicSpeedActive) { MutableStateFlow(isDynamicSpeedActive) }).collectAsStateWithLifecycle()
    val effectiveIsDynamicSpeedActive = if (activeViewModel != null) resolvedIsDynamicSpeedActive else isDynamicSpeedActive
    val resolvedQueueList by (activeViewModel?.queueList ?: remember(queueList) { MutableStateFlow(queueList) }).collectAsStateWithLifecycle()
    val effectiveQueueList = if (activeViewModel != null) resolvedQueueList else queueList
    val resolvedCurrentVideoId by (activeViewModel?.currentVideoId ?: remember(currentVideoId) { MutableStateFlow(currentVideoId) }).collectAsStateWithLifecycle()
    val effectiveCurrentVideoId = if (activeViewModel != null) resolvedCurrentVideoId else currentVideoId
    val resolvedIsQueueVisible by (activeViewModel?.isQueueVisible ?: remember(isQueueVisible) { MutableStateFlow(isQueueVisible) }).collectAsStateWithLifecycle()
    val effectiveIsQueueVisible = if (activeViewModel != null) resolvedIsQueueVisible else isQueueVisible
    val isFirstFrameRendered by (activeViewModel?.isFirstFrameRendered ?: remember { MutableStateFlow(true) }).collectAsStateWithLifecycle()
    val seekbarState by (activeViewModel?.seekbarState ?: remember { MutableStateFlow(SeekbarState()) }).collectAsStateWithLifecycle()

    val effectiveUri = currentUri ?: activeViewModel?.currentUri?.value
    val effectiveWidth = if (videoWidth > 0L) videoWidth else (activeViewModel?.videoWidth?.value ?: 0L)
    val effectiveHeight = if (videoHeight > 0L) videoHeight else (activeViewModel?.videoHeight?.value ?: 0L)

    val currentVideo = remember(effectiveCurrentVideoId, effectiveUri, effectiveMediaTitle, effectiveDuration, effectiveWidth, effectiveHeight, effectiveQueueList) {
        effectiveQueueList.firstOrNull { it.uri == effectiveCurrentVideoId || (effectiveUri != null && it.uri == effectiveUri.toString()) }
            ?: effectiveUri?.let { uri ->
                Video(
                    uri = uri.toString(),
                    title = effectiveMediaTitle.ifBlank { uri.lastPathSegment ?: "Video" },
                    duration = effectiveDuration,
                    folderName = uri.path?.substringBeforeLast('/', "")?.substringAfterLast('/') ?: "",
                    path = uri.path ?: "",
                    size = 0L,
                    width = effectiveWidth.toInt(),
                    height = effectiveHeight.toInt()
                )
            }
    }

    val isFrameCaptureMode by (activeViewModel?.isFrameCaptureMode ?: MutableStateFlow(false)).collectAsStateWithLifecycle()
    val currentFrame by (activeViewModel?.currentFrame ?: MutableStateFlow(0L)).collectAsStateWithLifecycle()
    val totalFrames by (activeViewModel?.totalFrames ?: MutableStateFlow(0L)).collectAsStateWithLifecycle()
    val activeAudioDecoder by (activeViewModel?.activeAudioDecoder ?: MutableStateFlow("")).collectAsStateWithLifecycle()
    val audioDecoderError by (activeViewModel?.audioDecoderError ?: MutableStateFlow(null)).collectAsStateWithLifecycle()

    BackHandler(enabled = isFrameCaptureMode) {
        activeViewModel?.exitFrameCaptureMode()
    }

    DisposableEffect(Unit) {
        onDispose {
            if (activeViewModel?.isFrameCaptureMode?.value == true) {
                activeViewModel.exitFrameCaptureMode()
            }
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockButton by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var showSubtitleSettingsSideSheet by remember { mutableStateOf(false) }
    var showAudioSettingsSideSheet by remember { mutableStateOf(false) }
    var showPlayerSettingsSideSheet by remember { mutableStateOf(false) }
    var showChaptersSideSheet by remember { mutableStateOf(false) }
    var showDecoderSideSheet by remember { mutableStateOf(false) }
    var showEnhanceSettingsSideSheet by remember { mutableStateOf(false) }
    var showImportSubtitleDialog by remember { mutableStateOf(false) }
    var showStatsOverlay by remember { mutableStateOf(false) }

    val safSubtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = OpenDocumentWithInitialUri("primary:Movies")
    ) { uri: Uri? ->
        if (uri != null) {
            activeViewModel?.importSubtitle(uri)
        }
    }

    val topLeftButtons = remember(playbackSettings.topLeftControls) {
        val parsed = playbackSettings.topLeftControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
        listOf(PlayerButton.BACK_ARROW, PlayerButton.VIDEO_TITLE) +
            parsed.filter { it != PlayerButton.BACK_ARROW && it != PlayerButton.VIDEO_TITLE }
    }
    val topRightButtons = remember(playbackSettings.topRightControls) {
        playbackSettings.topRightControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
    }
    val bottomLeftButtons = remember(playbackSettings.bottomLeftControls) {
        playbackSettings.bottomLeftControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
    }
    val bottomRightButtons = remember(playbackSettings.bottomRightControls) {
        playbackSettings.bottomRightControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
    }
    val portraitTopLeftButtons = remember(playbackSettings.portraitTopLeftControls) {
        val parsed = playbackSettings.portraitTopLeftControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
        listOf(PlayerButton.BACK_ARROW, PlayerButton.VIDEO_TITLE) +
            parsed.filter { it != PlayerButton.BACK_ARROW && it != PlayerButton.VIDEO_TITLE }
    }
    val portraitTopRightButtons = remember(playbackSettings.portraitTopRightControls) {
        playbackSettings.portraitTopRightControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
    }
    val portraitBottomButtons = remember(playbackSettings.portraitBottomControls) {
        playbackSettings.portraitBottomControls.split(',').mapNotNull { runCatching { PlayerButton.valueOf(it) }.getOrNull() }
    }
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current

    var aspectOverlayText by remember { mutableStateOf<String?>(null) }
    var isFirstAspectEmission by remember { mutableStateOf(true) }

    LaunchedEffect(playbackSettings.aspectMode) {
        if (isFirstAspectEmission) {
            isFirstAspectEmission = false
        } else {
            aspectOverlayText = when (playbackSettings.aspectMode) {
                AspectMode.FIT -> "Fit Screen"
                AspectMode.STRETCH -> "Stretch"
                AspectMode.CROP -> "Crop"
                AspectMode.ORIGINAL -> "100% Original"
            }
        }
    }

    LaunchedEffect(aspectOverlayText) {
        if (aspectOverlayText != null) {
            delay(500L)
            aspectOverlayText = null
        }
    }

    var videoScale by remember { mutableStateOf(1f) }
    var videoOffset by remember { mutableStateOf(Offset.Zero) }

    val onZoomChange: (Float, Offset) -> Unit = { scaleMultiplier, pan ->
        val newScale = (videoScale * scaleMultiplier).coerceIn(1f, 6f)
        videoScale = newScale
        if (newScale <= 1.01f) {
            videoOffset = Offset.Zero
            videoScale = 1f
        } else {
            val maxX = (newScale - 1f) * 900f
            val maxY = (newScale - 1f) * 500f
            videoOffset = Offset(
                (videoOffset.x + pan.x).coerceIn(-maxX, maxX),
                (videoOffset.y + pan.y).coerceIn(-maxY, maxY)
            )
        }
    }

    val videoTitle: String = remember(currentVideo?.title, effectiveUri, effectiveMediaTitle) {
        val knownTitle = currentVideo?.title
        if (!knownTitle.isNullOrBlank() &&
            !knownTitle.all { it.isDigit() } &&
            !knownTitle.equals("Unknown Video", ignoreCase = true)
        ) {
            val dot = knownTitle.lastIndexOf('.')
            return@remember if (dot > 0) knownTitle.substring(0, dot) else knownTitle
        }

        val activeUri = effectiveUri
        if (activeUri == null) {
            return@remember if (effectiveMediaTitle.isNotBlank()) effectiveMediaTitle else "Local Video"
        }

        val scheme = activeUri.scheme
        val isLocal = scheme == null || scheme == "content" || scheme == "file"

        if (isLocal) {
            val seg = activeUri.lastPathSegment ?: activeUri.toString()
            val name = seg.substringAfterLast('/')
            val isNumericId = name.all { it.isDigit() }
            if (isNumericId && effectiveMediaTitle.isNotBlank() && !effectiveMediaTitle.all { it.isDigit() }) {
                val dot = effectiveMediaTitle.lastIndexOf('.')
                return@remember if (dot > 0) effectiveMediaTitle.substring(0, dot) else effectiveMediaTitle
            }

            val dot = name.lastIndexOf('.')
            val resolvedLocalName = if (dot > 0) name.substring(0, dot) else name
            if (resolvedLocalName.isNotBlank() && !resolvedLocalName.all { it.isDigit() }) {
                return@remember resolvedLocalName
            }
        }

        if (effectiveMediaTitle.isNotBlank()) {
            val cleanTitle = if (effectiveMediaTitle.startsWith("http://") || effectiveMediaTitle.startsWith("https://")) {
                val parsed = runCatching { Uri.parse(effectiveMediaTitle) }.getOrNull()
                parsed?.lastPathSegment ?: effectiveMediaTitle
            } else {
                effectiveMediaTitle
            }
            return@remember cleanTitle
        }

        val seg = activeUri.lastPathSegment ?: activeUri.toString()
        val name = seg.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        if (dot > 0) name.substring(0, dot) else name
    }

    val resolutionLabel = remember(effectiveWidth, effectiveHeight, currentVideo) {
        val h = when {
            effectiveHeight > 0 -> effectiveHeight
            (currentVideo?.height ?: 0) > 0 -> (currentVideo?.height ?: 0).toLong()
            else -> 0L
        }
        if (h > 0) "${h}p" else formatResolutionCompact(currentVideo?.resolution) ?: ""
    }

    var videoCodecLabel by remember(effectiveUri) { mutableStateOf<String?>(null) }
    LaunchedEffect(effectiveUri, playbackState) {
        if (videoCodecLabel != null || playbackState is PlayerState.Idle) return@LaunchedEffect
        val name = currentVideo?.title ?: effectiveUri?.lastPathSegment ?: ""
        val lower = name.lowercase()
        val inferred = when {
            lower.contains("h264") || lower.contains("x264") || lower.contains("avc") -> "H.264"
            lower.contains("hevc") || lower.contains("h265") || lower.contains("x265") -> "HEVC"
            lower.contains("av1") -> "AV1"
            lower.contains("vp9") -> "VP9"
            else -> null
        }
        if (inferred != null) {
            videoCodecLabel = inferred
            return@LaunchedEffect
        }

        val raw = withContext(Dispatchers.IO) {
            runCatching {
                val c = MPVLib.getPropertyString("video-codec")
                if (!c.isNullOrBlank()) c else MPVLib.getPropertyString("video-format")
            }.getOrNull()
        }
        if (!raw.isNullOrBlank()) {
            videoCodecLabel = when (raw.lowercase()) {
                "h264", "avc", "avc1" -> "H.264"
                "hevc", "h265", "hev1", "hvc1" -> "HEVC"
                "vp9", "vp09" -> "VP9"
                "vp8" -> "VP8"
                "av1", "av01" -> "AV1"
                "mpeg4", "mp4v" -> "MPEG-4"
                "vc1" -> "VC-1"
                else -> raw.uppercase()
            }
        }
    }

    val fileSizeLabel = remember(currentVideo, effectiveUri) {
        val size = currentVideo?.size ?: 0L
        if (size > 0L) formatSize(size) else ""
    }

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = remember(context) { context.findActivity() }
    var isSurfaceCreated by remember { mutableStateOf(false) }
    val currentOnBackClick by rememberUpdatedState(onBackClick)
    val currentOnSurfaceReady by rememberUpdatedState(onSurfaceReady)
    val currentOnPlayPauseToggle by rememberUpdatedState(onPlayPauseToggle)
    val currentIsPlaying by rememberUpdatedState(isPlaying)

    LaunchedEffect(isSurfaceCreated, effectiveUri) {
        if (isSurfaceCreated && effectiveUri != null) {
            currentOnSurfaceReady()
        }
    }

    val handleBack: () -> Unit = {
        if (activeViewModel?.isFrameCaptureMode?.value == true) {
            activeViewModel.exitFrameCaptureMode()
        } else {
            if (currentIsPlaying) {
                if (playbackSettings.backgroundPlayEnabled) {
                    val intent = Intent(context, MediaPlaybackService::class.java).apply {
                        data = currentUri
                        putExtra(MediaPlaybackService.EXTRA_VIDEO_TITLE, videoTitle)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } else {
                    currentOnPlayPauseToggle()
                }
            }
            currentOnBackClick()
        }
    }

    BackHandler(enabled = true) {
        when {
            isFrameCaptureMode -> activeViewModel?.exitFrameCaptureMode()
            isLocked -> showUnlockButton = true
            effectiveIsQueueVisible -> onQueueVisibleChange(false)
            showSubtitleSettingsSideSheet -> showSubtitleSettingsSideSheet = false
            showAudioSettingsSideSheet -> showAudioSettingsSideSheet = false
            showPlayerSettingsSideSheet -> showPlayerSettingsSideSheet = false
            showChaptersSideSheet -> showChaptersSideSheet = false
            showDecoderSideSheet -> showDecoderSideSheet = false
            showEnhanceSettingsSideSheet -> showEnhanceSettingsSideSheet = false
            else -> handleBack()
        }
    }

    LaunchedEffect(Unit) {
        activity?.let { act ->
            val lp = act.window.attributes
            val targetBrightness = if (playbackSettings.saveBrightnessLevel && savedBrightness >= 0f) {
                savedBrightness
            } else {
                -1.0f
            }
            if (lp.screenBrightness != targetBrightness) {
                lp.screenBrightness = targetBrightness
                act.window.attributes = lp
            }
        }
        delay(120L)
        if (savedVolume >= 0) {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume.coerceIn(0, maxVol), 0)
        }
        try {
            context.stopService(Intent(context, MediaPlaybackService::class.java))
        } catch (_: Exception) {}
    }

    var lastAppliedAutoOrientation by remember(currentUri, playbackSettings.orientationMode) {
        mutableStateOf<Int?>(null)
    }

    LaunchedEffect(currentUri, videoWidth, videoHeight, videoRotation, playbackSettings.orientationMode) {
        var currentContext = context
        while (currentContext is ContextWrapper) {
            if (currentContext is Activity) {
                val prevAuto = lastAppliedAutoOrientation
                if (prevAuto != null && currentContext.requestedOrientation != prevAuto) {
                    return@LaunchedEffect
                }

                val target: Int? = when (playbackSettings.orientationMode) {
                    OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    OrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
                    OrientationMode.SYSTEM_DEFAULT -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    OrientationMode.VIDEO_BASED -> {
                        if (videoWidth > 0 && videoHeight > 0) {
                            // Wait briefly so video-params/w, h, and rotate settle together
                            delay(50L)
                            val isRotated = videoRotation == 90L || videoRotation == 270L
                            val effectiveWidth = if (isRotated) videoHeight else videoWidth
                            val effectiveHeight = if (isRotated) videoWidth else videoHeight
                            if (effectiveHeight > effectiveWidth) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        } else {
                            null
                        }
                    }
                }

                if (target != null) {
                    if (currentContext.requestedOrientation != target) {
                        Log.d("PlayerScreen", "Applying orientation=${playbackSettings.orientationMode}, target=$target")
                        currentContext.requestedOrientation = target
                    }
                    lastAppliedAutoOrientation = target
                }
                break
            }
            currentContext = currentContext.baseContext
        }
    }

    LaunchedEffect(playbackSettings.softButtonMode, controlsVisible) {
        activity?.let { act ->
            val window = act.window
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            when (playbackSettings.softButtonMode) {
                SoftButtonMode.AUTO_HIDE -> {
                    insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (controlsVisible) {
                        insetsController.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                    } else {
                        insetsController.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                    }
                }
                SoftButtonMode.SHOW -> {
                    insetsController.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                }
                SoftButtonMode.HIDE -> {
                    insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                }
            }
        }
    }

    LaunchedEffect(windowInfo.isWindowFocused, playbackSettings.pauseWhenObstructed) {
        if (!windowInfo.isWindowFocused && playbackSettings.pauseWhenObstructed && currentIsPlaying) {
            currentOnPlayPauseToggle()
        }
    }

    val keepScreenOn = isPlaying || playbackSettings.keepAwakeAlways
    LaunchedEffect(keepScreenOn) {
        activity?.let { act ->
            if (keepScreenOn) {
                act.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                act.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.let { act ->
                val window = act.window
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = window.attributes
                lp.screenBrightness = -1.0f
                window.attributes = lp
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, isDragging) {
        if (controlsVisible && isPlaying && !isDragging) {
            delay(3000L)
            controlsVisible = false
        }
    }

    val isAnySideSheetVisible = showSubtitleSettingsSideSheet ||
        showImportSubtitleDialog ||
        showAudioSettingsSideSheet ||
        showPlayerSettingsSideSheet ||
        showChaptersSideSheet ||
        showDecoderSideSheet ||
        showEnhanceSettingsSideSheet

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        PlayerVideoSurface(
            onSurfaceReady = { isSurfaceCreated = true },
            videoScale = videoScale,
            videoOffset = videoOffset,
            playbackState = playbackState,
            isFirstFrameRendered = isFirstFrameRendered
        )

        when (playbackState) {
            is PlayerState.Idle -> Unit
            is PlayerState.Error -> {
                PlayerErrorOverlay(
                    message = playbackState.message,
                    onBack = handleBack
                )
            }
            else -> {
                PlayerGestureLayer(
                    isInPipMode = isInPipMode,
                    isLocked = isLocked,
                    isFrameCaptureMode = isFrameCaptureMode,
                    isPlaying = isPlaying,
                    posProvider = posProvider,
                    effectiveDuration = effectiveDuration,
                    effectivePlaybackSpeed = effectivePlaybackSpeed,
                    savedBrightness = savedBrightness,
                    savedVolume = savedVolume,
                    onPlayPauseToggle = onPlayPauseToggle,
                    onSeek = onSeek,
                    onSetPlaybackSpeed = onSetPlaybackSpeed,
                    onSaveBrightness = onSaveBrightness,
                    onSaveVolume = onSaveVolume,
                    controlsVisible = controlsVisible,
                    onControlsVisibleChanged = { controlsVisible = it },
                    playbackSettings = playbackSettings,
                    onTakeVideoScreenshot = onTakeVideoScreenshot,
                    onZoomChange = onZoomChange,
                    effectiveAudioBoosterEnabled = effectiveAudioBoosterEnabled,
                    effectiveAudioBoostVolume = effectiveAudioBoostVolume,
                    onSetAudioBoostVolume = onSetAudioBoostVolume,
                    effectiveIsDynamicSpeedActive = effectiveIsDynamicSpeedActive,
                    onSetDynamicSpeedActive = onSetDynamicSpeedActive,
                    settingsActions = settingsActions,
                    subtitleActions = subtitleActions,
                    effectiveSubtitleTracks = effectiveSubtitleTracks,
                    activeViewModel = activeViewModel
                )

                if (activeViewModel != null && !isInPipMode) {
                    HybridSubtitleOverlayHost(
                        viewModel = activeViewModel,
                        playbackSettings = playbackSettings,
                        subtitleActions = subtitleActions
                    )
                }

                if (!isInPipMode) {
                    PlayerControlsOverlay(
                        controlsVisible = controlsVisible,
                        isLocked = isLocked,
                        isFrameCaptureMode = isFrameCaptureMode,
                        currentFrame = currentFrame,
                        totalFrames = totalFrames,
                        videoTitle = videoTitle,
                        isPlaying = isPlaying,
                        playbackSettings = playbackSettings,
                        showStatsOverlay = showStatsOverlay,
                        posProvider = posProvider,
                        bufProvider = bufProvider,
                        effectiveIsNetworkStream = effectiveIsNetworkStream,
                        effectiveDuration = effectiveDuration,
                        seekbarState = seekbarState,
                        isDragging = isDragging,
                        onDraggingChanged = { isDragging = it },
                        onPlayPauseToggle = onPlayPauseToggle,
                        onSeek = onSeek,
                        onShowSettingsSheet = { showPlayerSettingsSideSheet = true },
                        onShowEnhanceSheet = { showEnhanceSettingsSideSheet = true },
                        onShowChaptersSheet = { showChaptersSideSheet = true },
                        effectiveChapters = effectiveChapters,
                        effectiveCurrentDecoder = effectiveCurrentDecoder,
                        onShowDecoderSheet = { showDecoderSideSheet = true },
                        onShowSubtitleSheet = { showSubtitleSettingsSideSheet = true },
                        onShowAudioSheet = { showAudioSettingsSideSheet = true },
                        onBackClick = handleBack,
                        effectivePlaybackSpeed = effectivePlaybackSpeed,
                        seekBarStyle = seekBarStyle,
                        effectiveHasNext = effectiveHasNext,
                        effectiveHasPrevious = effectiveHasPrevious,
                        onNextClick = onNextClick,
                        onPrevClick = onPrevClick,
                        topLeftButtons = topLeftButtons,
                        topRightButtons = topRightButtons,
                        bottomLeftButtons = bottomLeftButtons,
                        bottomRightButtons = bottomRightButtons,
                        portraitTopLeftButtons = portraitTopLeftButtons,
                        portraitTopRightButtons = portraitTopRightButtons,
                        portraitBottomButtons = portraitBottomButtons,
                        onLockClick = { isLocked = true },
                        onAspectClick = onCycleAspectMode,
                        onPipClick = onEnterPip,
                        settingsActions = settingsActions,
                        context = context,
                        onQueueVisibleChange = onQueueVisibleChange,
                        onToggleStats = {
                            if (showStatsOverlay || playbackSettings.showStatsOverlay) {
                                showStatsOverlay = false
                                settingsActions.onUpdateShowStatsOverlay(false)
                            } else {
                                showStatsOverlay = true
                            }
                        },
                        resolutionLabel = resolutionLabel,
                        videoCodecLabel = videoCodecLabel,
                        fileSizeLabel = fileSizeLabel,
                        effectiveHdrType = effectiveHdrType,
                        activeViewModel = activeViewModel
                    )
                }

                PlayerHudOverlays(
                    isInPipMode = isInPipMode,
                    controlsVisible = controlsVisible,
                    isPlaying = isPlaying,
                    isLocked = isLocked,
                    isAnySideSheetVisible = isAnySideSheetVisible,
                    isDynamicSpeedActive = effectiveIsDynamicSpeedActive,
                    playbackSpeed = effectivePlaybackSpeed,
                    playbackSettings = playbackSettings,
                    playbackState = playbackState,
                    duration = effectiveDuration,
                    positionProvider = posProvider,
                    showStatsOverlay = showStatsOverlay,
                    onDismissStatsOverlay = {
                        showStatsOverlay = false
                        settingsActions.onUpdateShowStatsOverlay(false)
                    },
                    aspectOverlayText = aspectOverlayText,
                    isNetworkStream = effectiveIsNetworkStream,
                    networkSpeedBytesPerSec = networkSpeedBytesPerSec,
                    bufferDurationSeconds = bufferDurationSeconds,
                    networkSpeedBpsProvider = networkSpeedBpsProvider,
                    bufferDurationSecProvider = bufferDurationSecProvider
                )
            }
        }

        PlayerSheetsHost(
            visibleSubtitleSheet = showSubtitleSettingsSideSheet,
            onDismissSubtitleSheet = { showSubtitleSettingsSideSheet = false },
            onOpenImportSubtitleDialog = {
                showImportSubtitleDialog = true
                showSubtitleSettingsSideSheet = false
            },
            showImportSubtitleDialog = showImportSubtitleDialog,
            onDismissImportSubtitleDialog = { showImportSubtitleDialog = false },
            visibleAudioSheet = showAudioSettingsSideSheet,
            onDismissAudioSheet = { showAudioSettingsSideSheet = false },
            visibleSettingsSheet = showPlayerSettingsSideSheet,
            onDismissSettingsSheet = { showPlayerSettingsSideSheet = false },
            visibleChaptersSheet = showChaptersSideSheet,
            onDismissChaptersSheet = { showChaptersSideSheet = false },
            visibleDecoderSheet = showDecoderSideSheet,
            onDismissDecoderSheet = { showDecoderSideSheet = false },
            visibleEnhanceSheet = showEnhanceSettingsSideSheet,
            onDismissEnhanceSheet = { showEnhanceSettingsSideSheet = false },
            playbackSettings = playbackSettings,
            currentVideo = currentVideo,
            playbackSpeed = effectivePlaybackSpeed,
            currentPositionProvider = posProvider,
            isHwSupported = effectiveIsHwSupported,
            subtitleTracks = effectiveSubtitleTracks,
            audioTracks = effectiveAudioTracks,
            audioBoosterEnabled = effectiveAudioBoosterEnabled,
            activeAudioDecoder = activeAudioDecoder,
            audioDecoderError = audioDecoderError,
            chapters = effectiveChapters,
            settingsActions = settingsActions,
            subtitleActions = subtitleActions,
            enhanceActions = enhanceActions,
            onToggleAudioBooster = onToggleAudioBooster,
            onSelectChapter = onSelectChapter,
            onUpdateDecoderMode = onUpdateDecoderMode,
            activeViewModel = activeViewModel,
            safSubtitlePickerLauncher = safSubtitlePickerLauncher,
            isInPipMode = isInPipMode,
            isLocked = isLocked,
            queueList = effectiveQueueList,
            isQueueVisible = effectiveIsQueueVisible,
            currentVideoId = effectiveCurrentVideoId,
            onQueueVisibleChange = onQueueVisibleChange,
            onUpdateQueueLayoutMode = onUpdateQueueLayoutMode,
            onQueueVideoClick = onQueueVideoClick
        )

        if (isLocked) {
            LockedControlsOverlay(
                showUnlockButton = showUnlockButton,
                onToggleUnlockButton = { showUnlockButton = !showUnlockButton },
                onDismissUnlockButton = { showUnlockButton = false },
                onUnlock = {
                    isLocked = false
                    controlsVisible = true
                }
            )
        }
    }
}

@Composable
private fun HybridSubtitleOverlayHost(
    viewModel: PlayerViewModel,
    playbackSettings: PlaybackSettings,
    subtitleActions: PlayerSubtitleActions
) {
    val isHybridActive by viewModel.isHybridSubtitleActive.collectAsStateWithLifecycle()
    if (!isHybridActive) return

    val subtitleText by viewModel.currentSubtitleText.collectAsStateWithLifecycle()
    ComposeSubtitleOverlay(
        subtitleText = subtitleText,
        textSizeScale = playbackSettings.subtitleTextSizeScale,
        bgStyle = playbackSettings.subtitleBgStyle,
        cornerRadiusDp = playbackSettings.subtitleBgCornerRadiusDp,
        horizontalPaddingDp = playbackSettings.subtitleBgHorizontalPaddingDp,
        verticalPaddingDp = playbackSettings.subtitleBgVerticalPaddingDp,
        subtitleFont = playbackSettings.subtitleFont,
        isSubtitleBold = playbackSettings.isSubtitleBold,
        isSubtitleGestureEnabled = playbackSettings.subtitleGesturesEnabled,
        verticalOffsetFraction = playbackSettings.subtitleVerticalOffset,
        onVerticalOffsetFractionChanged = subtitleActions.onUpdateSubtitleVerticalOffset,
        onSeekNext = subtitleActions.onSeekNextSubtitle,
        onSeekPrev = subtitleActions.onSeekPrevSubtitle
    )
}
