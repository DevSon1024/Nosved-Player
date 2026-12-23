package com.devson.nvplayer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val NosvedShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small      = RoundedCornerShape(10.dp),
    medium     = RoundedCornerShape(14.dp),
    large      = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NosvedPlayerTheme(
    forceDark: Boolean? = null,
    dynamicColor: Boolean = false,
    palette: AppThemePalette = AppThemePalette.CINEMATIC,
    isNavBarTransparent: Boolean = true,
    isAmoledTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme  = forceDark ?: systemDark

    val baseColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> palette.darkScheme()
        else      -> palette.lightScheme()
    }

    val colorScheme = if (darkTheme && isAmoledTheme) {
        baseColorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceVariant = Color(0xFF101012),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF101012),
            surfaceContainer = Color(0xFF17171B),
            surfaceContainerHigh = Color(0xFF1E1E24),
            surfaceContainerHighest = Color(0xFF26262E)
        )
    } else {
        baseColorScheme
    }

    val appSurfaces = remember(colorScheme) {
        resolveAppSurfaceTokens(colorScheme)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as android.app.Activity).window
            val insetsController = WindowCompat.getInsetsController(window, view)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = if (isNavBarTransparent)
                Color.Transparent.toArgb()
            else
                colorScheme.background.toArgb()
            insetsController.isAppearanceLightStatusBars     = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalAppSurfaceTokens provides appSurfaces) {
        MaterialTheme(
            colorScheme  = colorScheme,
            motionScheme = NosvedMotionScheme,
            typography   = Typography,
            shapes       = NosvedShapes,
            content      = content
        )
    }
}

@Composable
fun DialogNavigationBarThemeFix() {
    val view      = LocalView.current
    val darkTheme = isSystemInDarkTheme()
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            if (window != null) {
                @Suppress("DEPRECATION")
                window.navigationBarColor = Color.Transparent.toArgb()
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
}