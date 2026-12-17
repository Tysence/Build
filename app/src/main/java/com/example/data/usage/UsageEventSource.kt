package com.example.data.usage

/**
 * Abstraction over Android's `UsageStatsManager` + `PowerManager` + `KeyguardManager` +
 * `UserManager` + `AppOpsManager` for the System Ingestion Layer.
 *
 * Keeps [UsageLedgerSynchronizer] 100% deterministic and unit-testable without mocking Android
 * framework internals.
 */
interface UsageEventSource {
    fun hasUsageAccessPermission(): Boolean
    fun isUserUnlocked(): Boolean
    fun isScreenInteractive(): Boolean
    fun isKeyguardLocked(): Boolean
    fun apiLevel(): Int
    fun resolveAlwaysExcludedPackages(): Set<String>
    fun resolveLauncherPackages(): Set<String>
    fun queryEvents(beginTimeUtcMs: Long, endTimeUtcMs: Long): List<RawUsageEvent>
}
