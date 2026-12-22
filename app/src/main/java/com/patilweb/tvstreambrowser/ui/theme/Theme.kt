package com.patilweb.tvstreambrowser.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

val Accent = Color(0xFF4DA3FF)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00213F),
    secondary = Color(0xFF9FB4CF),
    background = Color(0xFF0B1320),
    onBackground = Color(0xFFE3E8F0),
    surface = Color(0xFF141F31),
    onSurface = Color(0xFFE3E8F0),
    surfaceVariant = Color(0xFF22324A),
    onSurfaceVariant = Color(0xFFB4C1D4),
    inverseSurface = Color(0xFFE3E8F0),
    inverseOnSurface = Color(0xFF0B1320),
    error = Color(0xFFFF8A80),
    border = Color(0xFF8FB8E8),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    secondary = Color(0xFF4A5E78),
    background = Color(0xFFF1F4F9),
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFDDE4EE),
    onSurfaceVariant = Color(0xFF3B4A5E),
    inverseSurface = Color(0xFF1F2937),
    inverseOnSurface = Color.White,
    error = Color(0xFFC62828),
    border = Color(0xFF1565C0),
)

@Composable
fun BrowserTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
