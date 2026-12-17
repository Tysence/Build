package com.example.domain.discipline

import com.example.ui.theme.DesignStyle

/**
 * Pure Kotlin state-machine and invariant enforcer for Discipline Mode and Obsession Mode.
 *
 * Guaranteed invariants:
 * 1. Discipline Mode can only be enabled when the daily screen-time limit is at most 4 hours (240 min).
 * 2. Discipline Mode can only be disabled when today's screen-time usage is strictly under 50% of the
 *    configured daily limit.
 * 3. While Discipline Mode is active, the daily screen-time limit can still be changed, up to the
 *    4-hour (240 min) maximum.
 * 4. Obsession Mode can NEVER activate unless Discipline Mode is enabled AND real system-wide
 *    grayscale is verified active.
 * 5. Activating Obsession Mode saves the user's previous [DesignStyle] (without clobbering it
 *    if already saved) and switches Build to [DesignStyle.MINIMAL].
 * 6. While Obsession Mode is active, attempts to switch [DesignStyle] away from MINIMAL are rejected.
 * 7. Disabling Obsession Mode leaves Discipline Mode active and restores the saved [DesignStyle].
 * 8. Disabling Discipline Mode automatically deactivates Obsession Mode, clears ALL Discipline Mode
 *    records (start timestamps, focus sessions, daily-limit latch), and restores the saved [DesignStyle].
 * 9. Disabling system grayscale (or changing it to a non-grayscale color-correction filter)
 *    immediately deactivates Obsession Mode and restores the saved [DesignStyle], while leaving
 *    Discipline Mode active. Re-enabling grayscale later NEVER auto-reactivates Obsession Mode.
 * 10. Timed focus sessions under Discipline Mode have NO casual exit and NO emergency exit, while
 *     Flowtime focus sessions use the same normal exit flow.
 */
object DisciplinePolicy {

    const val DALTONIZER_MODE_GRAYSCALE = 0

    /** Maximum daily screen-time limit (4 hours) allowed to turn on or use Discipline Mode. */
    const val MAX_DISCIPLINE_DAILY_LIMIT_MINUTES = 240

    /** Screen-time usage must be strictly below 50% of the daily limit to turn off Discipline Mode. */
    const val DISCIPLINE_DISABLE_MAX_USAGE_PERCENT = 50

    fun canEnableDiscipline(
        dailyGoalMinutes: Int,
        vacationModeActive: Boolean = false
    ): Boolean {
        if (vacationModeActive) return false
        return dailyGoalMinutes in 1..MAX_DISCIPLINE_DAILY_LIMIT_MINUTES
    }

    fun canDisableDiscipline(
        usedMillisToday: Long,
        dailyGoalMinutes: Int,
        latchedDateIso: String,
        todayDateIso: String
    ): Boolean {
        if (latchedDateIso.isNotBlank() && todayDateIso.isNotBlank() && latchedDateIso == todayDateIso) {
            return false
        }
        if (dailyGoalMinutes <= 0) return true
        val limitMs = dailyGoalMinutes.toLong() * 60_000L
        return usedMillisToday.coerceAtLeast(0L) * 2L < limitMs
    }

    fun dailyUsagePercent(
        usedMillisToday: Long,
        dailyGoalMinutes: Int
    ): Int {
        if (dailyGoalMinutes <= 0) return 0
        val limitMs = dailyGoalMinutes.toLong() * 60_000L
        return ((usedMillisToday.coerceAtLeast(0L) * 100L) / limitMs).toInt().coerceIn(0, 999)
    }

    fun enableDiscipline(
        current: DisciplineModeState,
        nowWallMs: Long = System.currentTimeMillis()
    ): DisciplineModeState {
        val startedAt = if (current.disciplineEnabled && current.startedAtMs > 0L) {
            current.startedAtMs
        } else {
            nowWallMs.coerceAtLeast(1L)
        }
        return current.copy(
            disciplineEnabled = true,
            startedAtMs = startedAt
        )
    }

    fun disableDiscipline(
        current: DisciplineModeState,
        currentStyle: DesignStyle
    ): Pair<DisciplineModeState, DesignStyle> {
        val restoredStyle = if (current.obsessionEnabled) {
            current.previousDesignStyle ?: currentStyle
        } else {
            currentStyle
        }
        val nextState = DisciplineModeState(
            disciplineEnabled = false,
            obsessionEnabled = false,
            previousDesignStyle = null,
            dailyLimitLockedDateIso = "",
            startedAtMs = 0L,
            obsessionStartedAtMs = 0L
        )
        return nextState to restoredStyle
    }

    fun activateObsession(
        current: DisciplineModeState,
        currentStyle: DesignStyle,
        grayscale: GrayscaleVerification,
        nowWallMs: Long = System.currentTimeMillis()
    ): ObsessionActivationResult {
        if (!current.disciplineEnabled) {
            return ObsessionActivationResult.FailedRequiresDiscipline
        }
        if (!grayscale.isVerifiedGrayscale) {
            return ObsessionActivationResult.FailedGrayscaleNotActive(grayscale)
        }
        val preservedPrevious = if (current.obsessionEnabled && current.previousDesignStyle != null) {
            current.previousDesignStyle
        } else {
            currentStyle
        }
        val obsessionStarted = if (current.obsessionEnabled && current.obsessionStartedAtMs > 0L) {
            current.obsessionStartedAtMs
        } else {
            nowWallMs.coerceAtLeast(1L)
        }
        val nextState = current.copy(
            disciplineEnabled = true,
            obsessionEnabled = true,
            previousDesignStyle = preservedPrevious,
            obsessionStartedAtMs = obsessionStarted
        )
        return ObsessionActivationResult.Activated(
            state = nextState,
            appliedStyle = DesignStyle.MINIMAL
        )
    }

    fun deactivateObsession(
        current: DisciplineModeState,
        currentStyle: DesignStyle
    ): Pair<DisciplineModeState, DesignStyle> {
        val restoredStyle = if (current.obsessionEnabled) {
            current.previousDesignStyle ?: currentStyle
        } else {
            currentStyle
        }
        val nextState = current.copy(
            obsessionEnabled = false,
            previousDesignStyle = null,
            obsessionStartedAtMs = 0L
        )
        return nextState to restoredStyle
    }

    /**
     * Prevents changing visual style away from [DesignStyle.MINIMAL] while Obsession Mode is active.
     */
    fun resolveDesignStyleChange(
        requestedStyle: DesignStyle,
        state: DisciplineModeState
    ): DesignStyle {
        return if (state.isStyleLockedToMinimal) {
            DesignStyle.MINIMAL
        } else {
            requestedStyle
        }
    }

    /**
     * Reconciles persisted state against actual system grayscale and current logical date.
     * Safe to invoke on app start, app resume, Accessibility connect, Settings.Secure change,
     * and device reboot. Never auto-reactivates Obsession Mode.
     */
    fun reconcile(
        state: DisciplineModeState,
        currentStyle: DesignStyle,
        grayscale: GrayscaleVerification,
        todayDateIso: String
    ): DisciplineReconcileResult {
        var nextState = state
        var nextStyle = currentStyle
        var changed = false
        var obsessionAutoDeactivated = false
        var latchCleared = false

        // Invariant 1: Obsession cannot exist without Discipline.
        if (!nextState.disciplineEnabled && nextState.obsessionEnabled) {
            val restored = nextState.previousDesignStyle ?: nextStyle
            nextState = nextState.copy(
                obsessionEnabled = false,
                previousDesignStyle = null,
                obsessionStartedAtMs = 0L
            )
            nextStyle = restored
            changed = true
            obsessionAutoDeactivated = true
        }

        // Invariant 2: Active Obsession requires real system grayscale.
        if (nextState.disciplineEnabled && nextState.obsessionEnabled) {
            if (!grayscale.isVerifiedGrayscale) {
                val restored = nextState.previousDesignStyle ?: nextStyle
                nextState = nextState.copy(
                    obsessionEnabled = false,
                    previousDesignStyle = null,
                    obsessionStartedAtMs = 0L
                )
                nextStyle = restored
                changed = true
                obsessionAutoDeactivated = true
            } else if (nextStyle != DesignStyle.MINIMAL) {
                val savedPrev = nextState.previousDesignStyle ?: nextStyle
                nextState = nextState.copy(previousDesignStyle = savedPrev)
                nextStyle = DesignStyle.MINIMAL
                changed = true
            }
        }

        // Clean up orphaned Obsession metadata when Obsession is inactive.
        if (!nextState.obsessionEnabled && (nextState.previousDesignStyle != null || nextState.obsessionStartedAtMs != 0L)) {
            nextState = nextState.copy(
                previousDesignStyle = null,
                obsessionStartedAtMs = 0L
            )
            changed = true
        }

        // Clean up orphaned Discipline timestamp when Discipline is inactive.
        if (!nextState.disciplineEnabled && nextState.startedAtMs != 0L) {
            nextState = nextState.copy(startedAtMs = 0L)
            changed = true
        }

        // Invariant 3: Daily limit latch clears automatically on logical day rollover or Discipline OFF.
        val storedLatch = nextState.dailyLimitLockedDateIso
        if (storedLatch.isNotBlank() && (!nextState.disciplineEnabled || (todayDateIso.isNotBlank() && storedLatch != todayDateIso))) {
            nextState = nextState.copy(dailyLimitLockedDateIso = "")
            changed = true
            latchCleared = true
        }

        return DisciplineReconcileResult(
            state = nextState,
            resolvedStyle = nextStyle,
            changed = changed,
            obsessionAutoDeactivated = obsessionAutoDeactivated,
            dailyLimitLatchCleared = latchCleared
        )
    }

    /**
     * Evaluates whether Discipline Mode strict daily screen-time blocking is currently enforced.
     */
    fun isDailyLimitEnforced(
        disciplineEnabled: Boolean,
        usedMillisToday: Long,
        dailyGoalMinutes: Int,
        latchedDateIso: String,
        todayDateIso: String
    ): Boolean {
        if (!disciplineEnabled) return false
        if (latchedDateIso.isNotBlank() && todayDateIso.isNotBlank() && latchedDateIso == todayDateIso) {
            return true
        }
        if (dailyGoalMinutes <= 0) return false
        val limitMs = dailyGoalMinutes.toLong() * 60_000L
        return usedMillisToday.coerceAtLeast(0L) >= limitMs
    }

    /**
     * Remaining daily screen-time budget in milliseconds before Discipline blocks apps.
     * Returns 0 when already enforced or when Discipline Mode is inactive.
     */
    fun remainingDailyBudgetMillis(
        disciplineEnabled: Boolean,
        usedMillisToday: Long,
        dailyGoalMinutes: Int,
        latchedDateIso: String,
        todayDateIso: String
    ): Long {
        if (!disciplineEnabled || dailyGoalMinutes <= 0) return 0L
        if (isDailyLimitEnforced(disciplineEnabled, usedMillisToday, dailyGoalMinutes, latchedDateIso, todayDateIso)) {
            return 0L
        }
        val limitMs = dailyGoalMinutes.toLong() * 60_000L
        return (limitMs - usedMillisToday.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    /**
     * While Discipline Mode is active, the user may change their daily screen-time limit as long as
     * it stays within the 4-hour (240 minute) Discipline maximum.
     */
    fun canChangeDailyGoal(
        disciplineEnabled: Boolean,
        isDailyLimitEnforced: Boolean = false,
        isFocusSessionActive: Boolean = false,
        currentGoalMinutes: Int = 0,
        requestedGoalMinutes: Int
    ): Boolean {
        if (requestedGoalMinutes <= 0) return false
        return if (disciplineEnabled) {
            requestedGoalMinutes <= MAX_DISCIPLINE_DAILY_LIMIT_MINUTES
        } else {
            true
        }
    }

    fun clampDailyGoalForDiscipline(
        requestedGoalMinutes: Int,
        disciplineEnabled: Boolean,
        minMinutes: Int,
        maxNormalMinutes: Int
    ): Int {
        val maxAllowed = if (disciplineEnabled) MAX_DISCIPLINE_DAILY_LIMIT_MINUTES else maxNormalMinutes
        return requestedGoalMinutes.coerceIn(minMinutes, maxAllowed)
    }

    /**
     * Casual pause / early-exit controls are disabled while a timed Focus Session is active in
     * Discipline Mode. Flowtime sessions retain normal exit behavior.
     */
    fun isFocusCasualExitAllowed(
        disciplineEnabled: Boolean,
        focusSessionActive: Boolean,
        isFlowtime: Boolean = false
    ): Boolean = isFlowtime || !(disciplineEnabled && focusSessionActive)

    /**
     * Emergency exit is disabled while a timed Focus Session is active in Discipline Mode.
     * Flowtime sessions retain normal exit behavior.
     */
    fun isFocusEmergencyExitAllowed(
        disciplineEnabled: Boolean,
        focusSessionActive: Boolean,
        isFlowtime: Boolean = false
    ): Boolean = isFlowtime || !(disciplineEnabled && focusSessionActive)

    /**
     * Formats time spent in Discipline Mode for the Discipline Report:
     * - Under 1 day (< 24h): "6hrs 35mins"
     * - 1 day or more (>= 24h): "1 day 4 hrs 20 mins" / "2 days 14 hrs 45 mins"
     */
    fun formatDisciplineDuration(elapsedMs: Long): String {
        val totalMinutes = elapsedMs.coerceAtLeast(0L) / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val mins = totalMinutes % 60L
        return if (days == 0L) {
            "${hours}hrs ${mins}mins"
        } else {
            val dayUnit = if (days == 1L) "day" else "days"
            "$days $dayUnit $hours hrs $mins mins"
        }
    }

    /**
     * Formats the trailing live seconds component ("00s".."59s") of an elapsed Discipline or
     * Obsession duration for crisp real-time telemetry updates.
     */
    fun formatSecondsRemainder(elapsedMs: Long): String {
        val secs = ((elapsedMs.coerceAtLeast(0L) / 1_000L) % 60L).toInt()
        return "%02ds".format(secs)
    }
}
