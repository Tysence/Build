package com.example.domain

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Snapshot of persisted vacation lock state stored in DataStore.
 */
data class VacationLockState(
    val vacationMode: Boolean = false,
    val lockedUntilWallMs: Long = 0L,
    val lockedUntilElapsedMs: Long = 0L,
    val lockBootCount: Int = -1,
    val vacationDayIso: String = ""
)

sealed interface VacationStartCheck {
    data object Allowed : VacationStartCheck
    data class OverThreshold(val usedPercent: Int) : VacationStartCheck
    data class AlreadyLocked(val lockedUntilWallMs: Long) : VacationStartCheck
}

/**
 * Pure Kotlin clock abstraction so unit tests can move wall clock, elapsedRealtime,
 * and boot count deterministically without Android dependencies.
 */
interface VacationClock {
    fun wallTimeMillis(): Long
    fun elapsedRealtimeMillis(): Long
    fun bootCount(): Int
    fun timeZone(): TimeZone = TimeZone.getDefault()
}

class AndroidVacationClock(private val context: Context) : VacationClock {
    override fun wallTimeMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
}

/**
 * Single source of truth for vacation start eligibility, tamper-resistant lock deadlines,
 * expiration checks, and human-readable unlock times.
 */
object VacationPolicy {
    /** Number of logical days a vacation lock lasts. */
    const val VACATION_LOCK_DAYS: Int = 1

    /** Maximum fraction of the daily goal allowed when starting vacation (50%). */
    const val MAX_START_GOAL_PERCENT: Int = 50

    /**
     * Checks whether vacation can be started right now.
     * Allowed only if [countedMinutes] <= 50% of [dailyGoalMinutes].
     */
    fun evaluateStartEligibility(
        currentLock: VacationLockState,
        countedMinutes: Int,
        dailyGoalMinutes: Int,
        nowWallMs: Long,
        nowElapsedMs: Long,
        currentBootCount: Int
    ): VacationStartCheck {
        if (isLockActive(currentLock, nowWallMs, nowElapsedMs, currentBootCount)) {
            return VacationStartCheck.AlreadyLocked(currentLock.lockedUntilWallMs)
        }
        val safeGoal = dailyGoalMinutes.coerceAtLeast(1)
        val safeCounted = countedMinutes.coerceAtLeast(0)
        // Exact integer comparison: counted / goal <= 1/2  <==>  counted * 2 <= goal
        if (safeCounted * 2 <= safeGoal) {
            return VacationStartCheck.Allowed
        }
        val pct = ((safeCounted * 100.0) / safeGoal).roundToInt().coerceAtLeast(MAX_START_GOAL_PERCENT + 1)
        return VacationStartCheck.OverThreshold(usedPercent = pct)
    }

    /**
     * Computes the logical [IsleDate] for [nowWallMs] given "Day starts at" [dayStartHour] (0..6).
     * For example, at 2:00 AM with dayStartHour = 4, the logical day is still yesterday.
     */
    fun logicalDateFor(
        nowWallMs: Long,
        dayStartHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): IsleDate {
        val safeHour = dayStartHour.coerceIn(0, 6)
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowWallMs }
        if (cal.get(Calendar.HOUR_OF_DAY) < safeHour) {
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        return IsleDate.fromCalendar(cal)
    }

    /**
     * Computes the wall-clock epoch millis for the start of the day [lockDays] after
     * the current logical day, honoring "Day starts at" [dayStartHour] (0..6).
     */
    fun computeNextDayStartMillis(
        nowWallMs: Long,
        dayStartHour: Int,
        lockDays: Int = VACATION_LOCK_DAYS,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val safeHour = dayStartHour.coerceIn(0, 6)
        val logicalDay = logicalDateFor(nowWallMs, safeHour, timeZone)
        val unlockDay = logicalDay.plusDays(lockDays.coerceAtLeast(1))
        return Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, unlockDay.year)
            set(Calendar.MONTH, unlockDay.month - 1)
            set(Calendar.DAY_OF_MONTH, unlockDay.day)
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Creates a new persisted [VacationLockState] locked until the next day start,
     * storing both the wall-clock deadline and the tamper-resistant elapsedRealtime deadline
     * bound to [currentBootCount].
     */
    fun createLockState(
        nowWallMs: Long,
        nowElapsedMs: Long,
        currentBootCount: Int,
        dayStartHour: Int,
        lockDays: Int = VACATION_LOCK_DAYS,
        timeZone: TimeZone = TimeZone.getDefault()
    ): VacationLockState {
        val wallDeadline = computeNextDayStartMillis(
            nowWallMs = nowWallMs,
            dayStartHour = dayStartHour,
            lockDays = lockDays,
            timeZone = timeZone
        )
        val durationMs = (wallDeadline - nowWallMs).coerceAtLeast(1_000L)
        val elapsedDeadline = nowElapsedMs + durationMs
        val dayIso = logicalDateFor(nowWallMs, dayStartHour, timeZone).toIso()
        return VacationLockState(
            vacationMode = true,
            lockedUntilWallMs = wallDeadline,
            lockedUntilElapsedMs = elapsedDeadline,
            lockBootCount = currentBootCount,
            vacationDayIso = dayIso
        )
    }

    /**
     * Returns true when vacation is currently locked on and MUST NOT be turned off.
     *
     * Tamper resistance:
     * - While the device boot count is unchanged, trusts [VacationLockState.lockedUntilElapsedMs]
     *   so moving the system clock forward or backward cannot end the lock early.
     * - After a reboot (boot count changed or unavailable), trusts [VacationLockState.lockedUntilWallMs].
     * - If legacy [VacationLockState.vacationMode] is true with no deadline stored yet (upgrade),
     *   treats it as active until migrated to the next day start.
     */
    fun isLockActive(
        state: VacationLockState,
        nowWallMs: Long,
        nowElapsedMs: Long,
        currentBootCount: Int
    ): Boolean {
        if (!state.vacationMode) return false
        if (state.lockedUntilWallMs <= 0L) return true
        return if (isSameBoot(state, currentBootCount)) {
            nowElapsedMs < state.lockedUntilElapsedMs
        } else {
            nowWallMs < state.lockedUntilWallMs
        }
    }

    /**
     * Returns true when vacation mode is still flagged on in storage, has a deadline,
     * and the lock deadline has been reached so it must auto-end and finalize the vacation day.
     */
    fun isLockExpired(
        state: VacationLockState,
        nowWallMs: Long,
        nowElapsedMs: Long,
        currentBootCount: Int
    ): Boolean {
        if (!state.vacationMode) return false
        if (state.lockedUntilWallMs <= 0L) return false
        return !isLockActive(state, nowWallMs, nowElapsedMs, currentBootCount)
    }

    /**
     * Remaining lock duration in milliseconds (0L if inactive or already expired).
     */
    fun remainingLockMillis(
        state: VacationLockState,
        nowWallMs: Long,
        nowElapsedMs: Long,
        currentBootCount: Int
    ): Long {
        if (!state.vacationMode || state.lockedUntilWallMs <= 0L) return 0L
        val remaining = if (isSameBoot(state, currentBootCount)) {
            state.lockedUntilElapsedMs - nowElapsedMs
        } else {
            state.lockedUntilWallMs - nowWallMs
        }
        return remaining.coerceAtLeast(0L)
    }

    /**
     * Formats a wall-clock unlock deadline cleanly (e.g. "12:00 AM", "4:00 AM").
     */
    fun formatUnlockTime(
        wallDeadlineMs: Long,
        locale: Locale = Locale.US,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val fmt = SimpleDateFormat("h:mm a", locale).apply {
            this.timeZone = timeZone
        }
        return fmt.format(Date(wallDeadlineMs))
    }

    private fun isSameBoot(state: VacationLockState, currentBootCount: Int): Boolean {
        return state.lockBootCount >= 0 &&
            currentBootCount >= 0 &&
            state.lockBootCount == currentBootCount &&
            state.lockedUntilElapsedMs > 0L
    }
}

sealed interface VacationToggleDecision {
    data class NeedsConfirmation(val lockedUntilWallMs: Long) : VacationToggleDecision
    data class RefusedOverThreshold(val usedPercent: Int) : VacationToggleDecision
    data class RefusedLocked(val lockedUntilWallMs: Long) : VacationToggleDecision
    data object AlreadyOff : VacationToggleDecision
}

sealed interface VacationMutationResult {
    data class Started(val lockState: VacationLockState) : VacationMutationResult
    data class RefusedOverThreshold(val usedPercent: Int) : VacationMutationResult
    data class RefusedLocked(val lockedUntilWallMs: Long) : VacationMutationResult
}

/**
 * Storage abstraction backed by DataStore in [IsleRepository] and an in-memory fake in unit tests.
 */
interface VacationLockStore {
    suspend fun readLockState(): VacationLockState
    suspend fun readDayStartHour(): Int
    suspend fun readDailyGoalMinutes(): Int
    suspend fun saveLockState(state: VacationLockState)
    suspend fun clearLockState()
    suspend fun finalizeVacationDay(endingDayIso: String)
    suspend fun markDayAsVacationInProgress(dayIso: String)
}

/**
 * Repository-level guard enforcing all Vacation Mode rules:
 * - Start requires fresh counted usage <= 50% of daily goal.
 * - Active lock cannot be turned off, shortened, or cleared by any entry point, backup, or reset.
 * - Legacy vacationMode=true without deadline is migrated to a lock until next day start.
 * - Auto-ends at deadline: finalizes the ending day as a vacation day (0 coins, 0 energy) and clears lock.
 */
class VacationLockController(
    private val store: VacationLockStore,
    private val clock: VacationClock,
    private val readFreshCountedTodayMinutes: suspend (logicalToday: IsleDate) -> Int,
    private val onLockScheduled: (dayStartHour: Int, lockedUntilWallMs: Long) -> Unit = { _, _ -> }
) {
    /**
     * If vacation was already on from an older version without a deadline, lock it until next day start.
     */
    suspend fun ensureLegacyLockInitialized(): VacationLockState {
        val current = store.readLockState()
        if (current.vacationMode && current.lockedUntilWallMs <= 0L) {
            val dayStartHour = store.readDayStartHour()
            val migrated = VacationPolicy.createLockState(
                nowWallMs = clock.wallTimeMillis(),
                nowElapsedMs = clock.elapsedRealtimeMillis(),
                currentBootCount = clock.bootCount(),
                dayStartHour = dayStartHour,
                timeZone = clock.timeZone()
            )
            store.saveLockState(migrated)
            onLockScheduled(dayStartHour, migrated.lockedUntilWallMs)
            return migrated
        }
        return current
    }

    /**
     * Checks whether an active vacation lock has reached its deadline; if so, finalizes the
     * ending day as a vacation day (streak protected, 0 coins, 0 energy) and clears the lock.
     * Returns true if a vacation expired and was finalized.
     */
    suspend fun checkAndFinalizeIfExpired(): Boolean {
        val state = ensureLegacyLockInitialized()
        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        val boot = clock.bootCount()

        if (!VacationPolicy.isLockExpired(state, nowWall, nowElapsed, boot)) {
            return false
        }

        val dayStartHour = store.readDayStartHour()
        val endingDayIso = state.vacationDayIso.ifBlank {
            VacationPolicy.logicalDateFor(nowWall, dayStartHour, clock.timeZone())
                .minusDays(1)
                .toIso()
        }
        store.finalizeVacationDay(endingDayIso)
        store.clearLockState()
        return true
    }

    suspend fun isCurrentlyLocked(): Boolean {
        checkAndFinalizeIfExpired()
        val state = store.readLockState()
        return VacationPolicy.isLockActive(
            state = state,
            nowWallMs = clock.wallTimeMillis(),
            nowElapsedMs = clock.elapsedRealtimeMillis(),
            currentBootCount = clock.bootCount()
        )
    }

    /**
     * Evaluates a user click on any vacation toggle (Trend Classic/Express/Minimal or Preferences).
     */
    suspend fun evaluateToggleRequest(desiredEnabled: Boolean): VacationToggleDecision {
        checkAndFinalizeIfExpired()
        val state = store.readLockState()
        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        val boot = clock.bootCount()

        if (VacationPolicy.isLockActive(state, nowWall, nowElapsed, boot)) {
            return VacationToggleDecision.RefusedLocked(state.lockedUntilWallMs)
        }

        if (!desiredEnabled) {
            return VacationToggleDecision.AlreadyOff
        }

        val dayStartHour = store.readDayStartHour()
        val logicalToday = VacationPolicy.logicalDateFor(nowWall, dayStartHour, clock.timeZone())
        val freshCountedMinutes = readFreshCountedTodayMinutes(logicalToday)
        val goalMinutes = store.readDailyGoalMinutes()

        return when (
            val check = VacationPolicy.evaluateStartEligibility(
                currentLock = state,
                countedMinutes = freshCountedMinutes,
                dailyGoalMinutes = goalMinutes,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        ) {
            is VacationStartCheck.AlreadyLocked ->
                VacationToggleDecision.RefusedLocked(check.lockedUntilWallMs)
            is VacationStartCheck.OverThreshold ->
                VacationToggleDecision.RefusedOverThreshold(check.usedPercent)
            VacationStartCheck.Allowed -> {
                val unlockWallMs = VacationPolicy.computeNextDayStartMillis(
                    nowWallMs = nowWall,
                    dayStartHour = dayStartHour,
                    timeZone = clock.timeZone()
                )
                VacationToggleDecision.NeedsConfirmation(unlockWallMs)
            }
        }
    }

    /**
     * Final repository-level guard invoked when the user confirms "Start vacation" in the dialog.
     * Re-checks fresh usage and active lock before persisting.
     */
    suspend fun confirmStartVacation(): VacationMutationResult {
        checkAndFinalizeIfExpired()
        val state = store.readLockState()
        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        val boot = clock.bootCount()

        if (VacationPolicy.isLockActive(state, nowWall, nowElapsed, boot)) {
            return VacationMutationResult.RefusedLocked(state.lockedUntilWallMs)
        }

        val dayStartHour = store.readDayStartHour()
        val logicalToday = VacationPolicy.logicalDateFor(nowWall, dayStartHour, clock.timeZone())
        val freshCountedMinutes = readFreshCountedTodayMinutes(logicalToday)
        val goalMinutes = store.readDailyGoalMinutes()

        return when (
            val check = VacationPolicy.evaluateStartEligibility(
                currentLock = state,
                countedMinutes = freshCountedMinutes,
                dailyGoalMinutes = goalMinutes,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        ) {
            is VacationStartCheck.AlreadyLocked ->
                VacationMutationResult.RefusedLocked(check.lockedUntilWallMs)
            is VacationStartCheck.OverThreshold ->
                VacationMutationResult.RefusedOverThreshold(check.usedPercent)
            VacationStartCheck.Allowed -> {
                val lock = VacationPolicy.createLockState(
                    nowWallMs = nowWall,
                    nowElapsedMs = nowElapsed,
                    currentBootCount = boot,
                    dayStartHour = dayStartHour,
                    timeZone = clock.timeZone()
                )
                store.saveLockState(lock)
                store.markDayAsVacationInProgress(lock.vacationDayIso)
                onLockScheduled(dayStartHour, lock.lockedUntilWallMs)
                VacationMutationResult.Started(lock)
            }
        }
    }
}

