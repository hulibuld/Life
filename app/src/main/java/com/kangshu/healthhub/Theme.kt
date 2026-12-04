package com.kangshu.healthhub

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
    background = Color(0xFFF2F2F7), onBackground = Color(0xFF1C1C1E),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFFE9E9EF), onSurfaceVariant = Color(0xFF6B6B70)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF4C8DFF), onPrimary = Color.White,
    background = Color(0xFF000000), onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFFA0A0A6)
)

@Composable
fun LifeTheme(dark: Boolean, fontScale: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * fontScale)) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
