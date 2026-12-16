package com.devson.nvplayer.player.engine

import android.net.Uri
import com.devson.nvplayer.player.model.AspectMode
import com.devson.nvplayer.player.model.AudioDecoderMode
import com.devson.nvplayer.player.model.StereoMode
import com.devson.nvplayer.player.model.ChapterInfo
import com.devson.nvplayer.player.model.DecoderMode
import com.devson.nvplayer.player.model.HdrType
import com.devson.nvplayer.player.model.TrackInfo
import kotlinx.coroutines.flow.StateFlow

data class SeekbarState(
    val mediaId: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isMediaLoaded: Boolean = false
) {
    val progress: Float
        get() = if (!isMediaLoaded || durationMs <= 0L) {
            0f
        } else {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        }
}

interface PlayerEngine {
    val isPlaying: StateFlow<Boolean>
    val currentPosition: StateFlow<Long> // in milliseconds
    val duration: StateFlow<Long> // in milliseconds
    val seekbarState: StateFlow<SeekbarState>
        get() = kotlinx.coroutines.flow.MutableStateFlow(SeekbarState())
    val playbackState: StateFlow<PlayerState>
    val videoWidth: StateFlow<Long>
    val videoHeight: StateFlow<Long>
    val videoRotation: StateFlow<Long>
    val currentSubtitleText: StateFlow<String>
    val subtitleTracks: StateFlow<List<TrackInfo>>
    val audioTracks: StateFlow<List<TrackInfo>>
    val chapters: StateFlow<List<ChapterInfo>>
    val hwdecCurrent: StateFlow<String>
    val audioDecoderMode: StateFlow<AudioDecoderMode>
    val activeAudioDecoder: StateFlow<String>
    val audioDecoderError: StateFlow<String?>
    val networkSpeedBytesPerSec: StateFlow<Long>
    val bufferDurationSeconds: StateFlow<Double>
    val bufferedPosition: StateFlow<Long>
    val mediaTitle: StateFlow<String>
    val hdrType: StateFlow<HdrType>
    val frameDropCount: StateFlow<Long>
    val decoderFrameDropCount: StateFlow<Long>
    val isFirstFrameRendered: StateFlow<Boolean>
        get() = kotlinx.coroutines.flow.MutableStateFlow(true)

    fun loadVideo(uri: Uri, isAviHint: Boolean? = null)
    fun prepareMediaSession(mediaId: String) { resetMediaState() }
    fun resetMediaState() {}
    fun play()
    fun pause()
    fun togglePlayback()
    fun seekTo(position: Long, precise: Boolean = true) // position in milliseconds
    fun setScrubbing(isScrubbing: Boolean) {}
    fun setPlaybackSpeed(speed: Float)
    fun cycleSubtitle()
    fun cycleAudio()
    fun selectSubtitleTrack(id: Int)
    fun selectAudioTrack(id: Int)
    fun selectChapter(index: Int)
    fun setSubtitleDelay(delayMs: Long)
    fun setSubtitleStyle(scale: Float, font: String, bold: Boolean)
    fun applySubtitleSettings(settings: com.devson.nvplayer.data.repository.PlaybackSettings)
    fun setSubtitleVerticalOffset(offset: Float)
    fun seekNextSubtitle()
    fun seekPrevSubtitle()
    fun addExternalSubtitle(path: String, select: Boolean = true)
    fun setAudioBoost(boost: Boolean)
    fun setMpvVolume(volume: Double)
    fun setAudioDecoder(mode: AudioDecoderMode) {}
    fun setUseSwAudioDecoder(enabled: Boolean) {}
    fun setAudioDelay(delayMs: Long) {}
    fun setAvSyncEnabled(enabled: Boolean) {}
    fun setStereoMode(mode: StereoMode, videoRotation: Long = 0L) {}
    fun setDecoder(mode: DecoderMode)
    fun setAspectMode(mode: AspectMode)
    fun setVideoTrackEnabled(enabled: Boolean)
    fun stepFrameForward()
    fun stepFrameBackward()
    fun setMute(isMuted: Boolean)
    fun isMuted(): Boolean
    fun getEstimatedFrameCount(): Long
    fun getEstimatedFrameNumber(): Long
    fun seekToFrame(targetFrame: Long)
    fun takeScreenshot(outputFile: java.io.File): Boolean = false
    fun setAmbientMode(
        isEnabled: Boolean,
        style: com.devson.nvplayer.data.repository.AmbientBlurStyle = com.devson.nvplayer.data.repository.AmbientBlurStyle.GLOW
    )
    fun setAmbientSuppression(isSuppressed: Boolean) {}
    fun setSmartEnhance(saturation: Int, contrast: Int, brightness: Int, gamma: Int, hue: Int) {}
    fun trimMemory(level: Int) {}
    fun release()
}