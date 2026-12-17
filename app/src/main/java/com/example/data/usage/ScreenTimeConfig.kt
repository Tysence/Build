package com.example.data.usage

/**
 * Selects the screen-time aggregation source used by [UsageTracker] and [LiveUsageEngine].
 *
 * Per the event-sourced architecture, [EVENTS] (UsageStatsManager.queryEvents / API 35+
 * UsageEventsQuery persisted into Room's canonical `usage_sessions` + `screen_intervals` ledger)
 * is the sole authoritative source of truth for daily and weekly screen-time calculations.
 */
enum class ScreenTimeSource {
    /**
     * Event-sourced reconstruction from UsageStatsManager.queryEvents() / API 35+ UsageEventsQuery
     * via [SessionReconstructionEngine] and persisted Room ledger (sole authoritative source).
     */
    EVENTS,

    /**
     * Retained only for offline diagnostic comparison and pre-install historical estimation;
     * NEVER used as the source of truth for active daily or weekly calculations.
     */
    SYSTEM_DAILY
}

/**
 * Authoritative measurement source that produced a screen-time snapshot or live reading.
 */
enum class MeasurementSource {
    /** Reconstructed from UsageStatsManager.queryEvents() / UsageEventsQuery via SessionReconstructionEngine. */
    EVENTS,

    /** Read from immutable finalized sessions persisted in Room's canonical ledger (`usage_sessions` + `screen_intervals`). */
    LEDGER,

    /** Combined immutable persisted Room ledger + ephemeral in-flight live projection for currently open sessions. */
    LEDGER_PLUS_LIVE,

    /** Retained for diagnostic reporting only (never used for active daily/weekly totals). */
    SYSTEM_DAILY,

    /** Explicit event-based fallback indicator retained for backward compatibility. */
    EVENTS_FALLBACK,

    /** Diagnostic-only indicator; not used for active daily/weekly totals. */
    SYSTEM_DAILY_FALLBACK,

    /** No OS signal or persisted ledger data available (missing usage permission, null service, or future window). */
    NONE
}

object ScreenTimeConfig {
    /**
     * Sole authoritative screen-time source: UsageEvents event-sourced pipeline persisted to Room.
     * queryUsageStats() / INTERVAL_DAILY is banned from active daily & weekly calculations.
     */
    @Volatile
    var SOURCE: ScreenTimeSource = ScreenTimeSource.EVENTS

    /**
     * Controls whether offline usage diagnostics (for today, yesterday, and recent history) are
     * included inside Build's JSON backup export for calibration against Digital Wellbeing.
     */
    const val INCLUDE_USAGE_DIAGNOSTICS_IN_EXPORT: Boolean = true
}
