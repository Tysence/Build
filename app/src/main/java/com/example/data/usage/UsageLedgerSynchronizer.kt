package com.example.data.usage

import com.example.data.local.AppUsageSlice
import com.example.data.local.UsageLedgerDao
import com.example.data.local.UsageSessionEntity
import com.example.data.local.UsageSyncStateEntity
import com.example.domain.IsleDate
import com.example.domain.VacationClock
import com.example.domain.VacationPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

enum class LedgerSyncStatus {
    SYNCED,
    SKIPPED_NO_PERMISSION,
    SKIPPED_DIRECT_BOOT_LOCKED,
    SKIPPED_CLOCK_ANOMALY_FROZEN
}

data class LedgerSyncOutcome(
    val status: LedgerSyncStatus,
    val closedSessionsCommitted: Int = 0,
    val openSessionsCount: Int = 0,
    val watermarkUtcMs: Long = 0L,
    val clockJumpDetected: Boolean = false,
    val timezoneChanged: Boolean = false,
    val hasOsEventsInSync: Boolean = false
)

/**
 * Coordinates incremental ingestion from [UsageEventSource] into Room's event-sourced ledger
 * (`usage_sessions`, `screen_intervals`, `sync_state`) and projects ephemeral live foreground
 * usage strictly in memory.
 *
 * Structural guarantees:
 * 1. Never overwrites sealed (`is_finalized = 1`) historical sessions.
 * 2. Never persists unclosed open sessions into Room.
 * 3. Always uses a mandatory 24-hour lookback (or back to the last confirmed device boundary)
 *    plus a 60-second re-ingestion overlap window so midnight-spanning and late-arriving events
 *    never drop on refresh.
 * 4. Detects manual/NTP clock jumps (`abs(deltaWall - deltaElapsed)`) and freezes historical
 *    finalized dates rather than corrupting Room with shifted UsageStatsService timestamps.
 * 5. Halts cleanly on revoked Usage Access permission without writing zeros over persisted Room
 *    history, and resumes incremental backfill from `max(lastWatermark, now - 7 days)` when restored.
 * 6. Guards Direct Boot (`isUserUnlocked`) so locked credential-encrypted storage never clobbers data.
 */
class UsageLedgerSynchronizer(
    private val ledgerDao: UsageLedgerDao,
    private val eventSource: UsageEventSource,
    private val clock: VacationClock,
    private val ownPackage: String
) {
    private val syncMutex = Mutex()

    private data class EphemeralOpenSnapshot(
        val capturedAtWallMs: Long,
        val capturedAtElapsedMs: Long,
        val logicalDate: IsleDate,
        val openSessions: List<OpenInFlightSession>,
        val isDeviceUsableInEvents: Boolean,
        val sawEventsInWindow: Boolean
    )

    @Volatile
    private var lastEphemeralOpen: EphemeralOpenSnapshot? = null

    fun clearEphemeralCache() {
        lastEphemeralOpen = null
    }

    /**
     * Runs an incremental, idempotent sync from Android UsageEvents into the Room ledger.
     */
    suspend fun syncIncremental(dayStartHour: Int = 0): LedgerSyncOutcome = syncMutex.withLock {
        val safeDayStartHour = dayStartHour.coerceIn(0, 6)

        if (!eventSource.isUserUnlocked()) {
            return@withLock LedgerSyncOutcome(status = LedgerSyncStatus.SKIPPED_DIRECT_BOOT_LOCKED)
        }
        if (!eventSource.hasUsageAccessPermission()) {
            // Preserve all persisted Room history untouched when permission is revoked.
            lastEphemeralOpen = null
            return@withLock LedgerSyncOutcome(status = LedgerSyncStatus.SKIPPED_NO_PERMISSION)
        }

        val nowWallMs = clock.wallTimeMillis()
        val nowElapsedMs = clock.elapsedRealtimeMillis()
        val bootCount = clock.bootCount()
        val tz = clock.timeZone()
        val tzId = tz.id
        val logicalToday = VacationPolicy.logicalDateFor(nowWallMs, safeDayStartHour, tz)
        val (todayStartMs, _) = logicalToday.dayWindowMillis(safeDayStartHour, tz)

        val prevState = ledgerDao.getSyncState()
        val prevGen = prevState?.syncGeneration ?: 0L
        val nextGen = prevGen + 1L

        // Detect significant system clock jumps (manual clock change / large NTP step)
        // by comparing wall-clock delta against monotonic elapsedRealtime delta within the same boot.
        var clockJumpDetected = false
        var frozenCutoffDateIso = prevState?.clockFreezeCutoffDateIso.orEmpty()
        if (prevState != null &&
            prevState.lastBootCount == bootCount &&
            prevState.lastSyncWallUtcMs > 0L &&
            prevState.lastSyncElapsedMs > 0L &&
            nowElapsedMs >= prevState.lastSyncElapsedMs
        ) {
            val deltaWall = nowWallMs - prevState.lastSyncWallUtcMs
            val deltaElapsed = nowElapsedMs - prevState.lastSyncElapsedMs
            val driftMs = abs(deltaWall - deltaElapsed)
            if (driftMs > CLOCK_JUMP_THRESHOLD_MS || deltaWall < -BACKWARD_CLOCK_TOLERANCE_MS) {
                clockJumpDetected = true
                // Freeze all already-finalized days up through the previous logical day so
                // UsageStatsService's shifted timestamps never overwrite finalized Room rows.
                val prevSyncDate = VacationPolicy.logicalDateFor(
                    prevState.lastSyncWallUtcMs,
                    safeDayStartHour,
                    runCatching { TimeZone.getTimeZone(prevState.lastKnownTimezoneId) }
                        .getOrDefault(tz)
                )
                val candidateCutoff = maxOf(prevSyncDate.minusDays(1).toIso(), logicalToday.minusDays(1).toIso())
                if (frozenCutoffDateIso.isBlank() || candidateCutoff > frozenCutoffDateIso) {
                    frozenCutoffDateIso = candidateCutoff
                }
            }
        }

        val timezoneChanged = prevState != null &&
            prevState.lastKnownTimezoneId.isNotBlank() &&
            prevState.lastKnownTimezoneId != tzId

        // Compute target window + mandatory 24-hour anchored lookback.
        val retentionFloorMs = (nowWallMs - MAX_BACKFILL_HORIZON_MS).coerceAtLeast(0L)
        val targetStartMs = when {
            clockJumpDetected -> {
                // After a clock jump, only ingest from the start of the active day / overlap
                // window so shifted historical timestamps cannot corrupt frozen past days.
                maxOf(todayStartMs, nowWallMs - SessionReconstructionEngine.REINGESTION_OVERLAP_MS)
            }
            prevState == null || prevState.lastIngestedEventUtcMs <= 0L -> {
                // First install / cold-start backfill within Android's ~7-day event log horizon.
                retentionFloorMs
            }
            else -> {
                val overlapStart = (prevState.lastIngestedEventUtcMs - SessionReconstructionEngine.REINGESTION_OVERLAP_MS)
                    .coerceAtLeast(0L)
                // Always cover at least the start of today (plus yesterday if midnight recently passed)
                // and cap recovery after long gaps / permission revocation to max(watermark, now - 7d).
                minOf(maxOf(overlapStart, retentionFloorMs), todayStartMs)
            }
        }

        val mandatoryLookbackStart = (targetStartMs - SessionReconstructionEngine.MANDATORY_LOOKBACK_MS)
            .coerceAtLeast(0L)
        val anchoredStart = if (
            !clockJumpDetected &&
            prevState != null &&
            prevState.lastDeviceBoundaryUtcMs in mandatoryLookbackStart..targetStartMs
        ) {
            minOf(mandatoryLookbackStart, prevState.lastDeviceBoundaryUtcMs)
        } else {
            mandatoryLookbackStart
        }

        val rawEvents = eventSource.queryEvents(anchoredStart, nowWallMs)
        val alwaysExcluded = eventSource.resolveAlwaysExcludedPackages()
        val launcherPackages = eventSource.resolveLauncherPackages()

        val recon = SessionReconstructionEngine.reconstruct(
            events = rawEvents,
            config = ReconstructionConfig(
                apiLevel = eventSource.apiLevel(),
                alwaysExcludedPackages = alwaysExcluded,
                launcherPackages = launcherPackages,
                dayStartHour = safeDayStartHour,
                timeZone = tz,
                nowUtcMs = nowWallMs,
                lateArrivalBufferMs = ReconstructionConfig.DEFAULT_LATE_ARRIVAL_BUFFER_MS
            )
        )

        // Filter closed sessions strictly to the target ingestion range (sessions ending at or after
        // targetStartMs; sessions entirely inside the lookback warmup before targetStartMs are
        // already persisted if older, or ingested on initial backfill).
        val sessionsToCommit = recon.closedSessions
            .filter { it.endUtcMs >= targetStartMs }
            .map { UsageSessionEntity.fromReconstructed(it, syncGeneration = nextGen) }

        val sealCutoffUtcMs = (nowWallMs - ReconstructionConfig.DEFAULT_LATE_ARRIVAL_BUFFER_MS)
            .coerceAtLeast(0L)

        // Advance watermark conservatively: NEVER jump to nowWallMs past the late-arrival buffer.
        val maxFinalizedEndMs = recon.closedSessions
            .filter { it.isFinalized }
            .maxOfOrNull { it.endUtcMs }
            ?: 0L
        val safeEventCursorMs = recon.lastProcessedEventUtcMs
            ?.coerceAtMost(sealCutoffUtcMs)
            ?: 0L
        val candidateWatermark = maxOf(maxFinalizedEndMs, safeEventCursorMs)
        val nextWatermark = if (clockJumpDetected) {
            maxOf(candidateWatermark, sealCutoffUtcMs.coerceAtMost(nowWallMs))
        } else {
            maxOf(prevState?.lastIngestedEventUtcMs ?: 0L, candidateWatermark)
        }

        val earliestFromBatch = sessionsToCommit.minOfOrNull { it.startUtcMs } ?: 0L
        val prevEarliest = prevState?.earliestIngestedUtcMs ?: 0L
        val nextEarliest = when {
            prevEarliest > 0L && earliestFromBatch > 0L -> minOf(prevEarliest, earliestFromBatch)
            prevEarliest > 0L -> prevEarliest
            earliestFromBatch > 0L -> earliestFromBatch
            else -> 0L
        }

        val nextBoundaryMs = recon.lastDeviceBoundaryUtcMs
            ?: prevState?.lastDeviceBoundaryUtcMs
            ?: 0L

        val nextSyncState = UsageSyncStateEntity(
            id = UsageSyncStateEntity.SINGLETON_ID,
            lastIngestedEventUtcMs = nextWatermark,
            earliestIngestedUtcMs = nextEarliest,
            lastBootCount = bootCount,
            lastKnownTimezoneId = tzId,
            lastSyncWallUtcMs = nowWallMs,
            lastSyncElapsedMs = nowElapsedMs,
            lastDeviceBoundaryUtcMs = nextBoundaryMs,
            syncGeneration = nextGen,
            clockFreezeCutoffDateIso = frozenCutoffDateIso
        )

        ledgerDao.commitReconstructedLedgerBatch(
            incomingSessions = sessionsToCommit,
            nextSyncState = nextSyncState,
            sealCutoffUtcMs = sealCutoffUtcMs,
            sealThroughDateIso = logicalToday.toIso(),
            frozenCutoffDateIso = frozenCutoffDateIso
        )

        // Store ephemeral open sessions strictly in memory for live projection (never persisted).
        lastEphemeralOpen = EphemeralOpenSnapshot(
            capturedAtWallMs = nowWallMs,
            capturedAtElapsedMs = nowElapsedMs,
            logicalDate = logicalToday,
            openSessions = recon.openSessions,
            isDeviceUsableInEvents = recon.isDeviceUsableAtEnd,
            sawEventsInWindow = rawEvents.any { it.timestampMs >= todayStartMs }
        )

        LedgerSyncOutcome(
            status = if (clockJumpDetected) {
                LedgerSyncStatus.SKIPPED_CLOCK_ANOMALY_FROZEN
            } else {
                LedgerSyncStatus.SYNCED
            },
            closedSessionsCommitted = sessionsToCommit.size,
            openSessionsCount = recon.openSessions.size,
            watermarkUtcMs = nextWatermark,
            clockJumpDetected = clockJumpDetected,
            timezoneChanged = timezoneChanged,
            hasOsEventsInSync = rawEvents.isNotEmpty()
        )
    }

    /**
     * Builds a [DayUsageSnapshot] for [date] by reading immutable persisted sessions from Room and
     * (only for the current logical day when interactive & unlocked) combining them in memory with
     * verified ephemeral open sessions via exact interval union.
     *
     * Historical days (`date < logicalToday`) are read EXCLUSIVELY from Room so Android's rolling
     * 7–10 day event eviction can never cause historical screen time to decrease.
     */
    suspend fun readDaySnapshotFromLedger(
        date: IsleDate,
        excludedPackages: Set<String>,
        dayStartHour: Int,
        includeLiveProjection: Boolean,
        projectedPackagesFilter: Set<String>? = null,
        buildSlices: (Map<String, Long>, Set<String>) -> List<AppUsageSlice>
    ): DayUsageSnapshot {
        val safeDayStartHour = dayStartHour.coerceIn(0, 6)
        val tz = clock.timeZone()
        val nowWallMs = clock.wallTimeMillis()
        val nowElapsedMs = clock.elapsedRealtimeMillis()
        val logicalToday = VacationPolicy.logicalDateFor(nowWallMs, safeDayStartHour, tz)
        val (dayStartMs, dayEndMs) = date.dayWindowMillis(safeDayStartHour, tz)
        val windowEndMs = minOf(dayEndMs, nowWallMs)
        val maxSpanMs = (windowEndMs - dayStartMs).coerceAtLeast(0L)

        val storedEntities = ledgerDao.getSessionsForDate(date.toIso())
        val closedSessions = storedEntities.map { it.toReconstructed() }

        val intervalsByPkg = HashMap<String, MutableList<Pair<Long, Long>>>()
        val lastUsedByPkg = HashMap<String, Long>()
        for (s in closedSessions) {
            intervalsByPkg.getOrPut(s.packageName) { ArrayList(4) }.add(s.startUtcMs to s.endUtcMs)
            val prevLast = lastUsedByPkg[s.packageName] ?: 0L
            if (s.endUtcMs > prevLast) lastUsedByPkg[s.packageName] = s.endUtcMs
        }

        val activeOpenPackages = LinkedHashSet<String>()
        var usedLiveProjection = false

        val isToday = date == logicalToday
        if (isToday &&
            includeLiveProjection &&
            windowEndMs > dayStartMs &&
            eventSource.hasUsageAccessPermission() &&
            eventSource.isScreenInteractive() &&
            !eventSource.isKeyguardLocked()
        ) {
            val openSnap = lastEphemeralOpen
            if (openSnap != null &&
                openSnap.logicalDate == logicalToday &&
                openSnap.isDeviceUsableInEvents
            ) {
                val ownOpenStart = openSnap.openSessions
                    .firstOrNull { it.packageName == ownPackage && !it.isFlaggedUnconfirmed }
                    ?.openSinceUtcMs
                for (open in openSnap.openSessions) {
                    if (open.isFlaggedUnconfirmed) continue
                    // Strict finalized-vs-live guard: when viewing Build's dashboard (or when an
                    // explicit foreground package filter is supplied), only project verified
                    // currently foregrounded packages so a delayed PAUSED from an earlier app
                    // never causes over-optimistic inflation that later drops on refresh.
                    if (projectedPackagesFilter != null && open.packageName !in projectedPackagesFilter) {
                        continue
                    }
                    if (projectedPackagesFilter == null &&
                        ownOpenStart != null &&
                        open.packageName != ownPackage &&
                        open.openSinceUtcMs < ownOpenStart
                    ) {
                        continue
                    }
                    val clippedStart = maxOf(open.openSinceUtcMs, dayStartMs)
                    if (windowEndMs > clippedStart) {
                        activeOpenPackages.add(open.packageName)
                        intervalsByPkg.getOrPut(open.packageName) { ArrayList(2) }
                            .add(clippedStart to windowEndMs)
                        lastUsedByPkg[open.packageName] = windowEndMs
                        usedLiveProjection = true
                    }
                }
            }
        }

        val durationByPkg = LinkedHashMap<String, Long>(intervalsByPkg.size)
        val countedPairs = ArrayList<Pair<Long, Long>>()

        for ((pkg, rawPairs) in intervalsByPkg) {
            val merged = SessionReconstructionEngine.mergeRawPairs(rawPairs)
            val total = SessionReconstructionEngine.sumPairs(merged).coerceAtMost(maxSpanMs)
            if (total > 0L) {
                durationByPkg[pkg] = total
                if (pkg !in excludedPackages) {
                    countedPairs.addAll(merged)
                }
            }
        }

        val countedTotalMs = SessionReconstructionEngine.sumPairs(
            SessionReconstructionEngine.mergeRawPairs(countedPairs)
        ).coerceAtMost(maxSpanMs)

        val hasLedgerData = closedSessions.isNotEmpty()
        val sawEventsToday = isToday && (lastEphemeralOpen?.sawEventsInWindow == true)
        val hasOsSignal = hasLedgerData || usedLiveProjection || sawEventsToday
        val source = when {
            usedLiveProjection -> MeasurementSource.LEDGER_PLUS_LIVE
            hasLedgerData || sawEventsToday -> MeasurementSource.LEDGER
            else -> MeasurementSource.NONE
        }

        val slices = if (durationByPkg.isEmpty()) {
            emptyList()
        } else {
            buildSlices(durationByPkg, excludedPackages)
        }

        return DayUsageSnapshot(
            totalCountedMinutes = (countedTotalMs / 60_000.0).roundToInt(),
            appSlices = slices,
            totalCountedMillis = countedTotalMs,
            durationMillisByPackage = durationByPkg,
            activeForegroundPackages = activeOpenPackages,
            capturedAtElapsedMs = nowElapsedMs,
            dayStartWallMs = dayStartMs,
            dayEndWallMs = dayEndMs,
            hasOsSignal = hasOsSignal,
            measurementSource = source,
            collectedAtWallMs = nowWallMs,
            lastTimeUsedWallByPackage = lastUsedByPkg
        )
    }

    /**
     * Ensures the ledger has been synced incrementally before reading [date].
     * For historical days that already have finalized ledger rows, skips redundant OS queries.
     */
    suspend fun syncAndReadDay(
        date: IsleDate,
        excludedPackages: Set<String>,
        dayStartHour: Int,
        forceSync: Boolean,
        projectedPackagesFilter: Set<String>? = null,
        buildSlices: (Map<String, Long>, Set<String>) -> List<AppUsageSlice>
    ): DayUsageSnapshot {
        val tz = clock.timeZone()
        val logicalToday = VacationPolicy.logicalDateFor(clock.wallTimeMillis(), dayStartHour.coerceIn(0, 6), tz)
        val isToday = date == logicalToday
        val hasStoredForDate = ledgerDao.countSessionsForDate(date.toIso()) > 0
        val syncState = ledgerDao.getSyncState()
        val needsSync = isToday || forceSync || syncState == null || !hasStoredForDate

        if (needsSync && eventSource.hasUsageAccessPermission() && eventSource.isUserUnlocked()) {
            // Only re-query OS for historical days if we haven't synced past that day yet.
            val shouldQueryOs = isToday ||
                syncState == null ||
                (!hasStoredForDate && date >= logicalToday.minusDays(7))
            if (shouldQueryOs) {
                syncIncremental(dayStartHour = dayStartHour)
            }
        }

        return readDaySnapshotFromLedger(
            date = date,
            excludedPackages = excludedPackages,
            dayStartHour = dayStartHour,
            includeLiveProjection = isToday,
            projectedPackagesFilter = projectedPackagesFilter,
            buildSlices = buildSlices
        )
    }

    companion object {
        const val MAX_BACKFILL_HORIZON_MS: Long = 7L * 24L * 60L * 60L * 1000L
        const val CLOCK_JUMP_THRESHOLD_MS: Long = 2L * 60L * 1000L
        private const val BACKWARD_CLOCK_TOLERANCE_MS: Long = 30_000L
    }
}
