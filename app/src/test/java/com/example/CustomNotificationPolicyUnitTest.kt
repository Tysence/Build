package com.example

import com.example.data.local.CustomNotificationEntity
import com.example.domain.CustomNotificationPolicy
import com.example.domain.CustomNotificationType
import com.example.domain.NotificationRepeatMode
import com.example.domain.NotificationValidationError
import com.example.domain.NotificationValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CustomNotificationPolicyUnitTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun epochUtc(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(utc).apply {
            clear()
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun onceNotification_schedulesTodayIfFuture_andTomorrowIfPast() {
        val entity = CustomNotificationEntity(
            id = 1L,
            title = "Hydrate",
            message = "Drink water",
            type = CustomNotificationType.TIME_BASED.name,
            isEnabled = true,
            hourOfDay = 14,
            minute = 30,
            repeatMode = NotificationRepeatMode.ONCE.name
        )

        // 2026-04-15 10:00 UTC -> should schedule 2026-04-15 14:30 UTC
        val morningNow = epochUtc(2026, 4, 15, 10, 0)
        val triggerToday = CustomNotificationPolicy.computeNextTriggerWallMillis(entity, morningNow, utc)
        assertEquals(epochUtc(2026, 4, 15, 14, 30), triggerToday)

        // 2026-04-15 15:00 UTC -> should roll to 2026-04-16 14:30 UTC
        val afternoonNow = epochUtc(2026, 4, 15, 15, 0)
        val triggerTomorrow = CustomNotificationPolicy.computeNextTriggerWallMillis(entity, afternoonNow, utc)
        assertEquals(epochUtc(2026, 4, 16, 14, 30), triggerTomorrow)
        assertFalse(CustomNotificationPolicy.shouldStayEnabledAfterTimeTrigger(entity))
    }

    @Test
    fun dailyNotification_skipsSameDayWhenAlreadyTriggered() {
        val entity = CustomNotificationEntity(
            id = 2L,
            title = "Evening Wind-Down",
            message = "Put the phone away",
            type = CustomNotificationType.TIME_BASED.name,
            isEnabled = true,
            hourOfDay = 21,
            minute = 0,
            repeatMode = NotificationRepeatMode.DAILY.name,
            lastTriggeredDateIso = "2026-04-15"
        )

        // Even at 20:55 on 2026-04-15 (e.g. if delivered early by batching), skips 2026-04-15 -> 2026-04-16
        val now = epochUtc(2026, 4, 15, 20, 55)
        val next = CustomNotificationPolicy.computeNextTriggerWallMillis(entity, now, utc)
        assertEquals(epochUtc(2026, 4, 16, 21, 0), next)
        assertTrue(CustomNotificationPolicy.shouldStayEnabledAfterTimeTrigger(entity))
        assertFalse(CustomNotificationPolicy.shouldFireTimeNotification(entity, now, "2026-04-15", utc))
        assertTrue(CustomNotificationPolicy.shouldFireTimeNotification(entity, now, "2026-04-16", utc))
    }

    @Test
    fun weekdaysNotification_picksNextMatchingDayAndWrapsAcrossWeek() {
        // 2026-04-15 is a Wednesday. Select Monday + Friday only.
        val monFriMask = CustomNotificationPolicy.BIT_MONDAY or CustomNotificationPolicy.BIT_FRIDAY
        val entity = CustomNotificationEntity(
            id = 3L,
            title = "Deep Work Check",
            message = "Review your focus plan",
            type = CustomNotificationType.TIME_BASED.name,
            isEnabled = true,
            hourOfDay = 9,
            minute = 0,
            repeatMode = NotificationRepeatMode.WEEKDAYS.name,
            weekdaysMask = monFriMask
        )

        // On Wed 2026-04-15 10:00 -> next matching is Fri 2026-04-17 09:00
        val wedNow = epochUtc(2026, 4, 15, 10, 0)
        assertEquals(
            epochUtc(2026, 4, 17, 9, 0),
            CustomNotificationPolicy.computeNextTriggerWallMillis(entity, wedNow, utc)
        )

        // On Fri 2026-04-17 09:05 (past 09:00) -> wraps to Mon 2026-04-20 09:00
        val friAfterNow = epochUtc(2026, 4, 17, 9, 5)
        assertEquals(
            epochUtc(2026, 4, 20, 9, 0),
            CustomNotificationPolicy.computeNextTriggerWallMillis(entity, friAfterNow, utc)
        )

        // Empty weekday mask returns null safely
        val emptyMaskEntity = entity.copy(weekdaysMask = 0)
        assertNull(CustomNotificationPolicy.computeNextTriggerWallMillis(emptyMaskEntity, wedNow, utc))
    }

    @Test
    fun disabledOrScreenTimeEntity_neverSchedulesTimeAlarm() {
        val disabledTime = CustomNotificationEntity(
            id = 4L,
            title = "Disabled",
            message = "Body",
            type = CustomNotificationType.TIME_BASED.name,
            isEnabled = false,
            hourOfDay = 10,
            minute = 0,
            repeatMode = NotificationRepeatMode.DAILY.name
        )
        val screenTimeRule = CustomNotificationEntity(
            id = 5L,
            title = "1h Alert",
            message = "Take a break",
            type = CustomNotificationType.SCREEN_TIME_BASED.name,
            isEnabled = true,
            thresholdMinutes = 60
        )

        val now = epochUtc(2026, 4, 15, 8, 0)
        assertNull(CustomNotificationPolicy.computeNextTriggerWallMillis(disabledTime, now, utc))
        assertNull(CustomNotificationPolicy.computeNextTriggerWallMillis(screenTimeRule, now, utc))
    }

    @Test
    fun screenTimeEvaluation_supportsMultipleIndependentThresholds_andPreventsDuplicatesPerDay() {
        val rule30 = CustomNotificationEntity(
            id = 10L,
            title = "30 min check",
            message = "Half hour reached",
            type = CustomNotificationType.SCREEN_TIME_BASED.name,
            isEnabled = true,
            thresholdMinutes = 30
        )
        val rule90 = CustomNotificationEntity(
            id = 11L,
            title = "90 min check",
            message = "1.5 hours reached",
            type = CustomNotificationType.SCREEN_TIME_BASED.name,
            isEnabled = true,
            thresholdMinutes = 90
        )
        val ruleDisabled = CustomNotificationEntity(
            id = 12L,
            title = "Disabled 15m",
            message = "Ignored",
            type = CustomNotificationType.SCREEN_TIME_BASED.name,
            isEnabled = false,
            thresholdMinutes = 15
        )
        val timeRule = CustomNotificationEntity(
            id = 13L,
            title = "Morning",
            message = "Ignored by screen-time evaluator",
            type = CustomNotificationType.TIME_BASED.name,
            isEnabled = true
        )

        val all = listOf(rule90, rule30, ruleDisabled, timeRule)

        // At 25m -> none triggered
        assertTrue(CustomNotificationPolicy.evaluateScreenTimeTriggers(all, 25, "2026-04-15").isEmpty())

        // At 45m -> only 30m rule triggers
        val at45 = CustomNotificationPolicy.evaluateScreenTimeTriggers(all, 45, "2026-04-15")
        assertEquals(listOf(10L), at45.map { it.id })

        // Mark 30m triggered today; re-evaluate at 60m -> nothing triggers again
        val after30Fired = listOf(rule90, rule30.copy(lastTriggeredDateIso = "2026-04-15"), ruleDisabled, timeRule)
        assertTrue(CustomNotificationPolicy.evaluateScreenTimeTriggers(after30Fired, 60, "2026-04-15").isEmpty())

        // At 95m -> only the 90m threshold triggers independently
        val at95 = CustomNotificationPolicy.evaluateScreenTimeTriggers(after30Fired, 95, "2026-04-15")
        assertEquals(listOf(11L), at95.map { it.id })

        // On the next logical day (2026-04-16), both reset cleanly and trigger in ascending threshold order
        val afterBothFired = listOf(
            rule90.copy(lastTriggeredDateIso = "2026-04-15"),
            rule30.copy(lastTriggeredDateIso = "2026-04-15"),
            ruleDisabled,
            timeRule
        )
        val nextDayAt100 = CustomNotificationPolicy.evaluateScreenTimeTriggers(afterBothFired, 100, "2026-04-16")
        assertEquals(listOf(10L, 11L), nextDayAt100.map { it.id })
    }

    @Test
    fun validation_catchesEmptyFields_emptyWeekdays_andInvalidThreshold() {
        assertEquals(
            NotificationValidationResult.Invalid(NotificationValidationError.EMPTY_TITLE),
            CustomNotificationPolicy.validate(
                title = "   ",
                message = "Body",
                type = CustomNotificationType.TIME_BASED,
                repeatMode = NotificationRepeatMode.DAILY,
                weekdaysMask = 0,
                thresholdMinutes = 60
            )
        )
        assertEquals(
            NotificationValidationResult.Invalid(NotificationValidationError.EMPTY_MESSAGE),
            CustomNotificationPolicy.validate(
                title = "Title",
                message = " ",
                type = CustomNotificationType.TIME_BASED,
                repeatMode = NotificationRepeatMode.DAILY,
                weekdaysMask = 0,
                thresholdMinutes = 60
            )
        )
        assertEquals(
            NotificationValidationResult.Invalid(NotificationValidationError.NO_WEEKDAYS_SELECTED),
            CustomNotificationPolicy.validate(
                title = "Title",
                message = "Body",
                type = CustomNotificationType.TIME_BASED,
                repeatMode = NotificationRepeatMode.WEEKDAYS,
                weekdaysMask = 0,
                thresholdMinutes = 60
            )
        )
        assertEquals(
            NotificationValidationResult.Invalid(NotificationValidationError.INVALID_THRESHOLD),
            CustomNotificationPolicy.validate(
                title = "Title",
                message = "Body",
                type = CustomNotificationType.SCREEN_TIME_BASED,
                repeatMode = NotificationRepeatMode.DAILY,
                weekdaysMask = 0,
                thresholdMinutes = 0
            )
        )
        assertEquals(
            NotificationValidationResult.Valid,
            CustomNotificationPolicy.validate(
                title = "Break Reminder",
                message = "Stretch your eyes",
                type = CustomNotificationType.SCREEN_TIME_BASED,
                repeatMode = NotificationRepeatMode.DAILY,
                weekdaysMask = 0,
                thresholdMinutes = 45
            )
        )
        assertNotNull(CustomNotificationPolicy.formatClockTime(9, 5, is24Hour = false))
        assertEquals("9:05 AM", CustomNotificationPolicy.formatClockTime(9, 5, is24Hour = false))
        assertEquals("21:05", CustomNotificationPolicy.formatClockTime(21, 5, is24Hour = true))
    }

    @Test
    fun screenTimeOnce_triggersOnceAndShouldAutoDisable() {
        val onceRule = CustomNotificationEntity(
            id = 20L,
            title = "One-Time Limit",
            message = "Hit 45 minutes",
            type = CustomNotificationType.SCREEN_TIME_BASED.name,
            isEnabled = true,
            repeatMode = NotificationRepeatMode.ONCE.name,
            thresholdMinutes = 45
        )
        assertFalse(CustomNotificationPolicy.shouldStayEnabledAfterTrigger(onceRule))

        val firstEval = CustomNotificationPolicy.evaluateScreenTimeTriggers(listOf(onceRule), 50, "2026-04-15")
        assertEquals(listOf(20L), firstEval.map { it.id })

        // Even before isEnabled flips, once lastTriggeredDateIso is populated it must not trigger again on a later day
        val triggeredOnce = onceRule.copy(lastTriggeredDateIso = "2026-04-15")
        assertTrue(CustomNotificationPolicy.evaluateScreenTimeTriggers(listOf(triggeredOnce), 90, "2026-04-16").isEmpty())
    }

    @Test
    fun screenTimeWeekdays_validatesAndEvaluatesMatchingDaysOnly() {
        // Empty weekday mask on SCREEN_TIME_BASED WEEKDAYS is rejected identically to TIME_BASED
        assertEquals(
            NotificationValidationResult.Invalid(NotificationValidationError.NO_WEEKDAYS_SELECTED),
            CustomNotificationPolicy.validate(
                title = "Weekday Screen Alert",
                message = "Take a break",
                type = CustomNotificationType.SCREEN_TIME_BASED,
                repeatMode = NotificationRepeatMode.WEEKDAYS,
                weekdaysMask = 0,
                thresholdMinutes = 60
            )
        )

        // 2026-04-15 = Wednesday, 2026-04-16 = Thursday, 2026-04-17 = Friday
        val wedFriRule = CustomNotificationEntity(
            id = 21L,
            title = "Wed/Fri Screen Check",
            message = "Step outside",
            type = CustomNotificationType.SCREEN_TIME_BASED.name,
            isEnabled = true,
            repeatMode = NotificationRepeatMode.WEEKDAYS.name,
            weekdaysMask = CustomNotificationPolicy.BIT_WEDNESDAY or CustomNotificationPolicy.BIT_FRIDAY,
            thresholdMinutes = 60
        )
        assertTrue(CustomNotificationPolicy.shouldStayEnabledAfterTrigger(wedFriRule))

        // Wednesday -> triggers once, blocked on same Wednesday once marked
        assertEquals(
            listOf(21L),
            CustomNotificationPolicy.evaluateScreenTimeTriggers(listOf(wedFriRule), 65, "2026-04-15").map { it.id }
        )
        val afterWed = wedFriRule.copy(lastTriggeredDateIso = "2026-04-15")
        assertTrue(CustomNotificationPolicy.evaluateScreenTimeTriggers(listOf(afterWed), 80, "2026-04-15").isEmpty())

        // Thursday -> NOT in mask, must NOT trigger
        assertTrue(CustomNotificationPolicy.evaluateScreenTimeTriggers(listOf(afterWed), 120, "2026-04-16").isEmpty())

        // Friday -> in mask, triggers cleanly
        assertEquals(
            listOf(21L),
            CustomNotificationPolicy.evaluateScreenTimeTriggers(listOf(afterWed), 60, "2026-04-17").map { it.id }
        )
    }
}
