package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.usage.MergedScreenInterval
import com.example.data.usage.ReconstructedUsageSession
import com.example.data.usage.SessionCloseSource
import com.example.data.usage.SessionStartSource

/**
 * Canonical event-sourced ledger of explicitly closed application foreground sessions
 * (added in Room DB v11).
 *
 * Privacy design: raw activity `className` values are used only transiently in memory during
 * reconstruction and are intentionally omitted from SQLite storage.
 */
@Entity(
    tableName = "usage_sessions",
    indices = [
        Index(value = ["local_date", "package_name"]),
        Index(value = ["start_utc_ms"])
    ]
)
data class UsageSessionEntity(
    @PrimaryKey
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "start_utc_ms")
    val startUtcMs: Long,
    @ColumnInfo(name = "end_utc_ms")
    val endUtcMs: Long,
    @ColumnInfo(name = "local_date")
    val localDate: String,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "is_finalized")
    val isFinalized: Boolean,
    @ColumnInfo(name = "is_multi_window_overlap")
    val isMultiWindowOverlap: Boolean,
    @ColumnInfo(name = "start_source")
    val startSource: String,
    @ColumnInfo(name = "close_source")
    val closeSource: String,
    @ColumnInfo(name = "sync_generation")
    val syncGeneration: Long
) {
    fun toReconstructed(): ReconstructedUsageSession = ReconstructedUsageSession(
        sessionId = sessionId,
        packageName = packageName,
        startUtcMs = startUtcMs,
        endUtcMs = endUtcMs,
        localDate = localDate,
        durationMs = durationMs,
        isFinalized = isFinalized,
        isMultiWindowOverlap = isMultiWindowOverlap,
        startSource = runCatching { SessionStartSource.valueOf(startSource) }
            .getOrDefault(SessionStartSource.ACTIVITY_RESUMED),
        closeSource = runCatching { SessionCloseSource.valueOf(closeSource) }
            .getOrDefault(SessionCloseSource.ACTIVITY_PAUSED)
    )

    companion object {
        fun fromReconstructed(
            session: ReconstructedUsageSession,
            syncGeneration: Long
        ): UsageSessionEntity = UsageSessionEntity(
            sessionId = session.sessionId,
            packageName = session.packageName,
            startUtcMs = session.startUtcMs,
            endUtcMs = session.endUtcMs,
            localDate = session.localDate,
            durationMs = session.durationMs,
            isFinalized = session.isFinalized,
            isMultiWindowOverlap = session.isMultiWindowOverlap,
            startSource = session.startSource.name,
            closeSource = session.closeSource.name,
            syncGeneration = syncGeneration
        )
    }
}

/**
 * Merged, non-overlapping device-level screen-on intervals derived from the mathematical union
 * of all counted [UsageSessionEntity] intervals for each [localDate] (added in Room DB v11).
 */
@Entity(
    tableName = "screen_intervals",
    indices = [
        Index(value = ["local_date", "start_utc_ms"])
    ]
)
data class ScreenIntervalEntity(
    @PrimaryKey
    @ColumnInfo(name = "interval_id")
    val intervalId: String,
    @ColumnInfo(name = "start_utc_ms")
    val startUtcMs: Long,
    @ColumnInfo(name = "end_utc_ms")
    val endUtcMs: Long,
    @ColumnInfo(name = "local_date")
    val localDate: String,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "sync_generation")
    val syncGeneration: Long
) {
    companion object {
        fun fromMerged(
            interval: MergedScreenInterval,
            syncGeneration: Long
        ): ScreenIntervalEntity = ScreenIntervalEntity(
            intervalId = interval.intervalId,
            startUtcMs = interval.startUtcMs,
            endUtcMs = interval.endUtcMs,
            localDate = interval.localDate,
            durationMs = interval.durationMs,
            syncGeneration = syncGeneration
        )
    }
}

/**
 * Singleton ingestion watermark and clock/timezone/boot integrity metadata (added in Room DB v11).
 */
@Entity(tableName = "sync_state")
data class UsageSyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "last_ingested_event_utc_ms")
    val lastIngestedEventUtcMs: Long = 0L,
    @ColumnInfo(name = "earliest_ingested_utc_ms")
    val earliestIngestedUtcMs: Long = 0L,
    @ColumnInfo(name = "last_boot_count")
    val lastBootCount: Int = -1,
    @ColumnInfo(name = "last_known_timezone_id")
    val lastKnownTimezoneId: String = "",
    @ColumnInfo(name = "last_sync_wall_utc_ms")
    val lastSyncWallUtcMs: Long = 0L,
    @ColumnInfo(name = "last_sync_elapsed_ms")
    val lastSyncElapsedMs: Long = 0L,
    @ColumnInfo(name = "last_device_boundary_utc_ms")
    val lastDeviceBoundaryUtcMs: Long = 0L,
    @ColumnInfo(name = "sync_generation")
    val syncGeneration: Long = 0L,
    @ColumnInfo(name = "clock_freeze_cutoff_date_iso")
    val clockFreezeCutoffDateIso: String = ""
) {
    companion object {
        const val SINGLETON_ID: Int = 1
    }
}
