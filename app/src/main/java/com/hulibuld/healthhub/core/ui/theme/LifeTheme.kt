package com.hulibuld.healthhub.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.hulibuld.healthhub.domain.plugin.PluginThemeSpec

data class LifeSemanticColors(
    val positive: Color,
    val warning: Color,
    val danger: Color,
    val mutedBorder: Color,
    val titlePrefix: String = ""
)

val LocalLifeColors = staticCompositionLocalOf {
    LifeSemanticColors(
        positive = Color(0xFF2E7D5B),
        warning = Color(0xFFB7791F),
        danger = Color(0xFFB83B3B),
        mutedBorder = Color(0xFFE5E5EA)
    )
}

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        val clean = hex.removePrefix("#")
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> fallback
        }
    }.getOrDefault(fallback)
}

@Composable
fun LifeTheme(
    themeMode: String = "auto",
    fontStep: Int = 2,
    pluginTheme: PluginThemeSpec? = null,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val fontScale = listOf(0.90f, 0.95f, 1.00f, 1.07f, 1.14f)[fontStep.coerceIn(0, 4)]

    val baseLightPrimary = parseHexColor(pluginTheme?.primaryHex, Color(0xFF1C1C1E))
    val baseDarkPrimary = parseHexColor(pluginTheme?.accentHex ?: pluginTheme?.primaryHex, Color(0xFFEBEBF0))
    val lightBg = parseHexColor(pluginTheme?.surfaceTintHex, Color(0xFFF5F5F7))

    val colors = if (dark) {
        darkColorScheme(
            primary = baseDarkPrimary,
            onPrimary = Color(0xFF141416),
            secondary = Color(0xFFAEAEB2),
            background = Color(0xFF0E0E10),
            surface = Color(0xFF18181B),
            surfaceVariant = Color(0xFF242429),
            onBackground = Color(0xFFF2F2F7),
            onSurface = Color(0xFFF2F2F7),
            onSurfaceVariant = Color(0xFF9E9EA6)
        )
    } else {
        lightColorScheme(
            primary = baseLightPrimary,
            onPrimary = Color.White,
            secondary = Color(0xFF52525B),
            background = lightBg,
            surface = Color.White,
            surfaceVariant = Color(0xFFECECF0),
            onBackground = Color(0xFF141416),
            onSurface = Color(0xFF141416),
            onSurfaceVariant = Color(0xFF6B6B73)
        )
    }

    val semantic = if (dark) {
        LifeSemanticColors(
            positive = Color(0xFF56B88C),
            warning = Color(0xFFE2A94B),
            danger = Color(0xFFE06C6C),
            mutedBorder = Color(0xFF2C2C32),
            titlePrefix = pluginTheme?.titlePrefix.orEmpty()
        )
    } else {
        LifeSemanticColors(
            positive = Color(0xFF2E7D5B),
            warning = Color(0xFFB7791F),
            danger = Color(0xFFB83B3B),
            mutedBorder = Color(0xFFE5E5EA),
            titlePrefix = pluginTheme?.titlePrefix.orEmpty()
        )
    }

    val curDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(curDensity.density, curDensity.fontScale * fontScale),
        LocalLifeColors provides semantic
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
