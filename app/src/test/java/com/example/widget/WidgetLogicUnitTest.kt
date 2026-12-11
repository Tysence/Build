package com.example.widget

import com.example.data.local.DailyUsageEntity
import com.example.data.local.FocusSessionEntity
import com.example.data.local.IslePrefsState
import com.example.domain.IsleDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WidgetLogicUnitTest {

    @Test
    fun formattersFormatScreenTimeAndFocusCompact() {
        assertEquals("0m", WidgetFormatters.formatScreenTimeCompact(0))
        assertEquals("49m", WidgetFormatters.formatScreenTimeCompact(49))
        assertEquals("2h", WidgetFormatters.formatScreenTimeCompact(120))
        assertEquals("2h 15m", WidgetFormatters.formatScreenTimeCompact(135))

        assertEquals("0m", WidgetFormatters.formatFocusCompact(0))
        assertEquals("45s", WidgetFormatters.formatFocusCompact(45))
        assertEquals("49m", WidgetFormatters.formatFocusCompact(49 * 60))
        assertEquals("1h 30m", WidgetFormatters.formatFocusCompact(90 * 60))
    }

    @Test
    fun resolveWidgetThemeRespectsSystemThemeLuminanceAndOpacity() {
        val darkDefault = WidgetCustomization.defaultFor(BuildWidgetType.DAILY_ACTIVITY)
        val resolvedDark = resolveWidgetTheme(darkDefault, systemIsDark = false)
        assertTrue(resolvedDark.isDarkSurface)
        assertEquals(0xFF, (resolvedDark.containerArgb ushr 24) and 0xFF)

        val lightCustom = darkDefault.copy(
            backgroundColorArgb = 0xFFF2F2F5.toInt(),
            opacityPercent = 50
        )
        val resolvedLight = resolveWidgetTheme(lightCustom, systemIsDark = true)
        assertFalse(resolvedLight.isDarkSurface)
        val alpha = (resolvedLight.containerArgb ushr 24) and 0xFF
        assertTrue(alpha in 126..129)

        val followSystem = darkDefault.copy(followSystemTheme = true)
        assertFalse(resolveWidgetTheme(followSystem, systemIsDark = false).isDarkSurface)
        assertTrue(resolveWidgetTheme(followSystem, systemIsDark = true).isDarkSurface)

        val focusZeroOpacity = WidgetCustomization.defaultFor(BuildWidgetType.FOCUS_TIME).copy(
            opacityPercent = 0,
            backgroundColorArgb = 0xFFFFFFFF.toInt()
        )
        val resolvedFocusTransparent = resolveWidgetTheme(focusZeroOpacity, systemIsDark = true)
        assertEquals(0x00000000, resolvedFocusTransparent.containerArgb)
        assertEquals(androidx.compose.ui.graphics.Color.Transparent, resolvedFocusTransparent.containerColor)

        val focusNegativeOpacityImage = focusZeroOpacity.copy(
            opacityPercent = -10,
            backgroundMode = WidgetBackgroundMode.IMAGE,
            backgroundImagePath = "/tmp/sample.jpg"
        )
        val resolvedFocusNeg = resolveWidgetTheme(focusNegativeOpacityImage, systemIsDark = false)
        assertEquals(0x00000000, resolvedFocusNeg.containerArgb)
        assertFalse(resolvedFocusNeg.hasBackgroundImage)
    }

    @Test
    fun buildSnapshotComputesDailyProgressFocusBarsAndActivityHeatmap() {
        val today = IsleDate(2026, 12, 9)
        val yesterday = today.minusDays(1)
        val twoDaysAgo = today.minusDays(2)

        val prefs = IslePrefsState(
            dailyGoalMinutes = 180,
            weekStartsMonday = true,
            vacationMode = false
        )

        val history = listOf(
            DailyUsageEntity(
                dateIso = twoDaysAgo.toIso(),
                screenTimeMinutes = 90,
                goalMinutes = 180,
                energyRemaining = 50,
                coinsEarned = 20,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = true
            ),
            DailyUsageEntity(
                dateIso = yesterday.toIso(),
                screenTimeMinutes = 140,
                goalMinutes = 180,
                energyRemaining = 22,
                coinsEarned = 15,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = true
            ),
            DailyUsageEntity(
                dateIso = today.toIso(),
                screenTimeMinutes = 110,
                goalMinutes = 180,
                energyRemaining = 39,
                coinsEarned = 0,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = false
            )
        )

        val focusSessions = listOf(
            FocusSessionEntity(
                id = 1L,
                dateIso = yesterday.toIso(),
                sessionName = "Study",
                startedAtMs = 1_000L,
                endedAtMs = 2_941_000L,
                plannedSeconds = 49 * 60,
                durationSeconds = 49 * 60,
                completed = true
            ),
            FocusSessionEntity(
                id = 2L,
                dateIso = today.toIso(),
                sessionName = "Deep Work",
                startedAtMs = 1_000L,
                endedAtMs = 1_501_000L,
                plannedSeconds = 25 * 60,
                durationSeconds = 25 * 60,
                completed = true
            )
        )

        val allSnapshot = WidgetDataLoader.buildSnapshotFromData(
            prefs = prefs,
            history = history,
            focusSessions = focusSessions,
            today = today,
            todayScreenTimeMinutes = 110,
            topAppLabel = "Notes",
            topAppMinutes = 45,
            hasUsagePermission = true,
            activityFilter = ActivityFilterMode.DAILY_LIMIT,
            focusSessionFilter = "",
            activityWeeks = 18,
            locale = Locale.US
        )

        assertEquals(110, allSnapshot.todayScreenTimeMinutes)
        assertEquals(180, allSnapshot.dailyLimitMinutes)
        assertEquals(25 * 60, allSnapshot.focusTodaySeconds)
        assertEquals((49 + 25) * 60, allSnapshot.focusWeekSeconds)
        assertEquals(7, allSnapshot.focusLast7Days.size)
        assertTrue(allSnapshot.focusLast7Days.last().isToday)
        assertEquals(25 * 60, allSnapshot.focusLast7Days.last().seconds)
        assertEquals(18 * 7, allSnapshot.activityCells.size)
        assertEquals(1, allSnapshot.activityCells.count { it.isToday })

        val yesterdayCell = allSnapshot.activityCells.first { it.dateIso == yesterday.toIso() }
        val twoDaysAgoCell = allSnapshot.activityCells.first { it.dateIso == twoDaysAgo.toIso() }
        assertTrue("Yesterday under daily limit should be completed (>=2)", yesterdayCell.level >= 2)
        assertTrue("Two days ago well under daily limit should be high level", twoDaysAgoCell.level >= 2)

        // Filter focus widget to only "Study"
        val studySnapshot = WidgetDataLoader.buildSnapshotFromData(
            prefs = prefs,
            history = history,
            focusSessions = focusSessions,
            today = today,
            todayScreenTimeMinutes = 110,
            focusSessionFilter = "Study",
            activityWeeks = 18,
            locale = Locale.US
        )
        assertEquals(0, studySnapshot.focusTodaySeconds)
        assertEquals(49 * 60, studySnapshot.focusWeekSeconds)
        assertEquals("Study", studySnapshot.latestFocusSessionName)
    }
}
