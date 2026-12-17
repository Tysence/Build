package com.example.data.usage

import com.example.domain.IsleDate
import java.security.MessageDigest
import java.util.Calendar
import java.util.TimeZone

/**
 * Source that opened a package-level foreground session interval.
 * Used as part of the deterministic [ReconstructedUsageSession.sessionId].
 */
enum class SessionStartSource {
    ACTIVITY_RESUMED,
    KEYGUARD_UNLOCK,
    SCREEN_WAKE,
    DAY_BOUNDARY_SPLIT
}

/**
 * Explicit boundary event that closed a package-level foreground session interval.
 */
enum class SessionCloseSource {
    ACTIVITY_PAUSED,
    ACTIVITY_STOPPED,
    ACTIVITY_DESTROYED,
    SCREEN_NON_INTERACTIVE,
    KEYGUARD_SHOWN,
    DEVICE_SHUTDOWN,
    LAUNCHER_RESUMED,
    SINGLE_WINDOW_SWITCH,
    DAY_BOUNDARY_SPLIT
}

/**
 * Immutable, explicitly closed package foreground interval reconstructed from UsageEvents.
 *
 * Privacy guarantee: Activity class names are used strictly transiently in memory during
 * reconstruction and are never included in this persisted ledger record.
 */
data class ReconstructedUsageSession(
    val sessionId: String,
    val packageName: String,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val localDate: String,
    val durationMs: Long,
    val isFinalized: Boolean,
    val isMultiWindowOverlap: Boolean,
    val startSource: SessionStartSource,
    val closeSource: SessionCloseSource
)

/**
 * Merged, non-overlapping device-level screen-on interval derived from the mathematical union
 * of counted [ReconstructedUsageSession]s for a single [localDate].
 */
data class MergedScreenInterval(
    val intervalId: String,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val localDate: String,
    val durationMs: Long
)

/**
 * Ephemeral in-memory representation of a package currently open at the end of the event stream.
 * NEVER persisted as a finalized Room record.
 */
data class OpenInFlightSession(
    val packageName: String,
    val openSinceUtcMs: Long,
    val startSource: SessionStartSource,
    val isFlaggedUnconfirmed: Boolean
)

/**
 * Configuration governing deterministic session reconstruction.
 */
data class ReconstructionConfig(
    val apiLevel: Int = 35,
    val alwaysExcludedPackages: Set<String> = setOf("com.android.systemui", "android"),
    val launcherPackages: Set<String> = emptySet(),
    val dayStartHour: Int = 0,
    val timeZone: TimeZone = TimeZone.getDefault(),
    val nowUtcMs: Long = Long.MAX_VALUE,
    val lateArrivalBufferMs: Long = DEFAULT_LATE_ARRIVAL_BUFFER_MS,
    val maxUnconfirmedOpenSessionMs: Long = DEFAULT_MAX_UNCONFIRMED_OPEN_MS,
    val maxCleanShutdownGapMs: Long = DEFAULT_MAX_CLEAN_SHUTDOWN_GAP_MS
) {
    val supportsMultiResume: Boolean get() = apiLevel >= 29
    val hasScreenAndKeyguardEvents: Boolean get() = apiLevel >= 28
    val safeDayStartHour: Int get() = dayStartHour.coerceIn(0, 6)

    companion object {
        const val DEFAULT_LATE_ARRIVAL_BUFFER_MS: Long = 5_000L
        const val DEFAULT_MAX_UNCONFIRMED_OPEN_MS: Long = 5L * 60L * 60L * 1000L
        const val DEFAULT_MAX_CLEAN_SHUTDOWN_GAP_MS: Long = 30L * 60L * 1000L
    }
}

/**
 * Complete deterministic output of [SessionReconstructionEngine.reconstruct].
 */
data class ReconstructionResult(
    val closedSessions: List<ReconstructedUsageSession>,
    val mergedScreenIntervals: List<MergedScreenInterval>,
    val openSessions: List<OpenInFlightSession>,
    val isDeviceUsableAtEnd: Boolean,
    val isScreenInteractiveAtEnd: Boolean,
    val isKeyguardLockedAtEnd: Boolean,
    val lastProcessedEventUtcMs: Long?,
    val lastDeviceBoundaryUtcMs: Long?,
    val discardedUnclosedOnStartupCount: Int,
    val ignoredOrphanCloseCount: Int,
    val duplicateEventsSkippedCount: Int
)

/**
 * Pure-Kotlin, stateless-input / deterministic-output session reconstruction engine.
 *
 * Implements the event-sourced state machine over Android UsageEvents:
 * - Tracks active `(packageName, className)` components in memory so overlapping activity transitions
 *   within one package never double-count and Android 10+ (API 29+) multi-resume / split-screen /
 *   floating windows accumulate concurrently without erroneously closing sibling packages.
 * - Gates all foreground accumulation strictly on `isScreenInteractive && !isKeyguardLocked`.
 * - Closes counted sessions immediately on `SCREEN_NON_INTERACTIVE`, `KEYGUARD_SHOWN`, or clean
 *   `DEVICE_SHUTDOWN`; hard-resets and discards unclosed intervals on `DEVICE_STARTUP`.
 * - Uses `ACTIVITY_STOPPED` as fallback closer when `ACTIVITY_PAUSED` is dropped (with trailing
 *   pause protection so Instance #1's stop never kills newly-resumed Instance #2).
 * - Never fabricates durations on orphan `PAUSED`/`STOPPED` events or powered-off intervals.
 * - Splits every closed session at exact local-timezone day boundaries (midnight or custom
 *   `dayStartHour`), handling 23h/25h DST transitions accurately using UTC epoch timestamps.
 * - Computes total device screen time strictly via O(n log n) interval-union sweeps.
 */
object SessionReconstructionEngine {

    const val MANDATORY_LOOKBACK_MS: Long = 24L * 60L * 60L * 1000L
    const val REINGESTION_OVERLAP_MS: Long = 60_000L
    private const val SYSTEM_UI_PACKAGE: String = "com.android.systemui"
    private const val ANDROID_SYSTEM_PACKAGE: String = "android"
    private const val TRAILING_PAUSE_WINDOW_MS: Long = 5_000L
    private const val STALE_WAKE_THRESHOLD_MS: Long = 30L * 60_000L

    private data class ComponentKey(
        val packageName: String,
        val className: String,
        val instanceId: Int
    )

    private data class PackageActivityId(
        val packageName: String,
        val className: String
    )

    private data class OpenComponentRecord(
        val resumedAtUtcMs: Long
    )

    private data class OpenPackageSpan(
        val startUtcMs: Long,
        val startSource: SessionStartSource,
        var lastConfirmedEventUtcMs: Long
    )

    private data class RawClosedSpan(
        val packageName: String,
        val startUtcMs: Long,
        val endUtcMs: Long,
        val startSource: SessionStartSource,
        val closeSource: SessionCloseSource
    )

    /**
     * Deterministically reconstructs closed sessions, merged device screen intervals, and
     * ephemeral open sessions from a raw list of [RawUsageEvent]s.
     */
    fun reconstruct(
        events: List<RawUsageEvent>,
        config: ReconstructionConfig = ReconstructionConfig(),
        closeOnPause: Boolean = true
    ): ReconstructionResult {
        if (events.isEmpty()) {
            return ReconstructionResult(
                closedSessions = emptyList(),
                mergedScreenIntervals = emptyList(),
                openSessions = emptyList(),
                isDeviceUsableAtEnd = true,
                isScreenInteractiveAtEnd = true,
                isKeyguardLockedAtEnd = false,
                lastProcessedEventUtcMs = null,
                lastDeviceBoundaryUtcMs = null,
                discardedUnclosedOnStartupCount = 0,
                ignoredOrphanCloseCount = 0,
                duplicateEventsSkippedCount = 0
            )
        }

        val orderedEvents = sortEventsDeterministically(events)
        val effectiveAlwaysExcluded = buildSet {
            addAll(config.alwaysExcludedPackages)
            addAll(config.launcherPackages)
            add(SYSTEM_UI_PACKAGE)
            add(ANDROID_SYSTEM_PACKAGE)
        }

        var isScreenInteractive = true
        var isKeyguardLocked = false
        var screenStateObserved = false
        var keyguardStateObserved = false

        val activeComponents = LinkedHashMap<ComponentKey, OpenComponentRecord>()
        val packageOpenSince = LinkedHashMap<String, OpenPackageSpan>()
        val trailingPausedByActivity = HashMap<PackageActivityId, ArrayDeque<Long>>()
        val rawClosedSpans = ArrayList<RawClosedSpan>(64)

        var lastProcessedTs: Long? = null
        var lastDeviceBoundaryTs: Long? = null
        var discardedOnStartup = 0
        var ignoredOrphanCloses = 0
        var duplicateSkipped = 0
        var postBootAwaitingSignal = false

        var currentDedupTs = Long.MIN_VALUE
        val seenAtCurrentTs = HashSet<RawUsageEvent>(4)

        fun isDeviceUsable(): Boolean = isScreenInteractive && !isKeyguardLocked

        fun closePackageSpan(pkg: String, atUtcMs: Long, closeSource: SessionCloseSource) {
            val span = packageOpenSince.remove(pkg) ?: return
            if (atUtcMs > span.startUtcMs && pkg.isNotBlank() && pkg !in effectiveAlwaysExcluded) {
                rawClosedSpans.add(
                    RawClosedSpan(
                        packageName = pkg,
                        startUtcMs = span.startUtcMs,
                        endUtcMs = atUtcMs,
                        startSource = span.startSource,
                        closeSource = closeSource
                    )
                )
            }
        }

        fun closeAllPackageSpans(atUtcMs: Long, closeSource: SessionCloseSource) {
            if (packageOpenSince.isEmpty()) return
            val keys = packageOpenSince.keys.toList()
            for (pkg in keys) {
                closePackageSpan(pkg, atUtcMs, closeSource)
            }
        }

        fun openHeldComponentsAt(atUtcMs: Long, startSource: SessionStartSource) {
            if (!isDeviceUsable() || activeComponents.isEmpty()) return
            for (key in activeComponents.keys) {
                val pkg = key.packageName
                if (pkg.isBlank() || pkg in effectiveAlwaysExcluded) continue
                if (!packageOpenSince.containsKey(pkg)) {
                    packageOpenSince[pkg] = OpenPackageSpan(
                        startUtcMs = atUtcMs,
                        startSource = startSource,
                        lastConfirmedEventUtcMs = atUtcMs
                    )
                }
            }
        }

        fun hasActiveComponentsForPackage(pkg: String): Boolean {
            return activeComponents.keys.any { it.packageName == pkg }
        }

        fun removeComponentsForPackage(pkg: String) {
            val iter = activeComponents.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().packageName == pkg) {
                    iter.remove()
                }
            }
        }

        fun discardStaleOpenState(atUtcMs: Long) {
            if (packageOpenSince.isEmpty() && activeComponents.isEmpty()) return
            val stalePkgs = packageOpenSince.entries
                .filter { (_, span) -> (atUtcMs - span.lastConfirmedEventUtcMs) > STALE_WAKE_THRESHOLD_MS }
                .map { it.key }
            for (pkg in stalePkgs) {
                packageOpenSince.remove(pkg)
                removeComponentsForPackage(pkg)
            }
        }

        fun consumeTrailingPauseIfMatches(pkg: String, className: String, ts: Long): Boolean {
            if (!closeOnPause || className.isEmpty()) return false
            val id = PackageActivityId(pkg, className)
            val queue = trailingPausedByActivity[id] ?: return false
            while (queue.isNotEmpty() && (ts - queue.first()) > TRAILING_PAUSE_WINDOW_MS) {
                queue.removeFirst()
            }
            if (queue.isEmpty()) {
                trailingPausedByActivity.remove(id)
                return false
            }
            val pauseTs = queue.first()
            val newerSameClassOpen = activeComponents.entries.any { (k, rec) ->
                k.packageName == pkg &&
                    k.className == className &&
                    k.instanceId == 0 &&
                    rec.resumedAtUtcMs >= pauseTs
            }
            queue.removeFirst()
            if (queue.isEmpty()) {
                trailingPausedByActivity.remove(id)
            }
            return newerSameClassOpen
        }

        fun handleComponentClose(
            pkg: String,
            className: String,
            instanceId: Int,
            ts: Long,
            closeSource: SessionCloseSource
        ): Boolean {
            if (pkg.isBlank() || pkg in effectiveAlwaysExcluded) return false

            var matched = false
            if (className.isEmpty() && instanceId == 0) {
                val hadAny = hasActiveComponentsForPackage(pkg)
                if (hadAny) {
                    removeComponentsForPackage(pkg)
                    matched = true
                }
            } else if (instanceId != 0) {
                val exact = ComponentKey(pkg, className, instanceId)
                if (activeComponents.remove(exact) != null) {
                    matched = true
                } else {
                    val byInstance = activeComponents.keys.firstOrNull {
                        it.packageName == pkg && it.instanceId == instanceId
                    }
                    if (byInstance != null) {
                        activeComponents.remove(byInstance)
                        matched = true
                    } else if (className.isNotEmpty()) {
                        val legacyMatch = activeComponents.keys.firstOrNull {
                            it.packageName == pkg && it.instanceId == 0 &&
                                (it.className == className || it.className.isEmpty())
                        }
                        if (legacyMatch != null) {
                            activeComponents.remove(legacyMatch)
                            matched = true
                        }
                    }
                }
            } else {
                val matchingKeys = activeComponents.keys.filter {
                    it.packageName == pkg && it.className == className
                }
                if (matchingKeys.isNotEmpty()) {
                    matchingKeys.forEach { activeComponents.remove(it) }
                    matched = true
                } else {
                    val singleEmpty = activeComponents.keys.filter { it.packageName == pkg }
                    if (singleEmpty.size == 1 && singleEmpty[0].className.isEmpty()) {
                        activeComponents.remove(singleEmpty[0])
                        matched = true
                    }
                }
            }

            if (!matched) {
                // Orphan PAUSED/STOPPED/DESTROYED with no matching open RESUMED:
                // NEVER fabricate a start time. Ignore cleanly.
                ignoredOrphanCloses++
                return false
            }

            if (!hasActiveComponentsForPackage(pkg)) {
                closePackageSpan(pkg, ts, closeSource)
            } else {
                packageOpenSince[pkg]?.lastConfirmedEventUtcMs = ts
            }
            return true
        }

        for (event in orderedEvents) {
            val ts = event.timestampMs
            if (ts != currentDedupTs) {
                currentDedupTs = ts
                seenAtCurrentTs.clear()
            }
            if (!seenAtCurrentTs.add(event)) {
                duplicateSkipped++
                continue
            }
            lastProcessedTs = ts

            when (event.kind) {
                UsageEventKind.SCREEN_NON_INTERACTIVE -> {
                    screenStateObserved = true
                    postBootAwaitingSignal = false
                    isScreenInteractive = false
                    lastDeviceBoundaryTs = ts
                    closeAllPackageSpans(ts, SessionCloseSource.SCREEN_NON_INTERACTIVE)
                    activeComponents.clear()
                }

                UsageEventKind.KEYGUARD_SHOWN -> {
                    keyguardStateObserved = true
                    postBootAwaitingSignal = false
                    isKeyguardLocked = true
                    lastDeviceBoundaryTs = ts
                    closeAllPackageSpans(ts, SessionCloseSource.KEYGUARD_SHOWN)
                    activeComponents.clear()
                }

                UsageEventKind.SCREEN_INTERACTIVE -> {
                    val wasInteractive = isScreenInteractive
                    screenStateObserved = true
                    postBootAwaitingSignal = false
                    isScreenInteractive = true
                    if (wasInteractive) {
                        // SCREEN_INTERACTIVE while already interactive indicates a dropped
                        // SCREEN_NON_INTERACTIVE: discard stale unconfirmed sessions.
                        discardStaleOpenState(ts)
                    }
                    if (isDeviceUsable()) {
                        openHeldComponentsAt(ts, SessionStartSource.SCREEN_WAKE)
                    }
                }

                UsageEventKind.KEYGUARD_HIDDEN -> {
                    keyguardStateObserved = true
                    postBootAwaitingSignal = false
                    val wasLocked = isKeyguardLocked
                    isKeyguardLocked = false
                    if (!wasLocked) {
                        // Unlocking while already marked unlocked indicates a missed KEYGUARD_SHOWN:
                        // discard stale pre-lock open sessions.
                        discardStaleOpenState(ts)
                    }
                    if (isDeviceUsable()) {
                        openHeldComponentsAt(ts, SessionStartSource.KEYGUARD_UNLOCK)
                    }
                }

                UsageEventKind.DEVICE_SHUTDOWN -> {
                    lastDeviceBoundaryTs = ts
                    // Close bounded clean sessions if device was actively usable at shutdown;
                    // drop stale dangling entries rather than trusting an unbounded gap.
                    val keys = packageOpenSince.keys.toList()
                    for (pkg in keys) {
                        val span = packageOpenSince[pkg] ?: continue
                        val gap = ts - span.lastConfirmedEventUtcMs
                        if (isDeviceUsable() && gap in 0L..config.maxCleanShutdownGapMs) {
                            closePackageSpan(pkg, ts, SessionCloseSource.DEVICE_SHUTDOWN)
                        } else {
                            packageOpenSince.remove(pkg)
                        }
                    }
                    activeComponents.clear()
                    trailingPausedByActivity.clear()
                    isScreenInteractive = false
                    isKeyguardLocked = true
                    screenStateObserved = true
                    keyguardStateObserved = true
                    postBootAwaitingSignal = false
                }

                UsageEventKind.DEVICE_STARTUP -> {
                    // Per AOSP UsageEvents spec: hard-reset state machine and discard any session
                    // left open before DEVICE_STARTUP (crash/battery loss without shutdown/pause).
                    lastDeviceBoundaryTs = ts
                    discardedOnStartup += packageOpenSince.size
                    packageOpenSince.clear()
                    activeComponents.clear()
                    trailingPausedByActivity.clear()
                    isScreenInteractive = false
                    isKeyguardLocked = true
                    screenStateObserved = true
                    keyguardStateObserved = true
                    postBootAwaitingSignal = true
                }

                UsageEventKind.ACTIVITY_RESUMED -> {
                    val pkg = event.packageName
                    if (pkg.isBlank()) continue

                    if (pkg in effectiveAlwaysExcluded) {
                        // Returning to the Home launcher closes previously active foreground apps
                        // even if an app's ACTIVITY_PAUSED was dropped. SystemUI overlays (volume,
                        // quick settings) do not close the underlying app by themselves.
                        val isLauncher = pkg in config.launcherPackages ||
                            (pkg != SYSTEM_UI_PACKAGE && pkg != ANDROID_SYSTEM_PACKAGE)
                        if (isLauncher && closeOnPause) {
                            closeAllPackageSpans(ts, SessionCloseSource.LAUNCHER_RESUMED)
                            activeComponents.clear()
                        }
                        continue
                    }

                    // If a device has no secure lock screen (Swipe/None) or runs API <= 27 where
                    // SCREEN_INTERACTIVE/KEYGUARD_HIDDEN are not emitted after DEVICE_STARTUP,
                    // a normal user app ACTIVITY_RESUMED with no intervening KEYGUARD_SHOWN
                    // indicates the device is interactively unlocked.
                    if (postBootAwaitingSignal) {
                        isScreenInteractive = true
                        isKeyguardLocked = false
                        postBootAwaitingSignal = false
                    }

                    // On API 28 and below (no multi-resume), a new package resuming implicitly
                    // closes any prior package whose MOVE_TO_BACKGROUND was dropped.
                    if (!config.supportsMultiResume && closeOnPause) {
                        val otherPkgs = packageOpenSince.keys.filter { it != pkg }
                        for (other in otherPkgs) {
                            closePackageSpan(other, ts, SessionCloseSource.SINGLE_WINDOW_SWITCH)
                            removeComponentsForPackage(other)
                        }
                        val staleComponentPkgs = activeComponents.keys
                            .map { it.packageName }
                            .filter { it != pkg }
                            .distinct()
                        for (other in staleComponentPkgs) {
                            removeComponentsForPackage(other)
                        }
                    }

                    val compKey = ComponentKey(pkg, event.className, event.instanceId)
                    // Ignore duplicate consecutive ACTIVITY_RESUMED for the exact same component:
                    // preserve the original start timestamp (never overwrite/truncate).
                    if (!activeComponents.containsKey(compKey)) {
                        activeComponents[compKey] = OpenComponentRecord(resumedAtUtcMs = ts)
                    } else {
                        duplicateSkipped++
                    }

                    if (isDeviceUsable()) {
                        val existingSpan = packageOpenSince[pkg]
                        if (existingSpan == null) {
                            packageOpenSince[pkg] = OpenPackageSpan(
                                startUtcMs = ts,
                                startSource = SessionStartSource.ACTIVITY_RESUMED,
                                lastConfirmedEventUtcMs = ts
                            )
                        } else {
                            existingSpan.lastConfirmedEventUtcMs = ts
                        }
                    }
                    // If locked or screen-off, component is held in activeComponents without
                    // starting a counted packageOpenSince span until KEYGUARD_HIDDEN / SCREEN_WAKE.
                }

                UsageEventKind.ACTIVITY_PAUSED -> {
                    if (!closeOnPause) continue
                    val closed = handleComponentClose(
                        pkg = event.packageName,
                        className = event.className,
                        instanceId = event.instanceId,
                        ts = ts,
                        closeSource = SessionCloseSource.ACTIVITY_PAUSED
                    )
                    if (closed && event.instanceId == 0 && event.className.isNotEmpty() &&
                        event.packageName.isNotBlank() && event.packageName !in effectiveAlwaysExcluded
                    ) {
                        trailingPausedByActivity
                            .getOrPut(PackageActivityId(event.packageName, event.className)) { ArrayDeque(2) }
                            .addLast(ts)
                    }
                }

                UsageEventKind.ACTIVITY_STOPPED -> {
                    if (event.instanceId == 0 && consumeTrailingPauseIfMatches(event.packageName, event.className, ts)) {
                        continue
                    }
                    handleComponentClose(
                        pkg = event.packageName,
                        className = event.className,
                        instanceId = event.instanceId,
                        ts = ts,
                        closeSource = SessionCloseSource.ACTIVITY_STOPPED
                    )
                }

                UsageEventKind.ACTIVITY_DESTROYED -> {
                    if (event.instanceId == 0 && consumeTrailingPauseIfMatches(event.packageName, event.className, ts)) {
                        continue
                    }
                    handleComponentClose(
                        pkg = event.packageName,
                        className = event.className,
                        instanceId = event.instanceId,
                        ts = ts,
                        closeSource = SessionCloseSource.ACTIVITY_DESTROYED
                    )
                }
            }
        }

        // Split all closed spans at exact local-day boundaries (midnight or custom dayStartHour)
        // and flag multi-window overlaps across distinct packages.
        val splitClosed = ArrayList<ReconstructedUsageSession>(rawClosedSpans.size + 8)
        for (span in rawClosedSpans) {
            splitSpanByLocalDay(
                span = span,
                dayStartHour = config.safeDayStartHour,
                timeZone = config.timeZone,
                nowUtcMs = config.nowUtcMs,
                lateArrivalBufferMs = config.lateArrivalBufferMs,
                out = splitClosed
            )
        }

        val withOverlapFlags = annotateMultiWindowOverlaps(splitClosed)
        val mergedIntervals = computeMergedScreenIntervals(withOverlapFlags)

        // Ephemeral open sessions (NEVER marked finalized; never persisted as closed ledger rows).
        val openSessions = if (isDeviceUsable()) {
            packageOpenSince.entries.map { (pkg, span) ->
                val elapsed = if (config.nowUtcMs != Long.MAX_VALUE) {
                    (config.nowUtcMs - span.lastConfirmedEventUtcMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                OpenInFlightSession(
                    packageName = pkg,
                    openSinceUtcMs = span.startUtcMs,
                    startSource = span.startSource,
                    isFlaggedUnconfirmed = elapsed > config.maxUnconfirmedOpenSessionMs
                )
            }
        } else {
            emptyList()
        }

        return ReconstructionResult(
            closedSessions = withOverlapFlags,
            mergedScreenIntervals = mergedIntervals,
            openSessions = openSessions,
            isDeviceUsableAtEnd = isDeviceUsable(),
            isScreenInteractiveAtEnd = isScreenInteractive,
            isKeyguardLockedAtEnd = isKeyguardLocked,
            lastProcessedEventUtcMs = lastProcessedTs,
            lastDeviceBoundaryUtcMs = lastDeviceBoundaryTs,
            discardedUnclosedOnStartupCount = discardedOnStartup,
            ignoredOrphanCloseCount = ignoredOrphanCloses,
            duplicateEventsSkippedCount = duplicateSkipped
        )
    }

    /**
     * Splits a single UTC interval [startUtcMs, endUtcMs) cleanly across exact local day boundaries
     * in [timeZone] (handling 23-hour spring-forward and 25-hour fall-back DST transitions and
     * multi-day spans).
     */
    private fun splitSpanByLocalDay(
        span: RawClosedSpan,
        dayStartHour: Int,
        timeZone: TimeZone,
        nowUtcMs: Long,
        lateArrivalBufferMs: Long,
        out: MutableList<ReconstructedUsageSession>
    ) {
        if (span.endUtcMs <= span.startUtcMs) return
        var cursorMs = span.startUtcMs
        var isFirstSegment = true

        while (cursorMs < span.endUtcMs) {
            val logicalDate = logicalDateForUtc(cursorMs, dayStartHour, timeZone)
            val (_, nextBoundaryMs) = logicalDate.dayWindowMillis(dayStartHour, timeZone)
            val safeNextBoundaryMs = if (nextBoundaryMs > cursorMs) {
                nextBoundaryMs
            } else {
                // Defensive guard against anomalous calendar edge cases: advance 1h past cursor
                cursorMs + 3_600_000L
            }
            val segEndMs = minOf(span.endUtcMs, safeNextBoundaryMs)
            val durationMs = segEndMs - cursorMs
            if (durationMs > 0L) {
                val segStartSource = if (isFirstSegment) span.startSource else SessionStartSource.DAY_BOUNDARY_SPLIT
                val segCloseSource = if (segEndMs == span.endUtcMs) span.closeSource else SessionCloseSource.DAY_BOUNDARY_SPLIT
                val localDateIso = logicalDate.toIso()
                val finalized = nowUtcMs != Long.MAX_VALUE && segEndMs <= (nowUtcMs - lateArrivalBufferMs)
                out.add(
                    ReconstructedUsageSession(
                        sessionId = deterministicSessionId(
                            packageName = span.packageName,
                            startUtcMs = cursorMs,
                            startSource = segStartSource,
                            localDate = localDateIso
                        ),
                        packageName = span.packageName,
                        startUtcMs = cursorMs,
                        endUtcMs = segEndMs,
                        localDate = localDateIso,
                        durationMs = durationMs,
                        isFinalized = finalized,
                        isMultiWindowOverlap = false,
                        startSource = segStartSource,
                        closeSource = segCloseSource
                    )
                )
            }
            cursorMs = segEndMs
            isFirstSegment = false
        }
    }

    /**
     * Marks `isMultiWindowOverlap = true` on any session whose UTC interval overlaps with a
     * session belonging to a different package.
     */
    private fun annotateMultiWindowOverlaps(
        sessions: List<ReconstructedUsageSession>
    ): List<ReconstructedUsageSession> {
        if (sessions.size <= 1) return sessions
        val indexed = sessions.withIndex().sortedWith(
            compareBy<IndexedValue<ReconstructedUsageSession>> { it.value.startUtcMs }
                .thenBy { it.value.endUtcMs }
        )
        val overlapFlags = BooleanArray(sessions.size)
        for (i in indexed.indices) {
            val a = indexed[i]
            var j = i + 1
            while (j < indexed.size && indexed[j].value.startUtcMs < a.value.endUtcMs) {
                val b = indexed[j]
                if (a.value.packageName != b.value.packageName) {
                    overlapFlags[a.index] = true
                    overlapFlags[b.index] = true
                }
                j++
            }
        }
        return sessions.mapIndexed { idx, s ->
            if (overlapFlags[idx]) s.copy(isMultiWindowOverlap = true) else s
        }
    }

    /**
     * Computes merged, non-overlapping device-level intervals per [localDate] using an O(n log n)
     * interval-union sweep. Guarantees total device screen time never exceeds the mathematical union
     * of counted intervals (even during split-screen or floating windows).
     */
    fun computeMergedScreenIntervals(
        sessions: List<ReconstructedUsageSession>,
        excludedPackages: Set<String> = emptySet()
    ): List<MergedScreenInterval> {
        val filtered = if (excludedPackages.isEmpty()) {
            sessions
        } else {
            sessions.filter { it.packageName !in excludedPackages }
        }
        if (filtered.isEmpty()) return emptyList()

        val byDate = filtered.groupBy { it.localDate }
        val result = ArrayList<MergedScreenInterval>(filtered.size)

        for ((dateIso, daySessions) in byDate) {
            val sorted = daySessions.sortedWith(
                compareBy<ReconstructedUsageSession> { it.startUtcMs }.thenBy { it.endUtcMs }
            )
            var curStart = sorted[0].startUtcMs
            var curEnd = sorted[0].endUtcMs
            for (i in 1 until sorted.size) {
                val next = sorted[i]
                if (next.startUtcMs <= curEnd) {
                    if (next.endUtcMs > curEnd) curEnd = next.endUtcMs
                } else {
                    if (curEnd > curStart) {
                        result.add(
                            MergedScreenInterval(
                                intervalId = deterministicIntervalId(dateIso, curStart, curEnd),
                                startUtcMs = curStart,
                                endUtcMs = curEnd,
                                localDate = dateIso,
                                durationMs = curEnd - curStart
                            )
                        )
                    }
                    curStart = next.startUtcMs
                    curEnd = next.endUtcMs
                }
            }
            if (curEnd > curStart) {
                result.add(
                    MergedScreenInterval(
                        intervalId = deterministicIntervalId(dateIso, curStart, curEnd),
                        startUtcMs = curStart,
                        endUtcMs = curEnd,
                        localDate = dateIso,
                        durationMs = curEnd - curStart
                    )
                )
            }
        }
        return result.sortedWith(compareBy<MergedScreenInterval> { it.startUtcMs }.thenBy { it.endUtcMs })
    }

    /**
     * Computes unioned per-package durations and unioned total device screen time from a list of
     * intervals/sessions (guaranteeing overlapping intervals within a package or across packages
     * are never double-counted).
     */
    fun aggregateDayTotals(
        sessions: List<ReconstructedUsageSession>,
        userExcludedPackages: Set<String>,
        maxSpanMs: Long = Long.MAX_VALUE
    ): Pair<Map<String, Long>, Pair<Long, Long>> {
        if (sessions.isEmpty()) return emptyMap<String, Long>() to (0L to 0L)

        val byPkg = sessions.groupBy { it.packageName }
        val durationByPkg = LinkedHashMap<String, Long>(byPkg.size)
        for ((pkg, pkgSessions) in byPkg) {
            val merged = mergeRawPairs(pkgSessions.map { it.startUtcMs to it.endUtcMs })
            val total = sumPairs(merged).coerceAtMost(maxSpanMs)
            if (total > 0L) {
                durationByPkg[pkg] = total
            }
        }

        val allUnion = mergeRawPairs(sessions.map { it.startUtcMs to it.endUtcMs })
        val countedUnion = mergeRawPairs(
            sessions.filter { it.packageName !in userExcludedPackages }
                .map { it.startUtcMs to it.endUtcMs }
        )
        val allTotalMs = sumPairs(allUnion).coerceAtMost(maxSpanMs)
        val countedTotalMs = sumPairs(countedUnion).coerceAtMost(maxSpanMs)
        return durationByPkg to (countedTotalMs to allTotalMs)
    }

    fun mergeRawPairs(intervals: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
        val valid = intervals.filter { it.second > it.first }
        if (valid.size <= 1) return valid
        val sorted = valid.sortedWith(compareBy<Pair<Long, Long>> { it.first }.thenBy { it.second })
        val merged = ArrayList<Pair<Long, Long>>(sorted.size)
        var curStart = sorted[0].first
        var curEnd = sorted[0].second
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.first <= curEnd) {
                if (next.second > curEnd) curEnd = next.second
            } else {
                merged.add(curStart to curEnd)
                curStart = next.first
                curEnd = next.second
            }
        }
        merged.add(curStart to curEnd)
        return merged
    }

    fun sumPairs(intervals: List<Pair<Long, Long>>): Long {
        var total = 0L
        for ((s, e) in intervals) {
            val d = e - s
            if (d > 0L) total += d
        }
        return total
    }

    fun deterministicSessionId(
        packageName: String,
        startUtcMs: Long,
        startSource: SessionStartSource,
        localDate: String
    ): String = sha256Hex("$packageName|$startUtcMs|${startSource.name}|$localDate").take(32)

    fun deterministicIntervalId(
        localDate: String,
        startUtcMs: Long,
        endUtcMs: Long
    ): String = sha256Hex("$localDate|$startUtcMs|$endUtcMs").take(32)

    fun logicalDateForUtc(
        utcMs: Long,
        dayStartHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): IsleDate {
        val safeHour = dayStartHour.coerceIn(0, 6)
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = utcMs }
        if (safeHour > 0 && cal.get(Calendar.HOUR_OF_DAY) < safeHour) {
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        return IsleDate.fromCalendar(cal)
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_DIGITS[v ushr 4])
            sb.append(HEX_DIGITS[v and 0x0F])
        }
        return sb.toString()
    }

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
                equalTimestampOrder(prev.kind) > equalTimestampOrder(cur.kind) &&
                (prev.kind == UsageEventKind.ACTIVITY_RESUMED &&
                    (cur.kind == UsageEventKind.DEVICE_STARTUP ||
                        cur.kind == UsageEventKind.SCREEN_INTERACTIVE ||
                        cur.kind == UsageEventKind.KEYGUARD_HIDDEN))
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

    private val HEX_DIGITS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )
}
