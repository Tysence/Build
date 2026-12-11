package com.example.domain

import java.util.Locale

enum class FocusMode {
    TIMER,
    FLOWTIME
}

enum class FocusTimerStyle {
    CIRCLE,
    FLIP,
    DOTS,
    SIMPLE
}

enum class FocusBackgroundPreset {
    DEFAULT,
    NIGHT_CITY,
    FOREST_CABIN,
    CUSTOM
}

data class FocusSessionState(
    val endAtMs: Long = 0L,
    val minutes: Int = 0,
    val pausedRemainingMs: Long = 0L,
    val rewardClaimed: Boolean = false,
    val sessionName: String = "",
    val isFlowtime: Boolean = false,
    val startedAtMs: Long = 0L,
    val pausedElapsedMs: Long = 0L
) {
    val isPaused: Boolean
        get() = if (isFlowtime) {
            startedAtMs == 0L && pausedElapsedMs > 0L
        } else {
            minutes > 0 && endAtMs == 0L && pausedRemainingMs > 0L
        }

    fun isRunningAt(nowWallMs: Long): Boolean = if (isFlowtime) {
        startedAtMs > 0L && pausedElapsedMs == 0L
    } else {
        minutes > 0 && endAtMs > nowWallMs && pausedRemainingMs == 0L
    }

    fun isActiveAt(nowWallMs: Long): Boolean =
        isRunningAt(nowWallMs) || isPaused

    fun isCompletedUnclaimedAt(nowWallMs: Long): Boolean =
        !isFlowtime && minutes > 0 && endAtMs > 0L && nowWallMs >= endAtMs && !rewardClaimed

    fun remainingMillisAt(nowWallMs: Long): Long = when {
        isFlowtime -> 0L
        isPaused -> pausedRemainingMs.coerceAtLeast(0L)
        minutes > 0 && endAtMs > 0L -> (endAtMs - nowWallMs).coerceAtLeast(0L)
        else -> 0L
    }

    fun elapsedMillisAt(nowWallMs: Long): Long = when {
        isFlowtime -> when {
            startedAtMs > 0L -> (nowWallMs - startedAtMs).coerceAtLeast(0L)
            pausedElapsedMs > 0L -> pausedElapsedMs
            else -> 0L
        }
        minutes > 0 -> {
            val total = minutes.toLong() * 60_000L
            (total - remainingMillisAt(nowWallMs)).coerceIn(0L, total)
        }
        else -> 0L
    }

    fun remainingSecondsCeilAt(nowWallMs: Long): Int {
        val remMs = remainingMillisAt(nowWallMs)
        if (remMs <= 0L) return 0
        return ((remMs + 999L) / 1_000L).toInt()
    }
}

data class FocusReward(
    val coins: Int,
    val energy: Int
) {
    val hasReward: Boolean
        get() = coins > 0 || energy > 0
}

/**
 * Pure Kotlin state machine for persisted Focus Time sessions (Timer countdown & Flowtime stopwatch).
 */
object FocusSessionPolicy {

    const val MIN_FOCUS_MINUTES = 1
    const val MAX_FOCUS_MINUTES = 5999 // 99 hours and 59 minutes
    const val MAX_REWARD_MINUTES = 360
    const val MAX_SESSION_NAME_LENGTH = 40
    const val MAX_FOCUS_QUOTE_LENGTH = 120
    const val DEFAULT_FOCUS_QUOTE = "No distractions, just focus."
    const val REWARD_THRESHOLD_MINUTES = 240
    const val REWARD_COINS_AT_THRESHOLD = 5
    const val REWARD_ENERGY_AT_THRESHOLD = 10

    /**
     * Rewards start at 4 hours (240 minutes): completing 4h earns 5 coins and 10 energy,
     * scaling proportionally up to [MAX_REWARD_MINUTES]. Sessions under 4h earn 0 coins & 0 energy.
     * Applies identically to both Timer and Flowtime sessions.
     */
    fun calculateReward(completedMinutes: Int): FocusReward {
        if (completedMinutes < REWARD_THRESHOLD_MINUTES) {
            return FocusReward(coins = 0, energy = 0)
        }
        val clamped = completedMinutes.coerceAtMost(MAX_REWARD_MINUTES)
        val coins = (clamped * REWARD_COINS_AT_THRESHOLD) / REWARD_THRESHOLD_MINUTES
        val energy = (clamped * REWARD_ENERGY_AT_THRESHOLD) / REWARD_THRESHOLD_MINUTES
        return FocusReward(coins = coins, energy = energy)
    }

    fun sanitizeSessionName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_SESSION_NAME_LENGTH)

    fun sanitizeQuote(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_FOCUS_QUOTE_LENGTH)

    fun start(
        minutes: Int,
        nowWallMs: Long,
        sessionName: String = ""
    ): FocusSessionState {
        val safeMinutes = minutes.coerceIn(MIN_FOCUS_MINUTES, MAX_FOCUS_MINUTES)
        return FocusSessionState(
            endAtMs = nowWallMs + safeMinutes.toLong() * 60_000L,
            minutes = safeMinutes,
            pausedRemainingMs = 0L,
            rewardClaimed = false,
            sessionName = sanitizeSessionName(sessionName),
            isFlowtime = false,
            startedAtMs = nowWallMs,
            pausedElapsedMs = 0L
        )
    }

    fun startFlowtime(
        nowWallMs: Long,
        sessionName: String = ""
    ): FocusSessionState {
        return FocusSessionState(
            endAtMs = 0L,
            minutes = 0,
            pausedRemainingMs = 0L,
            rewardClaimed = false,
            sessionName = sanitizeSessionName(sessionName),
            isFlowtime = true,
            startedAtMs = nowWallMs,
            pausedElapsedMs = 0L
        )
    }

    fun pause(current: FocusSessionState, nowWallMs: Long): FocusSessionState {
        if (!current.isRunningAt(nowWallMs)) return current
        if (current.isFlowtime) {
            val elapsed = (nowWallMs - current.startedAtMs).coerceAtLeast(1_000L)
            return current.copy(
                startedAtMs = 0L,
                pausedElapsedMs = elapsed,
                rewardClaimed = false
            )
        }
        val remaining = (current.endAtMs - nowWallMs).coerceAtLeast(1_000L)
        return current.copy(
            endAtMs = 0L,
            pausedRemainingMs = remaining,
            rewardClaimed = false
        )
    }

    fun resume(current: FocusSessionState, nowWallMs: Long): FocusSessionState {
        if (!current.isPaused) return current
        if (current.isFlowtime) {
            return current.copy(
                startedAtMs = (nowWallMs - current.pausedElapsedMs).coerceAtLeast(1L),
                pausedElapsedMs = 0L,
                rewardClaimed = false
            )
        }
        return current.copy(
            endAtMs = nowWallMs + current.pausedRemainingMs.coerceAtLeast(1_000L),
            pausedRemainingMs = 0L,
            rewardClaimed = false
        )
    }

    fun reset(): FocusSessionState = FocusSessionState()

    /**
     * Claims reward once if a persisted running Timer session has reached or passed [FocusSessionState.endAtMs].
     * Returns updated state and the completed minutes if newly claimed (null if not due or already claimed).
     */
    fun claimCompletionIfDue(
        current: FocusSessionState,
        nowWallMs: Long
    ): Pair<FocusSessionState, Int?> {
        if (!current.isCompletedUnclaimedAt(nowWallMs)) {
            return current to null
        }
        val completedMinutes = current.minutes
        val updated = FocusSessionState(
            endAtMs = 0L,
            minutes = completedMinutes,
            pausedRemainingMs = 0L,
            rewardClaimed = true,
            sessionName = current.sessionName,
            isFlowtime = false,
            startedAtMs = 0L,
            pausedElapsedMs = 0L
        )
        return updated to completedMinutes
    }

    /**
     * Finishes the current session early and claims reward once if not already claimed.
     */
    fun finishEarly(
        current: FocusSessionState,
        selectedMinutes: Int
    ): Pair<FocusSessionState, Int?> {
        if (current.rewardClaimed && current.minutes > 0 && current.endAtMs == 0L && current.pausedRemainingMs == 0L) {
            return current to null
        }
        val mins = if (current.minutes > 0) {
            current.minutes
        } else {
            selectedMinutes.coerceIn(MIN_FOCUS_MINUTES, MAX_FOCUS_MINUTES)
        }
        val updated = FocusSessionState(
            endAtMs = 0L,
            minutes = mins,
            pausedRemainingMs = 0L,
            rewardClaimed = true,
            sessionName = current.sessionName,
            isFlowtime = current.isFlowtime,
            startedAtMs = 0L,
            pausedElapsedMs = 0L
        )
        return updated to mins
    }

    fun formatRemainingTime(remainingMillis: Long): String {
        val totalSeconds = ((remainingMillis.coerceAtLeast(0L) + 999L) / 1_000L).toInt()
        val hours = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatElapsedTime(elapsedMillis: Long): String {
        val totalSeconds = (elapsedMillis.coerceAtLeast(0L) / 1_000L).toInt()
        val hours = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
