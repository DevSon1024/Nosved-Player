package com.devson.nvplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import com.devson.nvplayer.data.media.MediaStoreHelper
import com.devson.nvplayer.data.repository.VideoRepository
import com.devson.nvplayer.ui.navigation.AppNavigation
import com.devson.nvplayer.ui.theme.NosvedPlayerTheme
import com.devson.nvplayer.ui.theme.appSurfaces
import com.devson.nvplayer.viewmodel.HomeViewModel
import com.devson.nvplayer.viewmodel.SettingsViewModel
import com.devson.nvplayer.viewmodel.VideoListViewModel
import com.devson.nvplayer.viewmodel.FileOperationsViewModel
import android.content.Context
import android.util.Log
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.net.Uri
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.data.repository.ViewSettingsRepository
import com.devson.nvplayer.util.IntentUriSanitizer
import com.devson.nvplayer.util.PerfTracer
import com.devson.nvplayer.util.StreamUrlValidator

class MainActivity : FragmentActivity() {

    private val deepLinkUri = mutableStateOf<Uri?>(null)
    private val shortcutDestination = mutableStateOf<String?>(null)

    private fun handleShortcutIntent(intent: Intent?) {
        if (intent == null) return
        val destination = intent.getStringExtra(com.devson.nvplayer.util.AppShortcutHelper.EXTRA_SHORTCUT_DESTINATION)
            ?: when (intent.action) {
                com.devson.nvplayer.util.AppShortcutHelper.ACTION_SHORTCUT_VIDEO_LIST -> "video_list"
                com.devson.nvplayer.util.AppShortcutHelper.ACTION_SHORTCUT_VAULT -> "vault"
                com.devson.nvplayer.util.AppShortcutHelper.ACTION_SHORTCUT_RECYCLE_BIN -> "recycle_bin"
                com.devson.nvplayer.util.AppShortcutHelper.ACTION_SHORTCUT_NETWORK_STREAM -> "network_history"
                else -> null
            }
        if (destination != null) {
            shortcutDestination.value = destination
            intent.removeExtra(com.devson.nvplayer.util.AppShortcutHelper.EXTRA_SHORTCUT_DESTINATION)
        }
    }

    private fun handleIntent(intent: Intent?): Uri? {
        if (intent == null) return null
        if (intent.getBooleanExtra("DEEP_LINK_CONSUMED", false)) return null

        var uri: Uri? = null
        val action = intent.action
        val type = intent.type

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

        if (uri != null && !IntentUriSanitizer.isSafeIncomingUri(this, uri)) {
            uri = null
        }

        if (uri != null) {
            intent.putExtra("DEEP_LINK_CONSUMED", true)
        }
        return uri
    }

    private val mediaStoreHelper by lazy { MediaStoreHelper(this) }
    private val repository by lazy { VideoRepository(mediaStoreHelper, this) }
    private val viewSettingsRepo by lazy { ViewSettingsRepository.getInstance(applicationContext) }
    private val playbackSettingsRepo by lazy { PlaybackSettingsRepository(applicationContext) }

    private val homeViewModel by lazy { HomeViewModel(applicationContext, repository) }
    private val settingsViewModel by lazy { ViewModelProvider(this)[SettingsViewModel::class.java] }
    private val videoListViewModel by lazy { VideoListViewModel(repository, viewSettingsRepo, playbackSettingsRepo) }
    private val fileOpsViewModel by lazy { ViewModelProvider(this)[FileOperationsViewModel::class.java] }

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (!isGranted) {
            Toast.makeText(this, "Notification permission is required for Background Play controls", Toast.LENGTH_LONG).show()
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            homeViewModel.loadFolders()
            videoListViewModel.loadVideos()
            checkNotificationPermission()
        } else {
            Toast.makeText(this, "Permission denied to read videos", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        PerfTracer.markMainActivityCreateStart()
        PerfTracer.traceSection("MainActivity.onCreate") {
            super.onCreate(savedInstanceState)
            enableEdgeToEdge()

        handleShortcutIntent(intent)
        lifecycleScope.launch(Dispatchers.IO) {
            com.devson.nvplayer.util.AppShortcutHelper.syncShortcuts(applicationContext)
        }

        val uri = handleIntent(intent)
        deepLinkUri.value = uri

        checkAndRequestPermissions()
        optimizeDisplayRefreshRate()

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
                    color = androidx.compose.material3.MaterialTheme.appSurfaces.pageBackground
                ) {
                    AppNavigation(
                        homeViewModel = homeViewModel,
                        settingsViewModel = settingsViewModel,
                        videoListViewModel = videoListViewModel,
                        fileOpsViewModel = fileOpsViewModel,
                        initialUri = deepLinkUri.value,
                        onDeepLinkHandled = { deepLinkUri.value = null },
                        shortcutDestination = shortcutDestination.value,
                        onShortcutHandled = { shortcutDestination.value = null }
                    )
                }
            }
        }
        }
        PerfTracer.markMainActivityCreateEnd()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
        val uri = handleIntent(intent)
        if (uri != null) {
            deepLinkUri.value = uri
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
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

    private fun checkAndRequestPermissions() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            homeViewModel.loadFolders()
            videoListViewModel.loadVideos()
            checkNotificationPermission()
        } else {
            requestPermissionLauncher.launch(permission)
        }
    }
}