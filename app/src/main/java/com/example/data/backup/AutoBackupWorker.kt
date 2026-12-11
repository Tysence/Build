package com.example.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.domain.IsleRepository
import com.example.ui.theme.AutoBackupFrequency
import java.util.concurrent.TimeUnit

/**
 * Offline periodic worker that writes a Build auto-backup snapshot to device storage.
 * Uses zero network constraints so it works 100% offline.
 */
class AutoBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val repo = IsleRepository.getInstance(applicationContext)
        val prefs = repo.preferences.getSnapshot()
        if (prefs.autoBackupFrequency == AutoBackupFrequency.OFF) {
            return Result.success()
        }
        return when (repo.runAutoBackupNow()) {
            is BackupExportResult.Saved -> Result.success()
            BackupExportResult.Error -> Result.retry()
        }
    }
}

object AutoBackupScheduler {

    const val UNIQUE_WORK_NAME = "build_auto_backup_periodic"

    /**
     * Enqueues, updates, or cancels the offline periodic auto-backup job based on [frequency].
     */
    fun syncSchedule(context: Context, frequency: AutoBackupFrequency) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        when (frequency) {
            AutoBackupFrequency.OFF -> {
                workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            }
            AutoBackupFrequency.DAILY -> {
                val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
                    24L,
                    TimeUnit.HOURS
                )
                    .setConstraints(Constraints.Builder().build())
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
            AutoBackupFrequency.WEEKLY -> {
                val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
                    7L,
                    TimeUnit.DAYS
                )
                    .setConstraints(Constraints.Builder().build())
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
        }
    }
}
