package com.example

import com.example.data.local.AppUsageSlice
import com.example.data.usage.LiveUsageClock
import com.example.data.usage.LiveUsageEngine
import com.example.data.usage.LiveUsageSnapshotReader
import com.example.data.usage.LiveUsageSweep
import com.example.data.usage.MeasurementSource
import com.example.data.usage.RawUsageEvent
import com.example.data.usage.ScreenTimeCalculator
import com.example.data.usage.ScreenTimeSource
import com.example.data.usage.SystemDailyBucket
import com.example.data.usage.UsageEventKind
import com.example.domain.IsleDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Deterministic unit verification suite for the screen-time pipeline audit.
 * Every scenario uses fixed UTC timestamps, explicit RawUsageEvent / SystemDailyBucket inputs,
 * and exact millisecond assertions.
 */
class ScreenTimeAuditVerificationTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val launcher = "com.motorola.launcher3"
    private val systemUi = "com.android.systemui"
    private val ownPkg = "com.aistudio.isle.vxmrtk"

    private fun utcMs(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        ms: Int = 0
    ): Long = Calendar.getInstance(utc).apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, second)
        set(Calendar.MILLISECOND, ms)
    }.timeInMillis

    @Test
    fun scenario01_continuousUseSurvivesRedundantScreenInteractiveBroadcast() {
        val dayStart = utcMs(2026, 12, 8, 0, 0)
        val dayEnd = utcMs(2026, 12, 9, 0, 0)

        // Screen turns on at 09:00, app opens 09:00:05, redundant SCREEN_INTERACTIVE fires at 09:05:00
        // while screen was ALREADY interactive, app closes at 09:30:05 -> exact 30m (1_800_000 ms).
        val events = listOf(
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, utcMs(2026, 12, 8, 9, 0, 0)),
            RawUsageEvent("com.video.player", "Player", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 9, 0, 5)),
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, utcMs(2026, 12, 8, 9, 5, 0)),
            RawUsageEvent("com.video.player", "Player", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 9, 30, 5))
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )

        assertEquals(1_800_000L, result.durationMillisByPackage["com.video.player"])
        assertEquals(1_800_000L, result.countedTotalMillis)
        assertEquals(30, result.countedTotalMinutes)
    }

    @Test
    fun scenario02_rapidAppSwitchingTracksExactMillisecondsWithoutNegativeOrLostTime() {
        val dayStart = utcMs(2026, 12, 8, 0, 0)
        val dayEnd = utcMs(2026, 12, 9, 0, 0)
        val base = utcMs(2026, 12, 8, 10, 0, 0)

        // Rapid sequence: A=750ms, B=1_250ms, C=400ms, A=2_600ms, B=15_000ms -> total 20_000ms
        val events = listOf(
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_RESUMED, base),
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_PAUSED, base + 750L),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, base + 750L),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_PAUSED, base + 2_000L),
            RawUsageEvent("com.app.c", "Main", UsageEventKind.ACTIVITY_RESUMED, base + 2_000L),
            RawUsageEvent("com.app.c", "Main", UsageEventKind.ACTIVITY_PAUSED, base + 2_400L),
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_RESUMED, base + 2_400L),
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_PAUSED, base + 5_000L),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, base + 5_000L),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_PAUSED, base + 20_000L)
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )

        assertEquals(3_350L, result.durationMillisByPackage["com.app.a"])
        assertEquals(16_250L, result.durationMillisByPackage["com.app.b"])
        assertEquals(400L, result.durationMillisByPackage["com.app.c"])
        assertEquals(20_000L, result.countedTotalMillis)
        assertEquals(20_000L, result.durationMillisByPackage.values.sum())
    }

    @Test
    fun scenario03_lockAndUnlockClosesAtScreenOffAndHandlesUnlockJitterAndDroppedScreenOff() {
        val dayStart = utcMs(2026, 12, 8, 0, 0)
        val dayEnd = utcMs(2026, 12, 9, 0, 0)

        val events = listOf(
            // Session 1: 08:00 -> 08:10, closed cleanly by SCREEN_NON_INTERACTIVE (10m = 600_000ms)
            RawUsageEvent("com.chat.app", "Chat", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 8, 0)),
            RawUsageEvent("android", "", UsageEventKind.SCREEN_NON_INTERACTIVE, utcMs(2026, 12, 8, 8, 10)),
            // Screen off for 50 min (08:10 -> 09:00) -> 0 ms
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, utcMs(2026, 12, 8, 9, 0)),
            // Unlock jitter: ACTIVITY_RESUMED logs 500ms before KEYGUARD_HIDDEN -> preserved!
            RawUsageEvent("com.chat.app", "Chat", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 9, 0, 1)),
            RawUsageEvent("android", "", UsageEventKind.KEYGUARD_HIDDEN, utcMs(2026, 12, 8, 9, 0, 1, 500)),
            // Closed by KEYGUARD_SHOWN at 09:05:01 -> 5m (300_000ms)
            RawUsageEvent("android", "", UsageEventKind.KEYGUARD_SHOWN, utcMs(2026, 12, 8, 9, 5, 1)),
            // Dropped screen-off case: app resumes at 10:00, screen-off missed, phone wakes at 12:00 -> discarded (0ms)
            RawUsageEvent("com.stale.app", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 10, 0)),
            RawUsageEvent("android", "", UsageEventKind.SCREEN_NON_INTERACTIVE, utcMs(2026, 12, 8, 9, 5, 2)), // earlier out-of-order screen-off
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, utcMs(2026, 12, 8, 12, 0))
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(900_000L, result.durationMillisByPackage["com.chat.app"])
        assertNull(result.durationMillisByPackage["com.stale.app"])
        assertEquals(900_000L, result.countedTotalMillis)
    }

    @Test
    fun scenario04_deviceRestartCleanShutdownHardCrashAndPreMidnightCrashWithBootScreenOn() {
        val dayStart = utcMs(2026, 12, 8, 0, 0)
        val dayEnd = utcMs(2026, 12, 9, 0, 0)

        // Part A: Clean DEVICE_SHUTDOWN credits pre-shutdown session (15m = 900_000ms),
        // zero time during power-off, and post-boot session (10m = 600_000ms) -> 1_500_000ms.
        val cleanRebootEvents = listOf(
            RawUsageEvent("com.notes.app", "Note", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 11, 0)),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_SHUTDOWN, utcMs(2026, 12, 8, 11, 15)),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_STARTUP, utcMs(2026, 12, 8, 11, 20)),
            RawUsageEvent("com.notes.app", "Note", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 11, 21)),
            RawUsageEvent("com.notes.app", "Note", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 11, 31))
        )
        val cleanRes = ScreenTimeCalculator.calculate(
            events = cleanRebootEvents,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(1_500_000L, cleanRes.countedTotalMillis)

        // Part B: Pre-midnight crash where SCREEN_INTERACTIVE & KEYGUARD_SHOWN fire right before
        // DEVICE_STARTUP in the post-window peek -> must still detect crash and credit 0ms!
        val crashBeforeMidnightEvents = listOf(
            RawUsageEvent("com.game.app", "Play", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 23, 0)),
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, utcMs(2026, 12, 9, 0, 4, 59)),
            RawUsageEvent("android", "", UsageEventKind.KEYGUARD_SHOWN, utcMs(2026, 12, 9, 0, 5, 0)),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_STARTUP, utcMs(2026, 12, 9, 0, 5, 1))
        )
        val crashRes = ScreenTimeCalculator.calculate(
            events = crashBeforeMidnightEvents,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(0L, crashRes.countedTotalMillis)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun scenario05_buildKilledAndReopenedRebuildsFromLookbackWithoutDoubleCount() = runTest {
        val day = IsleDate(2026, 12, 8)
        val (dayStart, dayEnd) = day.dayWindowMillis(0, utc)
        // Session started 11 hours before midnight (within 12h lookback) and ended at 00:20 (20m = 1_200_000ms).
        val baseEvents = mutableListOf(
            RawUsageEvent("com.ebook.app", "Reader", UsageEventKind.ACTIVITY_RESUMED, dayStart - 11L * 3_600_000L),
            RawUsageEvent("com.ebook.app", "Reader", UsageEventKind.ACTIVITY_PAUSED, dayStart + 20L * 60_000L),
            RawUsageEvent(launcher, "Home", UsageEventKind.ACTIVITY_RESUMED, dayStart + 20L * 60_000L)
        )

        val reopenWall = dayStart + 9L * 3_600_000L // 09:00:00
        val reopenElapsed = 10_000_000L
        var buildResumedEventFlushed = false

        val clock = object : LiveUsageClock {
            override fun elapsedRealtimeMillis(): Long = reopenElapsed + testScheduler.currentTime
            override fun isScreenInteractive(): Boolean = true
            override fun isDeviceUnlocked(): Boolean = true
            override fun wallTimeMillis(): Long = reopenWall + testScheduler.currentTime
        }

        val reader = object : LiveUsageSnapshotReader {
            override fun invalidateCache() = Unit
            override suspend fun readTodaySweep(forceRefresh: Boolean): LiveUsageSweep {
                val nowWall = clock.wallTimeMillis()
                val eventsNow = if (buildResumedEventFlushed) {
                    baseEvents + RawUsageEvent(ownPkg, "MainActivity", UsageEventKind.ACTIVITY_RESUMED, reopenWall)
                } else {
                    baseEvents
                }
                val res = ScreenTimeCalculator.calculate(
                    events = eventsNow,
                    dayStartMs = dayStart,
                    windowEndMs = nowWall,
                    alwaysExcludedPackages = setOf(systemUi, launcher),
                    userExcludedPackages = emptySet(),
                    closeOpenSessionsAtWindowEnd = true
                )
                return LiveUsageSweep(
                    totalCountedMillis = res.countedTotalMillis,
                    durationMillisByPackage = res.durationMillisByPackage,
                    activeForegroundPackages = res.activeForegroundPackages,
                    appSlices = emptyList(),
                    excludedPackages = emptySet(),
                    logicalDate = day,
                    capturedAtElapsed = clock.elapsedRealtimeMillis(),
                    hasUsagePermission = true,
                    dayStartWallMs = dayStart,
                    dayEndWallMs = dayEnd,
                    measurementSource = MeasurementSource.EVENTS,
                    collectedAtWallMs = nowWall,
                    hasOsSignal = true
                )
            }

            override fun rebuildAppSlices(
                perPackageMillis: Map<String, Long>,
                excludedPackages: Set<String>,
                fallbackSlices: List<AppUsageSlice>
            ) = fallbackSlices
        }

        // Fresh engine simulating process death & reopening Build at 09:00:00
        val engine = LiveUsageEngine(ownPkg, reader, clock, backgroundScope)
        engine.onAppResumed()
        testScheduler.runCurrent()

        // Immediately recovered 20m (1_200_000 ms) from 12h lookback
        assertEquals(1_200_000L, engine.liveUsage.value.totalMillis)
        assertEquals(MeasurementSource.EVENTS, engine.liveUsage.value.measurementSource)
        assertEquals(reopenWall, engine.liveUsage.value.collectedAtWallMs)

        // Advance 3s while Build's ACTIVITY_RESUMED still lags -> exact 1_203_000 ms (no undercount)
        testScheduler.advanceTimeBy(3_000L); testScheduler.runCurrent()
        assertEquals(1_203_000L, engine.liveUsage.value.totalMillis)

        // At +5s, Android flushes Build's ACTIVITY_RESUMED(09:00:00) and poll runs -> exact 1_205_000 ms (ZERO double count!)
        buildResumedEventFlushed = true
        testScheduler.advanceTimeBy(2_000L); testScheduler.runCurrent()
        assertEquals(1_205_000L, engine.liveUsage.value.totalMillis)
        assertEquals(5_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

        engine.onAppPaused()
    }

    @Test
    fun scenario06_usageAcrossMidnightSplitsExactlyForSingleAndSplitScreenApps() {
        val d1Start = utcMs(2026, 12, 8, 0, 0)
        val d1End = utcMs(2026, 12, 9, 0, 0)
        val d2Start = d1End
        val d2End = utcMs(2026, 12, 10, 0, 0)

        // App A opens at 23:40, App B opens in split-screen at 23:50.
        // Both stay open across 00:00: A pauses at 00:10, B pauses at 00:15.
        val events = listOf(
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 23, 40)),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 23, 50)),
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 9, 0, 10)),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 9, 0, 15))
        )

        val day1 = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = d1Start,
            windowEndMs = d1End,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        val day2 = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = d2Start,
            windowEndMs = d2End,
            alwaysExcludedPackages = setOf(systemUi, launcher),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )

        // Day 1: A = [23:40, 00:00] = 20m, B = [23:50, 00:00] = 10m, merged daily total = 20m (1_200_000ms)
        assertEquals(1_200_000L, day1.durationMillisByPackage["com.app.a"])
        assertEquals(600_000L, day1.durationMillisByPackage["com.app.b"])
        assertEquals(1_200_000L, day1.countedTotalMillis)

        // Day 2: A = [00:00, 00:10] = 10m, B = [00:00, 00:15] = 15m, merged daily total = 15m (900_000ms)
        assertEquals(600_000L, day2.durationMillisByPackage["com.app.a"])
        assertEquals(900_000L, day2.durationMillisByPackage["com.app.b"])
        assertEquals(900_000L, day2.countedTotalMillis)
    }

    @Test
    fun scenario07_customDayStartSplitsExactBoundaryAndEnforcesEventsSource() {
        val d1 = IsleDate(2026, 12, 8)
        val d2 = IsleDate(2026, 12, 9)
        val (d1Start, d1End) = d1.dayWindowMillis(dayStartHour = 4, timeZone = utc)
        val (d2Start, d2End) = d2.dayWindowMillis(dayStartHour = 4, timeZone = utc)

        assertEquals(ScreenTimeSource.EVENTS, ScreenTimeCalculator.effectiveSource(ScreenTimeSource.SYSTEM_DAILY, dayStartHour = 4))
        assertEquals(d1End, d2Start)

        // 03:30:15 -> 04:19:45 (29m 45s on Day 1 + 19m 45s on Day 2 = 49m 30s total)
        val events = listOf(
            RawUsageEvent("com.work.app", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 9, 3, 30, 15)),
            RawUsageEvent("com.work.app", "Main", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 9, 4, 19, 45))
        )

        val r1 = ScreenTimeCalculator.calculate(events, d1Start, d1End, emptySet(), emptySet(), true)
        val r2 = ScreenTimeCalculator.calculate(events, d2Start, d2End, emptySet(), emptySet(), true)

        assertEquals(1_785_000L, r1.countedTotalMillis)
        assertEquals(1_185_000L, r2.countedTotalMillis)
        assertEquals(2_970_000L, r1.countedTotalMillis + r2.countedTotalMillis)
    }

    @Test
    fun scenario08_splitScreenOverlapAndMultiInstanceSameActivityClass() {
        val dayStart = utcMs(2026, 12, 8, 0, 0)
        val dayEnd = utcMs(2026, 12, 9, 0, 0)

        // Part A: Split-screen where B pauses BEFORE A:
        // A=[10:00, 10:25] (25m), B=[10:10, 10:20] (10m) -> daily union MUST be 25m (1_500_000ms),
        // NOT 20m (which eager closeOtherOpenPackages used to drop!).
        val splitEvents = listOf(
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 10, 0)),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 10, 10)),
            RawUsageEvent("com.app.b", "Main", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 10, 20)),
            RawUsageEvent("com.app.a", "Main", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 10, 25))
        )
        val splitRes = ScreenTimeCalculator.calculate(splitEvents, dayStart, dayEnd, emptySet(), emptySet(), true)
        assertEquals(1_500_000L, splitRes.durationMillisByPackage["com.app.a"])
        assertEquals(600_000L, splitRes.durationMillisByPackage["com.app.b"])
        assertEquals(1_500_000L, splitRes.countedTotalMillis)

        // Part B: Same Activity class stacked transition (public SDK instanceId=0):
        // Instance #1 RESUMED 11:00:00 -> PAUSED 11:05:00.000
        // Instance #2 RESUMED 11:05:00.030 -> Instance #1 trailing STOPPED at 11:05:00.450 MUST NOT kill Instance #2!
        // Instance #2 PAUSED 11:20:00.000 -> total = 5m + 14m 59.97s = 1_199_970 ms.
        val multiInstancePublicEvents = listOf(
            RawUsageEvent("com.shop.app", "ProductActivity", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 11, 0, 0, 0)),
            RawUsageEvent("com.shop.app", "ProductActivity", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 11, 5, 0, 0)),
            RawUsageEvent("com.shop.app", "ProductActivity", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 11, 5, 0, 30)),
            RawUsageEvent("com.shop.app", "ProductActivity", UsageEventKind.ACTIVITY_STOPPED, utcMs(2026, 12, 8, 11, 5, 0, 450)),
            RawUsageEvent("com.shop.app", "ProductActivity", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 11, 20, 0, 0)),
            RawUsageEvent("com.shop.app", "ProductActivity", UsageEventKind.ACTIVITY_STOPPED, utcMs(2026, 12, 8, 11, 20, 0, 400))
        )
        val multiPubRes = ScreenTimeCalculator.calculate(multiInstancePublicEvents, dayStart, dayEnd, emptySet(), emptySet(), true)
        assertEquals(1_199_970L, multiPubRes.durationMillisByPackage["com.shop.app"])
        assertEquals(1_199_970L, multiPubRes.countedTotalMillis)

        // Part C: Explicit distinct instanceIds overlapping: Instance #2 resumes before Instance #1 pauses.
        val explicitInstanceEvents = listOf(
            RawUsageEvent("com.browser.app", "TabActivity", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 12, 0), instanceId = 101),
            RawUsageEvent("com.browser.app", "TabActivity", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 12, 5), instanceId = 202),
            RawUsageEvent("com.browser.app", "TabActivity", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 12, 6), instanceId = 101),
            RawUsageEvent("com.browser.app", "TabActivity", UsageEventKind.ACTIVITY_PAUSED, utcMs(2026, 12, 8, 12, 15), instanceId = 202)
        )
        val explicitRes = ScreenTimeCalculator.calculate(explicitInstanceEvents, dayStart, dayEnd, emptySet(), emptySet(), true)
        assertEquals(900_000L, explicitRes.durationMillisByPackage["com.browser.app"])
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun scenario09_laggingSwitchToBuildDoesNotDoubleCountAndStaleCacheNeverOverridesNewer() = runTest {
        val day = IsleDate(2026, 12, 8)
        val (dayStart, dayEnd) = day.dayWindowMillis(0, utc)
        val startWall = utcMs(2026, 12, 8, 14, 0, 0)
        val startElapsed = 2_000_000L
        var screenInteractive = true
        var unlocked = true

        val clock = object : LiveUsageClock {
            override fun elapsedRealtimeMillis(): Long = startElapsed + testScheduler.currentTime
            override fun isScreenInteractive(): Boolean = screenInteractive
            override fun isDeviceUnlocked(): Boolean = unlocked
            override fun wallTimeMillis(): Long = startWall + testScheduler.currentTime
        }

        // Simulate switching from counted "com.other.app" to Build at t = 0:
        // At t = 2s, sweep runs with lagging OS events so com.other.app is STILL in activeForegroundPackages
        // (its totalCountedMillis already covers [0, 2s]: 602_000ms).
        var nextSweepToReturn = LiveUsageSweep(
            totalCountedMillis = 602_000L,
            durationMillisByPackage = mapOf("com.other.app" to 602_000L),
            activeForegroundPackages = setOf("com.other.app"),
            appSlices = emptyList(),
            excludedPackages = emptySet(),
            logicalDate = day,
            capturedAtElapsed = startElapsed + 2_000L,
            hasUsagePermission = true,
            dayStartWallMs = dayStart,
            dayEndWallMs = dayEnd,
            measurementSource = MeasurementSource.EVENTS,
            collectedAtWallMs = startWall + 2_000L,
            hasOsSignal = true
        )

        val reader = object : LiveUsageSnapshotReader {
            override fun invalidateCache() = Unit
            override suspend fun readTodaySweep(forceRefresh: Boolean): LiveUsageSweep = nextSweepToReturn
            override fun rebuildAppSlices(
                perPackageMillis: Map<String, Long>,
                excludedPackages: Set<String>,
                fallbackSlices: List<AppUsageSlice>
            ) = fallbackSlices
        }

        val engine = LiveUsageEngine(ownPkg, reader, clock, backgroundScope)
        // Build resumes at t = 0 (without triggering initial recompute yet so we control sweep timing)
        engine.onAppResumed(triggerInitialRecompute = false)

        // Advance to t = 2s and run sweep with lagging com.other.app still open
        testScheduler.advanceTimeBy(2_000L)
        engine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        // Total MUST be 602_000L (NOT 604_000L!) -> ZERO double counting of [0, 2s]!
        assertEquals(602_000L, engine.liveUsage.value.totalMillis)

        // Advance 2s more (t = 4s): live ticker adds [2s, 4s] = 2_000ms -> exact 604_000ms!
        testScheduler.advanceTimeBy(2_000L); testScheduler.runCurrent()
        assertEquals(604_000L, engine.liveUsage.value.totalMillis)

        // Even if a transient non-Build window (e.g. IME/dialog) arrives while Build is resumed, ticker continues
        engine.onWindowOrScreenEvent(foregroundPackage = "com.google.android.inputmethod.latin", screenInteractive = true)
        testScheduler.advanceTimeBy(1_000L); testScheduler.runCurrent()
        assertEquals(605_000L, engine.liveUsage.value.totalMillis)

        // Stale cached sweep (capturedAtElapsed = startElapsed + 1_000L < current capturedAtElapsed + 2_000L)
        // with forceRefresh=false & invalidateCacheFirst=false MUST be rejected!
        nextSweepToReturn = nextSweepToReturn.copy(
            totalCountedMillis = 500_000L,
            durationMillisByPackage = mapOf("com.other.app" to 500_000L),
            capturedAtElapsed = startElapsed + 1_000L
        )
        engine.recomputeNow(invalidateCacheFirst = false, forceRefresh = false)
        assertEquals(startElapsed + 2_000L, engine.liveUsage.value.capturedAtElapsed)
        assertEquals(605_000L, engine.liveUsage.value.totalMillis)

        // Screen turns off -> foregroundPackage cleared (no stale pre-lock package)
        screenInteractive = false
        unlocked = false
        engine.onWindowOrScreenEvent(foregroundPackage = null, screenInteractive = false)
        testScheduler.runCurrent()
        assertFalse(engine.liveUsage.value.screenInteractive)
        assertNull(engine.liveUsage.value.foregroundPackage)

        engine.onAppPaused()

        // Also verify leading orphan ACTIVITY_DESTROYED (LMK background kill at 00:10) fabricates 0 ms
        val orphanDestroyed = ScreenTimeCalculator.calculate(
            events = listOf(
                RawUsageEvent("com.bg.killed", "Main", UsageEventKind.ACTIVITY_DESTROYED, dayStart + 10L * 60_000L)
            ),
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(0L, orphanDestroyed.countedTotalMillis)
    }

    @Test
    fun scenario10_repeatedNonAdjacentDuplicatesAndOutOfOrderEqualTimestampEvents() {
        val dayStart = utcMs(2026, 12, 8, 0, 0)
        val dayEnd = utcMs(2026, 12, 9, 0, 0)
        val tBoot = utcMs(2026, 12, 8, 8, 0, 0)

        // Out-of-order equal-timestamp DEVICE_STARTUP after ACTIVITY_RESUMED + non-adjacent duplicate events:
        // Post-boot session [08:00:00, 08:10:00] MUST survive and credit exact 600_000 ms!
        val events = listOf(
            RawUsageEvent("com.postboot.app", "Main", UsageEventKind.ACTIVITY_RESUMED, tBoot),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_STARTUP, tBoot),
            RawUsageEvent("com.postboot.app", "Main", UsageEventKind.ACTIVITY_RESUMED, tBoot), // non-adjacent duplicate
            RawUsageEvent("com.postboot.app", "Main", UsageEventKind.ACTIVITY_PAUSED, tBoot + 600_000L),
            RawUsageEvent("com.postboot.app", "Main", UsageEventKind.ACTIVITY_PAUSED, tBoot + 600_000L),
            // Pre-boot crashed session from 06:00 arriving late in array -> must be discarded at tBoot!
            RawUsageEvent("com.crashed.app", "Main", UsageEventKind.ACTIVITY_RESUMED, utcMs(2026, 12, 8, 6, 0, 0))
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )

        assertNull(result.durationMillisByPackage["com.crashed.app"])
        assertEquals(600_000L, result.durationMillisByPackage["com.postboot.app"])
        assertEquals(600_000L, result.countedTotalMillis)
    }

    @Test
    fun scenario11_systemDailyOngoingWindowCapAndExactHalfSplitTieBreaker() {
        val d1Start = utcMs(2026, 12, 8, 0, 0)
        val d1End = utcMs(2026, 12, 9, 0, 0)
        val d2Start = d1End
        val d2End = utcMs(2026, 12, 10, 0, 0)

        // Part A: Ongoing day at 02:00 AM (windowEndMs = d1Start + 2h).
        // Corrupted OEM bucket claims 5 hours -> MUST cap to 2h (7_200_000ms), not 24h!
        val ongoingCap = ScreenTimeCalculator.calculateFromSystemDaily(
            buckets = listOf(
                SystemDailyBucket(
                    packageName = "com.oem.bug",
                    firstTimeStampMs = d1Start,
                    lastTimeStampMs = d1Start + 2L * 3_600_000L,
                    totalTimeInForegroundMs = 5L * 3_600_000L
                )
            ),
            dayStartMs = d1Start,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            dayEndMs = d1End,
            windowEndMs = d1Start + 2L * 3_600_000L
        )
        assertEquals(7_200_000L, ongoingCap.durationMillisByPackage["com.oem.bug"])
        assertEquals(7_200_000L, ongoingCap.countedTotalMillis)

        // Part B: Exact 50/50 midnight-straddling bucket [23:00 Day 1, 01:00 Day 2] ->
        // assigned to Day 1 (where firstTimeStampMs falls) and NOT Day 2 -> counted ONCE, never 0 or 2!
        val exactHalfBucket = SystemDailyBucket(
            packageName = "com.straddle.app",
            firstTimeStampMs = d1End - 3_600_000L,
            lastTimeStampMs = d1End + 3_600_000L,
            totalTimeInForegroundMs = 1_800_000L
        )
        val belongsDay1 = ScreenTimeCalculator.bucketBelongsToDay(exactHalfBucket, d1Start, d1End)
        val belongsDay2 = ScreenTimeCalculator.bucketBelongsToDay(exactHalfBucket, d2Start, d2End)
        assertTrue(belongsDay1)
        assertFalse(belongsDay2)
    }
}
