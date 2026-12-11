package com.example.domain

import com.example.data.local.DailyUsageEntity
import kotlin.math.max
import kotlin.math.roundToInt

data class StreakSummary(
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalCalmDays: Int = 0,
    val averageLast7DaysMinutes: Int = 0,
    val consistencyLast7Days: Int = 0
)

/**
 * Pure domain streak & consistency calculator.
 * - Screen time is only completed once a day finishes/finalizes (past days or explicitly finalized records).
 *   An unfinished in-progress `today` does NOT count toward streaks, completions, or consistency until finalized.
 * - Completed days under goal extend the streak.
 * - Vacation days pause the calendar without breaking (or artificially inflating) the streak.
 */
object StreakCalculator {

    /**
     * Returns true when [record] represents a completed day relative to [today]:
     * any past day (`date < today`) or `today` only once explicitly finalized (`isFinalized == true`).
     */
    fun isCompletedRecord(record: DailyUsageEntity, today: IsleDate): Boolean {
        val date = IsleDate.parse(record.dateIso) ?: return false
        if (date > today) return false
        return record.isFinalized || date < today
    }

    fun calculate(
        records: List<DailyUsageEntity>,
        today: IsleDate = IsleDate.today(),
        vacationActiveToday: Boolean = false
    ): StreakSummary {
        if (records.isEmpty()) return StreakSummary()

        val byDate = records.associateBy { it.dateIso }
        val sortedAsc = records.sortedBy { it.dateIso }

        var best = 0
        var running = 0
        var prevDate: IsleDate? = null

        for (rec in sortedAsc) {
            if (!isCompletedRecord(rec, today)) continue
            val date = IsleDate.parse(rec.dateIso) ?: continue
            if (prevDate != null) {
                val gap = IsleDate.daysBetween(prevDate, date)
                if (gap > 1) {
                    running = 0
                }
            }
            when {
                rec.isVacation -> Unit
                rec.isUnderGoal -> {
                    running += 1
                    best = max(best, running)
                }
                else -> {
                    running = 0
                }
            }
            prevDate = date
        }

        var current = 0
        var cursor = today
        val todayRec = byDate[today.toIso()]

        if (todayRec != null && isCompletedRecord(todayRec, today)) {
            when {
                todayRec.isVacation || vacationActiveToday -> {
                    cursor = today.minusDays(1)
                }
                todayRec.isUnderGoal -> {
                    current += 1
                    cursor = today.minusDays(1)
                }
                else -> {
                    return StreakSummary(
                        currentStreak = 0,
                        bestStreak = best,
                        totalCalmDays = records.count {
                            !it.isVacation && it.isUnderGoal && isCompletedRecord(it, today)
                        },
                        averageLast7DaysMinutes = computeAverage7d(byDate, today),
                        consistencyLast7Days = consistencyPercent(records, today, windowDays = 7, today = today)
                    )
                }
            }
        } else {
            // Today is still in progress: streak reflects completed days through yesterday.
            cursor = today.minusDays(1)
        }

        var steps = 0
        while (steps < 730) {
            val rec = byDate[cursor.toIso()] ?: break
            if (!isCompletedRecord(rec, today)) break
            when {
                rec.isVacation -> cursor = cursor.minusDays(1)
                rec.isUnderGoal -> {
                    current += 1
                    cursor = cursor.minusDays(1)
                }
                else -> break
            }
            steps++
        }

        best = max(best, current)
        val calmDays = records.count {
            !it.isVacation && it.isUnderGoal && isCompletedRecord(it, today)
        }
        return StreakSummary(
            currentStreak = current,
            bestStreak = best,
            totalCalmDays = calmDays,
            averageLast7DaysMinutes = computeAverage7d(byDate, today),
            consistencyLast7Days = consistencyPercent(records, today, windowDays = 7, today = today)
        )
    }

    /**
     * Consistency percentage across the last [windowDays] ending at [endDate].
     * Vacation days and unfinished in-progress [today] are excluded from both numerator and denominator.
     */
    fun consistencyPercent(
        records: List<DailyUsageEntity>,
        endDate: IsleDate = IsleDate.today(),
        windowDays: Int = 7,
        today: IsleDate = endDate
    ): Int {
        if (records.isEmpty() || windowDays <= 0) return 0
        val startDate = endDate.minusDays(windowDays - 1)
        val inWindow = records.filter { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@filter false
            d in startDate..endDate && !rec.isVacation && isCompletedRecord(rec, today)
        }
        if (inWindow.isEmpty()) return 0
        val underCount = inWindow.count { it.isUnderGoal }
        return ((underCount.toFloat() / inWindow.size.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    /**
     * Consistency percentage restricted to a specific calendar [year] and trailing [windowDays]
     * (or full year when [windowDays] == 365), counting only completed days.
     */
    fun consistencyPercentForYear(
        records: List<DailyUsageEntity>,
        year: Int,
        today: IsleDate = IsleDate.today(),
        windowDays: Int = 7
    ): Int {
        val anchorEnd = if (year == today.year) today else IsleDate(year, 12, 31)
        val yearStart = IsleDate(year, 1, 1)
        val rawStart = if (windowDays >= 365) yearStart else anchorEnd.minusDays(windowDays - 1)
        val start = if (rawStart < yearStart) yearStart else rawStart
        val inWindow = records.filter { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@filter false
            d in start..anchorEnd && !rec.isVacation && isCompletedRecord(rec, today)
        }
        if (inWindow.isEmpty()) return 0
        val underCount = inWindow.count { it.isUnderGoal }
        return ((underCount.toFloat() / inWindow.size.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun daysUnderGoalInRange(
        records: List<DailyUsageEntity>,
        start: IsleDate,
        end: IsleDate,
        today: IsleDate = IsleDate.today()
    ): Int {
        return records.count { rec ->
            val d = IsleDate.parse(rec.dateIso) ?: return@count false
            d in start..end && !rec.isVacation && rec.isUnderGoal && isCompletedRecord(rec, today)
        }
    }

    private fun computeAverage7d(
        byDate: Map<String, DailyUsageEntity>,
        today: IsleDate
    ): Int {
        var sum = 0
        var count = 0
        for (i in 0 until 7) {
            val rec = byDate[today.minusDays(i).toIso()] ?: continue
            if (!rec.isVacation) {
                sum += rec.screenTimeMinutes
                count++
            }
        }
        return if (count == 0) 0 else sum / count
    }
}
