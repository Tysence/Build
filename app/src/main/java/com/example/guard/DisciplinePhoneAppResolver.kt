package com.example.guard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager

data class DetectedPhoneApp(
    val packageName: String,
    val appLabel: String
)

/**
 * Automatically detects the user's Phone (Dialer) application without requiring manual selection.
 * Used by Discipline Mode to keep ONLY the phone/call app accessible when the daily limit is reached.
 */
object DisciplinePhoneAppResolver {

    fun resolvePhoneApp(context: Context): DetectedPhoneApp? {
        val pm = context.packageManager
        val telecomPkg = runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.takeIf { it.isNotBlank() }
        }.getOrNull()

        val dialIntentPkg = runCatching {
            val intent = Intent(Intent.ACTION_DIAL)
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.packageName
                ?.takeIf { it.isNotBlank() && it != "android" }
        }.getOrNull()

        val resolvedPkg = telecomPkg ?: dialIntentPkg ?: return null
        val label = runCatching {
            val appInfo = pm.getApplicationInfo(resolvedPkg, 0)
            pm.getApplicationLabel(appInfo).toString().trim()
        }.getOrNull().orEmpty().ifBlank { "Phone" }

        return DetectedPhoneApp(
            packageName = resolvedPkg,
            appLabel = label
        )
    }

    fun resolveAllowedCallPackages(context: Context): Set<String> {
        val result = HashSet<String>()
        runCatching {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { result.add(it) }
        }
        runCatching {
            val intent = Intent(Intent.ACTION_DIAL)
            context.packageManager
                .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.packageName
                ?.takeIf { it.isNotBlank() && it != "android" }
                ?.let { result.add(it) }
        }
        return result
    }

    fun createOpenPhoneIntent(context: Context): Intent {
        val detected = resolvePhoneApp(context)
        if (detected != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(detected.packageName)
            if (launch != null) {
                return launch.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
            }
        }
        return Intent(Intent.ACTION_DIAL).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
