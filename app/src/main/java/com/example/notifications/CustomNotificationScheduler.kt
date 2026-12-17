package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.CustomNotificationEntity
import com.example.data.local.IsleDao
import com.example.data.local.IsleDatabase
import com.example.domain.CustomNotificationPolicy
import com.example.domain.CustomNotificationType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Coordinates offline scheduling and evaluation for both Time-Based (AlarmManager)
 * and Screen-Time-Based (WorkManager + shared LiveUsageEngine evaluation) custom notifications.
 */
object CustomNotificationScheduler {

    const val ACTION_FIRE_TIME_NOTIFICATION = "com.aistudio.isle.ACTION_FIRE_CUSTOM_NOTIFICATION"
    const val EXTRA_NOTIFICATION_ID = "extra_custom_notification_id"
    const val EXTRA_SCHEDULED_DATE_ISO = "extra_custom_notification_scheduled_date_iso"
    const val SCREEN_TIME_WORK_NAME = "build_custom_screen_time_notifications"

    private const val ALARM_REQUEST_CODE_BASE = 50_000
    private const val SCREEN_TIME_CHECK_INTERVAL_MINUTES = 15L

    private val triggerMutex = Mutex()

    fun alarmRequestCodeFor(notificationId: Long): Int =
        ALARM_REQUEST_CODE_BASE + (notificationId % 100_000L).toInt()

    private fun buildAlarmPendingIntent(
        context: Context,
        notificationId: Long,
        scheduledDateIso: String? = null
    ): PendingIntent {
        val intent = Intent(context, CustomNotificationAlarmReceiver::class.java).apply {
            action = ACTION_FIRE_TIME_NOTIFICATION
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            if (!scheduledDateIso.isNullOrBlank()) {
                putExtra(EXTRA_SCHEDULED_DATE_ISO, scheduledDateIso)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            alarmRequestCodeFor(notificationId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Schedules the next AlarmManager trigger for a TIME_BASED notification,
     * or cancels any existing alarm if disabled/ineligible.
     * Respects Android 12+ exact-alarm availability without requiring restricted Play permissions.
     */
    fun scheduleTimeNotification(
        context: Context,
        entity: CustomNotificationEntity,
        nowWallMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (entity.id <= 0L) return null
        val triggerAtMs = CustomNotificationPolicy.computeNextTriggerWallMillis(
            entity = entity,
            nowWallMs = nowWallMs,
            timeZone = timeZone
        )
        if (triggerAtMs == null) {
            cancelTimeNotification(context, entity.id)
            return null
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return null
        val scheduledDateIso = CustomNotificationPolicy.calendarDateIsoAt(triggerAtMs, timeZone)
        val pendingIntent = buildAlarmPendingIntent(context, entity.id, scheduledDateIso)

        val canUseExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }

        runCatching {
            if (canUseExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
            }
        }
        return triggerAtMs
    }

    fun cancelTimeNotification(context: Context, notificationId: Long) {
        if (notificationId <= 0L) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return
        val pendingIntent = buildAlarmPendingIntent(context, notificationId)
        runCatching { alarmManager.cancel(pendingIntent) }
        runCatching { pendingIntent.cancel() }
    }

    /**
     * Enqueues a battery-friendly periodic WorkManager check when at least one
     * SCREEN_TIME_BASED notification is enabled, and cancels it when none are active.
     */
    fun syncScreenTimeWorker(context: Context, hasEnabledScreenTimeRules: Boolean) {
        val workManager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (hasEnabledScreenTimeRules) {
            val request = PeriodicWorkRequestBuilder<ScreenTimeNotificationWorker>(
                SCREEN_TIME_CHECK_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            ).build()
            runCatching {
                workManager.enqueueUniquePeriodicWork(
                    SCREEN_TIME_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        } else {
            runCatching {
                workManager.cancelUniqueWork(SCREEN_TIME_WORK_NAME)
            }
        }
    }

    /**
     * Reschedules all persisted TIME_BASED alarms and synchronizes the Screen-Time worker.
     * Invoked on app launch, boot completion, time/timezone/date changes, and midnight rollovers.
     */
    suspend fun rescheduleAll(
        context: Context,
        daoOverride: IsleDao? = null,
        nowWallMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        val appContext = context.applicationContext
        val dao = daoOverride ?: IsleDatabase.getInstance(appContext).isleDao()
        val all = runCatching { dao.getCustomNotificationsSnapshot() }.getOrDefault(emptyList())

        var hasEnabledScreenTime = false
        for (item in all) {
            when (CustomNotificationType.fromStored(item.type)) {
                CustomNotificationType.TIME_BASED -> {
                    if (item.isEnabled) {
                        scheduleTimeNotification(appContext, item, nowWallMs, timeZone)
                    } else {
                        cancelTimeNotification(appContext, item.id)
                    }
                }
                CustomNotificationType.SCREEN_TIME_BASED -> {
                    cancelTimeNotification(appContext, item.id)
                    if (item.isEnabled) {
                        hasEnabledScreenTime = true
                    }
                }
            }
        }
        syncScreenTimeWorker(appContext, hasEnabledScreenTime)
    }

    /**
     * Cancels all alarms and background workers for every custom notification (e.g. during full data reset).
     */
    fun cancelAll(context: Context, notifications: List<CustomNotificationEntity>) {
        val appContext = context.applicationContext
        notifications.forEach { cancelTimeNotification(appContext, it.id) }
        syncScreenTimeWorker(appContext, hasEnabledScreenTimeRules = false)
    }

    /**
     * Handles an incoming AlarmManager broadcast for a TIME_BASED notification:
     * validates enabled state & same-day deduplication, posts the notification if allowed,
     * updates Room (auto-disabling ONCE notifications), and schedules the next occurrence for repeating rules.
     */
    suspend fun handleTimeAlarmFired(
        context: Context,
        notificationId: Long,
        scheduledDateIso: String? = null,
        daoOverride: IsleDao? = null,
        nowWallMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = triggerMutex.withLock {
        if (notificationId <= 0L) return@withLock false
        val appContext = context.applicationContext
        val dao = daoOverride ?: IsleDatabase.getInstance(appContext).isleDao()
        val entity = dao.getCustomNotificationById(notificationId) ?: return@withLock false

        if (!CustomNotificationPolicy.shouldFireTimeNotification(
                entity = entity,
                nowWallMs = nowWallMs,
                scheduledDateIso = scheduledDateIso,
                timeZone = timeZone
            )
        ) {
            if (entity.isEnabled && CustomNotificationType.fromStored(entity.type) == CustomNotificationType.TIME_BASED) {
                scheduleTimeNotification(appContext, entity, nowWallMs, timeZone)
            }
            return@withLock false
        }

        val effectiveDateIso = scheduledDateIso?.takeIf { it.isNotBlank() }
            ?: CustomNotificationPolicy.calendarDateIsoAt(nowWallMs, timeZone)
        val keepEnabled = CustomNotificationPolicy.shouldStayEnabledAfterTimeTrigger(entity)

        val posted = CustomNotificationDisplayer.showNotification(
            context = appContext,
            entityId = entity.id,
            title = entity.title,
            message = entity.message
        )

        dao.markCustomNotificationTriggered(
            id = entity.id,
            dateIso = effectiveDateIso,
            triggeredAtMs = nowWallMs,
            keepEnabled = keepEnabled
        )

        if (keepEnabled) {
            val updated = entity.copy(
                lastTriggeredDateIso = effectiveDateIso,
                lastTriggeredAtMs = nowWallMs,
                isEnabled = true
            )
            scheduleTimeNotification(appContext, updated, nowWallMs, timeZone)
        } else {
            cancelTimeNotification(appContext, entity.id)
        }

        posted
    }

    /**
     * Evaluates all enabled SCREEN_TIME_BASED notifications against Build's real, excluded-app-aware
     * accumulated daily screen time. Fires any newly crossed thresholds independently and marks them
     * for [logicalTodayIso] so no duplicate fires occur within the same logical day.
     *
     * Returns the count of notifications successfully delivered.
     */
    suspend fun evaluateScreenTimeNow(
        context: Context,
        todayScreenTimeMinutes: Int,
        logicalTodayIso: String,
        daoOverride: IsleDao? = null,
        nowWallMs: Long = System.currentTimeMillis()
    ): Int = triggerMutex.withLock {
        if (todayScreenTimeMinutes <= 0 || logicalTodayIso.isBlank()) return@withLock 0
        val appContext = context.applicationContext
        if (!CustomNotificationDisplayer.areNotificationsEnabled(appContext)) return@withLock 0

        val dao = daoOverride ?: IsleDatabase.getInstance(appContext).isleDao()
        val all = runCatching { dao.getCustomNotificationsSnapshot() }.getOrDefault(emptyList())
        val due = CustomNotificationPolicy.evaluateScreenTimeTriggers(
            notifications = all,
            todayScreenTimeMinutes = todayScreenTimeMinutes,
            logicalTodayIso = logicalTodayIso
        )
        if (due.isEmpty()) return@withLock 0

        var deliveredCount = 0
        val disabledIds = mutableSetOf<Long>()
        for (item in due) {
            val posted = CustomNotificationDisplayer.showNotification(
                context = appContext,
                entityId = item.id,
                title = item.title,
                message = item.message
            )
            if (posted) {
                val keepEnabled = CustomNotificationPolicy.shouldStayEnabledAfterTrigger(item)
                dao.markCustomNotificationTriggered(
                    id = item.id,
                    dateIso = logicalTodayIso,
                    triggeredAtMs = nowWallMs,
                    keepEnabled = keepEnabled
                )
                if (!keepEnabled) {
                    disabledIds += item.id
                }
                deliveredCount += 1
            }
        }
        if (disabledIds.isNotEmpty()) {
            val hasRemainingEnabledScreenTime = all.any { item ->
                item.isEnabled &&
                    item.id !in disabledIds &&
                    CustomNotificationType.fromStored(item.type) == CustomNotificationType.SCREEN_TIME_BASED
            }
            syncScreenTimeWorker(appContext, hasRemainingEnabledScreenTime)
        }
        deliveredCount
    }
}
