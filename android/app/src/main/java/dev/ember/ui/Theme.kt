package dev.ember.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** 위젯 데모와 같은 색. 앱과 위젯이 함께 쓴다. */
data class EmberColors(
    val page: Color,
    val surface: Color,
    val track: Color,
    val divider: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    val good: Color,
    val warn: Color,
    val bad: Color,
)

val DarkEmberColors = EmberColors(
    page = Color(0xFF121614),
    surface = Color(0xFF1F2421),
    track = Color(0xFF353B37),
    divider = Color(0xFF2E3430),
    text = Color(0xFFEDEBE6),
    textDim = Color(0xFF9DA39E),
    textFaint = Color(0xFF6C726E),
    good = Color(0xFF5FC795),
    warn = Color(0xFFF0A341),
    bad = Color(0xFFF2765F),
)

val LightEmberColors = EmberColors(
    page = Color(0xFFF3F2EE),
    surface = Color(0xFFFFFFFF),
    track = Color(0xFFE4E3DE),
    divider = Color(0xFFE4E3DE),
    text = Color(0xFF1B1F1D),
    textDim = Color(0xFF5E6561),
    textFaint = Color(0xFF9AA09B),
    good = Color(0xFF1E8E5A),
    warn = Color(0xFFC9741A),
    bad = Color(0xFFD2472F),
)

val LocalEmberColors = staticCompositionLocalOf { DarkEmberColors }

@Composable
fun EmberTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkEmberColors else LightEmberColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.text, onPrimary = c.page,
            background = c.page, onBackground = c.text,
            surface = c.page, onSurface = c.text,
            surfaceVariant = c.track, onSurfaceVariant = c.textDim,
            surfaceContainer = c.surface, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface,
            outline = c.textFaint, outlineVariant = c.divider,
            error = c.bad,
        )
    } else {
        lightColorScheme(
            primary = c.text, onPrimary = c.page,
            background = c.page, onBackground = c.text,
            surface = c.page, onSurface = c.text,
            surfaceVariant = c.track, onSurfaceVariant = c.textDim,
            surfaceContainer = c.surface, surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface,
            outline = c.textFaint, outlineVariant = c.divider,
            error = c.bad,
        )
    }
    CompositionLocalProvider(LocalEmberColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
