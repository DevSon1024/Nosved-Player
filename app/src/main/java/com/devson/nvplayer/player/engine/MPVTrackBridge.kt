package com.devson.nvplayer.player.engine

import android.os.SystemClock
import android.util.Log
import com.devson.nvplayer.data.repository.PlaybackSettings
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.data.repository.SubtitleFont
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.TrackInfo
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

internal class MPVTrackBridge(
    private val settingsRepo: PlaybackSettingsRepository,
    private val subtitleTracksFlow: MutableStateFlow<List<TrackInfo>>,
    private val audioTracksFlow: MutableStateFlow<List<TrackInfo>>,
    private val chaptersFlow: MutableStateFlow<List<ChapterInfo>>,
    private val currentSubtitleTextFlow: MutableStateFlow<String>,
    private val onApplyEffectiveAudioDecoder: () -> Unit,
    private val onUpdateActiveAudioDecoderInfo: () -> Unit,
    private val onSoftwareSubActiveChanged: (Boolean) -> Unit
) {
    private val loadedExternalSubPaths = mutableSetOf<String>()
    private var lastTracksUpdateTimeMs = 0L
    private var isSubtitleHiddenByUser = false
    private var isSoftwareSubActive = false

    private val systemFontFiles: Set<String> by lazy {
        try {
            File("/system/fonts").list()?.toSet() ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun resetForNewVideo() {
        loadedExternalSubPaths.clear()
        isSubtitleHiddenByUser = false
    }

    fun getLastTracksUpdateTimeMs(): Long = lastTracksUpdateTimeMs

    fun cycleSubtitle() {
        Log.d(TAG, "Cycling subtitle")
        try {
            MPVLib.setPropertyString("secondary-sid", "no")
            MPVLib.command("cycle", "sid")
            isSubtitleHiddenByUser = false
            updateTracks()
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cycle subtitle", e)
        }
    }

    fun cycleAudio() {
        Log.d(TAG, "Cycling audio")
        try {
            MPVLib.command("cycle", "aid")
            updateTracks()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cycle audio", e)
        }
    }

    fun selectSubtitleTrack(id: Int) {
        Log.d(TAG, "Selecting subtitle track ID: $id")
        try {
            MPVLib.setPropertyString("secondary-sid", "no")
            if (id == -1) {
                isSubtitleHiddenByUser = true
                MPVLib.setPropertyString("sub-visibility", "no")
                currentSubtitleTextFlow.value = ""
            } else {
                isSubtitleHiddenByUser = false
                val currentSid = MPVLib.getPropertyInt("sid") ?: -1
                if (currentSid != id) {
                    MPVLib.setPropertyInt("sid", id)
                }
            }
            updateTracks()
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to select subtitle track: $id", e)
        }
    }

    fun addExternalSubtitle(path: String, select: Boolean) {
        Log.d(TAG, "Adding external subtitle: $path, select: $select")
        try {
            val file = File(path)
            val normalizedPath = file.absolutePath
            val title = file.name.substringBeforeLast('.')
            val existing = subtitleTracksFlow.value.firstOrNull {
                it.isExternal && (it.name.equals(title, ignoreCase = true) ||
                    it.name.substringBeforeLast(" (").equals(title, ignoreCase = true))
            }
            if (loadedExternalSubPaths.contains(normalizedPath) || existing != null) {
                Log.d(TAG, "Skipping duplicate external subtitle: $normalizedPath")
                if (select && existing != null) {
                    selectSubtitleTrack(existing.id)
                }
                return
            }
            loadedExternalSubPaths.add(normalizedPath)
            val flag = if (select) "select" else "auto"
            MPVLib.setPropertyString("secondary-sid", "no")
            MPVLib.command("sub-add", path, flag, title)
            if (select) {
                isSubtitleHiddenByUser = false
                MPVLib.setPropertyString("secondary-sid", "no")
            }
            updateTracks()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add external subtitle: $path", e)
        }
    }

    fun selectAudioTrack(id: Int) {
        Log.d(TAG, "Selecting audio track ID: $id")
        try {
            if (id == -1) {
                MPVLib.setPropertyString("aid", "no")
            } else {
                MPVLib.setPropertyInt("aid", id)
            }
            onApplyEffectiveAudioDecoder()
            updateTracks()
            onUpdateActiveAudioDecoderInfo()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to select audio track: $id", e)
        }
    }

    fun selectChapter(index: Int) {
        Log.d(TAG, "Selecting chapter index: $index")
        try {
            MPVLib.setPropertyInt("chapter", index)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to select chapter: $index", e)
        }
    }

    fun setSubtitleDelay(delayMs: Long) {
        Log.d(TAG, "Setting subtitle delay: $delayMs ms")
        try {
            MPVLib.setPropertyDouble("sub-delay", delayMs / 1000.0)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set subtitle delay: $delayMs", e)
        }
    }

    fun setSubtitleStyle(scale: Float, font: String, bold: Boolean) {
        Log.d(TAG, "Setting subtitle style: scale=$scale, font=$font, bold=$bold")
        try {
            MPVLib.setPropertyDouble("sub-scale", scale.toDouble())
            if (font.isNotEmpty()) {
                MPVLib.setPropertyString("sub-font", font)
            }
            MPVLib.setPropertyString("sub-bold", if (bold) "yes" else "no")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set subtitle style", e)
        }
    }

    fun setSubtitleVerticalOffset(offset: Float) {
        val pos = (100 - (offset * 100).toInt()).coerceIn(0, 120)
        safeSetPropertyInt("sub-pos", pos)
    }

    fun applySubtitleSettings(settings: PlaybackSettings) {
        Log.d(TAG, "Applying subtitle settings to native MPV engine: $settings")
        try {
            safeSetPropertyDouble("sub-scale", settings.subtitleTextSizeScale.toDouble())
            safeSetPropertyDouble("sub-font-size", 55.0)
            safeSetPropertyDouble("sub-delay", settings.subtitleDelayMs / 1000.0)

            val pos = (100 - (settings.subtitleVerticalOffset * 100).toInt()).coerceIn(0, 120)
            safeSetPropertyInt("sub-pos", pos)

            val fontName = resolveSystemFontName(settings.subtitleFont)
            if (fontName.isNotEmpty()) {
                safeSetPropertyString("sub-font", fontName)
            } else {
                safeSetPropertyString("sub-font", "sans-serif")
            }

            safeSetPropertyString("sub-bold", if (settings.isSubtitleBold) "yes" else "no")
            safeSetPropertyString("sub-color", "#FFFFFFFF")

            when (settings.subtitleBgStyle) {
                0 -> {
                    safeSetPropertyString("sub-border-style", "outline-and-shadow")
                    safeSetPropertyString("sub-back-color", "#00000000")
                    safeSetPropertyString("sub-border-color", "#FF000000")
                    safeSetPropertyString("sub-outline-color", "#FF000000")
                    safeSetPropertyDouble("sub-border-size", 2.5)
                    safeSetPropertyDouble("sub-outline-size", 2.5)
                    safeSetPropertyDouble("sub-shadow-offset", 1.0)
                    safeSetPropertyString("sub-shadow-color", "#80000000")
                }
                1 -> {
                    try {
                        MPVLib.command("apply-profile", "sub-box")
                    } catch (_: Exception) {}
                    safeSetPropertyString("sub-border-style", "background-box")
                    safeSetPropertyString("sub-back-color", "#8C000000")
                    safeSetPropertyDouble("sub-shadow-offset", 3.0)
                    safeSetPropertyDouble("sub-border-size", 0.0)
                    safeSetPropertyDouble("sub-outline-size", 0.0)
                    safeSetPropertyString("sub-border-color", "#00000000")
                    safeSetPropertyString("sub-outline-color", "#00000000")
                }
                2 -> {
                    try {
                        MPVLib.command("apply-profile", "sub-box")
                    } catch (_: Exception) {}
                    safeSetPropertyString("sub-border-style", "background-box")
                    safeSetPropertyString("sub-back-color", "#FF000000")
                    safeSetPropertyDouble("sub-shadow-offset", 3.0)
                    safeSetPropertyDouble("sub-border-size", 0.0)
                    safeSetPropertyDouble("sub-outline-size", 0.0)
                    safeSetPropertyString("sub-border-color", "#00000000")
                    safeSetPropertyString("sub-outline-color", "#00000000")
                }
            }

            val forceStyleList = mutableListOf<String>()
            if (fontName.isNotEmpty()) {
                forceStyleList.add("FontName=$fontName")
            }
            forceStyleList.add("Bold=${if (settings.isSubtitleBold) 1 else 0}")
            forceStyleList.add("PrimaryColour=&H00FFFFFF")

            when (settings.subtitleBgStyle) {
                0 -> {
                    forceStyleList.add("BorderStyle=1")
                    forceStyleList.add("Outline=2")
                    forceStyleList.add("Shadow=1")
                    forceStyleList.add("OutlineColour=&H00000000")
                    forceStyleList.add("BackColour=&H80000000")
                }
                1 -> {
                    forceStyleList.add("BorderStyle=3")
                    forceStyleList.add("Outline=3")
                    forceStyleList.add("Shadow=0")
                    forceStyleList.add("OutlineColour=&H73000000")
                    forceStyleList.add("BackColour=&H73000000")
                }
                2 -> {
                    forceStyleList.add("BorderStyle=3")
                    forceStyleList.add("Outline=3")
                    forceStyleList.add("Shadow=0")
                    forceStyleList.add("OutlineColour=&H00000000")
                    forceStyleList.add("BackColour=&H00000000")
                }
            }

            val styleOverrideString = forceStyleList.joinToString(",")
            safeSetPropertyString("sub-ass-force-style", styleOverrideString)
            safeSetPropertyString("sub-ass-style-overrides", styleOverrideString)

            val shouldOverride = settings.forceAssSubtitleOverride ||
                settings.subtitleBgStyle != 0 ||
                settings.subtitleFont != SubtitleFont.DEFAULT ||
                settings.isSubtitleBold

            safeSetPropertyString("sub-ass-override", if (shouldOverride) "force" else "scale")

            try {
                MPVLib.command("sub-reload")
            } catch (e: Exception) {
                Log.d(TAG, "sub-reload not applicable: ${e.message}")
            }
            syncSubtitleVisibility(settings)
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply subtitle settings to MPVLib", e)
        }
    }

    fun seekNextSubtitle() {
        Log.d(TAG, "Seeking to next subtitle")
        try {
            MPVLib.command("sub-seek", "1")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to seek to next subtitle", e)
        }
    }

    fun seekPrevSubtitle() {
        Log.d(TAG, "Seeking to previous subtitle")
        try {
            MPVLib.command("sub-seek", "-1")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to seek to previous subtitle", e)
        }
    }

    fun updateTracks() {
        lastTracksUpdateTimeMs = SystemClock.uptimeMillis()
        try {
            val count = MPVLib.getPropertyInt("track-list/count") ?: 0
            val subs = mutableListOf<TrackInfo>()
            val audios = mutableListOf<TrackInfo>()

            subs.add(TrackInfo(-1, "sub", "None (Disabled)", false, isExternal = false))

            for (i in 0 until count) {
                val type = MPVLib.getPropertyString("track-list/$i/type") ?: ""
                val id = MPVLib.getPropertyInt("track-list/$i/id") ?: -1
                val title = MPVLib.getPropertyString("track-list/$i/title") ?: ""
                val lang = MPVLib.getPropertyString("track-list/$i/lang") ?: ""
                val rawSelected = MPVLib.getPropertyBoolean("track-list/$i/selected") ?: false
                val selected = if (type == "sub" && isSubtitleHiddenByUser) false else rawSelected
                val external = MPVLib.getPropertyBoolean("track-list/$i/external") ?: false
                val codec = MPVLib.getPropertyString("track-list/$i/codec") ?: ""

                val trackName = when {
                    title.isNotEmpty() && lang.isNotEmpty() -> "$title ($lang)"
                    title.isNotEmpty() -> title
                    lang.isNotEmpty() -> lang
                    external -> "External Subtitle #$id"
                    else -> "${type.replaceFirstChar { it.uppercaseChar() }} Track #$id"
                }

                val track = TrackInfo(id, type, trackName, selected, isExternal = external, lang = lang, codec = codec)
                if (type == "sub") {
                    subs.add(track)
                } else if (type == "audio") {
                    audios.add(track)
                }
            }

            val anySubSelected = subs.filter { it.id != -1 }.any { it.selected }
            if ((isSubtitleHiddenByUser || !anySubSelected) && subs.isNotEmpty()) {
                subs[0] = subs[0].copy(selected = true)
                currentSubtitleTextFlow.value = ""
            }

            if (audios.isNotEmpty()) {
                val anyAudioSelected = audios.any { it.selected }
                audios.add(0, TrackInfo(-1, "audio", "Disable Audio", !anyAudioSelected, isExternal = false))
            }

            subtitleTracksFlow.value = subs
            audioTracksFlow.value = audios
            Log.d(TAG, "Tracks updated. Subs: ${subs.size}, Audios: ${audios.size}")
            syncSubtitleVisibility()
            evaluateSubtitleFilterState()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update track list", e)
        }
    }

    fun updateChapters() {
        try {
            val count = MPVLib.getPropertyInt("chapter-list/count") ?: 0
            val list = mutableListOf<ChapterInfo>()
            for (i in 0 until count) {
                val title = MPVLib.getPropertyString("chapter-list/$i/title") ?: "Chapter ${i + 1}"
                val timeSecStr = MPVLib.getPropertyString("chapter-list/$i/time") ?: "0.0"
                val timeSec = timeSecStr.toDoubleOrNull() ?: 0.0
                list.add(ChapterInfo(i, title, (timeSec * 1000).toLong()))
            }
            chaptersFlow.value = list
            Log.d(TAG, "Chapters updated: ${list.size}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update chapters", e)
        }
    }

    fun applyDefaultLanguagePreferences() {
        try {
            val audioLangPref = settingsRepo.defaultAudioLangFlow.value.trim().lowercase()
            val subLangPref = settingsRepo.defaultSubtitleLangFlow.value.trim().lowercase()
            var tracksChanged = false

            if (audioLangPref.isNotEmpty()) {
                val audios = audioTracksFlow.value.filter { it.id != -1 }
                val match = audios.firstOrNull { track ->
                    langMatches(track.lang, audioLangPref)
                }
                if (match != null && !match.selected) {
                    Log.d(TAG, "Auto-selecting audio track: ${match.name} (lang=${match.lang}) for pref=$audioLangPref")
                    MPVLib.setPropertyInt("aid", match.id)
                    onApplyEffectiveAudioDecoder()
                    tracksChanged = true
                }
            }

            if (subLangPref.isNotEmpty()) {
                val subs = subtitleTracksFlow.value.filter { it.id != -1 }
                val match = subs.firstOrNull { track ->
                    langMatches(track.lang, subLangPref)
                }
                if (match != null && !match.selected) {
                    Log.d(TAG, "Auto-selecting subtitle track: ${match.name} (lang=${match.lang}) for pref=$subLangPref")
                    isSubtitleHiddenByUser = false
                    MPVLib.setPropertyString("secondary-sid", "no")
                    MPVLib.setPropertyInt("sid", match.id)
                    tracksChanged = true
                }
            }
            if (tracksChanged) {
                updateTracks()
                onUpdateActiveAudioDecoderInfo()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply default language preferences", e)
        }
    }

    private fun syncSubtitleVisibility(settings: PlaybackSettings = settingsRepo.playbackSettingsFlow.value) {
        safeSetPropertyString("secondary-sid", "no")
        val currentSubTrack = subtitleTracksFlow.value.firstOrNull { it.selected && it.id != -1 }
        val currentSid = try { MPVLib.getPropertyString("sid") } catch (_: Exception) { null }
        val hasActiveSid = !isSubtitleHiddenByUser &&
            currentSubTrack != null &&
            !currentSid.isNullOrEmpty() &&
            currentSid != "no"

        if (!hasActiveSid) {
            safeSetPropertyString("sub-visibility", "no")
            return
        }

        val useHybrid = shouldUseHybridSubtitleRenderer(settings, currentSubTrack)
        safeSetPropertyString("sub-visibility", if (useHybrid) "no" else "yes")
    }

    private fun evaluateSubtitleFilterState() {
        val settings = settingsRepo.playbackSettingsFlow.value
        val currentSubTrack = subtitleTracksFlow.value.firstOrNull { it.selected && it.id != -1 }
        val isSubActive = currentSubTrack != null
        val codec = currentSubTrack?.codec?.lowercase() ?: ""
        val isAssOrSoftware = isSubActive && (
            codec.contains("ass") ||
                codec.contains("ssa") ||
                codec.contains("pgs") ||
                codec.contains("dvb") ||
                settings.forceAssSubtitleOverride ||
                settings.subtitleBgStyle != 0 ||
                settings.subtitleFont != SubtitleFont.DEFAULT ||
                settings.isSubtitleBold
            )
        if (isSoftwareSubActive != isAssOrSoftware) {
            isSoftwareSubActive = isAssOrSoftware
            onSoftwareSubActiveChanged(isAssOrSoftware)
        }
    }

    private fun langMatches(trackLang: String, pref: String): Boolean {
        if (trackLang.isBlank() || pref.isBlank()) return false
        val t = trackLang.trim().lowercase()
        val p = pref.trim().lowercase()
        return t == p || t.startsWith("$p-") || p.startsWith("$t-") ||
            t.take(2) == p.take(2)
    }

    private fun resolveSystemFontName(font: SubtitleFont): String {
        return when (font) {
            SubtitleFont.DEFAULT -> ""
            SubtitleFont.SANS_SERIF -> {
                when {
                    systemFontFiles.contains("Roboto-Regular.ttf") -> "Roboto"
                    else -> "sans-serif"
                }
            }
            SubtitleFont.SERIF -> {
                when {
                    systemFontFiles.contains("NotoSerif-Regular.ttf") -> "Noto Serif"
                    systemFontFiles.contains("DroidSerif-Regular.ttf") -> "Droid Serif"
                    else -> "serif"
                }
            }
            SubtitleFont.MONOSPACE -> {
                when {
                    systemFontFiles.contains("DroidSansMono.ttf") -> "Droid Sans Mono"
                    systemFontFiles.contains("CutiveMono.ttf") -> "Cutive Mono"
                    else -> "monospace"
                }
            }
        }
    }

    private fun safeSetPropertyString(property: String, value: String) {
        try {
            MPVLib.setPropertyString(property, value)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set MPV property string $property = $value: ${e.message}")
        }
    }

    private fun safeSetPropertyDouble(property: String, value: Double) {
        try {
            MPVLib.setPropertyDouble(property, value)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set MPV property double $property = $value: ${e.message}")
        }
    }

    private fun safeSetPropertyInt(property: String, value: Int) {
        try {
            MPVLib.setPropertyInt(property, value)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to set MPV property int $property = $value: ${e.message}")
        }
    }

    internal companion object {
        const val TAG = "MPVTrackBridge"

        fun isPlainTextSubtitleTrack(track: TrackInfo): Boolean {
            val codec = track.codec.lowercase()
            if (codec.contains("ass") ||
                codec.contains("ssa") ||
                codec.contains("pgs") ||
                codec.contains("vobsub") ||
                codec.contains("dvd") ||
                codec.contains("dvb") ||
                codec.contains("xsub")
            ) {
                return false
            }
            if (codec.contains("subrip") ||
                codec.contains("srt") ||
                codec.contains("webvtt") ||
                codec.contains("vtt") ||
                codec.contains("mov_text") ||
                codec.contains("utf8") ||
                codec.contains("text") ||
                codec.contains("subviewer") ||
                codec.contains("microdvd") ||
                codec.contains("jacosub") ||
                codec.contains("sami") ||
                codec.contains("realtext") ||
                codec.contains("mpl2") ||
                codec.contains("pjs") ||
                codec.contains("vplayer")
            ) {
                return true
            }
            if (track.isExternal) {
                val lowerName = track.name.lowercase()
                return !lowerName.endsWith(".ass") &&
                    !lowerName.endsWith(".ssa") &&
                    !lowerName.contains("(.ass)") &&
                    !lowerName.contains("(.ssa)")
            }
            return false
        }

        fun shouldUseHybridSubtitleRenderer(settings: PlaybackSettings, currentSubTrack: TrackInfo?): Boolean {
            if (currentSubTrack == null || currentSubTrack.id == -1 || !currentSubTrack.selected) return false
            if (!isPlainTextSubtitleTrack(currentSubTrack)) return false
            return settings.subtitleBgStyle != 0 && (
                settings.subtitleBgCornerRadiusDp > 0f ||
                    settings.subtitleBgHorizontalPaddingDp > 0f ||
                    settings.subtitleBgVerticalPaddingDp > 0f
                )
        }
    }
}
