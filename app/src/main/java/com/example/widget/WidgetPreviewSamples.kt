package com.example.widget

import android.content.Context
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fixed sample data for native widget picker previews and Android 15+ Glance generated previews.
 * Never reads Room, DataStore, UsageStats, or user customization.
 */
internal object WidgetPreviewSamples {

    fun dailyProgressCustomization(): WidgetCustomization =
        WidgetCustomization.defaultFor(BuildWidgetType.DAILY_PROGRESS)

    fun dailyProgressSnapshot(): WidgetSnapshotData = WidgetSnapshotData(
        todayIso = "2026-12-11",
        todayScreenTimeMinutes = 134, // 2h 14m (~74% of 3h)
        dailyLimitMinutes = 180,      // 3h
        isVacationToday = false,
        energyRemaining = 26,
        currentStreakDays = 7,
        hasUsagePermission = true
    )

    fun dailyActivityCustomization(): WidgetCustomization =
        WidgetCustomization.defaultFor(BuildWidgetType.DAILY_ACTIVITY)

    fun dailyActivitySnapshot(): WidgetSnapshotData = WidgetSnapshotData(
        todayIso = "2026-12-11",
        activityCells = buildSampleActivityCells(),
        activityCompletedCount = 96
    )

    fun focusTimeCustomization(): WidgetCustomization =
        WidgetCustomization.defaultFor(BuildWidgetType.FOCUS_TIME)

    fun focusTimeSnapshot(): WidgetSnapshotData = WidgetSnapshotData(
        todayIso = "2026-12-11",
        focusTodaySeconds = (2 * 60 + 35) * 60,   // 2h 35m
        focusWeekSeconds = (12 * 60 + 40) * 60,   // 12h 40m
        focusMonthSeconds = (48 * 60 + 20) * 60,  // 48h 20m
        focusStreakDays = 7,
        latestFocusSessionName = "Focus",
        focusLast7Days = listOf(
            FocusWidgetDayBar("2026-12-05", "T", 5_400, isToday = false),
            FocusWidgetDayBar("2026-12-06", "F", 8_400, isToday = false),
            FocusWidgetDayBar("2026-12-07", "S", 4_500, isToday = false),
            FocusWidgetDayBar("2026-12-08", "S", 6_900, isToday = false),
            FocusWidgetDayBar("2026-12-09", "M", 9_900, isToday = false),
            FocusWidgetDayBar("2026-12-10", "T", 11_400, isToday = false),
            FocusWidgetDayBar("2026-12-11", "W", 9_300, isToday = true)
        )
    )

    private fun buildSampleActivityCells(): List<ActivityDayCell> {
        // 7 rows x 18 columns matching widget_preview_activity_heatmap.xml
        val grid = arrayOf(
            intArrayOf(0, 1, 2, 1, 0, 2, 3, 2, 0, 1, 2, 3, 2, 1, 0, 2, 3, 2),
            intArrayOf(1, 2, 3, 2, 1, 0, 2, 3, 2, 2, 3, 2, 0, 2, 3, 3, 2, 3),
            intArrayOf(2, 3, 2, 0, 2, 3, 3, 1, 2, 3, 1, 2, 3, 2, 2, 1, 3, 2),
            intArrayOf(0, 2, 1, 2, 3, 2, 0, 2, 3, 2, 2, 0, 3, 3, 2, 3, 2, 3),
            intArrayOf(1, 0, 2, 3, 2, 1, 2, 3, 1, 0, 3, 2, 2, 1, 3, 2, 3, 3),
            intArrayOf(2, 1, 0, 2, 1, 3, 2, 0, 2, 2, 1, 3, 1, 2, 0, 3, 2, -1),
            intArrayOf(0, 2, 1, 0, 2, 2, 1, 2, 0, 3, 2, 1, 2, 0, 2, 1, 3, -1)
        )
        val monthLabels = mapOf(0 to "Sep", 4 to "Oct", 9 to "Nov", 14 to "Dec")
        val cells = ArrayList<ActivityDayCell>(18 * 7)
        for (col in 0 until 18) {
            for (row in 0 until 7) {
                val raw = grid[row][col]
                val isFuture = raw < 0
                cells.add(
                    ActivityDayCell(
                        dateIso = "sample-$col-$row",
                        columnIndex = col,
                        rowIndex = row,
                        level = if (isFuture) 0 else raw,
                        isToday = col == 17 && row == 4,
                        isFuture = isFuture,
                        monthLabel = if (row == 0) monthLabels[col] else null
                    )
                )
            }
        }
        return cells
    }
}

/**
 * Publishes Android 15+ (API 35+) Glance-generated widget picker previews at most once per
 * process start using fixed sample data only. Silently ignored on older Android versions or
 * if the launcher/system rate-limits or rejects preview updates.
 */
object WidgetPreviewPublisher {
    private val publishedThisProcess = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun publishGeneratedPreviewsOnce(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (!publishedThisProcess.compareAndSet(false, true)) return

        val appContext = context.applicationContext
        scope.launch {
            try {
                val manager = GlanceAppWidgetManager(appContext)
                runCatching { manager.setWidgetPreviews(DailyProgressWidgetReceiver::class) }
                runCatching { manager.setWidgetPreviews(DailyActivityWidgetReceiver::class) }
                runCatching { manager.setWidgetPreviews(FocusTimeWidgetReceiver::class) }
            } catch (_: Throwable) {
                // Best-effort only: static previewLayout and previewImage remain the primary fallback.
            }
        }
    }
}
