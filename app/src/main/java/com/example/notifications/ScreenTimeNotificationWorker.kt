package com.example.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.IsleDatabase
import com.example.domain.CustomNotificationType
import com.example.domain.IsleRepository

/**
 * Offline periodic worker that evaluates Screen-Time-Based custom notifications in the background
 * when Build is not actively open. Strictly reuses Build's existing [IsleRepository] and
 * [com.example.data.usage.LiveUsageEngine] screen-time & excluded-app calculation logic.
 */
class ScreenTimeNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = IsleDatabase.getInstance(applicationContext).isleDao()
        val all = runCatching { dao.getCustomNotificationsSnapshot() }.getOrDefault(emptyList())
        val hasEnabledScreenTime = all.any {
            it.isEnabled && CustomNotificationType.fromStored(it.type) == CustomNotificationType.SCREEN_TIME_BASED
        }
        if (!hasEnabledScreenTime) {
            CustomNotificationScheduler.syncScreenTimeWorker(applicationContext, false)
            return Result.success()
        }

        if (!CustomNotificationDisplayer.areNotificationsEnabled(applicationContext)) {
            return Result.success()
        }

        val repo = IsleRepository.getInstance(applicationContext)
        if (!repo.usageTracker.hasUsageAccessPermission()) {
            return Result.success()
        }

        return runCatching {
            val live = repo.liveUsageEngine.recomputeNow(
                invalidateCacheFirst = true,
                forceRefresh = true
            )
            if (live.hasUsagePermission && live.hasOsSignal) {
                CustomNotificationScheduler.evaluateScreenTimeNow(
                    context = applicationContext,
                    todayScreenTimeMinutes = live.totalMinutes,
                    logicalTodayIso = live.logicalDate.toIso()
                )
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
