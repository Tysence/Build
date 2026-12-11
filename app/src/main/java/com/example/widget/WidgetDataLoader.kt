package com.example.widget

import android.content.Context
import com.example.data.local.DailyUsageEntity
import com.example.data.local.FocusSessionEntity
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePrefsState
import com.example.domain.ExpressStatsCalculator
import com.example.domain.IsleDate
import com.example.domain.IsleRepository
import com.example.domain.StreakCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 100% offline data loader shared by all Glance widgets and in-app live widget previews.
 * Reuses Build's shared IsleRepository (Room + LiveUsageEngine + UsageTracker) and pure domain calculators.
 */
object WidgetDataLoader {

    suspend fun loadSnapshot(
        context: Context,
        activityFilter: ActivityFilterMode = ActivityFilterMode.DAILY_LIMIT,
        focusSessionFilter: String = "",
        activityWeeks: Int = 18
    ): WidgetSnapshotData = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val repository = IsleRepository.getInstance(appCtx)
        val prefs = repository.preferences.getSnapshot()
        val dao = IsleDatabase.getInstance(appCtx).isleDao()

        val history = dao.getDailyUsageSnapshot()
        val focusSessions = dao.getFocusSessionsSnapshot()
        val authoritativeToday = repository.readAuthoritativeTodayForWidget()

        buildSnapshotFromData(
            prefs = prefs,
            history = history,
            focusSessions = focusSessions,
            today = authoritativeToday.today,
            todayScreenTimeMinutes = authoritativeToday.todayMinutes,
            topAppLabel = authoritativeToday.topAppLabel,
            topAppMinutes = authoritativeToday.topAppMinutes,
            hasUsagePermission = authoritativeToday.hasUsagePermission,
            activityFilter = activityFilter,
            focusSessionFilter = focusSessionFilter,
            activityWeeks = activityWeeks
        )
    }

    /**
     * Pure computation entry point also used directly by Compose live previews (zero extra IO)
     * and JVM unit tests.
     */
    fun buildSnapshotFromData(
        prefs: IslePrefsState,
        history: List<DailyUsageEntity>,
        focusSessions: List<FocusSessionEntity>,
        today: IsleDate,
        todayScreenTimeMinutes: Int,
        topAppLabel: String = "",
        topAppMinutes: Int = 0,
        hasUsagePermission: Boolean = true,
        activityFilter: ActivityFilterMode = ActivityFilterMode.DAILY_LIMIT,
        focusSessionFilter: String = "",
        activityWeeks: Int = 18,
        locale: Locale = Locale.getDefault()
    ): WidgetSnapshotData {
        val todayIso = today.toIso()
        val dailyLimit = prefs.dailyGoalMinutes.coerceAtLeast(1)
        val energy = ((1f - (todayScreenTimeMinutes.toFloat() / dailyLimit.toFloat())) * 100f)
            .roundToInt()
            .coerceIn(0, 100)

        val streakSummary = StreakCalculator.calculate(
            records = history,
            today = today,
            vacationActiveToday = prefs.vacationMode
        )

        val recentNames = focusSessions
            .map { it.sessionName.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)

        val filteredSessions = if (focusSessionFilter.isBlank()) {
            focusSessions
        } else {
            focusSessions.filter { it.sessionName.equals(focusSessionFilter, ignoreCase = true) }
        }

        val focusStats = ExpressStatsCalculator.computeFocusStats(
            sessions = filteredSessions,
            today = today,
            weekStartsMonday = prefs.weekStartsMonday
        )

        val latestFocusName = focusSessionFilter.ifBlank {
            filteredSessions.firstOrNull()?.sessionName?.trim().orEmpty()
        }

        // Last 7 days ending today for the 7 vertical rounded bars (matching screenshot: T F S S M T W)
        val dayLetterFmt = SimpleDateFormat("EEEEE", locale)
        val focusBars = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset)
            val iso = date.toIso()
            val letter = dayLetterFmt.format(date.toCalendar().time)
                .take(1)
                .uppercase(locale)
            FocusWidgetDayBar(
                dateIso = iso,
                dayLetter = letter,
                seconds = focusStats.dailySecondsByIso[iso] ?: 0,
                isToday = offset == 0
            )
        }

        // Build GitHub-style contribution matrix (7 rows x activityWeeks columns)
        val cells = buildActivityGridCells(
            history = history,
            focusSessions = focusSessions,
            today = today,
            todayScreenTimeMinutes = todayScreenTimeMinutes,
            dailyLimitMinutes = dailyLimit,
            weekStartsMonday = prefs.weekStartsMonday,
            filter = activityFilter,
            weeksCount = activityWeeks,
            locale = locale
        )
        val completedCount = cells.count { !it.isFuture && it.level >= 2 }

        return WidgetSnapshotData(
            todayIso = todayIso,
            todayScreenTimeMinutes = todayScreenTimeMinutes,
            dailyLimitMinutes = dailyLimit,
            isVacationToday = prefs.vacationMode,
            energyRemaining = energy,
            currentStreakDays = streakSummary.currentStreak,
            topAppLabel = topAppLabel,
            topAppMinutes = topAppMinutes,
            hasUsagePermission = hasUsagePermission,
            focusTodaySeconds = focusStats.todaySeconds,
            focusWeekSeconds = focusStats.weekSeconds,
            focusMonthSeconds = focusStats.monthSeconds,
            focusStreakDays = focusStats.focusStreakDays,
            latestFocusSessionName = latestFocusName,
            recentFocusSessionNames = recentNames,
            focusLast7Days = focusBars,
            activityCells = cells,
            activityCompletedCount = completedCount
        )
    }

    fun buildActivityGridCells(
        history: List<DailyUsageEntity>,
        focusSessions: List<FocusSessionEntity>,
        today: IsleDate,
        todayScreenTimeMinutes: Int,
        dailyLimitMinutes: Int,
        weekStartsMonday: Boolean,
        filter: ActivityFilterMode,
        weeksCount: Int = 18,
        locale: Locale = Locale.getDefault()
    ): List<ActivityDayCell> {
        val safeWeeks = weeksCount.coerceIn(8, 24)
        val byDate = history.associateBy { it.dateIso }
        val focusByDate = HashMap<String, Int>()
        focusSessions.forEach { s ->
            focusByDate[s.dateIso] = (focusByDate[s.dateIso] ?: 0) + s.durationSeconds.coerceAtLeast(0)
        }

        val todayRow = if (weekStartsMonday) today.dayOfWeekMon1() - 1 else today.dayOfWeekMon1() % 7
        val currentWeekStart = today.minusDays(todayRow)
        val gridStart = currentWeekStart.minusDays((safeWeeks - 1) * 7)

        val monthFmt = SimpleDateFormat("MMM", locale)
        val result = ArrayList<ActivityDayCell>(safeWeeks * 7)
        var lastLabeledMonth = -1

        for (col in 0 until safeWeeks) {
            val colStart = gridStart.plusDays(col * 7)
            // Find if a new month starts in this column (or label the first visible month nicely)
            var monthLabelForCol: String? = null
            for (r in 0 until 7) {
                val d = colStart.plusDays(r)
                if (d.day == 1 || (col == 1 && r == 0 && lastLabeledMonth == -1)) {
                    if (d.month != lastLabeledMonth) {
                        lastLabeledMonth = d.month
                        monthLabelForCol = monthFmt.format(d.toCalendar().time)
                            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                        break
                    }
                }
            }

            for (row in 0 until 7) {
                val date = colStart.plusDays(row)
                val iso = date.toIso()
                val isFuture = date > today
                val isToday = date == today

                val level = if (isFuture) {
                    0
                } else {
                    computeActivityLevel(
                        date = date,
                        today = today,
                        record = byDate[iso],
                        focusSeconds = focusByDate[iso] ?: 0,
                        todayScreenTimeMinutes = todayScreenTimeMinutes,
                        dailyLimitMinutes = dailyLimitMinutes,
                        filter = filter
                    )
                }

                result.add(
                    ActivityDayCell(
                        dateIso = iso,
                        columnIndex = col,
                        rowIndex = row,
                        level = level,
                        isToday = isToday,
                        isFuture = isFuture,
                        monthLabel = if (row == 0) monthLabelForCol else null
                    )
                )
            }
        }

        return result
    }

    private fun computeActivityLevel(
        date: IsleDate,
        today: IsleDate,
        record: DailyUsageEntity?,
        focusSeconds: Int,
        todayScreenTimeMinutes: Int,
        dailyLimitMinutes: Int,
        filter: ActivityFilterMode
    ): Int {
        val isToday = date == today
        return when (filter) {
            ActivityFilterMode.DAILY_LIMIT -> {
                if (isToday) {
                    if (record != null && record.isFinalized) {
                        when {
                            record.isVacation -> 1
                            ExpressStatsCalculator.isPerfectDay(record) -> 3
                            record.isUnderGoal -> 2
                            else -> 0
                        }
                    } else {
                        // In-progress today: show crisp outline (level 0 if over, or subtle level 1 if tracking under goal)
                        if (todayScreenTimeMinutes in 1..dailyLimitMinutes) 1 else 0
                    }
                } else {
                    if (record == null || !StreakCalculator.isCompletedRecord(record, today)) {
                        0
                    } else when {
                        record.isVacation -> 1
                        ExpressStatsCalculator.isPerfectDay(record) -> 3
                        record.isUnderGoal -> 2
                        else -> 0
                    }
                }
            }

            ActivityFilterMode.PERFECT_DAYS -> {
                if (record == null || !StreakCalculator.isCompletedRecord(record, today)) 0
                else if (ExpressStatsCalculator.isPerfectDay(record)) 3 else 0
            }

            ActivityFilterMode.FOCUS_SESSIONS -> {
                when {
                    focusSeconds <= 0 -> 0
                    focusSeconds < 1800 -> 1
                    focusSeconds < 3600 -> 2
                    else -> 3
                }
            }

            ActivityFilterMode.ALL_CALM_DAYS -> {
                val limitDone = record != null &&
                    StreakCalculator.isCompletedRecord(record, today) &&
                    !record.isVacation &&
                    record.isUnderGoal
                val hasFocus = focusSeconds > 0
                when {
                    limitDone && hasFocus -> 3
                    limitDone || focusSeconds >= 1800 -> 2
                    hasFocus || (record?.isVacation == true) -> 1
                    else -> 0
                }
            }
        }
    }
}
