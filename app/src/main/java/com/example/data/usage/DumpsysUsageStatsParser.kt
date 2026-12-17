package com.example.data.usage

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin parser for real `adb shell dumpsys usagestats` event log excerpts.
 *
 * Supports standard AOSP / Pixel / Samsung / Xiaomi `dumpsys usagestats` lines such as:
 *   `time="2026-06-15 10:00:00" type=ACTIVITY_RESUMED package=com.youtube class=com.youtube.WatchActivity instanceId=123`
 *   `time="2026-06-15 10:00:00.125" type=MOVE_TO_FOREGROUND package=com.app class=.MainActivity`
 *   `time="1781517600000" type=SCREEN_NON_INTERACTIVE package=android`
 *
 * Allows feeding real exported Android event traces directly into [SessionReconstructionEngine]
 * inside JVM unit tests for 0 ms discrepancy verification against framework event logs.
 */
object DumpsysUsageStatsParser {

    private val TIME_REGEX = Regex("""time="([^"]+)"""")
    private val TYPE_REGEX = Regex("""type=([A-Z0-9_]+)""")
    private val PKG_REGEX = Regex("""package=([^\s]+)""")
    private val CLASS_REGEX = Regex("""class=([^\s]+)""")
    private val INSTANCE_REGEX = Regex("""instanceId=(\d+)""")

    fun parseEvents(
        dumpsysOutput: String,
        timeZone: TimeZone = TimeZone.getTimeZone("UTC")
    ): List<RawUsageEvent> {
        val result = ArrayList<RawUsageEvent>()
        val fmtMillis = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply { this.timeZone = timeZone }
        val fmtSeconds = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { this.timeZone = timeZone }

        for (rawLine in dumpsysOutput.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || !line.contains("type=")) continue

            val typeRaw = TYPE_REGEX.find(line)?.groupValues?.get(1) ?: continue
            val kind = mapDumpsysType(typeRaw) ?: continue

            val timeRaw = TIME_REGEX.find(line)?.groupValues?.get(1) ?: continue
            val timestampMs = parseTimestamp(timeRaw, fmtMillis, fmtSeconds) ?: continue

            val pkg = PKG_REGEX.find(line)?.groupValues?.get(1).orEmpty()
            val cls = CLASS_REGEX.find(line)?.groupValues?.get(1).orEmpty()
            val instanceId = INSTANCE_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0

            result.add(
                RawUsageEvent(
                    packageName = pkg,
                    className = cls,
                    kind = kind,
                    timestampMs = timestampMs,
                    instanceId = instanceId
                )
            )
        }
        return result
    }

    private fun mapDumpsysType(raw: String): UsageEventKind? = when (raw) {
        "ACTIVITY_RESUMED", "MOVE_TO_FOREGROUND", "1" -> UsageEventKind.ACTIVITY_RESUMED
        "ACTIVITY_PAUSED", "MOVE_TO_BACKGROUND", "2" -> UsageEventKind.ACTIVITY_PAUSED
        "ACTIVITY_STOPPED", "23" -> UsageEventKind.ACTIVITY_STOPPED
        "ACTIVITY_DESTROYED", "24" -> UsageEventKind.ACTIVITY_DESTROYED
        "SCREEN_INTERACTIVE", "15" -> UsageEventKind.SCREEN_INTERACTIVE
        "SCREEN_NON_INTERACTIVE", "16" -> UsageEventKind.SCREEN_NON_INTERACTIVE
        "KEYGUARD_SHOWN", "17" -> UsageEventKind.KEYGUARD_SHOWN
        "KEYGUARD_HIDDEN", "18" -> UsageEventKind.KEYGUARD_HIDDEN
        "DEVICE_SHUTDOWN", "26" -> UsageEventKind.DEVICE_SHUTDOWN
        "DEVICE_STARTUP", "27" -> UsageEventKind.DEVICE_STARTUP
        else -> null
    }

    private fun parseTimestamp(
        raw: String,
        fmtMillis: SimpleDateFormat,
        fmtSeconds: SimpleDateFormat
    ): Long? {
        raw.toLongOrNull()?.let { return it }
        return runCatching { fmtMillis.parse(raw)?.time }.getOrNull()
            ?: runCatching { fmtSeconds.parse(raw)?.time }.getOrNull()
    }
}
