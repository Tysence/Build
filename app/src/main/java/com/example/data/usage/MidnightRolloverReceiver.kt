package com.example.data.usage

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.domain.IsleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Local-only receiver triggered around midnight (and on DATE_CHANGED) to archive
 * yesterday's screen time permanently in Room and bank leftover Energy & Coins.
 */
class MidnightRolloverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = IsleRepository.getInstance(appContext)
                repo.usageTracker.invalidateCache()
                repo.checkAndFinalizeExpiredVacation()
                repo.syncTodayAndRollover()
                val prefs = repo.preferences.getSnapshot()
                MidnightScheduler.scheduleNextRollover(
                    context = appContext,
                    dayStartHour = prefs.dayStartHour,
                    vacationLockedUntilWallMs = prefs.vacationLockedUntil
                )
                runCatching {
                    com.example.notifications.CustomNotificationScheduler.rescheduleAll(appContext)
                }
                com.example.widget.BuildWidgetUpdater.refreshAllWidgets(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

object MidnightScheduler {
    const val ACTION_MIDNIGHT_ROLLOVER = "com.aistudio.isle.ACTION_MIDNIGHT_ROLLOVER"
    private const val REQUEST_CODE = 9042

    fun scheduleNextMidnight(context: Context) {
        scheduleNextRollover(context, dayStartHour = 0, vacationLockedUntilWallMs = 0L)
    }

    fun scheduleNextRollover(
        context: Context,
        dayStartHour: Int,
        vacationLockedUntilWallMs: Long = 0L
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, MidnightRolloverReceiver::class.java).apply {
            action = ACTION_MIDNIGHT_ROLLOVER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nowMs = System.currentTimeMillis()
        val nextDayStartMs = com.example.domain.VacationPolicy.computeNextDayStartMillis(
            nowWallMs = nowMs,
            dayStartHour = dayStartHour
        ) + 15_000L
        val triggerAtMs = if (vacationLockedUntilWallMs > nowMs && vacationLockedUntilWallMs < nextDayStartMs) {
            vacationLockedUntilWallMs + 1_000L
        } else {
            nextDayStartMs
        }

        // Inexact wakeup requires no special exact-alarm permission and respects battery health.
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC,
                triggerAtMs,
                pendingIntent
            )
        }
    }
}
