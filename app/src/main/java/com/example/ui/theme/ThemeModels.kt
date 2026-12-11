package com.example.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.example.R

enum class DesignStyle(
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int
) {
    EXPRESS(R.string.settings_style_express, R.string.settings_style_express_desc),
    CLASSIC(R.string.settings_style_classic, R.string.settings_style_classic_desc),
    MINIMAL(R.string.settings_style_minimal, R.string.settings_style_minimal_desc)
}

enum class ThemeMode(@StringRes val labelRes: Int) {
    SYSTEM(R.string.settings_theme_system),
    LIGHT(R.string.settings_theme_light),
    DARK(R.string.settings_theme_dark)
}

enum class ColorThemePreset(@StringRes val labelRes: Int) {
    BUILD(R.string.color_theme_build),
    FOREST(R.string.color_theme_forest),
    OCEAN(R.string.color_theme_ocean),
    SLATE(R.string.color_theme_slate),
    WARM(R.string.color_theme_warm)
}

enum class AccentOption(
    @StringRes val labelRes: Int,
    val swatchColor: Color
) {
    LAVENDER(R.string.accent_lavender, Color(0xFFA78BFA)),
    EMERALD(R.string.accent_emerald, Color(0xFF2ECC71)),
    SEAFOAM(R.string.accent_seafoam, Color(0xFF2AB7A9)),
    TERRACOTTA(R.string.accent_terracotta, Color(0xFFE06C4F)),
    COBALT(R.string.accent_cobalt, Color(0xFF4A90E2)),
    AMBER(R.string.accent_amber, Color(0xFFF0AD3C))
}

enum class AppIconColorMode(
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int
) {
    DEFAULT(R.string.app_icon_color_default, R.string.app_icon_color_default_desc),
    FOLLOW_ACCENT(R.string.app_icon_color_follow_accent, R.string.app_icon_color_follow_accent_desc)
}

enum class BackgroundStyle(@StringRes val labelRes: Int) {
    SOLID(R.string.settings_bg_solid),
    GRADIENT(R.string.settings_bg_gradient),
    DOTS(R.string.settings_bg_dots),
    OLED_BLACK(R.string.settings_bg_oled)
}

enum class CheckStyle(@StringRes val labelRes: Int) {
    SQUARE(R.string.check_style_square),
    CIRCLE(R.string.check_style_circle),
    COOKIE(R.string.check_style_cookie)
}

enum class CompletionEffect(@StringRes val labelRes: Int) {
    CONFETTI(R.string.effect_confetti),
    SPARKLES(R.string.effect_sparkles),
    NONE(R.string.effect_none)
}

enum class TrendStartView(@StringRes val labelRes: Int) {
    LAST_USED(R.string.trend_open_last_used),
    WEEK(R.string.stats_range_week),
    MONTH(R.string.stats_range_month),
    YEAR(R.string.stats_range_year)
}

enum class AutoBackupFrequency(@StringRes val labelRes: Int) {
    OFF(R.string.auto_backup_off),
    DAILY(R.string.auto_backup_daily),
    WEEKLY(R.string.auto_backup_weekly)
}

enum class LanguageMode(
    @StringRes val labelRes: Int,
    val localeTag: String?
) {
    SYSTEM(R.string.settings_lang_system, null),
    ENGLISH(R.string.settings_lang_en, "en"),
    SPANISH(R.string.settings_lang_es, "es")
}
