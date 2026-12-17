package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.usage.SessionReconstructionEngine
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageLedgerDao {

    // ---- usage_sessions ----

    @Query("SELECT * FROM usage_sessions WHERE local_date = :localDate ORDER BY start_utc_ms ASC")
    fun observeSessionsForDate(localDate: String): Flow<List<UsageSessionEntity>>

    @Query("SELECT * FROM usage_sessions WHERE local_date = :localDate ORDER BY start_utc_ms ASC")
    suspend fun getSessionsForDate(localDate: String): List<UsageSessionEntity>

    @Query("SELECT * FROM usage_sessions WHERE local_date >= :startDateIso AND local_date <= :endDateIso ORDER BY start_utc_ms ASC")
    suspend fun getSessionsInDateRange(startDateIso: String, endDateIso: String): List<UsageSessionEntity>

    @Query("SELECT COUNT(*) FROM usage_sessions WHERE local_date = :localDate")
    suspend fun countSessionsForDate(localDate: String): Int

    @Query("SELECT session_id FROM usage_sessions WHERE local_date IN (:dates) AND is_finalized = 1")
    suspend fun getFinalizedSessionIdsForDates(dates: List<String>): List<String>

    @Query("SELECT DISTINCT local_date FROM usage_sessions WHERE is_finalized = 1 ORDER BY local_date DESC")
    suspend fun getFinalizedDates(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSessionsIgnore(sessions: List<UsageSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionsReplace(sessions: List<UsageSessionEntity>)

    @Query("UPDATE usage_sessions SET is_finalized = 1 WHERE local_date <= :dateIso AND end_utc_ms <= :sealCutoffUtcMs")
    suspend fun sealSessionsOlderThan(dateIso: String, sealCutoffUtcMs: Long)

    @Query("DELETE FROM usage_sessions")
    suspend fun clearUsageSessions()

    // ---- screen_intervals ----

    @Query("SELECT * FROM screen_intervals WHERE local_date = :localDate ORDER BY start_utc_ms ASC")
    fun observeScreenIntervalsForDate(localDate: String): Flow<List<ScreenIntervalEntity>>

    @Query("SELECT * FROM screen_intervals WHERE local_date = :localDate ORDER BY start_utc_ms ASC")
    suspend fun getScreenIntervalsForDate(localDate: String): List<ScreenIntervalEntity>

    @Query("SELECT COALESCE(SUM(duration_ms), 0) FROM screen_intervals WHERE local_date = :localDate")
    suspend fun getTotalScreenIntervalMillisForDate(localDate: String): Long

    @Query("DELETE FROM screen_intervals WHERE local_date = :localDate")
    suspend fun deleteScreenIntervalsForDate(localDate: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScreenIntervals(intervals: List<ScreenIntervalEntity>)

    @Query("DELETE FROM screen_intervals")
    suspend fun clearScreenIntervals()

    // ---- sync_state ----

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    fun observeSyncState(): Flow<UsageSyncStateEntity?>

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    suspend fun getSyncState(): UsageSyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: UsageSyncStateEntity)

    @Query("DELETE FROM sync_state")
    suspend fun clearSyncState()

    /**
     * Atomically commits newly reconstructed closed sessions without ever overwriting already
     * sealed (`is_finalized = 1`) historical sessions or frozen pre-clock-jump dates, rebuilds
     * non-overlapping `screen_intervals` for all touched dates, and advances `sync_state`.
     */
    @Transaction
    suspend fun commitReconstructedLedgerBatch(
        incomingSessions: List<UsageSessionEntity>,
        nextSyncState: UsageSyncStateEntity,
        sealCutoffUtcMs: Long,
        sealThroughDateIso: String,
        frozenCutoffDateIso: String
    ) {
        val eligible = if (frozenCutoffDateIso.isNotBlank()) {
            incomingSessions.filter { it.localDate > frozenCutoffDateIso }
        } else {
            incomingSessions
        }

        val touchedDates = LinkedHashSet<String>()
        if (eligible.isNotEmpty()) {
            val candidateDates = eligible.map { it.localDate }.distinct()
            val alreadyFinalizedIds = getFinalizedSessionIdsForDates(candidateDates).toHashSet()

            // Never overwrite an already-finalized session row (structural immutability guarantee).
            val toUpsert = eligible.filter { it.sessionId !in alreadyFinalizedIds }
            if (toUpsert.isNotEmpty()) {
                upsertSessionsReplace(toUpsert)
                toUpsert.forEach { touchedDates.add(it.localDate) }
            }
        }

        // Seal any previously stored unfinalized sessions whose closing timestamp is older than
        // the late-arrival buffer.
        if (sealThroughDateIso.isNotBlank() && sealCutoffUtcMs > 0L) {
            sealSessionsOlderThan(dateIso = sealThroughDateIso, sealCutoffUtcMs = sealCutoffUtcMs)
        }

        // Rebuild canonical merged non-overlapping device screen intervals for every touched date
        // from the complete persisted usage_sessions ledger for that date.
        for (dateIso in touchedDates) {
            val allDaySessions = getSessionsForDate(dateIso).map { it.toReconstructed() }
            val merged = SessionReconstructionEngine.computeMergedScreenIntervals(allDaySessions)
            deleteScreenIntervalsForDate(dateIso)
            if (merged.isNotEmpty()) {
                upsertScreenIntervals(
                    merged.map { ScreenIntervalEntity.fromMerged(it, nextSyncState.syncGeneration) }
                )
            }
        }

        upsertSyncState(nextSyncState)
    }

    @Transaction
    suspend fun clearAllLedgerData() {
        clearUsageSessions()
        clearScreenIntervals()
        clearSyncState()
    }
}
