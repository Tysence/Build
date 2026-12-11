package com.example.data.usage

/**
 * Selects the screen-time aggregation source used by [UsageTracker] and [LiveUsageEngine].
 */
enum class ScreenTimeSource {
    /**
     * Reconstructs exact foreground intervals from UsageStatsManager.queryEvents via
     * [ScreenTimeCalculator] (default, supports custom "Day starts at" offsets and 6h lookback).
     */
    EVENTS,

    /**
     * Reads UsageStatsManager.queryUsageStats(INTERVAL_DAILY, dayStart, now), keeping only
     * buckets belonging to the logical day and merging duplicates.
     * Valid only when "Day starts at" is Midnight (0); falls back to [EVENTS] otherwise.
     */
    SYSTEM_DAILY
}

/**
 * Authoritative measurement source that produced a screen-time snapshot or live reading.
 * Recorded on every [DayUsageSnapshot], [LiveUsageSweep], and [LiveUsage] so the pipeline
 * never silently switches or mixes incompatible sources.
 */
enum class MeasurementSource {
    /** Reconstructed from UsageStatsManager.queryEvents() via ScreenTimeCalculator. */
    EVENTS,

    /** Configured directly to UsageStatsManager.INTERVAL_DAILY buckets (midnight-only). */
    SYSTEM_DAILY,

    /**
     * Explicit fallback to reconstructed UsageEvents when SYSTEM_DAILY is active for a
     * midnight-aligned day but INTERVAL_DAILY has no valid/suitable buckets for the reporting
     * window (e.g. right after midnight before first bucket flush, or timezone-skewed bucket).
     */
    EVENTS_FALLBACK,

    /**
     * Explicit fallback to verified INTERVAL_DAILY buckets when EVENTS had zero in-window
     * events for a midnight-aligned day (e.g. OS event-log eviction or delayed flush).
     */
    SYSTEM_DAILY_FALLBACK,

    /** No OS signal available (missing usage permission, null service, or future window). */
    NONE
}

object ScreenTimeConfig {
    /**
     * Active screen-time source. Defaults to [ScreenTimeSource.SYSTEM_DAILY] so midnight-aligned
     * days prioritize Android's authoritative system-aggregated INTERVAL_DAILY statistics (with
     * explicit non-mixing fallback to EVENTS when unsuitable, such as custom dayStartHour != 0,
     * timezone-skewed buckets, or uninitialized post-midnight buckets).
     */
    @Volatile
    var SOURCE: ScreenTimeSource = ScreenTimeSource.SYSTEM_DAILY

    /**
     * Controls whether offline usage diagnostics (for today, yesterday, and recent history) are
     * included inside Build's JSON backup export for calibration against Digital Wellbeing.
     */
    const val INCLUDE_USAGE_DIAGNOSTICS_IN_EXPORT: Boolean = true
}
