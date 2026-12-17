package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.local.CustomNotificationEntity
import com.example.data.local.DailyUsageEntity
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.usage.DayUsageSnapshot
import com.example.domain.CustomNotificationPolicy
import com.example.domain.CustomNotificationType
import com.example.domain.IsleDate
import com.example.domain.IsleRepository
import com.example.domain.NotificationRepeatMode
import com.example.domain.VacationClock
import com.example.notifications.CustomNotificationDisplayer
import com.example.notifications.CustomNotificationScheduler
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomNotificationRobolectricTest {

    private lateinit var app: Application
    private lateinit var db: IsleDatabase
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        val wmConfig = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters
                ): ListenableWorker {
                    return object : androidx.work.Worker(appContext, workerParameters) {
                        override fun doWork(): Result = Result.success()
                    }
                }
            })
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, wmConfig)
        db = Room.inMemoryDatabaseBuilder(app, IsleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun epochUtc(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(utc).apply {
            clear()
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun migration8To9_createsCustomNotificationsTableAndPreservesExistingData() = runBlocking {
        val dbFile = File(app.filesDir, "migration_test_v8_to_v9.db")
        if (dbFile.exists()) dbFile.delete()

        // Create a v8 SQLite database with pre-existing daily_usage row
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_usage` (
                `dateIso` TEXT NOT NULL, `screenTimeMinutes` INTEGER NOT NULL,
                `goalMinutes` INTEGER NOT NULL, `energyRemaining` INTEGER NOT NULL,
                `coinsEarned` INTEGER NOT NULL, `isUnderGoal` INTEGER NOT NULL,
                `isVacation` INTEGER NOT NULL, `isFinalized` INTEGER NOT NULL,
                `topAppsSummary` TEXT NOT NULL, PRIMARY KEY(`dateIso`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `excluded_apps` (
                `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL, PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `app_limits` (
                `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL,
                `limitMinutes` INTEGER NOT NULL, PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `blocked_apps` (
                `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL, PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `placed_pieces` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `itemId` TEXT NOT NULL,
                `layer` TEXT NOT NULL, `gx` INTEGER NOT NULL, `gy` INTEGER NOT NULL,
                `footprintW` INTEGER NOT NULL, `footprintH` INTEGER NOT NULL,
                `flipped` INTEGER NOT NULL, `isStarter` INTEGER NOT NULL, `coinCostPaid` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_placed_pieces_gx_gy_layer` ON `placed_pieces` (`gx`, `gy`, `layer`)"
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `planned_blocks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL,
                `dateIso` TEXT NOT NULL, `startMinutesOfDay` INTEGER NOT NULL,
                `durationMinutes` INTEGER NOT NULL, `categoryName` TEXT NOT NULL, `completedDatesCsv` TEXT NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `focus_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionName` TEXT NOT NULL,
                `dateIso` TEXT NOT NULL, `startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER NOT NULL,
                `plannedSeconds` INTEGER NOT NULL, `durationSeconds` INTEGER NOT NULL, `completed` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_dateIso` ON `focus_sessions` (`dateIso`)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_endedAtMs` ON `focus_sessions` (`endedAtMs`)")
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_thoughts` (
                `dateIso` TEXT NOT NULL, `content` TEXT NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`dateIso`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `user_notes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `content` TEXT NOT NULL,
                `photoPathsEncoded` TEXT NOT NULL, `timeMinutesOfDay` INTEGER NOT NULL, `dateIso` TEXT NOT NULL,
                `createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_user_notes_createdAtMs` ON `user_notes` (`createdAtMs`)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_user_notes_dateIso` ON `user_notes` (`dateIso`)")
        sqlite.execSQL(
            """
            INSERT INTO `daily_usage` VALUES ('2026-04-14', 95, 180, 47, 15, 1, 0, 1, 'Notes|45')
            """.trimIndent()
        )
        sqlite.version = 8
        sqlite.close()

        val migratedDb = Room.databaseBuilder(app, IsleDatabase::class.java, dbFile.absolutePath)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .addMigrations(IsleDatabase.MIGRATION_8_9, IsleDatabase.MIGRATION_9_10, IsleDatabase.MIGRATION_10_11)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = migratedDb.isleDao()
            val preservedDay: DailyUsageEntity? = dao.getDay("2026-04-14")
            assertNotNull(preservedDay)
            assertEquals(95, preservedDay?.screenTimeMinutes)

            val savedId = dao.upsertCustomNotification(
                CustomNotificationEntity(
                    title = "Morning Check-In",
                    message = "Start your day intentionally.",
                    type = CustomNotificationType.TIME_BASED.name,
                    hourOfDay = 8,
                    minute = 30,
                    repeatMode = NotificationRepeatMode.DAILY.name
                )
            )
            assertTrue(savedId > 0L)
            assertEquals(1, dao.getCustomNotificationsSnapshot().size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun timeBasedOnceAndDaily_fireCleanly_preventDuplicates_andAutoDisableOnce() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val dao = db.isleDao()

        val onceId = dao.upsertCustomNotification(
            CustomNotificationEntity(
                title = "One-Time Reminder",
                message = "Take a walk",
                type = CustomNotificationType.TIME_BASED.name,
                isEnabled = true,
                hourOfDay = 10,
                minute = 0,
                repeatMode = NotificationRepeatMode.ONCE.name
            )
        )
        val dailyId = dao.upsertCustomNotification(
            CustomNotificationEntity(
                title = "Daily Pause",
                message = "Breathe deeply",
                type = CustomNotificationType.TIME_BASED.name,
                isEnabled = true,
                hourOfDay = 15,
                minute = 0,
                repeatMode = NotificationRepeatMode.DAILY.name
            )
        )

        val now10 = epochUtc(2026, 4, 15, 10, 0)
        // Fire ONCE notification
        val onceFired = CustomNotificationScheduler.handleTimeAlarmFired(
            context = app,
            notificationId = onceId,
            scheduledDateIso = "2026-04-15",
            daoOverride = dao,
            nowWallMs = now10,
            timeZone = utc
        )
        assertTrue(onceFired)
        assertFalse(dao.getCustomNotificationById(onceId)!!.isEnabled)
        assertEquals(1, shadowOf(nm).allNotifications.size)

        // Firing ONCE again must be ignored
        val onceRetry = CustomNotificationScheduler.handleTimeAlarmFired(
            context = app,
            notificationId = onceId,
            scheduledDateIso = "2026-04-15",
            daoOverride = dao,
            nowWallMs = now10 + 1_000L,
            timeZone = utc
        )
        assertFalse(onceRetry)
        assertEquals(1, shadowOf(nm).allNotifications.size)

        // Fire DAILY notification
        val now15 = epochUtc(2026, 4, 15, 15, 0)
        val dailyFired = CustomNotificationScheduler.handleTimeAlarmFired(
            context = app,
            notificationId = dailyId,
            scheduledDateIso = "2026-04-15",
            daoOverride = dao,
            nowWallMs = now15,
            timeZone = utc
        )
        assertTrue(dailyFired)
        val updatedDaily = dao.getCustomNotificationById(dailyId)!!
        assertTrue(updatedDaily.isEnabled)
        assertEquals("2026-04-15", updatedDaily.lastTriggeredDateIso)
        assertEquals(2, shadowOf(nm).allNotifications.size)
        // Next day's alarm should be scheduled
        assertTrue(shadowOf(am).scheduledAlarms.isNotEmpty())

        // Duplicate fire on the same date is blocked
        val dailyDup = CustomNotificationScheduler.handleTimeAlarmFired(
            context = app,
            notificationId = dailyId,
            scheduledDateIso = "2026-04-15",
            daoOverride = dao,
            nowWallMs = now15 + 5_000L,
            timeZone = utc
        )
        assertFalse(dailyDup)
        assertEquals(2, shadowOf(nm).allNotifications.size)
    }

    @Test
    fun screenTimeThresholds_fireIndependently_syncWorkManager_andResetOnNewDay() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val dao = db.isleDao()

        val id60 = dao.upsertCustomNotification(
            CustomNotificationEntity(
                title = "1h Alert",
                message = "Reached 1 hour today",
                type = CustomNotificationType.SCREEN_TIME_BASED.name,
                isEnabled = true,
                thresholdMinutes = 60
            )
        )
        val id120 = dao.upsertCustomNotification(
            CustomNotificationEntity(
                title = "2h Alert",
                message = "Reached 2 hours today",
                type = CustomNotificationType.SCREEN_TIME_BASED.name,
                isEnabled = true,
                thresholdMinutes = 120
            )
        )

        CustomNotificationScheduler.rescheduleAll(app, daoOverride = dao)
        val wm = WorkManager.getInstance(app)
        val worksAfterEnable = wm.getWorkInfosForUniqueWork(CustomNotificationScheduler.SCREEN_TIME_WORK_NAME).get()
        assertTrue(worksAfterEnable.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })

        // At 75 minutes -> only 1h threshold fires
        val countAt75 = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 75,
            logicalTodayIso = "2026-04-15",
            daoOverride = dao
        )
        assertEquals(1, countAt75)
        assertEquals(1, shadowOf(nm).allNotifications.size)

        // Re-evaluating at 90 minutes -> 0 duplicates
        val countAt90 = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 90,
            logicalTodayIso = "2026-04-15",
            daoOverride = dao
        )
        assertEquals(0, countAt90)

        // At 125 minutes -> 2h threshold fires independently
        val countAt125 = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 125,
            logicalTodayIso = "2026-04-15",
            daoOverride = dao
        )
        assertEquals(1, countAt125)
        assertEquals(2, shadowOf(nm).allNotifications.size)

        // Next logical day -> both reset and fire when reached
        val countNextDay = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 130,
            logicalTodayIso = "2026-04-16",
            daoOverride = dao
        )
        assertEquals(2, countNextDay)

        // Disabling all screen-time rules cancels the periodic WorkManager job
        dao.setCustomNotificationEnabled(id60, false, System.currentTimeMillis())
        dao.setCustomNotificationEnabled(id120, false, System.currentTimeMillis())
        CustomNotificationScheduler.rescheduleAll(app, daoOverride = dao)
        val worksAfterDisable = wm.getWorkInfosForUniqueWork(CustomNotificationScheduler.SCREEN_TIME_WORK_NAME).get()
        assertTrue(worksAfterDisable.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun permissionDenied_degradesGracefullyWithoutCrashing() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val dao = db.isleDao()

        dao.upsertCustomNotification(
            CustomNotificationEntity(
                title = "Permission Test",
                message = "Should not crash when denied",
                type = CustomNotificationType.SCREEN_TIME_BASED.name,
                isEnabled = true,
                thresholdMinutes = 30
            )
        )

        assertFalse(CustomNotificationDisplayer.hasNotificationPermission(app))
        assertFalse(CustomNotificationDisplayer.showNotification(app, 99L, "Title", "Body"))

        val delivered = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 90,
            logicalTodayIso = "2026-04-15",
            daoOverride = dao
        )
        assertEquals(0, delivered)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }

    @Test
    fun repositorySyncToday_respectsExcludedAppsForScreenTimeNotifications() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = IslePreferences(app)
        val backupDir = File(app.cacheDir, "notif_test_backups").apply { mkdirs() }
        val fixedClock = object : VacationClock {
            override fun wallTimeMillis(): Long = epochUtc(2026, 4, 15, 16, 0)
            override fun elapsedRealtimeMillis(): Long = 500_000L
            override fun bootCount(): Int = 1
            override fun timeZone(): TimeZone = utc
        }

        // Simulate UsageTracker snapshot: com.social.app = 50m, com.maps.app = 40m.
        // If com.maps.app is excluded, total counted screen time is 50m (under 60m threshold!).
        // When com.maps.app is NOT excluded, total counted screen time is 90m (triggers 60m threshold!).
        val repo = IsleRepository.createForTest(
            context = app,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = fixedClock,
            hasUsagePermissionOverride = { true },
            usageSnapshotOverride = { _, excludedPackages, _, _ ->
                val socialMs = if ("com.social.app" in excludedPackages) 0L else 50L * 60_000L
                val mapsMs = if ("com.maps.app" in excludedPackages) 0L else 40L * 60_000L
                val totalMs = socialMs + mapsMs
                DayUsageSnapshot(
                    totalCountedMillis = totalMs,
                    totalCountedMinutes = (totalMs / 60_000L).toInt(),
                    appSlices = emptyList(),
                    hasOsSignal = true
                )
            }
        )

        repo.toggleExcludedApp("com.maps.app", "Maps", exclude = true)
        repo.saveCustomNotification(
            title = "60m Check",
            message = "You hit 1 hour of counted screen time",
            type = CustomNotificationType.SCREEN_TIME_BASED,
            hourOfDay = 9,
            minute = 0,
            repeatMode = NotificationRepeatMode.DAILY,
            weekdaysMask = 0,
            thresholdMinutes = 60
        )

        // With Maps excluded -> 50m counted -> must NOT trigger 60m threshold
        val resultExcluded = repo.syncTodayAndRollover()
        assertEquals(50, resultExcluded.todayMinutes)
        assertEquals(0, shadowOf(nm).allNotifications.size)

        // Remove Maps from excluded -> 90m counted -> MUST trigger 60m threshold once
        repo.toggleExcludedApp("com.maps.app", "Maps", exclude = false)
        val resultIncluded = repo.syncTodayAndRollover()
        assertEquals(90, resultIncluded.todayMinutes)
        assertEquals(1, shadowOf(nm).allNotifications.size)
    }

    @Test
    fun screenTimeOnce_autoDisablesCancelsWorkerAndCanBeRearmed_andWeekdaysFiltersDays() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val dao = db.isleDao()
        val wm = WorkManager.getInstance(app)
        val prefs = IslePreferences(app)
        val backupDir = File(app.cacheDir, "notif_repeat_backups").apply { mkdirs() }
        val repo = IsleRepository.createForTest(
            context = app,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            hasUsagePermissionOverride = { false }
        )

        val onceId = repo.saveCustomNotification(
            title = "Once 30m",
            message = "Single reminder",
            type = CustomNotificationType.SCREEN_TIME_BASED,
            hourOfDay = 9,
            minute = 0,
            repeatMode = NotificationRepeatMode.ONCE,
            weekdaysMask = 0,
            thresholdMinutes = 30
        )

        // Worker enqueued while ONCE rule is active
        val enqueuedWorks = wm.getWorkInfosForUniqueWork(CustomNotificationScheduler.SCREEN_TIME_WORK_NAME).get()
        assertTrue(enqueuedWorks.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })

        // Trigger ONCE rule -> fires once, disables itself, and cancels worker since no other rules remain
        val firstCount = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 40,
            logicalTodayIso = "2026-04-15",
            daoOverride = dao
        )
        assertEquals(1, firstCount)
        assertEquals(1, shadowOf(nm).allNotifications.size)
        assertFalse(dao.getCustomNotificationById(onceId)!!.isEnabled)

        val worksAfterOnceFired = wm.getWorkInfosForUniqueWork(CustomNotificationScheduler.SCREEN_TIME_WORK_NAME).get()
        assertTrue(worksAfterOnceFired.all { it.state == WorkInfo.State.CANCELLED })

        // Next day without re-enabling -> stays silent
        val nextDayCount = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 50,
            logicalTodayIso = "2026-04-16",
            daoOverride = dao
        )
        assertEquals(0, nextDayCount)

        // Re-enabling ONCE resets lastTriggeredDateIso and fires again when threshold is met
        repo.setCustomNotificationEnabled(onceId, true)
        val rearmedEntity = dao.getCustomNotificationById(onceId)!!
        assertTrue(rearmedEntity.isEnabled)
        assertEquals("", rearmedEntity.lastTriggeredDateIso)

        val rearmedCount = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 35,
            logicalTodayIso = "2026-04-16",
            daoOverride = dao
        )
        assertEquals(1, rearmedCount)
        assertFalse(dao.getCustomNotificationById(onceId)!!.isEnabled)

        // Weekdays rule: Friday only (2026-04-16 is Thursday, 2026-04-17 is Friday)
        val fridayId = repo.saveCustomNotification(
            title = "Friday 45m",
            message = "Friday check-in",
            type = CustomNotificationType.SCREEN_TIME_BASED,
            hourOfDay = 9,
            minute = 0,
            repeatMode = NotificationRepeatMode.WEEKDAYS,
            weekdaysMask = CustomNotificationPolicy.BIT_FRIDAY,
            thresholdMinutes = 45
        )
        val thursdayCount = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 60,
            logicalTodayIso = "2026-04-16",
            daoOverride = dao
        )
        assertEquals(0, thursdayCount)

        val fridayCount = CustomNotificationScheduler.evaluateScreenTimeNow(
            context = app,
            todayScreenTimeMinutes = 60,
            logicalTodayIso = "2026-04-17",
            daoOverride = dao
        )
        assertEquals(1, fridayCount)
        assertTrue(dao.getCustomNotificationById(fridayId)!!.isEnabled)
        assertEquals("2026-04-17", dao.getCustomNotificationById(fridayId)!!.lastTriggeredDateIso)
    }
}
