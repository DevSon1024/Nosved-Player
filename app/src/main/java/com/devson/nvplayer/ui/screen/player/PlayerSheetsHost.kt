package com.devson.nvplayer.ui.screen.player

import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.domain.model.LayoutMode
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.TrackInfo
import com.devson.nvplayer.ui.common.SubtitleSettingsSideSheet
import com.devson.nvplayer.ui.common.sheets.AudioSettingsSideSheet
import com.devson.nvplayer.ui.common.sheets.ChaptersSideSheet
import com.devson.nvplayer.ui.common.sheets.DecoderSideSheet
import com.devson.nvplayer.ui.common.sheets.EnhanceSettingsSideSheet
import com.devson.nvplayer.ui.common.sheets.PlayerSettingsSideSheet
import com.devson.nvplayer.ui.screen.PlayerEnhanceActions
import com.devson.nvplayer.ui.screen.PlayerSettingsActions
import com.devson.nvplayer.ui.screen.PlayerSubtitleActions
import com.devson.nvplayer.ui.screen.StorageExplorerScreen
import com.devson.nvplayer.ui.screen.videolist.components.common.PlayingIndicator
import com.devson.nvplayer.ui.screen.videolist.components.video.DurationBadge
import com.devson.nvplayer.ui.screen.videolist.components.video.VideoThumbnail
import com.devson.nvplayer.viewmodel.PlayerViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun PlayerSheetsHost(
    visibleSubtitleSheet: Boolean,
    onDismissSubtitleSheet: () -> Unit,
    onOpenImportSubtitleDialog: () -> Unit,
    showImportSubtitleDialog: Boolean,
    onDismissImportSubtitleDialog: () -> Unit,
    visibleAudioSheet: Boolean,
    onDismissAudioSheet: () -> Unit,
    visibleSettingsSheet: Boolean,
    onDismissSettingsSheet: () -> Unit,
    visibleChaptersSheet: Boolean,
    onDismissChaptersSheet: () -> Unit,
    visibleDecoderSheet: Boolean,
    onDismissDecoderSheet: () -> Unit,
    visibleEnhanceSheet: Boolean,
    onDismissEnhanceSheet: () -> Unit,
    playbackSettings: PlaybackSettings,
    currentVideo: Video?,
    playbackSpeed: Float,
    currentPositionProvider: () -> Long,
    isHwSupported: Boolean,
    subtitleTracks: List<TrackInfo>,
    audioTracks: List<TrackInfo>,
    audioBoosterEnabled: Boolean,
    activeAudioDecoder: String,
    audioDecoderError: String?,
    chapters: List<ChapterInfo>,
    settingsActions: PlayerSettingsActions,
    subtitleActions: PlayerSubtitleActions,
    enhanceActions: PlayerEnhanceActions,
    onToggleAudioBooster: (Boolean) -> Unit,
    onSelectChapter: (Int) -> Unit,
    onUpdateDecoderMode: (DecoderMode) -> Unit,
    activeViewModel: PlayerViewModel?,
    safSubtitlePickerLauncher: ActivityResultLauncher<Array<String>>,
    isInPipMode: Boolean,
    isLocked: Boolean,
    queueList: List<Video>,
    isQueueVisible: Boolean,
    currentVideoId: String?,
    onQueueVisibleChange: (Boolean) -> Unit,
    onUpdateQueueLayoutMode: (LayoutMode) -> Unit,
    onQueueVideoClick: (Video) -> Unit
) {
    PlayerSideSheets(
        visibleSubtitleSheet = visibleSubtitleSheet,
        onDismissSubtitleSheet = onDismissSubtitleSheet,
        onOpenImportSubtitleDialog = onOpenImportSubtitleDialog,
        showImportSubtitleDialog = showImportSubtitleDialog,
        onDismissImportSubtitleDialog = onDismissImportSubtitleDialog,
        visibleAudioSheet = visibleAudioSheet,
        onDismissAudioSheet = onDismissAudioSheet,
        visibleSettingsSheet = visibleSettingsSheet,
        onDismissSettingsSheet = onDismissSettingsSheet,
        visibleChaptersSheet = visibleChaptersSheet,
        onDismissChaptersSheet = onDismissChaptersSheet,
        visibleDecoderSheet = visibleDecoderSheet,
        onDismissDecoderSheet = onDismissDecoderSheet,
        visibleEnhanceSheet = visibleEnhanceSheet,
        onDismissEnhanceSheet = onDismissEnhanceSheet,
        playbackSettings = playbackSettings,
        currentVideo = currentVideo,
        playbackSpeed = playbackSpeed,
        currentPositionProvider = currentPositionProvider,
        isHwSupported = isHwSupported,
        subtitleTracks = subtitleTracks,
        audioTracks = audioTracks,
        audioBoosterEnabled = audioBoosterEnabled,
        activeAudioDecoder = activeAudioDecoder,
        audioDecoderError = audioDecoderError,
        chapters = chapters,
        settingsActions = settingsActions,
        subtitleActions = subtitleActions,
        enhanceActions = enhanceActions,
        onToggleAudioBooster = onToggleAudioBooster,
        onSelectChapter = onSelectChapter,
        onUpdateDecoderMode = onUpdateDecoderMode,
        activeViewModel = activeViewModel,
        safSubtitlePickerLauncher = safSubtitlePickerLauncher
    )

    if (!isInPipMode && !isLocked && queueList.isNotEmpty() && playbackSettings.showUpNextQueue) {
        PlayerUpNextQueuePanel(
            isQueueVisible = isQueueVisible,
            queueLayoutMode = playbackSettings.queueLayoutMode,
            queueList = queueList,
            currentVideoId = currentVideoId,
            onQueueVisibleChange = onQueueVisibleChange,
            onUpdateQueueLayoutMode = onUpdateQueueLayoutMode,
            onQueueVideoClick = onQueueVideoClick,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun PlayerSideSheets(
    visibleSubtitleSheet: Boolean,
    onDismissSubtitleSheet: () -> Unit,
    onOpenImportSubtitleDialog: () -> Unit,
    showImportSubtitleDialog: Boolean,
    onDismissImportSubtitleDialog: () -> Unit,
    visibleAudioSheet: Boolean,
    onDismissAudioSheet: () -> Unit,
    visibleSettingsSheet: Boolean,
    onDismissSettingsSheet: () -> Unit,
    visibleChaptersSheet: Boolean,
    onDismissChaptersSheet: () -> Unit,
    visibleDecoderSheet: Boolean,
    onDismissDecoderSheet: () -> Unit,
    visibleEnhanceSheet: Boolean,
    onDismissEnhanceSheet: () -> Unit,
    playbackSettings: PlaybackSettings,
    currentVideo: Video?,
    playbackSpeed: Float,
    currentPosition: Long = 0L,
    currentPositionProvider: (() -> Long)? = null,
    isHwSupported: Boolean,
    subtitleTracks: List<TrackInfo>,
    audioTracks: List<TrackInfo>,
    audioBoosterEnabled: Boolean,
    activeAudioDecoder: String = "",
    audioDecoderError: String? = null,
    chapters: List<ChapterInfo>,
    settingsActions: PlayerSettingsActions,
    subtitleActions: PlayerSubtitleActions,
    enhanceActions: PlayerEnhanceActions,
    onToggleAudioBooster: (Boolean) -> Unit,
    onSelectChapter: (Int) -> Unit,
    onUpdateDecoderMode: (DecoderMode) -> Unit,
    activeViewModel: PlayerViewModel?,
    safSubtitlePickerLauncher: ActivityResultLauncher<Array<String>>
) {
    SubtitleSettingsSideSheet(
        visible = visibleSubtitleSheet,
        playbackSettings = playbackSettings,
        subtitleTracks = subtitleTracks,
        onSelectSubtitleTrack = subtitleActions.onSelectSubtitleTrack,
        onSetSubtitleDelay = subtitleActions.onSetSubtitleDelay,
        onUpdateSubtitleFont = subtitleActions.onUpdateSubtitleFont,
        onUpdateIsSubtitleBold = subtitleActions.onUpdateIsSubtitleBold,
        onUpdateForceAssSubtitleOverride = subtitleActions.onUpdateForceAssSubtitleOverride,
        onUpdateSubtitleTextSizeScale = subtitleActions.onUpdateSubtitleTextSizeScale,
        onUpdateSubtitleBgStyle = subtitleActions.onUpdateSubtitleBgStyle,
        onUpdateSubtitleBgCornerRadiusDp = subtitleActions.onUpdateSubtitleBgCornerRadiusDp,
        onUpdateSubtitleBgHorizontalPaddingDp = subtitleActions.onUpdateSubtitleBgHorizontalPaddingDp,
        onUpdateSubtitleDelay = subtitleActions.onUpdateSubtitleDelay,
        onUpdateSubtitleVerticalOffset = subtitleActions.onUpdateSubtitleVerticalOffset,
        onUpdateSubtitleGesturesEnabled = subtitleActions.onUpdateSubtitleGesturesEnabled,
        onDismiss = onDismissSubtitleSheet,
        onImportSubtitleClick = onOpenImportSubtitleDialog
    )

    if (showImportSubtitleDialog) {
        Dialog(
            onDismissRequest = onDismissImportSubtitleDialog,
            properties = DialogProperties(
                usePlatformDefaultWidth = false
            )
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(0.9f)
                    .heightIn(max = 500.dp)
                    .fillMaxHeight(0.85f)
                    .clip(RoundedCornerShape(16.dp)),
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 4.dp
            ) {
                StorageExplorerScreen(
                    operationType = "SELECT_FILE",
                    allowedExtensions = listOf(".srt", ".vtt", ".ssa", ".ass", ".ttml", ".sub", ".pgs", ".sbv", ".smi"),
                    onFileSelected = { file ->
                        onDismissImportSubtitleDialog()
                        activeViewModel?.importSubtitle(Uri.fromFile(file))
                    },
                    onOpenSystemPicker = {
                        onDismissImportSubtitleDialog()
                        safSubtitlePickerLauncher.launch(
                            arrayOf(
                                "text/*",
                                "application/x-subrip",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    onCancel = onDismissImportSubtitleDialog
                )
            }
        }
    }

    val audioDelayMs = activeViewModel?.audioDelayMs?.collectAsStateWithLifecycle()?.value ?: 0L
    AudioSettingsSideSheet(
        visible = visibleAudioSheet,
        audioTracks = audioTracks,
        audioBoosterEnabled = audioBoosterEnabled,
        useSwAudioDecoder = playbackSettings.useSwAudioDecoder,
        activeAudioDecoder = activeAudioDecoder,
        audioDecoderError = audioDecoderError,
        audioDelayMs = audioDelayMs,
        avSyncEnabled = playbackSettings.avSyncEnabled,
        stereoMode = playbackSettings.stereoMode,
        onToggleAudioBooster = onToggleAudioBooster,
        onToggleUseSwAudioDecoder = { activeViewModel?.toggleUseSwAudioDecoder(it) },
        onAdjustAudioDelay = { delta -> activeViewModel?.adjustAudioDelay(delta) },
        onResetAudioDelay = { activeViewModel?.setAudioDelay(0L) },
        onToggleAvSync = { activeViewModel?.toggleAvSync(it) },
        onSelectStereoMode = { activeViewModel?.setStereoMode(it) },
        onSelectAudioTrack = { activeViewModel?.selectAudioTrack(it) },
        onDismiss = onDismissAudioSheet
    )

    PlayerSettingsSideSheet(
        visible = visibleSettingsSheet,
        currentSpeed = playbackSpeed,
        playbackSettings = playbackSettings,
        currentVideo = currentVideo,
        actions = settingsActions,
        onDismiss = onDismissSettingsSheet
    )

    ChaptersSideSheet(
        visible = visibleChaptersSheet,
        chapters = chapters,
        currentPositionMs = currentPosition,
        currentPositionProvider = currentPositionProvider,
        onSelectChapter = onSelectChapter,
        onDismiss = onDismissChaptersSheet
    )

    DecoderSideSheet(
        visible = visibleDecoderSheet,
        currentMode = if (!isHwSupported) DecoderMode.SW else playbackSettings.decoderMode,
        onSelectMode = { mode ->
            onUpdateDecoderMode(mode)
        },
        onDismiss = onDismissDecoderSheet
    )

    EnhanceSettingsSideSheet(
        visible = visibleEnhanceSheet,
        playbackSettings = playbackSettings,
        onUpdateEnhanceMode = enhanceActions.onUpdateEnhanceMode,
        onUpdateEnhanceSaturation = enhanceActions.onUpdateEnhanceSaturation,
        onUpdateEnhanceContrast = enhanceActions.onUpdateEnhanceContrast,
        onUpdateEnhanceBrightness = enhanceActions.onUpdateEnhanceBrightness,
        onUpdateEnhanceGamma = enhanceActions.onUpdateEnhanceGamma,
        onUpdateEnhanceHue = enhanceActions.onUpdateEnhanceHue,
        onDismiss = onDismissEnhanceSheet
    )
}

@Composable
private fun PlayerUpNextQueuePanel(
    isQueueVisible: Boolean,
    queueLayoutMode: LayoutMode,
    queueList: List<Video>,
    currentVideoId: String?,
    onQueueVisibleChange: (Boolean) -> Unit,
    onUpdateQueueLayoutMode: (LayoutMode) -> Unit,
    onQueueVideoClick: (Video) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val coroutineScope = rememberCoroutineScope()
    val panelHeight = if (queueLayoutMode == LayoutMode.LIST) {
        configuration.screenHeightDp.dp
    } else {
        240.dp
    }
    val panelHeightPx = with(density) { panelHeight.toPx() }
    val offsetY = remember { Animatable(panelHeightPx) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(isQueueVisible, panelHeightPx) {
        if (!isDragging) {
            if (isQueueVisible) {
                offsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                )
            } else {
                offsetY.animateTo(
                    targetValue = panelHeightPx,
                    animationSpec = tween(durationMillis = 250, easing = FastOutLinearInEasing)
                )
            }
        }
    }

    val dismissWithAnimation: () -> Unit = {
        coroutineScope.launch {
            offsetY.animateTo(
                targetValue = panelHeightPx,
                animationSpec = tween(durationMillis = 250, easing = FastOutLinearInEasing)
            )
            onQueueVisibleChange(false)
        }
    }

    val velocityTracker = remember { VelocityTracker() }

    val dragModifier = Modifier.pointerInput(panelHeightPx) {
        detectVerticalDragGestures(
            onDragStart = {
                isDragging = true
                velocityTracker.resetTracking()
            },
            onVerticalDrag = { change, dragAmount ->
                change.consume()
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                coroutineScope.launch {
                    offsetY.snapTo((offsetY.value + dragAmount).coerceAtLeast(0f))
                }
            },
            onDragEnd = {
                isDragging = false
                val velocityY = velocityTracker.calculateVelocity().y
                val draggedFraction = (offsetY.value / panelHeightPx).coerceIn(0f, 1f)
                coroutineScope.launch {
                    if (draggedFraction > 0.35f || velocityY > 1400f) {
                        offsetY.animateTo(
                            targetValue = panelHeightPx,
                            animationSpec = tween(durationMillis = 250, easing = FastOutLinearInEasing)
                        )
                        onQueueVisibleChange(false)
                    } else {
                        offsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
            },
            onDragCancel = {
                isDragging = false
                coroutineScope.launch {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
            }
        )
    }

    val nestedScrollConnection = remember(panelHeightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < 0 && offsetY.value > 0f) {
                    val newOffset = (offsetY.value + delta).coerceAtLeast(0f)
                    val consumed = offsetY.value - newOffset
                    coroutineScope.launch { offsetY.snapTo(newOffset) }
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val delta = available.y
                if (delta > 0 && available.y > 0) {
                    val newOffset = (offsetY.value + delta).coerceAtLeast(0f)
                    val consumedY = newOffset - offsetY.value
                    coroutineScope.launch { offsetY.snapTo(newOffset) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offsetY.value > 0f) {
                    val draggedFraction = (offsetY.value / panelHeightPx).coerceIn(0f, 1f)
                    if (draggedFraction > 0.35f || available.y > 1400f) {
                        offsetY.animateTo(
                            targetValue = panelHeightPx,
                            animationSpec = tween(durationMillis = 250, easing = FastOutLinearInEasing)
                        )
                        onQueueVisibleChange(false)
                    } else {
                        offsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    if (isQueueVisible || offsetY.value < panelHeightPx) {
        val draggedFraction = (offsetY.value / panelHeightPx).coerceIn(0f, 1f)
        val scrimAlpha = (1f - draggedFraction) * 0.55f

        Box(
            modifier = modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = dismissWithAnimation
                    )
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(panelHeight)
                    .offset { IntOffset(x = 0, y = offsetY.value.roundToInt()) }
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
                    .border(
                        BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .then(if (queueLayoutMode == LayoutMode.LIST) Modifier.nestedScroll(nestedScrollConnection) else Modifier)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(dragModifier)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                        )
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.VideoLibrary,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Up Next Queue",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${queueList.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onUpdateQueueLayoutMode(LayoutMode.LIST) },
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = if (queueLayoutMode == LayoutMode.LIST) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ViewList,
                                        contentDescription = "List View",
                                        tint = if (queueLayoutMode == LayoutMode.LIST) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onUpdateQueueLayoutMode(LayoutMode.GRID) },
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = if (queueLayoutMode == LayoutMode.GRID) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ViewCarousel,
                                        contentDescription = "Grid/Carousel View",
                                        tint = if (queueLayoutMode == LayoutMode.GRID) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                IconButton(
                                    onClick = dismissWithAnimation,
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = Color.Transparent
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Hide Queue",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        thickness = 1.dp
                    )
                    val listState = rememberLazyListState()
                    val activeIndex = remember(queueList, currentVideoId) {
                        queueList.indexOfFirst { it.uri == currentVideoId }
                    }
                    LaunchedEffect(isQueueVisible, queueLayoutMode) {
                        if (isQueueVisible && activeIndex >= 0 && queueLayoutMode == LayoutMode.LIST) {
                            listState.animateScrollToItem(activeIndex)
                        }
                    }
                    if (queueLayoutMode == LayoutMode.LIST) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            itemsIndexed(
                                items = queueList,
                                key = { _, video -> video.uri },
                                contentType = { _, _ -> "queue_video_item" }
                            ) { _, video ->
                                val isPlaying = video.uri == currentVideoId
                                QueueVideoItem(
                                    video = video,
                                    isPlaying = isPlaying,
                                    onClick = { onQueueVideoClick(video) }
                                )
                            }
                        }
                    } else {
                        val rowState = rememberLazyListState()
                        LaunchedEffect(isQueueVisible, queueLayoutMode) {
                            if (isQueueVisible && queueLayoutMode == LayoutMode.GRID && activeIndex >= 0) {
                                rowState.animateScrollToItem(activeIndex)
                            }
                        }
                        LazyRow(
                            state = rowState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp)
                        ) {
                            itemsIndexed(
                                items = queueList,
                                key = { _, video -> video.uri },
                                contentType = { _, _ -> "queue_video_grid_item" }
                            ) { _, video ->
                                val isPlaying = video.uri == currentVideoId
                                QueueVideoGridItem(
                                    video = video,
                                    isPlaying = isPlaying,
                                    onClick = { onQueueVideoClick(video) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueVideoItem(
    video: Video,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor = if (isPlaying) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        Color.Transparent
    }

    val titleColor = if (isPlaying) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 100.dp, height = 56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            VideoThumbnail(
                uri = video.uri,
                showPlayIcon = false,
                modifier = Modifier.fillMaxSize()
            )

            DurationBadge(duration = video.duration)

            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingIndicator(
                        isPlaying = true,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = video.title,
                color = titleColor,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = video.folderName,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueVideoGridItem(
    video: Video,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderStroke = if (isPlaying) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .width(160.dp)
            .height(150.dp),
        shape = RoundedCornerShape(12.dp),
        border = borderStroke,
        colors = CardDefaults.cardColors(
            containerColor = if (isPlaying) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.2f)
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(90.dp)
                    .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
            ) {
                VideoThumbnail(
                    uri = video.uri,
                    showPlayIcon = false,
                    modifier = Modifier.fillMaxSize()
                )
                DurationBadge(duration = video.duration)

                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.4f)),
                        contentAlignment = Alignment.Center
                    ) {
                        PlayingIndicator(
                            isPlaying = true,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                Text(
                    text = video.title,
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
