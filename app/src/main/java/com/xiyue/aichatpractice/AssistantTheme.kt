package com.xiyue.aichatpractice

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

internal val FontSize.scale: Float
    get() = when (this) {
        FontSize.SMALL -> 0.9f
        FontSize.MEDIUM -> 1f
        FontSize.LARGE -> 1.15f
        FontSize.EXTRA_LARGE -> 1.3f
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssistantTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    fontSize: FontSize = FontSize.MEDIUM,
    whiteSurface: Boolean = false,
    content: @Composable () -> Unit
) {
    val dark = !whiteSurface && when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val blue = if (dark) Color(0xFF88A5FF) else Color(0xFF4D6DF8)
    val scheme = if (dark) darkColorScheme(
        primary = blue, onPrimary = Color(0xFF132A7D), primaryContainer = Color(0xFF253667), onPrimaryContainer = Color(0xFFDBE2FF),
        secondary = blue, secondaryContainer = Color(0xFF253667), onSecondaryContainer = Color(0xFFDBE2FF)
    ) else lightColorScheme(
        primary = blue, onPrimary = Color.White, primaryContainer = Color(0xFFE9EEFF), onPrimaryContainer = Color(0xFF2446BC),
        secondary = blue, secondaryContainer = Color(0xFFE9EEFF), onSecondaryContainer = Color(0xFF2446BC),
        surface = if (whiteSurface) Color.White else Color(0xFFFCF9FF)
    )
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, fontSize) {
        Density(baseDensity.density, baseDensity.fontScale * fontSize.scale)
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalRippleConfiguration provides RippleConfiguration(color = blue),
            LocalIndication provides ripple(color = blue),
            LocalDensity provides scaledDensity,
            content = content
        )
    }
}
