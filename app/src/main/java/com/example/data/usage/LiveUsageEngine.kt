package com.example.data.usage

import com.example.data.local.AppUsageSlice
import com.example.domain.IsleDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * Single live screen-time snapshot shared across Trend, Stats, Island, Plan, Guard, and Rollover.
 */
data class LiveUsage(
    val totalMillis: Long = 0L,
    val perPackageMillis: Map<String, Long> = emptyMap(),
    val capturedAtElapsed: Long = 0L,
    val foregroundPackage: String? = null,
    val screenInteractive: Boolean = true,
    val appSlices: List<AppUsageSlice> = emptyList(),
    val excludedPackages: Set<String> = emptySet(),
    val logicalDate: IsleDate = IsleDate.today(),
    val hasUsagePermission: Boolean = false,
    val measurementSource: MeasurementSource = MeasurementSource.EVENTS,
    val collectedAtWallMs: Long = 0L,
    val hasOsSignal: Boolean = true
) {
    val totalMinutes: Int
        get() = (totalMillis / 60_000.0).roundToInt()
}

data class LiveUsageSweep(
    val totalCountedMillis: Long,
    val durationMillisByPackage: Map<String, Long>,
    val activeForegroundPackages: Set<String>,
    val appSlices: List<AppUsageSlice>,
    val excludedPackages: Set<String>,
    val logicalDate: IsleDate,
    val capturedAtElapsed: Long,
    val hasUsagePermission: Boolean,
    val dayStartWallMs: Long = 0L,
    val dayEndWallMs: Long = 0L,
    val measurementSource: MeasurementSource = MeasurementSource.EVENTS,
    val collectedAtWallMs: Long = 0L,
    val hasOsSignal: Boolean = true,
    val lastTimeUsedWallByPackage: Map<String, Long> = emptyMap()
)

interface LiveUsageClock {
    fun elapsedRealtimeMillis(): Long
    fun isScreenInteractive(): Boolean
    fun isDeviceUnlocked(): Boolean = true
    fun wallTimeMillis(): Long = System.currentTimeMillis()
}

interface LiveUsageSnapshotReader {
    fun invalidateCache()
    suspend fun readTodaySweep(forceRefresh: Boolean): LiveUsageSweep
    fun rebuildAppSlices(
        perPackageMillis: Map<String, Long>,
        excludedPackages: Set<String>,
        fallbackSlices: List<AppUsageSlice>
    ): List<AppUsageSlice>
}

/**
 * Single live source of truth for today's screen time.
 *
 * - Recomputes the full logical day from the authoritative UsageStatsManager source
 *   (INTERVAL_DAILY prioritized for midnight-aligned days, or UsageEvents when required) when:
 *   1. Build resumes (`forceRefresh = true`),
 *   2. Every 5 seconds while Build is resumed and the screen is interactive & unlocked,
 *   3. On every window change or screen/lock/unlock/timezone event,
 *   4. On day rollover (including midnight / custom dayStartHour crossed while Build is open),
 *   5. After Excluded apps or "Day starts at" changes.
 * - Stops all polling and ticking immediately when Build is paused (`onAppPaused`), the screen
 *   turns off, or the Keyguard lock screen is active.
 * - Reconciles live foreground estimates with authoritative Android statistics without
 *   double-counting Build's session (even if Android flushes INTERVAL_DAILY mid-session) and
 *   never overwrites a valid authoritative OS measurement with an empty/no-signal read.
 */
class LiveUsageEngine(
    private val ownPackage: String,
    private val reader: LiveUsageSnapshotReader,
    private val clock: LiveUsageClock,
    private val scope: CoroutineScope,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
    private val tickIntervalMs: Long = TICK_INTERVAL_MS,
    private val onLogicalDateChanged: ((previousDate: IsleDate, newDate: IsleDate) -> Unit)? = null
) {

    private val stateLock = Any()
    private val recomputeMutex = Mutex()

    private var baseSweep: LiveUsageSweep? = null
    private var isBuildResumed: Boolean = false
    private var buildResumedAtElapsed: Long = 0L
    // Baseline of Build's own committed duration when Build resumed (for SYSTEM_DAILY
    // mid-session flush reconciliation so flushing Build's session never double-counts).
    private var ownCommittedBaselineAtResumeMs: Long? = null
    private var observedForegroundPackage: String? = null
    private var lastActiveUnlocked: Boolean = isActiveUnlockedNow()
    private var rolloverRequestedForDate: IsleDate? = null

    private var pollingJob: Job? = null
    private var tickJob: Job? = null

    private val _liveUsage = MutableStateFlow(
        LiveUsage(screenInteractive = lastActiveUnlocked)
    )
    val liveUsage: StateFlow<LiveUsage> = _liveUsage.asStateFlow()

    fun isBuildCurrentlyResumed(): Boolean = synchronized(stateLock) { isBuildResumed }

    fun currentObservedForegroundPackage(): String? = synchronized(stateLock) {
        if (isBuildResumed) ownPackage else observedForegroundPackage
    }

    private fun isActiveUnlockedNow(): Boolean =
        clock.isScreenInteractive() && clock.isDeviceUnlocked()

    private fun isSystemDailySource(source: MeasurementSource): Boolean =
        source == MeasurementSource.SYSTEM_DAILY || source == MeasurementSource.SYSTEM_DAILY_FALLBACK

    /**
     * Called from MainActivity.onResume(). Immediately triggers a forceRefresh recompute and starts
     * the 5-second poll loop and 1-second display tick while Build is resumed and unlocked.
     */
    fun onAppResumed(triggerInitialRecompute: Boolean = true) {
        val nowElapsed = clock.elapsedRealtimeMillis()
        val active = isActiveUnlockedNow()
        synchronized(stateLock) {
            isBuildResumed = true
            lastActiveUnlocked = active
            observedForegroundPackage = ownPackage
            buildResumedAtElapsed = if (active) nowElapsed else 0L
            val existingSweep = baseSweep
            ownCommittedBaselineAtResumeMs = if (
                active &&
                existingSweep != null &&
                isSystemDailySource(existingSweep.measurementSource)
            ) {
                existingSweep.durationMillisByPackage[ownPackage] ?: 0L
            } else {
                null
            }
        }
        emitShownForNow(nowElapsed)
        startPollingAndTicking()
        if (triggerInitialRecompute) {
            scope.launch {
                recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
            }
        }
    }

    /**
     * Called from MainActivity.onPause(). Immediately cancels all polling and ticking.
     */
    fun onAppPaused() {
        val nowElapsed = clock.elapsedRealtimeMillis()
        synchronized(stateLock) {
            isBuildResumed = false
            buildResumedAtElapsed = 0L
            ownCommittedBaselineAtResumeMs = null
            if (observedForegroundPackage == ownPackage) {
                observedForegroundPackage = null
            }
        }
        stopPollingAndTicking()
        emitShownForNow(nowElapsed)
    }

    /**
     * Called by GuardAccessibilityService on every window change or screen/lock/unlock event.
     * Invalidates the cache first and performs a fresh recompute.
     */
    fun onWindowOrScreenEvent(
        foregroundPackage: String?,
        screenInteractive: Boolean
    ) {
        updateFromWindowOrScreenEvent(foregroundPackage, screenInteractive)
        scope.launch {
            recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        }
    }

    /**
     * Suspending variant for GuardAccessibilityService so the guard and LiveUsage share one
     * cache-invalidated fresh recompute without querying UsageEvents twice.
     */
    suspend fun onWindowOrScreenEventAndRead(
        foregroundPackage: String?,
        screenInteractive: Boolean
    ): LiveUsage {
        updateFromWindowOrScreenEvent(foregroundPackage, screenInteractive)
        return recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
    }

    /**
     * Invalidates cache and recomputes today's snapshot (used on rollover, Excluded apps changes,
     * and "Day starts at" changes).
     */
    suspend fun recomputeNow(
        invalidateCacheFirst: Boolean = true,
        forceRefresh: Boolean = true
    ): LiveUsage {
        var rolledOverPair: Pair<IsleDate, IsleDate>? = null
        val live = recomputeMutex.withLock {
            if (invalidateCacheFirst) {
                reader.invalidateCache()
            }
            val sweep = reader.readTodaySweep(forceRefresh = forceRefresh || invalidateCacheFirst)
            val nowElapsed = clock.elapsedRealtimeMillis()
            val active = isActiveUnlockedNow()
            val nowWall = clock.wallTimeMillis()
            synchronized(stateLock) {
                val prevSweep = baseSweep
                val isOlderCachedSweep = !forceRefresh &&
                    !invalidateCacheFirst &&
                    prevSweep != null &&
                    prevSweep.logicalDate == sweep.logicalDate &&
                    sweep.capturedAtElapsed > 0L &&
                    prevSweep.capturedAtElapsed > sweep.capturedAtElapsed
                // Never overwrite an authoritative OS measurement with a transient empty/no-signal
                // sweep for the exact same day and exclusion set while permission is still granted.
                val isTransientNoSignalRegression = prevSweep != null &&
                    prevSweep.hasUsagePermission &&
                    prevSweep.hasOsSignal &&
                    sweep.hasUsagePermission &&
                    !sweep.hasOsSignal &&
                    prevSweep.logicalDate == sweep.logicalDate &&
                    prevSweep.excludedPackages == sweep.excludedPackages

                if (!isOlderCachedSweep && !isTransientNoSignalRegression) {
                    val prevDate = prevSweep?.logicalDate
                    baseSweep = sweep
                    lastActiveUnlocked = active
                    rolloverRequestedForDate = null
                    if (!active) {
                        buildResumedAtElapsed = 0L
                        ownCommittedBaselineAtResumeMs = null
                        observedForegroundPackage = null
                    } else if (prevDate != null && prevDate != sweep.logicalDate) {
                        rolledOverPair = prevDate to sweep.logicalDate
                        if (isBuildResumed) {
                            val elapsedIntoNewDay = if (sweep.dayStartWallMs > 0L) {
                                (nowWall - sweep.dayStartWallMs).coerceAtLeast(0L)
                            } else {
                                0L
                            }
                            val dayStartElapsedFloor = (nowElapsed - elapsedIntoNewDay).coerceAtLeast(0L)
                            buildResumedAtElapsed = maxOf(buildResumedAtElapsed, dayStartElapsedFloor)
                            ownCommittedBaselineAtResumeMs = if (isSystemDailySource(sweep.measurementSource)) {
                                0L
                            } else {
                                null
                            }
                        } else {
                            ownCommittedBaselineAtResumeMs = null
                        }
                    } else {
                        if (isBuildResumed && buildResumedAtElapsed == 0L) {
                            buildResumedAtElapsed = nowElapsed
                        }
                        if (isBuildResumed && isSystemDailySource(sweep.measurementSource)) {
                            if (ownCommittedBaselineAtResumeMs == null) {
                                ownCommittedBaselineAtResumeMs = sweep.durationMillisByPackage[ownPackage] ?: 0L
                            }
                        } else if (!isSystemDailySource(sweep.measurementSource)) {
                            ownCommittedBaselineAtResumeMs = null
                        }
                    }
                } else {
                    lastActiveUnlocked = active
                    if (!active) {
                        buildResumedAtElapsed = 0L
                        ownCommittedBaselineAtResumeMs = null
                        observedForegroundPackage = null
                    }
                }
            }
            emitShownForNow(nowElapsed)
        }
        rolledOverPair?.let { (prevDate, newDate) ->
            onLogicalDateChanged?.invoke(prevDate, newDate)
        }
        return live
    }

    fun invalidateAndRecomputeAsync() {
        scope.launch {
            recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        }
    }

    /**
     * Reads current live foreground usage in milliseconds for [packageName] from the shared snapshot.
     */
    fun currentPackageUsedMillis(
        packageName: String,
        foregroundSessionStartElapsedMs: Long = 0L
    ): Long {
        val nowElapsed = clock.elapsedRealtimeMillis()
        val nowWall = clock.wallTimeMillis()
        val active = isActiveUnlockedNow()
        val sweep: LiveUsageSweep?
        val resumed: Boolean
        synchronized(stateLock) {
            sweep = baseSweep
            resumed = isBuildResumed
        }
        if (sweep == null || !sweep.hasUsagePermission) return 0L

        // If wall time crossed into the next logical day, do not report yesterday's usage.
        if (sweep.dayEndWallMs > 0L && nowWall >= sweep.dayEndWallMs) {
            requestRolloverRecomputeIfNeeded(sweep.logicalDate)
            return 0L
        }

        if (packageName == ownPackage && resumed) {
            return emitShownForNow(nowElapsed).perPackageMillis[packageName] ?: 0L
        }

        val baseMs = sweep.durationMillisByPackage[packageName] ?: 0L
        if (!active || sweep.capturedAtElapsed <= 0L) {
            return baseMs
        }

        val runningDeltaMs = if (isSystemDailySource(sweep.measurementSource)) {
            if (foregroundSessionStartElapsedMs > 0L && nowElapsed > foregroundSessionStartElapsedMs) {
                val sessionElapsedMs = (nowElapsed - foregroundSessionStartElapsedMs).coerceAtLeast(0L)
                val sessionStartWallMs = nowWall - sessionElapsedMs
                val effectiveStartWallMs = if (sweep.dayStartWallMs > 0L) {
                    maxOf(sessionStartWallMs, sweep.dayStartWallMs)
                } else {
                    sessionStartWallMs
                }
                val committedWallMs = sweep.lastTimeUsedWallByPackage[packageName] ?: 0L
                val maxSessionInDayMs = (nowWall - effectiveStartWallMs).coerceAtLeast(0L)
                if (committedWallMs >= effectiveStartWallMs && committedWallMs <= nowWall) {
                    (nowWall - committedWallMs).coerceIn(0L, maxSessionInDayMs)
                } else {
                    maxSessionInDayMs
                }
            } else {
                0L
            }
        } else {
            val extraStart = if (packageName in sweep.activeForegroundPackages) {
                sweep.capturedAtElapsed
            } else {
                maxOf(sweep.capturedAtElapsed, foregroundSessionStartElapsedMs)
            }
            if ((packageName in sweep.activeForegroundPackages || foregroundSessionStartElapsedMs > 0L) &&
                nowElapsed > extraStart
            ) {
                nowElapsed - extraStart
            } else {
                0L
            }
        }
        val maxInDay = maxElapsedInLogicalDay(sweep, nowWall)
        return (baseMs + runningDeltaMs).coerceAtMost(maxInDay)
    }

    /**
     * Evaluates a single display tick against the current clock without requiring a sweep.
     */
    internal fun tickNow(): LiveUsage {
        val nowElapsed = clock.elapsedRealtimeMillis()
        val nowWall = clock.wallTimeMillis()
        val active = isActiveUnlockedNow()
        var needsRecomputeAfterWake = false
        var crossedDayDate: IsleDate? = null
        synchronized(stateLock) {
            val wasActive = lastActiveUnlocked
            lastActiveUnlocked = active
            if (!active) {
                buildResumedAtElapsed = 0L
                ownCommittedBaselineAtResumeMs = null
                observedForegroundPackage = null
            } else if (!wasActive && isBuildResumed) {
                observedForegroundPackage = ownPackage
                buildResumedAtElapsed = nowElapsed
                val existingSweep = baseSweep
                ownCommittedBaselineAtResumeMs = if (
                    existingSweep != null && isSystemDailySource(existingSweep.measurementSource)
                ) {
                    existingSweep.durationMillisByPackage[ownPackage] ?: 0L
                } else {
                    null
                }
                needsRecomputeAfterWake = true
            }
            val sweep = baseSweep
            if (sweep != null && sweep.dayEndWallMs > 0L && nowWall >= sweep.dayEndWallMs) {
                crossedDayDate = sweep.logicalDate
            }
        }
        if (crossedDayDate != null) {
            requestRolloverRecomputeIfNeeded(crossedDayDate!!)
        } else if (needsRecomputeAfterWake) {
            scope.launch {
                recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
            }
        }
        return emitShownForNow(nowElapsed)
    }

    private fun requestRolloverRecomputeIfNeeded(expiredDate: IsleDate) {
        val shouldLaunch = synchronized(stateLock) {
            if (rolloverRequestedForDate == expiredDate) {
                false
            } else {
                rolloverRequestedForDate = expiredDate
                true
            }
        }
        if (shouldLaunch) {
            scope.launch {
                recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
            }
        }
    }

    private fun updateFromWindowOrScreenEvent(
        foregroundPackage: String?,
        screenInteractive: Boolean
    ) {
        val nowElapsed = clock.elapsedRealtimeMillis()
        val effectiveActive = screenInteractive && clock.isDeviceUnlocked()
        synchronized(stateLock) {
            val wasActive = lastActiveUnlocked
            lastActiveUnlocked = effectiveActive
            if (!effectiveActive) {
                buildResumedAtElapsed = 0L
                ownCommittedBaselineAtResumeMs = null
                observedForegroundPackage = null
            } else {
                if (!foregroundPackage.isNullOrBlank()) {
                    observedForegroundPackage = foregroundPackage
                } else if (isBuildResumed) {
                    observedForegroundPackage = ownPackage
                }
                if (!wasActive && isBuildResumed && buildResumedAtElapsed == 0L) {
                    buildResumedAtElapsed = nowElapsed
                    val existingSweep = baseSweep
                    ownCommittedBaselineAtResumeMs = if (
                        existingSweep != null && isSystemDailySource(existingSweep.measurementSource)
                    ) {
                        existingSweep.durationMillisByPackage[ownPackage] ?: 0L
                    } else {
                        null
                    }
                }
            }
        }
        emitShownForNow(nowElapsed)
    }

    private fun startPollingAndTicking() {
        stopPollingAndTicking()
        pollingJob = scope.launch {
            while (isActive) {
                delay(pollIntervalMs)
                val shouldPoll = synchronized(stateLock) { isBuildResumed }
                if (!shouldPoll) break
                val active = isActiveUnlockedNow()
                synchronized(stateLock) {
                    lastActiveUnlocked = active
                    if (!active) {
                        buildResumedAtElapsed = 0L
                        ownCommittedBaselineAtResumeMs = null
                    }
                }
                if (active) {
                    recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
                } else {
                    emitShownForNow(clock.elapsedRealtimeMillis())
                }
            }
        }
        tickJob = scope.launch {
            while (isActive) {
                delay(tickIntervalMs)
                val shouldTick = synchronized(stateLock) { isBuildResumed }
                if (!shouldTick) break
                tickNow()
            }
        }
    }

    private fun stopPollingAndTicking() {
        pollingJob?.cancel()
        pollingJob = null
        tickJob?.cancel()
        tickJob = null
    }

    private fun maxElapsedInLogicalDay(sweep: LiveUsageSweep, nowWall: Long): Long {
        if (sweep.dayStartWallMs <= 0L || sweep.dayEndWallMs <= sweep.dayStartWallMs) {
            return Long.MAX_VALUE
        }
        return (nowWall - sweep.dayStartWallMs).coerceIn(0L, sweep.dayEndWallMs - sweep.dayStartWallMs)
    }

    private fun emitShownForNow(nowElapsed: Long): LiveUsage {
        val sweep: LiveUsageSweep?
        val resumed: Boolean
        val resumedAt: Long
        val ownBaselineAtResume: Long?
        val fgPkg: String?
        val active: Boolean
        synchronized(stateLock) {
            sweep = baseSweep
            resumed = isBuildResumed
            resumedAt = buildResumedAtElapsed
            ownBaselineAtResume = ownCommittedBaselineAtResumeMs
            fgPkg = observedForegroundPackage
            active = lastActiveUnlocked
        }

        if (sweep == null) {
            val empty = LiveUsage(
                totalMillis = 0L,
                perPackageMillis = emptyMap(),
                capturedAtElapsed = 0L,
                foregroundPackage = if (active) fgPkg else null,
                screenInteractive = active,
                measurementSource = MeasurementSource.NONE,
                collectedAtWallMs = 0L,
                hasOsSignal = false
            )
            _liveUsage.value = empty
            return empty
        }

        val nowWall = clock.wallTimeMillis()
        val hasDayBounds = sweep.dayStartWallMs > 0L && sweep.dayEndWallMs > sweep.dayStartWallMs
        val crossedDayEnd = hasDayBounds && nowWall >= sweep.dayEndWallMs
        if (crossedDayEnd) {
            requestRolloverRecomputeIfNeeded(sweep.logicalDate)
        }
        val maxInDay = maxElapsedInLogicalDay(sweep, nowWall)

        // Activity.onResume()/onPause() is the authoritative lifecycle signal for Build itself;
        // transient IME or SystemUI windows must not freeze live ticking while Build is resumed.
        val buildIsForeground = resumed &&
            active &&
            !crossedDayEnd &&
            sweep.hasUsagePermission

        val prevOwnMs = sweep.durationMillisByPackage[ownPackage] ?: 0L
        val rawExtraBuildMs: Long = if (!buildIsForeground) {
            0L
        } else if (isSystemDailySource(sweep.measurementSource)) {
            if (resumedAt > 0L) {
                val effectiveResumedAt = if (hasDayBounds) {
                    val dayStartElapsedFloor = (nowElapsed - maxInDay).coerceAtLeast(0L)
                    maxOf(resumedAt, dayStartElapsedFloor)
                } else {
                    resumedAt
                }
                val elapsedSinceResume = (nowElapsed - effectiveResumedAt).coerceAtLeast(0L)
                val baseline = ownBaselineAtResume ?: prevOwnMs
                val flushedDelta = (prevOwnMs - baseline).coerceAtLeast(0L)
                val byBaseline = (elapsedSinceResume - flushedDelta).coerceAtLeast(0L)
                val lastUsedWall = sweep.lastTimeUsedWallByPackage[ownPackage] ?: 0L
                val resumedAtWall = nowWall - elapsedSinceResume
                if (lastUsedWall > resumedAtWall && lastUsedWall <= nowWall) {
                    minOf(byBaseline, (nowWall - lastUsedWall).coerceAtLeast(0L))
                } else {
                    byBaseline
                }
            } else {
                0L
            }
        } else {
            val buildOpenInSweep = ownPackage in sweep.activeForegroundPackages &&
                sweep.capturedAtElapsed >= resumedAt
            val otherCountedOpenInSweep = !buildOpenInSweep &&
                sweep.capturedAtElapsed >= resumedAt &&
                sweep.activeForegroundPackages.any { it != ownPackage && it !in sweep.excludedPackages }
            if (buildOpenInSweep) {
                // Sweep already includes Build's running session up to sweep.capturedAtElapsed.
                (nowElapsed - sweep.capturedAtElapsed).coerceAtLeast(0L)
            } else if (otherCountedOpenInSweep) {
                // Switching from another counted app into Build while queryEvents() lags:
                // [resumedAt, sweep.capturedAtElapsed] is ALREADY credited inside sweep.totalCountedMillis
                // via the lagging other app. Add only [sweep.capturedAtElapsed, nowElapsed] so we
                // never double-count the overlap window.
                (nowElapsed - sweep.capturedAtElapsed).coerceAtLeast(0L)
            } else if (resumedAt > 0L) {
                // Lagging ACTIVITY_RESUMED event with no counted app open in sweep (e.g. returning
                // from Home launcher, lock screen, or an excluded app): add Build's elapsed time
                // since onResume once, clamped to the current logical day.
                val effectiveResumedAt = if (hasDayBounds) {
                    val dayStartElapsedFloor = (nowElapsed - maxInDay).coerceAtLeast(0L)
                    maxOf(resumedAt, dayStartElapsedFloor)
                } else {
                    resumedAt
                }
                (nowElapsed - effectiveResumedAt).coerceAtLeast(0L)
            } else {
                0L
            }
        }

        val ownExcluded = ownPackage in sweep.excludedPackages
        val maxAllowedExtra = if (hasDayBounds) {
            val capByOwn = (maxInDay - prevOwnMs).coerceAtLeast(0L)
            val capByTotal = if (ownExcluded) Long.MAX_VALUE else (maxInDay - sweep.totalCountedMillis).coerceAtLeast(0L)
            minOf(capByOwn, capByTotal)
        } else {
            Long.MAX_VALUE
        }
        val extraBuildMs = rawExtraBuildMs.coerceIn(0L, maxAllowedExtra)

        val updatedPerPkg: Map<String, Long>
        val updatedTotalMs: Long
        val updatedSlices: List<AppUsageSlice>

        if (extraBuildMs > 0L) {
            val mutablePerPkg = HashMap<String, Long>(sweep.durationMillisByPackage.size + 1)
            mutablePerPkg.putAll(sweep.durationMillisByPackage)
            val nextOwnMs = prevOwnMs + extraBuildMs
            mutablePerPkg[ownPackage] = nextOwnMs
            updatedPerPkg = mutablePerPkg

            updatedTotalMs = if (ownExcluded) {
                sweep.totalCountedMillis.coerceAtMost(maxInDay)
            } else {
                (sweep.totalCountedMillis + extraBuildMs).coerceAtMost(maxInDay)
            }

            val prevOwnMins = (prevOwnMs / 60_000.0).roundToInt()
            val nextOwnMins = (nextOwnMs / 60_000.0).roundToInt()
            updatedSlices = if (nextOwnMins != prevOwnMins) {
                reader.rebuildAppSlices(updatedPerPkg, sweep.excludedPackages, sweep.appSlices)
            } else {
                sweep.appSlices
            }
        } else {
            updatedPerPkg = sweep.durationMillisByPackage
            updatedTotalMs = sweep.totalCountedMillis.coerceAtMost(maxInDay)
            updatedSlices = sweep.appSlices
        }

        val resolvedFg = if (!active) {
            null
        } else {
            fgPkg ?: if (resumed) ownPackage else sweep.activeForegroundPackages.firstOrNull()
        }
        val live = LiveUsage(
            totalMillis = updatedTotalMs,
            perPackageMillis = updatedPerPkg,
            capturedAtElapsed = sweep.capturedAtElapsed,
            foregroundPackage = resolvedFg,
            screenInteractive = active,
            appSlices = updatedSlices,
            excludedPackages = sweep.excludedPackages,
            logicalDate = sweep.logicalDate,
            hasUsagePermission = sweep.hasUsagePermission,
            measurementSource = sweep.measurementSource,
            collectedAtWallMs = sweep.collectedAtWallMs,
            hasOsSignal = sweep.hasOsSignal
        )
        _liveUsage.value = live
        return live
    }

    companion object {
        const val POLL_INTERVAL_MS: Long = 5_000L
        const val TICK_INTERVAL_MS: Long = 1_000L
    }
}
