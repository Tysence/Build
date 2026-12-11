package com.example.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * API 24+ safe calendar date value object representing a local YYYY-MM-DD day.
 */
data class IsleDate(
    val year: Int,
    val month: Int, // 1..12
    val day: Int    // 1..31
) : Comparable<IsleDate> {

    fun toIso(): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    fun toCalendar(timeZone: TimeZone = TimeZone.getDefault()): Calendar = Calendar.getInstance(timeZone).apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun startOfDayMillis(): Long = toCalendar().timeInMillis

    fun endOfDayMillis(): Long = toCalendar().apply {
        add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis - 1L

    /**
     * Returns exact half-open [dayStartMs, nextDayStartMs) bounds respecting [dayStartHour]
     * and Daylight Saving Time (23h spring-forward and 25h fall-back days).
     */
    fun dayWindowMillis(
        dayStartHour: Int = 0,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Long, Long> {
        val safeHour = dayStartHour.coerceIn(0, 6)
        val startCal = Calendar.getInstance(timeZone).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, 1)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    fun plusDays(days: Int): IsleDate {
        val cal = toCalendar(UTC_TZ)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return fromCalendar(cal)
    }

    fun minusDays(days: Int): IsleDate = plusDays(-days)

    fun plusMonths(months: Int): IsleDate {
        val cal = toCalendar(UTC_TZ)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.add(Calendar.MONTH, months)
        return fromCalendar(cal)
    }

    fun firstOfMonth(): IsleDate = copy(day = 1)

    fun daysInMonth(): Int = toCalendar(UTC_TZ).getActualMaximum(Calendar.DAY_OF_MONTH)

    /** Monday = 1 ... Sunday = 7 */
    fun dayOfWeekMon1(): Int {
        val calDow = toCalendar(UTC_TZ).get(Calendar.DAY_OF_WEEK)
        return if (calDow == Calendar.SUNDAY) 7 else calDow - 1
    }

    fun formatMedium(locale: Locale = Locale.getDefault()): String {
        val fmt = SimpleDateFormat("EEE, MMM d, yyyy", locale)
        return fmt.format(toCalendar().time)
    }

    fun formatShort(locale: Locale = Locale.getDefault()): String {
        val fmt = SimpleDateFormat("MMM d", locale)
        return fmt.format(toCalendar().time)
    }

    fun formatMonthYear(locale: Locale = Locale.getDefault()): String {
        val fmt = SimpleDateFormat("MMMM yyyy", locale)
        val raw = fmt.format(toCalendar().time)
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    override fun compareTo(other: IsleDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    companion object {
        private val UTC_TZ: TimeZone = TimeZone.getTimeZone("UTC")

        fun today(timeZone: TimeZone = TimeZone.getDefault()): IsleDate =
            fromCalendar(Calendar.getInstance(timeZone))

        fun fromCalendar(cal: Calendar): IsleDate = IsleDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )

        fun parse(iso: String): IsleDate? {
            val parts = iso.split("-")
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            if (m !in 1..12 || d !in 1..31) return null
            return IsleDate(y, m, d)
        }

        fun currentHourOfDay(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        fun daysBetween(start: IsleDate, end: IsleDate): Int {
            val diffMs = end.toCalendar(UTC_TZ).timeInMillis - start.toCalendar(UTC_TZ).timeInMillis
            return (diffMs / 86_400_000L).toInt()
        }
    }
}
