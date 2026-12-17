package com.example

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.usage.DayUsageSnapshot
import com.example.domain.FocusSessionPolicy
import com.example.domain.FocusSessionState
import com.example.domain.IsleRepository
import com.example.domain.VacationClock
import com.example.domain.VacationLockState
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.discipline.DisciplineToggleResult
import com.example.domain.discipline.GrayscaleStatus
import com.example.domain.discipline.ObsessionActivationResult
import com.example.guard.FocusWindowSnapshot
import com.example.guard.FocusWindowViolationType
import com.example.guard.FocusedContentBootReceiver
import com.example.guard.GuardAction
import com.example.guard.LimitGuardPolicy
import com.example.guard.SystemGrayscaleHelper
import com.example.ui.IsleViewModel
import com.example.ui.screens.discipline.DisciplineReportShareHelper
import com.example.ui.screens.discipline.DisciplineReportSharePalette
import com.example.ui.screens.discipline.DisciplineReportShareSessionItem
import com.example.ui.screens.discipline.DisciplineReportShareSnapshot
import com.example.ui.theme.DesignStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DisciplineObsessionTest {

    private lateinit var app: Application
    private lateinit var db: IsleDatabase
    private lateinit var prefs: IslePreferences
    private lateinit var backupDir: File

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long = 10_000L,
        var bootCountValue: Int = 1
    ) : VacationClock {
        override fun wallTimeMillis(): Long = wallMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun bootCount(): Int = bootCountValue
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, IsleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = IslePreferences(app)
        backupDir = File(app.cacheDir, "discipline_test_backups_${System.nanoTime()}").apply { mkdirs() }
        setSystemGrayscale(enabled = false, mode = -1)
        runBlocking {
            prefs.setDisciplineModeEnabled(false)
            prefs.clearFocusSession()
            prefs.setDesignStyle(DesignStyle.CLASSIC)
            prefs.setDailyGoalMinutes(180)
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            prefs.setDisciplineModeEnabled(false)
            prefs.clearFocusSession()
            prefs.setDesignStyle(DesignStyle.CLASSIC)
        }
        setSystemGrayscale(enabled = false, mode = -1)
        db.close()
        backupDir.deleteRecursively()
    }

    private fun setSystemGrayscale(enabled: Boolean, mode: Int) {
        Settings.Secure.putInt(
            app.contentResolver,
            SystemGrayscaleHelper.KEY_DALTONIZER_ENABLED,
            if (enabled) 1 else 0
        )
        Settings.Secure.putInt(
            app.contentResolver,
            SystemGrayscaleHelper.KEY_DALTONIZER_MODE,
            mode
        )
    }

    private fun createRepo(
        clock: VacationClock? = null,
        usedMillisOverride: Long = 0L,
        hasUsagePerm: Boolean = true
    ): IsleRepository {
        return IsleRepository.createForTest(
            context = app,
            database = db,
            preferences = prefs,
            backupDirOverride = backupDir,
            clockOverride = clock,
            usageSnapshotOverride = { _, _, _, _ ->
                DayUsageSnapshot(
                    totalCountedMinutes = (usedMillisOverride / 60_000L).toInt(),
                    appSlices = emptyList(),
                    totalCountedMillis = usedMillisOverride,
                    hasOsSignal = true
                )
            },
            hasUsagePermissionOverride = { hasUsagePerm }
        )
    }

    private fun millisForDate(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }

    private fun createScopedViewModel(): Pair<IsleViewModel, ViewModelStore> {
        val store = ViewModelStore()
        val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
        val vm = ViewModelProvider(store, factory)[IsleViewModel::class.java]
        return vm to store
    }

    // ---- Scenario 1: Discipline activation and deactivation ----

    @Test
    fun scenario01_disciplineActivationAndDeactivation() = runBlocking {
        val repo = createRepo(usedMillisOverride = 20 * 60_000L) // < 50% of 180m

        assertFalse(prefs.getSnapshot().disciplineModeEnabled)

        val enabledRes = repo.setDisciplineModeEnabled(true)
        assertTrue(enabledRes is DisciplineToggleResult.Updated)
        assertTrue((enabledRes as DisciplineToggleResult.Updated).state.disciplineEnabled)
        assertTrue(prefs.getSnapshot().disciplineModeEnabled)
        assertTrue(prefs.getSnapshot().disciplineStartedAtMs > 0L)

        val disabledRes = repo.setDisciplineModeEnabled(false)
        assertTrue(disabledRes is DisciplineToggleResult.Updated)
        assertFalse((disabledRes as DisciplineToggleResult.Updated).state.disciplineEnabled)
        assertFalse(prefs.getSnapshot().disciplineModeEnabled)
        assertEquals(0L, prefs.getSnapshot().disciplineStartedAtMs)
    }

    // ---- Scenario 2: Focus session has NO casual exit and NO emergency exit under Discipline ----

    @Test
    fun scenario02_focusSessionHasNoCasualOrEmergencyExitUnderDiscipline() = runBlocking {
        val now = System.currentTimeMillis()
        assertFalse(DisciplinePolicy.isFocusCasualExitAllowed(disciplineEnabled = true, focusSessionActive = true))
        assertTrue(DisciplinePolicy.isFocusCasualExitAllowed(disciplineEnabled = false, focusSessionActive = true))
        assertFalse(DisciplinePolicy.isFocusEmergencyExitAllowed(disciplineEnabled = true, focusSessionActive = true))
        assertTrue(DisciplinePolicy.isFocusEmergencyExitAllowed(disciplineEnabled = false, focusSessionActive = true))

        val (vm, vmStore) = createScopedViewModel()
        try {
            prefs.setDisciplineModeEnabled(true)
            val started = FocusSessionPolicy.start(minutes = 30, nowWallMs = now, sessionName = "Deep Work")
            prefs.saveFocusSession(started)

            // All exit / pause / early-finish / reset / emergency-stop operations MUST be rejected under Discipline Mode
            vm.pauseFocusSession()
            vm.finishFocusSessionEarly(30)
            vm.resetFocusSession()
            vm.stopFocusSessionAfterAuth()
            vm.emergencyStopFocusSession()
            repeat(6) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(50L)
            }

            val afterAttempts = prefs.getSnapshot().focusSessionState
            assertTrue(
                "Focus session must stay active after casual AND emergency exit attempts under Discipline Mode",
                afterAttempts.isActiveAt(System.currentTimeMillis())
            )
            assertFalse("Focus session must not be paused under Discipline Mode", afterAttempts.isPaused)
        } finally {
            vmStore.clear()
        }
    }

    // ---- Scenario 3: Daily screen-time limit triggers application blocking ----

    @Test
    fun scenario03_dailyScreenTimeLimitTriggersBlocking() {
        val todayIso = "2026-06-15"
        val limitMinutes = 120
        val reachedMillis = limitMinutes * 60_000L
        val nowWall = 1_700_000_000_000L

        val decisionUnder = LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = "com.instagram.android",
            ownPackage = app.packageName,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = VacationLockState(),
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = nowWall,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            isAppBlocked = false,
            disciplineModeEnabled = true,
            disciplineTotalUsedMillisToday = reachedMillis - 60_000L,
            disciplineDailyGoalMinutes = limitMinutes,
            disciplineLimitLatchedDateIso = "",
            todayDateIso = todayIso,
            isEssentialApp = false
        )
        assertEquals(GuardAction.SCHEDULE_LIMIT_CHECK, decisionUnder.action)
        assertEquals(60_000L, decisionUnder.scheduleDelayMs)

        val decisionAtLimit = LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = "com.instagram.android",
            ownPackage = app.packageName,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = VacationLockState(
                vacationMode = true,
                lockedUntilWallMs = nowWall + 3_600_000L,
                lockedUntilElapsedMs = 3_610_000L,
                lockBootCount = 1
            ), // Vacation Mode must NOT bypass Discipline daily limit
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = nowWall,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            isAppBlocked = false,
            disciplineModeEnabled = true,
            disciplineTotalUsedMillisToday = reachedMillis,
            disciplineDailyGoalMinutes = limitMinutes,
            disciplineLimitLatchedDateIso = "",
            todayDateIso = todayIso,
            isEssentialApp = false
        )
        assertEquals(GuardAction.BLOCK_DISCIPLINE_DAILY_LIMIT, decisionAtLimit.action)

        // Latched daily limit persists even if live usage read briefly drops to 0
        val decisionLatched = LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = "com.tiktok.android",
            ownPackage = app.packageName,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = VacationLockState(),
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = nowWall,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            isAppBlocked = false,
            disciplineModeEnabled = true,
            disciplineTotalUsedMillisToday = 0L,
            disciplineDailyGoalMinutes = limitMinutes,
            disciplineLimitLatchedDateIso = todayIso,
            todayDateIso = todayIso,
            isEssentialApp = false
        )
        assertEquals(GuardAction.BLOCK_DISCIPLINE_DAILY_LIMIT, decisionLatched.action)
    }

    // ---- Scenario 4: Auto-selected Phone (Call) app, Settings, and Home launchers remain accessible; other apps are BLOCKED ----

    @Test
    fun scenario04_onlyAutoDetectedPhoneAppRemainsAccessibleAtDailyLimit() {
        val todayIso = "2026-06-15"
        val nowWall = 1_700_000_000_000L

        val allowedCallSettingsAndSystemPackages = listOf(
            "com.google.android.dialer", // auto-selected Phone app
            "com.android.server.telecom",
            "com.google.android.inputmethod.latin",
            "com.google.android.apps.nexuslauncher",
            "com.miui.home",
            "org.lineageos.trebuchet",
            "com.android.settings",
            "com.samsung.android.settings",
            app.packageName
        )

        allowedCallSettingsAndSystemPackages.forEach { pkg ->
            val decision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = app.packageName,
                exemptPackages = emptySet(),
                focusSessionActive = false,
                vacationLock = VacationLockState(),
                limitMinutesForPackage = null,
                usedMillisToday = 0L,
                nowWallMs = nowWall,
                nowElapsedMs = 10_000L,
                currentBootCount = 1,
                isAppBlocked = false,
                disciplineModeEnabled = true,
                disciplineTotalUsedMillisToday = 240 * 60_000L,
                disciplineDailyGoalMinutes = 120,
                disciplineLimitLatchedDateIso = todayIso,
                todayDateIso = todayIso,
                isEssentialApp = false,
                disciplineExemptPackages = setOf(
                    "com.google.android.dialer",
                    "com.google.android.apps.nexuslauncher",
                    "com.android.settings"
                )
            )
            assertEquals("Call/Settings/Launcher/System package $pkg must remain allowed", GuardAction.ALLOW, decision.action)
        }

        // Inaccessible user apps, Messages, Contacts, and Social MUST be blocked when Discipline daily limit is reached
        val mustBeBlockedPackages = listOf(
            "com.example.user.bank",
            "com.google.android.apps.messaging",
            "com.android.contacts",
            "com.instagram.android"
        )

        mustBeBlockedPackages.forEachIndexed { idx, pkg ->
            val decision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = app.packageName,
                exemptPackages = emptySet(),
                focusSessionActive = false,
                vacationLock = VacationLockState(),
                limitMinutesForPackage = null,
                usedMillisToday = 0L,
                nowWallMs = nowWall,
                nowElapsedMs = 10_000L,
                currentBootCount = 1,
                isAppBlocked = false,
                disciplineModeEnabled = true,
                disciplineTotalUsedMillisToday = 240 * 60_000L,
                disciplineDailyGoalMinutes = 120,
                disciplineLimitLatchedDateIso = todayIso,
                todayDateIso = todayIso,
                isEssentialApp = idx == 0, // even if marked essential, Discipline daily limit blocks it
                disciplineExemptPackages = setOf(
                    "com.google.android.dialer",
                    "com.google.android.apps.nexuslauncher",
                    "com.android.settings"
                )
            )
            assertEquals(
                "Inaccessible package $pkg must be blocked under Discipline daily limit",
                GuardAction.BLOCK_DISCIPLINE_DAILY_LIMIT,
                decision.action
            )

            // When Discipline Mode is OFF, those apps must NOT receive Discipline daily limit blocking
            val decisionDisciplineOff = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = app.packageName,
                exemptPackages = emptySet(),
                focusSessionActive = false,
                vacationLock = VacationLockState(),
                limitMinutesForPackage = null,
                usedMillisToday = 0L,
                nowWallMs = nowWall,
                nowElapsedMs = 10_000L,
                currentBootCount = 1,
                isAppBlocked = false,
                disciplineModeEnabled = false,
                disciplineTotalUsedMillisToday = 240 * 60_000L,
                disciplineDailyGoalMinutes = 120,
                disciplineLimitLatchedDateIso = todayIso,
                todayDateIso = todayIso,
                isEssentialApp = false,
                disciplineExemptPackages = emptySet()
            )
            assertEquals(
                "Package $pkg must be allowed when Discipline Mode is off",
                GuardAction.ALLOW,
                decisionDisciplineOff.action
            )
        }
    }

    // ---- Scenario 5: Obsession cannot activate without Discipline ----

    @Test
    fun scenario05_obsessionCannotActivateWithoutDiscipline() = runBlocking {
        prefs.setDesignStyle(DesignStyle.CLASSIC)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo()

        val result = repo.activateObsessionMode()
        assertEquals(ObsessionActivationResult.FailedRequiresDiscipline, result)

        val snap = prefs.getSnapshot()
        assertFalse(snap.disciplineModeEnabled)
        assertFalse(snap.obsessionModeEnabled)
        assertEquals(DesignStyle.CLASSIC, snap.designStyle)
    }

    // ---- Scenario 6: Obsession switches Build to Minimal ----

    @Test
    fun scenario06_obsessionSwitchesBuildToMinimal() = runBlocking {
        prefs.setDesignStyle(DesignStyle.EXPRESS)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo()

        repo.setDisciplineModeEnabled(true)
        val result = repo.activateObsessionMode()

        assertTrue(result is ObsessionActivationResult.Activated)
        val snap = prefs.getSnapshot()
        assertTrue(snap.disciplineModeEnabled)
        assertTrue(snap.obsessionModeEnabled)
        assertTrue(snap.obsessionStartedAtMs > 0L)
        assertEquals(DesignStyle.MINIMAL, snap.designStyle)
        assertEquals(DesignStyle.EXPRESS, snap.disciplineModeState.previousDesignStyle)
        assertTrue(snap.isObsessionStyleLocked)
    }

    // ---- Scenario 7: Other styles remain locked during Obsession ----

    @Test
    fun scenario07_otherStylesRemainLockedDuringObsession() = runBlocking {
        prefs.setDesignStyle(DesignStyle.CLASSIC)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo()

        repo.setDisciplineModeEnabled(true)
        assertTrue(repo.activateObsessionMode() is ObsessionActivationResult.Activated)

        // Attempting to switch to Classic or Express must be blocked at persistence layer
        prefs.setDesignStyle(DesignStyle.CLASSIC)
        assertEquals(DesignStyle.MINIMAL, prefs.getSnapshot().designStyle)

        prefs.setDesignStyle(DesignStyle.EXPRESS)
        assertEquals(DesignStyle.MINIMAL, prefs.getSnapshot().designStyle)
    }

    // ---- Scenario 8: Grayscale verification succeeds (and fails accurately when inactive/wrong mode) ----

    @Test
    fun scenario08_grayscaleVerificationSucceedsAndRejectsInvalidModes() = runBlocking {
        val repo = createRepo()
        repo.setDisciplineModeEnabled(true)

        // Disabled -> fails verification
        setSystemGrayscale(enabled = false, mode = 0)
        assertEquals(GrayscaleStatus.DISABLED, SystemGrayscaleHelper.verify(app).status)
        val failedDisabled = repo.activateObsessionMode()
        assertTrue(failedDisabled is ObsessionActivationResult.FailedGrayscaleNotActive)
        assertFalse(prefs.getSnapshot().obsessionModeEnabled)

        // Wrong color-correction mode (e.g., 12 = Protanomaly) -> fails verification
        setSystemGrayscale(enabled = true, mode = 12)
        assertEquals(GrayscaleStatus.WRONG_CORRECTION_MODE, SystemGrayscaleHelper.verify(app).status)
        val failedWrongMode = repo.activateObsessionMode()
        assertTrue(failedWrongMode is ObsessionActivationResult.FailedGrayscaleNotActive)
        assertEquals(
            GrayscaleStatus.WRONG_CORRECTION_MODE,
            (failedWrongMode as ObsessionActivationResult.FailedGrayscaleNotActive).verification.status
        )
        assertFalse(prefs.getSnapshot().obsessionModeEnabled)

        // Real system grayscale enabled (enabled = 1, mode = 0) -> succeeds
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val verified = SystemGrayscaleHelper.verify(app)
        assertTrue(verified.isVerifiedGrayscale)
        assertEquals(GrayscaleStatus.ACTIVE_GRAYSCALE, verified.status)

        val activated = repo.activateObsessionMode()
        assertTrue(activated is ObsessionActivationResult.Activated)
        assertTrue(prefs.getSnapshot().obsessionModeEnabled)
    }

    // ---- Scenario 9: Disabling grayscale automatically deactivates Obsession (and never auto-reactivates) ----

    @Test
    fun scenario09_disablingGrayscaleAutoDeactivatesObsessionAndNeverAutoReactivates() = runBlocking {
        prefs.setDesignStyle(DesignStyle.CLASSIC)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo()

        repo.setDisciplineModeEnabled(true)
        assertTrue(repo.activateObsessionMode() is ObsessionActivationResult.Activated)
        assertEquals(DesignStyle.MINIMAL, prefs.getSnapshot().designStyle)

        // User disables system grayscale in Android Settings
        setSystemGrayscale(enabled = false, mode = 0)
        val reconcileOff = repo.revalidateDisciplineAndObsession()
        assertTrue(reconcileOff.obsessionAutoDeactivated)
        assertFalse(prefs.getSnapshot().obsessionModeEnabled)
        assertTrue(prefs.getSnapshot().disciplineModeEnabled)
        assertEquals(DesignStyle.CLASSIC, prefs.getSnapshot().designStyle)

        // Turning grayscale back ON later must NEVER auto-reactivate Obsession Mode
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val reconcileBackOn = repo.revalidateDisciplineAndObsession()
        assertFalse(reconcileBackOn.obsessionAutoDeactivated)
        assertFalse(prefs.getSnapshot().obsessionModeEnabled)
        assertEquals(DesignStyle.CLASSIC, prefs.getSnapshot().designStyle)
    }

    // ---- Scenario 10: Discipline remains active after Obsession deactivation ----

    @Test
    fun scenario10_disciplineRemainsActiveAfterObsessionDeactivation() = runBlocking {
        prefs.setDesignStyle(DesignStyle.EXPRESS)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo()

        repo.setDisciplineModeEnabled(true)
        assertTrue(repo.activateObsessionMode() is ObsessionActivationResult.Activated)

        repo.deactivateObsessionMode()
        val snap = prefs.getSnapshot()
        assertTrue(snap.disciplineModeEnabled)
        assertFalse(snap.obsessionModeEnabled)
        assertEquals(0L, snap.obsessionStartedAtMs)
        assertEquals(DesignStyle.EXPRESS, snap.designStyle)
        assertNull(snap.disciplineModeState.previousDesignStyle)
    }

    // ---- Scenario 11: Disabling Discipline deactivates both & clears ALL Discipline records ----

    @Test
    fun scenario11_disablingDisciplineDeactivatesBothModesAndClearsAllRecords() = runBlocking {
        val clock = FakeClock(millisForDate(2026, 6, 15, 10))
        prefs.setDesignStyle(DesignStyle.CLASSIC)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo(clock = clock, usedMillisOverride = 30 * 60_000L) // < 50% of 180m

        assertTrue(repo.setDisciplineModeEnabled(true) is DisciplineToggleResult.Updated)
        assertTrue(repo.activateObsessionMode() is ObsessionActivationResult.Activated)

        // Complete a focus session during Discipline Mode
        repo.recordFocusSession(
            startedAtMs = clock.wallMs,
            endedAtMs = clock.wallMs + 25 * 60_000L,
            plannedSeconds = 25 * 60,
            durationSeconds = 25 * 60,
            completed = true,
            sessionName = "Morning Sprint"
        )
        val beforeLeave = prefs.getSnapshot()
        assertEquals(1, beforeLeave.disciplineFocusSessions.size)
        assertEquals("Morning Sprint", beforeLeave.disciplineFocusSessions.first().sessionName)
        assertTrue(beforeLeave.disciplineStartedAtMs > 0L)
        assertTrue(beforeLeave.obsessionStartedAtMs > 0L)

        // Turn off Discipline Mode -> all Discipline records must be wiped
        val offRes = repo.setDisciplineModeEnabled(false)
        assertTrue(offRes is DisciplineToggleResult.Updated)

        val snap = prefs.getSnapshot()
        assertFalse(snap.disciplineModeEnabled)
        assertFalse(snap.obsessionModeEnabled)
        assertEquals(0L, snap.disciplineStartedAtMs)
        assertEquals(0L, snap.obsessionStartedAtMs)
        assertTrue("All Discipline focus session records must be deleted on leave", snap.disciplineFocusSessions.isEmpty())
        assertEquals("", snap.disciplineDailyLimitLatchDateIso)
        assertEquals(DesignStyle.CLASSIC, snap.designStyle)
        assertNull(snap.disciplineModeState.previousDesignStyle)
    }

    // ---- Scenario 12: Restarting the application preserves consistent states ----

    @Test
    fun scenario12_restartingAppPreservesConsistentStates() = runBlocking {
        val day1Clock = FakeClock(millisForDate(2026, 6, 15, 14))
        prefs.setDesignStyle(DesignStyle.EXPRESS)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)

        val repoBeforeRestart = createRepo(clock = day1Clock)
        repoBeforeRestart.setDisciplineModeEnabled(true)
        assertTrue(repoBeforeRestart.activateObsessionMode() is ObsessionActivationResult.Activated)
        prefs.latchDisciplineDailyLimitReached("2026-06-15")
        val focusSession = FocusSessionPolicy.start(minutes = 45, nowWallMs = day1Clock.wallMs, sessionName = "Study")
        prefs.saveFocusSession(focusSession)

        // Simulate cold process restart with fresh IslePreferences & IsleRepository instances
        val restartedPrefs = IslePreferences(app)
        val restartedRepo = IsleRepository.createForTest(
            context = app,
            database = db,
            preferences = restartedPrefs,
            backupDirOverride = backupDir,
            clockOverride = day1Clock
        )
        restartedRepo.revalidateDisciplineAndObsession()

        val snapAfterRestart = restartedPrefs.getSnapshot()
        assertTrue(snapAfterRestart.disciplineModeEnabled)
        assertTrue(snapAfterRestart.obsessionModeEnabled)
        assertEquals(DesignStyle.MINIMAL, snapAfterRestart.designStyle)
        assertEquals(DesignStyle.EXPRESS, snapAfterRestart.disciplineModeState.previousDesignStyle)
        assertEquals("2026-06-15", snapAfterRestart.disciplineDailyLimitLatchDateIso)
        assertTrue(snapAfterRestart.focusSessionState.isActiveAt(day1Clock.wallMs))
    }

    // ---- Scenario 13: Rebooting the device does not silently bypass restrictions ----

    @Test
    fun scenario13_rebootDoesNotBypassRestrictionsAndRolloverResetsNextDay() = runBlocking {
        val nowZdt = ZonedDateTime.now(ZoneId.systemDefault())
        val todayIso = nowZdt.toLocalDate().toString()
        val day1Clock = FakeClock(nowZdt.toInstant().toEpochMilli(), bootCountValue = 1)
        prefs.setDailyGoalMinutes(120)
        prefs.setDayStartHour(0)
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)

        val repoDay1 = createRepo(clock = day1Clock, usedMillisOverride = 125 * 60_000L)
        repoDay1.setDisciplineModeEnabled(true)
        assertTrue(repoDay1.activateObsessionMode() is ObsessionActivationResult.Activated)
        prefs.latchDisciplineDailyLimitReached(todayIso)

        // Simulate device reboot on the same logical day
        val receiver = FocusedContentBootReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        delay(150L)

        val day1AfterRebootClock = FakeClock(nowZdt.toInstant().toEpochMilli() + 60_000L, bootCountValue = 2)
        val repoAfterReboot = createRepo(clock = day1AfterRebootClock, usedMillisOverride = 0L)
        repoAfterReboot.revalidateDisciplineAndObsession()

        val snapSameDay = prefs.getSnapshot()
        assertTrue(snapSameDay.disciplineModeEnabled)
        assertTrue(snapSameDay.obsessionModeEnabled)
        assertEquals(todayIso, snapSameDay.disciplineDailyLimitLatchDateIso)
        assertTrue(
            DisciplinePolicy.isDailyLimitEnforced(
                disciplineEnabled = snapSameDay.disciplineModeEnabled,
                usedMillisToday = 0L,
                dailyGoalMinutes = snapSameDay.dailyGoalMinutes,
                latchedDateIso = snapSameDay.disciplineDailyLimitLatchDateIso,
                todayDateIso = todayIso
            )
        )

        // Next logical day rollover clears the daily-limit latch automatically while preserving Discipline Mode
        val nextDayMs = nowZdt.plusDays(1).withHour(1).withMinute(0).toInstant().toEpochMilli()
        val day2Clock = FakeClock(nextDayMs, bootCountValue = 2)
        val repoDay2 = createRepo(clock = day2Clock, usedMillisOverride = 0L)
        val day2Reconcile = repoDay2.revalidateDisciplineAndObsession()
        assertTrue(day2Reconcile.dailyLimitLatchCleared)
        val snapNextDay = prefs.getSnapshot()
        assertTrue(snapNextDay.disciplineModeEnabled)
        assertEquals("", snapNextDay.disciplineDailyLimitLatchDateIso)
        assertFalse(
            DisciplinePolicy.isDailyLimitEnforced(
                disciplineEnabled = snapNextDay.disciplineModeEnabled,
                usedMillisToday = 0L,
                dailyGoalMinutes = snapNextDay.dailyGoalMinutes,
                latchedDateIso = snapNextDay.disciplineDailyLimitLatchDateIso,
                todayDateIso = "2026-06-16"
            )
        )
    }

    // ---- Scenario 14: Appearance restore & daily limit changeable up to 4 hours during Discipline ----

    @Test
    fun scenario14_appearanceRestoreAndDailyLimitChangeableUpTo4HoursInDiscipline() = runBlocking {
        setSystemGrayscale(enabled = true, mode = DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE)
        val repo = createRepo(usedMillisOverride = 0L)

        // Test restoring CLASSIC
        prefs.setDesignStyle(DesignStyle.CLASSIC)
        repo.setDisciplineModeEnabled(true)
        assertTrue(repo.activateObsessionMode() is ObsessionActivationResult.Activated)
        assertEquals(DesignStyle.MINIMAL, prefs.getSnapshot().designStyle)
        repo.deactivateObsessionMode()
        assertEquals(DesignStyle.CLASSIC, prefs.getSnapshot().designStyle)

        // Test restoring EXPRESS via Discipline disable
        prefs.setDesignStyle(DesignStyle.EXPRESS)
        assertTrue(repo.activateObsessionMode() is ObsessionActivationResult.Activated)
        assertEquals(DesignStyle.MINIMAL, prefs.getSnapshot().designStyle)
        assertTrue(repo.setDisciplineModeEnabled(false) is DisciplineToggleResult.Updated)
        assertEquals(DesignStyle.EXPRESS, prefs.getSnapshot().designStyle)

        // Daily limit can be changed (both raised and lowered) while Discipline Mode is ON, up to 240 min max
        prefs.setDailyGoalMinutes(120)
        assertTrue(repo.setDisciplineModeEnabled(true) is DisciplineToggleResult.Updated)

        assertTrue(
            DisciplinePolicy.canChangeDailyGoal(
                disciplineEnabled = true,
                currentGoalMinutes = 120,
                requestedGoalMinutes = 240
            )
        )
        assertFalse(
            DisciplinePolicy.canChangeDailyGoal(
                disciplineEnabled = true,
                currentGoalMinutes = 120,
                requestedGoalMinutes = 255
            )
        )

        // Persistence layer allows raising up to 240 and clamps anything > 240 back to 240
        prefs.setDailyGoalMinutes(240)
        assertEquals(240, prefs.getSnapshot().dailyGoalMinutes)

        prefs.setDailyGoalMinutes(360)
        assertEquals(240, prefs.getSnapshot().dailyGoalMinutes)

        prefs.setDailyGoalMinutes(90)
        assertEquals(90, prefs.getSnapshot().dailyGoalMinutes)
    }

    // ---- Scenario 15: Max 4-hour enable rule & strictly < 50% disable rule ----

    @Test
    fun scenario15_disciplineMax4HourEnableAndUnder50PercentDisableRules() = runBlocking {
        // Cannot turn ON Discipline Mode if daily limit > 4 hours (240 min)
        prefs.setDailyGoalMinutes(300)
        val repo = createRepo(usedMillisOverride = 0L)
        val blockedEnable = repo.setDisciplineModeEnabled(true)
        assertTrue(blockedEnable is DisciplineToggleResult.BlockedLimitExceedsMax)
        assertFalse(prefs.getSnapshot().disciplineModeEnabled)

        // At exact 240 min (4 hours), turning ON succeeds
        prefs.setDailyGoalMinutes(240)
        val allowedEnable = repo.setDisciplineModeEnabled(true)
        assertTrue(allowedEnable is DisciplineToggleResult.Updated)
        assertTrue(prefs.getSnapshot().disciplineModeEnabled)

        // At exact 50% usage (120 min of 240 min), turning OFF MUST be blocked
        val blockedAt50 = repo.setDisciplineModeEnabled(
            enabled = false,
            usedMillisTodayOverride = 120L * 60_000L
        )
        assertTrue(blockedAt50 is DisciplineToggleResult.BlockedUsageAtOrAboveHalf)
        assertTrue(prefs.getSnapshot().disciplineModeEnabled)

        // At 60% usage, turning OFF MUST be blocked
        val blockedAt60 = repo.setDisciplineModeEnabled(
            enabled = false,
            usedMillisTodayOverride = 144L * 60_000L
        )
        assertTrue(blockedAt60 is DisciplineToggleResult.BlockedUsageAtOrAboveHalf)
        assertTrue(prefs.getSnapshot().disciplineModeEnabled)

        // At 49.9% usage (119m 59s of 240m), turning OFF succeeds
        val allowedUnder50 = repo.setDisciplineModeEnabled(
            enabled = false,
            usedMillisTodayOverride = (120L * 60_000L) - 1_000L
        )
        assertTrue(allowedUnder50 is DisciplineToggleResult.Updated)
        assertFalse(prefs.getSnapshot().disciplineModeEnabled)
    }

    // ---- Scenario 16: Discipline Report duration formatting (< 1 day vs >= 1 day) ----

    @Test
    fun scenario16_disciplineReportDurationFormatting() {
        val hourMs = 60L * 60_000L
        val minMs = 60_000L
        val dayMs = 24L * hourMs

        assertEquals("0hrs 0mins", DisciplinePolicy.formatDisciplineDuration(0L))
        assertEquals("6hrs 35mins", DisciplinePolicy.formatDisciplineDuration(6 * hourMs + 35 * minMs))
        assertEquals("23hrs 59mins", DisciplinePolicy.formatDisciplineDuration(23 * hourMs + 59 * minMs))
        assertEquals("1 day 0 hrs 0 mins", DisciplinePolicy.formatDisciplineDuration(1 * dayMs))
        assertEquals("1 day 4 hrs 20 mins", DisciplinePolicy.formatDisciplineDuration(1 * dayMs + 4 * hourMs + 20 * minMs))
        assertEquals("2 days 14 hrs 45 mins", DisciplinePolicy.formatDisciplineDuration(2 * dayMs + 14 * hourMs + 45 * minMs))

        assertEquals("00s", DisciplinePolicy.formatSecondsRemainder(0L))
        assertEquals("00s", DisciplinePolicy.formatSecondsRemainder(-5_000L))
        assertEquals("09s", DisciplinePolicy.formatSecondsRemainder(9_000L))
        assertEquals("59s", DisciplinePolicy.formatSecondsRemainder(59_999L))
        assertEquals("01s", DisciplinePolicy.formatSecondsRemainder(61_000L))
    }

    // ---- Scenario 17: Discipline Mode cannot turn ON while Vacation Mode is active ----

    @Test
    fun scenario17_disciplineBlockedWhileVacationModeActive() = runBlocking {
        assertFalse(DisciplinePolicy.canEnableDiscipline(dailyGoalMinutes = 180, vacationModeActive = true))
        assertTrue(DisciplinePolicy.canEnableDiscipline(dailyGoalMinutes = 180, vacationModeActive = false))

        prefs.setDailyGoalMinutes(180)
        prefs.saveVacationLock(VacationLockState(vacationMode = true))
        val repo = createRepo(usedMillisOverride = 0L)

        val blocked = repo.setDisciplineModeEnabled(true)
        assertTrue(blocked is DisciplineToggleResult.BlockedVacationModeActive)
        assertFalse(prefs.getSnapshot().disciplineModeEnabled)

        // Turning off Vacation Mode allows Discipline Mode to turn ON again
        prefs.clearVacationLock()
        val allowed = repo.setDisciplineModeEnabled(true)
        assertTrue(allowed is DisciplineToggleResult.Updated)
        assertTrue(prefs.getSnapshot().disciplineModeEnabled)
    }

    // ---- Scenario 18: Discipline Report share image rendering & cache file export ----

    @Test
    fun scenario18_disciplineReportShareImageRendersAndWritesPng() {
        val snapshot = DisciplineReportShareSnapshot(
            brandTitle = "Build",
            reportTitle = "Discipline Report",
            statusBadge = "ACTIVE",
            timeSpentLabel = "Time Spent in Discipline Mode",
            durationFormatted = "2 days 14 hrs 45 mins",
            startedAtText = "Started Dec 12, 9:00 AM",
            dailyUsageText = "1h 10m of 3h used today",
            dailyUsagePercent = 38,
            isDailyLimitEnforced = false,
            obsessionTitle = "Obsession Mode",
            obsessionEnabled = true,
            obsessionStatusBadge = "ACTIVE",
            obsessionDetailText = "Active for 6hrs 35mins",
            obsessionPills = listOf("Minimal Style: LOCKED", "System Grayscale: ACTIVE"),
            focusSectionTitle = "DISCIPLINE FOCUS SESSIONS",
            focusCountLabel = "Completed Sessions",
            focusCountValue = "2",
            focusTotalLabel = "Total Focused",
            focusTotalValue = "1h 30m",
            sessions = listOf(
                DisciplineReportShareSessionItem("Deep Work", "Dec 14, 2:00 PM", "45m"),
                DisciplineReportShareSessionItem("Reading", "Dec 13, 8:30 PM", "45m")
            ),
            emptySessionsText = "No Discipline focus sessions yet",
            moreSessionsText = null,
            footerText = "Build · Dec 15, 8:50 AM",
            palette = DisciplineReportSharePalette(
                background = 0xFF0E0F12.toInt(),
                cardBackground = 0xFF17191F.toInt(),
                cardBorder = 0xFF2B2E38.toInt(),
                pillBackground = 0xFF232630.toInt(),
                primary = 0xFF7B61FF.toInt(),
                primaryContainer = 0xFF29214D.toInt(),
                onPrimaryContainer = 0xFFE6DEFF.toInt(),
                error = 0xFFFF5C5C.toInt(),
                onSurface = 0xFFF5F6FA.toInt(),
                onSurfaceVariant = 0xFF9EA3B0.toInt(),
                trackColor = 0xFF262A34.toInt()
            )
        )

        val bitmap = DisciplineReportShareHelper.renderReportBitmap(snapshot)
        try {
            assertEquals(1080, bitmap.width)
            assertTrue(bitmap.height >= 1180)
            val file = DisciplineReportShareHelper.writeReportBitmapToCache(app, bitmap)
            assertTrue(file.exists())
            assertTrue(file.length() > 0L)
            assertTrue(file.name.endsWith(".png"))
        } finally {
            bitmap.recycle()
        }
    }

    // ---- Scenario 19: Focus Session blocks Smart Sidebar and floating small windows ----

    @Test
    fun scenario19_focusSessionBlocksSmartSidebarAndFloatingWindows() {
        val ownPkg = "com.example"
        val exempt = setOf(ownPkg, "com.google.android.dialer")

        // 1. Smart Sidebar opened over Build during Focus Session -> SMART_SIDEBAR_OPEN
        val sidebarEval = LimitGuardPolicy.evaluateFocusSessionWindows(
            windows = listOf(
                FocusWindowSnapshot(packageName = ownPkg, isApplicationWindow = true),
                FocusWindowSnapshot(
                    packageName = "com.coloros.smartsidebar",
                    isApplicationWindow = false,
                    isFloatingOrSmallBounds = true
                )
            ),
            ownPackage = ownPkg,
            exemptPackages = exempt,
            focusSessionActive = true
        )
        assertEquals(FocusWindowViolationType.SMART_SIDEBAR_OPEN, sidebarEval.violation)
        assertEquals("com.coloros.smartsidebar", sidebarEval.offendingPackage)

        // 2. Small floating window (e.g. Instagram via Smart Sidebar) over Build -> FLOATING_OR_SMALL_APP_WINDOW
        val floatingAppEval = LimitGuardPolicy.evaluateFocusSessionWindows(
            windows = listOf(
                FocusWindowSnapshot(packageName = ownPkg, isApplicationWindow = true),
                FocusWindowSnapshot(
                    packageName = "com.instagram.android",
                    isApplicationWindow = true,
                    isFloatingOrSmallBounds = true
                )
            ),
            ownPackage = ownPkg,
            exemptPackages = exempt,
            focusSessionActive = true
        )
        assertEquals(FocusWindowViolationType.FLOATING_OR_SMALL_APP_WINDOW, floatingAppEval.violation)
        assertEquals("com.instagram.android", floatingAppEval.offendingPackage)

        // 3. Picture-in-Picture app window during Focus Session -> FLOATING_OR_SMALL_APP_WINDOW
        val pipEval = LimitGuardPolicy.evaluateFocusSessionWindows(
            windows = listOf(
                FocusWindowSnapshot(packageName = ownPkg, isApplicationWindow = true),
                FocusWindowSnapshot(
                    packageName = "com.google.android.youtube",
                    isApplicationWindow = true,
                    isPictureInPicture = true
                )
            ),
            ownPackage = ownPkg,
            exemptPackages = exempt,
            focusSessionActive = true
        )
        assertEquals(FocusWindowViolationType.FLOATING_OR_SMALL_APP_WINDOW, pipEval.violation)

        // 4. Phone call & Biometric credential prompt remain exempt during Focus Session
        val exemptEval = LimitGuardPolicy.evaluateFocusSessionWindows(
            windows = listOf(
                FocusWindowSnapshot(packageName = ownPkg, isApplicationWindow = true),
                FocusWindowSnapshot(packageName = "com.google.android.dialer", isApplicationWindow = true, isFloatingOrSmallBounds = true),
                FocusWindowSnapshot(
                    packageName = "com.android.settings",
                    className = "com.android.settings.password.ConfirmDeviceCredentialActivity",
                    isApplicationWindow = true,
                    isFloatingOrSmallBounds = true
                )
            ),
            ownPackage = ownPkg,
            exemptPackages = exempt,
            focusSessionActive = true
        )
        assertEquals(FocusWindowViolationType.NONE, exemptEval.violation)

        // 5. Outside Focus Session, floating windows are not blocked by Focus window lock
        val inactiveEval = LimitGuardPolicy.evaluateFocusSessionWindows(
            windows = listOf(
                FocusWindowSnapshot(packageName = ownPkg, isApplicationWindow = true),
                FocusWindowSnapshot(
                    packageName = "com.instagram.android",
                    isApplicationWindow = true,
                    isFloatingOrSmallBounds = true
                )
            ),
            ownPackage = ownPkg,
            exemptPackages = exempt,
            focusSessionActive = false
        )
        assertEquals(FocusWindowViolationType.NONE, inactiveEval.violation)
    }

    // ---- Scenario 20: Flowtime is enabled in Discipline Mode with normal exit ----

    @Test
    fun scenario20_flowtimeEnabledInDisciplineModeWithNormalExit() = runBlocking {
        // Policy allows casual & emergency exit for Flowtime even under Discipline Mode, while timed stays locked
        assertTrue(
            DisciplinePolicy.isFocusCasualExitAllowed(
                disciplineEnabled = true,
                focusSessionActive = true,
                isFlowtime = true
            )
        )
        assertTrue(
            DisciplinePolicy.isFocusEmergencyExitAllowed(
                disciplineEnabled = true,
                focusSessionActive = true,
                isFlowtime = true
            )
        )
        assertFalse(
            DisciplinePolicy.isFocusCasualExitAllowed(
                disciplineEnabled = true,
                focusSessionActive = true,
                isFlowtime = false
            )
        )

        prefs.setDisciplineModeEnabled(true)
        prefs.setGuardPermissionPrompted(true)
        val (vm, vmStore) = createScopedViewModel()
        val collectJob = launch { vm.uiState.collect {} }
        try {
            vm.startFlowtimeSession("Deep Flow")
            repeat(8) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(40L)
            }

            val activeState = prefs.getSnapshot().focusSessionState
            assertTrue("Flowtime should start inside Discipline Mode", activeState.isActiveAt(System.currentTimeMillis()))
            assertTrue("Active session should be Flowtime", activeState.isFlowtime)

            // Normal no-lock stop dialog should be allowed for Flowtime in Discipline Mode
            vm.requestFocusStopNoLockDialog()
            repeat(4) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(30L)
            }
            assertTrue("Normal exit dialog should open for Flowtime in Discipline Mode", vm.showFocusStopNoLockDialog.value)

            // Stopping Flowtime after auth completes cleanly
            vm.stopFocusSessionAfterAuth()
            repeat(8) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(40L)
            }
            assertFalse(
                "Flowtime should stop cleanly under Discipline Mode",
                prefs.getSnapshot().focusSessionState.isActiveAt(System.currentTimeMillis())
            )
        } finally {
            collectJob.cancel()
            vmStore.clear()
        }
    }

    // ---- Scenario 22: Natural timer completion in Discipline Mode updates BOTH Session History & Discipline Report ----

    @Test
    fun scenario22_doneTimerSessionUpdatesHistoryAndReportInDisciplineMode() = runBlocking {
        val realDao = IsleDatabase.getInstance(app).isleDao()
        realDao.clearFocusSessions()
        prefs.setDisciplineModeEnabled(true)

        val (vm, vmStore) = createScopedViewModel()
        val uiCollectJob = launch { vm.uiState.collect {} }
        val discCollectJob = launch { vm.disciplineState.collect {} }
        try {
            // Schedule a session whose end time is ~250ms in the future so observeFocusSession()'s
            // focusCompletionJob wakes up naturally after delay(waitMs + 150L) — the exact path that
            // previously cancelled itself on DataStore's emission.
            val now = System.currentTimeMillis()
            val nearExpiry = FocusSessionState(
                endAtMs = now + 250L,
                minutes = 25,
                pausedRemainingMs = 0L,
                rewardClaimed = false,
                sessionName = "Discipline Timer Done",
                isFlowtime = false,
                startedAtMs = now - 25 * 60_000L + 250L,
                pausedElapsedMs = 0L
            )
            prefs.saveFocusSession(nearExpiry)

            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val dbSessions = realDao.getFocusSessionsSnapshot()
                val reportSessions = vm.disciplineState.value.disciplineFocusSessions
                if (dbSessions.isNotEmpty() && reportSessions.isNotEmpty()) break
                delay(40L)
            }

            val finalPrefs = prefs.getSnapshot()
            assertTrue("Reward should be marked claimed after natural completion", finalPrefs.focusSessionState.rewardClaimed)
            assertEquals(0L, finalPrefs.focusSessionState.endAtMs)
            assertEquals("Discipline report must record the completed session", 1, finalPrefs.disciplineFocusSessions.size)
            assertEquals("Discipline Timer Done", finalPrefs.disciplineFocusSessions.first().sessionName)
            assertEquals(25 * 60, finalPrefs.disciplineFocusSessions.first().durationSeconds)

            val dbSessions = realDao.getFocusSessionsSnapshot()
            assertEquals("Session history Room table must record the completed session", 1, dbSessions.size)
            assertEquals("Discipline Timer Done", dbSessions.first().sessionName)
            assertTrue(dbSessions.first().completed)
            assertEquals("ViewModel uiState.focusSessions must update", 1, vm.uiState.value.focusSessions.size)
            assertEquals("ViewModel disciplineState must update", 1, vm.disciplineState.value.disciplineFocusSessions.size)
        } finally {
            uiCollectJob.cancel()
            discCollectJob.cancel()
            vmStore.clear()
            realDao.clearFocusSessions()
        }
    }

    // ---- Scenario 23: Natural timer completion & due-unclaimed recovery in Normal Mode update Session History ----

    @Test
    fun scenario23_normalModeDoneTimerAndDueRecoveryUpdateSessionHistory() = runBlocking {
        val realDao = IsleDatabase.getInstance(app).isleDao()
        realDao.clearFocusSessions()
        prefs.setDisciplineModeEnabled(false)

        val (vm, vmStore) = createScopedViewModel()
        val uiCollectJob = launch { vm.uiState.collect {} }
        try {
            // 1) Natural expiry via focusCompletionJob
            val now1 = System.currentTimeMillis()
            prefs.saveFocusSession(
                FocusSessionState(
                    endAtMs = now1 + 220L,
                    minutes = 15,
                    pausedRemainingMs = 0L,
                    rewardClaimed = false,
                    sessionName = "Normal Live Done",
                    isFlowtime = false,
                    startedAtMs = now1 - 15 * 60_000L + 220L,
                    pausedElapsedMs = 0L
                )
            )
            val d1 = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < d1) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (realDao.getFocusSessionsSnapshot().size >= 1) break
                delay(40L)
            }
            assertEquals(1, realDao.getFocusSessionsSnapshot().size)
            assertEquals("Normal Live Done", realDao.getFocusSessionsSnapshot().first().sessionName)

            // 2) Already-expired unclaimed session (e.g., completed while app closed / backgrounded)
            val now2 = System.currentTimeMillis()
            prefs.saveFocusSession(
                FocusSessionState(
                    endAtMs = now2 - 5_000L,
                    minutes = 30,
                    pausedRemainingMs = 0L,
                    rewardClaimed = false,
                    sessionName = "Normal Resume Done",
                    isFlowtime = false,
                    startedAtMs = now2 - 30 * 60_000L - 5_000L,
                    pausedElapsedMs = 0L
                )
            )
            vm.checkFocusCompletionIfDue()

            val d2 = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < d2) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (realDao.getFocusSessionsSnapshot().size >= 2 && vm.uiState.value.focusSessions.size >= 2) break
                delay(40L)
            }

            val allDb = realDao.getFocusSessionsSnapshot()
            assertEquals("Both completed normal sessions must be persisted without duplicates", 2, allDb.size)
            assertTrue(allDb.any { it.sessionName == "Normal Live Done" && it.completed })
            assertTrue(allDb.any { it.sessionName == "Normal Resume Done" && it.completed })
            assertEquals(2, vm.uiState.value.focusSessions.size)
        } finally {
            uiCollectJob.cancel()
            vmStore.clear()
            realDao.clearFocusSessions()
        }
    }

    // ---- Scenario 24: Stopped Flowtime >= 10s updates Session History AND Discipline Report in Discipline Mode ----

    @Test
    fun scenario24_flowtimeStopInDisciplineModeUpdatesHistoryAndReport() = runBlocking {
        val realDao = IsleDatabase.getInstance(app).isleDao()
        realDao.clearFocusSessions()
        prefs.setDisciplineModeEnabled(true)

        val (vm, vmStore) = createScopedViewModel()
        val uiCollectJob = launch { vm.uiState.collect {} }
        val discCollectJob = launch { vm.disciplineState.collect {} }
        try {
            val now = System.currentTimeMillis()
            prefs.saveFocusSession(
                FocusSessionState(
                    endAtMs = 0L,
                    minutes = 0,
                    pausedRemainingMs = 0L,
                    rewardClaimed = false,
                    sessionName = "Flow Sprint",
                    isFlowtime = true,
                    startedAtMs = now - 75_000L,
                    pausedElapsedMs = 0L
                )
            )
            repeat(5) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(30L)
            }

            vm.stopFocusSessionAfterAuth()
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (realDao.getFocusSessionsSnapshot().isNotEmpty() &&
                    vm.disciplineState.value.disciplineFocusSessions.isNotEmpty()
                ) break
                delay(40L)
            }

            val dbSessions = realDao.getFocusSessionsSnapshot()
            assertEquals(1, dbSessions.size)
            assertEquals("Flow Sprint", dbSessions.first().sessionName)
            assertTrue(dbSessions.first().completed)
            assertTrue(dbSessions.first().durationSeconds >= 75)

            val reportSessions = vm.disciplineState.value.disciplineFocusSessions
            assertEquals(1, reportSessions.size)
            assertEquals("Flow Sprint", reportSessions.first().sessionName)
        } finally {
            uiCollectJob.cancel()
            discCollectJob.cancel()
            vmStore.clear()
            realDao.clearFocusSessions()
        }
    }
}
