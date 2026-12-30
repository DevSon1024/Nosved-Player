package com.devson.nvplayer.ui.screen.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devson.nvplayer.data.model.LibraryCategory
import com.devson.nvplayer.data.model.LibraryMediaItem
import com.devson.nvplayer.data.model.LibraryMediaType
import com.devson.nvplayer.data.model.LibraryUiState
import com.devson.nvplayer.domain.model.PlaylistType
import com.devson.nvplayer.ui.common.components.fab.NosvedExpressiveFab
import com.devson.nvplayer.ui.common.components.fab.NosvedFabPreviewData
import com.devson.nvplayer.ui.common.components.fab.nosvedQuickFabPosition
import com.devson.nvplayer.ui.common.popup.SearchSuggestionsPopup
import com.devson.nvplayer.ui.screen.NetworkStreamDialog
import com.devson.nvplayer.ui.screen.library.components.CategoryFilterRow
import com.devson.nvplayer.ui.screen.library.components.ContinueWatchingRow
import com.devson.nvplayer.ui.screen.library.components.MediaHeroCarousel
import com.devson.nvplayer.ui.screen.library.components.MediaPosterCard
import com.devson.nvplayer.ui.screen.library.components.RecentlyAddedRow
import com.devson.nvplayer.ui.theme.LocalMotionConfig
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.ui.theme.expressivePressScale
import com.devson.nvplayer.viewmodel.LibraryViewModel
import com.devson.nvplayer.viewmodel.PlaylistViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryHomeScreen(
    viewModel: LibraryViewModel,
    playlistViewModel: PlaylistViewModel? = null,
    liquidGlassEnabled: Boolean = true,
    onMediaClick: (LibraryMediaItem) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onNavigateToSearch: (String) -> Unit,
    onPlayStream: (Uri) -> Unit = {},
    onNetworkHistoryClick: () -> Unit = {},
    onNavigateToStreak: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onNavigateToPlaylistDetail: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val searchSuggestions by viewModel.searchSuggestions.collectAsStateWithLifecycle()
    val motionConfig = LocalMotionConfig.current

    var searchActive by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var showNetworkDialog by remember { mutableStateOf(false) }
    val topBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    BackHandler(enabled = searchActive) {
        searchActive = false
        searchText = ""
        viewModel.clearSearchSuggestions()
    }

    BackHandler(enabled = !searchActive && selectedCategory != LibraryCategory.ALL) {
        viewModel.selectCategory(LibraryCategory.ALL)
    }

    LaunchedEffect(searchActive) {
        if (searchActive) {
            searchFocusRequester.requestFocus()
        }
    }

    if (showNetworkDialog) {
        NetworkStreamDialog(
            onDismiss = { showNetworkDialog = false },
            onPlay = { uri ->
                showNetworkDialog = false
                onPlayStream(uri)
            },
            onHistoryClick = {
                showNetworkDialog = false
                onNetworkHistoryClick()
            }
        )
    }

    Scaffold(
        topBar = {
            Box(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    scrollBehavior = topBarScrollBehavior,
                    title = {
                        if (searchActive) {
                            OutlinedTextField(
                                value = searchText,
                                onValueChange = { query ->
                                    searchText = query
                                    viewModel.onSearchQueryChanged(query)
                                },
                                placeholder = {
                                    Text(
                                        text = "Search movies, shows, streams...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester),
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboardController?.hide()
                                        if (searchText.isNotBlank()) {
                                            searchActive = false
                                            val query = searchText.trim()
                                            searchText = ""
                                            viewModel.clearSearchSuggestions()
                                            onNavigateToSearch(query)
                                        }
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBorderColor = Color.Transparent
                                )
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.VideoLibrary,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .padding(6.dp)
                                            .size(20.dp)
                                    )
                                }
                                Text(
                                    text = "Library",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )
                                )
                            }
                        }
                    },
                    actions = {
                        if (searchActive) {
                            IconButton(onClick = {
                                searchActive = false
                                searchText = ""
                                viewModel.clearSearchSuggestions()
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close Search"
                                )
                            }
                        } else {
                            IconButton(onClick = onNavigateToStreak) {
                                Icon(
                                    imageVector = Icons.Filled.Whatshot,
                                    contentDescription = "Watch Streak",
                                    tint = Color(0xFFFF6D00)
                                )
                            }
                            IconButton(onClick = { showNetworkDialog = true }) {
                                Icon(
                                    imageVector = Icons.Filled.Language,
                                    contentDescription = "Play Network Stream",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { searchActive = true }) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = "Search"
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.appSurfaces.pageBackground,
                        scrolledContainerColor = MaterialTheme.appSurfaces.scrolledTopBar,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )

                if (searchActive && searchSuggestions.isNotEmpty()) {
                    SearchSuggestionsPopup(
                        suggestions = searchSuggestions,
                        keyboard = keyboardController,
                        onSuggestionClick = { title ->
                            searchActive = false
                            searchText = ""
                            viewModel.clearSearchSuggestions()
                            onNavigateToSearch(title)
                        }
                    )
                }
            }
        },
        floatingActionButton = {
            LibraryQuickFab(
                viewModel = viewModel,
                uiState = uiState,
                onMediaClick = onMediaClick,
                onNetworkStreamClick = { showNetworkDialog = true }
            )
        },
        containerColor = MaterialTheme.appSurfaces.pageBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection)
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = uiState) {
                is LibraryUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is LibraryUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                is LibraryUiState.Success -> {
                    val isGlobalEmpty = state.allItems.isEmpty() &&
                        selectedCategory == LibraryCategory.ALL &&
                        state.heroItems.isEmpty() &&
                        state.continueWatching.isEmpty()

                    if (isGlobalEmpty) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            LibraryEmptyState(
                                onRefresh = { viewModel.refresh() },
                                onStreamClick = { showNetworkDialog = true }
                            )
                        }
                    } else {
                        val categoryBackdropLayer = rememberGraphicsLayer()
                        var contentOffsetInRoot by remember { mutableStateOf(Offset.Zero) }
                        val useBackdropBlur = liquidGlassEnabled && motionConfig.enableBlurEffects

                        Box(modifier = Modifier.fillMaxSize()) {
                            // Smooth directional page transition between All, Movies, and Shows
                            AnimatedContent(
                                targetState = selectedCategory,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onGloballyPositioned { contentOffsetInRoot = it.positionInRoot() }
                                    .then(
                                        if (useBackdropBlur) {
                                            Modifier.drawWithContent {
                                                categoryBackdropLayer.record {
                                                    this@drawWithContent.drawContent()
                                                }
                                                drawLayer(categoryBackdropLayer)
                                            }
                                        } else {
                                            Modifier
                                        }
                                    ),
                                transitionSpec = {
                                    if (motionConfig.reducedMotion) {
                                        fadeIn(tween(140)) togetherWith fadeOut(tween(110))
                                    } else {
                                        val forward = targetState.ordinal > initialState.ordinal
                                        val enterSlide = slideInHorizontally(
                                            animationSpec = spring(
                                                dampingRatio = 0.80f,
                                                stiffness = Spring.StiffnessMediumLow
                                            ),
                                            initialOffsetX = { width -> if (forward) width / 5 else -width / 5 }
                                        ) + fadeIn(
                                            animationSpec = spring(
                                                dampingRatio = 1.0f,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                        val exitSlide = slideOutHorizontally(
                                            animationSpec = spring(
                                                dampingRatio = 0.80f,
                                                stiffness = Spring.StiffnessMediumLow
                                            ),
                                            targetOffsetX = { width -> if (forward) -width / 6 else width / 6 }
                                        ) + fadeOut(
                                            animationSpec = spring(
                                                dampingRatio = 1.0f,
                                                stiffness = Spring.StiffnessHigh
                                            )
                                        )
                                        enterSlide togetherWith exitSlide
                                    }
                                },
                                label = "libraryCategoryPageTransition"
                            ) { category ->
                                val listState = rememberLazyListState()
                                val filteredItems = remember(state.allItems, category) {
                                    when (category) {
                                        LibraryCategory.ALL -> state.allItems
                                        LibraryCategory.MOVIES -> state.allItems.filter { it.type == LibraryMediaType.MOVIE }
                                        LibraryCategory.SHOWS -> state.allItems.filter { it.type == LibraryMediaType.TV_SHOW }
                                    }
                                }
                                val chunkedItems = remember(filteredItems) { filteredItems.chunked(3) }

                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(top = 60.dp, bottom = 128.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    if (category == LibraryCategory.ALL) {
                                        // 1. Hero Carousel (All tab)
                                        if (state.heroItems.isNotEmpty()) {
                                            item(key = "hero_carousel", contentType = "hero_carousel") {
                                                MediaHeroCarousel(
                                                    items = state.heroItems,
                                                    onItemClick = { item ->
                                                        if (item.seriesId != null && item.type == LibraryMediaType.TV_SHOW) {
                                                            onSeriesClick(item.seriesId)
                                                        } else {
                                                            onMediaClick(item)
                                                        }
                                                    }
                                                )
                                            }
                                        }

                                        // 2. Playlists Quick Access Strip
                                        if (playlistViewModel != null) {
                                            item(key = "playlists_quick_strip", contentType = "playlists_strip") {
                                                LibraryPlaylistsQuickStrip(
                                                    playlistViewModel = playlistViewModel,
                                                    onOpenPlaylists = onNavigateToPlaylists,
                                                    onOpenPlaylistDetail = onNavigateToPlaylistDetail
                                                )
                                            }
                                        }

                                        // 3. Continue Watching Row
                                        if (state.continueWatching.isNotEmpty()) {
                                            item(key = "continue_watching", contentType = "continue_watching") {
                                                ContinueWatchingRow(
                                                    items = state.continueWatching,
                                                    onItemClick = onMediaClick,
                                                    onRemoveClick = { item ->
                                                        viewModel.removeFromHistory(item.videoUri)
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    if (filteredItems.isEmpty()) {
                                        item(key = "empty_category_${category.name}", contentType = "empty_category") {
                                            CategoryEmptyState(
                                                category = category,
                                                onScanClick = { viewModel.refresh() }
                                            )
                                        }
                                    } else {
                                        // 4. Recently Added Row
                                        if (state.recentlyAdded.isNotEmpty()) {
                                            item(key = "recently_added_${category.name}", contentType = "recently_added") {
                                                RecentlyAddedRow(
                                                    title = when (category) {
                                                        LibraryCategory.ALL -> "Recently Added"
                                                        LibraryCategory.MOVIES -> "Latest Movies"
                                                        LibraryCategory.SHOWS -> "Popular Shows"
                                                    },
                                                    items = state.recentlyAdded,
                                                    onItemClick = { item ->
                                                        if (item.seriesId != null && item.type == LibraryMediaType.TV_SHOW) {
                                                            onSeriesClick(item.seriesId)
                                                        } else {
                                                            onMediaClick(item)
                                                        }
                                                    }
                                                )
                                            }
                                        }

                                        // 5. Categorized 3-column grid (Movies, Shows)
                                        if (category != LibraryCategory.ALL) {
                                            item(key = "all_media_header_${category.name}", contentType = "section_header") {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "All ${category.displayName}",
                                                        style = MaterialTheme.typography.titleMedium.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 18.sp
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.appSurfaces.cardContainer
                                                    ) {
                                                        Text(
                                                            text = "${filteredItems.size}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            items(
                                                items = chunkedItems,
                                                key = { row -> "${category.name}_${row.firstOrNull()?.id ?: ""}" },
                                                contentType = { "poster_row" }
                                            ) { rowItems ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .animateItem()
                                                        .padding(horizontal = 16.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    for (item in rowItems) {
                                                        MediaPosterCard(
                                                            item = item,
                                                            onClick = {
                                                                if (item.seriesId != null && item.type == LibraryMediaType.TV_SHOW) {
                                                                    onSeriesClick(item.seriesId)
                                                                } else {
                                                                    onMediaClick(item)
                                                                }
                                                            },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    repeat(3 - rowItems.size) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Floating centered category capsule above scrolling content
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .padding(top = 8.dp, start = 16.dp, end = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CategoryFilterRow(
                                    selectedCategory = selectedCategory,
                                    onSelectCategory = { viewModel.selectCategory(it) },
                                    liquidGlassEnabled = liquidGlassEnabled,
                                    backdropLayer = if (useBackdropBlur) categoryBackdropLayer else null,
                                    containerOffsetInRoot = contentOffsetInRoot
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
private fun LibraryEmptyState(
    onRefresh: () -> Unit,
    onStreamClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 32.dp, top = 32.dp, end = 32.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.appSurfaces.cardContainer,
            modifier = Modifier.size(80.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.MovieFilter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Your Smart Library is Empty",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Scan your local storage or stream online videos directly to populate your library.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRefresh,
                shape = CircleShape
            ) {
                Icon(imageVector = Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Scan Storage")
            }

            OutlinedButton(
                onClick = onStreamClick,
                shape = CircleShape
            ) {
                Icon(imageVector = Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Stream URL")
            }
        }
    }
}

@Composable
private fun CategoryEmptyState(
    category: LibraryCategory,
    onScanClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.appSurfaces.cardContainer,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when (category) {
                        LibraryCategory.MOVIES -> Icons.Filled.Movie
                        LibraryCategory.SHOWS -> Icons.Filled.Tv
                        else -> Icons.Filled.VideoLibrary
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "No ${category.displayName} Found",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "No media files detected under this category. Switch to another tab or refresh your library.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = onScanClick,
            shape = CircleShape
        ) {
            Icon(imageVector = Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Re-scan Library")
        }
    }
}

@Composable
private fun LibraryQuickFab(
    viewModel: LibraryViewModel,
    uiState: LibraryUiState,
    onMediaClick: (LibraryMediaItem) -> Unit,
    onNetworkStreamClick: () -> Unit
) {
    val quickFabVideo by viewModel.videoListViewModel.quickFabLastPlayedVideo.collectAsStateWithLifecycle()
    val viewSettings by viewModel.videoListViewModel.viewSettings.collectAsStateWithLifecycle()

    val continueWatchingItem = (uiState as? LibraryUiState.Success)?.continueWatching?.firstOrNull()

    val effectiveUri = continueWatchingItem?.videoUri ?: quickFabVideo?.uri
    val effectiveTitle = continueWatchingItem?.title ?: quickFabVideo?.title
    val effectiveDuration = continueWatchingItem?.durationMs ?: quickFabVideo?.duration ?: 0L
    val effectivePosition = continueWatchingItem?.playbackPositionMs ?: 0L

    val previewData = remember(effectiveUri, effectiveTitle, effectiveDuration, effectivePosition) {
        effectiveUri?.let { uri ->
            NosvedFabPreviewData(
                uri = uri,
                title = effectiveTitle,
                durationMs = effectiveDuration,
                lastPositionMs = effectivePosition
            )
        }
    }

    NosvedExpressiveFab(
        visible = viewSettings.showQuickFab,
        enablePreview = viewSettings.enableFabPreview,
        previewData = previewData,
        modifier = Modifier.nosvedQuickFabPosition(scaffoldHandlesBottomInsets = false),
        onPlayLastPlayed = {
            if (continueWatchingItem != null) {
                onMediaClick(continueWatchingItem)
            } else if (effectiveUri != null) {
                val allItems = (uiState as? LibraryUiState.Success)?.allItems ?: emptyList()
                val matchItem = allItems.find { it.videoUri == effectiveUri }
                if (matchItem != null) {
                    onMediaClick(matchItem)
                } else {
                    onMediaClick(
                        LibraryMediaItem(
                            id = effectiveUri,
                            title = effectiveTitle ?: "Video",
                            cleanedTitle = effectiveTitle ?: "Video",
                            videoUri = effectiveUri,
                            type = LibraryMediaType.MOVIE,
                            durationMs = effectiveDuration,
                            playbackPositionMs = effectivePosition
                        )
                    )
                }
            }
        },
        onNetworkStreamClick = onNetworkStreamClick
    )
}

@Composable
private fun LibraryPlaylistsQuickStrip(
    playlistViewModel: PlaylistViewModel,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylistDetail: (Long) -> Unit
) {
    val playlists by playlistViewModel.playlistsState.collectAsStateWithLifecycle()
    val favorites = remember(playlists) { playlists.firstOrNull { it.type == PlaylistType.FAVORITES } }
    val watchLater = remember(playlists) { playlists.firstOrNull { it.type == PlaylistType.WATCH_LATER } }
    val customCount = remember(playlists) { playlists.count { !it.isSystem } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AssistChip(
            onClick = {
                if (favorites != null) onOpenPlaylistDetail(favorites.id) else onOpenPlaylists()
            },
            modifier = Modifier.expressivePressScale(pressedScale = 0.96f),
            label = {
                val count = favorites?.videoCount ?: 0
                Text(if (count > 0) "Favorites ($count)" else "Favorites")
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.appSurfaces.cardContainer
            ),
            border = null,
            shape = CircleShape
        )

        AssistChip(
            onClick = {
                if (watchLater != null) onOpenPlaylistDetail(watchLater.id) else onOpenPlaylists()
            },
            modifier = Modifier.expressivePressScale(pressedScale = 0.96f),
            label = {
                val count = watchLater?.videoCount ?: 0
                Text(if (count > 0) "Watch Later ($count)" else "Watch Later")
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.WatchLater,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.appSurfaces.cardContainer
            ),
            border = null,
            shape = CircleShape
        )

        AssistChip(
            onClick = onOpenPlaylists,
            modifier = Modifier.expressivePressScale(pressedScale = 0.96f),
            label = {
                Text(if (customCount > 0) "Playlists ($customCount)" else "Playlists")
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.appSurfaces.cardContainer
            ),
            border = null,
            shape = CircleShape
        )
    }
}
