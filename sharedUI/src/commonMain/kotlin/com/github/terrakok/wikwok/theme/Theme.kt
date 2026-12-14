package com.github.terrakok.wikwok.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FeedColors = darkColorScheme(
    primary = Color(0xFFEDEDF2), onPrimary = Color(0xFF101218),
    secondary = Color(0xFFFF9BB8),
    background = Color(0xFF0C0D10), onBackground = Color.White,
    surface = Color(0xFF101218), onSurface = Color.White,
    surfaceVariant = Color(0xFF24262E), onSurfaceVariant = Color(0xFFC6C7CF),
    outline = Color(0xFF5C606C)
)

@Composable
internal fun AppTheme(
    onThemeChanged: @Composable (isDark: Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    // Existing platform callbacks use true for dark system-bar icons.
    onThemeChanged(false)
    MaterialTheme(colorScheme = FeedColors, content = { Surface(content = content) })
}
