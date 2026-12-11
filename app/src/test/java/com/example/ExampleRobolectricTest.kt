package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyUsageEntity
import com.example.domain.IslandEconomy
import com.example.domain.IsleDate
import com.example.domain.StreakCalculator
import com.example.domain.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `app name is Build and manifest is strictly offline`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Build", context.getString(R.string.app_name))

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
        assertFalse("INTERNET permission must not be present", perms.contains("android.permission.INTERNET"))
        assertFalse("QUERY_ALL_PACKAGES must not be present", perms.contains("android.permission.QUERY_ALL_PACKAGES"))
        assertEquals(false, (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0)
    }

    @Test
    fun `daily energy starts at 100 and reaches 0 at goal`() {
        assertEquals(100, IslandEconomy.calculateDailyEnergy(usedMinutes = 0, goalMinutes = 180))
        assertEquals(50, IslandEconomy.calculateDailyEnergy(usedMinutes = 90, goalMinutes = 180))
        assertEquals(0, IslandEconomy.calculateDailyEnergy(usedMinutes = 180, goalMinutes = 180))
        assertEquals(0, IslandEconomy.calculateDailyEnergy(usedMinutes = 240, goalMinutes = 180))
    }

    @Test
    fun `coins reward base plus streak bonus and weather turns cloudy over goal`() {
        assertEquals(10, IslandEconomy.calculateCoinsForUnderGoal(streakAfterDay = 1))
        assertEquals(18, IslandEconomy.calculateCoinsForUnderGoal(streakAfterDay = 5))
        assertEquals(WeatherState.SUNNY, IslandEconomy.resolveWeather(45, 180, isVacation = false))
        assertEquals(WeatherState.CLOUDY, IslandEconomy.resolveWeather(210, 180, isVacation = false))
        assertEquals(WeatherState.VACATION, IslandEconomy.resolveWeather(250, 180, isVacation = true))
    }

    @Test
    fun `vacation mode preserves streak without breaking`() {
        val today = IsleDate(2026, 11, 23)
        val records = listOf(
            DailyUsageEntity(today.minusDays(3).toIso(), 80, 180, 56, 10, true, false, true),
            DailyUsageEntity(today.minusDays(2).toIso(), 190, 180, 0, 0, false, true, true),
            DailyUsageEntity(today.minusDays(1).toIso(), 70, 180, 61, 12, true, false, true),
            DailyUsageEntity(today.toIso(), 60, 180, 67, 0, true, false, false) // unfinished today excluded
        )
        val summary = StreakCalculator.calculate(records, today = today, vacationActiveToday = false)
        assertEquals(2, summary.currentStreak)
        assertEquals(2, summary.bestStreak)
    }
}
