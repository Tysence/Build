package com.example

import com.example.data.local.AppUsageSlice
import com.example.data.usage.LiveUsageClock
import com.example.data.usage.LiveUsageEngine
import com.example.data.usage.LiveUsageSnapshotReader
import com.example.data.usage.LiveUsageSweep
import com.example.data.usage.RawUsageEvent
import com.example.data.usage.ScreenTimeCalculator
import com.example.data.usage.SystemDailyBucket
import com.example.data.usage.UsageEventKind
import com.example.domain.IsleDate
import com.example.domain.VacationPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ScreenTimeMeasurementTest {

    private fun tzMillis(
        tz: TimeZone,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0
    ): Long = Calendar.getInstance(tz).apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, second)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        tzMillis(TimeZone.getTimeZone("UTC"), year, month, day, hour, minute, second)

    @Test
    fun systemDailyHandlesOemTimestampDriftStraddlingBoundariesDuplicatesAndDstDayCap() {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        // Spring-forward 23-hour day (2026-03-08)
        val springDate = IsleDate(2026, 3, 8)
        val (dayStart, dayEnd) = springDate.dayWindowMillis(dayStartHour = 0, timeZone = nyTz)
        val daySpan = dayEnd - dayStart
        assertEquals(23L * 3_600_000L, daySpan)

        val buckets = listOf(
            // Yesterday's bucket that leaked 3 seconds past midnight -> majority in yesterday -> REJECTED
            SystemDailyBucket(
                packageName = "com.prev.app",
                firstTimeStampMs = dayStart - 24L * 3_600_000L,
                lastTimeStampMs = dayStart + 3_000L,
                totalTimeInForegroundMs = 3_600_000L
            ),
            // Tomorrow's bucket starting 5 seconds before dayEnd -> majority in tomorrow -> REJECTED
            SystemDailyBucket(
                packageName = "com.next.app",
                firstTimeStampMs = dayEnd - 5_000L,
                lastTimeStampMs = dayEnd + 24L * 3_600_000L,
                totalTimeInForegroundMs = 1_800_000L
            ),
            // OEM drift bucket starting 10 min before dayStart and ending 10 min before dayEnd -> >50% overlap -> ACCEPTED
            SystemDailyBucket(
                packageName = "com.oem.drift",
                firstTimeStampMs = dayStart - 600_000L,
                lastTimeStampMs = dayEnd - 600_000L,
                totalTimeInForegroundMs = 1_200_000L
            ),
            // Mid-day boot bucket starting at 08:15 -> fully inside day -> ACCEPTED
            SystemDailyBucket(
                packageName = "com.morning.app",
                firstTimeStampMs = dayStart + 8L * 3_600_000L + 15L * 60_000L,
                lastTimeStampMs = dayStart + 14L * 3_600_000L,
                totalTimeInForegroundMs = 900_000L
            ),
            // Exact duplicate of com.morning.app -> DEDUPLICATED
            SystemDailyBucket(
                packageName = "com.morning.app",
                firstTimeStampMs = dayStart + 8L * 3_600_000L + 15L * 60_000L,
                lastTimeStampMs = dayStart + 14L * 3_600_000L,
                totalTimeInForegroundMs = 900_000L
            ),
            // Corrupted OEM bucket claiming 30 hours on a 23h DST day -> CAPPED to 23h
            SystemDailyBucket(
                packageName = "com.corrupt.app",
                firstTimeStampMs = dayStart,
                lastTimeStampMs = dayEnd,
                totalTimeInForegroundMs = 30L * 3_600_000L
            )
        )

        val result = ScreenTimeCalculator.calculateFromSystemDaily(
            buckets = buckets,
            dayStartMs = dayStart,
            alwaysExcludedPackages = setOf("com.android.systemui"),
            userExcludedPackages = setOf("com.corrupt.app"),
            dayEndMs = dayEnd
        )

        assertNull(result.durationMillisByPackage["com.prev.app"])
        assertNull(result.durationMillisByPackage["com.next.app"])
        assertEquals(1_200_000L, result.durationMillisByPackage["com.oem.drift"])
        assertEquals(900_000L, result.durationMillisByPackage["com.morning.app"])
        assertEquals(daySpan, result.durationMillisByPackage["com.corrupt.app"])
        assertEquals(2_100_000L, result.countedTotalMillis)
        assertEquals(daySpan, result.allAppsTotalMillis)
    }

    @Test
    fun eventsHandlesMissingPauseOnAppSwitchAndHomeLauncherReturnWithoutLeaking() {
        val dayStart = utcMillis(2026, 12, 1, 0, 0)
        val dayEnd = utcMillis(2026, 12, 2, 0, 0)
        val launcher = "com.google.android.apps.nexuslauncher"
        val systemUi = "com.android.systemui"

        val events = listOf(
            // App A resumes at 09:00; its ACTIVITY_PAUSED is dropped!
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L),
            // Transient SystemUI shade at 09:05 must NOT prematurely kill App A
            RawUsageEvent(systemUi, "Shade", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L + 5L * 60_000L),
            // User switches directly to App B at 09:10 -> closes App A cleanly at 09:10 (10 min)
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L + 10L * 60_000L),
            // Duplicate ACTIVITY_RESUMED for App B at exact same ts -> ignored
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L + 10L * 60_000L),
            // User presses Home at 09:25 (App B's PAUSED was dropped!) -> launcher resume closes App B (15 min)
            RawUsageEvent(launcher, "Home", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L + 25L * 60_000L)
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true,
            apiLevel = 28
        )

        assertEquals(10L * 60_000L, result.durationMillisByPackage["com.app.a"])
        assertEquals(15L * 60_000L, result.durationMillisByPackage["com.app.b"])
        assertNull(result.durationMillisByPackage[launcher])
        assertNull(result.durationMillisByPackage[systemUi])
        assertEquals(25L * 60_000L, result.countedTotalMillis)
        assertTrue(result.activeForegroundPackages.isEmpty())
    }

    @Test
    fun eventsDiscardsStaleSessionsOnCrashRebootAndDroppedScreenOffAndHandlesEmptyClassAndDestroyed() {
        val dayStart = utcMillis(2026, 12, 1, 0, 0)
        val dayEnd = utcMillis(2026, 12, 2, 0, 0)

        val events = listOf(
            // 1. App opens at 01:00, battery dies without DEVICE_SHUTDOWN, phone boots at 07:00 -> 0 ms credited!
            RawUsageEvent("com.crash.app", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 1L * 3_600_000L),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_STARTUP, dayStart + 7L * 3_600_000L),

            // 2. App opens at 08:00, SCREEN_NON_INTERACTIVE is dropped, phone wakes at 10:00 -> stale session discarded!
            RawUsageEvent("com.sleep.app", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 8L * 3_600_000L),
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, dayStart + 10L * 3_600_000L),

            // 3. Multi-activity app receives package-level empty-className PAUSED -> closes cleanly (12 min)
            RawUsageEvent("com.multi.app", "ActivityA", UsageEventKind.ACTIVITY_RESUMED, dayStart + 11L * 3_600_000L),
            RawUsageEvent("com.multi.app", "ActivityB", UsageEventKind.ACTIVITY_RESUMED, dayStart + 11L * 3_600_000L + 2L * 60_000L),
            RawUsageEvent("com.multi.app", "", UsageEventKind.ACTIVITY_PAUSED, dayStart + 11L * 3_600_000L + 12L * 60_000L),

            // 4. App closed via ACTIVITY_DESTROYED -> closes cleanly (8 min)
            RawUsageEvent("com.destroy.app", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 12L * 3_600_000L),
            RawUsageEvent("com.destroy.app", "Main", UsageEventKind.ACTIVITY_DESTROYED, dayStart + 12L * 3_600_000L + 8L * 60_000L)
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertNull(result.durationMillisByPackage["com.crash.app"])
        assertNull(result.durationMillisByPackage["com.sleep.app"])
        assertEquals(12L * 60_000L, result.durationMillisByPackage["com.multi.app"])
        assertEquals(8L * 60_000L, result.durationMillisByPackage["com.destroy.app"])
        assertEquals(20L * 60_000L, result.countedTotalMillis)
    }

    @Test
    fun eventsRecoversShortLeadingOrphanPauseRejectsLateSpuriousPauseAndDetectsPostWindowCrash() {
        val dayStart = utcMillis(2026, 12, 1, 0, 0)
        val dayEnd = utcMillis(2026, 12, 2, 0, 0)

        // Orphan PAUSED at 00:12 with no matching RESUMED in lookback -> MUST NOT fabricate usage!
        val leadingOrphan = ScreenTimeCalculator.calculate(
            events = listOf(
                RawUsageEvent("com.night.reader", "Read", UsageEventKind.ACTIVITY_PAUSED, dayStart + 12L * 60_000L)
            ),
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(0L, leadingOrphan.countedTotalMillis)

        // Late spurious PAUSED at 09:00 with no RESUMED -> must NOT fabricate 9 hours!
        val lateOrphan = ScreenTimeCalculator.calculate(
            events = listOf(
                RawUsageEvent("com.bg.app", "Main", UsageEventKind.ACTIVITY_PAUSED, dayStart + 9L * 3_600_000L)
            ),
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(0L, lateOrphan.countedTotalMillis)

        // App resumed at 22:00, battery died before midnight, DEVICE_STARTUP peeks at 00:10 next day ->
        // completed day must NOT credit dead time up to midnight!
        val postWindowCrash = ScreenTimeCalculator.calculate(
            events = listOf(
                RawUsageEvent("com.late.game", "Game", UsageEventKind.ACTIVITY_RESUMED, dayEnd - 2L * 3_600_000L),
                RawUsageEvent("android", "", UsageEventKind.DEVICE_STARTUP, dayEnd + 10L * 60_000L)
            ),
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(0L, postWindowCrash.countedTotalMillis)
    }

    @Test
    fun eventsCrossDayCustomStartHourSplitsAccuratelyWithoutDoubleCounting() {
        val tz = TimeZone.getTimeZone("UTC")
        val day1 = IsleDate(2026, 12, 1)
        val day2 = IsleDate(2026, 12, 2)
        val (d1Start, d1End) = day1.dayWindowMillis(dayStartHour = 4, timeZone = tz)
        val (d2Start, d2End) = day2.dayWindowMillis(dayStartHour = 4, timeZone = tz)
        assertEquals(d1End, d2Start)

        // Single 90-minute session crossing 04:00 AM boundary (03:15 AM -> 04:45 AM)
        val events = listOf(
            RawUsageEvent("com.study.app", "Main", UsageEventKind.ACTIVITY_RESUMED, d1End - 45L * 60_000L),
            RawUsageEvent("com.study.app", "Main", UsageEventKind.ACTIVITY_PAUSED, d2Start + 45L * 60_000L)
        )

        val r1 = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = d1Start,
            windowEndMs = d1End,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        val r2 = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = d2Start,
            windowEndMs = d2End,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )

        assertEquals(45L * 60_000L, r1.countedTotalMillis)
        assertEquals(45L * 60_000L, r2.countedTotalMillis)
        assertEquals(90L * 60_000L, r1.countedTotalMillis + r2.countedTotalMillis)
    }

    @Test
    fun eventsVisibleModeOverlappingAppsNeverDoubleCountTotalScreenTime() {
        val dayStart = utcMillis(2026, 12, 1, 0, 0)
        val dayEnd = utcMillis(2026, 12, 2, 0, 0)

        // Split-screen / visible overlap: A=[10:00, 10:20], B=[10:10, 10:30] -> union is 30 min, not 40!
        val events = listOf(
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 10L * 3_600_000L),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 10L * 3_600_000L + 10L * 60_000L),
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_STOPPED, dayStart + 10L * 3_600_000L + 20L * 60_000L),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_STOPPED, dayStart + 10L * 3_600_000L + 30L * 60_000L)
        )

        val visible = ScreenTimeCalculator.calculateVisible(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(20L * 60_000L, visible.durationMillisByPackage["com.app.a"])
        assertEquals(20L * 60_000L, visible.durationMillisByPackage["com.app.b"])
        assertEquals(30L * 60_000L, visible.countedTotalMillis)
        assertEquals(30L * 60_000L, visible.allAppsTotalMillis)
    }

    @Test
    fun digitalWellbeingReferenceDayTraceMatchesExpectedTotalsExactly() {
        val dayStart = utcMillis(2026, 12, 3, 0, 0)
        val dayEnd = utcMillis(2026, 12, 4, 0, 0)
        val launcher = "com.google.android.apps.nexuslauncher"
        val systemUi = "com.android.systemui"
        val maps = "com.google.android.apps.maps"

        // Realistic out-of-order + duplicate trace simulating a full day compared against Digital Wellbeing:
        // - Reading app crossed midnight: 23:45 -> 00:10 = 10m 00s (counted)
        // - Browser multi-activity: 08:00:00 -> 08:14:25 = 14m 25s (counted)
        // - Quick glance messaging: 09:00:00 -> 09:00:20 = 20s (counted, <30s kept in ms sum)
        // - Quick glance notes: 09:05:00 -> 09:05:25 = 25s (counted, <30s kept in ms sum)
        // - Maps navigation (user excluded): 10:00 -> 10:30 = 30m 00s (in allApps, NOT counted)
        // - Build itself: 12:00:00 -> 12:05:15 = 5m 15s (counted)
        // - Social app locked by keyguard: 14:00:00 -> 14:19:35 = 19m 35s (counted)
        // Expected counted sum = 10:00 + 14:25 + 0:20 + 0:25 + 5:15 + 19:35 = 50m 00s (3_000_000 ms)
        val events = listOf(
            RawUsageEvent("com.reader", "Book", UsageEventKind.ACTIVITY_RESUMED, dayStart - 15L * 60_000L),
            RawUsageEvent("com.reader", "Book", UsageEventKind.ACTIVITY_PAUSED, dayStart + 10L * 60_000L),
            RawUsageEvent(launcher, "Home", UsageEventKind.ACTIVITY_RESUMED, dayStart + 10L * 60_000L),
            RawUsageEvent("com.browser", "Tab", UsageEventKind.ACTIVITY_RESUMED, dayStart + 8L * 3_600_000L),
            RawUsageEvent("com.browser", "Settings", UsageEventKind.ACTIVITY_RESUMED, dayStart + 8L * 3_600_000L + 600_000L),
            RawUsageEvent("com.browser", "Tab", UsageEventKind.ACTIVITY_PAUSED, dayStart + 8L * 3_600_000L + 601_000L),
            RawUsageEvent("com.browser", "Settings", UsageEventKind.ACTIVITY_PAUSED, dayStart + 8L * 3_600_000L + 865_000L),
            RawUsageEvent("com.chat", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L),
            RawUsageEvent("com.chat", "Main", UsageEventKind.ACTIVITY_PAUSED, dayStart + 9L * 3_600_000L + 20_000L),
            RawUsageEvent("com.notes", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 9L * 3_600_000L + 300_000L),
            RawUsageEvent("com.notes", "Main", UsageEventKind.ACTIVITY_PAUSED, dayStart + 9L * 3_600_000L + 325_000L),
            RawUsageEvent(maps, "Nav", UsageEventKind.ACTIVITY_RESUMED, dayStart + 10L * 3_600_000L),
            RawUsageEvent(maps, "Nav", UsageEventKind.ACTIVITY_PAUSED, dayStart + 10L * 3_600_000L + 1_800_000L),
            RawUsageEvent("com.aistudio.isle", "MainActivity", UsageEventKind.ACTIVITY_RESUMED, dayStart + 12L * 3_600_000L),
            RawUsageEvent("com.aistudio.isle", "MainActivity", UsageEventKind.ACTIVITY_PAUSED, dayStart + 12L * 3_600_000L + 315_000L),
            RawUsageEvent("com.social", "Feed", UsageEventKind.ACTIVITY_RESUMED, dayStart + 14L * 3_600_000L),
            RawUsageEvent("android", "", UsageEventKind.KEYGUARD_SHOWN, dayStart + 14L * 3_600_000L + 1_175_000L)
        ).reversed() // Deliberately reversed to verify sorting stability

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = setOf(maps),
            closeOpenSessionsAtWindowEnd = true
        )

        assertEquals(3_000_000L, result.countedTotalMillis)
        assertEquals(50, result.countedTotalMinutes)
        assertEquals(4_800_000L, result.allAppsTotalMillis)
        assertEquals(20_000L, result.durationMillisByPackage["com.chat"])
        assertEquals(25_000L, result.durationMillisByPackage["com.notes"])
        assertEquals(1_800_000L, result.durationMillisByPackage[maps])
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun liveUsageEngineDoesNotCountOnLockScreenAndHandlesMidnightRolloverWithoutLeakingYesterday() =
        runTest {
            val ownPkg = "com.aistudio.isle.vxmrtk"
            val day1 = IsleDate(2026, 12, 4)
            val day2 = IsleDate(2026, 12, 5)
            val tz = TimeZone.getTimeZone("UTC")
            val (d1Start, d1End) = day1.dayWindowMillis(0, tz)
            val (d2Start, d2End) = day2.dayWindowMillis(0, tz)

            // Start 10 seconds before midnight (23:59:50)
            val startWall = d1End - 10_000L
            val startElapsed = 500_000L
            var screenOn = true
            var unlocked = false // Screen is ON at the lock screen (Keyguard locked)!
            val rolloverEvents = mutableListOf<Pair<IsleDate, IsleDate>>()

            val clock = object : LiveUsageClock {
                override fun elapsedRealtimeMillis(): Long = startElapsed + testScheduler.currentTime
                override fun isScreenInteractive(): Boolean = screenOn
                override fun isDeviceUnlocked(): Boolean = unlocked
                override fun wallTimeMillis(): Long = startWall + testScheduler.currentTime
            }

            val reader = object : LiveUsageSnapshotReader {
                override fun invalidateCache() = Unit
                override suspend fun readTodaySweep(forceRefresh: Boolean): LiveUsageSweep {
                    val nowWall = clock.wallTimeMillis()
                    val nowElapsed = clock.elapsedRealtimeMillis()
                    return if (nowWall < d2Start) {
                        LiveUsageSweep(
                            totalCountedMillis = 600_000L,
                            durationMillisByPackage = mapOf("com.video.app" to 600_000L),
                            activeForegroundPackages = emptySet(),
                            appSlices = emptyList(),
                            excludedPackages = emptySet(),
                            logicalDate = day1,
                            capturedAtElapsed = nowElapsed,
                            hasUsagePermission = true,
                            dayStartWallMs = d1Start,
                            dayEndWallMs = d1End
                        )
                    } else {
                        LiveUsageSweep(
                            totalCountedMillis = 0L,
                            durationMillisByPackage = emptyMap(),
                            activeForegroundPackages = emptySet(),
                            appSlices = emptyList(),
                            excludedPackages = emptySet(),
                            logicalDate = day2,
                            capturedAtElapsed = nowElapsed,
                            hasUsagePermission = true,
                            dayStartWallMs = d2Start,
                            dayEndWallMs = d2End
                        )
                    }
                }

                override fun rebuildAppSlices(
                    perPackageMillis: Map<String, Long>,
                    excludedPackages: Set<String>,
                    fallbackSlices: List<AppUsageSlice>
                ) = fallbackSlices
            }

            val engine = LiveUsageEngine(
                ownPackage = ownPkg,
                reader = reader,
                clock = clock,
                scope = backgroundScope,
                onLogicalDateChanged = { prev, next -> rolloverEvents.add(prev to next) }
            )

            // 1. Resume while screen is ON but LOCKED -> must NOT tick or report screenInteractive=true
            engine.onAppResumed()
            testScheduler.runCurrent()
            assertFalse(engine.liveUsage.value.screenInteractive)
            assertEquals(600_000L, engine.liveUsage.value.totalMillis)

            testScheduler.advanceTimeBy(4_000L); testScheduler.runCurrent()
            // Still locked at 23:59:54 -> total MUST remain 600_000L (0 locked time added!)
            assertEquals(600_000L, engine.liveUsage.value.totalMillis)
            assertEquals(600_000L, engine.currentPackageUsedMillis("com.video.app", foregroundSessionStartElapsedMs = startElapsed))

            // 2. User unlocks (USER_PRESENT) at 23:59:54 -> ticks cleanly for remaining 6s of Day 1
            unlocked = true
            engine.onWindowOrScreenEvent(foregroundPackage = ownPkg, screenInteractive = true)
            testScheduler.runCurrent()
            assertTrue(engine.liveUsage.value.screenInteractive)

            testScheduler.advanceTimeBy(3_000L); testScheduler.runCurrent()
            assertEquals(603_000L, engine.liveUsage.value.totalMillis)

            // 3. Advance 5 more seconds -> crosses midnight (now 00:00:02 on Day 2)!
            // Must roll over to Day 2, notify callback, and NOT leak Day 1's resumedAt into Day 2!
            testScheduler.advanceTimeBy(5_000L); testScheduler.runCurrent()
            assertEquals(day2, engine.liveUsage.value.logicalDate)
            assertEquals(listOf(day1 to day2), rolloverEvents)
            // Elapsed into Day 2 is 2 seconds -> must be <= 2_000L (never includes Day 1's 6s!)
            assertTrue(
                "Expected <= 2_000L after midnight rollover, was ${engine.liveUsage.value.totalMillis}",
                engine.liveUsage.value.totalMillis in 0L..2_000L
            )

            // 4. Advance 3 more seconds on Day 2 (now 00:00:05) -> total is <= 5_000L
            testScheduler.advanceTimeBy(3_000L); testScheduler.runCurrent()
            assertTrue(
                "Expected <= 5_000L at 00:00:05, was ${engine.liveUsage.value.totalMillis}",
                engine.liveUsage.value.totalMillis in 3_000L..5_000L
            )

            engine.onAppPaused()
        }

    @Test
    fun isleDateDaysBetweenAndVacationPolicyTimezoneAreExactAcrossDstAndZones() {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val tokyoTz = TimeZone.getTimeZone("Asia/Tokyo")

        // Across spring-forward and fall-back DST transitions
        assertEquals(1, IsleDate.daysBetween(IsleDate(2026, 3, 7), IsleDate(2026, 3, 8)))
        assertEquals(1, IsleDate.daysBetween(IsleDate(2026, 3, 8), IsleDate(2026, 3, 9)))
        assertEquals(1, IsleDate.daysBetween(IsleDate(2026, 10, 31), IsleDate(2026, 11, 1)))
        assertEquals(1, IsleDate.daysBetween(IsleDate(2026, 11, 1), IsleDate(2026, 11, 2)))
        assertEquals(366, IsleDate.daysBetween(IsleDate(2024, 1, 1), IsleDate(2025, 1, 1)))

        // Same instant is Dec 5 02:30 in Tokyo (before dayStartHour=4 -> logical Dec 4)
        // and Dec 4 12:30 in New York (after dayStartHour=4 -> logical Dec 4)
        val instant = tzMillis(tokyoTz, 2026, 12, 5, 2, 30)
        assertEquals(IsleDate(2026, 12, 4), VacationPolicy.logicalDateFor(instant, dayStartHour = 4, timeZone = tokyoTz))
        assertEquals(IsleDate(2026, 12, 4), VacationPolicy.logicalDateFor(instant, dayStartHour = 4, timeZone = nyTz))

        // At 04:00 in Tokyo, Tokyo advances to logical Dec 5 while NY is still Dec 4 14:00
        val instantTokyo4am = tzMillis(tokyoTz, 2026, 12, 5, 4, 0)
        assertEquals(IsleDate(2026, 12, 5), VacationPolicy.logicalDateFor(instantTokyo4am, dayStartHour = 4, timeZone = tokyoTz))
        assertEquals(IsleDate(2026, 12, 4), VacationPolicy.logicalDateFor(instantTokyo4am, dayStartHour = 4, timeZone = nyTz))
    }
}
