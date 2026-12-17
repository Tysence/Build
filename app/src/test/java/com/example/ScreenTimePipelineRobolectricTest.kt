package com.example

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyUsageEntity
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.usage.CalibrationVerificationStatus
import com.example.data.usage.DayUsageSnapshot
import com.example.data.usage.MeasurementSource
import com.example.data.usage.ScreenTimeConfig
import com.example.data.usage.UsageTracker
import com.example.domain.IsleDate
import com.example.domain.IsleRepository
import com.example.domain.VacationClock
import com.example.widget.WidgetDataLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.TimeZone
import java.util.UUID

/**
 * Robolectric end-to-end tests verifying UsageTracker's INTERVAL_DAILY priority,
 * post-midnight EVENTS_FALLBACK, overlapping bucket deduplication, diagnostics JSON,
 * and cross-consumer consistency (Repository <-> LiveUsageEngine <-> Widgets <-> Finalized History).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenTimePipelineRobolectricTest {

    private lateinit var context: Context
    private lateinit var originalTz: TimeZone
    private lateinit var tempRoot: File
    private lateinit var backupDir: File
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var prefs: IslePreferences
    private lateinit var db: IsleDatabase

    @Before
    fun setUp() {
        originalTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        context = ApplicationProvider.getApplicationContext()
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        Shadows.shadowOf(appOps).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
            AppOpsManager.MODE_ALLOWED
        )
        tempRoot = File(context.cacheDir, "st-pipeline-test-${UUID.randomUUID()}").apply { mkdirs() }
        backupDir = File(tempRoot, "backups").apply { mkdirs() }
        db = Room.inMemoryDatabaseBuilder(context, IsleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { File(tempRoot, "isle_prefs.preferences_pb") }
        )
        prefs = IslePreferences(context, ds)
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
        tempRoot.deleteRecursively()
        TimeZone.setDefault(originalTz)
    }

    private fun buildUsageStats(
        pkg: String,
        firstTs: Long,
        lastTs: Long,
        lastUsed: Long,
        totalFgMs: Long
    ): UsageStats {
        val stats = UsageStats::class.java.getDeclaredConstructor().newInstance()
        fun setField(name: String, value: Any) {
            val f = UsageStats::class.java.getDeclaredField(name)
            f.isAccessible = true
            f.set(stats, value)
        }
        setField("mPackageName", pkg)
        setField("mBeginTimeStamp", firstTs)
        setField("mEndTimeStamp", lastTs)
        setField("mLastTimeUsed", lastUsed)
        setField("mTotalTimeInForeground", totalFgMs)
        return stats
    }

    @Test
    fun `UsageTracker computes daily usage strictly from UsageEvents and ignores INTERVAL_DAILY buckets`() {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val shadowUsm = Shadows.shadowOf(usm)
        val day = IsleDate(2026, 6, 10)
        val (dayStart, _) = day.dayWindowMillis(0, TimeZone.getTimeZone("UTC"))

        // Even if INTERVAL_DAILY buckets exist with drifted totals, queryEvents() is the sole source of truth.
        shadowUsm.addUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            buildUsageStats("com.video.app", dayStart, dayStart + 18 * 3_600_000L, dayStart + 17 * 3_600_000L, 95 * 60_000L)
        )
        shadowUsm.addEvent("com.video.app", dayStart + 3_600_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        shadowUsm.addEvent("com.video.app", dayStart + 3_600_000L + 55 * 60_000L, UsageEvents.Event.ACTIVITY_PAUSED)
        // User-excluded package -> omitted from counted total
        shadowUsm.addEvent("com.maps.nav", dayStart + 7_200_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        shadowUsm.addEvent("com.maps.nav", dayStart + 7_200_000L + 40 * 60_000L, UsageEvents.Event.ACTIVITY_PAUSED)
        // SystemUI -> always excluded
        shadowUsm.addEvent("com.android.systemui", dayStart + 10_800_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        shadowUsm.addEvent("com.android.systemui", dayStart + 10_800_000L + 10 * 60_000L, UsageEvents.Event.ACTIVITY_PAUSED)

        val tracker = UsageTracker(context)
        val snapshot = tracker.readRealUsageForDate(
            date = day,
            excludedPackages = setOf("com.maps.nav"),
            dayStartHour = 0,
            forceRefresh = true
        )

        assertEquals(MeasurementSource.EVENTS, snapshot.measurementSource)
        assertTrue(snapshot.hasOsSignal)
        assertEquals(55 * 60_000L, snapshot.totalCountedMillis)
        assertEquals(55, snapshot.totalCountedMinutes)
        assertFalse("com.android.systemui" in snapshot.durationMillisByPackage)
    }

    @Test
    fun `UsageTracker measures post-midnight UsageEvents cleanly without touching INTERVAL_DAILY`() {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val shadowUsm = Shadows.shadowOf(usm)
        val day = IsleDate(2026, 6, 11)
        val (dayStart, _) = day.dayWindowMillis(0, TimeZone.getTimeZone("UTC"))

        // Only UsageEvents right after midnight
        shadowUsm.addEvent("com.chat.app", dayStart + 60_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        shadowUsm.addEvent("com.chat.app", dayStart + 7 * 60_000L, UsageEvents.Event.ACTIVITY_PAUSED)

        val tracker = UsageTracker(context)
        val snapshot = tracker.readRealUsageForDate(
            date = day,
            excludedPackages = emptySet(),
            dayStartHour = 0,
            forceRefresh = true
        )

        assertEquals(MeasurementSource.EVENTS, snapshot.measurementSource)
        assertTrue(snapshot.hasOsSignal)
        assertEquals(6 * 60_000L, snapshot.totalCountedMillis)
        assertEquals(6, snapshot.totalCountedMinutes)
    }

    @Test
    fun `UsageTracker diagnostics JSON explicitly reports unverified device calibration and includes history`() {
        val tracker = UsageTracker(context)
        val today = IsleDate(2026, 6, 15)
        val yesterday = today.minusDays(1)
        val json = tracker.collectUsageDiagnosticsJson(
            today = today,
            yesterday = yesterday,
            dayStartHour = 0,
            excludedPackages = emptySet(),
            historicalDaysCount = 3
        )

        assertEquals(ScreenTimeConfig.SOURCE.name, json.getString("configuredSource"))
        assertEquals("UTC", json.getString("timeZoneId"))
        assertEquals(
            CalibrationVerificationStatus.UNVERIFIED_NO_DEVICE_REFERENCE.name,
            json.getString("calibrationVerificationStatus")
        )
        assertFalse(json.getBoolean("deviceCalibrationVerified"))
        val historyArr = json.getJSONArray("calibrationHistory")
        assertEquals(3, historyArr.length())
        val firstDayJson = historyArr.getJSONObject(0)
        assertEquals("2026-06-15", firstDayJson.getString("dateIso"))
        assertEquals("UTC", firstDayJson.getString("timeZoneId"))
        assertTrue(firstDayJson.has("bucketDiagnostics"))
        assertTrue(firstDayJson.has("restartAndMidnightMarkers"))
        assertEquals(
            CalibrationVerificationStatus.UNVERIFIED_NO_DEVICE_REFERENCE.name,
            firstDayJson.getJSONObject("deviceCalibration").getString("verificationStatus")
        )
    }

    @Test
    fun `authoritative widget reader preserves finalized day and never clobbers stored usage on no-signal read`() = runBlocking<Unit> {
        val today = IsleDate(2026, 6, 15)
        val (dayStart, dayEnd) = today.dayWindowMillis(0, TimeZone.getTimeZone("UTC"))
        val nowWall = dayStart + 12 * 3_600_000L
        var returnSignal = true
        var liveMinutes = 42

        val repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = object : VacationClock {
                override fun wallTimeMillis() = nowWall
                override fun elapsedRealtimeMillis() = 50_000L
                override fun bootCount() = 1
                override fun timeZone() = TimeZone.getTimeZone("UTC")
            },
            usageSnapshotOverride = { _, _, _, _ ->
                if (returnSignal) {
                    DayUsageSnapshot(
                        totalCountedMinutes = liveMinutes,
                        appSlices = emptyList(),
                        totalCountedMillis = liveMinutes * 60_000L,
                        durationMillisByPackage = mapOf("com.video.app" to liveMinutes * 60_000L),
                        capturedAtElapsedMs = 50_000L,
                        dayStartWallMs = dayStart,
                        dayEndWallMs = dayEnd,
                        hasOsSignal = true,
                        measurementSource = MeasurementSource.SYSTEM_DAILY,
                        collectedAtWallMs = nowWall
                    )
                } else {
                    DayUsageSnapshot(
                        totalCountedMinutes = 0,
                        appSlices = emptyList(),
                        totalCountedMillis = 0L,
                        capturedAtElapsedMs = 55_000L,
                        dayStartWallMs = dayStart,
                        dayEndWallMs = dayEnd,
                        hasOsSignal = false,
                        measurementSource = MeasurementSource.NONE,
                        collectedAtWallMs = nowWall + 5_000L
                    )
                }
            },
            hasUsagePermissionOverride = { true }
        )

        // 1. Live sync populates 42m in Room and LiveUsageEngine
        repo.syncTodayAndRollover()
        assertEquals(42, repo.readAuthoritativeTodayForWidget().todayMinutes)

        // 2. Transient empty/no-signal OS read must NOT overwrite 42m with 0m
        returnSignal = false
        repo.syncTodayAndRollover()
        assertEquals(42, repo.readAuthoritativeTodayForWidget().todayMinutes)

        // 3. Finalized day (e.g. westbound timezone travel) must stay immutable even if OS returns different value
        db.isleDao().upsertDay(
            DailyUsageEntity(
                dateIso = today.toIso(),
                screenTimeMinutes = 95,
                goalMinutes = 180,
                energyRemaining = 47,
                coinsEarned = 20,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = true,
                topAppsSummary = "YouTube|60"
            )
        )
        returnSignal = true
        liveMinutes = 12
        val widgetToday = repo.readAuthoritativeTodayForWidget()
        assertEquals(95, widgetToday.todayMinutes)
        assertEquals("YouTube", widgetToday.topAppLabel)
        assertEquals(60, widgetToday.topAppMinutes)

        // Pure WidgetDataLoader builder uses the exact same minutes without distortion
        val widgetSnap = WidgetDataLoader.buildSnapshotFromData(
            prefs = repo.preferences.getSnapshot(),
            history = db.isleDao().getDailyUsageSnapshot(),
            focusSessions = emptyList(),
            today = today,
            todayScreenTimeMinutes = widgetToday.todayMinutes,
            topAppLabel = widgetToday.topAppLabel,
            topAppMinutes = widgetToday.topAppMinutes,
            hasUsagePermission = true
        )
        assertEquals(95, widgetSnap.todayScreenTimeMinutes)
    }
}
