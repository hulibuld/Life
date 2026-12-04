package com.hulibuld.healthhub

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

private val Light = lightColorScheme(
    primary = Color(0xFF3E6BFF), onPrimary = Color.White,
    primaryContainer = Color(0xFFE7EEFF), onPrimaryContainer = Color(0xFF0B2B7A),
    background = Color(0xFFF5F5F7), onBackground = Color(0xFF1C1C1E),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFFEDEDF2), onSurfaceVariant = Color(0xFF8A8A8E),
    outline = Color(0xFFD6D6DC)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF4C8DFF), onPrimary = Color.White,
    primaryContainer = Color(0xFF16233F), onPrimaryContainer = Color(0xFFCFE0FF),
    background = Color(0xFF000000), onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFF9A9AA0),
    outline = Color(0xFF3A3A3C)
)

@Composable
fun LifeTheme(dark: Boolean, fontScale: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * fontScale)) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
