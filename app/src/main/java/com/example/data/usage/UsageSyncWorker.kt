package com.example.data.usage

import android.content.Context
import android.os.UserManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.domain.IsleRepository
import java.util.concurrent.TimeUnit

/**
 * Lightweight, 100% offline background worker that incrementally harvests Android's
 * rolling ~7–10 day UsageEvents buffer into Build's immutable Room ledger.
 *
 * - Zero foreground service.
 * - Zero network constraint (strictly offline).
 * - Direct-Boot safe (skips cleanly if credential-encrypted storage is locked).
 */
class UsageSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val userManager = applicationContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val unlocked = runCatching { userManager?.isUserUnlocked ?: true }.getOrDefault(true)
        if (!unlocked) {
            return Result.success()
        }

        return runCatching {
            val repo = IsleRepository.getInstance(applicationContext)
            repo.syncUsageLedgerBackground()
            runCatching {
                com.example.widget.BuildWidgetUpdater.refreshAllWidgets(applicationContext)
            }
            Result.success()
        }.getOrElse {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }
}

/**
 * Schedules the two background triggers of Build's three-trigger offline harvest strategy:
 * 1. Periodic background harvest every 6 hours (with no network constraint).
 * 2. One-shot reconciliation triggered by system lifecycle & clock broadcasts
 *    (BOOT_COMPLETED, USER_UNLOCKED, TIME_SET, TIMEZONE_CHANGED, DATE_CHANGED, MY_PACKAGE_REPLACED).
 */
object UsageSyncScheduler {
    const val PERIODIC_WORK_NAME = "build_usage_ledger_periodic_harvest"
    const val ONE_TIME_WORK_NAME = "build_usage_ledger_reconcile"
    const val PERIODIC_INTERVAL_HOURS = 6L
    const val KEY_REASON = "sync_reason"

    private fun offlineConstraints(): Constraints = Constraints.Builder().build()

    fun schedulePeriodicHarvest(context: Context) {
        val appContext = context.applicationContext
        val request = PeriodicWorkRequestBuilder<UsageSyncWorker>(
            PERIODIC_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(offlineConstraints())
            .addTag(PERIODIC_WORK_NAME)
            .build()

        runCatching {
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    fun enqueueOneTimeReconciliation(context: Context, reason: String) {
        val appContext = context.applicationContext
        val request = OneTimeWorkRequestBuilder<UsageSyncWorker>()
            .setConstraints(offlineConstraints())
            .setInputData(workDataOf(KEY_REASON to reason))
            .addTag(ONE_TIME_WORK_NAME)
            .build()

        runCatching {
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
