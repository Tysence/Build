package com.example.data.usage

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
    val lastTimeUsedWallByPackage: Map<String, Long> = emptyMap()
) {
    /**
     * Rounds once, only for display, from the millisecond sum of all counted packages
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
 * Pure Kotlin, unit-testable screen-time calculator matching Android Digital Wellbeing semantics:
 * - For standard midnight-aligned days (`dayStartHour == 0`), prioritizes Android's authoritative
 *   `UsageStatsManager.INTERVAL_DAILY` buckets via [calculateFromSystemDailyDetailed], rejecting
 *   adjacent-day buckets, never summing overlapping or duplicated records for the same package,
 *   detecting timezone-skewed bucket boundaries, and capping totals to the active reporting window.
 * - For custom `dayStartHour != 0` or explicit `EVENTS` fallback, reconstructs exact foreground
 *   intervals per activity instance (packageName + className + API 29+ instanceId) from
 *   `UsageStatsManager.queryEvents()`.
 * - Handles multi-window / split-screen overlapping visibility: resuming App B while App A is still
 *   open marks App A as superseded rather than erasing it. If App A later receives an explicit
 *   ACTIVITY_PAUSED or ACTIVITY_STOPPED, its full overlapping visibility interval is credited while
 *   merged interval unions guarantee zero double-counting of the daily total. If App A never closes
 *   (dropped ACTIVITY_PAUSED on a single-window switch), it closes conservatively at its superseded
 *   timestamp so unconfirmed duration is never invented.
 * - Handles real-world Android UsageEvents anomalies:
 *   - Deduplicates identical duplicate events (including non-adjacent duplicates at the same timestamp).
 *   - Orders out-of-order equal-timestamp lifecycle events deterministically.
 *   - Closes stale sessions on SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, and DEVICE_SHUTDOWN.
 *   - Discards unclosed pre-boot sessions on DEVICE_STARTUP (crash/battery loss without shutdown).
 *   - Discards stale pre-sleep sessions when SCREEN_INTERACTIVE arrives after a dropped screen-off,
 *     without discarding an active session on redundant duplicate SCREEN_INTERACTIVE broadcasts.
 *   - Closes previous foreground sessions when the default Home launcher resumes.
 *   - Handles empty-className package-level pause/stop events cleanly without leaking open activities.
 *   - Recovers short leading orphaned PAUSED/STOPPED events right after dayStartMs (never
 *     background LMK ACTIVITY_DESTROYED kills), while ignoring late spurious background pauses.
 *   - Peeks past windowEndMs on completed days to detect unclosed crash-before-midnight sessions
 *     and confirm split-screen apps that stayed open across midnight.
 * - Computes counted and all-apps totals from merged interval unions so overlapping intervals
 *   can never double-count or exceed the physical elapsed window.
 * - Sums strictly in milliseconds, keeping apps under 30 seconds in the total and rounding
 *   only once for display.
 * - Counts Build's own time like Digital Wellbeing (subject to [userExcludedPackages]);
 *   always excludes [alwaysExcludedPackages] (default home app and SystemUI).
 */
object ScreenTimeCalculator {

    const val LOOKBACK_MILLIS: Long = 12L * 60L * 60L * 1000L
    const val POST_WINDOW_PEEK_MILLIS: Long = 30L * 60L * 1000L
    const val MAX_BUCKET_TIMEZONE_DRIFT_MS: Long = 2L * 60L * 60L * 1000L

    private const val DEFAULT_DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
    private const val STALE_WAKE_THRESHOLD_MS: Long = 60_000L
    private const val ORPHAN_LEADING_CLOSE_MAX_MS: Long = 30L * 60L * 1000L
    private const val TRAILING_STOP_WINDOW_MS: Long = 5_000L
    private const val SYSTEM_UI_PACKAGE: String = "com.android.systemui"

    private data class TimeInterval(val startMs: Long, val endMs: Long)
    private data class ActivityKey(val className: String, val instanceId: Int)
    private data class PackageActivityId(val packageName: String, val className: String)
    private data class BucketDedupKey(
        val packageName: String,
        val firstTimeStampMs: Long,
        val lastTimeStampMs: Long,
        val totalTimeInForegroundMs: Long
    )

    /**
     * SYSTEM_DAILY is valid only when "Day starts at" is Midnight (0); otherwise falls back to EVENTS.
     */
    fun effectiveSource(
        configuredSource: ScreenTimeSource,
        dayStartHour: Int
    ): ScreenTimeSource {
        return if (configuredSource == ScreenTimeSource.SYSTEM_DAILY && dayStartHour == 0) {
            ScreenTimeSource.SYSTEM_DAILY
        } else {
            ScreenTimeSource.EVENTS
        }
    }

    /**
     * Aggregates UsageStatsManager.INTERVAL_DAILY buckets belonging to [[dayStartMs], [dayEndMs]).
     *
     * - Rejects neighboring-day buckets (yesterday's bucket ending at dayStartMs, tomorrow's bucket
     *   starting at/after dayEndMs, or straddling buckets whose majority lies outside the day).
     * - Resolves exact 50/50 straddling ties deterministically to the day containing [firstTimeStampMs]
     *   so a bucket is never dropped by both days or counted by both days.
     * - Never sums overlapping or duplicated buckets for the same package: strictly disjoint
     *   in-day sub-buckets (e.g. before/after a mid-day reboot split) are summed, while any
     *   overlapping or duplicate buckets collapse to the single authoritative maximum bucket.
     * - Caps per-package and total durations to the active reporting window `minOf(windowEndMs, dayEndMs) - dayStartMs`.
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

            // If an accepted daily bucket starts significantly before the current local dayStartMs
            // (beyond normal OEM rollover drift), it was created in a prior timezone and carries
            // hours of yesterday's usage across the new local midnight boundary.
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
                    // Never sum overlapping buckets for the same package: keep the authoritative
                    // maximum duration across the overlapping span and extend clusterEnd.
                    overlappingBucketsDeduplicated++
                    if (next.lastTimeStampMs > clusterEnd) {
                        clusterEnd = next.lastTimeStampMs
                    }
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
            // Exact 50/50 straddle: assign deterministically to the day where the bucket began.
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
        closeOpenSessionsAtWindowEnd: Boolean
    ): ScreenTimeResult = calculate(
        events = events,
        dayStartMs = dayStartMs,
        windowEndMs = windowEndMs,
        alwaysExcludedPackages = alwaysExcludedPackages,
        userExcludedPackages = userExcludedPackages,
        closeOpenSessionsAtWindowEnd = closeOpenSessionsAtWindowEnd,
        closeOnPause = false
    )

    fun calculate(
        events: List<RawUsageEvent>,
        dayStartMs: Long,
        windowEndMs: Long,
        alwaysExcludedPackages: Set<String>,
        userExcludedPackages: Set<String>,
        closeOpenSessionsAtWindowEnd: Boolean,
        closeOnPause: Boolean = true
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

        val orderedEvents = sortEventsDeterministically(events)

        val openActivitiesByPkg = HashMap<String, MutableSet<ActivityKey>>()
        val sessionStartByPkg = HashMap<String, Long>()
        // Tracks the earliest timestamp when another foreground package resumed while [pkg] was
        // still open. Preserves multi-window overlap when [pkg] later receives an explicit
        // PAUSED/STOPPED event, while preventing invented duration if its PAUSED was dropped.
        val supersededAtByPkg = HashMap<String, Long>()
        // Tracks recent ACTIVITY_PAUSED timestamps per (pkg, className) so a trailing
        // ACTIVITY_STOPPED / ACTIVITY_DESTROYED from Instance #1 does not prematurely close a
        // newly-resumed Instance #2 of the exact same Activity class (public SDK has no instanceId).
        val trailingPausedByActivity = HashMap<PackageActivityId, ArrayDeque<Long>>()
        val intervalsByPkg = HashMap<String, MutableList<TimeInterval>>()

        var seenAnyEvent = false
        var lastScreenInteractive: Boolean? = null
        var currentTs = Long.MIN_VALUE
        val seenAtCurrentTs = HashSet<RawUsageEvent>(4)
        var crashedBeforeWindowEnd = false
        var sawPostWindowNonBootLifecycle = false

        fun recordClippedInterval(pkg: String, startMs: Long, endMs: Long) {
            if (pkg.isBlank() || pkg in alwaysExcludedPackages) return
            val clippedStart = maxOf(startMs, dayStartMs)
            val clippedEnd = minOf(endMs, windowEndMs)
            if (clippedEnd > clippedStart) {
                intervalsByPkg.getOrPut(pkg) { ArrayList(4) }
                    .add(TimeInterval(clippedStart, clippedEnd))
            }
        }

        fun closePackageSession(pkg: String, atMs: Long, useSupersededIfPresent: Boolean) {
            openActivitiesByPkg.remove(pkg)
            val started = sessionStartByPkg.remove(pkg)
            val supersededAt = supersededAtByPkg.remove(pkg)
            if (started != null) {
                val effectiveEnd = if (useSupersededIfPresent && supersededAt != null) {
                    minOf(supersededAt, atMs)
                } else {
                    atMs
                }
                recordClippedInterval(pkg, started, effectiveEnd)
            }
        }

        fun closeAllOpenSessions(atMs: Long) {
            if (sessionStartByPkg.isEmpty()) {
                openActivitiesByPkg.clear()
                supersededAtByPkg.clear()
                return
            }
            for ((pkg, startMs) in sessionStartByPkg) {
                val supersededAt = supersededAtByPkg[pkg]
                val effectiveEnd = if (supersededAt != null) minOf(supersededAt, atMs) else atMs
                recordClippedInterval(pkg, startMs, effectiveEnd)
            }
            sessionStartByPkg.clear()
            openActivitiesByPkg.clear()
            supersededAtByPkg.clear()
        }

        fun markOtherOpenPackagesSuperseded(keepPkg: String, atMs: Long) {
            if (sessionStartByPkg.isEmpty()) return
            for (other in sessionStartByPkg.keys) {
                if (other != keepPkg && !supersededAtByPkg.containsKey(other)) {
                    supersededAtByPkg[other] = atMs
                }
            }
        }

        fun discardAllOpenSessions() {
            sessionStartByPkg.clear()
            openActivitiesByPkg.clear()
            supersededAtByPkg.clear()
            trailingPausedByActivity.clear()
        }

        fun consumeTrailingPauseIfMatches(pkg: String, className: String, ts: Long): Boolean {
            if (!closeOnPause || className.isEmpty()) return false
            val key = PackageActivityId(pkg, className)
            val queue = trailingPausedByActivity[key] ?: return false
            while (queue.isNotEmpty() && (ts - queue.first()) > TRAILING_STOP_WINDOW_MS) {
                queue.removeFirst()
            }
            if (queue.isEmpty()) {
                trailingPausedByActivity.remove(key)
                return false
            }
            val pauseTs = queue.first()
            val openSessionStart = sessionStartByPkg[pkg]
            val activeSet = openActivitiesByPkg[pkg]
            val hasNewerSameClassSession = openSessionStart != null &&
                openSessionStart >= pauseTs &&
                activeSet != null &&
                activeSet.any { it.className == className && it.instanceId == 0 }
            queue.removeFirst()
            if (queue.isEmpty()) {
                trailingPausedByActivity.remove(key)
            }
            return hasNewerSameClassSession
        }

        fun discardStaleOpenSessions(atMs: Long) {
            if (sessionStartByPkg.isEmpty()) return
            val stalePkgs = sessionStartByPkg.entries
                .filter { (_, startMs) -> (atMs - startMs) > STALE_WAKE_THRESHOLD_MS }
                .map { it.key }
            for (stale in stalePkgs) {
                sessionStartByPkg.remove(stale)
                openActivitiesByPkg.remove(stale)
                supersededAtByPkg.remove(stale)
            }
        }

        fun handleActivityClose(
            pkg: String,
            className: String,
            instanceId: Int,
            ts: Long,
            allowOrphanRecovery: Boolean,
            confirmsMultiWindowOverlap: Boolean
        ) {
            if (pkg.isBlank() || pkg in alwaysExcludedPackages) return
            val activeSet = openActivitiesByPkg[pkg]
            if (activeSet == null) {
                // Recover a short leading orphaned PAUSED/STOPPED right after dayStartMs when the
                // session started before lookback or its RESUMED event was dropped/evicted.
                // Never recover on background LMK ACTIVITY_DESTROYED kills.
                if (allowOrphanRecovery &&
                    !seenAnyEvent &&
                    ts > dayStartMs &&
                    (ts - dayStartMs) <= ORPHAN_LEADING_CLOSE_MAX_MS
                ) {
                    recordClippedInterval(pkg, dayStartMs, ts)
                }
                return
            }

            if (className.isEmpty() && instanceId == 0) {
                // Package-level pause/stop (empty className, no instanceId) closes the package cleanly.
                activeSet.clear()
            } else if (instanceId != 0) {
                val exact = ActivityKey(className, instanceId)
                val removedExact = activeSet.remove(exact)
                if (!removedExact) {
                    // Match by instanceId alone (if className was omitted on close) or by
                    // className with instanceId == 0 (mixed legacy/synthetic events).
                    val byInstance = activeSet.firstOrNull { it.instanceId == instanceId }
                    if (byInstance != null) {
                        activeSet.remove(byInstance)
                    } else if (className.isNotEmpty()) {
                        val legacyMatch = activeSet.firstOrNull {
                            it.instanceId == 0 && (it.className == className || it.className.isEmpty())
                        }
                        if (legacyMatch != null) {
                            activeSet.remove(legacyMatch)
                        }
                    }
                }
            } else {
                // API < 29 or synthetic event without instanceId: remove matching className entries.
                val removed = activeSet.removeAll { it.className == className }
                if (!removed && activeSet.size == 1 && activeSet.first().className.isEmpty()) {
                    activeSet.clear()
                }
            }

            if (activeSet.isEmpty()) {
                closePackageSession(
                    pkg = pkg,
                    atMs = ts,
                    useSupersededIfPresent = !confirmsMultiWindowOverlap
                )
            }
        }

        for (event in orderedEvents) {
            val ts = event.timestampMs
            // Deduplicate identical events at the same timestamp, even if non-adjacent.
            if (ts != currentTs) {
                currentTs = ts
                seenAtCurrentTs.clear()
            }
            if (!seenAtCurrentTs.add(event)) continue

            if (ts > windowEndMs) {
                // Post-window peek (used on completed past days):
                // 1. Detect a crash/power-loss before windowEndMs if DEVICE_STARTUP is the first
                //    non-boot lifecycle event after windowEndMs (even if SCREEN_INTERACTIVE or
                //    KEYGUARD_SHOWN logged immediately alongside boot).
                // 2. If a superseded multi-window package explicitly pauses/stops shortly after
                //    windowEndMs, confirm it remained open through windowEndMs.
                when (event.kind) {
                    UsageEventKind.DEVICE_STARTUP -> {
                        if (!sawPostWindowNonBootLifecycle) {
                            crashedBeforeWindowEnd = true
                        }
                        break
                    }
                    UsageEventKind.ACTIVITY_PAUSED,
                    UsageEventKind.ACTIVITY_STOPPED -> {
                        sawPostWindowNonBootLifecycle = true
                        if (supersededAtByPkg.containsKey(event.packageName)) {
                            supersededAtByPkg.remove(event.packageName)
                        }
                    }
                    UsageEventKind.ACTIVITY_RESUMED,
                    UsageEventKind.ACTIVITY_DESTROYED,
                    UsageEventKind.SCREEN_NON_INTERACTIVE,
                    UsageEventKind.DEVICE_SHUTDOWN -> {
                        sawPostWindowNonBootLifecycle = true
                    }
                    UsageEventKind.SCREEN_INTERACTIVE,
                    UsageEventKind.KEYGUARD_SHOWN,
                    UsageEventKind.KEYGUARD_HIDDEN -> {
                        // Can fire alongside DEVICE_STARTUP on boot; keep peeking within window.
                    }
                }
                continue
            }

            when (event.kind) {
                UsageEventKind.SCREEN_NON_INTERACTIVE,
                UsageEventKind.DEVICE_SHUTDOWN -> {
                    lastScreenInteractive = false
                    closeAllOpenSessions(ts)
                }

                UsageEventKind.KEYGUARD_SHOWN -> {
                    closeAllOpenSessions(ts)
                }

                UsageEventKind.DEVICE_STARTUP -> {
                    lastScreenInteractive = null
                    // Any session still open at boot means shutdown/crash was missed; never credit dead time.
                    discardAllOpenSessions()
                }

                UsageEventKind.SCREEN_INTERACTIVE -> {
                    // Only treat as wake-after-dropped-sleep if screen was not already known to be interactive.
                    if (lastScreenInteractive != true) {
                        discardStaleOpenSessions(ts)
                    }
                    lastScreenInteractive = true
                }

                UsageEventKind.KEYGUARD_HIDDEN -> {
                    // Unlocking after a dropped KEYGUARD_SHOWN: drop stale pre-lock open sessions.
                    discardStaleOpenSessions(ts)
                }

                UsageEventKind.ACTIVITY_RESUMED -> {
                    val pkg = event.packageName
                    if (pkg.isBlank()) {
                        seenAnyEvent = true
                        continue
                    }
                    if (pkg in alwaysExcludedPackages) {
                        // Returning to the Home launcher ends any previously open foreground app
                        // even if its ACTIVITY_PAUSED was dropped by the OS. SystemUI overlays
                        // (volume/status bar) do not automatically close the underlying app.
                        if (pkg != SYSTEM_UI_PACKAGE && closeOnPause) {
                            closeAllOpenSessions(ts)
                        }
                        seenAnyEvent = true
                        continue
                    }

                    // If [pkg] itself was previously marked superseded by another app and now
                    // resumes again without ever closing in between, its earlier pause was dropped:
                    // finalize that old session at its superseded timestamp before starting fresh.
                    if (supersededAtByPkg.containsKey(pkg)) {
                        closePackageSession(pkg, ts, useSupersededIfPresent = true)
                    }

                    // In foreground mode, mark other open packages as superseded instead of
                    // erasing them immediately so multi-window / split-screen overlapping apps
                    // retain exact per-app duration when their PAUSED/STOPPED arrives.
                    if (closeOnPause) {
                        markOtherOpenPackagesSuperseded(keepPkg = pkg, atMs = ts)
                    }

                    val activityKey = ActivityKey(event.className, event.instanceId)
                    val activeSet = openActivitiesByPkg.getOrPut(pkg) { HashSet() }
                    val wasEmpty = activeSet.isEmpty()
                    activeSet.add(activityKey)
                    if (wasEmpty && !sessionStartByPkg.containsKey(pkg)) {
                        sessionStartByPkg[pkg] = ts
                    }
                }

                UsageEventKind.ACTIVITY_PAUSED -> {
                    if (closeOnPause) {
                        val hadOpen = openActivitiesByPkg.containsKey(event.packageName)
                        handleActivityClose(
                            pkg = event.packageName,
                            className = event.className,
                            instanceId = event.instanceId,
                            ts = ts,
                            allowOrphanRecovery = true,
                            confirmsMultiWindowOverlap = true
                        )
                        if (hadOpen && event.instanceId == 0 && event.className.isNotEmpty() &&
                            event.packageName.isNotBlank() && event.packageName !in alwaysExcludedPackages
                        ) {
                            trailingPausedByActivity
                                .getOrPut(PackageActivityId(event.packageName, event.className)) { ArrayDeque(2) }
                                .addLast(ts)
                        }
                    }
                }

                UsageEventKind.ACTIVITY_STOPPED -> {
                    if (event.instanceId == 0 && consumeTrailingPauseIfMatches(event.packageName, event.className, ts)) {
                        seenAnyEvent = true
                        continue
                    }
                    handleActivityClose(
                        pkg = event.packageName,
                        className = event.className,
                        instanceId = event.instanceId,
                        ts = ts,
                        allowOrphanRecovery = true,
                        confirmsMultiWindowOverlap = true
                    )
                }

                UsageEventKind.ACTIVITY_DESTROYED -> {
                    if (event.instanceId == 0 && consumeTrailingPauseIfMatches(event.packageName, event.className, ts)) {
                        seenAnyEvent = true
                        continue
                    }
                    handleActivityClose(
                        pkg = event.packageName,
                        className = event.className,
                        instanceId = event.instanceId,
                        ts = ts,
                        allowOrphanRecovery = false,
                        confirmsMultiWindowOverlap = false
                    )
                }
            }

            seenAnyEvent = true
        }

        val shouldCloseAtWindowEnd = closeOpenSessionsAtWindowEnd && !crashedBeforeWindowEnd

        val activeAtWindowEnd = if (shouldCloseAtWindowEnd) {
            sessionStartByPkg.keys.filter { !supersededAtByPkg.containsKey(it) }.toSet()
        } else {
            emptySet()
        }

        for ((pkg, startMs) in sessionStartByPkg) {
            val supersededAt = supersededAtByPkg[pkg]
            if (supersededAt != null) {
                // Superseded package never received an explicit close event: credit only up to
                // the timestamp another app took over (never invent unconfirmed duration).
                if (!crashedBeforeWindowEnd || supersededAt < windowEndMs) {
                    recordClippedInterval(pkg, startMs, supersededAt)
                }
            } else if (shouldCloseAtWindowEnd) {
                recordClippedInterval(pkg, startMs, windowEndMs)
            }
        }

        val durationByPkg = HashMap<String, Long>(intervalsByPkg.size)
        val allIntervals = ArrayList<TimeInterval>()
        val countedIntervals = ArrayList<TimeInterval>()

        for ((pkg, rawIntervals) in intervalsByPkg) {
            val mergedPkg = mergeIntervals(rawIntervals)
            val pkgTotal = sumIntervals(mergedPkg).coerceAtMost(windowSpanMs)
            if (pkgTotal > 0L) {
                durationByPkg[pkg] = pkgTotal
                allIntervals.addAll(mergedPkg)
                if (pkg !in userExcludedPackages) {
                    countedIntervals.addAll(mergedPkg)
                }
            }
        }

        val allTotalMs = sumIntervals(mergeIntervals(allIntervals)).coerceAtMost(windowSpanMs)
        val countedTotalMs = sumIntervals(mergeIntervals(countedIntervals)).coerceAtMost(windowSpanMs)

        return ScreenTimeResult(
            durationMillisByPackage = durationByPkg,
            countedTotalMillis = countedTotalMs,
            allAppsTotalMillis = allTotalMs,
            activeForegroundPackages = activeAtWindowEnd
        )
    }

    private fun mergeIntervals(intervals: List<TimeInterval>): List<TimeInterval> {
        if (intervals.size <= 1) return intervals
        val sorted = intervals.sortedWith(compareBy<TimeInterval> { it.startMs }.thenBy { it.endMs })
        val merged = ArrayList<TimeInterval>(sorted.size)
        var curStart = sorted[0].startMs
        var curEnd = sorted[0].endMs
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.startMs <= curEnd) {
                if (next.endMs > curEnd) {
                    curEnd = next.endMs
                }
            } else {
                merged.add(TimeInterval(curStart, curEnd))
                curStart = next.startMs
                curEnd = next.endMs
            }
        }
        merged.add(TimeInterval(curStart, curEnd))
        return merged
    }

    private fun sumIntervals(intervals: List<TimeInterval>): Long {
        var total = 0L
        for (iv in intervals) {
            val delta = iv.endMs - iv.startMs
            if (delta > 0L) total += delta
        }
        return total
    }

    /**
     * Preserves OS emission order when events are already monotonically non-decreasing by timestamp
     * (except ensuring DEVICE_STARTUP / wake events never sort after ACTIVITY_RESUMED at the exact
     * same millisecond). When events arrive out of order, sorts by timestamp with a causal
     * tie-breaker so closures/boot/wake precede resumes at equal timestamps.
     */
    private fun sortEventsDeterministically(events: List<RawUsageEvent>): List<RawUsageEvent> {
        if (events.size <= 1) return events
        if (isAlreadyChronological(events)) return events
        return events.sortedWith(
            compareBy<RawUsageEvent> { it.timestampMs }
                .thenBy { equalTimestampOrder(it.kind) }
        )
    }

    private fun isAlreadyChronological(events: List<RawUsageEvent>): Boolean {
        for (i in 1 until events.size) {
            val prev = events[i - 1]
            val cur = events[i]
            if (cur.timestampMs < prev.timestampMs) return false
            if (cur.timestampMs == prev.timestampMs &&
                prev.kind == UsageEventKind.ACTIVITY_RESUMED &&
                (cur.kind == UsageEventKind.DEVICE_STARTUP ||
                    cur.kind == UsageEventKind.SCREEN_INTERACTIVE ||
                    cur.kind == UsageEventKind.KEYGUARD_HIDDEN)
            ) {
                return false
            }
        }
        return true
    }

    private fun equalTimestampOrder(kind: UsageEventKind): Int = when (kind) {
        UsageEventKind.ACTIVITY_PAUSED -> 0
        UsageEventKind.ACTIVITY_STOPPED -> 1
        UsageEventKind.ACTIVITY_DESTROYED -> 2
        UsageEventKind.SCREEN_NON_INTERACTIVE -> 3
        UsageEventKind.KEYGUARD_SHOWN -> 4
        UsageEventKind.DEVICE_SHUTDOWN -> 5
        UsageEventKind.DEVICE_STARTUP -> 6
        UsageEventKind.SCREEN_INTERACTIVE -> 7
        UsageEventKind.KEYGUARD_HIDDEN -> 8
        UsageEventKind.ACTIVITY_RESUMED -> 9
    }
}
