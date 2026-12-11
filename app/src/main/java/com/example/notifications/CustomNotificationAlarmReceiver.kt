package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives AlarmManager broadcasts for user-configured Time-Based custom notifications,
 * delivers them offline, and reschedules repeating rules cleanly.
 */
class CustomNotificationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != CustomNotificationScheduler.ACTION_FIRE_TIME_NOTIFICATION) return
        val notificationId = intent.getLongExtra(CustomNotificationScheduler.EXTRA_NOTIFICATION_ID, -1L)
        if (notificationId <= 0L) return
        val scheduledDateIso = intent.getStringExtra(CustomNotificationScheduler.EXTRA_SCHEDULED_DATE_ISO)

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                CustomNotificationScheduler.handleTimeAlarmFired(
                    context = appContext,
                    notificationId = notificationId,
                    scheduledDateIso = scheduledDateIso
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
