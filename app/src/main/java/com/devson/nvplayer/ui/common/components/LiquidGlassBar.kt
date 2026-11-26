package com.devson.nvplayer.ui.common.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private const val SHARED_LIQUID_BAR_SHADER_SRC = """
    uniform shader content;
    uniform float2 resolution;
    uniform float isDark;

    half4 main(float2 fragCoord) {
        float2 size = max(resolution, float2(1.0));
        float2 uv = fragCoord / size;
        float radius = size.y * 0.5;
        float2 center = size * 0.5;
        float2 p = fragCoord - center;
        float2 halfBox = max(size * 0.5 - float2(radius), float2(0.0));
        float2 q = abs(p) - halfBox;
        float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;

        float edgeBand = smoothstep(-16.0, 0.0, dist);
        float2 normalDir = length(p) > 0.001 ? normalize(p) : float2(0.0, 0.0);
        float2 sampleCoord = clamp(fragCoord - normalDir * edgeBand * 6.0, float2(0.0), size - float2(1.0));
        half4 base = content.eval(sampleCoord);

        float luma = dot(base.rgb, half3(0.299, 0.587, 0.114));
        half3 saturated = mix(half3(luma), base.rgb, 1.25);
        half3 glassTint = isDark > 0.5 ? half3(0.09, 0.10, 0.13) : half3(0.96, 0.97, 0.99);
        float tintAlpha = isDark > 0.5 ? 0.44 : 0.54;
        half3 result = mix(saturated, glassTint, tintAlpha);

        float rim = smoothstep(-2.2, -0.3, dist) * (1.0 - smoothstep(-0.3, 0.8, dist));
        float topLight = clamp(1.0 - uv.y * 1.15, 0.0, 1.0);
        float bottomLight = clamp((uv.y - 0.55) * 1.6, 0.0, 1.0);
        float rimStrength = rim * (0.36 * topLight + 0.14 * bottomLight);
        result += half3(rimStrength);

        return half4(result, base.a);
    }
"""

@Composable
fun rememberLiquidGlassBorderBrush(
    isDark: Boolean,
    liquidGlassEnabled: Boolean
): Brush {
    val solidBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    return remember(isDark, liquidGlassEnabled, solidBorderColor) {
        if (!liquidGlassEnabled) {
            Brush.verticalGradient(listOf(solidBorderColor, solidBorderColor))
        } else {
            Brush.verticalGradient(
                colors = if (isDark) {
                    listOf(
                        Color.White.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.08f)
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.75f),
                        Color.Black.copy(alpha = 0.08f)
                    )
                }
            )
        }
    }
}

@Composable
fun BoxScope.LiquidGlassBarBackground(
    liquidGlassEnabled: Boolean,
    isDark: Boolean,
    backdropLayer: GraphicsLayer?,
    pillOffsetInRoot: Offset,
    containerOffsetInRoot: Offset,
    pillSizePx: IntSize
) {
    val density = LocalDensity.current
    val blurRadiusPx = with(density) { 24.dp.toPx() }

    val barShader = remember(liquidGlassEnabled) {
        if (liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(SHARED_LIQUID_BAR_SHADER_SRC) }.getOrNull()
        } else {
            null
        }
    }

    val backdropRenderEffect = remember(liquidGlassEnabled, barShader, blurRadiusPx, pillSizePx, isDark) {
        if (liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val blurEffect = RenderEffect.createBlurEffect(
                    blurRadiusPx,
                    blurRadiusPx,
                    Shader.TileMode.CLAMP
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    barShader != null &&
                    pillSizePx.width > 0 &&
                    pillSizePx.height > 0
                ) {
                    barShader.setFloatUniform(
                        "resolution",
                        pillSizePx.width.toFloat(),
                        pillSizePx.height.toFloat()
                    )
                    barShader.setFloatUniform("isDark", if (isDark) 1f else 0f)
                    val shaderEffect = RenderEffect.createRuntimeShaderEffect(barShader, "content")
                    RenderEffect.createChainEffect(shaderEffect, blurEffect).asComposeRenderEffect()
                } else {
                    blurEffect.asComposeRenderEffect()
                }
            }.getOrNull()
        } else {
            null
        }
    }

    val fallbackBarTint = if (!liquidGlassEnabled) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
    }

    if (liquidGlassEnabled && backdropLayer != null && backdropRenderEffect != null) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    renderEffect = backdropRenderEffect
                    clip = true
                }
                .drawBehind {
                    if (backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
                        val relX = pillOffsetInRoot.x - containerOffsetInRoot.x
                        val relY = pillOffsetInRoot.y - containerOffsetInRoot.y
                        translate(left = -relX, top = -relY) {
                            drawLayer(backdropLayer)
                        }
                    }
                    drawRect(
                        color = if (isDark) {
                            Color.Black.copy(alpha = 0.14f)
                        } else {
                            Color.White.copy(alpha = 0.18f)
                        }
                    )
                }
        )
    } else {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(fallbackBarTint)
        )
    }
}
