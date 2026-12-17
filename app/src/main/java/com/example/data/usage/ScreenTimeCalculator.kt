package com.example.data.usage

import java.util.TimeZone
import kotlin.math.roundToInt

enum class UsageEventKind {
    ACTIVITY_RESUMED,
    ACTIVITY_PAUSED,
    ACTIVITY_STOPPED,
    ACTIVITY_DESTROYED,
    SCREEN_INTERACTIVE,
    SCREEN_NON_INTERACTIVE,
    KEYGUARD_SHOWN,
    KEYGUARD_HIDDEN,
    DEVICE_SHUTDOWN,
    DEVICE_STARTUP
}

data class RawUsageEvent(
    val packageName: String,
    val className: String = "",
    val kind: UsageEventKind,
    val timestampMs: Long,
    val instanceId: Int = 0
)

data class SystemDailyBucket(
    val packageName: String,
    val firstTimeStampMs: Long,
    val lastTimeStampMs: Long,
    val totalTimeInForegroundMs: Long,
    val lastTimeUsedMs: Long = 0L
)

data class ScreenTimeResult(
    val durationMillisByPackage: Map<String, Long>,
    val countedTotalMillis: Long,
    val allAppsTotalMillis: Long,
    val activeForegroundPackages: Set<String>,
    val lastTimeUsedWallByPackage: Map<String, Long> = emptyMap(),
    val openSessionStartWallByPackage: Map<String, Long> = emptyMap()
) {
    /**
     * Rounds once, only for display, from the millisecond union of all counted packages
     * (including apps with less than 30 seconds of foreground time).
     */
    val countedTotalMinutes: Int
        get() = (countedTotalMillis / 60_000.0).roundToInt()
}

data class SystemDailyDetailedResult(
    val result: ScreenTimeResult,
    val rawBucketCount: Int,
    val acceptedBucketCount: Int,
    val overlappingBucketsDeduplicated: Int,
    val timezoneSkewDetected: Boolean
)

/**
 * Windowed screen-time calculator backed directly by [SessionReconstructionEngine].
 *
 * - Always selects [ScreenTimeSource.EVENTS] as the sole authoritative source for daily and weekly
 *   screen-time computation (`queryUsageStats()` is strictly restricted to offline diagnostics).
 * - Uses a mandatory 24-hour lookback ([LOOKBACK_MILLIS]) to warm up active components, screen
 *   interactivity, and keyguard state before the reporting window.
 * - Computes individual app foreground durations without intra-package double-counting and
 *   computes total device screen time strictly as the mathematical union of counted intervals.
 */
object ScreenTimeCalculator {

    const val LOOKBACK_MILLIS: Long = SessionReconstructionEngine.MANDATORY_LOOKBACK_MS
    const val POST_WINDOW_PEEK_MILLIS: Long = 30L * 60L * 1000L
    const val MAX_BUCKET_TIMEZONE_DRIFT_MS: Long = 2L * 60L * 60L * 1000L

    private const val DEFAULT_DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
    private const val SYSTEM_UI_PACKAGE: String = "com.android.systemui"
    private const val ANDROID_SYSTEM_PACKAGE: String = "android"

    private data class BucketDedupKey(
        val packageName: String,
        val firstTimeStampMs: Long,
        val lastTimeStampMs: Long,
        val totalTimeInForegroundMs: Long
    )

    /**
     * Always returns [ScreenTimeSource.EVENTS] as the sole authoritative source of truth for
     * daily and weekly screen-time computation (banning queryUsageStats buckets from active totals).
     */
    fun effectiveSource(
        @Suppress("UNUSED_PARAMETER") configuredSource: ScreenTimeSource,
        @Suppress("UNUSED_PARAMETER") dayStartHour: Int
    ): ScreenTimeSource = ScreenTimeSource.EVENTS

    /**
     * Diagnostic-only aggregator for INTERVAL_DAILY buckets. Never used for active daily/weekly
     * screen-time computation.
     */
    fun calculateFromSystemDaily(
        buckets: List<SystemDailyBucket>,
        dayStartMs: Long,
        alwaysExcludedPackages: Set<String>,
        userExcludedPackages: Set<String>,
        dayEndMs: Long = dayStartMs + DEFAULT_DAY_MILLIS,
        windowEndMs: Long = dayEndMs
    ): ScreenTimeResult = calculateFromSystemDailyDetailed(
        buckets = buckets,
        dayStartMs = dayStartMs,
        alwaysExcludedPackages = alwaysExcludedPackages,
        userExcludedPackages = userExcludedPackages,
        dayEndMs = dayEndMs,
        windowEndMs = windowEndMs
    ).result

    /**
     * Diagnostic-only INTERVAL_DAILY detailed analyzer retained solely for offline calibration
     * comparison exports. Never used for active daily or weekly calculations.
     */
    fun calculateFromSystemDailyDetailed(
        buckets: List<SystemDailyBucket>,
        dayStartMs: Long,
        alwaysExcludedPackages: Set<String>,
        userExcludedPackages: Set<String>,
        dayEndMs: Long = dayStartMs + DEFAULT_DAY_MILLIS,
        windowEndMs: Long = dayEndMs
    ): SystemDailyDetailedResult {
        val effectiveCapSpanMs = (minOf(windowEndMs, dayEndMs) - dayStartMs).coerceAtLeast(0L)
        if (effectiveCapSpanMs <= 0L) {
            return SystemDailyDetailedResult(
                result = ScreenTimeResult(
                    durationMillisByPackage = emptyMap(),
                    countedTotalMillis = 0L,
                    allAppsTotalMillis = 0L,
                    activeForegroundPackages = emptySet(),
                    lastTimeUsedWallByPackage = emptyMap()
                ),
                rawBucketCount = buckets.size,
                acceptedBucketCount = 0,
                overlappingBucketsDeduplicated = 0,
                timezoneSkewDetected = false
            )
        }

        val acceptedByPkg = HashMap<String, MutableList<SystemDailyBucket>>()
        val seenExactBuckets = HashSet<BucketDedupKey>(buckets.size)
        var acceptedBucketCount = 0
        var overlappingBucketsDeduplicated = 0
        var timezoneSkewDetected = false

        for (bucket in buckets) {
            if (!bucketBelongsToDay(bucket, dayStartMs, dayEndMs)) continue
            acceptedBucketCount++

            if (dayStartMs - bucket.firstTimeStampMs > MAX_BUCKET_TIMEZONE_DRIFT_MS) {
                timezoneSkewDetected = true
            }

            val pkg = bucket.packageName
            if (pkg.isBlank() || pkg in alwaysExcludedPackages) continue
            if (bucket.totalTimeInForegroundMs <= 0L) continue

            val dedupKey = BucketDedupKey(
                packageName = pkg,
                firstTimeStampMs = bucket.firstTimeStampMs,
                lastTimeStampMs = bucket.lastTimeStampMs,
                totalTimeInForegroundMs = bucket.totalTimeInForegroundMs
            )
            if (!seenExactBuckets.add(dedupKey)) {
                overlappingBucketsDeduplicated++
                continue
            }

            acceptedByPkg.getOrPut(pkg) { ArrayList(2) }.add(bucket)
        }

        val durationByPkg = HashMap<String, Long>(acceptedByPkg.size)
        val lastUsedByPkg = HashMap<String, Long>(acceptedByPkg.size)

        for ((pkg, pkgBuckets) in acceptedByPkg) {
            val sorted = pkgBuckets.sortedWith(
                compareBy<SystemDailyBucket> { it.firstTimeStampMs }
                    .thenBy { it.lastTimeStampMs }
                    .thenByDescending { it.totalTimeInForegroundMs }
            )

            var pkgSumMs = 0L
            var maxLastUsedMs = 0L
            var clusterStart = sorted[0].firstTimeStampMs
            var clusterEnd = sorted[0].lastTimeStampMs
            var clusterBestDurationMs = sorted[0].totalTimeInForegroundMs
            if (sorted[0].lastTimeUsedMs > maxLastUsedMs) {
                maxLastUsedMs = sorted[0].lastTimeUsedMs
            }

            for (i in 1 until sorted.size) {
                val next = sorted[i]
                if (next.lastTimeUsedMs > maxLastUsedMs) {
                    maxLastUsedMs = next.lastTimeUsedMs
                }
                val isOverlapping = next.firstTimeStampMs < clusterEnd ||
                    (clusterStart == clusterEnd && next.firstTimeStampMs == clusterStart) ||
                    (next.firstTimeStampMs == clusterStart && next.lastTimeStampMs == clusterEnd)
                if (isOverlapping) {
                    overlappingBucketsDeduplicated++
                    if (next.lastTimeStampMs > clusterEnd) clusterEnd = next.lastTimeStampMs
                    if (next.totalTimeInForegroundMs > clusterBestDurationMs) {
                        clusterBestDurationMs = next.totalTimeInForegroundMs
                    }
                } else {
                    pkgSumMs += clusterBestDurationMs
                    clusterStart = next.firstTimeStampMs
                    clusterEnd = next.lastTimeStampMs
                    clusterBestDurationMs = next.totalTimeInForegroundMs
                }
            }
            pkgSumMs += clusterBestDurationMs

            val cappedPkgMs = pkgSumMs.coerceAtMost(effectiveCapSpanMs)
            if (cappedPkgMs > 0L) {
                durationByPkg[pkg] = cappedPkgMs
                if (maxLastUsedMs > 0L) {
                    lastUsedByPkg[pkg] = maxLastUsedMs
                }
            }
        }

        var allTotalMs = 0L
        var countedTotalMs = 0L
        for ((pkg, ms) in durationByPkg) {
            if (ms <= 0L) continue
            allTotalMs += ms
            if (pkg !in userExcludedPackages) {
                countedTotalMs += ms
            }
        }

        return SystemDailyDetailedResult(
            result = ScreenTimeResult(
                durationMillisByPackage = durationByPkg,
                countedTotalMillis = countedTotalMs.coerceAtMost(effectiveCapSpanMs),
                allAppsTotalMillis = allTotalMs.coerceAtMost(effectiveCapSpanMs),
                activeForegroundPackages = emptySet(),
                lastTimeUsedWallByPackage = lastUsedByPkg
            ),
            rawBucketCount = buckets.size,
            acceptedBucketCount = acceptedBucketCount,
            overlappingBucketsDeduplicated = overlappingBucketsDeduplicated,
            timezoneSkewDetected = timezoneSkewDetected
        )
    }

    internal fun bucketBelongsToDay(
        bucket: SystemDailyBucket,
        dayStartMs: Long,
        dayEndMs: Long
    ): Boolean {
        val start = bucket.firstTimeStampMs
        val end = bucket.lastTimeStampMs
        if (end < start) return false
        if (end <= dayStartMs && start < dayStartMs) return false
        if (start == end) {
            return start in dayStartMs until dayEndMs
        }
        if (end <= dayStartMs || start >= dayEndMs) return false
        if (start >= dayStartMs && end <= dayEndMs) return true

        val overlapStart = maxOf(start, dayStartMs)
        val overlapEnd = minOf(end, dayEndMs)
        val overlapMs = (overlapEnd - overlapStart).coerceAtLeast(0L)
        val spanMs = (end - start).coerceAtLeast(1L)
        val doubled = overlapMs * 2L
        return if (doubled == spanMs) {
            start in dayStartMs until dayEndMs
        } else {
            doubled > spanMs
        }
    }

    /**
     * Diagnostic variant measuring visible time (ACTIVITY_RESUMED until ACTIVITY_STOPPED,
     * ACTIVITY_DESTROYED, SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, or DEVICE_SHUTDOWN —
     * ignoring ACTIVITY_PAUSED).
     */
    fun calculateVisible(
        events: List<RawUsageEvent>,
        dayStartMs: Long,
        windowEndMs: Long,
        alwaysExcludedPackages: Set<String>,
        userExcludedPackages: Set<String>,
        closeOpenSessionsAtWindowEnd: Boolean,
        apiLevel: Int = 35
    ): ScreenTimeResult = calculate(
        events = events,
        dayStartMs = dayStartMs,
        windowEndMs = windowEndMs,
        alwaysExcludedPackages = alwaysExcludedPackages,
        userExcludedPackages = userExcludedPackages,
        closeOpenSessionsAtWindowEnd = closeOpenSessionsAtWindowEnd,
        closeOnPause = false,
        apiLevel = apiLevel
    )

    /**
     * Reconstructs exact foreground intervals in `[dayStartMs, windowEndMs)` via
     * [SessionReconstructionEngine].
     */
    fun calculate(
        events: List<RawUsageEvent>,
        dayStartMs: Long,
        windowEndMs: Long,
        alwaysExcludedPackages: Set<String>,
        userExcludedPackages: Set<String>,
        closeOpenSessionsAtWindowEnd: Boolean,
        closeOnPause: Boolean = true,
        apiLevel: Int = 35,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ScreenTimeResult {
        val windowSpanMs = windowEndMs - dayStartMs
        if (windowSpanMs <= 0L) {
            return ScreenTimeResult(
                durationMillisByPackage = emptyMap(),
                countedTotalMillis = 0L,
                allAppsTotalMillis = 0L,
                activeForegroundPackages = emptySet()
            )
        }

        val inWindowEvents = ArrayList<RawUsageEvent>(events.size)
        val postWindowEvents = ArrayList<RawUsageEvent>()
        for (ev in events) {
            if (ev.timestampMs <= windowEndMs) {
                inWindowEvents.add(ev)
            } else {
                postWindowEvents.add(ev)
            }
        }

        var crashedBeforeWindowEnd = false
        if (postWindowEvents.isNotEmpty()) {
            val sortedPost = postWindowEvents.sortedBy { it.timestampMs }
            var sawNonBootLifecycle = false
            for (ev in sortedPost) {
                when (ev.kind) {
                    UsageEventKind.DEVICE_STARTUP -> {
                        if (!sawNonBootLifecycle) {
                            crashedBeforeWindowEnd = true
                        }
                        break
                    }
                    UsageEventKind.ACTIVITY_RESUMED,
                    UsageEventKind.ACTIVITY_PAUSED,
                    UsageEventKind.ACTIVITY_STOPPED,
                    UsageEventKind.ACTIVITY_DESTROYED,
                    UsageEventKind.SCREEN_NON_INTERACTIVE,
                    UsageEventKind.DEVICE_SHUTDOWN -> {
                        sawNonBootLifecycle = true
                    }
                    UsageEventKind.SCREEN_INTERACTIVE,
                    UsageEventKind.KEYGUARD_SHOWN,
                    UsageEventKind.KEYGUARD_HIDDEN -> Unit
                }
            }
        }

        val launcherPkgs = alwaysExcludedPackages.filter {
            it.isNotBlank() && it != SYSTEM_UI_PACKAGE && it != ANDROID_SYSTEM_PACKAGE
        }.toSet()

        val recon = SessionReconstructionEngine.reconstruct(
            events = inWindowEvents,
            config = ReconstructionConfig(
                apiLevel = apiLevel,
                alwaysExcludedPackages = alwaysExcludedPackages,
                launcherPackages = launcherPkgs,
                dayStartHour = 0,
                timeZone = timeZone,
                nowUtcMs = windowEndMs
            ),
            closeOnPause = closeOnPause
        )

        val intervalsByPkg = HashMap<String, MutableList<Pair<Long, Long>>>()

        fun addClipped(pkg: String, startMs: Long, endMs: Long) {
            val s = maxOf(startMs, dayStartMs)
            val e = minOf(endMs, windowEndMs)
            if (e > s) {
                intervalsByPkg.getOrPut(pkg) { ArrayList(4) }.add(s to e)
            }
        }

        for (session in recon.closedSessions) {
            addClipped(session.packageName, session.startUtcMs, session.endUtcMs)
        }

        val shouldProjectOpen = closeOpenSessionsAtWindowEnd &&
            !crashedBeforeWindowEnd &&
            recon.isDeviceUsableAtEnd

        val activeAtEnd = LinkedHashSet<String>()
        val openStartByPkg = LinkedHashMap<String, Long>()
        if (shouldProjectOpen) {
            for (open in recon.openSessions) {
                if (open.isFlaggedUnconfirmed) continue
                activeAtEnd.add(open.packageName)
                openStartByPkg[open.packageName] = open.openSinceUtcMs
                addClipped(open.packageName, open.openSinceUtcMs, windowEndMs)
            }
        }

        val durationByPkg = LinkedHashMap<String, Long>(intervalsByPkg.size)
        val allPairs = ArrayList<Pair<Long, Long>>()
        val countedPairs = ArrayList<Pair<Long, Long>>()

        for ((pkg, rawPairs) in intervalsByPkg) {
            val merged = SessionReconstructionEngine.mergeRawPairs(rawPairs)
            val total = SessionReconstructionEngine.sumPairs(merged).coerceAtMost(windowSpanMs)
            if (total > 0L) {
                durationByPkg[pkg] = total
                allPairs.addAll(merged)
                if (pkg !in userExcludedPackages) {
                    countedPairs.addAll(merged)
                }
            }
        }

        val allTotalMs = SessionReconstructionEngine.sumPairs(
            SessionReconstructionEngine.mergeRawPairs(allPairs)
        ).coerceAtMost(windowSpanMs)
        val countedTotalMs = SessionReconstructionEngine.sumPairs(
            SessionReconstructionEngine.mergeRawPairs(countedPairs)
        ).coerceAtMost(windowSpanMs)

        return ScreenTimeResult(
            durationMillisByPackage = durationByPkg,
            countedTotalMillis = countedTotalMs,
            allAppsTotalMillis = allTotalMs,
            activeForegroundPackages = activeAtEnd,
            openSessionStartWallByPackage = openStartByPkg
        )
    }
}
