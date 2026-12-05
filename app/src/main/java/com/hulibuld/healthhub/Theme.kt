package com.hulibuld.healthhub

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

// 极简黑白灰：以近黑为主色，去掉彩色强调，只保留明暗层次。
private val Light = lightColorScheme(
    primary = Color(0xFF1C1C1E), onPrimary = Color.White,
    primaryContainer = Color(0xFFE9E9EB), onPrimaryContainer = Color(0xFF1C1C1E),
    secondary = Color(0xFF6E6E73), onSecondary = Color.White,
    background = Color(0xFFF4F4F5), onBackground = Color(0xFF1C1C1E),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFFECECEE), onSurfaceVariant = Color(0xFF8A8A8E),
    outline = Color(0xFFD8D8DC)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFEDEDED), onPrimary = Color(0xFF1C1C1E),
    primaryContainer = Color(0xFF2A2A2C), onPrimaryContainer = Color(0xFFEDEDED),
    secondary = Color(0xFF9A9AA0), onSecondary = Color(0xFF1C1C1E),
    background = Color(0xFF000000), onBackground = Color(0xFFF2F2F7),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFF9A9AA0),
    outline = Color(0xFF3A3A3C)
)

/** 强调渐变（黑→灰），替代原来的蓝青渐变，黑白灰统一。 */
val InkGradStart = Color(0xFF1C1C1E)
val InkGradEnd = Color(0xFF6B6B70)

@Composable
fun LifeTheme(dark: Boolean, fontScale: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * fontScale)) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
