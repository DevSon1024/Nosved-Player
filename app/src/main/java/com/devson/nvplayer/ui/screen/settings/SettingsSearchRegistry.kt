package com.devson.nvplayer.ui.screen.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Immutable
data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val route: String,
    val icon: ImageVector,
    val keywords: String = ""
)

fun Modifier.settingBlinkHighlight(
    isHighlighted: Boolean,
    cornerRadiusDp: Dp = 16.dp,
    onHighlightFinished: () -> Unit = {}
): Modifier = composed {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val blinkAlpha = remember { Animatable(0f) }

    LaunchedEffect(isHighlighted) {
        if (isHighlighted) {
            delay(160L)
            runCatching { bringIntoViewRequester.bringIntoView() }
            blinkAlpha.snapTo(0f)
            blinkAlpha.animateTo(1f, animationSpec = tween(durationMillis = 220))
            blinkAlpha.animateTo(0f, animationSpec = tween(durationMillis = 560))
            onHighlightFinished()
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    this
        .bringIntoViewRequester(bringIntoViewRequester)
        .drawWithContent {
            drawContent()
            val alpha = blinkAlpha.value
            if (alpha > 0.01f) {
                val radius = CornerRadius(cornerRadiusDp.toPx(), cornerRadiusDp.toPx())
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.22f * alpha),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.72f * alpha),
                    cornerRadius = radius,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
}

fun buildSettingsSearchIndex(isDeveloperMode: Boolean): List<SettingsSearchEntry> = buildList {
    // Top-level SettingsScreen entries
    add(
        SettingsSearchEntry(
            id = "top_appearance",
            title = "Appearance & Display",
            subtitle = "Theme, color palette, liquid glass, and thumbnails",
            category = "Settings",
            route = "settings",
            icon = Icons.Default.Palette,
            keywords = "appearance display theme"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_gestures",
            title = "Gestures & Taps",
            subtitle = "Customize swipe and tap behaviors",
            category = "Settings",
            route = "settings",
            icon = Icons.Default.Swipe,
            keywords = "gestures taps swipe"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_folders",
            title = "Folders",
            subtitle = "Manage folder scanning and visibility",
            category = "Settings",
            route = "settings",
            icon = Icons.Default.Folder,
            keywords = "folders scan directory"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_player_interface",
            title = "Player Interface",
            subtitle = "Manage player layout and visibility",
            category = "Settings",
            route = "settings",
            icon = Icons.Default.Tune,
            keywords = "player interface layout controls"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_language",
            title = "Language",
            subtitle = "Default audio and subtitle language preferences",
            category = "Settings",
            route = "settings",
            icon = Icons.Default.Language,
            keywords = "language audio subtitle"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_mpv_conf",
            title = "mpv.conf Configuration",
            subtitle = "Customize raw options (vo, ao, hwdec, etc.)",
            category = "Settings",
            route = "settings",
            icon = Icons.Default.Settings,
            keywords = "mpv.conf config raw"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_media_tools",
            title = "Media Tools",
            subtitle = "Timestamp converter, video editor and more",
            category = "Tools",
            route = "settings",
            icon = Icons.Default.Build,
            keywords = "tools frame subtitle extraction"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_recycle_bin",
            title = "Recycle Bin",
            subtitle = "Manage deleted videos",
            category = "Tools",
            route = "settings",
            icon = Icons.Default.Delete,
            keywords = "recycle bin trash deleted"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_storage_analyzer",
            title = "Storage Analyzer",
            subtitle = "Inspect video space usage and disk capacity",
            category = "Tools",
            route = "settings",
            icon = Icons.Default.Analytics,
            keywords = "storage analyzer disk space"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_privacy_vault",
            title = "Privacy Vault",
            subtitle = "Encrypted storage for private videos",
            category = "Tools",
            route = "settings",
            icon = Icons.Default.Lock,
            keywords = "vault private encrypted"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_about",
            title = "About",
            subtitle = "App version, developer info, and credits",
            category = "App",
            route = "settings",
            icon = Icons.Default.Info,
            keywords = "about version credits"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_privacy_policy",
            title = "Privacy Policy",
            subtitle = "Read our privacy policy and data practices",
            category = "App",
            route = "settings",
            icon = Icons.Default.Policy,
            keywords = "privacy policy legal"
        )
    )
    add(
        SettingsSearchEntry(
            id = "top_permissions",
            title = "Permissions",
            subtitle = "Manage storage and system permissions",
            category = "App",
            route = "settings",
            icon = Icons.Default.Security,
            keywords = "permissions access"
        )
    )
    if (isDeveloperMode) {
        add(
            SettingsSearchEntry(
                id = "top_error_logs",
                title = "Error Logs",
                subtitle = "View application crash and debug logs",
                category = "Developer",
                route = "settings",
                icon = Icons.Default.Code,
                keywords = "logs crash debug"
            )
        )
    }

    // AppearanceSettingsScreen items
    add(
        SettingsSearchEntry(
            id = "appearance_theme_mode",
            title = "Theme Mode",
            subtitle = "System default, Light, or Dark theme",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.Brightness6,
            keywords = "dark light system theme"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_amoled",
            title = "AMOLED Black",
            subtitle = "Pure black background for OLED displays",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.Brightness6,
            keywords = "amoled oled pure black dark"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_dynamic_color",
            title = "Dynamic Color",
            subtitle = "Use Material You wallpaper colors",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.Palette,
            keywords = "material you dynamic wallpaper colors"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_palette",
            title = "Color Palette",
            subtitle = "Choose custom accent color palette",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.Palette,
            keywords = "accent color palette blue green purple"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_liquid_glass",
            title = "Liquid Glass Navigation",
            subtitle = "Frosted glass blur and translucent bottom bar",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.Tune,
            keywords = "liquid glass blur navbar transparent solid"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_thumbnails",
            title = "Show Video Thumbnails",
            subtitle = "Display generated thumbnails in video lists and folders",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.PhotoLibrary,
            keywords = "thumbnails preview list folders"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_thumbnail_strategy",
            title = "Thumbnail Strategy",
            subtitle = "Choose how video thumbnails are generated",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.PhotoLibrary,
            keywords = "thumbnail frame strategy fast accurate"
        )
    )
    add(
        SettingsSearchEntry(
            id = "appearance_clear_cache",
            title = "Clear Thumbnail Cache",
            subtitle = "Delete all cached video thumbnails from storage",
            category = "Appearance",
            route = "appearance",
            icon = Icons.Default.DeleteSweep,
            keywords = "clear cache thumbnails storage"
        )
    )

    // PlayerInterfaceSettingsScreen items
    add(
        SettingsSearchEntry(
            id = "pi_control_layout_editor",
            title = "Control Layout Editor",
            subtitle = "Customize buttons on portrait and landscape player bars",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.Dashboard,
            keywords = "layout editor buttons top bottom controls"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_orientation",
            title = "Screen Orientation",
            subtitle = "Choose default playback orientation",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.ScreenRotation,
            keywords = "orientation landscape portrait auto sensor"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_aspect_ratio",
            title = "Default Aspect Ratio",
            subtitle = "Fit, Stretch, Crop, or 100% Original",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.AspectRatio,
            keywords = "aspect ratio fit stretch crop original"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_fullscreen",
            title = "Fullscreen Mode",
            subtitle = "Manage cutout / notch and system bars",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.Fullscreen,
            keywords = "fullscreen notch cutout soft buttons navigation bar"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_autoplay",
            title = "Auto-Play Next Video",
            subtitle = "Automatically play the next video in queue",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.PlayCircle,
            keywords = "autoplay next video continuous"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_up_next_queue",
            title = "Show Up Next Queue",
            subtitle = "Swipe up from bottom to open playlist queue",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.AutoMirrored.Filled.QueueMusic,
            keywords = "up next queue playlist swipe"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_control_icon_size",
            title = "Control Icon Size",
            subtitle = "Small, Medium, or Large player buttons",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.PhotoSizeSelectLarge,
            keywords = "icon size small medium large buttons"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_seekbar_style",
            title = "Seekbar Style",
            subtitle = "Standard, Thick, Slim, or Wavy seekbar",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.Waves,
            keywords = "seekbar style wavy thick slim standard"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_next_prev",
            title = "Show Next & Previous Buttons",
            subtitle = "Display skip buttons in center controls",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.SkipNext,
            keywords = "next previous skip buttons"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_ambient_mode",
            title = "Ambient Mode",
            subtitle = "Soft glowing ambient background behind letterboxed videos",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.BrightnessAuto,
            keywords = "ambient mode glow frame extend shader"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_remaining_time",
            title = "Show Remaining Time",
            subtitle = "Display remaining time instead of total duration",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.HourglassBottom,
            keywords = "remaining time duration countdown"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_battery_clock",
            title = "Show Battery & Clock Overlay",
            subtitle = "Display battery status and device clock on control bar",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.BatteryChargingFull,
            keywords = "battery clock overlay time"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_stats_overlay",
            title = "Statistics & Diagnostics Overlay",
            subtitle = "Display real-time stream codecs, decoders, bitrate, and playback health",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.Analytics,
            keywords = "stats statistics diagnostics fps codec decoder"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_control_gradients",
            title = "Controls Backdrop Dimming",
            subtitle = "Show top and bottom black fade behind player controls",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.Gradient,
            keywords = "gradient dimming backdrop fade"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_seek_thumbnail",
            title = "Seekbar Thumbnail Preview",
            subtitle = "Show floating frame previews while scrubbing instead of live seeking (local videos)",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.Image,
            keywords = "seekbar thumbnail preview scrubbing deferred"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_save_brightness",
            title = "Save Brightness Level",
            subtitle = "Remember custom brightness across playback sessions",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.LightMode,
            keywords = "save brightness level remember"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_pause_obstructed",
            title = "Pause When Obstructed",
            subtitle = "Pause playback when player loses window focus",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.PauseCircle,
            keywords = "pause obstructed focus window"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_background_play",
            title = "Background Play",
            subtitle = "Continue audio playback when leaving the player",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.PlayCircle,
            keywords = "background play audio service"
        )
    )
    add(
        SettingsSearchEntry(
            id = "pi_keep_awake",
            title = "Keep Screen Awake Always",
            subtitle = "Prevent screen sleep even while paused",
            category = "Player Interface",
            route = "player_interface",
            icon = Icons.Default.ScreenLockRotation,
            keywords = "keep screen awake sleep"
        )
    )

    // GestureSettingsScreen items
    add(
        SettingsSearchEntry(
            id = "gesture_seek",
            title = "Horizontal Swipe Seeking",
            subtitle = "Swipe left/right to seek through video",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.Swipe,
            keywords = "horizontal swipe seek sensitivity"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_volume",
            title = "Vertical Swipe Volume",
            subtitle = "Swipe up/down on right side to adjust volume",
            category = "Gestures",
            route = "gestures",
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            keywords = "volume swipe right side"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_brightness",
            title = "Vertical Swipe Brightness",
            subtitle = "Swipe up/down on left side to adjust brightness",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.Brightness6,
            keywords = "brightness swipe left side"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_double_tap",
            title = "Double Tap Action",
            subtitle = "Configure left/right/center double tap behavior",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.TouchApp,
            keywords = "double tap seek play pause duration"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_long_press",
            title = "Long Press Speed",
            subtitle = "Press and hold to temporarily speed up playback",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.Speed,
            keywords = "long press tap hold speed 2x"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_seek_buttons",
            title = "Show 10s Seek Buttons",
            subtitle = "Display quick rewind/forward buttons in controls overlay",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.FastForward,
            keywords = "10s seek buttons rewind forward"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_multi_finger",
            title = "Multi-Finger Actions",
            subtitle = "Two-finger and three-finger tap actions",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.PanTool,
            keywords = "two finger three finger screenshot"
        )
    )
    add(
        SettingsSearchEntry(
            id = "gesture_subtitle",
            title = "Subtitle Gestures",
            subtitle = "Drag subtitles vertically or swipe to adjust",
            category = "Gestures",
            route = "gestures",
            icon = Icons.Default.Subtitles,
            keywords = "subtitle gesture offset drag"
        )
    )

    // LanguageSettingsScreen items
    add(
        SettingsSearchEntry(
            id = "lang_audio",
            title = "Default Audio Language",
            subtitle = "Automatically select this audio track when available",
            category = "Language",
            route = "language_settings",
            icon = Icons.Default.Language,
            keywords = "default audio language track"
        )
    )
    add(
        SettingsSearchEntry(
            id = "lang_subtitle",
            title = "Default Subtitle Language",
            subtitle = "Select subtitle track or disable if language not available",
            category = "Language",
            route = "language_settings",
            icon = Icons.Default.Subtitles,
            keywords = "default subtitle language track"
        )
    )

    // FolderSettingsScreen, MpvConfigSettingsScreen, PermissionsSettingsScreen
    add(
        SettingsSearchEntry(
            id = "folder_scan_mode",
            title = "Folder Scan & Filter Mode",
            subtitle = "Whitelist or blacklist folders from media scanning",
            category = "Folders",
            route = "folder_settings",
            icon = Icons.Default.Folder,
            keywords = "whitelist blacklist folder scan filter"
        )
    )
    add(
        SettingsSearchEntry(
            id = "mpv_conf_editor",
            title = "mpv.conf Raw Editor",
            subtitle = "Edit custom MPV engine flags and options",
            category = "mpv.conf",
            route = "mpv_config",
            icon = Icons.Default.Settings,
            keywords = "mpv.conf edit flags hwdec vo ao"
        )
    )
    add(
        SettingsSearchEntry(
            id = "perm_storage",
            title = "Storage & System Permissions",
            subtitle = "Manage all files access, PiP, and notifications",
            category = "Permissions",
            route = "permissions_settings",
            icon = Icons.Default.Security,
            keywords = "permissions storage pip notifications"
        )
    )
}
