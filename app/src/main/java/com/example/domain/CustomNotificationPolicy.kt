package com.example.domain

import com.example.data.local.CustomNotificationEntity
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class CustomNotificationType {
    TIME_BASED,
    SCREEN_TIME_BASED;

    companion object {
        fun fromStored(raw: String): CustomNotificationType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TIME_BASED
    }
}

enum class NotificationRepeatMode {
    ONCE,
    DAILY,
    WEEKDAYS;

    companion object {
        fun fromStored(raw: String): NotificationRepeatMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DAILY
    }
}

enum class NotificationValidationError {
    EMPTY_TITLE,
    EMPTY_MESSAGE,
    NO_WEEKDAYS_SELECTED,
    INVALID_THRESHOLD
}

sealed interface NotificationValidationResult {
    data object Valid : NotificationValidationResult
    data class Invalid(val error: NotificationValidationError) : NotificationValidationResult
}

/**
 * Pure Kotlin domain policy for Build's offline Custom Notifications.
 * Handles input sanitization, validation, next-trigger wall-clock computation for Once/Daily/Weekdays,
 * duplicate-fire prevention, and multi-threshold screen-time evaluation.
 */
object CustomNotificationPolicy {

    const val MAX_TITLE_LENGTH = 60
    const val MAX_MESSAGE_LENGTH = 200
    const val MIN_THRESHOLD_MINUTES = 1
    const val MAX_THRESHOLD_MINUTES = 720 // 12 hours

    const val BIT_MONDAY = 1 shl 0
    const val BIT_TUESDAY = 1 shl 1
    const val BIT_WEDNESDAY = 1 shl 2
    const val BIT_THURSDAY = 1 shl 3
    const val BIT_FRIDAY = 1 shl 4
    const val BIT_SATURDAY = 1 shl 5
    const val BIT_SUNDAY = 1 shl 6
    const val ALL_WEEKDAYS_MASK =
        BIT_MONDAY or BIT_TUESDAY or BIT_WEDNESDAY or BIT_THURSDAY or BIT_FRIDAY or BIT_SATURDAY or BIT_SUNDAY

    val ORDERED_BITS_MONDAY_FIRST: List<Int> = listOf(
        BIT_MONDAY,
        BIT_TUESDAY,
        BIT_WEDNESDAY,
        BIT_THURSDAY,
        BIT_FRIDAY,
        BIT_SATURDAY,
        BIT_SUNDAY
    )

    val ORDERED_BITS_SUNDAY_FIRST: List<Int> = listOf(
        BIT_SUNDAY,
        BIT_MONDAY,
        BIT_TUESDAY,
        BIT_WEDNESDAY,
        BIT_THURSDAY,
        BIT_FRIDAY,
        BIT_SATURDAY
    )

    fun orderedWeekdayBits(weekStartsMonday: Boolean): List<Int> =
        if (weekStartsMonday) ORDERED_BITS_MONDAY_FIRST else ORDERED_BITS_SUNDAY_FIRST

    fun calendarDayToBit(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.MONDAY -> BIT_MONDAY
        Calendar.TUESDAY -> BIT_TUESDAY
        Calendar.WEDNESDAY -> BIT_WEDNESDAY
        Calendar.THURSDAY -> BIT_THURSDAY
        Calendar.FRIDAY -> BIT_FRIDAY
        Calendar.SATURDAY -> BIT_SATURDAY
        Calendar.SUNDAY -> BIT_SUNDAY
        else -> 0
    }

    fun toggleWeekdayBit(mask: Int, bit: Int): Int =
        (mask and ALL_WEEKDAYS_MASK) xor (bit and ALL_WEEKDAYS_MASK)

    fun isWeekdaySelected(mask: Int, bit: Int): Boolean =
        (mask and bit) != 0

    fun sanitizeTitle(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE_LENGTH)

    fun sanitizeMessage(raw: String): String =
        raw.trim().take(MAX_MESSAGE_LENGTH)

    fun validate(
        title: String,
        message: String,
        type: CustomNotificationType,
        repeatMode: NotificationRepeatMode,
        weekdaysMask: Int,
        thresholdMinutes: Int
    ): NotificationValidationResult {
        if (sanitizeTitle(title).isEmpty()) {
            return NotificationValidationResult.Invalid(NotificationValidationError.EMPTY_TITLE)
        }
        if (sanitizeMessage(message).isEmpty()) {
            return NotificationValidationResult.Invalid(NotificationValidationError.EMPTY_MESSAGE)
        }
        if (repeatMode == NotificationRepeatMode.WEEKDAYS &&
            (weekdaysMask and ALL_WEEKDAYS_MASK) == 0
        ) {
            return NotificationValidationResult.Invalid(NotificationValidationError.NO_WEEKDAYS_SELECTED)
        }
        if (type == CustomNotificationType.SCREEN_TIME_BASED &&
            thresholdMinutes !in MIN_THRESHOLD_MINUTES..MAX_THRESHOLD_MINUTES
        ) {
            return NotificationValidationResult.Invalid(NotificationValidationError.INVALID_THRESHOLD)
        }
        return NotificationValidationResult.Valid
    }

    fun calendarDateIso(calendar: Calendar): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH)
    )

    fun calendarDateIsoAt(wallMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = wallMs }
        return calendarDateIso(cal)
    }

    /**
     * Computes the next future wall-clock timestamp (in epoch millis) for a TIME_BASED notification.
     * Returns `null` if disabled, not TIME_BASED, or WEEKDAYS with an empty weekday bitmask.
     */
    fun computeNextTriggerWallMillis(
        entity: CustomNotificationEntity,
        nowWallMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (!entity.isEnabled) return null
        if (CustomNotificationType.fromStored(entity.type) != CustomNotificationType.TIME_BASED) {
            return null
        }

        val hour = entity.hourOfDay.coerceIn(0, 23)
        val minute = entity.minute.coerceIn(0, 59)
        val mode = NotificationRepeatMode.fromStored(entity.repeatMode)

        return when (mode) {
            NotificationRepeatMode.ONCE -> {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowWallMs
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (cal.timeInMillis <= nowWallMs) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }

            NotificationRepeatMode.DAILY -> {
                val cal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowWallMs
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (cal.timeInMillis <= nowWallMs || calendarDateIso(cal) == entity.lastTriggeredDateIso) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }

            NotificationRepeatMode.WEEKDAYS -> {
                val mask = entity.weekdaysMask and ALL_WEEKDAYS_MASK
                if (mask == 0) return null
                for (dayOffset in 0..7) {
                    val cal = Calendar.getInstance(timeZone).apply {
                        timeInMillis = nowWallMs
                        add(Calendar.DAY_OF_YEAR, dayOffset)
                        set(Calendar.HOUR_OF_DAY, hour)
                        set(Calendar.MINUTE, minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (cal.timeInMillis <= nowWallMs) continue
                    val dayBit = calendarDayToBit(cal.get(Calendar.DAY_OF_WEEK))
                    if ((mask and dayBit) == 0) continue
                    if (calendarDateIso(cal) == entity.lastTriggeredDateIso) continue
                    return cal.timeInMillis
                }
                null
            }
        }
    }

    /**
     * Checks whether a TIME_BASED notification should fire right now, preventing duplicates
     * for the same scheduled date and validating selected weekdays.
     */
    fun shouldFireTimeNotification(
        entity: CustomNotificationEntity,
        nowWallMs: Long,
        scheduledDateIso: String? = null,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        if (!entity.isEnabled) return false
        if (CustomNotificationType.fromStored(entity.type) != CustomNotificationType.TIME_BASED) {
            return false
        }
        val effectiveDateIso = scheduledDateIso?.takeIf { it.isNotBlank() }
            ?: calendarDateIsoAt(nowWallMs, timeZone)
        if (entity.lastTriggeredDateIso == effectiveDateIso) {
            return false
        }
        val mode = NotificationRepeatMode.fromStored(entity.repeatMode)
        if (mode == NotificationRepeatMode.WEEKDAYS) {
            val mask = entity.weekdaysMask and ALL_WEEKDAYS_MASK
            if (mask == 0) return false
            // If scheduledDateIso is not explicitly provided, verify today matches the weekday mask.
            if (scheduledDateIso.isNullOrBlank()) {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowWallMs }
                val todayBit = calendarDayToBit(cal.get(Calendar.DAY_OF_WEEK))
                if ((mask and todayBit) == 0) return false
            }
        }
        return true
    }

    /**
     * Returns whether a notification should stay enabled after firing.
     * `ONCE` notifications automatically disable themselves after delivering once.
     */
    fun shouldStayEnabledAfterTrigger(entity: CustomNotificationEntity): Boolean =
        NotificationRepeatMode.fromStored(entity.repeatMode) != NotificationRepeatMode.ONCE

    fun shouldStayEnabledAfterTimeTrigger(entity: CustomNotificationEntity): Boolean =
        shouldStayEnabledAfterTrigger(entity)

    /**
     * Maps an ISO calendar date (`yyyy-MM-dd`) to its weekday bit (`BIT_MONDAY`..`BIT_SUNDAY`),
     * returning `0` if [dateIso] cannot be parsed.
     */
    fun weekdayBitForIsoDate(dateIso: String): Int {
        val parts = dateIso.trim().split("-")
        if (parts.size != 3) return 0
        val year = parts[0].toIntOrNull() ?: return 0
        val month = parts[1].toIntOrNull() ?: return 0
        val day = parts[2].toIntOrNull() ?: return 0
        if (month !in 1..12 || day !in 1..31) return 0
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }
        return calendarDayToBit(cal.get(Calendar.DAY_OF_WEEK))
    }

    /**
     * Evaluates all SCREEN_TIME_BASED notifications against today's accumulated screen time.
     * Supports Once/Daily/Weekdays repeat rules, multiple independent thresholds, and guarantees
     * each threshold fires at most once per logical day ([logicalTodayIso]).
     */
    fun evaluateScreenTimeTriggers(
        notifications: List<CustomNotificationEntity>,
        todayScreenTimeMinutes: Int,
        logicalTodayIso: String
    ): List<CustomNotificationEntity> {
        if (todayScreenTimeMinutes <= 0 || logicalTodayIso.isBlank()) return emptyList()
        val todayBit = weekdayBitForIsoDate(logicalTodayIso)
        return notifications
            .asSequence()
            .filter { it.isEnabled }
            .filter { CustomNotificationType.fromStored(it.type) == CustomNotificationType.SCREEN_TIME_BASED }
            .filter { it.thresholdMinutes in MIN_THRESHOLD_MINUTES..MAX_THRESHOLD_MINUTES }
            .filter { todayScreenTimeMinutes >= it.thresholdMinutes }
            .filter { it.lastTriggeredDateIso != logicalTodayIso }
            .filter { entity ->
                when (NotificationRepeatMode.fromStored(entity.repeatMode)) {
                    NotificationRepeatMode.ONCE -> entity.lastTriggeredDateIso.isBlank()
                    NotificationRepeatMode.DAILY -> true
                    NotificationRepeatMode.WEEKDAYS -> {
                        val mask = entity.weekdaysMask and ALL_WEEKDAYS_MASK
                        mask != 0 && todayBit != 0 && (mask and todayBit) != 0
                    }
                }
            }
            .sortedWith(compareBy<CustomNotificationEntity> { it.thresholdMinutes }.thenBy { it.id })
            .toList()
    }

    /**
     * Formats a wall-clock hour/minute (0..23, 0..59) in 12-hour or 24-hour style cleanly.
     */
    fun formatClockTime(hourOfDay: Int, minute: Int, is24Hour: Boolean): String {
        val h = hourOfDay.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        if (is24Hour) {
            return String.format(Locale.getDefault(), "%02d:%02d", h, m)
        }
        val amPm = if (h < 12) "AM" else "PM"
        val hour12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return String.format(Locale.getDefault(), "%d:%02d %s", hour12, m, amPm)
    }
}
