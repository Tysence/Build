package com.example.data.usage

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager

/**
 * System lifecycle trigger for Build's event-sourced usage ledger.
 *
 * Handles BOOT_COMPLETED, USER_UNLOCKED, and MY_PACKAGE_REPLACED by:
 * - Checking [UserManager.isUserUnlocked] (Android 11+ Direct Boot safety),
 * - Ensuring the 6-hour offline periodic WorkManager harvest is registered, and
 * - Enqueuing a lightweight one-shot WorkManager reconciliation job to capture
 *   pre-reboot sessions and DEVICE_SHUTDOWN/DEVICE_STARTUP boundaries.
 */
class UsageLifecycleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val appContext = context.applicationContext
        val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val isUnlocked = runCatching { userManager?.isUserUnlocked ?: true }.getOrDefault(true)
        if (!isUnlocked) {
            // Direct Boot locked: UsageStatsManager returns null/empty until ACTION_USER_UNLOCKED.
            return
        }

        UsageSyncScheduler.schedulePeriodicHarvest(appContext)
        UsageSyncScheduler.enqueueOneTimeReconciliation(appContext, reason = action)
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }
}
