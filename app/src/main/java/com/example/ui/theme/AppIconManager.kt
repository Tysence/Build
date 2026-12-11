package com.example.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Calibrated launcher icon color aliases declared in AndroidManifest.xml.
 * Each alias uses the exact curved-corner isometric cube emblem tinted to its color family.
 */
enum class LauncherIconVariant(
    val aliasClassName: String,
    val representativeArgb: Int,
    val isNeutral: Boolean = false
) {
    DEFAULT("com.example.LauncherDefault", 0xFFA78BFA.toInt()),
    RED("com.example.LauncherRed", 0xFFFF453A.toInt()),
    CORAL("com.example.LauncherCoral", 0xFFE06C4F.toInt()),
    ROSE("com.example.LauncherRose", 0xFFFF3366.toInt()),
    PINK("com.example.LauncherPink", 0xFFFF69B4.toInt()),
    ORANGE("com.example.LauncherOrange", 0xFFFF9500.toInt()),
    AMBER("com.example.LauncherAmber", 0xFFF0AD3C.toInt()),
    LIME("com.example.LauncherLime", 0xFF7ED321.toInt()),
    EMERALD("com.example.LauncherEmerald", 0xFF2ECC71.toInt()),
    TEAL("com.example.LauncherTeal", 0xFF1ABC9C.toInt()),
    CYAN("com.example.LauncherCyan", 0xFF00B8D4.toInt()),
    BLUE("com.example.LauncherBlue", 0xFF0A84FF.toInt()),
    INDIGO("com.example.LauncherIndigo", 0xFF5E5CE6.toInt()),
    PURPLE("com.example.LauncherPurple", 0xFFBF5AF2.toInt()),
    BROWN("com.example.LauncherBrown", 0xFF8E5538.toInt()),
    SLATE("com.example.LauncherSlate", 0xFFC8CCD4.toInt(), isNeutral = true)
}

object AppIconManager {

    /**
     * Resolves which launcher icon alias best matches the requested [AppIconColorMode]
     * and [accentArgb] using perceptual HSV matching. Pure Kotlin for JVM unit testing.
     */
    fun resolveVariant(mode: AppIconColorMode, accentArgb: Int): LauncherIconVariant {
        if (mode == AppIconColorMode.DEFAULT) {
            return LauncherIconVariant.DEFAULT
        }
        val targetHsv = rgbToHsv(accentArgb)
        val targetHue = targetHsv[0]
        val targetSat = targetHsv[1]
        val targetVal = targetHsv[2]

        // Achromatic accents (white, gray, obsidian) map cleanly to the monochrome Slate icon.
        if (targetSat < 0.16f || targetVal < 0.20f) {
            return LauncherIconVariant.SLATE
        }

        var bestVariant = LauncherIconVariant.DEFAULT
        var bestDistance = Float.MAX_VALUE

        for (candidate in LauncherIconVariant.entries) {
            if (candidate.isNeutral) continue
            val candHsv = rgbToHsv(candidate.representativeArgb)
            val rawDh = abs(targetHue - candHsv[0])
            val circularDh = min(rawDh, 360f - rawDh) / 180f // 0..1
            val ds = targetSat - candHsv[1]
            val dv = targetVal - candHsv[2]

            // Strong hue fidelity with meaningful brightness/saturation separation (e.g. Brown vs Orange).
            val distance = sqrt(
                (circularDh * 4.2f) * (circularDh * 4.2f) +
                    (ds * 0.75f) * (ds * 0.75f) +
                    (dv * 1.15f) * (dv * 1.15f)
            )
            if (distance < bestDistance) {
                bestDistance = distance
                bestVariant = candidate
            }
        }
        return bestVariant
    }

    /**
     * Applies the resolved launcher activity-alias via PackageManager.
     * Enables the target alias BEFORE disabling others so the app always has an active launcher entry.
     * No-ops if the desired alias is already the sole active launcher alias.
     */
    fun applyLauncherIcon(
        context: Context,
        mode: AppIconColorMode,
        accentArgb: Int
    ) {
        runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            val target = resolveVariant(mode, accentArgb)
            val targetComponent = ComponentName(pkg, target.aliasClassName)

            val alreadyExact = LauncherIconVariant.entries.all { variant ->
                val comp = ComponentName(pkg, variant.aliasClassName)
                val state = pm.getComponentEnabledSetting(comp)
                if (variant == target) {
                    state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                        (variant == LauncherIconVariant.DEFAULT && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                } else {
                    state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                        (variant != LauncherIconVariant.DEFAULT && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                }
            }
            if (alreadyExact) return

            // 1. Always enable the target alias first so there is never zero launcher entries.
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            // 2. Disable all other aliases.
            for (variant in LauncherIconVariant.entries) {
                if (variant == target) continue
                val comp = ComponentName(pkg, variant.aliasClassName)
                val state = pm.getComponentEnabledSetting(comp)
                val isAlreadyDisabled = state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    (variant != LauncherIconVariant.DEFAULT && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                if (!isAlreadyDisabled) {
                    pm.setComponentEnabledSetting(
                        comp,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }

    internal fun rgbToHsv(argb: Int): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val hue = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxC == 0f) 0f else delta / maxC
        return floatArrayOf(hue, sat, maxC)
    }
}
