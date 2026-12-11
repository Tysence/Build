package com.example.guard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

/**
 * Checks whether [GuardAccessibilityService] is enabled in Android Accessibility Settings
 * and constructs the direct Settings intent.
 */
object GuardAccessibilityHelper {

    fun isServiceEnabled(context: Context): Boolean {
        val expectedComponent = ComponentName(context, GuardAccessibilityService::class.java)
        val expectedFlattened = expectedComponent.flattenToString()
        val expectedShort = expectedComponent.flattenToShortString()

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledList = runCatching {
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        }.getOrNull().orEmpty()
        if (enabledList.any { info ->
                val id = info.id ?: return@any false
                id.equals(expectedFlattened, ignoreCase = true) ||
                    id.equals(expectedShort, ignoreCase = true)
            }
        ) {
            return true
        }

        val enabledSetting = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull().orEmpty()
        if (enabledSetting.isBlank()) return false

        val accessibilityEnabled = runCatching {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        }.getOrDefault(0)
        if (accessibilityEnabled != 1) return false

        return enabledSetting.split(':').any { entry ->
            val trimmed = entry.trim()
            trimmed.equals(expectedFlattened, ignoreCase = true) ||
                trimmed.equals(expectedShort, ignoreCase = true) ||
                ComponentName.unflattenFromString(trimmed) == expectedComponent
        }
    }

    fun createAccessibilitySettingsIntent(): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
