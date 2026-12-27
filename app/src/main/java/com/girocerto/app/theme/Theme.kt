package com.girocerto.app.theme

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightScheme = lightColorScheme(
    primary = LightColors.accent, onPrimary = LightColors.onAccent,
    primaryContainer = Color(0xFFD5E7EF), onPrimaryContainer = LightColors.text,
    secondary = LightColors.accent, onSecondary = LightColors.onAccent,
    secondaryContainer = Color(0xFFD5E7EF), onSecondaryContainer = LightColors.text,
    tertiary = LightColors.accent, onTertiary = LightColors.onAccent,
    tertiaryContainer = Color(0xFFD5E7EF), onTertiaryContainer = LightColors.text,
    background = LightColors.background, onBackground = LightColors.text,
    surface = LightColors.surface, onSurface = LightColors.text,
    surfaceVariant = LightColors.surfaceVariant, onSurfaceVariant = LightColors.textMuted,
    outline = LightColors.outline, outlineVariant = LightColors.surfaceVariant,
    error = LightColors.negative, onError = LightColors.onStatus,
    errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    surfaceContainerLowest = LightColors.surface, surfaceContainerLow = LightColors.surface,
    surfaceContainer = LightColors.surface, surfaceContainerHigh = LightColors.surface,
    surfaceContainerHighest = LightColors.surfaceVariant
)

private val DarkScheme = darkColorScheme(
    primary = DarkColors.accent, onPrimary = DarkColors.onAccent,
    primaryContainer = Color(0xFF123F54), onPrimaryContainer = DarkColors.text,
    secondary = DarkColors.accent, onSecondary = DarkColors.onAccent,
    secondaryContainer = Color(0xFF123F54), onSecondaryContainer = DarkColors.text,
    tertiary = DarkColors.accent, onTertiary = DarkColors.onAccent,
    tertiaryContainer = Color(0xFF123F54), onTertiaryContainer = DarkColors.text,
    background = DarkColors.background, onBackground = DarkColors.text,
    surface = DarkColors.surface, onSurface = DarkColors.text,
    surfaceVariant = DarkColors.surfaceVariant, onSurfaceVariant = DarkColors.textMuted,
    outline = DarkColors.outline, outlineVariant = DarkColors.surfaceVariant,
    error = DarkColors.negative, onError = DarkColors.onStatus,
    errorContainer = Color(0xFF5C1A16), onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = DarkColors.surface, surfaceContainerLow = DarkColors.surface,
    surfaceContainer = DarkColors.surface, surfaceContainerHigh = DarkColors.surface,
    surfaceContainerHighest = DarkColors.surfaceVariant
)

@Composable
fun GiroCertoTheme(content: @Composable () -> Unit) {
    val mode by AppearancePreferences.mode.collectAsStateWithLifecycle()
    val fontScale by AppearancePreferences.fontScale.collectAsStateWithLifecycle()
    val dark = mode == ThemeMode.DARK
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
    SideEffect {
        activity?.let {
            val style = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            it.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = remember(fontScale) { scaledTypography(Typography, fontScale.factor) },
        shapes = Shapes(
            small = RoundedCornerShape(AppSpacing.CornerSmall),
            medium = RoundedCornerShape(AppSpacing.CornerCard),
            large = RoundedCornerShape(20.dp)
        ),
        content = content
    )
}
