package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.backup.AutoBackupRestoreResult
import com.example.data.backup.AutoBackupScheduler
import com.example.data.backup.BackupExportResult
import com.example.data.backup.BackupImportResult
import com.example.data.backup.BackupJsonCodec
import com.example.data.backup.BackupStorage
import com.example.data.local.AppLimitEntity
import com.example.data.local.DailyUsageEntity
import com.example.data.local.ExcludedAppEntity
import com.example.data.local.FocusSessionEntity
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.local.PlacedPieceEntity
import com.example.data.local.PlannedBlockEntity
import com.example.domain.IsleRepository
import com.example.domain.VacationLockState
import com.example.ui.theme.AutoBackupFrequency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: IsleDatabase
    private lateinit var tempRoot: File
    private lateinit var backupDir: File
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var prefs: IslePreferences
    private lateinit var repo: IsleRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempRoot = File(context.cacheDir, "backup-test-${UUID.randomUUID()}").apply { mkdirs() }
        backupDir = File(tempRoot, "backups").apply { mkdirs() }
        db = Room.inMemoryDatabaseBuilder(context, IsleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(tempRoot, "prefs_${UUID.randomUUID()}.preferences_pb")
        val testDataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { dsFile }
        )
        prefs = IslePreferences(context, testDataStore)
        repo = IsleRepository.createForTest(
            context = context,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir
        )
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
        tempRoot.deleteRecursively()
    }

    private suspend fun seedSampleState(
        profileName: String = "OriginalBuilder",
        dailyGoalMinutes: Int = 150,
        coins: Int = 88,
        bankedEnergy: Int = 45,
        dayIso: String = "2026-11-25",
        excludedPkg: String = "com.example.phone",
        limitPkg: String = "com.example.social",
        pieceItemId: String = "grass_tile",
        todoTitle: String = "Read a chapter"
    ) {
        val dao = db.isleDao()
        dao.upsertDay(
            DailyUsageEntity(
                dateIso = dayIso,
                screenTimeMinutes = 75,
                goalMinutes = dailyGoalMinutes,
                energyRemaining = 50,
                coinsEarned = 10,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = true
            )
        )
        dao.addExcludedApp(ExcludedAppEntity(packageName = excludedPkg, appLabel = "Phone"))
        dao.upsertAppLimit(AppLimitEntity(packageName = limitPkg, appLabel = "Social", limitMinutes = 30))
        dao.upsertPlacedPiece(
            PlacedPieceEntity(
                id = 0L,
                itemId = pieceItemId,
                layer = "TERRAIN",
                gx = 6,
                gy = 6,
                footprintW = 1,
                footprintH = 1,
                flipped = false,
                isStarter = true,
                coinCostPaid = 0
            )
        )
        dao.upsertPlannedBlock(
            PlannedBlockEntity(
                id = 0L,
                title = todoTitle,
                dateIso = dayIso,
                startMinutesOfDay = -1,
                durationMinutes = 30,
                categoryName = "OTHER",
                completedDatesCsv = ""
            )
        )
        prefs.setProfileName(profileName)
        prefs.setDailyGoalMinutes(dailyGoalMinutes)
        prefs.addRewards(
            energyDelta = bankedEnergy,
            coinsDelta = coins,
            processedDateIso = dayIso,
            celebrateUnderGoal = false
        )
    }

    @Test
    fun corruptNonBuildAndMismatchedCountsRejectedWithoutTouchingData() = runBlocking {
        seedSampleState()
        val dao = db.isleDao()
        val originalDays = dao.getDailyUsageSnapshot()
        val originalExcluded = dao.getExcludedAppsSnapshot()
        val originalLimits = dao.getAppLimitsSnapshot()
        val originalPieces = dao.getPlacedPiecesSnapshot()
        val originalBlocks = dao.getPlannedBlocksSnapshot()
        val originalPrefs = prefs.getSnapshot()

        // 1. Corrupt JSON
        assertEquals(
            BackupImportResult.InvalidFile,
            repo.importFromJson("{corrupt json", savePreRestoreCopy = false)
        )

        // 2. Non-Build app identifier
        val otherAppJson = JSONObject().apply {
            put("app", "SomeOtherApp")
            put("version", 4)
            put("createdAt", "2026-11-29T00:00:00Z")
            put("dailyUsage", JSONArray())
        }.toString()
        assertEquals(
            BackupImportResult.InvalidFile,
            repo.importFromJson(otherAppJson, savePreRestoreCopy = false)
        )

        // 3. Mismatched counts
        val validJson = repo.exportToJson(createdAtEpochMs = 1_764_374_400_000L)
        val tamperedCounts = JSONObject(validJson).apply {
            getJSONObject("counts").put("dailyUsage", 99)
        }.toString()
        assertEquals(
            BackupImportResult.InvalidFile,
            repo.importFromJson(tamperedCounts, savePreRestoreCopy = false)
        )

        // 4. Wrong array element type
        val wrongType = JSONObject(validJson).apply {
            put("excludedApps", JSONArray().put(42))
            getJSONObject("counts").put("excludedApps", 1)
        }.toString()
        assertEquals(
            BackupImportResult.InvalidFile,
            repo.importFromJson(wrongType, savePreRestoreCopy = false)
        )

        // Existing Room rows and DataStore values must remain untouched
        assertEquals(originalDays, dao.getDailyUsageSnapshot())
        assertEquals(originalExcluded, dao.getExcludedAppsSnapshot())
        assertEquals(originalLimits, dao.getAppLimitsSnapshot())
        assertEquals(originalPieces, dao.getPlacedPiecesSnapshot())
        assertEquals(originalBlocks, dao.getPlannedBlocksSnapshot())
        assertEquals(originalPrefs.profileName, prefs.getSnapshot().profileName)
        assertEquals(originalPrefs.coins, prefs.getSnapshot().coins)
        assertEquals(originalPrefs.dailyGoalMinutes, prefs.getSnapshot().dailyGoalMinutes)
    }

    @Test
    fun newerVersionReturnsNewerVersionAndLeavesExistingDataIntact() = runBlocking {
        seedSampleState(profileName = "CurrentUser")
        val futureBackup = JSONObject().apply {
            put("app", "Build")
            put("version", BackupJsonCodec.CURRENT_VERSION + 1)
            put("createdAt", "2027-01-01T00:00:00Z")
            put("dailyUsage", JSONArray())
        }.toString()

        assertEquals(
            BackupImportResult.NewerVersion,
            repo.importFromJson(futureBackup, savePreRestoreCopy = false)
        )
        assertEquals("CurrentUser", prefs.getSnapshot().profileName)
        assertEquals(1, db.isleDao().getDailyUsageSnapshot().size)
    }

    @Test
    fun midTransactionFailureRollsBackAllTablesAndSkipsDataStoreRestore() = runBlocking {
        seedSampleState(
            profileName = "OriginalBuilder",
            dailyGoalMinutes = 150,
            coins = 88,
            bankedEnergy = 45,
            dayIso = "2026-11-25",
            excludedPkg = "com.orig.phone",
            limitPkg = "com.orig.video",
            pieceItemId = "sand_tile",
            todoTitle = "Original todo"
        )
        val dao = db.isleDao()

        // Create a valid v4 backup representing a completely different dataset
        val replacementJson = JSONObject().apply {
            put("app", "Build")
            put("version", BackupJsonCodec.CURRENT_VERSION)
            put("createdAt", "2026-11-29T10:00:00Z")
            put("counts", JSONObject().apply {
                put("dailyUsage", 1)
                put("excludedApps", 1)
                put("appLimits", 1)
                put("placedPieces", 1)
                put("plannedBlocks", 1)
            })
            put("prefs", JSONObject().apply {
                put("dailyGoalMinutes", 240)
                put("profileName", "ReplacedBuilder")
                put("bankedEnergy", 999)
                put("coins", 777)
            })
            put("dailyUsage", JSONArray().put(JSONObject().apply {
                put("dateIso", "2026-11-20")
                put("screenTimeMinutes", 40)
                put("goalMinutes", 240)
                put("energyRemaining", 83)
                put("coinsEarned", 12)
                put("isUnderGoal", true)
                put("isVacation", false)
                put("isFinalized", true)
                put("topAppsSummary", "")
            }))
            put("excludedApps", JSONArray().put(JSONObject().apply {
                put("packageName", "com.new.maps")
                put("label", "Maps")
            }))
            put("appLimits", JSONArray().put(JSONObject().apply {
                put("packageName", "com.new.games")
                put("limitMinutes", 60)
            }))
            put("placedPieces", JSONArray().put(JSONObject().apply {
                put("itemId", "olive_tree")
                put("layer", "OBJECT")
                put("gx", 7)
                put("gy", 7)
                put("footprintW", 1)
                put("footprintH", 1)
                put("flipped", false)
                put("isStarter", false)
                put("coinCostPaid", 15)
            }))
            put("plannedBlocks", JSONArray().put(JSONObject().apply {
                put("title", "New todo")
                put("dateIso", "2026-11-20")
                put("startMinutesOfDay", -1)
                put("durationMinutes", 30)
                put("categoryName", "OTHER")
                put("completedDatesCsv", "")
            }))
        }.toString()

        val result = repo.importFromJson(
            jsonText = replacementJson,
            savePreRestoreCopy = false,
            onBeforeCommitInTransaction = { throw IllegalStateException("Simulated SQLite failure") }
        )

        assertEquals(BackupImportResult.IoError, result)

        // All 5 Room tables must be rolled back to their exact pre-import rows
        assertEquals(listOf("2026-11-25"), dao.getDailyUsageSnapshot().map { it.dateIso })
        assertEquals(listOf("com.orig.phone"), dao.getExcludedAppsSnapshot().map { it.packageName })
        assertEquals(listOf("com.orig.video"), dao.getAppLimitsSnapshot().map { it.packageName })
        assertEquals(listOf("sand_tile"), dao.getPlacedPiecesSnapshot().map { it.itemId })
        assertEquals(listOf("Original todo"), dao.getPlannedBlocksSnapshot().map { it.title })

        // DataStore must remain untouched because Room did not commit
        val snap = prefs.getSnapshot()
        assertEquals("OriginalBuilder", snap.profileName)
        assertEquals(150, snap.dailyGoalMinutes)
        assertEquals(88, snap.coins)
        assertEquals(45, snap.bankedEnergy)
    }

    @Test
    fun exportOmitsSecretsAndImportCreatesSafetyCopyAndPreservesActiveVacation() = runBlocking {
        seedSampleState(profileName = "Alice", dailyGoalMinutes = 160, coins = 120, bankedEnergy = 60)
        val dao = db.isleDao()

        // Add secret / non-backed-up state: active Focus Session, Focus history, active Vacation lock
        // (App Lock lives in encrypted AndroidKeyStore storage and is never read by BackupJsonCodec.)
        prefs.saveFocusSession(
            com.example.domain.FocusSessionState(
                endAtMs = System.currentTimeMillis() + 600_000L,
                minutes = 25,
                pausedRemainingMs = 0L,
                rewardClaimed = false,
                sessionName = "Active Secret Focus"
            )
        )
        dao.insertFocusSession(
            FocusSessionEntity(
                sessionName = "Secret Focus",
                dateIso = "2026-11-29",
                startedAtMs = 1_000L,
                endedAtMs = 2_000L,
                plannedSeconds = 1500,
                durationSeconds = 1500,
                completed = true
            )
        )
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val bootCount = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
        val activeVacIso = "2026-11-29"
        prefs.saveVacationLock(
            VacationLockState(
                vacationMode = true,
                lockedUntilWallMs = nowWall + 3_600_000L,
                lockedUntilElapsedMs = nowElapsed + 3_600_000L,
                lockBootCount = bootCount,
                vacationDayIso = activeVacIso
            )
        )

        val exported = repo.exportToJson(createdAtEpochMs = nowWall)
        val root = JSONObject(exported)
        assertEquals("Build", root.getString("app"))
        assertEquals(BackupJsonCodec.CURRENT_VERSION, root.getInt("version"))
        assertTrue(root.getString("createdAt").isNotBlank())
        assertEquals(1, root.getJSONObject("counts").getInt("dailyUsage"))
        assertEquals(1, root.getJSONObject("counts").getInt("plannedBlocks"))

        // Secrets & vacation lock must never appear in exported JSON
        assertFalse(exported.contains("appLock"))
        assertFalse(exported.contains("Secret Focus"))
        assertFalse(exported.contains("Active Secret Focus"))
        assertFalse(exported.contains("focusSessions"))
        assertFalse(exported.contains("vacationLockedUntil"))
        assertFalse(root.getJSONObject("prefs").has("vacationMode"))

        // Import the exported backup while vacation, active focus session & app lock are active
        val importResult = repo.importFromJson(exported, savePreRestoreCopy = true)
        assertEquals(BackupImportResult.Ok, importResult)

        // Safety copy Build-pre-restore-*.json was written
        val preRestoreFiles = backupDir.listFiles { f ->
            f.name.startsWith("Build-pre-restore-") && f.name.endsWith(".json")
        }
        assertNotNull(preRestoreFiles)
        assertTrue("Expected pre-restore safety copy", (preRestoreFiles?.size ?: 0) >= 1)

        // Active vacation lock, active Focus session, and Focus history were preserved
        val postPrefs = prefs.getSnapshot()
        assertEquals("Active Secret Focus", postPrefs.focusSessionName)
        assertTrue("Active vacation must not be stopped by import", postPrefs.vacationMode)
        assertEquals(activeVacIso, postPrefs.vacationDayIso)
        assertTrue("Active vacation day row must remain marked vacation", dao.getDay(activeVacIso)?.isVacation == true)
        assertEquals(1, dao.getFocusSessionsSnapshot().size)
    }

    @Test
    fun autoBackupKeepsOnlyNewestSevenFilesAndRestoresLatest() = runBlocking {
        seedSampleState(profileName = "AutoUser", coins = 55)
        val baseMs = 1_764_374_400_000L // 2025-11-29 00:00 UTC

        val writtenNames = mutableListOf<String>()
        for (i in 0 until 10) {
            val stamp = baseMs + i * 60_000L
            prefs.setProfileName("AutoUser-$i")
            val res = repo.runAutoBackupNow(nowMs = stamp)
            assertTrue(res is BackupExportResult.Saved)
            writtenNames.add((res as BackupExportResult.Saved).fileName)
        }

        val remaining = backupDir.listFiles { f ->
            f.isFile && f.name.startsWith("Build-auto-") && f.name.endsWith(".json")
        }?.map { it.name }?.toSet() ?: emptySet()

        assertEquals(BackupStorage.MAX_AUTO_BACKUPS, remaining.size)
        // Oldest 3 must be deleted, newest 7 must remain
        writtenNames.take(3).forEach { oldest ->
            assertFalse("Oldest backup $oldest should have been pruned", oldest in remaining)
        }
        writtenNames.takeLast(7).forEach { newest ->
            assertTrue("Newest backup $newest should be kept", newest in remaining)
        }

        // Mutate profile name and verify "Restore latest" restores the 10th snapshot ("AutoUser-9")
        prefs.setProfileName("ChangedAfterBackup")
        val restoreOutcome = repo.restoreLocalAutoBackup()
        assertEquals(AutoBackupRestoreResult.Restored(BackupImportResult.Ok), restoreOutcome)
        assertEquals("AutoUser-9", prefs.getSnapshot().profileName)
    }

    @Test
    fun autoBackupWorkManagerSchedulesUpdatesAndCancelsOffline() {
        val config = androidx.work.Configuration.Builder()
            .setExecutor(androidx.work.testing.SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val wm = WorkManager.getInstance(context)

        // 1. Schedule DAILY (24h, offline)
        AutoBackupScheduler.syncSchedule(context, AutoBackupFrequency.DAILY)
        val dailyInfos = wm.getWorkInfosForUniqueWork(AutoBackupScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(1, dailyInfos.size)
        assertTrue(
            "Expected active work state, was ${dailyInfos[0].state}",
            dailyInfos[0].state == WorkInfo.State.ENQUEUED || dailyInfos[0].state == WorkInfo.State.RUNNING
        )
        assertEquals(TimeUnit.HOURS.toMillis(24), dailyInfos[0].periodicityInfo?.repeatIntervalMillis)
        assertEquals(NetworkType.NOT_REQUIRED, dailyInfos[0].constraints.requiredNetworkType)

        // 2. Update to WEEKLY (7d, offline)
        AutoBackupScheduler.syncSchedule(context, AutoBackupFrequency.WEEKLY)
        val weeklyInfos = wm.getWorkInfosForUniqueWork(AutoBackupScheduler.UNIQUE_WORK_NAME).get()
        assertEquals(1, weeklyInfos.size)
        assertTrue(
            "Expected active work state, was ${weeklyInfos[0].state}",
            weeklyInfos[0].state == WorkInfo.State.ENQUEUED || weeklyInfos[0].state == WorkInfo.State.RUNNING
        )
        assertEquals(TimeUnit.DAYS.toMillis(7), weeklyInfos[0].periodicityInfo?.repeatIntervalMillis)
        assertEquals(NetworkType.NOT_REQUIRED, weeklyInfos[0].constraints.requiredNetworkType)

        // 3. Cancel on OFF
        AutoBackupScheduler.syncSchedule(context, AutoBackupFrequency.OFF)
        val offInfos = wm.getWorkInfosForUniqueWork(AutoBackupScheduler.UNIQUE_WORK_NAME).get()
        assertTrue(offInfos.isEmpty() || offInfos.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun saveProfilePhotoFromUriDownscalesAndPersistsNonEmptyJpeg() = runBlocking {
        val rawImage = File(tempRoot, "large_avatar.png")
        val bmp = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF4CAF50.toInt())
        FileOutputStream(rawImage).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        val result = repo.saveProfilePhotoFromUri(Uri.fromFile(rawImage))
        assertTrue("Expected ProfilePhotoResult.Ok, got $result", result is com.example.data.local.ProfilePhotoResult.Ok)
        val savedPath = (result as com.example.data.local.ProfilePhotoResult.Ok).filePath
        val saved = File(savedPath)
        assertTrue(saved.exists() && saved.length() > 0L)
        assertTrue("Expected avatar inside profile/ directory", saved.parentFile?.name == "profile")

        val decoded = BitmapFactory.decodeFile(saved.absolutePath)
        assertNotNull(decoded)
        assertEquals("Width should be 512", 512, decoded!!.width)
        assertEquals("Height should be 512", 512, decoded.height)
        decoded.recycle()

        assertEquals(saved.absolutePath, prefs.getSnapshot().profilePhotoPath)

        // Verify backup export & import restores the profile avatar
        val backupJson = repo.exportToJson()
        repo.clearProfilePhoto()
        assertEquals("", prefs.getSnapshot().profilePhotoPath)
        val importRes = repo.importFromJson(backupJson, savePreRestoreCopy = false)
        assertEquals(BackupImportResult.Ok, importRes)
        val restoredPath = prefs.getSnapshot().profilePhotoPath
        assertTrue("Expected restored avatar file to exist", restoredPath.isNotBlank() && File(restoredPath).exists())
    }
}
