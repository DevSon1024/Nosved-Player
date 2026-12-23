package com.devson.nvplayer.ui.screen

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.devson.nvplayer.BuildConfig
import com.devson.nvplayer.R
import com.devson.nvplayer.feature.vault.api.VaultFeatureProvider
import com.devson.nvplayer.ui.common.components.AnimatedNosvedLogo
import com.devson.nvplayer.ui.screen.settings.SettingsSearchEntry
import com.devson.nvplayer.ui.screen.settings.buildSettingsSearchIndex
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToLogs: () -> Unit,
    onNavigateToPrivacyPolicy: () -> Unit,
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToListOption: () -> Unit = {},
    onNavigateToScanFolders: () -> Unit = {},
    onNavigateToTool: () -> Unit = {},
    onNavigateToRecycleBin: () -> Unit = {},
    onNavigateToPlayerInterface: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToCustomHome: () -> Unit = {},
    onNavigateToStorageAnalyzer: () -> Unit = {},
    onNavigateToVault: () -> Unit = {},
    onNavigateToGestures: () -> Unit = {},

    onNavigateToMpvConfig: () -> Unit = {},
    onNavigateToLanguageSettings: () -> Unit = {},
    onNavigateToPermissions: () -> Unit = {},
    onNavigateToSettingResult: (route: String, settingId: String) -> Unit = { _, _ -> },
    settingsViewModel: SettingsViewModel = viewModel()
) {
    val isDeveloperMode  by settingsViewModel.isDeveloperMode.collectAsState()

    val settingsAppearance = stringResource(R.string.settings_appearance)
    val settingsPlayer = stringResource(R.string.settings_player)
    val settingsApp = stringResource(R.string.settings_app)
    val settingsDeveloper = stringResource(R.string.settings_developer)

    // Version tap easter-egg for developer mode
    var tapCount      by remember { mutableIntStateOf(0) }
    var lastTapTime   by remember { mutableLongStateOf(0L) }

    // Read real version from PackageManager
    val context = LocalContext.current
    val unknownText = stringResource(R.string.unknown)
    val versionName = remember(context, unknownText) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: unknownText
        }.getOrDefault(unknownText)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    var highlightedItemId by remember { mutableStateOf<String?>(null) }
    var pendingScrollTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var filteredResults by remember { mutableStateOf<List<SettingsSearchEntry>>(emptyList()) }

    val searchableItems = remember(isDeveloperMode) {
        buildSettingsSearchIndex(isDeveloperMode = isDeveloperMode)
    }

    val topLevelSectionMap = remember {
        mapOf(
            "top_appearance" to ("appearance" to 2),
            "top_gestures" to ("gestures" to 5),
            "top_folders" to ("folders" to 5),
            "top_player_interface" to ("player_interface" to 5),
            "top_language" to ("language" to 5),
            "top_mpv_conf" to ("mpv_conf" to 5),
            "top_media_tools" to ("media_tools" to 8),
            "top_recycle_bin" to ("recycle_bin" to 8),
            "top_storage_analyzer" to ("storage_analyzer" to 8),
            "top_privacy_vault" to ("privacy_vault" to 8),
            "top_about" to ("about" to 11),
            "top_privacy_policy" to ("privacy_policy" to 11),
            "top_permissions" to ("permissions" to 11),
            "top_error_logs" to ("error_logs" to 14)
        )
    }

    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            debouncedQuery = ""
            isSearching = false
            filteredResults = emptyList()
        } else {
            isSearching = true
            delay(220L)
            debouncedQuery = trimmed
        }
    }

    val isVaultEnabled = remember { VaultFeatureProvider.get().isEnabled }
    val requiresAllFilesAccess = remember { VaultFeatureProvider.get().requiresAllFilesAccess }

    LaunchedEffect(debouncedQuery, searchableItems, isVaultEnabled, requiresAllFilesAccess) {
        val q = debouncedQuery.lowercase()
        if (q.isEmpty()) {
            filteredResults = emptyList()
            isSearching = false
        } else {
            val matches = withContext(Dispatchers.Default) {
                searchableItems.filter { entry ->
                    (isVaultEnabled || entry.id != "top_privacy_vault") &&
                        (requiresAllFilesAccess || entry.id != "folder_scan_mode") && (
                        entry.title.lowercase().contains(q) ||
                            entry.subtitle.lowercase().contains(q) ||
                            entry.category.lowercase().contains(q) ||
                            entry.keywords.lowercase().contains(q)
                        )
                }
            }
            filteredResults = matches
            isSearching = false
        }
    }

    LaunchedEffect(pendingScrollTarget, searchQuery) {
        val target = pendingScrollTarget
        if (target != null && searchQuery.isEmpty()) {
            listState.animateScrollToItem(target.second)
            highlightedItemId = target.first
            pendingScrollTarget = null
        }
    }

    BackHandler(enabled = searchQuery.isNotEmpty() || isSearchFocused) {
        searchQuery = ""
        isSearchFocused = false
        focusManager.clearFocus()
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.appSurfaces.pageBackground,
                    scrolledContainerColor = MaterialTheme.appSurfaces.scrolledTopBar,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                ),
                scrollBehavior = scrollBehavior
            )
        },
        containerColor = MaterialTheme.appSurfaces.pageBackground
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            SettingsSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                isFocused = isSearchFocused,
                isSearching = isSearching,
                onFocusChanged = { isSearchFocused = it },
                onClear = {
                    searchQuery = ""
                },
                onSearchAction = {
                    focusManager.clearFocus()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            AnimatedContent(
                targetState = searchQuery.isNotBlank(),
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                },
                label = "settings_search_content",
                modifier = Modifier.weight(1f)
            ) { isSearchActive ->
                if (isSearchActive) {
                    if (isSearching && filteredResults.isEmpty()) {
                        SettingsSearchLoadingState(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = paddingValues.calculateBottomPadding() + 96.dp)
                        )
                    } else if (filteredResults.isEmpty()) {
                        SettingsSearchEmptyState(
                            query = searchQuery,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = paddingValues.calculateBottomPadding() + 96.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                top = 4.dp,
                                end = 16.dp,
                                bottom = paddingValues.calculateBottomPadding() + 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = filteredResults,
                                key = { it.id }
                            ) { entry ->
                                SettingsSearchResultRow(
                                    entry = entry,
                                    onClick = {
                                        focusManager.clearFocus()
                                        isSearchFocused = false
                                        searchQuery = ""
                                        if (entry.route == "settings") {
                                            pendingScrollTarget = topLevelSectionMap[entry.id]
                                        } else {
                                            onNavigateToSettingResult(entry.route, entry.id)
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            top = 0.dp,
                            end = 16.dp,
                            bottom = paddingValues.calculateBottomPadding() + 96.dp
                        )
                    ) {
            item {
                Spacer(Modifier.height(4.dp))
                // App identity card
                AppIdentityCard(
                    versionName = versionName,
                    onClick = onNavigateToProfile,
                    onVersionTap = {
                        if (!isDeveloperMode) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapTime > 600) tapCount = 1 else tapCount++
                            lastTapTime = now
                            if (tapCount >= 8) {
                                settingsViewModel.enableDeveloperMode()
                                tapCount = 0
                            }
                        }
                    }
                )
            }

            // APPEARANCE
            settingsSection(settingsAppearance) {
                item {
                    SettingsGroupCard {
                        SettingsItemRow(
                            icon = Icons.Default.Palette,
                            title = stringResource(R.string.settings_display),
                            subtitle = stringResource(R.string.settings_display_desc),
                            onClick = onNavigateToAppearance,
                            isHighlighted = highlightedItemId == "appearance",
                            onHighlightFinished = {
                                if (highlightedItemId == "appearance") highlightedItemId = null
                            }
                        )
                    }
                }
            }

            // Player Section
            settingsSection(settingsPlayer) {
                item {
                    SettingsGroupCard {
                        SettingsItemRow(
                            icon = Icons.Default.Swipe,
                            title = "Gestures & Taps",
                            subtitle = "Customize swipe and tap behaviors",
                            onClick = onNavigateToGestures,
                            isHighlighted = highlightedItemId == "gestures",
                            onHighlightFinished = {
                                if (highlightedItemId == "gestures") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Folder,
                            title = "Folders",
                            subtitle = stringResource(R.string.settings_about_folders),
                            onClick = onNavigateToScanFolders,
                            isHighlighted = highlightedItemId == "folders",
                            onHighlightFinished = {
                                if (highlightedItemId == "folders") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Tune,
                            title = "Player Interface",
                            subtitle = "Manage player layout and visibility",
                            onClick = onNavigateToPlayerInterface,
                            isHighlighted = highlightedItemId == "player_interface",
                            onHighlightFinished = {
                                if (highlightedItemId == "player_interface") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Language,
                            title = "Language",
                            subtitle = "Default audio and subtitle language preferences",
                            onClick = onNavigateToLanguageSettings,
                            isHighlighted = highlightedItemId == "language",
                            onHighlightFinished = {
                                if (highlightedItemId == "language") highlightedItemId = null
                            }
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Settings,
                            title = "mpv.conf Configuration",
                            subtitle = "Customize raw options (vo, ao, hwdec, etc.)",
                            onClick = onNavigateToMpvConfig,
                            isHighlighted = highlightedItemId == "mpv_conf",
                            onHighlightFinished = {
                                if (highlightedItemId == "mpv_conf") highlightedItemId = null
                            }
                        )
                    }
                }
            }

            // Tools Section
            settingsSection("Tools") {
                item {
                    SettingsGroupCard {
                        SettingsItemRow(
                            icon = Icons.Default.Build,
                            title = "Media Tools",
                            subtitle = "Timestamp converter, video editor and more",
                            onClick = onNavigateToTool,
                            isHighlighted = highlightedItemId == "media_tools",
                            onHighlightFinished = {
                                if (highlightedItemId == "media_tools") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Delete,
                            title = "Recycle Bin",
                            subtitle = "Manage deleted videos",
                            onClick = onNavigateToRecycleBin,
                            isHighlighted = highlightedItemId == "recycle_bin",
                            onHighlightFinished = {
                                if (highlightedItemId == "recycle_bin") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Analytics,
                            title = "Storage Analyzer",
                            subtitle = "Inspect video space usage and disk capacity",
                            onClick = onNavigateToStorageAnalyzer,
                            isHighlighted = highlightedItemId == "storage_analyzer",
                            onHighlightFinished = {
                                if (highlightedItemId == "storage_analyzer") highlightedItemId = null
                            }
                        )
                        if (isVaultEnabled) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 72.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            SettingsItemRow(
                                icon = Icons.Default.Lock,
                                title = "Privacy Vault",
                                subtitle = "Encrypted storage for private videos",
                                onClick = onNavigateToVault,
                                isHighlighted = highlightedItemId == "privacy_vault",
                                onHighlightFinished = {
                                    if (highlightedItemId == "privacy_vault") highlightedItemId = null
                                }
                            )
                        }
                    }
                }
            }

            // App Section
            settingsSection(settingsApp) {
                item {
                    SettingsGroupCard {
                        SettingsItemRow(
                            icon = Icons.Default.Info,
                            title = stringResource(R.string.settings_about),
                            subtitle = stringResource(R.string.settings_about_desc),
                            onClick = onNavigateToAbout,
                            isHighlighted = highlightedItemId == "about",
                            onHighlightFinished = {
                                if (highlightedItemId == "about") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Policy,
                            title = stringResource(R.string.settings_privacy),
                            subtitle = stringResource(R.string.settings_privacy_desc),
                            onClick = onNavigateToPrivacyPolicy,
                            isHighlighted = highlightedItemId == "privacy_policy",
                            onHighlightFinished = {
                                if (highlightedItemId == "privacy_policy") highlightedItemId = null
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 72.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        SettingsItemRow(
                            icon = Icons.Default.Security,
                            title = "Permissions",
                            subtitle = "Manage storage and system permissions",
                            onClick = onNavigateToPermissions,
                            isHighlighted = highlightedItemId == "permissions",
                            onHighlightFinished = {
                                if (highlightedItemId == "permissions") highlightedItemId = null
                            }
                        )
                    }
                }
            }

            // Developer Section
            if (isDeveloperMode) {
                settingsSection(settingsDeveloper) {
                    item {
                        SettingsGroupCard {
                            SettingsItemRow(
                                icon = Icons.Default.Code,
                                title = stringResource(R.string.settings_error_logs),
                                subtitle = stringResource(R.string.settings_error_logs_desc),
                                onClick = onNavigateToLogs,
                                isHighlighted = highlightedItemId == "error_logs",
                                onHighlightFinished = {
                                    if (highlightedItemId == "error_logs") highlightedItemId = null
                                }
                            )
                        }
                    }
                }
            }
        }
                }
            }
        }
    }
}

fun LazyListScope.settingsSection(
    title: String,
    content: LazyListScope.() -> Unit
) {
    item {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp)
        )
    }
    content()
    item {
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.appSurfaces.cardContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)),
            content = content
        )
    }
}

@Composable
fun SettingsItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    onHighlightFinished: () -> Unit = {}
) {
    val blinkAlpha = remember { Animatable(0f) }

    LaunchedEffect(isHighlighted) {
        if (isHighlighted) {
            blinkAlpha.snapTo(0f)
            blinkAlpha.animateTo(1f, animationSpec = tween(durationMillis = 220))
            blinkAlpha.animateTo(0f, animationSpec = tween(durationMillis = 550))
            onHighlightFinished()
        }
    }

    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f * blinkAlpha.value)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(highlightColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun AppIdentityCard(
    versionName: String,
    onClick: () -> Unit = {},
    onVersionTap: () -> Unit = {}
) {
    Card(
        modifier       = Modifier.fillMaxWidth(),
        shape          = RoundedCornerShape(20.dp),
        colors          = CardDefaults.cardColors(
            containerColor = MaterialTheme.appSurfaces.cardContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier            = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment   = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Gradient app logo circle
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.secondary
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                AnimatedNosvedLogo(
                    modifier = Modifier.size(38.dp),
                    color    = MaterialTheme.colorScheme.onPrimary,
                    animateOnEntry = true
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = "Nosved",
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color      = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text  = stringResource(R.string.settings_version, versionName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Subtle badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (BuildConfig.DEBUG) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clickable { onVersionTap() }
                ) {
                    Text(
                        text      = if (BuildConfig.DEBUG) "DEBUG" else stringResource(R.string.settings_stable),
                        style     = MaterialTheme.typography.labelSmall,
                        color     = if (BuildConfig.DEBUG) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        modifier  = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "View Profile",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isFocused: Boolean,
    isSearching: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClear: () -> Unit,
    onSearchAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isFocused) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Surface(
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(25.dp),
        color = MaterialTheme.appSurfaces.cardContainer,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search settings",
                tint = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search settings...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                )
            }

            if (isSearching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                AnimatedVisibility(
                    visible = query.isNotEmpty(),
                    enter = fadeIn(tween(120)),
                    exit = fadeOut(tween(120))
                ) {
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.appSurfaces.cardContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = entry.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Default.MyLocation,
                contentDescription = "Locate setting",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SettingsSearchLoadingState(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(32.dp),
            strokeWidth = 3.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Searching settings...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSearchEmptyState(
    query: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.SearchOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "No settings found for \"$query\"",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (VaultFeatureProvider.get().isEnabled) {
                "Try searching for theme, gestures, subtitles, or vault"
            } else {
                "Try searching for theme, gestures, or subtitles"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}