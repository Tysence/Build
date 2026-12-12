package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.domain.IsleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores and reconciles persisted Focused Content restrictions after device reboot or
 * application update. Android automatically rebinds enabled [GuardAccessibilityService]s
 * after unlock; this receiver ensures persisted state is hydrated and synced immediately
 * if the service is already connected, without creating any polling loop.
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
                val prefs = repo.preferences.getSnapshot()
                if (prefs.focusedContentSettings.hasAnyCategoryEnabled) {
                    GuardAccessibilityService.requestFocusedContentSync()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
