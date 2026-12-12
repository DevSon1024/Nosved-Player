package com.devson.nvplayer.player.delegate

import android.app.Application
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import com.devson.nvplayer.data.database.AppDatabase
import com.devson.nvplayer.data.repository.PlaybackSettingsRepository
import com.devson.nvplayer.domain.model.Video
import com.devson.nvplayer.player.engine.MPVTrackBridge
import com.devson.nvplayer.player.engine.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

class SubtitleController(
    private val application: Application,
    private val scope: CoroutineScope,
    private val playerEngine: PlayerEngine,
    private val settingsRepo: PlaybackSettingsRepository,
    private val isVideoLoaded: () -> Boolean,
    private val currentUri: () -> Uri?,
    private val queueList: () -> List<Video>
) {
    private var isExternalSubtitleLoaded = false
    private val loadedExternalSubKeys = Collections.synchronizedSet(mutableSetOf<String>())

    val currentSubtitleText: StateFlow<String> = playerEngine.currentSubtitleText

    val isHybridSubtitleActive: StateFlow<Boolean> = combine(
        playerEngine.subtitleTracks,
        settingsRepo.playbackSettingsFlow
    ) { tracks, settings ->
        val currentSubTrack = tracks.firstOrNull { it.selected && it.id != -1 }
        MPVTrackBridge.shouldUseHybridSubtitleRenderer(settings, currentSubTrack)
    }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        // Observe subtitle settings changes and apply immediately to native MPV engine
        scope.launch {
            settingsRepo.playbackSettingsFlow
                .map {
                    listOf<Any>(
                        it.subtitleTextSizeScale,
                        it.subtitleDelayMs,
                        it.subtitleVerticalOffset,
                        it.subtitleFont,
                        it.isSubtitleBold,
                        it.forceAssSubtitleOverride,
                        it.subtitleBgStyle,
                        it.subtitleBgCornerRadiusDp,
                        it.subtitleBgHorizontalPaddingDp,
                        it.subtitleBgVerticalPaddingDp
                    )
                }
                .distinctUntilChanged()
                .collect {
                    if (isVideoLoaded()) {
                        playerEngine.applySubtitleSettings(settingsRepo.playbackSettingsFlow.value)
                    }
                }
        }
    }

    fun resetForNewVideo() {
        isExternalSubtitleLoaded = false
        loadedExternalSubKeys.clear()
    }

    fun autoDetectAndLoadSubtitlesIfNeeded() {
        if (!isExternalSubtitleLoaded) {
            autoDetectAndLoadSubtitles()
        }
    }

    fun cycleSubtitle() {
        playerEngine.cycleSubtitle()
    }

    fun selectSubtitleTrack(id: Int) {
        playerEngine.selectSubtitleTrack(id)
    }

    fun setSubtitleDelay(delayMs: Long) {
        playerEngine.setSubtitleDelay(delayMs)
    }

    fun setSubtitleVerticalOffsetLive(offset: Float) {
        playerEngine.setSubtitleVerticalOffset(offset)
    }

    fun setSubtitleStyle(scale: Float, font: String, bold: Boolean) {
        playerEngine.setSubtitleStyle(scale, font, bold)
    }

    fun seekNextSubtitle() {
        playerEngine.seekNextSubtitle()
    }

    fun seekPrevSubtitle() {
        playerEngine.seekPrevSubtitle()
    }

    fun importSubtitle(uri: Uri, select: Boolean = true) {
        val targetVideoUri = currentUri()?.toString()
        val subUriStr = uri.toString()
        if (loadedExternalSubKeys.contains(subUriStr)) {
            if (select) {
                val hintName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                val existing = playerEngine.subtitleTracks.value.firstOrNull {
                    it.isExternal && (hintName == null || it.name.contains(hintName, ignoreCase = true))
                }
                if (existing != null) {
                    selectSubtitleTrack(existing.id)
                } else {
                    Toast.makeText(application, "Subtitle already imported", Toast.LENGTH_SHORT).show()
                }
            }
            return
        }

        scope.launch(Dispatchers.IO) {
            try {
                var subtitlePath: String? = null
                var fileName = "External Subtitle"

                if (uri.scheme == "file" || uri.scheme == null) {
                    val filePath = uri.path ?: uri.toString()
                    val file = File(filePath)
                    if (file.exists() && file.canRead()) {
                        subtitlePath = file.absolutePath
                        fileName = file.name
                    }
                } else if (uri.scheme == "content") {
                    // Try to resolve direct filesystem path if available
                    try {
                        val projection = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DISPLAY_NAME)
                        application.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                                if (nameIdx != -1) {
                                    val name = cursor.getString(nameIdx)
                                    if (!name.isNullOrBlank()) fileName = name
                                }
                                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                                if (dataIdx != -1) {
                                    val dataPath = cursor.getString(dataIdx)
                                    if (!dataPath.isNullOrBlank()) {
                                        val f = File(dataPath)
                                        if (f.exists() && f.canRead()) {
                                            subtitlePath = f.absolutePath
                                        }
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}

                    // If direct path is not readable (e.g. Scoped Storage / SAF), copy to app cache
                    if (subtitlePath == null) {
                        if (fileName == "External Subtitle") {
                            val displayName = uri.lastPathSegment?.substringAfterLast('/')
                            if (!displayName.isNullOrBlank()) fileName = displayName
                        }
                        val cacheDir = File(application.cacheDir, "imported_subtitles")
                        cacheDir.mkdirs()
                        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        val cachedFile = File(cacheDir, "${subUriStr.hashCode().toUInt()}_$safeName")
                        if (!cachedFile.exists() || cachedFile.length() == 0L) {
                            application.contentResolver.openInputStream(uri)?.use { input ->
                                cachedFile.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }
                        }
                        if (cachedFile.exists() && cachedFile.length() > 0) {
                            subtitlePath = cachedFile.absolutePath
                        }
                    }
                }

                val finalPath = subtitlePath
                if (finalPath == null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(application, "Subtitle file is not readable", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }

                // Abort if the user switched to another video while resolving
                val currentUriNow = currentUri()?.toString()
                if (targetVideoUri != null && currentUriNow != targetVideoUri) {
                    return@launch
                }

                val baseTitleKey = fileName.substringBeforeLast('.').lowercase()
                val alreadyLoaded = loadedExternalSubKeys.contains(finalPath) ||
                    loadedExternalSubKeys.contains(baseTitleKey) ||
                    playerEngine.subtitleTracks.value.any {
                        it.isExternal && (it.name.equals(baseTitleKey, ignoreCase = true) ||
                            it.name.substringBeforeLast(" (").equals(baseTitleKey, ignoreCase = true))
                    }
                if (alreadyLoaded) {
                    loadedExternalSubKeys.add(subUriStr)
                    loadedExternalSubKeys.add(finalPath)
                    loadedExternalSubKeys.add(baseTitleKey)
                    if (select) {
                        withContext(Dispatchers.Main) {
                            val existing = playerEngine.subtitleTracks.value.firstOrNull {
                                it.isExternal && (it.name.equals(baseTitleKey, ignoreCase = true) ||
                                    it.name.substringBeforeLast(" (").equals(baseTitleKey, ignoreCase = true))
                            }
                            if (existing != null) {
                                selectSubtitleTrack(existing.id)
                            } else {
                                Toast.makeText(application, "Subtitle already imported", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    return@launch
                }

                loadedExternalSubKeys.add(subUriStr)
                loadedExternalSubKeys.add(finalPath)
                loadedExternalSubKeys.add(baseTitleKey)

                // Save to database scoped strictly to this video URI
                if (targetVideoUri != null) {
                    val dao = AppDatabase.getDatabase(application).videoMetadataDao()
                    dao.saveExternalSubtitle(targetVideoUri, subUriStr)
                }

                withContext(Dispatchers.Main) {
                    if (currentUri()?.toString() == targetVideoUri) {
                        playerEngine.addExternalSubtitle(finalPath, select)
                        if (select) {
                            Toast.makeText(application, "Subtitle imported: $fileName", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error importing subtitle", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(application, "Failed to import subtitle: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun autoDetectAndLoadSubtitles() {
        val uri = currentUri() ?: return
        val targetUriStr = uri.toString()
        isExternalSubtitleLoaded = true
        scope.launch(Dispatchers.IO) {
            try {
                // 1. Load saved external subtitle from database for THIS video only
                val dao = AppDatabase.getDatabase(application).videoMetadataDao()
                val metadata = dao.getMetadataByUri(targetUriStr)
                val savedSubUriStr = metadata?.externalSubtitleUri
                if (!savedSubUriStr.isNullOrBlank()) {
                    Log.d(TAG, "Auto-loading saved subtitle for $targetUriStr: $savedSubUriStr")
                    withContext(Dispatchers.Main) {
                        if (currentUri()?.toString() == targetUriStr) {
                            importSubtitle(Uri.parse(savedSubUriStr), select = false)
                        }
                    }
                }

                // 2. Discover adjacent subtitle files strictly matching this video's filename
                val videoPath = resolveVideoFilePath(uri)
                if (!videoPath.isNullOrBlank()) {
                    val videoFile = File(videoPath)
                    val parentDir = videoFile.parentFile
                    if (parentDir != null && parentDir.exists() && parentDir.isDirectory) {
                        val videoBaseName = videoFile.nameWithoutExtension.lowercase()
                        val supportedExts = setOf("srt", "vtt", "ass", "ssa", "sub", "ttml", "sbv", "pgs", "smi")

                        val candidateFiles = mutableListOf<File>()

                        // Scan parent directory
                        parentDir.listFiles()?.forEach { file ->
                            if (file.isFile && file.extension.lowercase() in supportedExts) {
                                candidateFiles.add(file)
                            }
                        }

                        // Scan common subtitle subdirectories (subs, subtitles)
                        val subFolders = listOf("subs", "Subs", "subtitles", "Subtitles", "SUBTITLES")
                        for (folderName in subFolders) {
                            val subDir = File(parentDir, folderName)
                            if (subDir.exists() && subDir.isDirectory) {
                                subDir.listFiles()?.forEach { file ->
                                    if (file.isFile && file.extension.lowercase() in supportedExts) {
                                        candidateFiles.add(file)
                                    }
                                }
                            }
                        }

                        // Filter strictly to subtitles matching this video's base name
                        val matchingSubtitles = candidateFiles.filter { file ->
                            val subName = file.nameWithoutExtension.lowercase()
                            subName == videoBaseName ||
                                (videoBaseName.length >= 3 && (subName.startsWith(videoBaseName) || subName.contains(videoBaseName)))
                        }.sortedWith(
                            compareBy<File> {
                                if (it.nameWithoutExtension.equals(videoFile.nameWithoutExtension, ignoreCase = true)) 0 else 1
                            }.thenBy { it.name.lowercase() }
                        )

                        for (subFile in matchingSubtitles) {
                            if (currentUri()?.toString() != targetUriStr) break
                            val absPath = subFile.absolutePath
                            val baseKey = subFile.nameWithoutExtension.lowercase()
                            if (subFile.canRead() &&
                                !loadedExternalSubKeys.contains(absPath) &&
                                !loadedExternalSubKeys.contains(baseKey)
                            ) {
                                loadedExternalSubKeys.add(absPath)
                                loadedExternalSubKeys.add(baseKey)
                                Log.d(TAG, "Auto-discovered adjacent subtitle: $absPath")
                                withContext(Dispatchers.Main) {
                                    if (currentUri()?.toString() == targetUriStr) {
                                        playerEngine.addExternalSubtitle(absPath, select = false)
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in auto-detecting subtitles", e)
            }
        }
    }

    private fun resolveVideoFilePath(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.path
        }
        if (uri.scheme == null) {
            return uri.toString()
        }
        if (uri.scheme == "content") {
            // 1. Try querying MediaStore DATA column
            try {
                val projection = arrayOf(MediaStore.Video.Media.DATA)
                application.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                        if (idx != -1) {
                            val path = cursor.getString(idx)
                            if (!path.isNullOrBlank() && File(path).exists()) {
                                return path
                            }
                        }
                    }
                }
            } catch (_: Exception) {}

            // 2. Check if the URI path itself contains an absolute /storage/ path
            val uriPath = uri.path
            if (uriPath != null) {
                val storageIdx = uriPath.indexOf("/storage/")
                if (storageIdx != -1) {
                    val candidate = uriPath.substring(storageIdx)
                    if (File(candidate).exists()) {
                        return candidate
                    }
                }
            }

            // 3. Fallback to matching with the currently prepared queue item's path
            val currentQueue = queueList()
            val match = currentQueue.firstOrNull { it.uri == uri.toString() }
            if (match != null && match.path.isNotBlank() && File(match.path).exists()) {
                return match.path
            }
        }
        return null
    }

    fun clear() {
        isExternalSubtitleLoaded = false
        loadedExternalSubKeys.clear()
    }

    private companion object {
        const val TAG = "SubtitleController"
    }
}
