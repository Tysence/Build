package com.example.data.usage

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.example.domain.IsleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Local-only receiver triggered around midnight (and on DATE_CHANGED / TIME_SET / TIMEZONE_CHANGED)
 * to harvest closed sessions into the event-sourced ledger, archive yesterday's screen time
 * permanently in Room, and bank leftover Energy & Coins.
 */
class MidnightRolloverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val isUnlocked = runCatching { userManager?.isUserUnlocked ?: true }.getOrDefault(true)
        if (!isUnlocked) return

        val action = intent?.action ?: MidnightScheduler.ACTION_MIDNIGHT_ROLLOVER
        UsageSyncScheduler.schedulePeriodicHarvest(appContext)
        if (action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_DATE_CHANGED
        ) {
            UsageSyncScheduler.enqueueOneTimeReconciliation(appContext, reason = action)
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = IsleRepository.getInstance(appContext)
                if (action == MidnightScheduler.ACTION_FOCUSED_MIDNIGHT_RESET) {
                    repo.resetFocusedTimersForNewDayIfDue(notifyService = true)
                    val prefs = repo.preferences.getSnapshot()
                    MidnightScheduler.scheduleNextFocusedMidnightReset(
                        context = appContext,
                        focusedSettings = prefs.focusedContentSettings
                    )
                } else {
                    repo.usageTracker.invalidateCache()
                    repo.checkAndFinalizeExpiredVacation()
                    repo.syncTodayAndRollover()
                    repo.revalidateDisciplineAndObsession()
                    repo.resetFocusedTimersForNewDayIfDue(notifyService = true)
                    val prefs = repo.preferences.getSnapshot()
                    MidnightScheduler.scheduleNextRollover(
                        context = appContext,
                        dayStartHour = prefs.dayStartHour,
                        vacationLockedUntilWallMs = prefs.vacationLockedUntil
                    )
                    MidnightScheduler.scheduleNextFocusedMidnightReset(
                        context = appContext,
                        focusedSettings = prefs.focusedContentSettings
                    )
                    runCatching {
                        com.example.notifications.CustomNotificationScheduler.rescheduleAll(appContext)
                    }
                    com.example.widget.BuildWidgetUpdater.refreshAllWidgets(appContext)
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }
}

object MidnightScheduler {
    const val ACTION_MIDNIGHT_ROLLOVER = "com.aistudio.isle.ACTION_MIDNIGHT_ROLLOVER"
    const val ACTION_FOCUSED_MIDNIGHT_RESET = "com.aistudio.isle.ACTION_FOCUSED_MIDNIGHT_RESET"
    private const val REQUEST_CODE = 9042
    private const val FOCUSED_RESET_REQUEST_CODE = 9043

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

    fun scheduleNextFocusedMidnightReset(
        context: Context,
        focusedSettings: com.example.domain.focused.FocusedContentSettings,
        nowWallMs: Long = System.currentTimeMillis()
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, MidnightRolloverReceiver::class.java).apply {
            action = ACTION_FOCUSED_MIDNIGHT_RESET
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            FOCUSED_RESET_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!focusedSettings.hasAnyMidnightResettableState) {
            runCatching { alarmManager.cancel(pendingIntent) }
            return
        }
        val triggerAtMs = com.example.domain.focused.FocusedContentSettings.nextLocalMidnightMillis(
            nowWallMs = nowWallMs
        ) + 5_000L
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC,
                triggerAtMs,
                pendingIntent
            )
        }
    }
}
