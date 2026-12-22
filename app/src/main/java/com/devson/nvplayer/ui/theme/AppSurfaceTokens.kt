package com.devson.nvplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Immutable
data class AppSurfaceTokens(
    val pageBackground: Color,
    val cardContainer: Color,
    val nestedContainer: Color,
    val scrolledTopBar: Color,
    val navChromeContainer: Color
)

fun resolveAppSurfaceTokens(scheme: ColorScheme): AppSurfaceTokens {
    val isLight = scheme.surface.luminance() > 0.5f
    val isAmoled = !isLight && scheme.background == Color.Black

    return when {
        isLight -> AppSurfaceTokens(
            pageBackground = scheme.surfaceContainer,
            cardContainer = scheme.surfaceContainerLowest,
            nestedContainer = scheme.surfaceContainer,
            scrolledTopBar = scheme.surfaceContainerHigh,
            navChromeContainer = scheme.surfaceContainerLowest
        )
        isAmoled -> AppSurfaceTokens(
            pageBackground = Color.Black,
            cardContainer = scheme.surfaceContainerLow,
            nestedContainer = scheme.surfaceContainer,
            scrolledTopBar = Color.Black,
            navChromeContainer = scheme.surfaceContainerLow
        )
        else -> AppSurfaceTokens(
            pageBackground = scheme.surface,
            cardContainer = scheme.surfaceContainerHigh,
            nestedContainer = scheme.surfaceContainerHighest,
            scrolledTopBar = scheme.surfaceContainer,
            navChromeContainer = scheme.surfaceContainerHigh
        )
    }
}

val LocalAppSurfaceTokens = staticCompositionLocalOf {
    AppSurfaceTokens(
        pageBackground = Color(0xFFEEF1FB),
        cardContainer = Color.White,
        nestedContainer = Color(0xFFEEF1FB),
        scrolledTopBar = Color(0xFFE3E8F6),
        navChromeContainer = Color.White
    )
}

val MaterialTheme.appSurfaces: AppSurfaceTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalAppSurfaceTokens.current
