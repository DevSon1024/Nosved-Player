package com.devson.nvplayer.player.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.devson.nvplayer.data.repository.AmbientBlurStyle
import com.devson.nvplayer.player.ambient.AmbientFrameExtendShaderSpec
import com.devson.nvplayer.player.ambient.AmbientGlowShaderSpec
import com.devson.nvplayer.player.ambient.AmbientRenderContext
import com.devson.nvplayer.player.ambient.AmbientShaderBuilder
import com.devson.nvplayer.player.ambient.AmbientShaderSpec
import com.devson.nvplayer.player.ambient.AmbientSharedShaderConfig
import com.devson.nvplayer.player.ambient.AmbientVisualMode
import `is`.xyz.mpv.MPVLib
import java.io.File

internal class MPVShaderBridge(
    private val context: Context,
    private val videoWidthProvider: () -> Long,
    private val videoHeightProvider: () -> Long,
    private val videoRotationProvider: () -> Long,
    private val onFilterStateChanged: (isSmartEnhanceActive: Boolean, isAmbientShaderActive: Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ambientStretchRunnable = Runnable { updateAmbientStretch() }

    private var ambientShaderFile: File? = null
    private var ambientShaderSeq = 0
    private var lastCompiledShaderCode: String? = null
    private var isAmbientEnabledInternal = false
    private var isAmbientSuppressed = false
    private var ambientStyleInternal = AmbientBlurStyle.GLOW

    private var lastOsdWidth: Long = 0L
    private var lastOsdHeight: Long = 0L
    private var lastScaleX: Double = 1.0
    private var lastScaleY: Double = 1.0
    private var lastAmbientStyleInternal: AmbientBlurStyle? = null

    var isSmartEnhanceActive: Boolean = false
        private set
    var isAmbientShaderActive: Boolean = false
        private set

    fun setSmartEnhance(saturation: Int, contrast: Int, brightness: Int, gamma: Int, hue: Int) {
        val isNonNeutral = saturation != 0 || contrast != 0 || brightness != 0 || gamma != 0 || hue != 0
        isSmartEnhanceActive = isNonNeutral
        onFilterStateChanged(isSmartEnhanceActive, isAmbientShaderActive)
        try {
            MPVLib.setPropertyInt("saturation", saturation)
            MPVLib.setPropertyInt("contrast", contrast)
            MPVLib.setPropertyInt("brightness", brightness)
            MPVLib.setPropertyInt("gamma", gamma)
            MPVLib.setPropertyInt("hue", hue)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set smart enhance properties", e)
        }
    }

    fun setAmbientMode(isEnabled: Boolean, style: AmbientBlurStyle) {
        isAmbientEnabledInternal = isEnabled
        ambientStyleInternal = style
        applyEffectiveAmbientMode()
    }

    fun setAmbientSuppression(isSuppressed: Boolean) {
        if (isAmbientSuppressed != isSuppressed) {
            isAmbientSuppressed = isSuppressed
            applyEffectiveAmbientMode()
        }
    }

    fun onVideoSizeChanged() {
        if (isAmbientEnabledInternal && !isAmbientSuppressed) {
            updateAmbientStretch()
        }
    }

    fun onOsdWidthChanged(value: Long) {
        if (lastOsdWidth != value) {
            lastOsdWidth = value
            scheduleDebouncedAmbientStretch()
        }
    }

    fun onOsdHeightChanged(value: Long) {
        if (lastOsdHeight != value) {
            lastOsdHeight = value
            scheduleDebouncedAmbientStretch()
        }
    }

    private fun applyEffectiveAmbientMode() {
        val effectiveEnabled = isAmbientEnabledInternal && !isAmbientSuppressed
        isAmbientShaderActive = effectiveEnabled
        onFilterStateChanged(isSmartEnhanceActive, isAmbientShaderActive)
        if (!effectiveEnabled) {
            clearAmbientShader()
        } else {
            updateAmbientStretch()
        }
    }

    fun updateAmbientStretch() {
        if (!isAmbientEnabledInternal || isAmbientSuppressed) {
            clearAmbientShader()
            return
        }

        try {
            var osdW = try { MPVLib.getPropertyInt("osd-width") ?: 0 } catch (_: Exception) { 0 }
            var osdH = try { MPVLib.getPropertyInt("osd-height") ?: 0 } catch (_: Exception) { 0 }
            var vidW = videoWidthProvider().toDouble()
            var vidH = videoHeightProvider().toDouble()

            // Fallback to display metrics if OSD dimensions are not yet reported by MPVLib
            if (osdW <= 0 || osdH <= 0) {
                val metrics = context.resources.displayMetrics
                osdW = metrics.widthPixels.coerceAtLeast(1)
                osdH = metrics.heightPixels.coerceAtLeast(1)
            }

            // Do not compute scale distortion if video or viewport dimensions are uninitialized
            if (osdW <= 0 || osdH <= 0 || vidW <= 0.0 || vidH <= 0.0) {
                return
            }

            val rot = videoRotationProvider()
            if (rot == 90L || rot == 270L) {
                val tmp = vidW
                vidW = vidH
                vidH = tmp
            }

            val screenAr = osdW.toDouble() / osdH.toDouble()
            val vidAr = vidW / vidH

            val scaleX = if (screenAr > vidAr) screenAr / vidAr else 1.0
            val scaleY = if (vidAr > screenAr) vidAr / screenAr else 1.0

            if (lastScaleX == scaleX && lastScaleY == scaleY &&
                lastAmbientStyleInternal == ambientStyleInternal &&
                ambientShaderFile?.exists() == true
            ) {
                return
            }
            lastScaleX = scaleX
            lastScaleY = scaleY
            lastAmbientStyleInternal = ambientStyleInternal

            MPVLib.setPropertyDouble("video-scale-x", scaleX)
            MPVLib.setPropertyDouble("video-scale-y", scaleY)

            val renderContext = AmbientRenderContext(scaleX = scaleX, scaleY = scaleY)
            val sharedConfig = AmbientSharedShaderConfig(
                bezelDepth = 0f,
                vignetteStrength = 0.55f,
                opacity = 1.0f
            )

            val spec: AmbientShaderSpec = when (ambientStyleInternal.visualMode) {
                AmbientVisualMode.GLOW -> AmbientGlowShaderSpec(
                    context = renderContext,
                    shared = sharedConfig,
                    blurSamples = 18,
                    maxRadius = 0.28f,
                    glowIntensity = 1.45f,
                    satBoost = 1.25f,
                    warmth = 0.0f,
                    fadeCurve = 1.7f
                )
                AmbientVisualMode.FRAME_EXTEND -> AmbientFrameExtendShaderSpec(
                    context = renderContext,
                    shared = sharedConfig,
                    sampleBudget = 24,
                    extendStrength = 0.70f,
                    detailProtection = 0.72f,
                    glowMix = 0.12f,
                    ditherNoise = 0.020f
                )
            }

            val shaderCode = AmbientShaderBuilder.build(spec)
            if (shaderCode == lastCompiledShaderCode && ambientShaderFile?.exists() == true) {
                return
            }
            lastCompiledShaderCode = shaderCode

            val newFile = File(context.cacheDir, "ambient_${++ambientShaderSeq}.glsl")
            newFile.writeText(shaderCode)
            ambientShaderFile?.delete()
            ambientShaderFile = newFile

            MPVLib.setOptionString("glsl-shaders", newFile.absolutePath)
            MPVLib.setPropertyString("glsl-shaders", newFile.absolutePath)
            Log.d(TAG, "Applied True Ambient Mode shader (${ambientStyleInternal.displayName}) successfully (scaleX=$scaleX, scaleY=$scaleY)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update ambient stretch", e)
        }
    }

    private fun scheduleDebouncedAmbientStretch() {
        if (!isAmbientEnabledInternal || isAmbientSuppressed) return
        mainHandler.removeCallbacks(ambientStretchRunnable)
        mainHandler.postDelayed(ambientStretchRunnable, 120L)
    }

    fun clearAmbientShader() {
        mainHandler.removeCallbacks(ambientStretchRunnable)
        try {
            MPVLib.setPropertyDouble("video-scale-x", 1.0)
            MPVLib.setPropertyDouble("video-scale-y", 1.0)
            MPVLib.setOptionString("glsl-shaders", "")
            MPVLib.setPropertyString("glsl-shaders", "")
            ambientShaderFile?.delete()
            ambientShaderFile = null
            lastCompiledShaderCode = null
            lastScaleX = 1.0
            lastScaleY = 1.0
            lastAmbientStyleInternal = null
            Log.d(TAG, "Cleared ambient mode GLSL shaders successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear ambient shader", e)
        }
    }

    fun release() {
        mainHandler.removeCallbacks(ambientStretchRunnable)
        clearAmbientShader()
    }

    private companion object {
        const val TAG = "MPVShaderBridge"
    }
}
