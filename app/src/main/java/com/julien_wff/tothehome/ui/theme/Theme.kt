package com.julien_wff.tothehome.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF315E45), onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE9D6), onPrimaryContainer = Color(0xFF173D29),
    background = Color(0xFFF3F5F1), onBackground = Color(0xFF192A25),
    surface = Color.White, onSurface = Color(0xFF192A25),
    surfaceVariant = Color(0xFFE6EBE3), onSurfaceVariant = Color(0xFF516158),
    outlineVariant = Color(0xFFD8DFD5), error = Color(0xFFAF302D),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFB2D3AC), onPrimary = Color(0xFF173D29),
    primaryContainer = Color(0xFF284B35), onPrimaryContainer = Color(0xFFD8EBD1),
    background = Color(0xFF111C18), onBackground = Color(0xFFE4EBE0),
    surface = Color(0xFF1B2922), onSurface = Color(0xFFE4EBE0),
    surfaceVariant = Color(0xFF2C3B31), onSurfaceVariant = Color(0xFFBBC9BA),
    outlineVariant = Color(0xFF3F5144), error = Color(0xFFFFB4AB),
)

@Composable
fun ToTheHomeTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, typography = Typography, content = content)
}
