package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.usage.MidnightScheduler
import com.example.domain.IsleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores and reconciles persisted Focused Content, Discipline Mode, and Obsession Mode
 * restrictions after device reboot or application update. Android automatically rebinds enabled
 * [GuardAccessibilityService]s after unlock; this receiver ensures persisted state (including
 * system grayscale verification and daily rollover schedule) is revalidated immediately without
 * silently bypassing active restrictions or creating any polling loop.
 */
class FocusedContentBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val relevant = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        if (!relevant) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = IsleRepository.getInstance(appContext)
                repo.revalidateDisciplineAndObsession()
                repo.resetFocusedTimersForNewDayIfDue(notifyService = false)
                repo.pauseAllRunningFocusedTimers(notifyService = false)
                repo.expireElapsedFocusedTimers(notifyService = false)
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
                if (prefs.focusedContentSettings.hasAnyCategoryEnabled || prefs.disciplineModeEnabled) {
                    GuardAccessibilityService.requestFocusedContentSync()
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
