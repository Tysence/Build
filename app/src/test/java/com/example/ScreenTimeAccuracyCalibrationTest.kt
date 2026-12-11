package com.example

import com.example.data.local.AppUsageSlice
import com.example.data.usage.CalibrationScenario
import com.example.data.usage.CalibrationVerificationStatus
import com.example.data.usage.DayCalibrationSnapshot
import com.example.data.usage.DigitalWellbeingCalibrationDiagnostic
import com.example.data.usage.DigitalWellbeingReference
import com.example.data.usage.LiveUsageClock
import com.example.data.usage.LiveUsageEngine
import com.example.data.usage.LiveUsageSnapshotReader
import com.example.data.usage.LiveUsageSweep
import com.example.data.usage.MeasurementSource
import com.example.data.usage.PackageCalibrationEntry
import com.example.data.usage.RawUsageEvent
import com.example.data.usage.ScreenTimeCalculator
import com.example.data.usage.ScreenTimeConfig
import com.example.data.usage.ScreenTimeSource
import com.example.data.usage.SystemDailyBucket
import com.example.data.usage.UsageEventKind
import com.example.domain.IsleDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * Comprehensive verification suite for Build's screen-time measurement accuracy,
 * INTERVAL_DAILY overlap deduplication, live-to-system reconciliation, edge cases,
 * and offline Digital Wellbeing calibration diagnostics.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScreenTimeAccuracyCalibrationTest {

    private val ownPkg = "com.example.build"
    private val systemUi = "com.android.systemui"
    private val launcher = "com.google.android.apps.nexuslauncher"
    private val alwaysExcluded = setOf(systemUi, launcher)

    private fun utcDay(year: Int, month: Int, day: Int): Pair<Long, Long> {
        return IsleDate(year, month, day).dayWindowMillis(0, TimeZone.getTimeZone("UTC"))
    }

    // -------------------------------------------------------------------------
    // 1. Default Authoritative Source Selection
    // -------------------------------------------------------------------------

    @Test
    fun `default configured source prioritizes Android SYSTEM_DAILY for midnight days and EVENTS for custom day start`() {
        assertEquals(ScreenTimeSource.SYSTEM_DAILY, ScreenTimeConfig.SOURCE)
        assertEquals(
            ScreenTimeSource.SYSTEM_DAILY,
            ScreenTimeCalculator.effectiveSource(ScreenTimeConfig.SOURCE, dayStartHour = 0)
        )
        assertEquals(
            ScreenTimeSource.EVENTS,
            ScreenTimeCalculator.effectiveSource(ScreenTimeConfig.SOURCE, dayStartHour = 4)
        )
    }

    // -------------------------------------------------------------------------
    // 2. Duplicate & Overlapping INTERVAL_DAILY Records (NEVER Summed)
    // -------------------------------------------------------------------------

    @Test
    fun `overlapping and nested INTERVAL_DAILY buckets for the same package are never summed`() {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val buckets = listOf(
            // Cumulative morning snapshot [00:00, 12:00]: 40m
            SystemDailyBucket("com.video.app", dayStart, dayStart + 12 * 3_600_000L, 40 * 60_000L, dayStart + 11 * 3_600_000L),
            // Later overlapping cumulative snapshot [00:00, 18:00]: 65m (must NOT be summed to 105m!)
            SystemDailyBucket("com.video.app", dayStart, dayStart + 18 * 3_600_000L, 65 * 60_000L, dayStart + 17 * 3_600_000L),
            // Partial overlap [10:00, 16:00]: 20m (overlaps the cluster, must NOT be summed!)
            SystemDailyBucket("com.video.app", dayStart + 10 * 3_600_000L, dayStart + 16 * 3_600_000L, 20 * 60_000L, dayStart + 15 * 3_600_000L),
            // Exact duplicate of the 65m bucket
            SystemDailyBucket("com.video.app", dayStart, dayStart + 18 * 3_600_000L, 65 * 60_000L, dayStart + 17 * 3_600_000L),
            // Degenerate point bucket sharing clusterStart [00:00, 00:00] -> must NOT be summed
            SystemDailyBucket("com.video.app", dayStart, dayStart, 10 * 60_000L, dayStart),
            // Strictly disjoint evening sub-bucket [19:00, 22:00]: 15m (MAY be summed -> 80m total)
            SystemDailyBucket("com.video.app", dayStart + 19 * 3_600_000L, dayStart + 22 * 3_600_000L, 15 * 60_000L, dayStart + 21 * 3_600_000L),
            // Yesterday's bucket -> must be rejected
            SystemDailyBucket("com.video.app", dayStart - 24 * 3_600_000L, dayStart - 60_000L, 90 * 60_000L),
            // Tomorrow's bucket -> must be rejected
            SystemDailyBucket("com.video.app", dayEnd, dayEnd + 3_600_000L, 50 * 60_000L)
        )

        val detailed = ScreenTimeCalculator.calculateFromSystemDailyDetailed(
            buckets = buckets,
            dayStartMs = dayStart,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            dayEndMs = dayEnd,
            windowEndMs = dayEnd
        )

        assertEquals(80 * 60_000L, detailed.result.durationMillisByPackage["com.video.app"])
        assertEquals(80 * 60_000L, detailed.result.countedTotalMillis)
        assertEquals(dayStart + 21 * 3_600_000L, detailed.result.lastTimeUsedWallByPackage["com.video.app"])
        assertEquals(6, detailed.acceptedBucketCount)
        assertTrue(detailed.overlappingBucketsDeduplicated >= 4)
        assertFalse(detailed.timezoneSkewDetected)
    }

    // -------------------------------------------------------------------------
    // 3. Timezone Change Skew Detection
    // -------------------------------------------------------------------------

    @Test
    fun `timezone-shifted INTERVAL_DAILY bucket triggers timezoneSkewDetected flag`() {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        // Bucket started 5 hours before current local midnight due to timezone travel,
        // yet has midpoint inside today so bucketBelongsToDay accepts it.
        val skewedBucket = SystemDailyBucket(
            packageName = "com.chat.app",
            firstTimeStampMs = dayStart - 5 * 3_600_000L,
            lastTimeStampMs = dayStart + 18 * 3_600_000L,
            totalTimeInForegroundMs = 120 * 60_000L
        )
        val detailed = ScreenTimeCalculator.calculateFromSystemDailyDetailed(
            buckets = listOf(skewedBucket),
            dayStartMs = dayStart,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            dayEndMs = dayEnd,
            windowEndMs = dayEnd
        )
        assertTrue(detailed.timezoneSkewDetected)
        assertEquals(1, detailed.acceptedBucketCount)
    }

    // -------------------------------------------------------------------------
    // 4. Rapid App Switching
    // -------------------------------------------------------------------------

    @Test
    fun `rapid app switching across multiple apps sums exact millisecond durations without drift`() {
        val (dayStart, _) = utcDay(2026, 6, 15)
        val base = dayStart + 9 * 3_600_000L
        val apps = listOf("com.app.a", "com.app.b", "com.app.c", "com.app.d", "com.app.e")
        val events = mutableListOf<RawUsageEvent>()
        var cursor = base
        // 20 rapid switches of 1,500ms each (30,000ms total)
        for (i in 0 until 20) {
            val pkg = apps[i % apps.size]
            events.add(RawUsageEvent(pkg, "Main", UsageEventKind.ACTIVITY_RESUMED, cursor))
            cursor += 1_500L
            events.add(RawUsageEvent(pkg, "Main", UsageEventKind.ACTIVITY_PAUSED, cursor))
        }

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = cursor + 1_000L,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(30_000L, result.countedTotalMillis)
        for (pkg in apps) {
            assertEquals(6_000L, result.durationMillisByPackage[pkg])
        }
    }

    // -------------------------------------------------------------------------
    // 5. Long Foreground Session & Multi-Window Usage
    // -------------------------------------------------------------------------

    @Test
    fun `long continuous foreground session and split-screen multi-window cap total to wall union`() {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val t0 = dayStart + 10 * 3_600_000L
        val events = listOf(
            // App A runs for 2 hours (10:00 -> 12:00)
            RawUsageEvent("com.app.video", "Player", UsageEventKind.ACTIVITY_RESUMED, t0),
            // Split-screen: App B opens alongside App A from 11:00 -> 12:00 (1 hour overlap)
            RawUsageEvent("com.app.notes", "Editor", UsageEventKind.ACTIVITY_RESUMED, t0 + 3_600_000L),
            RawUsageEvent("com.app.video", "Player", UsageEventKind.ACTIVITY_PAUSED, t0 + 2 * 3_600_000L),
            RawUsageEvent("com.app.notes", "Editor", UsageEventKind.ACTIVITY_PAUSED, t0 + 2 * 3_600_000L)
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        // Per-app tracks each visible pane; total wall screen time is union (2 hours, NOT 3 hours)
        assertEquals(2 * 3_600_000L, result.durationMillisByPackage["com.app.video"])
        assertEquals(1 * 3_600_000L, result.durationMillisByPackage["com.app.notes"])
        assertEquals(2 * 3_600_000L, result.countedTotalMillis)
    }

    // -------------------------------------------------------------------------
    // 6. Screen Locking, Screen-Off Periods, Device Restart & Missing Events
    // -------------------------------------------------------------------------

    @Test
    fun `screen lock, screen off, device restart, and orphan pause events never inflate duration`() {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val t0 = dayStart + 8 * 3_600_000L
        val events = listOf(
            // Orphan PAUSED with no prior RESUMED -> must be ignored
            RawUsageEvent("com.orphan.app", "Main", UsageEventKind.ACTIVITY_PAUSED, t0 - 60_000L),
            // 10m session ended by KEYGUARD_SHOWN (missing ACTIVITY_PAUSED)
            RawUsageEvent("com.social.app", "Feed", UsageEventKind.ACTIVITY_RESUMED, t0),
            RawUsageEvent("android", "", UsageEventKind.KEYGUARD_SHOWN, t0 + 10 * 60_000L),
            // 30m locked -> must contribute 0ms
            RawUsageEvent("android", "", UsageEventKind.KEYGUARD_HIDDEN, t0 + 40 * 60_000L),
            // 5m session ended by SCREEN_NON_INTERACTIVE (missing ACTIVITY_PAUSED)
            RawUsageEvent("com.social.app", "Feed", UsageEventKind.ACTIVITY_RESUMED, t0 + 40 * 60_000L),
            RawUsageEvent("android", "", UsageEventKind.SCREEN_NON_INTERACTIVE, t0 + 45 * 60_000L),
            // 20m screen off -> must contribute 0ms
            RawUsageEvent("android", "", UsageEventKind.SCREEN_INTERACTIVE, t0 + 65 * 60_000L),
            // 7m session ended abruptly by DEVICE_SHUTDOWN + reboot gap
            RawUsageEvent("com.reader.app", "Book", UsageEventKind.ACTIVITY_RESUMED, t0 + 65 * 60_000L),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_SHUTDOWN, t0 + 72 * 60_000L),
            RawUsageEvent("android", "", UsageEventKind.DEVICE_STARTUP, t0 + 120 * 60_000L)
        )

        val result = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(15 * 60_000L, result.durationMillisByPackage["com.social.app"])
        assertEquals(7 * 60_000L, result.durationMillisByPackage["com.reader.app"])
        assertEquals(22 * 60_000L, result.countedTotalMillis)
        assertTrue(result.activeForegroundPackages.isEmpty())
    }

    // -------------------------------------------------------------------------
    // 7. Midnight Rollover Session Splitting
    // -------------------------------------------------------------------------

    @Test
    fun `session spanning midnight splits cleanly across yesterday and today`() {
        val (day1Start, day1End) = utcDay(2026, 6, 15)
        val (day2Start, day2End) = utcDay(2026, 6, 16)
        assertEquals(day1End, day2Start)

        val events = listOf(
            // Resumed at 23:55 on June 15, paused at 00:10 on June 16 (15m total: 5m day1, 10m day2)
            RawUsageEvent("com.reader.app", "Page", UsageEventKind.ACTIVITY_RESUMED, day1End - 5 * 60_000L),
            RawUsageEvent("com.reader.app", "Page", UsageEventKind.ACTIVITY_PAUSED, day2Start + 10 * 60_000L)
        )

        val day1 = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = day1Start,
            windowEndMs = day1End,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        val day2 = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = day2Start,
            windowEndMs = day2End,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(5 * 60_000L, day1.countedTotalMillis)
        assertEquals(10 * 60_000L, day2.countedTotalMillis)
    }

    // -------------------------------------------------------------------------
    // 8. Live-to-System Reconciliation (Zero Double-Count + Ongoing Sessions)
    // -------------------------------------------------------------------------

    @Test
    fun `LiveUsageEngine SYSTEM_DAILY mid-session flush of Build never double-counts`() = runTest {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val today = IsleDate(2026, 6, 15)
        var elapsed = 100_000L
        var wall = dayStart + 10 * 3_600_000L
        var screenOn = true
        var unlocked = true

        // Sweep 1: Build already had 2m earlier today; YouTube had 10m.
        var currentSweep = LiveUsageSweep(
            totalCountedMillis = 12 * 60_000L,
            durationMillisByPackage = mapOf(
                ownPkg to 2 * 60_000L,
                "com.video.app" to 10 * 60_000L
            ),
            activeForegroundPackages = emptySet(),
            appSlices = emptyList(),
            excludedPackages = emptySet(),
            logicalDate = today,
            capturedAtElapsed = elapsed,
            hasUsagePermission = true,
            dayStartWallMs = dayStart,
            dayEndWallMs = dayEnd,
            measurementSource = MeasurementSource.SYSTEM_DAILY,
            collectedAtWallMs = wall,
            hasOsSignal = true,
            lastTimeUsedWallByPackage = mapOf(
                ownPkg to (wall - 600_000L),
                "com.video.app" to (wall - 300_000L)
            )
        )

        val engine = LiveUsageEngine(
            ownPackage = ownPkg,
            reader = object : LiveUsageSnapshotReader {
                override fun invalidateCache() = Unit
                override suspend fun readTodaySweep(forceRefresh: Boolean) = currentSweep
                override fun rebuildAppSlices(
                    perPackageMillis: Map<String, Long>,
                    excludedPackages: Set<String>,
                    fallbackSlices: List<AppUsageSlice>
                ) = fallbackSlices
            },
            clock = object : LiveUsageClock {
                override fun elapsedRealtimeMillis() = elapsed
                override fun isScreenInteractive() = screenOn
                override fun isDeviceUnlocked() = unlocked
                override fun wallTimeMillis() = wall
            },
            scope = TestScope(StandardTestDispatcher(testScheduler))
        )

        engine.onAppResumed(triggerInitialRecompute = false)
        engine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        assertEquals(12 * 60_000L, engine.liveUsage.value.totalMillis)

        // User stays in Build for 20s; OS has NOT flushed yet -> ticks up smoothly to 12m20s
        elapsed += 20_000L
        wall += 20_000L
        assertEquals(12 * 60_000L + 20_000L, engine.tickNow().totalMillis)
        assertEquals(2 * 60_000L + 20_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

        // At +30s, Android flushes Build's 30s into INTERVAL_DAILY (2m -> 2m30s, total 12m30s)
        elapsed += 10_000L
        wall += 10_000L
        currentSweep = currentSweep.copy(
            totalCountedMillis = 12 * 60_000L + 30_000L,
            durationMillisByPackage = mapOf(
                ownPkg to (2 * 60_000L + 30_000L),
                "com.video.app" to 10 * 60_000L
            ),
            capturedAtElapsed = elapsed,
            collectedAtWallMs = wall,
            lastTimeUsedWallByPackage = mapOf(
                ownPkg to wall,
                "com.video.app" to (wall - 330_000L)
            )
        )
        val afterFlush = engine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        // Must be EXACTLY 12m30s — ZERO double-counting!
        assertEquals(12 * 60_000L + 30_000L, afterFlush.totalMillis)
        assertEquals(2 * 60_000L + 30_000L, afterFlush.perPackageMillis[ownPkg])

        // User stays another 15s -> 12m45s
        elapsed += 15_000L
        wall += 15_000L
        assertEquals(12 * 60_000L + 45_000L, engine.tickNow().totalMillis)

        // Screen locks -> immediately stops adding extra time
        unlocked = false
        val afterLock = engine.tickNow()
        assertEquals(12 * 60_000L + 30_000L, afterLock.totalMillis)
        assertFalse(afterLock.screenInteractive)

        // Transient empty/no-signal OS sweep arrives for same day -> NEVER clobbers authoritative sweep
        currentSweep = currentSweep.copy(
            totalCountedMillis = 0L,
            durationMillisByPackage = emptyMap(),
            capturedAtElapsed = elapsed + 5_000L,
            measurementSource = MeasurementSource.NONE,
            hasOsSignal = false
        )
        val afterNoSignal = engine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        assertEquals(12 * 60_000L + 30_000L, afterNoSignal.totalMillis)
        assertTrue(afterNoSignal.hasOsSignal)

        engine.onAppPaused()
    }

    @Test
    fun `currentPackageUsedMillis reconciles ongoing unflushed and mid-session flushed guarded app under SYSTEM_DAILY`() = runTest {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val today = IsleDate(2026, 6, 15)
        var elapsed = 500_000L
        var wall = dayStart + 14 * 3_600_000L

        val guardedPkg = "com.google.android.youtube"
        val sessionStartElapsed = elapsed // User opens YouTube right now

        // YouTube had 20m earlier today (last flushed 1 hour ago)
        var sweep = LiveUsageSweep(
            totalCountedMillis = 20 * 60_000L,
            durationMillisByPackage = mapOf(guardedPkg to 20 * 60_000L),
            activeForegroundPackages = emptySet(),
            appSlices = emptyList(),
            excludedPackages = emptySet(),
            logicalDate = today,
            capturedAtElapsed = elapsed,
            hasUsagePermission = true,
            dayStartWallMs = dayStart,
            dayEndWallMs = dayEnd,
            measurementSource = MeasurementSource.SYSTEM_DAILY,
            collectedAtWallMs = wall,
            hasOsSignal = true,
            lastTimeUsedWallByPackage = mapOf(guardedPkg to (wall - 3_600_000L))
        )

        val engine = LiveUsageEngine(
            ownPackage = ownPkg,
            reader = object : LiveUsageSnapshotReader {
                override fun invalidateCache() = Unit
                override suspend fun readTodaySweep(forceRefresh: Boolean) = sweep
                override fun rebuildAppSlices(
                    perPackageMillis: Map<String, Long>,
                    excludedPackages: Set<String>,
                    fallbackSlices: List<AppUsageSlice>
                ) = fallbackSlices
            },
            clock = object : LiveUsageClock {
                override fun elapsedRealtimeMillis() = elapsed
                override fun isScreenInteractive() = true
                override fun isDeviceUnlocked() = true
                override fun wallTimeMillis() = wall
            },
            scope = TestScope(StandardTestDispatcher(testScheduler))
        )

        engine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)

        // 10 minutes pass in YouTube; Android has not flushed INTERVAL_DAILY yet.
        elapsed += 10 * 60_000L
        wall += 10 * 60_000L
        assertEquals(
            30 * 60_000L,
            engine.currentPackageUsedMillis(guardedPkg, foregroundSessionStartElapsedMs = sessionStartElapsed)
        )

        // Android flushes 8 of the 10 minutes (up to wall - 2m -> base becomes 28m, lastTimeUsed = wall - 2m)
        sweep = sweep.copy(
            totalCountedMillis = 28 * 60_000L,
            durationMillisByPackage = mapOf(guardedPkg to 28 * 60_000L),
            capturedAtElapsed = elapsed,
            collectedAtWallMs = wall,
            lastTimeUsedWallByPackage = mapOf(guardedPkg to (wall - 2 * 60_000L))
        )
        engine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)

        // Must STILL be 30m (28m flushed + 2m tail), NOT 38m!
        assertEquals(
            30 * 60_000L,
            engine.currentPackageUsedMillis(guardedPkg, foregroundSessionStartElapsedMs = sessionStartElapsed)
        )
    }

    // -------------------------------------------------------------------------
    // 9. Excluded Apps Consistency
    // -------------------------------------------------------------------------

    @Test
    fun `excluded apps are omitted from counted total in both SYSTEM_DAILY and EVENTS`() {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val userExcluded = setOf("com.maps.nav")

        val buckets = listOf(
            SystemDailyBucket("com.chat.app", dayStart, dayStart + 3_600_000L, 15 * 60_000L),
            SystemDailyBucket("com.maps.nav", dayStart, dayStart + 3_600_000L, 45 * 60_000L),
            SystemDailyBucket(systemUi, dayStart, dayStart + 3_600_000L, 5 * 60_000L),
            SystemDailyBucket(launcher, dayStart, dayStart + 3_600_000L, 10 * 60_000L)
        )
        val daily = ScreenTimeCalculator.calculateFromSystemDaily(
            buckets = buckets,
            dayStartMs = dayStart,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = userExcluded,
            dayEndMs = dayEnd,
            windowEndMs = dayEnd
        )

        val events = listOf(
            RawUsageEvent("com.chat.app", "Main", UsageEventKind.ACTIVITY_RESUMED, dayStart + 10_000L),
            RawUsageEvent("com.chat.app", "Main", UsageEventKind.ACTIVITY_PAUSED, dayStart + 10_000L + 15 * 60_000L),
            RawUsageEvent("com.maps.nav", "Nav", UsageEventKind.ACTIVITY_RESUMED, dayStart + 20 * 60_000L),
            RawUsageEvent("com.maps.nav", "Nav", UsageEventKind.ACTIVITY_PAUSED, dayStart + 65 * 60_000L),
            RawUsageEvent(systemUi, "Sys", UsageEventKind.ACTIVITY_RESUMED, dayStart + 70 * 60_000L),
            RawUsageEvent(systemUi, "Sys", UsageEventKind.ACTIVITY_PAUSED, dayStart + 75 * 60_000L)
        )
        val ev = ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = userExcluded,
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(15 * 60_000L, daily.countedTotalMillis)
        assertEquals(15 * 60_000L, ev.countedTotalMillis)
        assertEquals(60 * 60_000L, daily.allAppsTotalMillis)
        assertEquals(60 * 60_000L, ev.allAppsTotalMillis)
        assertFalse(systemUi in daily.durationMillisByPackage)
        assertFalse(launcher in daily.durationMillisByPackage)
    }

    // -------------------------------------------------------------------------
    // 10. Offline Digital Wellbeing Calibration Diagnostic
    // -------------------------------------------------------------------------

    @Test
    fun `calibration diagnostic reports unverified when no real-device reference exists and computes exact ms discrepancies when supplied`() {
        val (dayStart, dayEnd) = utcDay(2026, 6, 15)
        val snapshot = DayCalibrationSnapshot(
            dateIso = "2026-06-15",
            scenario = CalibrationScenario.HISTORICAL_DAY,
            timeZoneId = "UTC",
            utcOffsetMs = 0,
            dayStartHour = 0,
            dayStartMs = dayStart,
            dayEndMs = dayEnd,
            windowEndMs = dayEnd,
            collectedAtWallMs = dayEnd,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = emptySet(),
            activeMeasurementSource = MeasurementSource.SYSTEM_DAILY,
            buildCountedTotalMs = 3_620_000L,
            buildAllAppsTotalMs = 3_620_000L,
            systemDailyCountedTotalMs = 3_620_000L,
            systemDailyAllAppsTotalMs = 3_620_000L,
            eventsForegroundCountedTotalMs = 3_595_000L,
            eventsForegroundAllAppsTotalMs = 3_595_000L,
            eventsVisibleAllAppsTotalMs = 3_620_000L,
            rawDailyBucketCount = 4,
            acceptedDailyBucketCount = 2,
            overlappingBucketsDeduplicated = 1,
            timezoneSkewDetected = false,
            deviceShutdownCount = 0,
            deviceStartupCount = 0,
            lastStartupTimestampMs = null,
            hasPostMidnightActivity = false,
            firstEventTimeMs = dayStart + 60_000L,
            lastEventTimeMs = dayEnd - 60_000L,
            eventCountsByType = mapOf("ACTIVITY_RESUMED" to 12),
            packages = listOf(
                PackageCalibrationEntry("com.video.app", true, false, 2_420_000L, 2_420_000L, 2_400_000L, 2_420_000L),
                PackageCalibrationEntry("com.chat.app", true, false, 1_200_000L, 1_200_000L, 1_195_000L, 1_200_000L)
            )
        )

        // Without physical-device reference -> MUST explicitly report UNVERIFIED
        val unverified = DigitalWellbeingCalibrationDiagnostic.compare(
            buildSnapshot = snapshot,
            reference = null
        )
        assertEquals(CalibrationVerificationStatus.UNVERIFIED_NO_DEVICE_REFERENCE, unverified.verificationStatus)
        assertFalse(unverified.deviceCalibrationVerified)
        assertEquals(null, unverified.totalDiscrepancyMs)

        // With matching real-device reference -> computes exact millisecond discrepancies
        val reference = DigitalWellbeingReference(
            dateIso = "2026-06-15",
            timeZoneId = "UTC",
            dayStartHour = 0,
            excludedPackages = emptySet(),
            referenceTotalMs = 3_600_000L,
            referencePerPackageMs = mapOf(
                "com.video.app" to 2_400_000L,
                "com.chat.app" to 1_200_000L
            ),
            scenario = CalibrationScenario.HISTORICAL_DAY,
            deviceModel = "Pixel 8",
            androidVersion = "14"
        )
        val compared = DigitalWellbeingCalibrationDiagnostic.compare(
            buildSnapshot = snapshot,
            reference = reference
        )
        assertEquals(CalibrationVerificationStatus.VERIFIED_WITH_DEVICE_REFERENCE, compared.verificationStatus)
        assertTrue(compared.deviceCalibrationVerified)
        assertEquals(20_000L, compared.totalDiscrepancyMs)
        assertEquals(20_000L, compared.absoluteTotalDiscrepancyMs)
        assertEquals(20_000L, compared.packageDiscrepancies.first { it.packageName == "com.video.app" }.discrepancyMs)
        assertEquals(0L, compared.packageDiscrepancies.first { it.packageName == "com.chat.app" }.discrepancyMs)

        // Mismatched timezone / exclusion / dayStartHour -> rejected with BOUNDARY_MISMATCH
        val mismatchedRef = reference.copy(timeZoneId = "America/Los_Angeles", excludedPackages = setOf("com.chat.app"))
        val mismatchReport = DigitalWellbeingCalibrationDiagnostic.compare(
            buildSnapshot = snapshot,
            reference = mismatchedRef
        )
        assertEquals(CalibrationVerificationStatus.BOUNDARY_MISMATCH, mismatchReport.verificationStatus)
        assertFalse(mismatchReport.deviceCalibrationVerified)
        assertTrue(mismatchReport.boundaryMismatchReasons.size >= 2)
    }
}
