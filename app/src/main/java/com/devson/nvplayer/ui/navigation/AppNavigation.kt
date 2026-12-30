package com.devson.nvplayer.ui.navigation

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.devson.nvplayer.domain.model.DefaultScreen
import com.devson.nvplayer.ui.theme.NosvedMotion
import com.devson.nvplayer.util.PerfTracer
import com.devson.nvplayer.util.findActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import com.devson.nvplayer.ui.navigation.components.CapsuleNavigationBar
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.NavController
import androidx.lifecycle.Lifecycle
import com.devson.nvplayer.ui.screen.HistoryScreen
import com.devson.nvplayer.ui.screen.StreakScreen
import com.devson.nvplayer.ui.screen.PlayerActivity
import com.devson.nvplayer.ui.screen.SearchResultsScreen
import com.devson.nvplayer.ui.screen.SettingsScreen
import com.devson.nvplayer.ui.screen.ProfileScreen
import com.devson.nvplayer.ui.screen.settings.AppearanceSettingsScreen
import com.devson.nvplayer.ui.screen.settings.RecycleBinScreen
import com.devson.nvplayer.ui.screen.settings.GestureSettingsScreen
import com.devson.nvplayer.ui.screen.settings.CustomProfileSettingsScreen
import com.devson.nvplayer.ui.screen.settings.StorageAnalyzeScreen
import com.devson.nvplayer.ui.screen.settings.PlayerInterfaceSettingsScreen
import com.devson.nvplayer.ui.screen.settings.AboutScreen
import com.devson.nvplayer.ui.screen.settings.CreditsScreen
import com.devson.nvplayer.ui.screen.settings.FolderScreen
import com.devson.nvplayer.ui.screen.videolist.VideoListScreen
import com.devson.nvplayer.ui.screen.FeedScreen
import com.devson.nvplayer.ui.screen.settings.MpvConfigSettingsScreen
import com.devson.nvplayer.feature.vault.api.VaultFeatureProvider
import com.devson.nvplayer.ui.screen.library.LibraryHomeScreen
import com.devson.nvplayer.ui.screen.library.SeriesDetailScreen
import com.devson.nvplayer.ui.screen.playlists.PlaylistDetailScreen
import com.devson.nvplayer.ui.screen.playlists.PlaylistsScreen
import com.devson.nvplayer.viewmodel.LibraryViewModel
import com.devson.nvplayer.viewmodel.PlaylistViewModel
import com.devson.nvplayer.viewmodel.HomeViewModel
import com.devson.nvplayer.viewmodel.WatchHistoryViewModel
import com.devson.nvplayer.viewmodel.SettingsViewModel
import com.devson.nvplayer.viewmodel.VideoListViewModel
import com.devson.nvplayer.viewmodel.FileOperationsViewModel
import com.devson.nvplayer.domain.model.ViewMode
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.domain.model.SortField
import com.devson.nvplayer.domain.model.SortDirection
import com.devson.nvplayer.domain.model.applySort
import com.devson.nvplayer.player.engine.MPVPlayerEngine
import com.devson.nvplayer.ui.screens.settings.PrivacyPolicyScreen
import com.devson.nvplayer.ui.screen.settings.ToolScreen
import com.devson.nvplayer.ui.screens.settings.MilliSecondScreen
import com.devson.nvplayer.ui.screens.settings.MediaStoreFinderScreen
import com.devson.nvplayer.ui.screen.settings.LanguageSettingsScreen
import com.devson.nvplayer.ui.screen.editor.MpvHelpScreen
import com.devson.nvplayer.ui.screen.NetworkHistoryScreen

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.devson.nvplayer.ui.navigation.components.rememberFloatingNavScrollBehavior
import com.devson.nvplayer.ui.theme.LocalMotionConfig
import com.devson.nvplayer.ui.theme.LocalReducedMotion
import com.devson.nvplayer.ui.theme.NavAnimationStyle
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.ui.theme.rememberMotionConfig
import com.devson.nvplayer.ui.screen.settings.ControlLayoutEditorScreen

@Composable
fun AppNavigation(
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel,
    videoListViewModel: VideoListViewModel,
    fileOpsViewModel: FileOperationsViewModel,
    initialUri: Uri? = null,
    onDeepLinkHandled: () -> Unit = {},
    shortcutDestination: String? = null,
    onShortcutHandled: () -> Unit = {}
) {
    PerfTracer.markFirstScreenComposition()
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos {
            PerfTracer.markFirstScreenDisplayed()
        }
    }
    val navController = rememberNavController()

    // 1. Create a safe back navigation helper to prevent popping the start destination
    val safePopBackStack: () -> Unit = {
        navController.safePopBackStack()
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val libraryViewModel: LibraryViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = LibraryViewModel.Factory(
            application = context.applicationContext as android.app.Application,
            videoListViewModel = videoListViewModel
        )
    )
    val playlistViewModel: PlaylistViewModel = androidx.lifecycle.viewmodel.compose.viewModel()

    val vaultFeatureEntry = remember { VaultFeatureProvider.get() }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isSelectionActive by videoListViewModel.isSelectionActive.collectAsStateWithLifecycle()
    val topLevelRoutes = remember(vaultFeatureEntry.isEnabled) {
        if (vaultFeatureEntry.isEnabled) {
            setOf("library", "video_list", "vault", "settings")
        } else {
            setOf("library", "video_list", "settings")
        }
    }
    val topLevelOrder = remember(vaultFeatureEntry.isEnabled) {
        if (vaultFeatureEntry.isEnabled) {
            listOf("library", "video_list", "vault", "settings")
        } else {
            listOf("library", "video_list", "settings")
        }
    }
    val showBottomBar = currentRoute in topLevelRoutes && !isSelectionActive
    val isLiquidGlassEnabled by settingsViewModel.isLiquidGlassEnabled.collectAsStateWithLifecycle()
    val navAnimationStyle by settingsViewModel.navAnimationStyle.collectAsStateWithLifecycle()
    val autoHideNavBarOnScroll by settingsViewModel.autoHideNavBarOnScroll.collectAsStateWithLifecycle()
    val motionConfig = rememberMotionConfig(
        navAnimationStyle = navAnimationStyle,
        requestedBlur = isLiquidGlassEnabled
    )
    val navScrollBehavior = rememberFloatingNavScrollBehavior(enabled = autoHideNavBarOnScroll)

    fun navigateToPlayer(video: Video, queue: List<Video>, initialPositionMs: Long = 0L) {
        PerfTracer.markVideoClick(video.uri)
        PerfTracer.markPlayerNavigationStart(video.uri)
        PlayerActivity.launch(
            context = context,
            video = video,
            queue = queue,
            initialPositionMs = initialPositionMs
        )
    }

    val onNavigateToPlayer: (Video, List<Video>) -> Unit = { video, queue ->
        navigateToPlayer(video, queue, 0L)
    }

    val onNavigateToPlayerStream: (Uri, List<Video>) -> Unit = { uri, queue ->
        PerfTracer.markPlayerNavigationStart(uri.toString())
        PlayerActivity.launchStream(
            context = context,
            uri = uri,
            queue = queue
        )
    }

    val initialScreen = remember { settingsViewModel.getInitialDefaultScreen() }
    val startDestination = remember(initialScreen) {
        when (initialScreen) {
            DefaultScreen.VIDEO_LIST, DefaultScreen.FOLDERS -> "video_list"
            DefaultScreen.VAULT -> if (vaultFeatureEntry.isEnabled) "vault" else "library"
            DefaultScreen.SETTINGS -> "settings"
            DefaultScreen.LIBRARY, DefaultScreen.HOME -> "library"
            else -> "library"
        }
    }

    val navigateToTopLevel: (String) -> Unit = { targetRoute ->
        val activeRoute = navController.currentBackStackEntry?.destination?.route ?: currentRoute
        if (activeRoute == targetRoute) {
            if (targetRoute == "video_list") {
                videoListViewModel.selectFolder(null)
                videoListViewModel.setSelectionActive(false)
                if (videoListViewModel.viewSettings.value.viewMode == ViewMode.FOLDERS) {
                    videoListViewModel.resetExplorerToRoot()
                }
            } else if (targetRoute == "settings") {
                navController.popBackStack("settings", inclusive = false)
            }
        } else {
            if (targetRoute == "video_list") {
                videoListViewModel.selectFolder(null)
                videoListViewModel.setSelectionActive(false)
            }
            navController.navigate(targetRoute) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BackHandler(enabled = currentRoute in topLevelRoutes && currentRoute != startDestination) {
        navigateToTopLevel(startDestination)
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null) {
            val flatVideos = videoListViewModel.videosFlat.value
            val foundVideo = flatVideos.find { it.uri == initialUri.toString() }
            val dummyVideo = foundVideo ?: Video(
                uri = initialUri.toString(),
                title = initialUri.lastPathSegment?.substringBeforeLast('.') ?: "Video",
                duration = 0L,
                folderName = "",
                path = initialUri.path ?: "",
                size = 0L,
                width = 0,
                height = 0
            )
            val queueVideos = getLogicalQueue(
                video = dummyVideo,
                playlist = listOf(dummyVideo),
                flatVideos = flatVideos,
                currentViewMode = videoListViewModel.viewSettings.value.viewMode,
                sortField = videoListViewModel.viewSettings.value.sortField,
                sortDirection = videoListViewModel.viewSettings.value.sortDirection
            )
            onNavigateToPlayer(dummyVideo, queueVideos)
            onDeepLinkHandled()
        }
    }

    LaunchedEffect(shortcutDestination) {
        if (shortcutDestination != null) {
            if (shortcutDestination in topLevelRoutes) {
                navigateToTopLevel(shortcutDestination)
            } else {
                navController.navigate(shortcutDestination) {
                    launchSingleTop = true
                }
            }
            onShortcutHandled()
        }
    }

    val backdropLayer = rememberGraphicsLayer()
    var containerOffsetInRoot by remember { mutableStateOf(Offset.Zero) }

    CompositionLocalProvider(
        LocalMotionConfig provides motionConfig,
        LocalReducedMotion provides motionConfig.reducedMotion
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.appSurfaces.pageBackground)
            .onGloballyPositioned { coords ->
                containerOffsetInRoot = coords.positionInRoot()
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(navScrollBehavior.nestedScrollConnection)
                .then(
                    if (showBottomBar && motionConfig.enableBlurEffects) {
                        Modifier.drawWithContent {
                            backdropLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(backdropLayer)
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val reducedMotion = motionConfig.reducedMotion
            val activeNavStyle = motionConfig.navAnimationStyle
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.appSurfaces.pageBackground),
                enterTransition = {
                    if (reducedMotion) {
                        fadeIn(animationSpec = NosvedMotion.effectsOrReduced(true))
                    } else when (activeNavStyle) {
                        NavAnimationStyle.EXPRESSIVE -> {
                            val initialIndex = topLevelOrder.indexOf(initialState.destination.route)
                            val targetIndex = topLevelOrder.indexOf(targetState.destination.route)
                            val towards = if (initialIndex != -1 && targetIndex != -1 && targetIndex < initialIndex) {
                                AnimatedContentTransitionScope.SlideDirection.Right
                            } else {
                                AnimatedContentTransitionScope.SlideDirection.Left
                            }
                            slideIntoContainer(towards = towards, animationSpec = NosvedMotion.spatialDefault(), initialOffset = { it / 8 }) +
                                scaleIn(initialScale = 0.96f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeIn(animationSpec = NosvedMotion.effectsDefault())
                        }
                        NavAnimationStyle.PEEK -> {
                            slideIntoContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Left,
                                animationSpec = NosvedMotion.spatialDefault(),
                                initialOffset = { it }
                            ) + fadeIn(animationSpec = NosvedMotion.effectsFast())
                        }
                        NavAnimationStyle.SOFT_FADE -> {
                            scaleIn(initialScale = 0.985f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeIn(animationSpec = NosvedMotion.effectsDefault())
                        }
                    }
                },
                exitTransition = {
                    if (reducedMotion) {
                        fadeOut(animationSpec = NosvedMotion.effectsOrReduced(true))
                    } else when (activeNavStyle) {
                        NavAnimationStyle.EXPRESSIVE -> {
                            val initialIndex = topLevelOrder.indexOf(initialState.destination.route)
                            val targetIndex = topLevelOrder.indexOf(targetState.destination.route)
                            val towards = if (initialIndex != -1 && targetIndex != -1 && targetIndex < initialIndex) {
                                AnimatedContentTransitionScope.SlideDirection.Right
                            } else {
                                AnimatedContentTransitionScope.SlideDirection.Left
                            }
                            slideOutOfContainer(towards = towards, animationSpec = NosvedMotion.spatialDefault(), targetOffset = { it / 10 }) +
                                scaleOut(targetScale = 0.96f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeOut(animationSpec = NosvedMotion.effectsFast())
                        }
                        NavAnimationStyle.PEEK -> {
                            slideOutOfContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Left,
                                animationSpec = NosvedMotion.spatialDefault(),
                                targetOffset = { it / 5 }
                            ) + scaleOut(targetScale = 0.94f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeOut(animationSpec = NosvedMotion.effectsDefault())
                        }
                        NavAnimationStyle.SOFT_FADE -> {
                            scaleOut(targetScale = 0.985f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeOut(animationSpec = NosvedMotion.effectsFast())
                        }
                    }
                },
                popEnterTransition = {
                    if (reducedMotion) {
                        fadeIn(animationSpec = NosvedMotion.effectsOrReduced(true))
                    } else when (activeNavStyle) {
                        NavAnimationStyle.EXPRESSIVE -> {
                            slideIntoContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                                animationSpec = NosvedMotion.spatialDefault(),
                                initialOffset = { it / 8 }
                            ) + scaleIn(initialScale = 0.96f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeIn(animationSpec = NosvedMotion.effectsDefault())
                        }
                        NavAnimationStyle.PEEK -> {
                            slideIntoContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                                animationSpec = NosvedMotion.spatialDefault(),
                                initialOffset = { it / 5 }
                            ) + scaleIn(initialScale = 0.94f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeIn(animationSpec = NosvedMotion.effectsDefault())
                        }
                        NavAnimationStyle.SOFT_FADE -> {
                            scaleIn(initialScale = 0.985f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeIn(animationSpec = NosvedMotion.effectsDefault())
                        }
                    }
                },
                popExitTransition = {
                    if (reducedMotion) {
                        fadeOut(animationSpec = NosvedMotion.effectsOrReduced(true))
                    } else when (activeNavStyle) {
                        NavAnimationStyle.EXPRESSIVE -> {
                            slideOutOfContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                                animationSpec = NosvedMotion.spatialDefault(),
                                targetOffset = { it / 10 }
                            ) + scaleOut(targetScale = 0.96f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeOut(animationSpec = NosvedMotion.effectsFast())
                        }
                        NavAnimationStyle.PEEK -> {
                            slideOutOfContainer(
                                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                                animationSpec = NosvedMotion.spatialDefault(),
                                targetOffset = { it }
                            ) + fadeOut(animationSpec = NosvedMotion.effectsFast())
                        }
                        NavAnimationStyle.SOFT_FADE -> {
                            scaleOut(targetScale = 0.985f, animationSpec = NosvedMotion.spatialDefault()) +
                                fadeOut(animationSpec = NosvedMotion.effectsFast())
                        }
                    }
                }
            ) {
        composable("network_history") {
            NetworkHistoryScreen(
                homeViewModel = homeViewModel,
                onBack = safePopBackStack,
                onPlayStream = { uri ->
                    val dummyVideo = Video(
                        uri = uri.toString(),
                        title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Stream",
                        duration = 0L,
                        folderName = "",
                        path = uri.path ?: "",
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    onNavigateToPlayerStream(uri, listOf(dummyVideo))
                }
            )
        }

        composable("video_list") {
            VideoListScreen(
                onVideoSelected = { video, playlist, lastPositionMs ->
                    PerfTracer.markVideoClick("video_list")
                    val flatVideos = videoListViewModel.videosFlat.value
                    val queueVideos = getLogicalQueue(
                        video = video,
                        playlist = playlist,
                        flatVideos = flatVideos,
                        currentViewMode = videoListViewModel.viewSettings.value.viewMode,
                        sortField = videoListViewModel.viewSettings.value.sortField,
                        sortDirection = videoListViewModel.viewSettings.value.sortDirection
                    )
                    navigateToPlayer(video, queueVideos, lastPositionMs)
                },
                onNavigateToSettings = {
                    navigateToTopLevel("settings")
                },
                onBack = {
                    navController.safePopBackStack()
                },
                onNavigateToSearch = { query ->
                    navController.navigate("search_results/${Uri.encode(query)}") {
                        launchSingleTop = true
                    }
                },
                onNavigateToFeed = { startIndex ->
                    navController.navigate("feed/$startIndex") {
                        launchSingleTop = true
                    }
                },
                onPlayStream = { uri ->
                    val dummyVideo = Video(
                        uri = uri.toString(),
                        title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Stream",
                        duration = 0L,
                        folderName = "",
                        path = uri.path ?: "",
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    onNavigateToPlayerStream(uri, listOf(dummyVideo))
                },
                onNetworkHistoryClick = {
                    navController.navigate("network_history") {
                        launchSingleTop = true
                    }
                },
                viewModel = videoListViewModel,
                homeViewModel = homeViewModel,
                playlistViewModel = playlistViewModel,
                onNavigateToVault = {
                    navigateToTopLevel("vault")
                },
                liquidGlassEnabled = isLiquidGlassEnabled
            )
        }

        composable("history") {
            val allVideos by videoListViewModel.videosFlat.collectAsStateWithLifecycle()
            HistoryScreen(
                allVideos = allVideos,
                onVideoSelected = { video, playlist, lastPositionMs ->
                    val flatVideos = videoListViewModel.videosFlat.value
                    val queueVideos = getLogicalQueue(
                        video = video,
                        playlist = playlist,
                        flatVideos = flatVideos,
                        currentViewMode = videoListViewModel.viewSettings.value.viewMode,
                        sortField = videoListViewModel.viewSettings.value.sortField,
                        sortDirection = videoListViewModel.viewSettings.value.sortDirection
                    )
                    navigateToPlayer(video, queueVideos, lastPositionMs)
                },
                onBack = safePopBackStack,
                onNavigateToStreak = {
                    navController.navigate("streak") {
                        launchSingleTop = true
                    }
                },
                homeViewModel = homeViewModel,
                onPlayStream = { uri ->
                    val dummyVideo = Video(
                        uri = uri.toString(),
                        title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Stream",
                        duration = 0L,
                        folderName = "",
                        path = uri.path ?: "",
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    onNavigateToPlayerStream(uri, listOf(dummyVideo))
                },
                onNetworkHistoryClick = {
                    navController.navigate("network_history") {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable("streak") {
            val watchHistoryViewModel: WatchHistoryViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                factory = WatchHistoryViewModel.Factory(context.applicationContext)
            )
            StreakScreen(
                watchHistoryViewModel = watchHistoryViewModel,
                onBack = safePopBackStack
            )
        }

        composable("recycle_bin") {
            RecycleBinScreen(
                onBack = safePopBackStack,
                fileOpsViewModel = fileOpsViewModel
            )
        }

        composable("settings") {
            SettingsScreen(
                onBack = {
                    if (startDestination != "settings") {
                        navigateToTopLevel(startDestination)
                    } else {
                        safePopBackStack()
                    }
                },
                onNavigateToAbout = { navController.navigate("about") { launchSingleTop = true } },
                onNavigateToLogs = {},
                onNavigateToPrivacyPolicy = { navController.navigate("privacy_policy") { launchSingleTop = true } },
                onNavigateToAppearance = { navController.navigate("appearance") { launchSingleTop = true } },
                onNavigateToGestures = { navController.navigate("gestures") { launchSingleTop = true } },
                onNavigateToProfile = { navController.navigate("profile") { launchSingleTop = true } },
                onNavigateToCustomHome = { navController.navigate("custom_profile") { launchSingleTop = true } },
                onNavigateToStorageAnalyzer = { navController.navigate("storage_analyzer") { launchSingleTop = true } },
                onNavigateToVault = { navigateToTopLevel("vault") },
                onNavigateToPlayerInterface = { navController.navigate("player_interface") { launchSingleTop = true } },
                onNavigateToScanFolders = { navController.navigate("folder_settings") { launchSingleTop = true } },
                onNavigateToTool = { navController.navigate("tools") { launchSingleTop = true } },
                onNavigateToRecycleBin = { navController.navigate("recycle_bin") { launchSingleTop = true } },
                onNavigateToMpvConfig = { navController.navigate("mpv_config") { launchSingleTop = true } },
                onNavigateToLanguageSettings = { navController.navigate("language_settings") { launchSingleTop = true } },
                onNavigateToPermissions = { navController.navigate("permissions_settings") { launchSingleTop = true } },
                onNavigateToSettingResult = { route, settingId ->
                    navController.navigate("$route?highlight=$settingId") { launchSingleTop = true }
                },
                settingsViewModel = settingsViewModel
            )
        }

        composable(
            route = "mpv_config?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            MpvConfigSettingsScreen(
                onNavigateBack = safePopBackStack,
                onNavigateToHelp = { navController.navigate("mpv_help") { launchSingleTop = true } },
                settingsViewModel = settingsViewModel,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable(
            route = "language_settings?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            LanguageSettingsScreen(
                onNavigateBack = safePopBackStack,
                settingsViewModel = settingsViewModel,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable("mpv_help") {
            MpvHelpScreen(
                onNavigateBack = safePopBackStack
            )
        }

        composable(
            route = "permissions_settings?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            com.devson.nvplayer.ui.screen.settings.PermissionsSettingsScreen(
                onBack = safePopBackStack,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable("privacy_policy") {
            PrivacyPolicyScreen(
                onBack = safePopBackStack
            )
        }

        composable("tools") {
            ToolScreen(
                onBack = safePopBackStack,
                onNavigateToMilliSeconds = { navController.navigate("tools_milliseconds") { launchSingleTop = true } },
                onNavigateToVideoEditor = {},
                onNavigateToMediaStoreFinder = { navController.navigate("tools_mediastore_finder") { launchSingleTop = true } },
                onNavigateToFrameExtractor = { navController.navigate("tools_frame_extractor") { launchSingleTop = true } },
                onNavigateToSubtitleExtractor = { navController.navigate("tools_subtitle_extractor") { launchSingleTop = true } }
            )
        }

        composable("tools_milliseconds") {
            MilliSecondScreen(
                onBack = safePopBackStack
            )
        }

        composable("tools_mediastore_finder") {
            MediaStoreFinderScreen(
                onBack = safePopBackStack
            )
        }

        composable("tools_frame_extractor") {
            com.devson.nvplayer.ui.screen.tools.FrameExtractionScreen(
                onBack = safePopBackStack
            )
        }

        composable("tools_subtitle_extractor") {
            com.devson.nvplayer.ui.screen.tools.SubtitleExtractionScreen(
                onBack = safePopBackStack
            )
        }

        composable(
            route = "folder_settings?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            FolderScreen(
                onNavigateBack = safePopBackStack,
                onNavigateToExplorer = {},  // In-app picker used now
                settingsViewModel = settingsViewModel,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable("about") {
            AboutScreen(
                onBack = safePopBackStack,
                onNavigateToCredits = { navController.navigate("credits") { launchSingleTop = true } }
            )
        }

        composable("credits") {
            CreditsScreen(
                onBack = safePopBackStack
            )
        }

        composable(
            route = "appearance?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            AppearanceSettingsScreen(
                onNavigateBack = safePopBackStack, // 2. Use the safe helper
                settingsViewModel = settingsViewModel,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable(
            route = "gestures?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            GestureSettingsScreen(
                onNavigateBack = safePopBackStack,
                settingsViewModel = settingsViewModel,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable("profile") {
            ProfileScreen(
                viewModel = videoListViewModel,
                fileOpsViewModel = fileOpsViewModel,
                homeViewModel = homeViewModel,
                onBack = safePopBackStack,
                onCustomizeClick = { navController.navigate("custom_profile") { launchSingleTop = true } },
                onFolderClick = { folderId ->
                    val folder = videoListViewModel.videosByFolder.value.keys.find { it.id == folderId }
                    videoListViewModel.selectFolder(folder)
                    videoListViewModel.updateViewMode(ViewMode.ALL_FOLDERS)
                    navController.popBackStack("profile", inclusive = true)
                    navigateToTopLevel("video_list")
                },
                onVideoClick = { uri, playlist ->
                    val flatVideos = videoListViewModel.videosFlat.value
                    val currentVideo = flatVideos.find { it.uri == uri.toString() } ?: Video(
                        uri = uri.toString(),
                        title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Video",
                        duration = 0L,
                        folderName = "",
                        path = uri.path ?: "",
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    val fallbackQueue = playlist.map { pUri ->
                        flatVideos.find { it.uri == pUri.toString() } ?: Video(
                            uri = pUri.toString(),
                            title = pUri.lastPathSegment?.substringBeforeLast('.') ?: "Video",
                            duration = 0L,
                            folderName = "",
                            path = pUri.path ?: "",
                            size = 0L,
                            width = 0,
                            height = 0
                        )
                    }
                    val queueVideos = getLogicalQueue(
                        video = currentVideo,
                        playlist = fallbackQueue,
                        flatVideos = flatVideos,
                        currentViewMode = videoListViewModel.viewSettings.value.viewMode,
                        sortField = videoListViewModel.viewSettings.value.sortField,
                        sortDirection = videoListViewModel.viewSettings.value.sortDirection
                    )
                    onNavigateToPlayer(currentVideo, queueVideos)
                },
                onRecycleBinClick = {
                    navController.navigate("recycle_bin") {
                        launchSingleTop = true
                    }
                },
                onSearch = { query ->
                    navController.navigate("search_results/${Uri.encode(query)}") {
                        launchSingleTop = true
                    }
                },
                onBrowseClick = {
                    navController.popBackStack("profile", inclusive = true)
                    navigateToTopLevel("video_list")
                },
                onFeedClick = {
                    videoListViewModel.setFeedVideos(null)
                    navController.navigate("feed/0") {
                        launchSingleTop = true
                    }
                },
                onSeeMoreHistoryClick = {
                    navController.navigate("history") {
                        launchSingleTop = true
                    }
                },
                onStorageAnalyzerClick = {
                    navController.navigate("storage_analyzer") {
                        launchSingleTop = true
                    }
                },
                onVaultClick = {
                    navController.popBackStack("profile", inclusive = true)
                    navigateToTopLevel("vault")
                },
                onStreakClick = {
                    navController.navigate("streak") {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable("custom_profile") {
            CustomProfileSettingsScreen(
                onNavigateBack = safePopBackStack,
                settingsViewModel = settingsViewModel
            )
        }

        composable("custom_home") {
            CustomProfileSettingsScreen(
                onNavigateBack = safePopBackStack,
                settingsViewModel = settingsViewModel
            )
        }

        composable("storage_analyzer") {
            StorageAnalyzeScreen(
                onBack = safePopBackStack,
                videoListViewModel = videoListViewModel,
                onNavigateToRecycleBin = {
                    navController.navigate("recycle_bin") {
                        launchSingleTop = true
                    }
                },
                onVideoClick = { uri, playlist ->
                    val flatVideos = videoListViewModel.videosFlat.value
                    val currentVideo = flatVideos.find { it.uri == uri.toString() } ?: Video(
                        uri = uri.toString(),
                        title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Video",
                        duration = 0L,
                        folderName = "",
                        path = uri.path ?: "",
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    val queueVideos = getLogicalQueue(
                        video = currentVideo,
                        playlist = playlist.map { pUri -> flatVideos.find { it.uri == pUri.toString() } ?: currentVideo },
                        flatVideos = flatVideos,
                        currentViewMode = videoListViewModel.viewSettings.value.viewMode,
                        sortField = videoListViewModel.viewSettings.value.sortField,
                        sortDirection = videoListViewModel.viewSettings.value.sortDirection
                    )
                    onNavigateToPlayer(currentVideo, queueVideos)
                }
            )
        }

        composable("library") {
            LibraryHomeScreen(
                viewModel = libraryViewModel,
                playlistViewModel = playlistViewModel,
                liquidGlassEnabled = isLiquidGlassEnabled,
                onMediaClick = { item ->
                    PerfTracer.markVideoClick("library_home")
                    val allCandidateVideos = videoListViewModel.rawVideosFlat.value.ifEmpty { videoListViewModel.videosFlat.value }
                    val currentVideo = allCandidateVideos.find {
                        it.uri == item.videoUri || (item.id.isNotBlank() && it.uri == item.id) ||
                        (it.path.isNotBlank() && (it.path == item.videoUri || it.path == item.id))
                    } ?: Video(
                        uri = item.videoUri,
                        title = item.title,
                        duration = item.durationMs,
                        folderName = "",
                        path = item.videoUri,
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    onNavigateToPlayer(currentVideo, listOf(currentVideo))
                },
                onSeriesClick = { seriesId ->
                    navController.navigate("series_detail/$seriesId") {
                        launchSingleTop = true
                    }
                },
                onNavigateToSearch = { query ->
                    navController.navigate("search_results/${Uri.encode(query)}") {
                        launchSingleTop = true
                    }
                },
                onPlayStream = { uri ->
                    val dummyVideo = Video(
                        uri = uri.toString(),
                        title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Stream",
                        duration = 0L,
                        folderName = "",
                        path = uri.path ?: "",
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    onNavigateToPlayerStream(uri, listOf(dummyVideo))
                },
                onNetworkHistoryClick = {
                    navController.navigate("network_history") {
                        launchSingleTop = true
                    }
                },
                onNavigateToStreak = {
                    navController.navigate("streak") {
                        launchSingleTop = true
                    }
                },
                onNavigateToPlaylists = {
                    navController.navigate("playlists") {
                        launchSingleTop = true
                    }
                },
                onNavigateToPlaylistDetail = { playlistId ->
                    navController.navigate("playlist_detail/$playlistId") {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable("playlists") {
            PlaylistsScreen(
                playlistViewModel = playlistViewModel,
                allVideosFlow = videoListViewModel.videosFlat,
                onPlaylistClick = { playlistId ->
                    navController.navigate("playlist_detail/$playlistId") {
                        launchSingleTop = true
                    }
                },
                onBack = safePopBackStack
            )
        }

        composable(
            route = "playlist_detail/{playlistId}",
            arguments = listOf(navArgument("playlistId") { type = NavType.LongType })
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getLong("playlistId") ?: 0L
            PlaylistDetailScreen(
                playlistId = playlistId,
                playlistViewModel = playlistViewModel,
                allVideosFlow = videoListViewModel.videosFlat,
                onBack = safePopBackStack
            )
        }

        composable(
            route = "series_detail/{seriesId}",
            arguments = listOf(navArgument("seriesId") { type = NavType.LongType })
        ) { backStackEntry ->
            val seriesId = backStackEntry.arguments?.getLong("seriesId") ?: 0L
            SeriesDetailScreen(
                seriesId = seriesId,
                viewModel = libraryViewModel,
                onEpisodeSelected = { episode, episodeList ->
                    val flatVideos = videoListViewModel.videosFlat.value
                    val currentVideo = flatVideos.find { it.uri == episode.fileUri } ?: Video(
                        uri = episode.fileUri,
                        title = episode.title ?: "Episode ${episode.episodeNumber}",
                        duration = 0L,
                        folderName = "",
                        path = episode.fileUri,
                        size = 0L,
                        width = 0,
                        height = 0
                    )
                    val queueVideos = episodeList.map { ep ->
                        flatVideos.find { it.uri == ep.fileUri } ?: Video(
                            uri = ep.fileUri,
                            title = ep.title ?: "Episode ${ep.episodeNumber}",
                            duration = 0L,
                            folderName = "",
                            path = ep.fileUri,
                            size = 0L,
                            width = 0,
                            height = 0
                        )
                    }
                    onNavigateToPlayer(currentVideo, queueVideos)
                },
                onBack = safePopBackStack
            )
        }

        if (vaultFeatureEntry.isEnabled) {
            composable("vault") {
                vaultFeatureEntry.VaultTabScreen(
                    onPlayVaultVideo = { uri, title, _, _ ->
                        val targetVideo = Video(
                            uri = uri.toString(),
                            title = title,
                            duration = 0L,
                            folderName = "Vault",
                            path = uri.path ?: uri.toString(),
                            size = 0L,
                            width = 0,
                            height = 0
                        )
                        onNavigateToPlayer(targetVideo, listOf(targetVideo))
                    },
                    onBackClick = safePopBackStack
                )
            }
        }

        composable(
            route = "player_interface?highlight={highlight}",
            arguments = listOf(navArgument("highlight") { nullable = true; defaultValue = null })
        ) { backStackEntry ->
            var highlightId by remember(backStackEntry) {
                mutableStateOf(backStackEntry.arguments?.getString("highlight"))
            }
            PlayerInterfaceSettingsScreen(
                onNavigateBack = safePopBackStack,
                onNavigateToControlEditor = {
                    navController.navigate("control_layout_editor") { launchSingleTop = true }
                },
                settingsViewModel = settingsViewModel,
                highlightSettingId = highlightId,
                onHighlightConsumed = { highlightId = null }
            )
        }

        composable(
            route = "control_layout_editor"
        ) {
            ControlLayoutEditorScreen(
                onNavigateBack = safePopBackStack,
                settingsViewModel = settingsViewModel
            )
        }

        //  Feed (Reels/Shorts style) 
        composable(
            route = "feed/{startIndex}",
            arguments = listOf(
                navArgument("startIndex") { type = NavType.IntType; defaultValue = 0 }
            )
        ) { backStackEntry ->
            val startIndex = backStackEntry.arguments?.getInt("startIndex") ?: 0
            val feedVideosState by videoListViewModel.feedVideos.collectAsStateWithLifecycle()
            val videos = remember(feedVideosState) {
                feedVideosState ?: videoListViewModel.videosFlat.value
            }
            val feedEngine = remember(context) { MPVPlayerEngine(context.applicationContext) }
            DisposableEffect(feedEngine) {
                onDispose {
                    feedEngine.release()
                }
            }
            FeedScreen(
                videos     = videos,
                startIndex = startIndex,
                engine     = feedEngine,
                onBack     = safePopBackStack,
                onPlayVideoInPlayer = { video, playlist ->
                    onNavigateToPlayer(video, playlist)
                }
            )
        }

        composable(
            route = "search_results/{query}",
            arguments = listOf(navArgument("query") { type = NavType.StringType })
        ) { backStackEntry ->
            val query = backStackEntry.arguments?.getString("query") ?: ""
            SearchResultsScreen(
                query = query,
                viewModel = videoListViewModel,
                homeViewModel = homeViewModel,
                onVideoSelected = { video, playlist, lastPositionMs ->
                    val flatVideos = videoListViewModel.videosFlat.value
                    val queueVideos = getLogicalQueue(
                        video = video,
                        playlist = playlist,
                        flatVideos = flatVideos,
                        currentViewMode = videoListViewModel.viewSettings.value.viewMode,
                        sortField = videoListViewModel.viewSettings.value.sortField,
                        sortDirection = videoListViewModel.viewSettings.value.sortDirection
                    )
                    navigateToPlayer(video, queueVideos, lastPositionMs)
                },
                onBack = safePopBackStack
            )
        }
        }
        }

        CapsuleNavigationBar(
            visible = showBottomBar,
            currentRoute = currentRoute,
            onNavigate = { route ->
                navScrollBehavior.expand()
                navigateToTopLevel(route)
            },
            onTabReselect = { route ->
                navScrollBehavior.expand()
                navigateToTopLevel(route)
            },
            liquidGlassEnabled = isLiquidGlassEnabled,
            backdropLayer = if (motionConfig.enableBlurEffects) backdropLayer else null,
            containerOffsetInRoot = containerOffsetInRoot,
            scrollBehavior = navScrollBehavior,
            autoHideOnScroll = autoHideNavBarOnScroll,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    }
}

fun NavController.safePopBackStack(): Boolean {
    val currentEntry = currentBackStackEntry
    return if (previousBackStackEntry != null && 
        currentEntry != null && 
        currentEntry.lifecycle.currentState == Lifecycle.State.RESUMED
    ) {
        popBackStack()
    } else {
        false
    }
}

private fun getLogicalQueue(
    video: Video,
    playlist: List<Video>,
    flatVideos: List<Video>,
    currentViewMode: ViewMode,
    sortField: SortField,
    sortDirection: SortDirection
): List<Video> {
    PerfTracer.markQueueConstructionStart()
    val result = if (video.folderName.isNotEmpty()) {
        if (currentViewMode == ViewMode.FILES) {
            flatVideos.applySort(sortField, sortDirection)
        } else {
            flatVideos.filter { it.folderName == video.folderName }.applySort(sortField, sortDirection)
        }
    } else {
        playlist
    }
    PerfTracer.markQueueConstructionEnd(result.size)
    return result
}
