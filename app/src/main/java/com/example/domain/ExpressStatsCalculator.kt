package com.example.domain

import com.example.data.local.DailyUsageEntity
import com.example.data.local.FocusSessionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class FocusChartRange { WEEK, MONTH, YEAR }

data class ConsistencyComparison(
    val currentPercent: Int,
    val previousPercent: Int,
    val deltaPercent: Int,
    val hasPreviousData: Boolean
)

data class ExpressOverviewMetrics(
    val thisWeek: Int = 0,
    val thisMonth: Int = 0,
    val thisYear: Int = 0,
    val allTime: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val perfectDayStreak: Int = 0,
    val completions: Int = 0,
    val perWeek: Float = 0f,
    val perfectDays: Int = 0,
    val activeDays: Int = 0,
    val completionRate: Int = 0,
    /** 1..12 for Jan..Dec, or null when no completions in the selected year */
    val bestMonthNumber: Int? = null
)

data class StreakEvolutionPoint(
    val date: IsleDate,
    val streak: Int
)

data class ExpressActivityMetrics(
    /** 12 entries (Jan..Dec) for the selected year */
    val monthlyCompletions: List<Int> = List(12) { 0 },
    /** 7 entries ordered according to [weekStartsMonday] */
    val weekdayCompletions: List<Int> = List(7) { 0 },
    /** Trailing 90-day streak values ending at anchorEnd */
    val streakEvolution: List<StreakEvolutionPoint> = emptyList(),
    val averageStreak: Int = 0,
    /**
     * 4 time-of-day buckets for completed/logged focus sessions in the selected year:
     * [0]=Morning (05:00-11:59), [1]=Afternoon (12:00-16:59),
     * [2]=Evening (17:00-20:59), [3]=Night (21:00-04:59)
     */
    val completionTimeBuckets: List<Int> = List(4) { 0 },
    val totalTimedEvents: Int = 0
)

data class FocusStatsMetrics(
    val totalSeconds: Int = 0,
    val todaySeconds: Int = 0,
    val sessionCount: Int = 0,
    val averageSeconds: Int = 0,
    val weekSeconds: Int = 0,
    val monthSeconds: Int = 0,
    val focusStreakDays: Int = 0,
    val dailySecondsByIso: Map<String, Int> = emptyMap()
)

data class FocusChartBar(
    val label: String,
    val seconds: Int,
    val isCurrentBucket: Boolean = false
)

data class FocusPeriodChartData(
    val periodStart: IsleDate,
    val periodEnd: IsleDate,
    val bars: List<FocusChartBar>,
    val totalSeconds: Int,
    val sessionCount: Int,
    val previousPeriodTotalSeconds: Int,
    /** Percent delta vs previous period, e.g., -100, +25, 0; null if both periods are 0. */
    val deltaPercentVsPrevious: Int?
)

/**
 * Pure Kotlin analytics engine powering Express Statistics (Overview & Activity),
 * Focus stats, and Session history. Deterministic and fully unit-testable offline.
 */
object ExpressStatsCalculator {

    /**
     * Computes consistency percentage for the selected [year] & [windowDays] (7 / 30 / 90 / 365)
     * along with the percentage-point difference vs the immediately preceding window of equal span.
     */
    fun computeConsistencyComparison(
        records: List<DailyUsageEntity>,
        year: Int,
        today: IsleDate,
        windowDays: Int
    ): ConsistencyComparison {
        val anchorEnd = if (year == today.year) today else IsleDate(year, 12, 31)
        val yearStart = IsleDate(year, 1, 1)
        val rawStart = if (windowDays >= 365) yearStart else anchorEnd.minusDays(windowDays - 1)
        val start = if (rawStart < yearStart) yearStart else rawStart

        val currentPercent = windowConsistency(records, start, anchorEnd, today)

        val spanDays = IsleDate.daysBetween(start, anchorEnd).coerceAtLeast(0)
        val prevEnd = start.minusDays(1)
        val prevStart = prevEnd.minusDays(spanDays)

        val prevTracked = records.filter { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@filter false
            d in prevStart..prevEnd && !rec.isVacation && StreakCalculator.isCompletedRecord(rec, today)
        }
        val hasPrev = prevTracked.isNotEmpty()
        val prevPercent = if (!hasPrev) {
            0
        } else {
            val under = prevTracked.count { it.isUnderGoal }
            ((under.toFloat() / prevTracked.size.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        }

        return ConsistencyComparison(
            currentPercent = currentPercent,
            previousPercent = prevPercent,
            deltaPercent = currentPercent - prevPercent,
            hasPreviousData = hasPrev
        )
    }

    private fun windowConsistency(
        records: List<DailyUsageEntity>,
        start: IsleDate,
        end: IsleDate,
        today: IsleDate
    ): Int {
        val inWindow = records.filter { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@filter false
            d in start..end && !rec.isVacation && StreakCalculator.isCompletedRecord(rec, today)
        }
        if (inWindow.isEmpty()) return 0
        val under = inWindow.count { it.isUnderGoal }
        return ((under.toFloat() / inWindow.size.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    /**
     * A "perfect day" in Build is a non-vacation day strictly under the daily limit
     * where screen time stayed at or under 75% of the daily limit (calm surplus energy).
     */
    fun isPerfectDay(record: DailyUsageEntity): Boolean {
        if (record.isVacation || !record.isUnderGoal) return false
        val goal = record.goalMinutes.coerceAtLeast(1)
        return record.screenTimeMinutes * 100 <= goal * 75
    }

    fun computeOverviewMetrics(
        records: List<DailyUsageEntity>,
        selectedYear: Int,
        today: IsleDate,
        weekStartsMonday: Boolean,
        last12MonthsMode: Boolean,
        vacationActiveToday: Boolean
    ): ExpressOverviewMetrics {
        val weekOffset = if (weekStartsMonday) today.dayOfWeekMon1() - 1 else today.dayOfWeekMon1() % 7
        val weekStart = today.minusDays(weekOffset)
        val thisWeek = StreakCalculator.daysUnderGoalInRange(records, weekStart, today, today = today)
        val thisMonth = StreakCalculator.daysUnderGoalInRange(records, today.firstOfMonth(), today, today = today)
        val thisYear = if (last12MonthsMode && selectedYear == today.year) {
            StreakCalculator.daysUnderGoalInRange(records, today.minusDays(364), today, today = today)
        } else {
            StreakCalculator.daysUnderGoalInRange(
                records,
                IsleDate(selectedYear, 1, 1),
                IsleDate(selectedYear, 12, 31),
                today = today
            )
        }
        val allTime = records.count {
            !it.isVacation && it.isUnderGoal && StreakCalculator.isCompletedRecord(it, today)
        }

        val streakSummary = StreakCalculator.calculate(
            records = records,
            today = today,
            vacationActiveToday = vacationActiveToday
        )
        val perfectDayStreak = computePerfectDayStreak(records, today)

        val yearRecords = records.filter { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@filter false
            d.year == selectedYear && !rec.isVacation && StreakCalculator.isCompletedRecord(rec, today)
        }
        val completionsInYear = yearRecords.count { it.isUnderGoal }
        val activeDays = yearRecords.size
        val perfectDays = yearRecords.count { isPerfectDay(it) }
        val completionRate = if (activeDays == 0) {
            0
        } else {
            ((completionsInYear.toFloat() / activeDays.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        }

        // Per-week average across tracked span in selected year (minimum 1 week when any data exists)
        val yearDates = yearRecords.mapNotNull { IsleDate.parse(it.dateIso) }
        val perWeek = if (yearDates.isEmpty() || completionsInYear == 0) {
            0f
        } else {
            val minDate = yearDates.min()
            val maxDate = yearDates.max()
            val spanDays = (IsleDate.daysBetween(minDate, maxDate) + 1).coerceAtLeast(1)
            val weeks = (spanDays / 7f).coerceAtLeast(1f)
            ((completionsInYear / weeks) * 10f).roundToInt() / 10f
        }

        // Best month in selected year (highest under-goal completions; tie breaks by later month)
        val byMonth = IntArray(12)
        yearRecords.forEach { rec ->
            if (rec.isUnderGoal) {
                val d = IsleDate.parse(rec.dateIso) ?: return@forEach
                if (d.month in 1..12) byMonth[d.month - 1] += 1
            }
        }
        var bestMonthIdx = -1
        var bestMonthCount = 0
        for (i in 0 until 12) {
            if (byMonth[i] >= bestMonthCount && byMonth[i] > 0) {
                bestMonthCount = byMonth[i]
                bestMonthIdx = i
            }
        }

        return ExpressOverviewMetrics(
            thisWeek = thisWeek,
            thisMonth = thisMonth,
            thisYear = thisYear,
            allTime = allTime,
            currentStreak = streakSummary.currentStreak,
            bestStreak = streakSummary.bestStreak,
            perfectDayStreak = perfectDayStreak,
            completions = completionsInYear,
            perWeek = perWeek,
            perfectDays = perfectDays,
            activeDays = activeDays,
            completionRate = completionRate,
            bestMonthNumber = if (bestMonthIdx >= 0) bestMonthIdx + 1 else null
        )
    }

    private fun computePerfectDayStreak(
        records: List<DailyUsageEntity>,
        today: IsleDate
    ): Int {
        if (records.isEmpty()) return 0
        val byDate = records.associateBy { it.dateIso }
        var streak = 0
        var cursor = today
        val todayRec = byDate[today.toIso()]
        if (todayRec != null && StreakCalculator.isCompletedRecord(todayRec, today)) {
            when {
                todayRec.isVacation -> cursor = today.minusDays(1)
                isPerfectDay(todayRec) -> {
                    streak += 1
                    cursor = today.minusDays(1)
                }
                else -> return 0
            }
        } else {
            cursor = today.minusDays(1)
        }
        var steps = 0
        while (steps < 730) {
            val rec = byDate[cursor.toIso()] ?: break
            if (!StreakCalculator.isCompletedRecord(rec, today)) break
            when {
                rec.isVacation -> cursor = cursor.minusDays(1)
                isPerfectDay(rec) -> {
                    streak += 1
                    cursor = cursor.minusDays(1)
                }
                else -> break
            }
            steps++
        }
        return streak
    }

    fun computeActivityMetrics(
        records: List<DailyUsageEntity>,
        focusSessions: List<FocusSessionEntity>,
        selectedYear: Int,
        today: IsleDate,
        weekStartsMonday: Boolean
    ): ExpressActivityMetrics {
        val monthly = IntArray(12)
        val weekday = IntArray(7)

        records.forEach { rec ->
            if (rec.isVacation || !rec.isUnderGoal) return@forEach
            if (!StreakCalculator.isCompletedRecord(rec, today)) return@forEach
            val d = IsleDate.parse(rec.dateIso) ?: return@forEach
            if (d.year != selectedYear) return@forEach
            if (d.month in 1..12) {
                monthly[d.month - 1] += 1
            }
            val mon1 = d.dayOfWeekMon1() // Mon=1..Sun=7
            val bucket = if (weekStartsMonday) mon1 - 1 else mon1 % 7
            weekday[bucket] += 1
        }

        // Trailing 90-day streak evolution up to anchorEnd
        val anchorEnd = if (selectedYear == today.year) today else IsleDate(selectedYear, 12, 31)
        val start90 = anchorEnd.minusDays(89)
        val byDate = records.associateBy { it.dateIso }

        // Pre-seed running streak before start90 by scanning backwards up to 365 days
        var running = 0
        var probe = start90.minusDays(1)
        var backSteps = 0
        while (backSteps < 365) {
            val rec = byDate[probe.toIso()] ?: break
            if (!StreakCalculator.isCompletedRecord(rec, today)) break
            when {
                rec.isVacation -> probe = probe.minusDays(1)
                rec.isUnderGoal -> {
                    running += 1
                    probe = probe.minusDays(1)
                }
                else -> break
            }
            backSteps++
        }

        val points = ArrayList<StreakEvolutionPoint>(90)
        var sumStreak = 0
        for (i in 0 until 90) {
            val date = start90.plusDays(i)
            val rec = byDate[date.toIso()]
            running = when {
                date == today && (rec == null || !StreakCalculator.isCompletedRecord(rec, today)) -> running
                rec == null -> 0
                rec.isVacation -> running
                rec.isUnderGoal && StreakCalculator.isCompletedRecord(rec, today) -> running + 1
                else -> 0
            }
            points.add(StreakEvolutionPoint(date = date, streak = running))
            sumStreak += running
        }
        val avgStreak = if (points.isEmpty()) 0 else (sumStreak.toFloat() / points.size.toFloat()).roundToInt()

        // Completion time buckets from logged focus sessions in selectedYear
        val timeBuckets = IntArray(4)
        val cal = Calendar.getInstance()
        var timedEvents = 0
        focusSessions.forEach { session ->
            val d = IsleDate.parse(session.dateIso) ?: return@forEach
            if (d.year != selectedYear) return@forEach
            cal.timeInMillis = session.endedAtMs
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val idx = when (hour) {
                in 5..11 -> 0   // Morning
                in 12..16 -> 1  // Afternoon
                in 17..20 -> 2  // Evening
                else -> 3       // Night
            }
            timeBuckets[idx] += 1
            timedEvents += 1
        }

        return ExpressActivityMetrics(
            monthlyCompletions = monthly.toList(),
            weekdayCompletions = weekday.toList(),
            streakEvolution = points,
            averageStreak = avgStreak,
            completionTimeBuckets = timeBuckets.toList(),
            totalTimedEvents = timedEvents
        )
    }

    fun computeFocusStats(
        sessions: List<FocusSessionEntity>,
        today: IsleDate,
        weekStartsMonday: Boolean
    ): FocusStatsMetrics {
        if (sessions.isEmpty()) return FocusStatsMetrics()

        val totalSeconds = sessions.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val sessionCount = sessions.size
        val averageSeconds = if (sessionCount == 0) 0 else totalSeconds / sessionCount

        val todayIso = today.toIso()
        val weekOffset = if (weekStartsMonday) today.dayOfWeekMon1() - 1 else today.dayOfWeekMon1() % 7
        val weekStart = today.minusDays(weekOffset)
        val monthStart = today.firstOfMonth()

        var todaySeconds = 0
        var weekSeconds = 0
        var monthSeconds = 0
        val dailyMap = LinkedHashMap<String, Int>()

        sessions.forEach { s ->
            val secs = s.durationSeconds.coerceAtLeast(0)
            dailyMap[s.dateIso] = (dailyMap[s.dateIso] ?: 0) + secs
            if (s.dateIso == todayIso) {
                todaySeconds += secs
            }
            val d = IsleDate.parse(s.dateIso) ?: return@forEach
            if (d in weekStart..today) {
                weekSeconds += secs
            }
            if (d in monthStart..today) {
                monthSeconds += secs
            }
        }

        // Focus streak: consecutive days ending today (or yesterday if no session today yet) with >= 1 session
        var focusStreak = 0
        var cursor = if ((dailyMap[todayIso] ?: 0) > 0) today else today.minusDays(1)
        var steps = 0
        while (steps < 730) {
            if ((dailyMap[cursor.toIso()] ?: 0) > 0) {
                focusStreak += 1
                cursor = cursor.minusDays(1)
            } else {
                break
            }
            steps++
        }

        return FocusStatsMetrics(
            totalSeconds = totalSeconds,
            todaySeconds = todaySeconds,
            sessionCount = sessionCount,
            averageSeconds = averageSeconds,
            weekSeconds = weekSeconds,
            monthSeconds = monthSeconds,
            focusStreakDays = focusStreak,
            dailySecondsByIso = dailyMap
        )
    }

    /**
     * Builds bar-chart data and previous-period delta for the Focus stats interactive chart.
     * [periodOffset] <= 0 (0 = current week/month/year, -1 = previous, etc.).
     */
    fun computeFocusPeriodChart(
        sessions: List<FocusSessionEntity>,
        range: FocusChartRange,
        periodOffset: Int,
        today: IsleDate,
        weekStartsMonday: Boolean,
        locale: Locale = Locale.getDefault()
    ): FocusPeriodChartData {
        val safeOffset = periodOffset.coerceAtMost(0)
        val byDate = LinkedHashMap<String, MutableList<FocusSessionEntity>>()
        sessions.forEach { s ->
            byDate.getOrPut(s.dateIso) { mutableListOf() }.add(s)
        }

        return when (range) {
            FocusChartRange.WEEK -> {
                val weekOffset = if (weekStartsMonday) today.dayOfWeekMon1() - 1 else today.dayOfWeekMon1() % 7
                val thisWeekStart = today.minusDays(weekOffset)
                val periodStart = thisWeekStart.plusDays(safeOffset * 7)
                val periodEnd = periodStart.plusDays(6)
                val prevStart = periodStart.minusDays(7)
                val prevEnd = periodStart.minusDays(1)

                val dayLetters = if (weekStartsMonday) {
                    listOf("M", "T", "W", "T", "F", "S", "S")
                } else {
                    listOf("S", "M", "T", "W", "T", "F", "S")
                }

                var totalSec = 0
                var count = 0
                val bars = (0 until 7).map { i ->
                    val d = periodStart.plusDays(i)
                    val list = byDate[d.toIso()].orEmpty()
                    val secs = list.sumOf { it.durationSeconds.coerceAtLeast(0) }
                    totalSec += secs
                    count += list.size
                    FocusChartBar(
                        label = dayLetters[i],
                        seconds = secs,
                        isCurrentBucket = d == today
                    )
                }

                val prevTotal = sumSecondsInRange(sessions, prevStart, prevEnd)
                FocusPeriodChartData(
                    periodStart = periodStart,
                    periodEnd = periodEnd,
                    bars = bars,
                    totalSeconds = totalSec,
                    sessionCount = count,
                    previousPeriodTotalSeconds = prevTotal,
                    deltaPercentVsPrevious = computeDeltaPercent(totalSec, prevTotal)
                )
            }

            FocusChartRange.MONTH -> {
                val periodStart = today.firstOfMonth().plusMonths(safeOffset)
                val daysInMonth = periodStart.daysInMonth()
                val periodEnd = periodStart.copy(day = daysInMonth)
                val prevStart = periodStart.plusMonths(-1)
                val prevEnd = prevStart.copy(day = prevStart.daysInMonth())

                // 5 crisp weekly buckets across the month (1-7, 8-14, 15-21, 22-28, 29+) or 4 when 28 days
                val bucketRanges = buildList {
                    add(1..7)
                    add(8..14)
                    add(15..21)
                    add(22..minOf(28, daysInMonth))
                    if (daysInMonth > 28) add(29..daysInMonth)
                }

                var totalSec = 0
                var count = 0
                val bars = bucketRanges.mapIndexed { idx, dayRange ->
                    var bucketSec = 0
                    var containsToday = false
                    for (dayNum in dayRange) {
                        val d = periodStart.copy(day = dayNum)
                        if (d == today) containsToday = true
                        val list = byDate[d.toIso()].orEmpty()
                        bucketSec += list.sumOf { it.durationSeconds.coerceAtLeast(0) }
                        count += list.size
                    }
                    totalSec += bucketSec
                    FocusChartBar(
                        label = "W${idx + 1}",
                        seconds = bucketSec,
                        isCurrentBucket = containsToday
                    )
                }

                val prevTotal = sumSecondsInRange(sessions, prevStart, prevEnd)
                FocusPeriodChartData(
                    periodStart = periodStart,
                    periodEnd = periodEnd,
                    bars = bars,
                    totalSeconds = totalSec,
                    sessionCount = count,
                    previousPeriodTotalSeconds = prevTotal,
                    deltaPercentVsPrevious = computeDeltaPercent(totalSec, prevTotal)
                )
            }

            FocusChartRange.YEAR -> {
                val targetYear = today.year + safeOffset
                val periodStart = IsleDate(targetYear, 1, 1)
                val periodEnd = IsleDate(targetYear, 12, 31)
                val prevStart = IsleDate(targetYear - 1, 1, 1)
                val prevEnd = IsleDate(targetYear - 1, 12, 31)

                val monthFmt = SimpleDateFormat("MMM", locale)
                val monthTotals = IntArray(12)
                var totalSec = 0
                var count = 0

                sessions.forEach { s ->
                    val d = IsleDate.parse(s.dateIso) ?: return@forEach
                    if (d.year == targetYear && d.month in 1..12) {
                        val secs = s.durationSeconds.coerceAtLeast(0)
                        monthTotals[d.month - 1] += secs
                        totalSec += secs
                        count += 1
                    }
                }

                val bars = (1..12).map { m ->
                    val label = monthFmt.format(IsleDate(targetYear, m, 1).toCalendar().time)
                        .take(1)
                        .uppercase(locale)
                    FocusChartBar(
                        label = label,
                        seconds = monthTotals[m - 1],
                        isCurrentBucket = targetYear == today.year && m == today.month
                    )
                }

                val prevTotal = sumSecondsInRange(sessions, prevStart, prevEnd)
                FocusPeriodChartData(
                    periodStart = periodStart,
                    periodEnd = periodEnd,
                    bars = bars,
                    totalSeconds = totalSec,
                    sessionCount = count,
                    previousPeriodTotalSeconds = prevTotal,
                    deltaPercentVsPrevious = computeDeltaPercent(totalSec, prevTotal)
                )
            }
        }
    }

    private fun sumSecondsInRange(
        sessions: List<FocusSessionEntity>,
        start: IsleDate,
        end: IsleDate
    ): Int {
        var total = 0
        sessions.forEach { s ->
            val d = IsleDate.parse(s.dateIso) ?: return@forEach
            if (d in start..end) {
                total += s.durationSeconds.coerceAtLeast(0)
            }
        }
        return total
    }

    private fun computeDeltaPercent(current: Int, previous: Int): Int? {
        if (current == 0 && previous == 0) return null
        if (previous == 0) return 100
        return (((current - previous).toFloat() / previous.toFloat()) * 100f).roundToInt()
    }

    /**
     * Compact focus-duration formatter matching the reference screenshots:
     * 0 -> "0s", 45 -> "45s", 1380 -> "23m", 26580 -> "7h 23m", 3600 -> "1h".
     */
    fun formatFocusSeconds(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        if (safe < 60) return "${safe}s"
        val totalMinutes = safe / 60
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours == 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }

    fun formatShortMonthName(monthNumber: Int, locale: Locale = Locale.getDefault()): String {
        val clamped = monthNumber.coerceIn(1, 12)
        val fmt = SimpleDateFormat("MMM", locale)
        val raw = fmt.format(IsleDate(2026, clamped, 1).toCalendar().time)
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    fun formatFullMonthName(monthNumber: Int, locale: Locale = Locale.getDefault()): String {
        val clamped = monthNumber.coerceIn(1, 12)
        val fmt = SimpleDateFormat("MMMM", locale)
        val raw = fmt.format(IsleDate(2026, clamped, 1).toCalendar().time)
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    data class BreakdownSlice(
        val label: String,
        val totalMinutes: Int,
        val percent: Int
    )

    /**
     * Aggregates real per-app usage minutes across [records] in [selectedYear] (with fallback
     * to live [todayApps] when viewing the current year and today's summary hasn't been written yet).
     */
    fun computeTopAppsBreakdown(
        records: List<DailyUsageEntity>,
        todayApps: List<com.example.data.local.AppUsageSlice>,
        selectedYear: Int,
        today: IsleDate,
        maxSlices: Int = 5
    ): List<BreakdownSlice> {
        val totals = LinkedHashMap<String, Int>()
        var todayIncluded = false
        val todayIso = today.toIso()

        records.forEach { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@forEach
            if (d.year != selectedYear) return@forEach
            val decoded = com.example.data.local.TopAppsCodec.decode(rec.topAppsSummary)
            if (rec.dateIso == todayIso && decoded.isNotEmpty()) {
                todayIncluded = true
            }
            decoded.forEach { (appName, mins) ->
                if (appName.isNotBlank() && mins > 0) {
                    totals[appName] = (totals[appName] ?: 0) + mins
                }
            }
        }

        if (selectedYear == today.year && !todayIncluded) {
            todayApps
                .filter { !it.isExcluded && it.minutes > 0 }
                .forEach { slice ->
                    val name = slice.appLabel.trim()
                    if (name.isNotBlank()) {
                        totals[name] = (totals[name] ?: 0) + slice.minutes
                    }
                }
        }

        if (totals.isEmpty()) return emptyList()

        val topEntries = totals.entries
            .sortedByDescending { it.value }
            .take(maxSlices)
        val sumTop = topEntries.sumOf { it.value }.coerceAtLeast(1)

        return topEntries.map { (name, mins) ->
            BreakdownSlice(
                label = name,
                totalMinutes = mins,
                percent = ((mins.toFloat() / sumTop.toFloat()) * 100f).roundToInt().coerceIn(1, 100)
            )
        }
    }
}
