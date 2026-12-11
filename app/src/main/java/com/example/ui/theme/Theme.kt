package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class IsleDesignTokens(
    val style: DesignStyle,
    val backgroundStyle: BackgroundStyle,
    val isDark: Boolean,
    val checkStyle: CheckStyle,
    val reduceMotion: Boolean,
    val ambientParticlesEnabled: Boolean,
    val appIconColorMode: AppIconColorMode,
    // Corner radii
    val cardCornerRadius: Dp,
    val rowCardCornerRadius: Dp,
    val gridCardCornerRadius: Dp,
    val iconTileCornerRadius: Dp,
    val pillCornerRadius: Dp,
    val tileCornerRadius: Dp,
    val smallTileShape: Shape,
    val checkButtonShape: Shape,
    val badgeShape: Shape,
    val avatarShape: Shape,
    val fabShape: Shape,
    val useFloatingNavBar: Boolean,
    // Spacing
    val screenGutter: Dp,
    val cardPadding: Dp,
    val cardSpacing: Dp,
    val rowSpacing: Dp,
    val sectionSpacing: Dp,
    val gridGap: Dp,
    // Component dimensions
    val summaryCardMinHeight: Dp,
    val appCardMinHeight: Dp,
    val settingsProfileCardHeight: Dp,
    val settingsRowHeight: Dp,
    val settingsGridCardHeight: Dp,
    val myIslandCardHeight: Dp,
    val iconTileSize: Dp,
    val actionButtonSize: Dp,
    val weekStripCircleSize: Dp,
    val segmentedControlHeight: Dp,
    val segmentedPillHeight: Dp,
    val filterChipHeight: Dp,
    val progressBarHeight: Dp,
    val iconSize: Dp,
    val floatingNavBarHeight: Dp,
    val floatingNavPillHeight: Dp,
    val fabSize: Dp,
    val cookieBadgeSize: Dp,
    val avatarSize: Dp,
    val consistencyDonutSize: Dp,
    val consistencyDonutStroke: Dp,
    val primaryButtonHeight: Dp,
    val touchTargetMin: Dp,
    // Borders, elevation & motion
    val cardBorderWidth: Dp,
    val cardElevation: Dp,
    val motion: MotionTokens,
    val floatSpring: FiniteAnimationSpec<Float>,
    val dpSpring: FiniteAnimationSpec<Dp>,
    val transitionDurationMs: Int
)

val LocalIsleDesign = staticCompositionLocalOf {
    designTokensFor(DesignStyle.CLASSIC, BackgroundStyle.SOLID, true)
}

fun designTokensFor(
    style: DesignStyle,
    backgroundStyle: BackgroundStyle,
    isDark: Boolean,
    checkStyle: CheckStyle = CheckStyle.SQUARE,
    reduceMotion: Boolean = false,
    ambientParticlesEnabled: Boolean = true,
    appIconColorMode: AppIconColorMode = AppIconColorMode.DEFAULT
): IsleDesignTokens {
    val motion = motionTokensFor(style = style, reduceMotion = reduceMotion)
    val resolvedCheckShape: Shape = when (checkStyle) {
        CheckStyle.SQUARE -> when (style) {
            DesignStyle.EXPRESS -> RoundedCornerShape(14.dp)
            DesignStyle.CLASSIC -> RoundedCornerShape(10.dp)
            DesignStyle.MINIMAL -> RoundedCornerShape(10.dp)
        }
        CheckStyle.CIRCLE -> CircleShape
        CheckStyle.COOKIE -> Cookie12Shape
    }
    return when (style) {
        DesignStyle.EXPRESS -> IsleDesignTokens(
            style = style,
            backgroundStyle = backgroundStyle,
            isDark = isDark,
            checkStyle = checkStyle,
            reduceMotion = reduceMotion,
            ambientParticlesEnabled = ambientParticlesEnabled,
            appIconColorMode = appIconColorMode,
            cardCornerRadius = 26.dp,
            rowCardCornerRadius = 22.dp,
            gridCardCornerRadius = 30.dp,
            iconTileCornerRadius = 14.dp,
            pillCornerRadius = 999.dp,
            tileCornerRadius = 6.dp,
            smallTileShape = RoundedCornerShape(14.dp),
            checkButtonShape = resolvedCheckShape,
            badgeShape = Cookie12Shape,
            avatarShape = Cookie12Shape,
            fabShape = Cookie9Shape,
            useFloatingNavBar = true,
            screenGutter = 16.dp,
            cardPadding = 16.dp,
            cardSpacing = 5.dp,
            rowSpacing = 10.dp,
            sectionSpacing = 22.dp,
            gridGap = 5.dp,
            summaryCardMinHeight = 140.dp,
            appCardMinHeight = 148.dp,
            settingsProfileCardHeight = 110.dp,
            settingsRowHeight = 80.dp,
            settingsGridCardHeight = 174.dp,
            myIslandCardHeight = 160.dp,
            iconTileSize = 45.dp,
            actionButtonSize = 46.dp,
            weekStripCircleSize = 37.dp,
            segmentedControlHeight = 46.dp,
            segmentedPillHeight = 36.dp,
            filterChipHeight = 38.dp,
            progressBarHeight = 6.dp,
            iconSize = 22.dp,
            floatingNavBarHeight = 62.dp,
            floatingNavPillHeight = 48.dp,
            fabSize = 60.dp,
            cookieBadgeSize = 45.dp,
            avatarSize = 64.dp,
            consistencyDonutSize = 184.dp,
            consistencyDonutStroke = 20.dp,
            primaryButtonHeight = 48.dp,
            touchTargetMin = 44.dp,
            cardBorderWidth = 0.dp,
            cardElevation = 0.dp,
            motion = motion,
            floatSpring = motion.spatialFloatSpring,
            dpSpring = motion.spatialDpSpring,
            transitionDurationMs = if (reduceMotion) 0 else motion.mediumMs
        )
        DesignStyle.CLASSIC -> IsleDesignTokens(
            style = style,
            backgroundStyle = backgroundStyle,
            isDark = isDark,
            checkStyle = checkStyle,
            reduceMotion = reduceMotion,
            ambientParticlesEnabled = ambientParticlesEnabled,
            appIconColorMode = appIconColorMode,
            cardCornerRadius = 20.dp,
            rowCardCornerRadius = 20.dp,
            gridCardCornerRadius = 20.dp,
            iconTileCornerRadius = 12.dp,
            pillCornerRadius = 999.dp,
            tileCornerRadius = 6.dp,
            smallTileShape = RoundedCornerShape(12.dp),
            checkButtonShape = resolvedCheckShape,
            badgeShape = CircleShape,
            avatarShape = CircleShape,
            fabShape = CircleShape,
            useFloatingNavBar = true,
            screenGutter = 16.dp,
            cardPadding = 16.dp,
            cardSpacing = 8.dp,
            rowSpacing = 12.dp,
            sectionSpacing = 20.dp,
            gridGap = 8.dp,
            summaryCardMinHeight = 104.dp,
            appCardMinHeight = 96.dp,
            settingsProfileCardHeight = 106.dp,
            settingsRowHeight = 64.dp,
            settingsGridCardHeight = 166.dp,
            myIslandCardHeight = 156.dp,
            iconTileSize = 42.dp,
            actionButtonSize = 42.dp,
            weekStripCircleSize = 38.dp,
            segmentedControlHeight = 46.dp,
            segmentedPillHeight = 36.dp,
            filterChipHeight = 38.dp,
            progressBarHeight = 5.dp,
            iconSize = 21.dp,
            floatingNavBarHeight = 66.dp,
            floatingNavPillHeight = 54.dp,
            fabSize = 56.dp,
            cookieBadgeSize = 42.dp,
            avatarSize = 86.dp,
            consistencyDonutSize = 180.dp,
            consistencyDonutStroke = 18.dp,
            primaryButtonHeight = 48.dp,
            touchTargetMin = 44.dp,
            cardBorderWidth = 1.dp,
            cardElevation = 0.dp,
            motion = motion,
            floatSpring = motion.spatialFloatSpring,
            dpSpring = motion.spatialDpSpring,
            transitionDurationMs = if (reduceMotion) 0 else motion.mediumMs
        )
        DesignStyle.MINIMAL -> IsleDesignTokens(
            style = style,
            backgroundStyle = backgroundStyle,
            isDark = isDark,
            checkStyle = checkStyle,
            reduceMotion = reduceMotion,
            ambientParticlesEnabled = ambientParticlesEnabled,
            appIconColorMode = appIconColorMode,
            cardCornerRadius = 22.dp,
            rowCardCornerRadius = 22.dp,
            gridCardCornerRadius = 22.dp,
            iconTileCornerRadius = 12.dp,
            pillCornerRadius = 999.dp,
            tileCornerRadius = 6.dp,
            smallTileShape = RoundedCornerShape(12.dp),
            checkButtonShape = resolvedCheckShape,
            badgeShape = CircleShape,
            avatarShape = CircleShape,
            fabShape = CircleShape,
            useFloatingNavBar = false,
            screenGutter = 16.dp,
            cardPadding = 16.dp,
            cardSpacing = 10.dp,
            rowSpacing = 12.dp,
            sectionSpacing = 18.dp,
            gridGap = 10.dp,
            summaryCardMinHeight = 108.dp,
            appCardMinHeight = 84.dp,
            settingsProfileCardHeight = 96.dp,
            settingsRowHeight = 62.dp,
            settingsGridCardHeight = 158.dp,
            myIslandCardHeight = 152.dp,
            iconTileSize = 44.dp,
            actionButtonSize = 44.dp,
            weekStripCircleSize = 38.dp,
            segmentedControlHeight = 44.dp,
            segmentedPillHeight = 36.dp,
            filterChipHeight = 36.dp,
            progressBarHeight = 5.dp,
            iconSize = 20.dp,
            floatingNavBarHeight = 54.dp,
            floatingNavPillHeight = 42.dp,
            fabSize = 54.dp,
            cookieBadgeSize = 42.dp,
            avatarSize = 60.dp,
            consistencyDonutSize = 176.dp,
            consistencyDonutStroke = 16.dp,
            primaryButtonHeight = 48.dp,
            touchTargetMin = 44.dp,
            cardBorderWidth = 1.dp,
            cardElevation = 0.dp,
            motion = motion,
            floatSpring = motion.spatialFloatSpring,
            dpSpring = motion.spatialDpSpring,
            transitionDurationMs = if (reduceMotion) 0 else motion.mediumMs
        )
    }
}

fun shapesForStyle(style: DesignStyle): Shapes = when (style) {
    DesignStyle.EXPRESS -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(999.dp),
        large = RoundedCornerShape(26.dp),
        extraLarge = RoundedCornerShape(26.dp)
    )
    DesignStyle.CLASSIC -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(22.dp)
    )
    DesignStyle.MINIMAL -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(26.dp)
    )
}

/**
 * Smoothly animates [ColorScheme] tokens during theme mode, accent, preset, OLED, or style switches
 * with zero Activity recreation and zero flash. Resolves immediately when [motion.reduceMotion] is true.
 */
@Composable
private fun animateIsleColorScheme(
    target: ColorScheme,
    motion: MotionTokens
): ColorScheme {
    if (motion.reduceMotion) return target
    val spec = motion.themeColorSpec
    val primary by animateColorAsState(target.primary, spec, label = "theme_primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "theme_on_primary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "theme_primary_container")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "theme_on_primary_container")
    val secondary by animateColorAsState(target.secondary, spec, label = "theme_secondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "theme_on_secondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "theme_secondary_container")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "theme_on_secondary_container")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "theme_tertiary")
    val onTertiary by animateColorAsState(target.onTertiary, spec, label = "theme_on_tertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec, label = "theme_tertiary_container")
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, spec, label = "theme_on_tertiary_container")
    val background by animateColorAsState(target.background, spec, label = "theme_background")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "theme_on_background")
    val surface by animateColorAsState(target.surface, spec, label = "theme_surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "theme_on_surface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "theme_surface_variant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "theme_on_surface_variant")
    val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "theme_sc_lowest")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "theme_sc_low")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "theme_sc")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "theme_sc_high")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "theme_sc_highest")
    val outline by animateColorAsState(target.outline, spec, label = "theme_outline")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "theme_outline_variant")
    val error by animateColorAsState(target.error, spec, label = "theme_error")
    val onError by animateColorAsState(target.onError, spec, label = "theme_on_error")
    val errorContainer by animateColorAsState(target.errorContainer, spec, label = "theme_error_container")
    val onErrorContainer by animateColorAsState(target.onErrorContainer, spec, label = "theme_on_error_container")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer
    )
}

@Composable
fun IsleTheme(
    designStyle: DesignStyle = DesignStyle.CLASSIC,
    themeMode: ThemeMode = ThemeMode.DARK,
    colorThemePreset: ColorThemePreset = ColorThemePreset.BUILD,
    accentOption: AccentOption = AccentOption.LAVENDER,
    customAccentColorArgb: Int = 0,
    backgroundStyle: BackgroundStyle = BackgroundStyle.SOLID,
    checkStyle: CheckStyle = CheckStyle.SQUARE,
    reduceMotion: Boolean = false,
    ambientParticlesEnabled: Boolean = true,
    appIconColorMode: AppIconColorMode = AppIconColorMode.DEFAULT,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val oledActive = backgroundStyle == BackgroundStyle.OLED_BLACK
    val darkTheme = oledActive || when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val effectiveReduceMotion = rememberEffectiveReducedMotion(appReduceMotion = reduceMotion)

    val targetColorScheme = buildIsleColorScheme(
        accent = accentOption,
        darkTheme = darkTheme,
        oledBlack = oledActive,
        colorTheme = colorThemePreset,
        customAccentArgb = customAccentColorArgb,
        designStyle = designStyle
    )
    val typography = typographyForStyle(designStyle)
    val shapes = shapesForStyle(designStyle)
    val tokens = designTokensFor(
        style = designStyle,
        backgroundStyle = backgroundStyle,
        isDark = darkTheme,
        checkStyle = checkStyle,
        reduceMotion = effectiveReduceMotion,
        ambientParticlesEnabled = ambientParticlesEnabled,
        appIconColorMode = appIconColorMode
    )
    val animatedColorScheme = animateIsleColorScheme(
        target = targetColorScheme,
        motion = tokens.motion
    )

    CompositionLocalProvider(LocalIsleDesign provides tokens) {
        MaterialTheme(
            colorScheme = animatedColorScheme,
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}
