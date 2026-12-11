package com.example

import com.example.domain.FocusSessionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusSessionPolicyUnitTest {

    @Test
    fun flowtimeStartsActiveAndCountsUpWithoutAutoCompletion() {
        val startMs = 1_700_000_000_000L
        val state = FocusSessionPolicy.startFlowtime(nowWallMs = startMs, sessionName = "  Deep Work  ")

        assertTrue(state.isFlowtime)
        assertEquals("Deep Work", state.sessionName)
        assertTrue(state.isRunningAt(startMs))
        assertTrue(state.isActiveAt(startMs + 65_000L))
        assertFalse(state.isCompletedUnclaimedAt(startMs + 5 * 3_600_000L))
        assertEquals(65_000L, state.elapsedMillisAt(startMs + 65_000L))
        assertEquals("01:05", FocusSessionPolicy.formatElapsedTime(state.elapsedMillisAt(startMs + 65_000L)))
        assertEquals("1:00:05", FocusSessionPolicy.formatElapsedTime(3_605_000L))
    }

    @Test
    fun flowtimePauseAndResumePreservesElapsedTime() {
        val startMs = 1_700_000_000_000L
        val running = FocusSessionPolicy.startFlowtime(nowWallMs = startMs)
        val paused = FocusSessionPolicy.pause(running, nowWallMs = startMs + 90_000L)

        assertTrue(paused.isPaused)
        assertFalse(paused.isRunningAt(startMs + 120_000L))
        assertEquals(90_000L, paused.elapsedMillisAt(startMs + 120_000L))

        val resumed = FocusSessionPolicy.resume(paused, nowWallMs = startMs + 200_000L)
        assertTrue(resumed.isRunningAt(startMs + 210_000L))
        assertEquals(100_000L, resumed.elapsedMillisAt(startMs + 210_000L))
    }

    @Test
    fun rewardCalculationMatchesForTimerAndFlowtime() {
        val under = FocusSessionPolicy.calculateReward(239)
        assertFalse(under.hasReward)
        assertEquals(0, under.coins)
        assertEquals(0, under.energy)

        val fourHours = FocusSessionPolicy.calculateReward(240)
        assertTrue(fourHours.hasReward)
        assertEquals(5, fourHours.coins)
        assertEquals(10, fourHours.energy)

        val sixHours = FocusSessionPolicy.calculateReward(360)
        assertEquals(7, sixHours.coins)
        assertEquals(15, sixHours.energy)
    }

    @Test
    fun defaultFocusQuoteAndSanitizationWork() {
        assertEquals("No distractions, just focus.", FocusSessionPolicy.DEFAULT_FOCUS_QUOTE)
        assertEquals("Stay   calm".replace(Regex("\\s+"), " "), FocusSessionPolicy.sanitizeQuote("  Stay   calm  "))
        val oversized = "a".repeat(200)
        assertEquals(FocusSessionPolicy.MAX_FOCUS_QUOTE_LENGTH, FocusSessionPolicy.sanitizeQuote(oversized).length)
    }

    @Test
    fun timerSupportsUpTo99Hours59Minutes() {
        assertEquals(99 * 60 + 59, FocusSessionPolicy.MAX_FOCUS_MINUTES)
        val startMs = 1_700_000_000_000L
        val maxState = FocusSessionPolicy.start(minutes = 5999, nowWallMs = startMs)
        assertEquals(5999, maxState.minutes)
        assertEquals("99:59:00", FocusSessionPolicy.formatRemainingTime(maxState.remainingMillisAt(startMs)))

        val clamped = FocusSessionPolicy.start(minutes = 9999, nowWallMs = startMs)
        assertEquals(5999, clamped.minutes)
    }
}
