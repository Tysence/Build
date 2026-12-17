package com.example.guard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.discipline.GrayscaleStatus
import com.example.domain.discipline.GrayscaleVerification

/**
 * Verifies Android's real system-wide Grayscale (Accessibility -> Color correction -> Grayscale)
 * via read-only [Settings.Secure] queries and monitors changes using a single [ContentObserver].
 *
 * Uses ONLY supported Android settings keys and intents:
 * - `Settings.Secure.accessibility_display_daltonizer_enabled` (1 = enabled)
 * - `Settings.Secure.accessibility_display_daltonizer` (0 = monochromacy / Grayscale)
 *
 * Never requires WRITE_SECURE_SETTINGS, never fakes grayscale inside Build, and handles OEM
 * differences (including Motorola/Samsung) gracefully.
 */
object SystemGrayscaleHelper {

    const val KEY_DALTONIZER_ENABLED = "accessibility_display_daltonizer_enabled"
    const val KEY_DALTONIZER_MODE = "accessibility_display_daltonizer"

    private const val ACTION_COLOR_SPACE_SETTINGS = "com.android.settings.ACCESSIBILITY_COLOR_SPACE_SETTINGS"
    private const val ACTION_COLOR_MOTION_SETTINGS = "android.settings.ACCESSIBILITY_COLOR_MOTION_SETTINGS"

    fun verify(context: Context): GrayscaleVerification {
        return try {
            val cr = context.contentResolver
            val enabled = Settings.Secure.getInt(cr, KEY_DALTONIZER_ENABLED, 0)
            if (enabled != 1) {
                GrayscaleVerification(status = GrayscaleStatus.DISABLED)
            } else {
                val mode = Settings.Secure.getInt(cr, KEY_DALTONIZER_MODE, -1)
                if (mode == DisciplinePolicy.DALTONIZER_MODE_GRAYSCALE) {
                    GrayscaleVerification(
                        status = GrayscaleStatus.ACTIVE_GRAYSCALE,
                        rawModeCode = mode
                    )
                } else {
                    GrayscaleVerification(
                        status = GrayscaleStatus.WRONG_CORRECTION_MODE,
                        rawModeCode = mode
                    )
                }
            }
        } catch (_: SecurityException) {
            GrayscaleVerification(status = GrayscaleStatus.UNAVAILABLE)
        } catch (_: Throwable) {
            GrayscaleVerification(status = GrayscaleStatus.UNAVAILABLE)
        }
    }

    /**
     * Resolves the closest supported Android Accessibility / Color Correction settings screen
     * across AOSP, Pixel, Samsung, Motorola, and other OEMs without ever throwing.
     */
    fun createColorCorrectionSettingsIntent(context: Context): Intent {
        val pm = context.packageManager
        val candidates = listOf(
            Intent(ACTION_COLOR_SPACE_SETTINGS),
            Intent(ACTION_COLOR_MOTION_SETTINGS),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (candidate in candidates) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching {
                pm.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrNull()
            if (resolved != null) {
                return candidate
            }
        }
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

/**
 * Lifecycle-safe single [ContentObserver] for system-wide grayscale setting changes.
 * Avoids duplicate observer registration and gracefully handles OEMs that restrict observation.
 */
class SystemGrayscaleObserver(
    private val context: Context,
    private val onGrayscaleChanged: (GrayscaleVerification) -> Unit
) {
    private val appContext = context.applicationContext
    private var registered = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            onGrayscaleChanged(SystemGrayscaleHelper.verify(appContext))
        }
    }

    fun register(): Boolean {
        if (registered) return true
        return runCatching {
            val cr = appContext.contentResolver
            val enabledUri = Settings.Secure.getUriFor(SystemGrayscaleHelper.KEY_DALTONIZER_ENABLED)
            val modeUri = Settings.Secure.getUriFor(SystemGrayscaleHelper.KEY_DALTONIZER_MODE)
            if (enabledUri != null) {
                cr.registerContentObserver(enabledUri, false, observer)
            }
            if (modeUri != null) {
                cr.registerContentObserver(modeUri, false, observer)
            }
            registered = enabledUri != null || modeUri != null
            registered
        }.getOrDefault(false)
    }

    fun unregister() {
        if (!registered) return
        registered = false
        runCatching {
            appContext.contentResolver.unregisterContentObserver(observer)
        }
    }
}
