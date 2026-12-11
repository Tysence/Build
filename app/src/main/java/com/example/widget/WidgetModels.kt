package com.example.widget

import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

enum class BuildWidgetType {
    DAILY_PROGRESS,
    FOCUS_TIME,
    DAILY_ACTIVITY
}

enum class WidgetContentStyle {
    CLASSIC,
    CARD
}

enum class WidgetBackgroundMode {
    COLOR,
    IMAGE
}

enum class ActivityFilterMode {
    DAILY_LIMIT,
    PERFECT_DAYS,
    FOCUS_SESSIONS,
    ALL_CALM_DAYS
}

data class WidgetCustomization(
    val widgetType: BuildWidgetType,
    val contentStyle: WidgetContentStyle = WidgetContentStyle.CLASSIC,
    val activityFilter: ActivityFilterMode = ActivityFilterMode.DAILY_LIMIT,
    val focusSessionFilter: String = "",
    val dotColorArgb: Int = defaultDotColorFor(widgetType),
    val backgroundMode: WidgetBackgroundMode = WidgetBackgroundMode.COLOR,
    val backgroundColorArgb: Int = DEFAULT_BG_COLOR_ARGB,
    val backgroundImagePath: String = "",
    val followSystemTheme: Boolean = false,
    val opacityPercent: Int = 100,
    val showBorder: Boolean = widgetType == BuildWidgetType.FOCUS_TIME
) {
    companion object {
        const val DEFAULT_BG_COLOR_ARGB: Int = 0xFF141416.toInt()
        const val DEFAULT_LIGHT_BG_COLOR_ARGB: Int = 0xFFF5F5F8.toInt()

        fun defaultDotColorFor(type: BuildWidgetType): Int = when (type) {
            BuildWidgetType.DAILY_PROGRESS -> 0xFF8B6BFF.toInt()
            BuildWidgetType.FOCUS_TIME -> 0xFFA2E070.toInt()
            BuildWidgetType.DAILY_ACTIVITY -> 0xFF39C16C.toInt()
        }

        fun defaultFor(type: BuildWidgetType): WidgetCustomization = WidgetCustomization(
            widgetType = type,
            contentStyle = WidgetContentStyle.CLASSIC,
            activityFilter = ActivityFilterMode.DAILY_LIMIT,
            focusSessionFilter = "",
            dotColorArgb = defaultDotColorFor(type),
            backgroundMode = WidgetBackgroundMode.COLOR,
            backgroundColorArgb = DEFAULT_BG_COLOR_ARGB,
            backgroundImagePath = "",
            followSystemTheme = false,
            opacityPercent = 100,
            showBorder = type == BuildWidgetType.FOCUS_TIME
        )
    }
}

data class AllWidgetCustomizations(
    val dailyProgress: WidgetCustomization = WidgetCustomization.defaultFor(BuildWidgetType.DAILY_PROGRESS),
    val focusTime: WidgetCustomization = WidgetCustomization.defaultFor(BuildWidgetType.FOCUS_TIME),
    val dailyActivity: WidgetCustomization = WidgetCustomization.defaultFor(BuildWidgetType.DAILY_ACTIVITY)
) {
    operator fun get(type: BuildWidgetType): WidgetCustomization = when (type) {
        BuildWidgetType.DAILY_PROGRESS -> dailyProgress
        BuildWidgetType.FOCUS_TIME -> focusTime
        BuildWidgetType.DAILY_ACTIVITY -> dailyActivity
    }
}

data class FocusWidgetDayBar(
    val dateIso: String,
    val dayLetter: String,
    val seconds: Int,
    val isToday: Boolean
)

data class ActivityDayCell(
    val dateIso: String,
    val columnIndex: Int,
    val rowIndex: Int,
    val level: Int, // 0 = empty, 1 = partial/low, 2 = completed, 3 = perfect/high
    val isToday: Boolean,
    val isFuture: Boolean,
    val monthLabel: String? = null
)

data class WidgetSnapshotData(
    val todayIso: String = "",
    val todayScreenTimeMinutes: Int = 0,
    val dailyLimitMinutes: Int = 180,
    val isVacationToday: Boolean = false,
    val energyRemaining: Int = 100,
    val currentStreakDays: Int = 0,
    val topAppLabel: String = "",
    val topAppMinutes: Int = 0,
    val hasUsagePermission: Boolean = true,
    val focusTodaySeconds: Int = 0,
    val focusWeekSeconds: Int = 0,
    val focusMonthSeconds: Int = 0,
    val focusStreakDays: Int = 0,
    val latestFocusSessionName: String = "",
    val recentFocusSessionNames: List<String> = emptyList(),
    val focusLast7Days: List<FocusWidgetDayBar> = emptyList(),
    val activityCells: List<ActivityDayCell> = emptyList(),
    val activityCompletedCount: Int = 0
)

/**
 * Exact 14-swatch background & dot color palettes matching the Customize Widget reference screens.
 */
object WidgetPalettes {
    val backgroundSwatches: List<Int> = listOf(
        0xFF111113.toInt(),
        0xFF1D1D22.toInt(),
        0xFF3E3E47.toInt(),
        0xFFF2F2F5.toInt(),
        0xFF8B6BFF.toInt(),
        0xFF2196F3.toInt(),
        0xFF00BCD4.toInt(),
        0xFF009688.toInt(),
        0xFF4CAF50.toInt(),
        0xFFFFC107.toInt(),
        0xFFFF9800.toInt(),
        0xFFFF5722.toInt(),
        0xFFE91E63.toInt(),
        0xFF607D8B.toInt()
    )

    val dotSwatches: List<Int> = listOf(
        0xFF1A1A1E.toInt(),
        0xFF2B2B32.toInt(),
        0xFF4A4A55.toInt(),
        0xFFF2F2F5.toInt(),
        0xFF8B6BFF.toInt(),
        0xFF2196F3.toInt(),
        0xFF00BCD4.toInt(),
        0xFF009688.toInt(),
        0xFF39C16C.toInt(),
        0xFFFFC107.toInt(),
        0xFFFF9800.toInt(),
        0xFFFF5722.toInt(),
        0xFFE91E63.toInt(),
        0xFF607D8B.toInt()
    )

    val customColorExtras: List<Int> = listOf(
        0xFF0F172A.toInt(),
        0xFF1E1B4B.toInt(),
        0xFF132A13.toInt(),
        0xFF2D1B2E.toInt(),
        0xFF2A1810.toInt(),
        0xFF0B2545.toInt(),
        0xFFA2E070.toInt(),
        0xFF38BDF8.toInt(),
        0xFFF472B6.toInt(),
        0xFFFBBF24.toInt(),
        0xFFC084FC.toInt(),
        0xFF34D399.toInt()
    )
}

object WidgetFormatters {
    fun formatScreenTimeCompact(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours == 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }

    fun formatFocusCompact(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        if (safe == 0) return "0m"
        if (safe < 60) return "${safe}s"
        val totalMins = safe / 60
        val hours = totalMins / 60
        val mins = totalMins % 60
        return when {
            hours == 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }
}

data class ResolvedWidgetTheme(
    val containerColor: Color,
    val containerArgb: Int,
    val borderColor: Color,
    val borderArgb: Int,
    val primaryTextColor: Color,
    val secondaryTextColor: Color,
    val mutedTrackColor: Color,
    val mutedTrackArgb: Int,
    val accentColor: Color,
    val accentArgb: Int,
    val isDarkSurface: Boolean,
    val hasBackgroundImage: Boolean
)

fun resolveWidgetTheme(
    customization: WidgetCustomization,
    systemIsDark: Boolean
): ResolvedWidgetTheme {
    val hasImage = customization.backgroundMode == WidgetBackgroundMode.IMAGE &&
        customization.backgroundImagePath.isNotBlank()
    val alphaFraction = (customization.opacityPercent.coerceIn(0, 100) / 100f)
    val hasVisibleImage = hasImage && alphaFraction > 0f

    val baseBgArgb = when {
        customization.followSystemTheme -> {
            if (systemIsDark) WidgetCustomization.DEFAULT_BG_COLOR_ARGB
            else WidgetCustomization.DEFAULT_LIGHT_BG_COLOR_ARGB
        }
        else -> customization.backgroundColorArgb
    }

    val isDarkSurface = if (hasVisibleImage) {
        true
    } else if (alphaFraction < 0.35f) {
        systemIsDark
    } else {
        !isArgbLight(baseBgArgb)
    }

    val finalAlpha = (alphaFraction * 255f).roundToInt().coerceIn(0, 255)
    val containerArgb = if (finalAlpha == 0) {
        0x00000000
    } else {
        (finalAlpha shl 24) or (baseBgArgb and 0x00FFFFFF)
    }

    val primaryText = if (isDarkSurface) Color(0xFFF5F5F7) else Color(0xFF141418)
    val secondaryText = if (isDarkSurface) Color(0xFFB5B7C2) else Color(0xFF555866)
    val mutedTrackArgb = if (isDarkSurface) 0xFF282A33.toInt() else 0xFFE2E4EC.toInt()
    val borderArgb = if (isDarkSurface) 0x55FFFFFF else 0x33141418

    return ResolvedWidgetTheme(
        containerColor = if (finalAlpha == 0) Color.Transparent else Color(containerArgb),
        containerArgb = containerArgb,
        borderColor = Color(borderArgb),
        borderArgb = borderArgb,
        primaryTextColor = primaryText,
        secondaryTextColor = secondaryText,
        mutedTrackColor = Color(mutedTrackArgb),
        mutedTrackArgb = mutedTrackArgb,
        accentColor = Color(customization.dotColorArgb),
        accentArgb = customization.dotColorArgb,
        isDarkSurface = isDarkSurface,
        hasBackgroundImage = hasVisibleImage
    )
}

fun isArgbLight(argb: Int): Boolean {
    val r = ((argb ushr 16) and 0xFF) / 255.0
    val g = ((argb ushr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
    return luminance > 0.56
}
