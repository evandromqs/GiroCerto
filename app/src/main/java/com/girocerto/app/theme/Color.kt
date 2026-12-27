package com.girocerto.app.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// ============================================================================
// Giro Certo palette, documented in design/guia-visual.html.
// Petrol is the only brand color. Green, yellow and red are reserved for the
// verdict of a ride and for results, so a color never means two things.
// Pairs are checked for contrast by scripts/generate-icons.mjs.
// ============================================================================
val BrandPetrol = Color(0xFF0B4F6C)
val BrandSky = Color(0xFF7CC8EA)

// Legacy tokens kept for unit test backward-compatibility suite
val NeobrutalDarkBlue = Color(0xFF0B1F3A)
val BrandGreen = Color(0xFF16C784)
val BrandGreenPressed = Color(0xFF0FA36B)
val NeobrutalLightGray = Color(0xFFF4F7F6)
val NeobrutalBlack = Color(0xFF000000)
val NeobrutalWhite = Color(0xFFFFFFFF)
val NeobrutalDarkBackground = Color(0xFF0B1F3A)
val NeobrutalDarkSurface = Color(0xFF102A46)
val NeobrutalLightBlueTint = Color(0xFFE8F8F2)
val Navy = NeobrutalDarkBlue

/** Colors shared by the Compose theme and by the floating window, which is built with Views. */
data class GiroColors(
    val background: Color, val surface: Color, val surfaceVariant: Color, val outline: Color,
    val text: Color, val textMuted: Color,
    /** Brand color that stays legible on [surface]: progress bars and highlights. */
    val accent: Color, val onAccent: Color,
    val positive: Color, val warning: Color, val negative: Color,
    /** Text on a [positive], [warning] or [negative] fill. */
    val onStatus: Color
)

val LightColors = GiroColors(
    background = Color(0xFFF2F5F7), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE3EAEE),
    outline = Color(0xFFC3D0D8), text = Color(0xFF10202B), textMuted = Color(0xFF4A5C68),
    accent = BrandPetrol, onAccent = Color(0xFFFFFFFF),
    positive = Color(0xFF0C7538), warning = Color(0xFF805300), negative = Color(0xFFB3261E),
    onStatus = Color(0xFFFFFFFF)
)

val DarkColors = GiroColors(
    background = Color(0xFF0B1318), surface = Color(0xFF142028), surfaceVariant = Color(0xFF20303A),
    outline = Color(0xFF364A57), text = Color(0xFFF1F6F9), textMuted = Color(0xFFA9BAC6),
    accent = BrandSky, onAccent = Color(0xFF06202D),
    positive = Color(0xFF7FE3A6), warning = Color(0xFFFFC94A), negative = Color(0xFFFF9288),
    onStatus = Color(0xFF10202B)
)

// Semantic base surfaces for contrast
val CockpitDarkBackground = DarkColors.background
val CockpitDarkSurface = DarkColors.surface
val CockpitDarkSurfaceVariant = DarkColors.surfaceVariant
val CockpitLightBackground = LightColors.background
val CockpitLightSurface = LightColors.surface
val CockpitLightSurfaceVariant = LightColors.surfaceVariant

// ============================================================================
// Semantic Compatibility Tokens
// ============================================================================
val BackgroundDark: Color @Composable get() = MaterialTheme.colorScheme.background
val SurfaceDark: Color @Composable get() = MaterialTheme.colorScheme.surface
val SurfaceVariantDark: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val PrimaryBlue: Color @Composable get() = MaterialTheme.colorScheme.primary
val PrimaryBlueVariant: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
val TextPrimary: Color @Composable get() = MaterialTheme.colorScheme.onSurface
val TextSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val BorderDark: Color @Composable get() = MaterialTheme.colorScheme.outline

private val ColorSchemeDark: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.5f

// ============================================================================
// Semantic Status Tokens (kept: they carry financial meaning)
// ============================================================================
private val ActiveColors: GiroColors @Composable get() = if (ColorSchemeDark) DarkColors else LightColors

val GreenPositive: Color @Composable get() = ActiveColors.positive
val YellowWarning: Color @Composable get() = ActiveColors.warning
val RedAlert: Color @Composable get() = ActiveColors.negative

val StatusGreenSolid = Color(0xFF16A34A)
val StatusYellowSolid = Color(0xFFEAB308)
val StatusRedSolid = Color(0xFFDC2626)
val StatusInvalidSolid = Color(0xFF94A3B8)
