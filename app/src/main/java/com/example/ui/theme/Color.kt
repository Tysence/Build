package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Derives the dark tonal container (e.g. #183A28 for Emerald #2ECC71) directly
 * from the user's chosen accent color so floating nav bars, pills, and badges
 * harmonize across every preset and custom HSV accent color.
 */
fun deriveDarkTonalContainer(accent: Color): Color =
    lerp(Color(0xFF141816), accent, 0.22f)

fun deriveLightTonalContainer(accent: Color): Color =
    lerp(Color(0xFFF6F8F6), accent, 0.19f)

fun deriveLightAccent(accent: Color): Color =
    if (accent.luminance() > 0.72f) {
        lerp(accent, Color(0xFF141816), 0.42f)
    } else {
        lerp(accent, Color(0xFF0A2414), 0.18f)
    }

fun contrastingOnColor(background: Color): Color =
    if (background.luminance() > 0.30f) Color(0xFF0A140E) else Color(0xFFFFFFFF)

fun buildIsleColorScheme(
    accent: AccentOption,
    darkTheme: Boolean,
    oledBlack: Boolean,
    colorTheme: ColorThemePreset = ColorThemePreset.BUILD,
    customAccentArgb: Int = 0,
    designStyle: DesignStyle = DesignStyle.CLASSIC
): ColorScheme {
    val brightAccent = if (customAccentArgb != 0) Color(customAccentArgb) else accent.swatchColor
    val lightPrimary = deriveLightAccent(brightAccent)
    val lightContainer = deriveLightTonalContainer(brightAccent)
    val darkContainer = deriveDarkTonalContainer(brightAccent)
    val darkPrimaryOnColor = contrastingOnColor(brightAccent)
    val darkOnContainer = if (brightAccent.luminance() < 0.16f) {
        lerp(brightAccent, Color.White, 0.72f)
    } else {
        brightAccent
    }

    if (!darkTheme && !oledBlack) {
        val lightBg = when (colorTheme) {
            ColorThemePreset.BUILD -> Color(0xFFF4F6F3)
            ColorThemePreset.FOREST -> Color(0xFFEEF5F0)
            ColorThemePreset.OCEAN -> Color(0xFFEDF4F8)
            ColorThemePreset.SLATE -> Color(0xFFF0F2F5)
            ColorThemePreset.WARM -> Color(0xFFF7F3EC)
        }
        val lightSurfaceHigh = when (colorTheme) {
            ColorThemePreset.BUILD -> Color(0xFFE3E7E1)
            ColorThemePreset.FOREST -> Color(0xFFDCE8DF)
            ColorThemePreset.OCEAN -> Color(0xFFDCE7EE)
            ColorThemePreset.SLATE -> Color(0xFFE1E5EA)
            ColorThemePreset.WARM -> Color(0xFFEAE3D8)
        }
        return lightColorScheme(
            primary = lightPrimary,
            onPrimary = contrastingOnColor(lightPrimary),
            primaryContainer = lightContainer,
            onPrimaryContainer = lerp(lightPrimary, Color.Black, 0.35f),
            secondary = lerp(lightPrimary, Color(0xFF525A55), 0.55f),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = lerp(lightBg, brightAccent, 0.10f),
            onSecondaryContainer = Color(0xFF1A221D),
            tertiary = Color(0xFFD9953B),
            onTertiary = Color(0xFF1F1607),
            background = lightBg,
            onBackground = Color(0xFF141715),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF141715),
            surfaceVariant = Color(0xFFE5E8E3),
            onSurfaceVariant = Color(0xFF636965),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = lerp(Color(0xFFFFFFFF), lightBg, 0.65f),
            surfaceContainerHigh = lightSurfaceHigh,
            surfaceContainerHighest = Color(0xFFD7DCD5),
            outline = Color(0xFFC2C8C0),
            outlineVariant = Color(0xFFD9DFD8)
        )
    }

    // Classic dark uses deep obsidian (#040505 / #131515); Minimal dark uses pure pitch-black (#000000)
    // with soft #111212 bordered cards and #1B1C1C chips matching the Minimal reference screenshots.
    // Express keeps its warm charcoal (#0E0E0E / #242424).
    val isClassicObsidian = designStyle == DesignStyle.CLASSIC && !oledBlack && colorTheme == ColorThemePreset.BUILD
    val isMinimalBlack = designStyle == DesignStyle.MINIMAL && !oledBlack && colorTheme == ColorThemePreset.BUILD
    val presetTint = when {
        isMinimalBlack -> Color(0xFF000000)
        isClassicObsidian -> Color(0xFF040505)
        colorTheme == ColorThemePreset.BUILD -> Color(0xFF0E0E0E)
        colorTheme == ColorThemePreset.FOREST -> Color(0xFF0C1410)
        colorTheme == ColorThemePreset.OCEAN -> Color(0xFF0B1319)
        colorTheme == ColorThemePreset.SLATE -> Color(0xFF101318)
        else -> Color(0xFF14110E)
    }
    val presetCard = when {
        isMinimalBlack -> Color(0xFF101111)
        isClassicObsidian -> Color(0xFF131515)
        colorTheme == ColorThemePreset.BUILD -> Color(0xFF242424)
        colorTheme == ColorThemePreset.FOREST -> Color(0xFF1D2721)
        colorTheme == ColorThemePreset.OCEAN -> Color(0xFF1B252E)
        colorTheme == ColorThemePreset.SLATE -> Color(0xFF21252C)
        else -> Color(0xFF27221D)
    }
    val baseBg = if (oledBlack) Color(0xFF000000) else presetTint
    val cardSurface = if (oledBlack) Color(0xFF101111) else presetCard
    val cardElevated = when {
        oledBlack || isMinimalBlack -> Color(0xFF1B1C1C)
        else -> lerp(presetCard, Color.White, 0.05f)
    }
    val trackColor = when {
        oledBlack || isMinimalBlack -> Color(0xFF262828)
        else -> lerp(presetCard, Color.White, 0.12f)
    }

    return darkColorScheme(
        primary = brightAccent,
        onPrimary = darkPrimaryOnColor,
        primaryContainer = darkContainer,
        onPrimaryContainer = darkOnContainer,
        secondary = lerp(brightAccent, Color(0xFFB5C4BA), 0.50f),
        onSecondary = Color(0xFF0F1913),
        secondaryContainer = Color(0xFF2D2F2E),
        onSecondaryContainer = Color(0xFFE6EBE5),
        tertiary = Color(0xFFF0B44C),
        onTertiary = Color(0xFF1F1606),
        background = baseBg,
        onBackground = Color(0xFFEDEDED),
        surface = cardSurface,
        onSurface = Color(0xFFEDEDED),
        surfaceVariant = trackColor,
        onSurfaceVariant = Color(0xFF969A98),
        surfaceContainerLowest = baseBg,
        surfaceContainerLow = cardSurface,
        surfaceContainer = cardElevated,
        surfaceContainerHigh = if (isMinimalBlack) Color(0xFF222424) else lerp(presetCard, Color.White, 0.09f),
        surfaceContainerHighest = trackColor,
        outline = Color(0xFF474A48),
        outlineVariant = when {
            isMinimalBlack -> Color(0xFF222424)
            isClassicObsidian -> Color(0xFF262928)
            else -> Color(0xFF2E302F)
        }
    )
}
