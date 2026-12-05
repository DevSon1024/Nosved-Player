package com.devson.nvplayer.player.engine

import android.content.Context
import android.util.Log
import com.devson.nvplayer.util.DeviceCapabilityHelper
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.Utils
import java.io.File
import java.io.FileOutputStream

internal class MPVConfigBridge(
    private val context: Context
) {
    companion object {
        private const val TAG = "MPVConfigBridge"

        @Volatile
        private var assetsCopied = false
    }

    var baseProbeInfo: String = "auto"
        private set
    var baseAnalyzeDuration: String = "0"
        private set
    var baseProbeSize: String = "0"
        private set
    var showPerformanceOverlayFromConf: Boolean = false
        private set

    fun applyInitialOptions() {
        // Configure MPV config directory
        MPVLib.setOptionString("config-dir", context.filesDir.path)
        MPVLib.setOptionString("config", "yes")

        // Configure standard MPV playback options for modern android
        MPVLib.setOptionString("vo", "gpu")
        MPVLib.setOptionString("gpu-context", "android")
        MPVLib.setOptionString("force-window", "yes")

        val isLowRam = DeviceCapabilityHelper.isLowRamDevice(context)
        Log.d(TAG, "Device capability detected: isLowRam=$isLowRam")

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
        copyRequiredAssets()

        val cacertFile = File(context.filesDir, "cacert.pem")
        // Configure TLS options
        MPVLib.setOptionString("tls-verify", "yes")
        MPVLib.setOptionString("tls-ca-file", cacertFile.absolutePath)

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
                                Log.d(TAG, "Applying custom mpv option from mpv.conf: $key = $value")
                                try {
                                    MPVLib.setOptionString(key, value)
                                } catch (e: Exception) {
                                    Log.e(TAG, "Failed to set custom option $key = $value", e)
                                }
                            }
                        } else {
                            val key = trimmed
                            if (key == "stats-ring") {
                                showPerformanceOverlayFromConf = true
                            }
                            Log.d(TAG, "Applying custom mpv flag option from mpv.conf: $key")
                            try {
                                MPVLib.setOptionString(key, "yes")
                            } catch (_: Exception) {
                                try {
                                    MPVLib.setOptionString(key, "")
                                } catch (ex: Exception) {
                                    Log.e(TAG, "Failed to set custom flag option $key", ex)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error reading or applying mpv.conf", e)
            }
        }
    }

    fun reloadMpvConfig() {
        val mpvConfFile = File(context.filesDir, "mpv.conf")
        if (!mpvConfFile.exists()) return
        Log.d(TAG, "Reloading mpv.conf options")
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
            Log.e(TAG, "Error reloading mpv.conf", e)
        }
    }

    fun togglePerformanceOverlayFromConf() {
        if (showPerformanceOverlayFromConf) {
            try {
                MPVLib.command("script-binding", "stats/display-stats")
                Log.d(TAG, "Performance overlay displayed via script-binding")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to toggle performance overlay", e)
            }
        }
    }

    private fun copyRequiredAssets() {
        val mpvFontsDir = File(context.filesDir, "mpv_fonts").apply { mkdirs() }
        val subfontFile = File(context.filesDir, "subfont.ttf")
        val cacertFile = File(context.filesDir, "cacert.pem")
        if (!assetsCopied || !subfontFile.exists() || subfontFile.length() == 0L ||
            !cacertFile.exists() || cacertFile.length() == 0L
        ) {
            try {
                Utils.copyAssets(context)
            } catch (e: Exception) {
                Log.e(TAG, "Utils.copyAssets failed, falling back to manual copy", e)
            }

            listOf(subfontFile to "subfont.ttf", cacertFile to "cacert.pem").forEach { (destFile, fileName) ->
                if (!destFile.exists() || destFile.length() == 0L) {
                    try {
                        context.assets.open(fileName).use { input ->
                            FileOutputStream(destFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        Log.d(TAG, "Copied asset $fileName to ${destFile.absolutePath}")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to copy asset: $fileName", e)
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
}
