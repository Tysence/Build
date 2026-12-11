package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppUsageSlice
import com.example.data.local.DailyUsageEntity
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.local.TopAppsCodec
import com.example.data.usage.DayUsageSnapshot
import com.example.domain.ExpressStatsCalculator
import com.example.domain.IslandEconomy
import com.example.domain.IsleDate
import com.example.domain.IsleRepository
import com.example.domain.StreakCalculator
import com.example.domain.VacationClock
import com.example.guard.GuardAction
import com.example.guard.LimitGuardPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenTimeRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: IsleDatabase
    private lateinit var tempRoot: File
    private lateinit var backupDir: File
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var prefs: IslePreferences

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long = 100_000L,
        var boot: Int = 1,
        var tz: TimeZone = TimeZone.getTimeZone("UTC")
    ) : VacationClock {
        override fun wallTimeMillis(): Long = wallMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun bootCount(): Int = boot
        override fun timeZone(): TimeZone = tz
    }

    private fun tzMillis(tz: TimeZone, y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        Calendar.getInstance(tz).apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m - 1)
            set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, min)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempRoot = File(context.cacheDir, "screentime-test-${UUID.randomUUID()}").apply { mkdirs() }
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
    }

    @Test
    fun concurrentRolloverFinalizesOnceWithoutDuplicatingRecordsOrRewards() = runBlocking {
        val utc = TimeZone.getTimeZone("UTC")
        val day1 = IsleDate(2026, 12, 1)
        val day2 = IsleDate(2026, 12, 2)
        val clock = FakeClock(wallMs = tzMillis(utc, 2026, 12, 1, 20, 0), tz = utc)

        val repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = clock,
            hasUsagePermissionOverride = { true },
            usageSnapshotOverride = { date, _, dayStartHour, _ ->
                val (s, e) = date.dayWindowMillis(dayStartHour, utc)
                if (date == day1) {
                    DayUsageSnapshot(
                        totalCountedMinutes = 60,
                        totalCountedMillis = 60L * 60_000L,
                        durationMillisByPackage = mapOf("com.video.app" to 60L * 60_000L),
                        appSlices = listOf(AppUsageSlice("com.video.app", "Video", 60, false)),
                        capturedAtElapsedMs = clock.elapsedMs,
                        dayStartWallMs = s,
                        dayEndWallMs = e,
                        hasOsSignal = true
                    )
                } else {
                    DayUsageSnapshot(
                        totalCountedMinutes = 10,
                        totalCountedMillis = 10L * 60_000L,
                        durationMillisByPackage = mapOf("com.chat.app" to 10L * 60_000L),
                        appSlices = listOf(AppUsageSlice("com.chat.app", "Chat", 10, false)),
                        capturedAtElapsedMs = clock.elapsedMs,
                        dayStartWallMs = s,
                        dayEndWallMs = e,
                        hasOsSignal = true
                    )
                }
            }
        )

        prefs.setDailyGoalMinutes(120)
        // Initial sync on Day 1
        repo.syncTodayAndRollover()
        val initialCoins = prefs.getSnapshot().coins
        val initialEnergy = prefs.getSnapshot().bankedEnergy

        // Advance past midnight into Day 2 and trigger 5 concurrent syncTodayAndRollover calls
        clock.wallMs = tzMillis(utc, 2026, 12, 2, 0, 5)
        clock.elapsedMs += 4L * 3_600_000L
        (1..5).map { async(Dispatchers.IO) { repo.syncTodayAndRollover() } }.awaitAll()

        val allDays = db.isleDao().getDailyUsageSnapshot()
        assertEquals(2, allDays.size)
        val day1Rec = db.isleDao().getDay(day1.toIso())
        assertNotNull(day1Rec)
        assertTrue(day1Rec!!.isFinalized)
        assertEquals(60, day1Rec.screenTimeMinutes)
        assertTrue(day1Rec.isUnderGoal)

        val expectedEnergy = IslandEconomy.calculateDailyEnergy(60, 120)
        val expectedCoins = IslandEconomy.calculateCoinsForUnderGoal(1)
        assertEquals(initialEnergy + expectedEnergy, prefs.getSnapshot().bankedEnergy)
        assertEquals(initialCoins + expectedCoins, prefs.getSnapshot().coins)
    }

    @Test
    fun backwardTimezoneTravelDoesNotOverwriteFinalizedDayOrDoubleAwardRewards() = runBlocking {
        val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
        val la = TimeZone.getTimeZone("America/Los_Angeles")
        val day1 = IsleDate(2026, 12, 1)
        val clock = FakeClock(wallMs = tzMillis(tokyo, 2026, 12, 1, 22, 0), tz = tokyo)

        val repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = clock,
            hasUsagePermissionOverride = { true },
            usageSnapshotOverride = { date, _, dayStartHour, _ ->
                val (s, e) = date.dayWindowMillis(dayStartHour, clock.tz)
                DayUsageSnapshot(
                    totalCountedMinutes = if (date == day1) 40 else 15,
                    totalCountedMillis = (if (date == day1) 40L else 15L) * 60_000L,
                    durationMillisByPackage = mapOf("com.app.a" to (if (date == day1) 40L else 15L) * 60_000L),
                    appSlices = listOf(AppUsageSlice("com.app.a", "App A", if (date == day1) 40 else 15, false)),
                    capturedAtElapsedMs = clock.elapsedMs,
                    dayStartWallMs = s,
                    dayEndWallMs = e,
                    hasOsSignal = true
                )
            }
        )

        prefs.setDailyGoalMinutes(120)
        // Day 1 in Tokyo
        repo.syncTodayAndRollover()

        // Cross midnight in Tokyo -> Day 2 (01:00 JST) finalizes Day 1
        clock.wallMs = tzMillis(tokyo, 2026, 12, 2, 1, 0)
        repo.syncTodayAndRollover()
        val coinsAfterDay1 = prefs.getSnapshot().coins
        val energyAfterDay1 = prefs.getSnapshot().bankedEnergy
        assertTrue(db.isleDao().getDay(day1.toIso())!!.isFinalized)

        // User flies west to Los Angeles -> same instant is still Dec 1 (08:00 PST)!
        clock.tz = la
        repo.syncTodayAndRollover()

        // Day 1 MUST remain finalized (never reverted to isFinalized = false)
        val day1AfterTravel = db.isleDao().getDay(day1.toIso())!!
        assertTrue(day1AfterTravel.isFinalized)
        assertEquals(40, day1AfterTravel.screenTimeMinutes)

        // When LA finally crosses midnight into Dec 2 -> Day 1 MUST NOT pay out a second time!
        clock.wallMs = tzMillis(la, 2026, 12, 2, 1, 0)
        repo.syncTodayAndRollover()
        assertEquals(coinsAfterDay1, prefs.getSnapshot().coins)
        assertEquals(energyAfterDay1, prefs.getSnapshot().bankedEnergy)
    }

    @Test
    fun exclusionFinalizationEvictionPreservationAndUnifiedFeatureConsumersAgree() = runBlocking {
        val utc = TimeZone.getTimeZone("UTC")
        val dayOld = IsleDate(2026, 11, 20)
        val day1 = IsleDate(2026, 12, 1)
        val day2 = IsleDate(2026, 12, 2)
        val clock = FakeClock(wallMs = tzMillis(utc, 2026, 12, 1, 18, 0), tz = utc)

        // Seed an older unfinalized record whose OS events have aged out (hasOsSignal = false)
        db.isleDao().upsertDay(
            DailyUsageEntity(
                dateIso = dayOld.toIso(),
                screenTimeMinutes = 55,
                goalMinutes = 120,
                energyRemaining = 50,
                coinsEarned = 0,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = false,
                topAppsSummary = "Reader|55"
            )
        )

        val repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = clock,
            hasUsagePermissionOverride = { true },
            usageSnapshotOverride = { date, excluded, dayStartHour, _ ->
                val (s, e) = date.dayWindowMillis(dayStartHour, utc)
                when (date) {
                    dayOld -> DayUsageSnapshot(
                        totalCountedMinutes = 0,
                        totalCountedMillis = 0L,
                        appSlices = emptyList(),
                        capturedAtElapsedMs = clock.elapsedMs,
                        dayStartWallMs = s,
                        dayEndWallMs = e,
                        hasOsSignal = false // Evicted by Android!
                    )
                    day1 -> {
                        val videoMs = 90L * 60_000L
                        val chatMs = 30L * 60_000L
                        val countedMs = (if ("com.video" in excluded) 0L else videoMs) +
                            (if ("com.chat" in excluded) 0L else chatMs)
                        val slices = listOf(
                            AppUsageSlice("com.video", "Video", 90, isExcluded = "com.video" in excluded),
                            AppUsageSlice("com.chat", "Chat", 30, isExcluded = "com.chat" in excluded)
                        )
                        DayUsageSnapshot(
                            totalCountedMinutes = (countedMs / 60_000L).toInt(),
                            totalCountedMillis = countedMs,
                            durationMillisByPackage = mapOf("com.video" to videoMs, "com.chat" to chatMs),
                            appSlices = slices,
                            capturedAtElapsedMs = clock.elapsedMs,
                            dayStartWallMs = s,
                            dayEndWallMs = e,
                            hasOsSignal = true
                        )
                    }
                    else -> DayUsageSnapshot(
                        totalCountedMinutes = 20,
                        totalCountedMillis = 20L * 60_000L,
                        durationMillisByPackage = mapOf("com.chat" to 20L * 60_000L),
                        appSlices = listOf(AppUsageSlice("com.chat", "Chat", 20, isExcluded = "com.chat" in excluded)),
                        capturedAtElapsedMs = clock.elapsedMs,
                        dayStartWallMs = s,
                        dayEndWallMs = e,
                        hasOsSignal = true
                    )
                }
            }
        )

        prefs.setDailyGoalMinutes(60)
        // Before excluding Video: Day 1 has 120m (over 60m goal)
        val beforeExclude = repo.syncTodayAndRollover()
        assertEquals(120, beforeExclude.todayMinutes)
        assertEquals(120, repo.liveUsageEngine.liveUsage.value.totalMinutes)
        assertEquals(2, repo.readAppSlicesForDate(day1).size)

        // LimitGuardPolicy uses exact same verified per-package millis
        val videoUsedMs = repo.readPackageUsedMillisToday("com.video", dayStartHour = 0)
        assertEquals(90L * 60_000L, videoUsedMs)
        val guardDecision = LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = "com.video",
            ownPackage = context.packageName,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = prefs.getSnapshot().vacationLockState,
            limitMinutesForPackage = 60,
            usedMillisToday = videoUsedMs,
            nowWallMs = clock.wallMs,
            nowElapsedMs = clock.elapsedMs,
            currentBootCount = 1
        )
        assertEquals(GuardAction.BLOCK_DAILY_LIMIT, guardDecision.action)

        // User excludes Video mid-day -> today drops to 30m (under 60m goal!)
        repo.toggleExcludedApp("com.video", "Video", exclude = true)
        val afterExclude = repo.syncTodayAndRollover()
        assertEquals(30, afterExclude.todayMinutes)
        assertEquals(30, repo.liveUsageEngine.liveUsage.value.totalMinutes)

        // Roll over to Day 2:
        // - dayOld (evicted OS events) MUST preserve its 55m instead of becoming 0m
        // - day1 MUST finalize at verified 30m (NOT stale pre-exclusion 120m!) with Chat|30 topApps
        clock.wallMs = tzMillis(utc, 2026, 12, 2, 0, 10)
        repo.syncTodayAndRollover()

        val finalizedOld = db.isleDao().getDay(dayOld.toIso())!!
        assertTrue(finalizedOld.isFinalized)
        assertEquals(55, finalizedOld.screenTimeMinutes)
        assertEquals("Reader|55", finalizedOld.topAppsSummary)

        val finalizedDay1 = db.isleDao().getDay(day1.toIso())!!
        assertTrue(finalizedDay1.isFinalized)
        assertEquals(30, finalizedDay1.screenTimeMinutes)
        assertTrue(finalizedDay1.isUnderGoal)
        assertEquals(listOf("Chat" to 30), TopAppsCodec.decode(finalizedDay1.topAppsSummary))

        // Verify StreakCalculator, ExpressStatsCalculator, and IslandEconomy all match finalized Day 1
        val allHistory = db.isleDao().getDailyUsageSnapshot()
        val streak = StreakCalculator.calculate(allHistory, today = day2)
        assertEquals(1, streak.currentStreak)
        val overview = ExpressStatsCalculator.computeOverviewMetrics(
            records = allHistory,
            selectedYear = 2026,
            today = day2,
            weekStartsMonday = true,
            last12MonthsMode = false,
            vacationActiveToday = false
        )
        assertEquals(2, overview.completions) // dayOld (55<=120) + day1 (30<=60)
        assertEquals(1, overview.perfectDayStreak) // day1 (30 <= 75% of 60)
        assertFalse(db.isleDao().getDay(day2.toIso())!!.isFinalized)
    }

    @Test
    fun longAbsenceCatchUpFinalizesMostRecentFourteenDaysEndingAtYesterday() = runBlocking {
        val utc = TimeZone.getTimeZone("UTC")
        val lastSeen = IsleDate(2026, 11, 1)
        val returnDay = IsleDate(2026, 11, 28) // 27 days later!
        val clock = FakeClock(wallMs = tzMillis(utc, 2026, 11, 28, 12, 0), tz = utc)

        prefs.updateLastProcessedDate(lastSeen.toIso())
        prefs.setDailyGoalMinutes(120)

        val repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = clock,
            hasUsagePermissionOverride = { true },
            usageSnapshotOverride = { date, _, dayStartHour, _ ->
                val (s, e) = date.dayWindowMillis(dayStartHour, utc)
                DayUsageSnapshot(
                    totalCountedMinutes = 45,
                    totalCountedMillis = 45L * 60_000L,
                    durationMillisByPackage = mapOf("com.app.a" to 45L * 60_000L),
                    appSlices = listOf(AppUsageSlice("com.app.a", "App A", 45, false)),
                    capturedAtElapsedMs = clock.elapsedMs,
                    dayStartWallMs = s,
                    dayEndWallMs = e,
                    hasOsSignal = true
                )
            }
        )

        repo.syncTodayAndRollover()

        val yesterday = returnDay.minusDays(1) // 2026-11-27
        val oldestExpected = yesterday.minusDays(13) // 2026-11-14
        val finalizedDates = db.isleDao().getDailyUsageSnapshot()
            .filter { it.isFinalized }
            .mapNotNull { IsleDate.parse(it.dateIso) }
            .sorted()

        assertEquals(14, finalizedDates.size)
        assertEquals(oldestExpected, finalizedDates.first())
        assertEquals(yesterday, finalizedDates.last())
        assertEquals(yesterday.toIso(), prefs.getSnapshot().lastProcessedDateIso)
    }
}
