package com.example

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.usage.DumpsysUsageStatsParser
import com.example.data.usage.LedgerSyncStatus
import com.example.data.usage.MeasurementSource
import com.example.data.usage.RawUsageEvent
import com.example.data.usage.ReconstructedUsageSession
import com.example.data.usage.ReconstructionConfig
import com.example.data.usage.ScreenTimeConfig
import com.example.data.usage.ScreenTimeSource
import com.example.data.usage.SessionReconstructionEngine
import com.example.data.usage.UsageEventKind
import com.example.data.usage.UsageEventSource
import com.example.data.usage.UsageLedgerSynchronizer
import com.example.data.usage.UsageLifecycleReceiver
import com.example.data.usage.UsageSyncScheduler
import com.example.domain.IsleDate
import com.example.domain.IsleRepository
import com.example.domain.VacationClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlin.io.path.createTempDirectory

/**
 * End-to-end deterministic accuracy, persistence, migration, privacy, WorkManager, and
 * refresh-stability test suite for Build's event-sourced UsageEvents screen-time architecture.
 *
 * Covers all 12 required framework scenarios plus:
 * - Real `adb shell dumpsys usagestats` log parsing (0 ms discrepancy),
 * - Non-destructive Room v10 -> v11 migration & schema privacy (no `class_name` column),
 * - WorkManager 6-hour offline periodic harvest & lifecycle receiver one-time sync,
 * - Refresh stability across OS event eviction, late-arriving events, and opening Build.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenTimeEventSourcedLedgerTest {

    private lateinit var context: Context
    private lateinit var db: IsleDatabase
    private lateinit var tempDir: File
    private lateinit var dataStoreScope: CoroutineScope

    private val utc = TimeZone.getTimeZone("UTC")
    private val newYork = TimeZone.getTimeZone("America/New_York")
    private val buildPkg = "com.example.build"

    private data class DayAggregate(
        val perPackageMillis: Map<String, Long>,
        val totalDeviceMillis: Long
    )

    private fun aggregateForDate(
        sessions: List<ReconstructedUsageSession>,
        localDateIso: String,
        userExcluded: Set<String> = emptySet()
    ): DayAggregate {
        val daySessions = sessions.filter { it.localDate == localDateIso }
        val (perPkg, totals) = SessionReconstructionEngine.aggregateDayTotals(
            sessions = daySessions,
            userExcludedPackages = userExcluded
        )
        return DayAggregate(perPackageMillis = perPkg, totalDeviceMillis = totals.first)
    }

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var tz: TimeZone = TimeZone.getTimeZone("UTC"),
        var boot: Int = 1
    ) : VacationClock {
        override fun wallTimeMillis(): Long = wallMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun timeZone(): TimeZone = tz
        override fun bootCount(): Int = boot

        fun advance(deltaMs: Long) {
            wallMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private class FakeEventSource(
        var events: List<RawUsageEvent> = emptyList(),
        var permissionGranted: Boolean = true,
        var unlocked: Boolean = true,
        var interactive: Boolean = true,
        var keyguardLocked: Boolean = false,
        var sdkInt: Int = 35,
        var launchers: Set<String> = setOf("com.android.launcher3"),
        var systemExcluded: Set<String> = setOf("com.android.systemui", "android", "com.android.launcher3")
    ) : UsageEventSource {
        override fun hasUsageAccessPermission(): Boolean = permissionGranted
        override fun isUserUnlocked(): Boolean = unlocked
        override fun isScreenInteractive(): Boolean = interactive
        override fun isKeyguardLocked(): Boolean = keyguardLocked
        override fun apiLevel(): Int = sdkInt
        override fun resolveAlwaysExcludedPackages(): Set<String> = systemExcluded
        override fun resolveLauncherPackages(): Set<String> = launchers
        override fun queryEvents(beginTimeUtcMs: Long, endTimeUtcMs: Long): List<RawUsageEvent> {
            if (!permissionGranted || !unlocked) return emptyList()
            return events.filter { it.timestampMs in beginTimeUtcMs..endTimeUtcMs }
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = createTempDirectory("ledger_test_").toFile()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        db = Room.inMemoryDatabaseBuilder(context, IsleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
        tempDir.deleteRecursively()
    }

    private fun utcMs(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long {
        return Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun tzMs(tz: TimeZone, year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long {
        return Calendar.getInstance(tz).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun ev(ts: Long, kind: UsageEventKind, pkg: String = "", cls: String = "MainActivity") =
        RawUsageEvent(packageName = pkg, className = cls, kind = kind, timestampMs = ts)

    // -------------------------------------------------------------------------
    // Architecture invariant: queryEvents() is the default source of truth
    // -------------------------------------------------------------------------

    @Test
    fun configDefaultsToEventSourcedPipeline() {
        assertEquals(ScreenTimeSource.EVENTS, ScreenTimeConfig.SOURCE)
    }

    // -------------------------------------------------------------------------
    // Scenario 1: Normal foreground / background transitions
    // -------------------------------------------------------------------------

    @Test
    fun scenario01_normalForegroundBackgroundTransitions() {
        val t0 = utcMs(2026, 4, 10, 9, 0, 0)
        val events = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            // App A: 120s
            ev(t0 + 1_000, UsageEventKind.ACTIVITY_RESUMED, "com.app.a"),
            ev(t0 + 121_000, UsageEventKind.ACTIVITY_PAUSED, "com.app.a"),
            // App B: 180s
            ev(t0 + 122_000, UsageEventKind.ACTIVITY_RESUMED, "com.app.b"),
            ev(t0 + 302_000, UsageEventKind.ACTIVITY_PAUSED, "com.app.b"),
            // App C: 300s
            ev(t0 + 305_000, UsageEventKind.ACTIVITY_RESUMED, "com.app.c"),
            ev(t0 + 605_000, UsageEventKind.ACTIVITY_PAUSED, "com.app.c")
        )

        val recon = SessionReconstructionEngine.reconstruct(
            events = events,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 700_000)
        )
        val totals = aggregateForDate(recon.closedSessions, "2026-04-10")

        assertEquals(120_000L, totals.perPackageMillis["com.app.a"])
        assertEquals(180_000L, totals.perPackageMillis["com.app.b"])
        assertEquals(300_000L, totals.perPackageMillis["com.app.c"])
        assertEquals(600_000L, totals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 2: Multiple activity transitions within one application
    // -------------------------------------------------------------------------

    @Test
    fun scenario02_multiActivityWithinSingleAppNeverDoubleCounts() {
        val t0 = utcMs(2026, 4, 10, 10, 0, 0)
        val events = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            // Overlapping transition: ActivityB resumes BEFORE ActivityA pauses (no double-count)
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.chat.app", "ChatListActivity"),
            ev(t0 + 50_000, UsageEventKind.ACTIVITY_RESUMED, "com.chat.app", "ThreadActivity"),
            ev(t0 + 55_000, UsageEventKind.ACTIVITY_PAUSED, "com.chat.app", "ChatListActivity"),
            // Sub-second gap transition: ThreadActivity pauses, ProfileActivity resumes 100ms later (no gap fabrication)
            ev(t0 + 100_000, UsageEventKind.ACTIVITY_PAUSED, "com.chat.app", "ThreadActivity"),
            ev(t0 + 100_100, UsageEventKind.ACTIVITY_RESUMED, "com.chat.app", "ProfileActivity"),
            ev(t0 + 150_100, UsageEventKind.ACTIVITY_PAUSED, "com.chat.app", "ProfileActivity")
        )

        val recon = SessionReconstructionEngine.reconstruct(
            events = events,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 200_000)
        )
        val totals = aggregateForDate(recon.closedSessions, "2026-04-10")

        // Exact: 100,000ms + 50,000ms = 150,000ms (neither overlapping 5s nor 100ms gap fabricated)
        assertEquals(150_000L, totals.perPackageMillis["com.chat.app"])
        assertEquals(150_000L, totals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 3: Split-screen / floating window (API 29+ multi-resume vs API 28 single-window)
    // -------------------------------------------------------------------------

    @Test
    fun scenario03_splitScreenIntervalUnionAndApi28SingleWindow() {
        val t0 = utcMs(2026, 4, 10, 11, 0, 0)
        val splitEvents = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            // YouTube runs 0..180s; WhatsApp overlaps in split-screen for the middle 30..150s (120s)
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.google.android.youtube", "WatchActivity"),
            ev(t0 + 30_000, UsageEventKind.ACTIVITY_RESUMED, "com.whatsapp", "HomeActivity"),
            ev(t0 + 150_000, UsageEventKind.ACTIVITY_PAUSED, "com.whatsapp", "HomeActivity"),
            ev(t0 + 180_000, UsageEventKind.ACTIVITY_PAUSED, "com.google.android.youtube", "WatchActivity")
        )

        // API 29+ multi-resume: YouTube = 180s, WhatsApp = 120s, Total Device = 180s (NOT 300s)
        val reconApi35 = SessionReconstructionEngine.reconstruct(
            events = splitEvents,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 200_000)
        )
        val totalsApi35 = aggregateForDate(reconApi35.closedSessions, "2026-04-10")
        assertEquals(180_000L, totalsApi35.perPackageMillis["com.google.android.youtube"])
        assertEquals(120_000L, totalsApi35.perPackageMillis["com.whatsapp"])
        assertEquals(180_000L, totalsApi35.totalDeviceMillis)
        assertTrue(reconApi35.closedSessions.any { it.isMultiWindowOverlap })

        // API 28 single-window: WhatsApp MOVE_TO_FOREGROUND implicitly closes YouTube at t0 + 30s
        val reconApi28 = SessionReconstructionEngine.reconstruct(
            events = splitEvents,
            config = ReconstructionConfig(apiLevel = 28, timeZone = utc, nowUtcMs = t0 + 200_000)
        )
        val totalsApi28 = aggregateForDate(reconApi28.closedSessions, "2026-04-10")
        assertEquals(30_000L, totalsApi28.perPackageMillis["com.google.android.youtube"])
        assertEquals(120_000L, totalsApi28.perPackageMillis["com.whatsapp"])
        assertEquals(150_000L, totalsApi28.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 4: Screen locking and unlocking (zero lock-time leakage + held under keyguard)
    // -------------------------------------------------------------------------

    @Test
    fun scenario04_screenLockAndUnlockZeroLeakage() {
        val t0 = utcMs(2026, 4, 10, 12, 0, 0)
        val events = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            // Open 90s -> screen off + keyguard shown (NO ACTIVITY_PAUSED emitted!)
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.reader.app"),
            ev(t0 + 90_000, UsageEventKind.SCREEN_NON_INTERACTIVE),
            ev(t0 + 90_500, UsageEventKind.KEYGUARD_SHOWN),
            // Activity briefly resumes underneath lock screen during notification wake
            ev(t0 + 150_000, UsageEventKind.ACTIVITY_RESUMED, "com.reader.app"),
            // Screen turns back on and unlocks at t0 + 210s (120s locked), then used 90s -> pauses at t0 + 300s
            ev(t0 + 205_000, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0 + 210_000, UsageEventKind.KEYGUARD_HIDDEN),
            ev(t0 + 300_000, UsageEventKind.ACTIVITY_PAUSED, "com.reader.app")
        )

        val recon = SessionReconstructionEngine.reconstruct(
            events = events,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 350_000)
        )
        val totals = aggregateForDate(recon.closedSessions, "2026-04-10")

        // Exactly 90s before lock + 90s after KEYGUARD_HIDDEN = 180s (zero locked leakage)
        assertEquals(180_000L, totals.perPackageMillis["com.reader.app"])
        assertEquals(180_000L, totals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 5: Midnight-spanning sessions & DST (23-hour spring-forward & 25-hour fall-back)
    // -------------------------------------------------------------------------

    @Test
    fun scenario05_midnightSplitAndDstSpringForwardAndFallBack() {
        // Part A: Midnight rollover 23:45 -> 00:20
        val start = utcMs(2026, 4, 10, 23, 45, 0)
        val end = utcMs(2026, 4, 11, 0, 20, 0)
        val events = listOf(
            ev(start - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
            ev(start - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
            ev(start, UsageEventKind.ACTIVITY_RESUMED, "com.google.android.youtube"),
            ev(end, UsageEventKind.ACTIVITY_PAUSED, "com.google.android.youtube")
        )

        val recon = SessionReconstructionEngine.reconstruct(
            events = events,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = end + 10_000)
        )
        val day1 = aggregateForDate(recon.closedSessions, "2026-04-10")
        val day2 = aggregateForDate(recon.closedSessions, "2026-04-11")

        assertEquals(15 * 60_000L, day1.totalDeviceMillis)
        assertEquals(20 * 60_000L, day2.totalDeviceMillis)

        // Part B: DST Spring-Forward in America/New_York (2026-03-08: 02:00 jumps to 03:00 -> 23h day)
        val springStart = tzMs(newYork, 2026, 3, 8, 1, 30, 0)
        val springEnd = springStart + 60 * 60_000L
        val springRecon = SessionReconstructionEngine.reconstruct(
            events = listOf(
                ev(springStart - 500, UsageEventKind.SCREEN_INTERACTIVE),
                ev(springStart - 500, UsageEventKind.KEYGUARD_HIDDEN),
                ev(springStart, UsageEventKind.ACTIVITY_RESUMED, "com.dst.app"),
                ev(springEnd, UsageEventKind.ACTIVITY_PAUSED, "com.dst.app")
            ),
            config = ReconstructionConfig(apiLevel = 35, timeZone = newYork, nowUtcMs = springEnd + 10_000)
        )
        val springTotals = aggregateForDate(springRecon.closedSessions, "2026-03-08")
        assertEquals(60 * 60_000L, springTotals.totalDeviceMillis)

        // Part C: DST Fall-Back in America/New_York (2026-11-01: 02:00 repeats -> 25h day)
        val fallStart = tzMs(newYork, 2026, 11, 1, 0, 30, 0)
        val fallEnd = fallStart + 120 * 60_000L
        val fallRecon = SessionReconstructionEngine.reconstruct(
            events = listOf(
                ev(fallStart - 500, UsageEventKind.SCREEN_INTERACTIVE),
                ev(fallStart - 500, UsageEventKind.KEYGUARD_HIDDEN),
                ev(fallStart, UsageEventKind.ACTIVITY_RESUMED, "com.dst.app"),
                ev(fallEnd, UsageEventKind.ACTIVITY_PAUSED, "com.dst.app")
            ),
            config = ReconstructionConfig(apiLevel = 35, timeZone = newYork, nowUtcMs = fallEnd + 10_000)
        )
        val fallTotals = aggregateForDate(fallRecon.closedSessions, "2026-11-01")
        assertEquals(120 * 60_000L, fallTotals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 6: Device shutdown and restart (graceful & hard crash)
    // -------------------------------------------------------------------------

    @Test
    fun scenario06_deviceShutdownAndHardRebootZeroPoweredOffInflation() {
        val t0 = utcMs(2026, 4, 10, 14, 0, 0)

        // Part A: Hard crash / sudden battery loss (no PAUSED, no DEVICE_SHUTDOWN) -> DEVICE_STARTUP discards unclosed session
        val hardCrashEvents = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            // Clean closed session before crash: 60s
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.good.app"),
            ev(t0 + 60_000, UsageEventKind.ACTIVITY_PAUSED, "com.good.app"),
            // Unclosed session before sudden battery loss (phone stays off 3 hours!)
            ev(t0 + 65_000, UsageEventKind.ACTIVITY_RESUMED, "com.crashed.app"),
            ev(t0 + 3 * 3600_000L, UsageEventKind.DEVICE_STARTUP),
            ev(t0 + 3 * 3600_000L + 5_000, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0 + 3 * 3600_000L + 10_000, UsageEventKind.KEYGUARD_HIDDEN),
            // Post-boot session: 30s
            ev(t0 + 3 * 3600_000L + 15_000, UsageEventKind.ACTIVITY_RESUMED, "com.after.app"),
            ev(t0 + 3 * 3600_000L + 45_000, UsageEventKind.ACTIVITY_PAUSED, "com.after.app")
        )
        val crashRecon = SessionReconstructionEngine.reconstruct(
            events = hardCrashEvents,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 4 * 3600_000L)
        )
        val crashTotals = aggregateForDate(crashRecon.closedSessions, "2026-04-10")
        assertEquals(60_000L, crashTotals.perPackageMillis["com.good.app"])
        assertEquals(null, crashTotals.perPackageMillis["com.crashed.app"])
        assertEquals(30_000L, crashTotals.perPackageMillis["com.after.app"])
        assertEquals(90_000L, crashTotals.totalDeviceMillis)

        // Part B: Graceful reboot with DEVICE_SHUTDOWN (clean bounded close at shutdown, zero off-time inflation)
        val gracefulEvents = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.video.app"),
            ev(t0 + 60_000, UsageEventKind.DEVICE_SHUTDOWN),
            ev(t0 + 240_000, UsageEventKind.DEVICE_STARTUP)
        )
        val gracefulRecon = SessionReconstructionEngine.reconstruct(
            events = gracefulEvents,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 300_000)
        )
        val gracefulTotals = aggregateForDate(gracefulRecon.closedSessions, "2026-04-10")
        assertEquals(60_000L, gracefulTotals.perPackageMillis["com.video.app"])
        assertEquals(60_000L, gracefulTotals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 7: Missing ACTIVITY_PAUSED events (STOPPED fallback, orphan guard, 5h cap)
    // -------------------------------------------------------------------------

    @Test
    fun scenario07_missingPausedFallbackAndUnconfirmedCap() {
        val t0 = utcMs(2026, 4, 10, 15, 0, 0)
        val events = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            // Case A: PAUSED dropped, closed by ACTIVITY_STOPPED at +45s
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.fallback.app", "Main"),
            ev(t0 + 45_000, UsageEventKind.ACTIVITY_STOPPED, "com.fallback.app", "Main"),
            // Case B: Orphan PAUSED with no matching RESUMED -> MUST be ignored (zero fabricated usage)
            ev(t0 + 60_000, UsageEventKind.ACTIVITY_PAUSED, "com.orphan.app", "Ghost"),
            // Case C: Unclosed session open > 5 hours with zero events -> flagged unconfirmed, never inflated
            ev(t0 + 100_000, UsageEventKind.ACTIVITY_RESUMED, "com.stuck.app", "Stuck")
        )

        val nowMs = t0 + 6 * 3600_000L
        val recon = SessionReconstructionEngine.reconstruct(
            events = events,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = nowMs)
        )
        val totals = aggregateForDate(recon.closedSessions, "2026-04-10")

        assertEquals(45_000L, totals.perPackageMillis["com.fallback.app"])
        assertEquals(null, totals.perPackageMillis["com.orphan.app"])
        assertEquals(1, recon.openSessions.size)
        assertTrue(recon.openSessions.first().isFlaggedUnconfirmed)
    }

    // -------------------------------------------------------------------------
    // Scenario 8: Duplicate ACTIVITY_RESUMED and duplicate identical events
    // -------------------------------------------------------------------------

    @Test
    fun scenario08_duplicateEventsPreserveOriginalStartTimestamp() {
        val t0 = utcMs(2026, 4, 10, 16, 0, 0)
        val events = listOf(
            ev(t0, UsageEventKind.SCREEN_INTERACTIVE),
            ev(t0, UsageEventKind.KEYGUARD_HIDDEN),
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.dup.app", "Home"),
            // Exact duplicate event from overlapping query window
            ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.dup.app", "Home"),
            // Consecutive duplicate RESUMED 30s later -> MUST keep original t0 start, not truncate!
            ev(t0 + 30_000, UsageEventKind.ACTIVITY_RESUMED, "com.dup.app", "Home"),
            ev(t0 + 120_000, UsageEventKind.ACTIVITY_PAUSED, "com.dup.app", "Home"),
            ev(t0 + 120_000, UsageEventKind.ACTIVITY_PAUSED, "com.dup.app", "Home")
        )

        val recon = SessionReconstructionEngine.reconstruct(
            events = events,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = t0 + 180_000)
        )
        val totals = aggregateForDate(recon.closedSessions, "2026-04-10")

        assertEquals(120_000L, totals.perPackageMillis["com.dup.app"])
        assertEquals(120_000L, totals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Scenario 9: Delayed / late-arriving events + Refresh stability (never drops on refresh!)
    // -------------------------------------------------------------------------

    @Test
    fun scenario09_delayedEventsAndRefreshStabilityNeverDecreaseTotal() = runBlocking {
        val t0 = utcMs(2026, 4, 10, 14, 0, 0)
        val clock = FakeClock(wallMs = t0 + 120_000, elapsedMs = 1_000_000L, tz = utc)

        // Sync 1 at 14:02:00: App A closed 14:00:00..14:01:00 (60s). App B opened at 14:01:10 and
        // its PAUSED at 14:01:40 is delayed in binder queue; user has ALREADY switched into Build at 14:01:55.
        val source = FakeEventSource(
            events = listOf(
                ev(t0 - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
                ev(t0 - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
                ev(t0 + 0, UsageEventKind.ACTIVITY_RESUMED, "com.app.a"),
                ev(t0 + 60_000, UsageEventKind.ACTIVITY_PAUSED, "com.app.a"),
                ev(t0 + 70_000, UsageEventKind.ACTIVITY_RESUMED, "com.app.b"),
                // Build is now foregrounded while viewing dashboard
                ev(t0 + 115_000, UsageEventKind.ACTIVITY_RESUMED, buildPkg)
            )
        )
        val sync = UsageLedgerSynchronizer(db.usageLedgerDao(), source, clock, buildPkg)
        val date = IsleDate(2026, 4, 10)

        // Reading while viewing Build filters live projection to Build only -> does NOT over-project stale App B!
        val snap1 = sync.syncAndReadDay(
            date = date,
            excludedPackages = emptySet(),
            dayStartHour = 0,
            forceSync = true,
            projectedPackagesFilter = setOf(buildPkg),
            buildSlices = { _, _ -> emptyList() }
        )
        // App A (60s closed) + Build (5s live) = 65s
        assertEquals(65_000L, snap1.totalCountedMillis)
        assertEquals(MeasurementSource.LEDGER_PLUS_LIVE, snap1.measurementSource)

        // Sync 2 at 14:02:10: Delayed PAUSED for App B at 14:01:40 arrives inside 60s re-ingestion overlap!
        clock.advance(10_000L)
        source.events = source.events + ev(t0 + 100_000, UsageEventKind.ACTIVITY_PAUSED, "com.app.b")

        val snap2 = sync.syncAndReadDay(
            date = date,
            excludedPackages = emptySet(),
            dayStartHour = 0,
            forceSync = true,
            projectedPackagesFilter = setOf(buildPkg),
            buildSlices = { _, _ -> emptyList() }
        )
        // App A (60s) + App B (30s newly closed) + Build (15s live) = 105s (>= 65s, NEVER dropped!)
        assertEquals(105_000L, snap2.totalCountedMillis)
        assertTrue(snap2.totalCountedMillis >= snap1.totalCountedMillis)

        // Verify unclosed Build session was NEVER persisted to Room `usage_sessions`
        val persistedRows = db.usageLedgerDao().getSessionsForDate("2026-04-10")
        assertTrue(persistedRows.none { it.packageName == buildPkg })
        assertEquals(2, persistedRows.size) // Only closed App A and closed App B
    }

    // -------------------------------------------------------------------------
    // Scenario 10: Timezone change preserves UTC timestamps and local-date attribution
    // -------------------------------------------------------------------------

    @Test
    fun scenario10_timezoneChangePreservesFinalizedHistoryAndDetectsShift() = runBlocking {
        val t0 = utcMs(2026, 4, 10, 10, 0, 0)
        val clock = FakeClock(wallMs = t0 + 600_000, elapsedMs = 2_000_000L, tz = utc)
        val source = FakeEventSource(
            events = listOf(
                ev(t0 - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
                ev(t0 - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
                ev(t0, UsageEventKind.ACTIVITY_RESUMED, "com.travel.app"),
                ev(t0 + 300_000, UsageEventKind.ACTIVITY_PAUSED, "com.travel.app")
            )
        )
        val sync = UsageLedgerSynchronizer(db.usageLedgerDao(), source, clock, buildPkg)
        val out1 = sync.syncIncremental(0)
        assertEquals(LedgerSyncStatus.SYNCED, out1.status)
        assertFalse(out1.timezoneChanged)

        // User flies to Tokyo (UTC+9) 1 hour later
        clock.advance(3600_000L)
        clock.tz = TimeZone.getTimeZone("Asia/Tokyo")
        val out2 = sync.syncIncremental(0)
        assertTrue(out2.timezoneChanged)

        // Original UTC session persisted for 2026-04-10 stays intact with exact 300s duration
        val rows = db.usageLedgerDao().getSessionsForDate("2026-04-10")
        assertEquals(1, rows.size)
        assertEquals(300_000L, rows.first().durationMs)
        assertEquals(t0, rows.first().startUtcMs)
        assertEquals(t0 + 300_000L, rows.first().endUtcMs)
    }

    // -------------------------------------------------------------------------
    // Scenario 11: Manual / NTP clock jump freezes finalized historical days
    // -------------------------------------------------------------------------

    @Test
    fun scenario11_clockJumpFreezesFinalizedHistoricalDaysWithoutCorruption() = runBlocking {
        val day1Start = utcMs(2026, 4, 10, 10, 0, 0)
        val day2Now = utcMs(2026, 4, 11, 12, 0, 0)
        val clock = FakeClock(wallMs = day2Now, elapsedMs = 5_000_000L, tz = utc, boot = 3)
        val source = FakeEventSource(
            events = listOf(
                ev(day1Start - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
                ev(day1Start - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
                ev(day1Start, UsageEventKind.ACTIVITY_RESUMED, "com.history.app"),
                ev(day1Start + 1_800_000, UsageEventKind.ACTIVITY_PAUSED, "com.history.app") // 30m on Day 1
            )
        )
        val sync = UsageLedgerSynchronizer(db.usageLedgerDao(), source, clock, buildPkg)
        val out1 = sync.syncIncremental(0)
        assertEquals(LedgerSyncStatus.SYNCED, out1.status)

        val beforeJump = db.usageLedgerDao().getSessionsForDate("2026-04-10")
        assertEquals(1, beforeJump.size)
        assertTrue(beforeJump.first().isFinalized)
        assertEquals(1_800_000L, beforeJump.first().durationMs)

        // User manually sets system clock backward by 3 hours (wall jumps -3h while elapsed advances +10s)
        clock.wallMs -= 3 * 3600_000L
        clock.elapsedMs += 10_000L
        // UsageStatsService shifts old event timestamps backward by -3h
        source.events = source.events.map { it.copy(timestampMs = it.timestampMs - 3 * 3600_000L) }

        val out2 = sync.syncIncremental(0)
        assertTrue(out2.clockJumpDetected)
        assertEquals(LedgerSyncStatus.SKIPPED_CLOCK_ANOMALY_FROZEN, out2.status)

        // Finalized Day 1 row in Room MUST remain untouched (exact 30m, no duplicate shifted row!)
        val afterJump = db.usageLedgerDao().getSessionsForDate("2026-04-10")
        assertEquals(1, afterJump.size)
        assertEquals(1_800_000L, afterJump.first().durationMs)
    }

    // -------------------------------------------------------------------------
    // Scenario 12: Permission revocation preserves history & restoration backfills cleanly
    // -------------------------------------------------------------------------

    @Test
    fun scenario12_permissionRevocationPreservesLedgerAndRestorationBackfills() = runBlocking {
        val t0 = utcMs(2026, 4, 10, 9, 0, 0)
        val clock = FakeClock(wallMs = t0 + 600_000, elapsedMs = 1_000_000L, tz = utc)
        val source = FakeEventSource(
            events = listOf(
                ev(t0 - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
                ev(t0 - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
                ev(t0, UsageEventKind.ACTIVITY_RESUMED, "com.keep.app"),
                ev(t0 + 300_000, UsageEventKind.ACTIVITY_PAUSED, "com.keep.app")
            ),
            permissionGranted = true
        )
        val sync = UsageLedgerSynchronizer(db.usageLedgerDao(), source, clock, buildPkg)
        assertEquals(LedgerSyncStatus.SYNCED, sync.syncIncremental(0).status)

        // Revoke Usage Access permission -> sync halts cleanly without writing zeros over Room!
        source.permissionGranted = false
        val revokedOut = sync.syncIncremental(0)
        assertEquals(LedgerSyncStatus.SKIPPED_NO_PERMISSION, revokedOut.status)

        val snapshotWhileRevoked = sync.readDaySnapshotFromLedger(
            date = IsleDate(2026, 4, 10),
            excludedPackages = emptySet(),
            dayStartHour = 0,
            includeLiveProjection = false,
            buildSlices = { _, _ -> emptyList() }
        )
        assertEquals(300_000L, snapshotWhileRevoked.totalCountedMillis)

        // Restore permission 20 minutes later with a new closed session -> backfills seamlessly
        clock.advance(20 * 60_000L)
        source.permissionGranted = true
        source.events = source.events + listOf(
            ev(t0 + 700_000, UsageEventKind.ACTIVITY_RESUMED, "com.keep.app"),
            ev(t0 + 1_000_000, UsageEventKind.ACTIVITY_PAUSED, "com.keep.app")
        )
        val restoredOut = sync.syncIncremental(0)
        assertEquals(LedgerSyncStatus.SYNCED, restoredOut.status)

        val snapshotAfterRestore = sync.readDaySnapshotFromLedger(
            date = IsleDate(2026, 4, 10),
            excludedPackages = emptySet(),
            dayStartHour = 0,
            includeLiveProjection = false,
            buildSlices = { _, _ -> emptyList() }
        )
        assertEquals(600_000L, snapshotAfterRestore.totalCountedMillis)
    }

    // -------------------------------------------------------------------------
    // OS Event Eviction Protection (Historical Days Read Exclusively From Room)
    // -------------------------------------------------------------------------

    @Test
    fun historicalDaySurvivesOsEventLogEvictionWithoutDropping() = runBlocking {
        val day1Start = utcMs(2026, 4, 1, 10, 0, 0)
        val clock = FakeClock(wallMs = day1Start + 3_600_000L, elapsedMs = 1_000_000L, tz = utc)
        val source = FakeEventSource(
            events = listOf(
                ev(day1Start - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
                ev(day1Start - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
                ev(day1Start, UsageEventKind.ACTIVITY_RESUMED, "com.focus.app"),
                ev(day1Start + 2_400_000L, UsageEventKind.ACTIVITY_PAUSED, "com.focus.app") // 40m
            )
        )
        val sync = UsageLedgerSynchronizer(db.usageLedgerDao(), source, clock, buildPkg)
        sync.syncIncremental(0)

        // Fast-forward 10 days: Android evicts Day 1 from UsageStatsService completely!
        clock.advance(10L * 24L * 3600_000L)
        source.events = emptyList()

        val day1Snap = sync.syncAndReadDay(
            date = IsleDate(2026, 4, 1),
            excludedPackages = emptySet(),
            dayStartHour = 0,
            forceSync = true,
            buildSlices = { _, _ -> emptyList() }
        )
        assertEquals(2_400_000L, day1Snap.totalCountedMillis)
    }

    // -------------------------------------------------------------------------
    // Real `adb shell dumpsys usagestats` Trace Verification (0 ms discrepancy)
    // -------------------------------------------------------------------------

    @Test
    fun dumpsysUsageStatsTraceReconstructsWithZeroMsDiscrepancy() {
        val dumpsysTrace = """
            In-memory daily stats
              time="2026-04-12 09:00:00" type=SCREEN_INTERACTIVE package=android flags=0x0
              time="2026-04-12 09:00:01" type=KEYGUARD_HIDDEN package=android flags=0x0
              time="2026-04-12 09:00:05" type=ACTIVITY_RESUMED package=com.google.android.youtube class=com.google.android.apps.youtube.app.watchwhile.WatchWhileActivity instanceId=111 flags=0x0
              time="2026-04-12 09:05:05" type=ACTIVITY_RESUMED package=com.whatsapp class=com.whatsapp.HomeActivity instanceId=222 flags=0x0
              time="2026-04-12 09:10:05" type=ACTIVITY_PAUSED package=com.whatsapp class=com.whatsapp.HomeActivity instanceId=222 flags=0x0
              time="2026-04-12 09:15:05" type=ACTIVITY_PAUSED package=com.google.android.youtube class=com.google.android.apps.youtube.app.watchwhile.WatchWhileActivity instanceId=111 flags=0x0
              time="2026-04-12 09:15:10" type=SCREEN_NON_INTERACTIVE package=android flags=0x0
        """.trimIndent()

        val parsedEvents = DumpsysUsageStatsParser.parseEvents(dumpsysTrace, timeZone = utc)
        assertEquals(7, parsedEvents.size)

        val nowMs = utcMs(2026, 4, 12, 9, 20, 0)
        val recon = SessionReconstructionEngine.reconstruct(
            events = parsedEvents,
            config = ReconstructionConfig(apiLevel = 35, timeZone = utc, nowUtcMs = nowMs)
        )
        val totals = aggregateForDate(recon.closedSessions, "2026-04-12")

        // Exact 0 ms discrepancy: YouTube = 15m (900,000ms), WhatsApp = 5m (300,000ms), Total Device = 15m (900,000ms)
        assertEquals(900_000L, totals.perPackageMillis["com.google.android.youtube"])
        assertEquals(300_000L, totals.perPackageMillis["com.whatsapp"])
        assertEquals(900_000L, totals.totalDeviceMillis)
    }

    // -------------------------------------------------------------------------
    // Room v10 -> v11 Non-Destructive Migration & Schema Privacy Verification
    // -------------------------------------------------------------------------

    @Test
    fun roomMigration10To11PreservesExistingDataAndOmitsClassNameColumn() {
        val dbName = "migration_10_11_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a realistic v10 SQLite database with an existing daily_usage row
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(10) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `daily_usage` (
                            `dateIso` TEXT NOT NULL,
                            `screenTimeMinutes` INTEGER NOT NULL,
                            `goalMinutes` INTEGER NOT NULL,
                            `energyRemaining` INTEGER NOT NULL,
                            `coinsEarned` INTEGER NOT NULL,
                            `isUnderGoal` INTEGER NOT NULL,
                            `isVacation` INTEGER NOT NULL,
                            `isFinalized` INTEGER NOT NULL,
                            `topAppsSummary` TEXT NOT NULL,
                            PRIMARY KEY(`dateIso`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO `daily_usage` VALUES
                        ('2026-04-09', 87, 120, 40, 25, 1, 0, 1, 'YouTube:45|Chrome:42')
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        IsleDatabase.MIGRATION_10_11.migrate(rawDb)

        // 1. Existing daily_usage row is preserved untouched
        rawDb.query("SELECT screenTimeMinutes, topAppsSummary FROM daily_usage WHERE dateIso = '2026-04-09'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(87, c.getInt(0))
            assertEquals("YouTube:45|Chrome:42", c.getString(1))
        }

        // 2. Privacy invariant: usage_sessions exists and does NOT contain a class_name column
        val columns = mutableSetOf<String>()
        rawDb.query("PRAGMA table_info(`usage_sessions`)").use { c ->
            while (c.moveToNext()) {
                columns.add(c.getString(c.getColumnIndexOrThrow("name")))
            }
        }
        assertTrue(columns.contains("session_id"))
        assertTrue(columns.contains("package_name"))
        assertTrue(columns.contains("local_date"))
        assertTrue(columns.contains("is_finalized"))
        assertFalse("class_name must NOT be persisted in SQLite for privacy", columns.contains("class_name"))

        // 3. screen_intervals and sync_state tables exist
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('screen_intervals','sync_state')").use { c ->
            assertEquals(2, c.count)
        }

        rawDb.close()
        helper.close()
        dbFile.delete()
    }

    // -------------------------------------------------------------------------
    // WorkManager Offline 6h Periodic Harvest & Lifecycle Trigger Verification
    // -------------------------------------------------------------------------

    @Test
    fun workManagerSchedules6HourOfflinePeriodicHarvestAndLifecycleReconciliation() {
        val wmConfig = Configuration.Builder()
            .setExecutor(androidx.work.testing.SynchronousExecutor())
            .setTaskExecutor(androidx.work.testing.SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, wmConfig)
        val wm = WorkManager.getInstance(context)

        // Trigger lifecycle broadcast (BOOT_COMPLETED) -> registers 6h periodic + one-time job
        val receiver = UsageLifecycleReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val validStates = setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.SUCCEEDED)

        val periodicInfos = wm.getWorkInfosForUniqueWork(UsageSyncScheduler.PERIODIC_WORK_NAME).get()
        assertEquals(1, periodicInfos.size)
        val periodic = periodicInfos.first()
        assertTrue("Unexpected periodic state: ${periodic.state}", periodic.state in validStates)
        assertEquals(NetworkType.NOT_REQUIRED, periodic.constraints.requiredNetworkType)

        val oneTimeInfos = wm.getWorkInfosForUniqueWork(UsageSyncScheduler.ONE_TIME_WORK_NAME).get()
        assertEquals(1, oneTimeInfos.size)
        assertTrue("Unexpected one-time state: ${oneTimeInfos.first().state}", oneTimeInfos.first().state in validStates)
        assertEquals(NetworkType.NOT_REQUIRED, oneTimeInfos.first().constraints.requiredNetworkType)
    }

    // -------------------------------------------------------------------------
    // Opening Build Itself Does Not Create Phantom Usage Or Inflate Total
    // -------------------------------------------------------------------------

    @Test
    fun openingBuildDoesNotCreatePhantomUsageOrInflateTotal() = runBlocking {
        val t0 = utcMs(2026, 4, 10, 18, 0, 0)
        val clock = FakeClock(wallMs = t0 + 900_000L, elapsedMs = 5_000_000L, tz = utc)
        val source = FakeEventSource(
            events = listOf(
                ev(t0 - 1_000, UsageEventKind.SCREEN_INTERACTIVE),
                ev(t0 - 1_000, UsageEventKind.KEYGUARD_HIDDEN),
                // 15 minutes of YouTube closed right before opening Build
                ev(t0, UsageEventKind.ACTIVITY_RESUMED, "com.google.android.youtube"),
                ev(t0 + 900_000L, UsageEventKind.ACTIVITY_PAUSED, "com.google.android.youtube"),
                // User opens Build right at t0 + 900s (0ms elapsed yet)
                ev(t0 + 900_000L, UsageEventKind.ACTIVITY_RESUMED, context.packageName)
            )
        )
        val ds = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { File(tempDir, "prefs_phantom.preferences_pb") }
        )
        val prefs = IslePreferences(context, ds)
        val repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = File(tempDir, "backups"),
            clockOverride = clock,
            usageEventSourceOverride = source
        )

        repo.liveUsageEngine.onAppResumed(triggerInitialRecompute = false)
        val syncResult = repo.syncTodayAndRollover()

        // Exactly 900,000ms (15m) — zero phantom inflation from opening Build!
        assertEquals(900_000L, syncResult.todayMillis)
        assertEquals(15, syncResult.todayMinutes)
        assertNotNull(db.usageLedgerDao().getSyncState())

        repo.liveUsageEngine.onAppPaused()
    }
}
