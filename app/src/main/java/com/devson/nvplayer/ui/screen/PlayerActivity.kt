package com.devson.nvplayer.ui.screen

import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.devson.nvplayer.data.mediainfo.MediaInfoOps
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.PlaybackLaunchPayload
import com.devson.nvplayer.player.PlaybackLaunchStore
import com.devson.nvplayer.player.engine.MPVPlayerEngine
import com.devson.nvplayer.player.service.MediaPlaybackService
import com.devson.nvplayer.ui.theme.NosvedPlayerTheme
import com.devson.nvplayer.util.PerfTracer
import com.devson.nvplayer.util.StreamUrlValidator
import com.devson.nvplayer.viewmodel.PlayerViewModel
import com.devson.nvplayer.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

open class PlayerActivity : FragmentActivity() {

    companion object {
        private const val TAG = "PlayerActivity"
        private const val ACTION_PIP_PREV = "com.devson.nvplayer.PIP_PREV"
        private const val ACTION_PIP_PLAY_PAUSE = "com.devson.nvplayer.PIP_PLAY_PAUSE"
        private const val ACTION_PIP_NEXT = "com.devson.nvplayer.PIP_NEXT"

        fun createLaunchIntent(
            context: Context,
            video: Video,
            queue: List<Video>,
            initialPositionMs: Long = 0L,
            isVaultVideo: Boolean = false
        ): Intent {
            val startIndex = queue.indexOfFirst { it.uri == video.uri }.coerceAtLeast(0)
            val token = PlaybackLaunchStore.put(
                PlaybackLaunchPayload(
                    queue = queue,
                    startIndex = startIndex,
                    isVaultVideo = isVaultVideo
                )
            )
            return Intent(context, PlayerActivity::class.java).apply {
                putExtra(PlaybackLaunchStore.EXTRA_VIDEO_URI, video.uri)
                putExtra(PlaybackLaunchStore.EXTRA_START_POSITION_MS, initialPositionMs)
                putExtra(PlaybackLaunchStore.EXTRA_QUEUE_TOKEN, token)
                putExtra(PlaybackLaunchStore.EXTRA_IS_VAULT_VIDEO, isVaultVideo)
                putExtra(PlaybackLaunchStore.EXTRA_INITIAL_WIDTH, video.width)
                putExtra(PlaybackLaunchStore.EXTRA_INITIAL_HEIGHT, video.height)
            }
        }

        fun launch(
            context: Context,
            video: Video,
            queue: List<Video> = listOf(video),
            initialPositionMs: Long = 0L,
            isVaultVideo: Boolean = false
        ) {
            val intent = createLaunchIntent(
                context = context,
                video = video,
                queue = queue,
                initialPositionMs = initialPositionMs,
                isVaultVideo = isVaultVideo
            )
            val options = ActivityOptions.makeCustomAnimation(
                context,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            ).toBundle()
            context.startActivity(intent, options)
        }

        fun launchPlaylist(
            context: Context,
            videos: List<Video>,
            startIndex: Int = 0,
            playlistId: Long? = null,
            playlistName: String? = null,
            isShuffled: Boolean = false,
            initialPositionMs: Long = 0L
        ) {
            if (videos.isEmpty()) return
            val safeIndex = startIndex.coerceIn(0, videos.lastIndex)
            val targetVideo = videos[safeIndex]
            val effectiveQueue = if (isShuffled) {
                if (startIndex in videos.indices) {
                    listOf(targetVideo) + videos.filterIndexed { idx, _ -> idx != safeIndex }.shuffled()
                } else {
                    videos.shuffled()
                }
            } else {
                videos
            }
            val effectiveIndex = if (isShuffled) 0 else safeIndex
            val entryVideo = effectiveQueue[effectiveIndex]
            val token = PlaybackLaunchStore.put(
                PlaybackLaunchPayload(
                    queue = effectiveQueue,
                    startIndex = effectiveIndex,
                    isVaultVideo = false,
                    playlistId = playlistId,
                    playlistName = playlistName,
                    isShuffled = isShuffled
                )
            )
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(PlaybackLaunchStore.EXTRA_VIDEO_URI, entryVideo.uri)
                putExtra(PlaybackLaunchStore.EXTRA_START_POSITION_MS, initialPositionMs)
                putExtra(PlaybackLaunchStore.EXTRA_QUEUE_TOKEN, token)
                putExtra(PlaybackLaunchStore.EXTRA_IS_VAULT_VIDEO, false)
                putExtra(PlaybackLaunchStore.EXTRA_INITIAL_WIDTH, entryVideo.width)
                putExtra(PlaybackLaunchStore.EXTRA_INITIAL_HEIGHT, entryVideo.height)
                if (playlistId != null) {
                    putExtra(PlaybackLaunchStore.EXTRA_PLAYLIST_ID, playlistId)
                }
                if (!playlistName.isNullOrBlank()) {
                    putExtra(PlaybackLaunchStore.EXTRA_PLAYLIST_NAME, playlistName)
                }
            }
            val options = ActivityOptions.makeCustomAnimation(
                context,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            ).toBundle()
            context.startActivity(intent, options)
        }

        fun launchStream(
            context: Context,
            uri: Uri,
            queue: List<Video> = emptyList()
        ) {
            val startIndex = queue.indexOfFirst { it.uri == uri.toString() }.coerceAtLeast(0)
            val token = PlaybackLaunchStore.put(
                PlaybackLaunchPayload(
                    queue = queue,
                    startIndex = startIndex,
                    isVaultVideo = false
                )
            )
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(PlaybackLaunchStore.EXTRA_VIDEO_URI, uri.toString())
                putExtra(PlaybackLaunchStore.EXTRA_QUEUE_TOKEN, token)
            }
            val options = ActivityOptions.makeCustomAnimation(
                context,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            ).toBundle()
            context.startActivity(intent, options)
        }
    }

    private val _isInPipMode = mutableStateOf(false)
    private var isExternalLaunch = false

    private val settingsViewModel by lazy {
        ViewModelProvider(this)[SettingsViewModel::class.java]
    }

    private val playerEngine by lazy {
        val active = MPVPlayerEngine.activeInstance
        if (active != null && MPVPlayerEngine.isInitialized) {
            active
        } else {
            MPVPlayerEngine(applicationContext)
        }
    }

    private val playerViewModelLazy = lazy {
        val factory = PlayerViewModel.Factory(application, playerEngine)
        ViewModelProvider(this, factory)[PlayerViewModel::class.java]
    }
    private val playerViewModel by playerViewModelLazy

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || !playerViewModelLazy.isInitialized()) return
            when (intent.action) {
                ACTION_PIP_PREV -> playerViewModel.playPrevious()
                ACTION_PIP_PLAY_PAUSE -> {
                    playerViewModel.togglePlayback()
                    updatePipActions()
                }
                ACTION_PIP_NEXT -> playerViewModel.playNext()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveFullscreen()
        optimizeDisplayRefreshRate()

        registerPipReceiver()
        observePipActions()

        handleLaunchIntent(intent, isNewIntent = false)
        applyInitialOrientation(intent)

        setContent {
            val isDark by settingsViewModel.isDarkTheme.collectAsStateWithLifecycle()
            val dynamicColor by settingsViewModel.dynamicColor.collectAsStateWithLifecycle()
            val selectedPalette by settingsViewModel.selectedPalette.collectAsStateWithLifecycle()
            val isNavBarTransparent by settingsViewModel.isNavBarTransparent.collectAsStateWithLifecycle()
            val isAmoledTheme by settingsViewModel.isAmoledTheme.collectAsStateWithLifecycle()

            NosvedPlayerTheme(
                forceDark = isDark,
                dynamicColor = dynamicColor,
                palette = selectedPalette,
                isNavBarTransparent = isNavBarTransparent,
                isAmoledTheme = isAmoledTheme
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black
                ) {
                    val playbackState by playerViewModel.playbackState.collectAsStateWithLifecycle()
                    val isPlaying by playerViewModel.isPlaying.collectAsStateWithLifecycle()
                    val currentUri by playerViewModel.currentUri.collectAsStateWithLifecycle()
                    val videoWidth by playerViewModel.videoWidth.collectAsStateWithLifecycle()
                    val videoHeight by playerViewModel.videoHeight.collectAsStateWithLifecycle()
                    val videoRotation by playerViewModel.videoRotation.collectAsStateWithLifecycle()
                    val preFetchedMetadata by playerViewModel.preFetchedMetadata.collectAsStateWithLifecycle()
                    val savedBrightness by playerViewModel.savedBrightness.collectAsStateWithLifecycle()
                    val savedVolume by playerViewModel.savedVolume.collectAsStateWithLifecycle()
                    val playbackSettings by settingsViewModel.playbackSettings.collectAsStateWithLifecycle()

                    val settingsActions = remember(playerViewModel, settingsViewModel) {
                        PlayerSettingsActions(
                            onSpeedSelected = { playerViewModel.updateCustomPlaybackSpeed(it) },
                            onUpdateDoubleTapAction = { settingsViewModel.updateDoubleTapAction(it) },
                            onUpdateDoubleTapSeekDuration = { playerViewModel.updateDoubleTapSeekDuration(it) },
                            onUpdateTwoFingerAction = { settingsViewModel.updateTwoFingerAction(it) },
                            onUpdateThreeFingerAction = { settingsViewModel.updateThreeFingerAction(it) },
                            onUpdateLongPressEnabled = { settingsViewModel.updateLongPressEnabled(it) },
                            onUpdateTapAndHoldSpeed = { playerViewModel.updateTapAndHoldSpeed(it) },
                            onUpdateLongPressSpeed = { settingsViewModel.updateLongPressSpeed(it) },
                            onUpdateOrientationMode = { settingsViewModel.updateOrientationMode(it) },
                            onUpdateFullScreenMode = { settingsViewModel.updateFullScreenMode(it) },
                            onUpdateAspectMode = { settingsViewModel.updateAspectMode(it) },
                            onUpdateSoftButtonMode = { settingsViewModel.updateSoftButtonMode(it) },
                            onUpdateControlIconSize = { settingsViewModel.updateControlIconSize(it) },
                            onUpdateSeekBarStyle = { settingsViewModel.updateSeekBarStyle(it) },
                            onUpdateAutoPlayEnabled = { settingsViewModel.updateAutoPlayEnabled(it) },
                            onUpdateShowSeekButtons = { settingsViewModel.updateShowSeekButtons(it) },
                            onUpdateShowNextPrevButtons = { settingsViewModel.updateShowNextPrevButtons(it) },
                            onUpdateShowRemainingTime = { settingsViewModel.updateShowRemainingTime(it) },
                            onUpdateShowBatteryClockOverlay = { settingsViewModel.updateShowBatteryClockOverlay(it) },
                            onUpdateShowStatsOverlay = { settingsViewModel.updateShowStatsOverlay(it) },
                            onUpdatePauseWhenObstructed = { settingsViewModel.updatePauseWhenObstructed(it) },
                            onUpdateKeepAwakeAlways = { settingsViewModel.updateKeepAwakeAlways(it) },
                            onUpdateIsBottomLayoutEnabled = { settingsViewModel.updateIsBottomLayoutEnabled(it) },
                            onUpdateShowControlGradients = { settingsViewModel.updateShowControlGradients(it) },
                            onUpdateShowUpNextQueue = { settingsViewModel.updateShowUpNextQueue(it) },
                            onUpdateIsAmbientModeEnabled = { settingsViewModel.updateIsAmbientModeEnabled(it) },
                            onUpdateAmbientBlurStyle = { settingsViewModel.updateAmbientBlurStyle(it) },
                            onUpdateSaveBrightnessLevel = { settingsViewModel.updateSaveBrightnessLevel(it) },
                            onUpdateBackgroundPlayEnabled = { settingsViewModel.updateBackgroundPlayEnabled(it) },
                            onUpdateIsSeekThumbnailEnabled = { settingsViewModel.updateIsSeekThumbnailEnabled(it) }
                        )
                    }

                    val subtitleActions = remember(playerViewModel, settingsViewModel) {
                        PlayerSubtitleActions(
                            onSelectSubtitleTrack = { playerViewModel.selectSubtitleTrack(it) },
                            onSetSubtitleDelay = { playerViewModel.setSubtitleDelay(it) },
                            onSeekNextSubtitle = { playerViewModel.seekNextSubtitle() },
                            onSeekPrevSubtitle = { playerViewModel.seekPrevSubtitle() },
                            onUpdateUseSystemCaptionStyle = { settingsViewModel.updateUseSystemCaptionStyle(it) },
                            onUpdateSubtitleFont = { settingsViewModel.updateSubtitleFont(it) },
                            onUpdateIsSubtitleBold = { settingsViewModel.updateIsSubtitleBold(it) },
                            onUpdateForceAssSubtitleOverride = { settingsViewModel.updateForceAssSubtitleOverride(it) },
                            onUpdateSubtitleTextSizeScale = { settingsViewModel.updateSubtitleTextSizeScale(it) },
                            onUpdateSubtitleBgStyle = { settingsViewModel.updateSubtitleBgStyle(it) },
                            onUpdateSubtitleBgCornerRadiusDp = { settingsViewModel.updateSubtitleBgCornerRadiusDp(it) },
                            onUpdateSubtitleBgHorizontalPaddingDp = { settingsViewModel.updateSubtitleBgHorizontalPaddingDp(it) },
                            onUpdateSubtitleBgVerticalPaddingDp = { settingsViewModel.updateSubtitleBgVerticalPaddingDp(it) },
                            onUpdateSubtitleDelay = { settingsViewModel.updateSubtitleDelay(it) },
                            onUpdateSubtitleVerticalOffset = { settingsViewModel.updateSubtitleVerticalOffset(it) },
                            onUpdateSubtitleGesturesEnabled = { settingsViewModel.updateSubtitleGesturesEnabled(it) }
                        )
                    }

                    val enhanceActions = remember(playerViewModel) {
                        PlayerEnhanceActions(
                            onUpdateEnhanceMode = { playerViewModel.updateEnhanceMode(it) },
                            onUpdateEnhanceSaturation = { playerViewModel.updateEnhanceSaturation(it) },
                            onUpdateEnhanceContrast = { playerViewModel.updateEnhanceContrast(it) },
                            onUpdateEnhanceBrightness = { playerViewModel.updateEnhanceBrightness(it) },
                            onUpdateEnhanceGamma = { playerViewModel.updateEnhanceGamma(it) },
                            onUpdateEnhanceHue = { playerViewModel.updateEnhanceHue(it) }
                        )
                    }

                    PlayerScreen(
                        onSetDynamicSpeedActive = { playerViewModel.setDynamicSpeedActive(it) },
                        networkSpeedBpsProvider = { playerViewModel.networkSpeedBytesPerSec.value },
                        bufferDurationSecProvider = { playerViewModel.bufferDurationSeconds.value },
                        currentPositionProvider = { playerViewModel.currentPosition.value },
                        bufferedPositionProvider = { playerViewModel.bufferedPosition.value },
                        viewModel = playerViewModel,
                        onSetAudioBoostVolume = { playerViewModel.setAudioBoostVolume(it) },
                        playbackState = playbackState,
                        isPlaying = isPlaying,
                        duration = 0L,
                        currentUri = currentUri,
                        videoWidth = videoWidth,
                        videoHeight = videoHeight,
                        videoRotation = videoRotation,
                        preFetchedMetadata = preFetchedMetadata,
                        playbackSpeed = 1.0f,
                        savedBrightness = savedBrightness,
                        savedVolume = savedVolume,
                        onPlayPauseToggle = { playerViewModel.togglePlayback() },
                        onSeek = { pos, precise -> playerViewModel.seekTo(pos, precise) },
                        onSetPlaybackSpeed = { playerViewModel.setPlaybackSpeed(it) },
                        onCycleSubtitle = { playerViewModel.cycleSubtitle() },
                        onCycleAudio = { playerViewModel.cycleAudio() },
                        onBackClick = {
                            playerViewModel.savePlaybackProgress()
                            if (isExternalLaunch) {
                                finishAndRemoveTask()
                            } else {
                                finish()
                            }
                        },
                        onSurfaceReady = { playerViewModel.loadVideoIfNeeded() },
                        onSaveBrightness = { playerViewModel.saveBrightness(it) },
                        onSaveVolume = { playerViewModel.saveVolume(it) },
                        seekBarStyle = playbackSettings.seekBarStyle,
                        onNextClick = { playerViewModel.playNext() },
                        onPrevClick = { playerViewModel.playPrevious() },
                        onToggleAudioBooster = { playerViewModel.toggleAudioBooster(it) },
                        playbackSettings = playbackSettings,
                        settingsActions = settingsActions,
                        subtitleActions = subtitleActions,
                        enhanceActions = enhanceActions,
                        onTakeVideoScreenshot = { playerViewModel.takeVideoScreenshot() },
                        onSelectChapter = { playerViewModel.selectChapter(it) },
                        onUpdateDecoderMode = { playerViewModel.updateDecoderMode(it) },
                        onCycleAspectMode = { playerViewModel.cycleAspectMode() },
                        isInPipMode = _isInPipMode.value,
                        onEnterPip = { enterPipMode() },
                        onQueueVisibleChange = { playerViewModel.setQueueVisible(it) },
                        onQueueVideoClick = { playerViewModel.selectQueueVideo(it) },
                        onUpdateQueueLayoutMode = { settingsViewModel.updateQueueLayoutMode(it) }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent, isNewIntent = true)
        applyInitialOrientation(intent)
    }

    private fun handleLaunchIntent(intent: Intent?, isNewIntent: Boolean) {
        if (intent == null) return

        val token = intent.getStringExtra(PlaybackLaunchStore.EXTRA_QUEUE_TOKEN)
        val payload = PlaybackLaunchStore.consume(token)
        val explicitUriString = intent.getStringExtra(PlaybackLaunchStore.EXTRA_VIDEO_URI)

        if (!explicitUriString.isNullOrBlank()) {
            isExternalLaunch = false
            val uri = Uri.parse(explicitUriString)
            val startPosMs = intent.getLongExtra(PlaybackLaunchStore.EXTRA_START_POSITION_MS, 0L)
            val initialWidth = intent.getIntExtra(PlaybackLaunchStore.EXTRA_INITIAL_WIDTH, 0)
            val initialHeight = intent.getIntExtra(PlaybackLaunchStore.EXTRA_INITIAL_HEIGHT, 0)
            val initialRotation = intent.getIntExtra(PlaybackLaunchStore.EXTRA_INITIAL_ROTATION, 0)
            val queue = payload?.queue ?: emptyList()

            PerfTracer.markPlayerNavigationStart(explicitUriString)
            playerViewModel.setPlaylistContext(payload?.playlistId, payload?.playlistName)
            if (queue.isNotEmpty()) {
                playerViewModel.setQueue(queue)
            }
            playerViewModel.prepareVideo(
                uri = uri,
                playlistUris = queue.map { Uri.parse(it.uri) },
                initialWidth = initialWidth,
                initialHeight = initialHeight,
                initialRotation = initialRotation,
                initialPositionMs = startPosMs
            )
            if (isNewIntent) {
                playerViewModel.loadVideoIfNeeded()
            }
            return
        }

        // External ACTION_VIEW / ACTION_SEND launch
        val externalUri = extractExternalUri(intent)
        if (externalUri != null) {
            isExternalLaunch = true
            val dummyVideo = Video(
                uri = externalUri.toString(),
                title = getFileNameFromUri(this, externalUri),
                duration = 0L,
                folderName = "External",
                path = getPathFromUri(this, externalUri),
                size = 0L,
                width = 0,
                height = 0
            )
            playerViewModel.setQueue(listOf(dummyVideo))
            playerViewModel.prepareVideo(
                uri = externalUri,
                playlistUris = listOf(externalUri)
            )
            logExternalVideoHistory(externalUri)
            if (isNewIntent) {
                playerViewModel.loadVideoIfNeeded()
            }
            return
        }

        // Returning from background audio notification without a new URI: re-attach active engine
        val activeEngine = MPVPlayerEngine.activeInstance
        if (activeEngine != null && MPVPlayerEngine.isInitialized) {
            activeEngine.setVideoTrackEnabled(true)
        } else if (!isNewIntent && (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEND)) {
            finishAndRemoveTask()
        }
    }

    private fun extractExternalUri(intent: Intent): Uri? {
        if (intent.getBooleanExtra("DEEP_LINK_CONSUMED", false)) return null
        val action = intent.action ?: return null
        val type = intent.type
        var uri: Uri? = null

        if (Intent.ACTION_VIEW == action) {
            val candidateUri = intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (candidateUri != null) {
                val scheme = candidateUri.scheme?.lowercase()
                if (scheme == "http" || scheme == "https") {
                    if (StreamUrlValidator.isValidStreamingUrl(candidateUri.toString())) {
                        uri = candidateUri
                    } else {
                        Toast.makeText(
                            this,
                            "Unsupported stream URL. Only HLS (.m3u8), DASH (.mpd), and direct video files are supported.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    uri = candidateUri
                }
            }
        } else if (Intent.ACTION_SEND == action) {
            if (type == "text/plain") {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!sharedText.isNullOrBlank()) {
                    if (StreamUrlValidator.isValidStreamingUrl(sharedText)) {
                        uri = Uri.parse(sharedText)
                    } else {
                        Toast.makeText(
                            this,
                            "Unsupported stream URL. Only HLS (.m3u8), DASH (.mpd), and direct video files are supported.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } else if (type?.startsWith("video/") == true ||
                type?.contains("matroska", ignoreCase = true) == true ||
                type == "application/octet-stream" ||
                intent.hasExtra(Intent.EXTRA_STREAM)
            ) {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                uri = streamUri ?: intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
        }

        if (uri != null && !com.devson.nvplayer.util.IntentUriSanitizer.isSafeIncomingUri(this, uri)) {
            uri = null
        }

        if (uri != null) {
            intent.putExtra("DEEP_LINK_CONSUMED", true)
        }
        return uri
    }

    private fun configureImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyInitialOrientation(launchIntent: Intent?) {
        val mode = settingsViewModel.playbackSettings.value.orientationMode
        val target = when (mode) {
            com.devson.nvplayer.data.repository.OrientationMode.LANDSCAPE ->
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            com.devson.nvplayer.data.repository.OrientationMode.PORTRAIT ->
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            com.devson.nvplayer.data.repository.OrientationMode.AUTO ->
                ActivityInfo.SCREEN_ORIENTATION_SENSOR
            com.devson.nvplayer.data.repository.OrientationMode.SYSTEM_DEFAULT ->
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.devson.nvplayer.data.repository.OrientationMode.VIDEO_BASED -> null
        }
        if (target != null && requestedOrientation != target) {
            requestedOrientation = target
        }
    }

    private fun optimizeDisplayRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val modes = display?.supportedModes ?: return
            val maxMode = modes.maxByOrNull { it.refreshRate }
            if (maxMode != null && maxMode.refreshRate > 60f) {
                val params = window.attributes
                params.preferredDisplayModeId = maxMode.modeId
                window.attributes = params
            }
        }
    }

    private fun registerPipReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_PREV)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_NEXT)
        }
        ContextCompat.registerReceiver(
            this,
            pipReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun observePipActions() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { _isInPipMode.value }
                    .collectLatest { inPip ->
                        if (inPip && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && playerViewModelLazy.isInitialized()) {
                            combine(
                                playerViewModel.isPlaying,
                                playerViewModel.hasNext,
                                playerViewModel.hasPrevious
                            ) { _, _, _ -> }.collect {
                                updatePipActions()
                            }
                        }
                    }
            }
        }
    }

    private fun buildPipActionsList(): List<RemoteAction> {
        val actions = mutableListOf<RemoteAction>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val prevIntent = Intent(ACTION_PIP_PREV)
            val prevPendingIntent = PendingIntent.getBroadcast(
                this,
                1,
                prevIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val prevIcon = Icon.createWithResource(this, android.R.drawable.ic_media_previous)
            val prevAction = RemoteAction(prevIcon, "Previous", "Previous", prevPendingIntent)
            prevAction.isEnabled = playerViewModel.hasPrevious.value
            actions.add(prevAction)

            val isPlaying = playerViewModel.isPlaying.value
            val playPauseIconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            val playPauseTitle = if (isPlaying) "Pause" else "Play"
            val playPauseIntent = Intent(ACTION_PIP_PLAY_PAUSE)
            val playPausePendingIntent = PendingIntent.getBroadcast(
                this,
                2,
                playPauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val playPauseIcon = Icon.createWithResource(this, playPauseIconRes)
            actions.add(RemoteAction(playPauseIcon, playPauseTitle, playPauseTitle, playPausePendingIntent))

            val nextIntent = Intent(ACTION_PIP_NEXT)
            val nextPendingIntent = PendingIntent.getBroadcast(
                this,
                3,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val nextIcon = Icon.createWithResource(this, android.R.drawable.ic_media_next)
            val nextAction = RemoteAction(nextIcon, "Next", "Next", nextPendingIntent)
            nextAction.isEnabled = playerViewModel.hasNext.value
            actions.add(nextAction)
        }
        return actions
    }

    private fun updatePipActions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setActions(buildPipActionsList())
                .build()
            setPictureInPictureParams(params)
        }
    }

    @Suppress("DEPRECATION")
    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val width = playerViewModel.videoWidth.value.coerceAtLeast(1)
                    val height = playerViewModel.videoHeight.value.coerceAtLeast(1)
                    val ratio = width.toFloat() / height.toFloat()
                    val builder = PictureInPictureParams.Builder()
                    if (ratio in 0.4184f..2.39f) {
                        builder.setAspectRatio(Rational(width.toInt(), height.toInt()))
                    }
                    builder.setActions(buildPipActionsList())
                    enterPictureInPictureMode(builder.build())
                } else {
                    enterPictureInPictureMode()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to enter PiP mode", e)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !isInPictureInPictureMode &&
            playerViewModelLazy.isInitialized() &&
            playerViewModel.isPlaying.value &&
            !playerViewModel.playbackSettings.value.backgroundPlayEnabled
        ) {
            enterPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPipMode.value = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        stopService(Intent(this, MediaPlaybackService::class.java))
        if (MPVPlayerEngine.isInitialized) {
            MPVPlayerEngine.activeInstance?.setVideoTrackEnabled(true)
        }
    }

    override fun onPause() {
        super.onPause()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode) {
            return
        }
        val bgPlayEnabled = if (playerViewModelLazy.isInitialized()) {
            playerViewModel.playbackSettings.value.backgroundPlayEnabled
        } else {
            false
        }
        if (bgPlayEnabled && playerViewModelLazy.isInitialized() && playerViewModel.isPlaying.value) {
            return
        }
        if (playerViewModelLazy.isInitialized()) {
            if (!isChangingConfigurations) {
                playerViewModel.savePlaybackProgress()
            }
            playerViewModel.pause()
        }
    }

    override fun onStop() {
        super.onStop()
        if (playerViewModelLazy.isInitialized() && !isChangingConfigurations) {
            playerViewModel.savePlaybackProgress()
        }
        val bgPlayEnabled = if (playerViewModelLazy.isInitialized()) {
            playerViewModel.playbackSettings.value.backgroundPlayEnabled
        } else {
            false
        }
        if (bgPlayEnabled && playerViewModelLazy.isInitialized() && playerViewModel.isPlaying.value) {
            val title = playerViewModel.currentUri.value?.lastPathSegment ?: "Video Playback"
            val serviceIntent = Intent(this, MediaPlaybackService::class.java).apply {
                data = playerViewModel.currentUri.value
                putExtra(MediaPlaybackService.EXTRA_VIDEO_TITLE, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(pipReceiver)
        } catch (_: Exception) {
        }
        val bgPlayEnabled = if (playerViewModelLazy.isInitialized()) {
            playerViewModel.playbackSettings.value.backgroundPlayEnabled
        } else {
            false
        }
        val isPlaying = playerViewModelLazy.isInitialized() && playerViewModel.isPlaying.value
        if (!isChangingConfigurations && !(bgPlayEnabled && isPlaying)) {
            stopService(Intent(this, MediaPlaybackService::class.java))
            if (MPVPlayerEngine.isInitialized) {
                playerEngine.release()
            }
        }
    }

    private fun logExternalVideoHistory(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val fileName = getFileNameFromUri(this@PlayerActivity, uri)
                val path = getPathFromUri(this@PlayerActivity, uri)
                val metadata = MediaInfoOps.extractBasicMetadata(
                    this@PlayerActivity,
                    uri,
                    fileName
                ).getOrNull()
                val duration = metadata?.durationMs ?: 0L
                val size = metadata?.sizeBytes ?: 0L
                val width = metadata?.width ?: 0
                val height = metadata?.height ?: 0
                val video = Video(
                    uri = uri.toString(),
                    title = fileName,
                    duration = duration,
                    folderName = "",
                    path = path,
                    size = size,
                    width = width,
                    height = height,
                    dateAdded = System.currentTimeMillis(),
                    dateModified = System.currentTimeMillis()
                )
                playerViewModel.insertOrUpdateHistory(video)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to log external video history", e)
            }
        }
    }

    private fun getFileNameFromUri(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            val name = java.io.File(uri.path ?: "").name
            if (name.isNotBlank()) return name
        } else if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1 && cursor.moveToFirst()) {
                        val displayName = cursor.getString(nameIndex)
                        if (!displayName.isNullOrBlank() && !displayName.all { it.isDigit() }) {
                            return displayName
                        }
                    }
                }
            } catch (_: Exception) {
            }
            val resolvedPath = getPathFromUri(context, uri)
            if (resolvedPath != uri.toString()) {
                val fileName = java.io.File(resolvedPath).name
                if (fileName.isNotBlank() && !fileName.all { it.isDigit() }) {
                    return fileName
                }
            }
        }
        val segment = uri.lastPathSegment?.substringAfterLast('/')
        return if (!segment.isNullOrBlank() && !segment.all { it.isDigit() }) segment else "Unknown Video"
    }

    private fun getPathFromUri(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return uri.path ?: uri.toString()
        } else if (uri.scheme == "content") {
            try {
                val projection = arrayOf(MediaStore.Video.Media.DATA)
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    val columnIndex = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                    if (columnIndex != -1 && cursor.moveToFirst()) {
                        return cursor.getString(columnIndex)
                    }
                }
            } catch (_: Exception) {
            }
        }
        return uri.toString()
    }
}
