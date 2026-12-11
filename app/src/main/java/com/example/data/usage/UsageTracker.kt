package com.example.data.usage

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import com.example.data.local.AppCategory
import com.example.data.local.AppUsageSlice
import com.example.domain.IsleDate
import com.example.domain.VacationPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

data class LaunchableAppInfo(
    val packageName: String,
    val label: String,
    val isSuggestedEssential: Boolean,
    val category: AppCategory = AppCategory.OTHER,
    val dominantColorArgb: Long = 0xFF2ECC71L
)

data class DayUsageSnapshot(
    val totalCountedMinutes: Int,
    val appSlices: List<AppUsageSlice>,
    val totalCountedMillis: Long = totalCountedMinutes.toLong() * 60_000L,
    val durationMillisByPackage: Map<String, Long> = emptyMap(),
    val activeForegroundPackages: Set<String> = emptySet(),
    val capturedAtElapsedMs: Long = 0L,
    val dayStartWallMs: Long = 0L,
    val dayEndWallMs: Long = 0L,
    val hasOsSignal: Boolean = true,
    val measurementSource: MeasurementSource = MeasurementSource.EVENTS,
    val collectedAtWallMs: Long = 0L,
    val lastTimeUsedWallByPackage: Map<String, Long> = emptyMap()
)

class UsageTracker(private val context: Context) {

    private data class UsageCacheKey(
        val date: IsleDate,
        val dayStartHour: Int,
        val excludedPackages: Set<String>,
        val source: ScreenTimeSource,
        val timeZoneId: String,
        val utcOffsetMs: Int
    )

    private data class UsageCacheEntry(
        val cachedAtElapsedMs: Long,
        val snapshot: DayUsageSnapshot
    )

    private val colorCache = ConcurrentHashMap<String, Long>()
    private val categoryCache = ConcurrentHashMap<String, AppCategory>()
    private val snapshotCache = ConcurrentHashMap<UsageCacheKey, UsageCacheEntry>()

    fun invalidateCache() {
        snapshotCache.clear()
    }

    fun hasUsageAccessPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun createUsageAccessIntent(): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Resolves the active default launcher package via CATEGORY_HOME (declared in <queries>).
     */
    fun resolveDefaultHomePackage(): String? {
        val pm = context.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()
        val pkg = resolved?.activityInfo?.packageName
        return pkg?.takeIf { it.isNotBlank() && it != "android" }
    }

    /**
     * Lists user-launchable apps via the standard LAUNCHER intent declared in <queries>
     * (never QUERY_ALL_PACKAGES). Includes Build so users can exclude it if desired.
     */
    fun getLaunchableApps(): List<LaunchableAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val map = LinkedHashMap<String, LaunchableAppInfo>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (map.containsKey(pkg)) continue
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            val appInfo = info.activityInfo?.applicationInfo
            val cat = resolveCategory(pkg, label, appInfo)
            val dominant = resolveDominantColor(pm, pkg)
            map[pkg] = LaunchableAppInfo(
                packageName = pkg,
                label = label,
                isSuggestedEssential = isSuggestedEssential(pkg, label),
                category = cat,
                dominantColorArgb = dominant
            )
        }

        return map.values.sortedWith(
            compareByDescending<LaunchableAppInfo> { it.isSuggestedEssential }
                .thenBy { it.label.lowercase() }
        )
    }

    /**
     * Single shared screen-time source feeding Trend, Stats, rollover, limits, and the guard.
     * Built on pure Kotlin [ScreenTimeCalculator] + thin UsageStatsManager.queryEvents adapter,
     * with a 15-second in-memory cache.
     */
    fun readRealUsageForDate(
        date: IsleDate,
        excludedPackages: Set<String>,
        dayStartHour: Int = 0,
        forceRefresh: Boolean = false
    ): DayUsageSnapshot {
        if (!hasUsageAccessPermission()) {
            return DayUsageSnapshot(
                totalCountedMinutes = 0,
                appSlices = emptyList(),
                hasOsSignal = false,
                measurementSource = MeasurementSource.NONE,
                collectedAtWallMs = System.currentTimeMillis()
            )
        }

        val safeDayStartHour = dayStartHour.coerceIn(0, 6)
        val timeZone = TimeZone.getDefault()
        val effectiveSource = ScreenTimeCalculator.effectiveSource(
            configuredSource = ScreenTimeConfig.SOURCE,
            dayStartHour = safeDayStartHour
        )
        val cacheKey = UsageCacheKey(
            date = date,
            dayStartHour = safeDayStartHour,
            excludedPackages = excludedPackages,
            source = effectiveSource,
            timeZoneId = timeZone.id,
            utcOffsetMs = timeZone.getOffset(System.currentTimeMillis())
        )
        val lookupElapsed = SystemClock.elapsedRealtime()
        if (!forceRefresh) {
            val cached = synchronized(snapshotCache) { snapshotCache[cacheKey] }
            if (cached != null && (lookupElapsed - cached.cachedAtElapsedMs) in 0L until CACHE_TTL_MS) {
                return cached.snapshot
            }
        }

        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return DayUsageSnapshot(
                totalCountedMinutes = 0,
                appSlices = emptyList(),
                hasOsSignal = false,
                measurementSource = MeasurementSource.NONE,
                collectedAtWallMs = System.currentTimeMillis()
            )

        val (dayStartMs, dayEndMs) = date.dayWindowMillis(safeDayStartHour, timeZone)
        val captureNowMs = System.currentTimeMillis()
        val captureNowElapsed = SystemClock.elapsedRealtime()
        val windowEndMs = minOf(dayEndMs, captureNowMs)
        if (windowEndMs <= dayStartMs) {
            return DayUsageSnapshot(
                totalCountedMinutes = 0,
                appSlices = emptyList(),
                totalCountedMillis = 0L,
                durationMillisByPackage = emptyMap(),
                activeForegroundPackages = emptySet(),
                capturedAtElapsedMs = captureNowElapsed,
                dayStartWallMs = dayStartMs,
                dayEndWallMs = dayEndMs,
                hasOsSignal = false,
                measurementSource = MeasurementSource.NONE,
                collectedAtWallMs = captureNowMs
            )
        }

        val alwaysExcluded = resolveAlwaysExcludedPackages()
        var hasOsSignal = false
        var actualSource = MeasurementSource.NONE
        val isPastDay = captureNowMs >= dayEndMs
        val result = when (effectiveSource) {
            ScreenTimeSource.SYSTEM_DAILY -> {
                val buckets = querySystemDailyBuckets(usageStatsManager, dayStartMs, dayEndMs)
                val detailed = ScreenTimeCalculator.calculateFromSystemDailyDetailed(
                    buckets = buckets,
                    dayStartMs = dayStartMs,
                    alwaysExcludedPackages = alwaysExcluded,
                    userExcludedPackages = excludedPackages,
                    dayEndMs = dayEndMs,
                    windowEndMs = windowEndMs
                )
                val dailySuitable = detailed.acceptedBucketCount > 0 &&
                    !detailed.timezoneSkewDetected &&
                    (detailed.result.allAppsTotalMillis > 0L || isPastDay)
                if (dailySuitable) {
                    hasOsSignal = true
                    actualSource = MeasurementSource.SYSTEM_DAILY
                    detailed.result
                } else {
                    // Explicit single-source fallback to UsageEvents when INTERVAL_DAILY has not
                    // flushed yet (e.g. just after midnight), is empty, or is timezone-skewed.
                    // Never mixes totals across sources.
                    val closeOpenAtEnd = if (isPastDay) true else isScreenInteractiveAndUnlocked()
                    val queryStartMs = (dayStartMs - ScreenTimeCalculator.LOOKBACK_MILLIS).coerceAtLeast(0L)
                    val queryEndMs = if (isPastDay) {
                        minOf(captureNowMs, dayEndMs + ScreenTimeCalculator.POST_WINDOW_PEEK_MILLIS)
                    } else {
                        windowEndMs
                    }
                    val rawEvents = queryRawEvents(usageStatsManager, queryStartMs, queryEndMs)
                    val eventsResult = ScreenTimeCalculator.calculate(
                        events = rawEvents,
                        dayStartMs = dayStartMs,
                        windowEndMs = windowEndMs,
                        alwaysExcludedPackages = alwaysExcluded,
                        userExcludedPackages = excludedPackages,
                        closeOpenSessionsAtWindowEnd = closeOpenAtEnd
                    )
                    val hasInWindowEvents = rawEvents.any { ev ->
                        if (isPastDay) {
                            ev.timestampMs >= dayStartMs && ev.timestampMs < dayEndMs
                        } else {
                            ev.timestampMs in dayStartMs..windowEndMs
                        }
                    }
                    if (eventsResult.allAppsTotalMillis > 0L || hasInWindowEvents) {
                        hasOsSignal = true
                        actualSource = MeasurementSource.EVENTS_FALLBACK
                        eventsResult
                    } else if (detailed.acceptedBucketCount > 0) {
                        hasOsSignal = true
                        actualSource = MeasurementSource.SYSTEM_DAILY
                        detailed.result
                    } else {
                        hasOsSignal = false
                        actualSource = MeasurementSource.NONE
                        detailed.result
                    }
                }
            }
            ScreenTimeSource.EVENTS -> {
                val closeOpenAtEnd = if (isPastDay) true else isScreenInteractiveAndUnlocked()
                val queryStartMs = (dayStartMs - ScreenTimeCalculator.LOOKBACK_MILLIS).coerceAtLeast(0L)
                val queryEndMs = if (isPastDay) {
                    minOf(captureNowMs, dayEndMs + ScreenTimeCalculator.POST_WINDOW_PEEK_MILLIS)
                } else {
                    windowEndMs
                }
                val rawEvents = queryRawEvents(usageStatsManager, queryStartMs, queryEndMs)
                val eventsResult = ScreenTimeCalculator.calculate(
                    events = rawEvents,
                    dayStartMs = dayStartMs,
                    windowEndMs = windowEndMs,
                    alwaysExcludedPackages = alwaysExcluded,
                    userExcludedPackages = excludedPackages,
                    closeOpenSessionsAtWindowEnd = closeOpenAtEnd
                )
                val hasInWindowEvents = rawEvents.any { ev ->
                    if (isPastDay) {
                        ev.timestampMs >= dayStartMs && ev.timestampMs < dayEndMs
                    } else {
                        ev.timestampMs in dayStartMs..windowEndMs
                    }
                }
                if (eventsResult.allAppsTotalMillis == 0L && !hasInWindowEvents && safeDayStartHour == 0) {
                    // Explicit fallback when Android evicted old UsageEvents or OEM delayed flushing:
                    // recover from verified INTERVAL_DAILY buckets instead of falsely reporting zero,
                    // recording MeasurementSource.SYSTEM_DAILY_FALLBACK (never mixing EVENTS + DAILY).
                    val fallbackBuckets = querySystemDailyBuckets(usageStatsManager, dayStartMs, dayEndMs)
                    val fallbackResult = ScreenTimeCalculator.calculateFromSystemDaily(
                        buckets = fallbackBuckets,
                        dayStartMs = dayStartMs,
                        alwaysExcludedPackages = alwaysExcluded,
                        userExcludedPackages = excludedPackages,
                        dayEndMs = dayEndMs,
                        windowEndMs = windowEndMs
                    )
                    if (fallbackResult.allAppsTotalMillis > 0L) {
                        hasOsSignal = true
                        actualSource = MeasurementSource.SYSTEM_DAILY_FALLBACK
                        fallbackResult
                    } else {
                        val hasDailyBucketForDay = fallbackBuckets.any {
                            ScreenTimeCalculator.bucketBelongsToDay(it, dayStartMs, dayEndMs)
                        }
                        hasOsSignal = rawEvents.isNotEmpty() || hasDailyBucketForDay
                        actualSource = when {
                            rawEvents.isNotEmpty() -> MeasurementSource.EVENTS
                            hasDailyBucketForDay -> MeasurementSource.SYSTEM_DAILY_FALLBACK
                            else -> MeasurementSource.NONE
                        }
                        eventsResult
                    }
                } else {
                    hasOsSignal = hasInWindowEvents || eventsResult.allAppsTotalMillis > 0L
                    actualSource = if (hasOsSignal) MeasurementSource.EVENTS else MeasurementSource.NONE
                    eventsResult
                }
            }
        }

        val slices = buildAppSlices(
            durationMillisByPackage = result.durationMillisByPackage,
            excludedPackages = excludedPackages
        )

        val snapshot = DayUsageSnapshot(
            totalCountedMinutes = result.countedTotalMinutes,
            appSlices = slices,
            totalCountedMillis = result.countedTotalMillis,
            durationMillisByPackage = result.durationMillisByPackage,
            activeForegroundPackages = result.activeForegroundPackages,
            capturedAtElapsedMs = captureNowElapsed,
            dayStartWallMs = dayStartMs,
            dayEndWallMs = dayEndMs,
            hasOsSignal = hasOsSignal,
            measurementSource = actualSource,
            collectedAtWallMs = captureNowMs,
            lastTimeUsedWallByPackage = result.lastTimeUsedWallByPackage
        )

        synchronized(snapshotCache) {
            if (snapshotCache.size > 24) {
                snapshotCache.clear()
            }
            val existing = snapshotCache[cacheKey]
            if (existing == null || captureNowElapsed >= existing.cachedAtElapsedMs) {
                snapshotCache[cacheKey] = UsageCacheEntry(cachedAtElapsedMs = captureNowElapsed, snapshot = snapshot)
            }
        }
        return snapshot
    }

    fun buildAppSlices(
        durationMillisByPackage: Map<String, Long>,
        excludedPackages: Set<String>
    ): List<AppUsageSlice> {
        val pm = context.packageManager
        val launchableMap = getLaunchableApps().associateBy { it.packageName }

        return durationMillisByPackage.entries
            .mapNotNull { (pkg, ms) ->
                val displayMinutes = (ms / 60_000.0).roundToInt()
                if (displayMinutes <= 0) return@mapNotNull null
                val launchInfo = launchableMap[pkg]
                val label = launchInfo?.label ?: resolveLabelSafe(pm, pkg)
                val category = launchInfo?.category ?: resolveCategoryFromPackage(pm, pkg, label)
                val dominant = launchInfo?.dominantColorArgb ?: resolveDominantColor(pm, pkg)
                AppUsageSlice(
                    packageName = pkg,
                    appLabel = label,
                    minutes = displayMinutes,
                    isExcluded = pkg in excludedPackages,
                    isSuggestedEssential = launchInfo?.isSuggestedEssential ?: isSuggestedEssential(pkg, label),
                    category = category,
                    dominantColorArgb = dominant
                )
            }
            .sortedByDescending { durationMillisByPackage[it.packageName] ?: (it.minutes * 60_000L) }
    }

    /**
     * Collects a structured offline calibration snapshot for [date] suitable for millisecond-level
     * comparison against an observed Android Digital Wellbeing reference via
     * [DigitalWellbeingCalibrationDiagnostic.compare].
     */
    fun collectDayCalibrationSnapshot(
        date: IsleDate,
        dayStartHour: Int,
        excludedPackages: Set<String>
    ): DayCalibrationSnapshot {
        val safeDayStartHour = dayStartHour.coerceIn(0, 6)
        val timeZone = TimeZone.getDefault()
        val nowMs = System.currentTimeMillis()
        val (dayStartMs, dayEndMs) = date.dayWindowMillis(safeDayStartHour, timeZone)
        val windowEndMs = minOf(dayEndMs, nowMs)
        val isCurrentDay = nowMs in dayStartMs until dayEndMs
        val utcOffsetMs = timeZone.getOffset(nowMs)
        val alwaysExcluded = resolveAlwaysExcludedPackages()
        val hasPerm = hasUsageAccessPermission()
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

        if (!hasPerm || usageStatsManager == null || windowEndMs <= dayStartMs) {
            return DayCalibrationSnapshot(
                dateIso = date.toIso(),
                scenario = if (isCurrentDay) CalibrationScenario.CURRENT_DAY else CalibrationScenario.HISTORICAL_DAY,
                timeZoneId = timeZone.id,
                utcOffsetMs = utcOffsetMs,
                dayStartHour = safeDayStartHour,
                dayStartMs = dayStartMs,
                dayEndMs = dayEndMs,
                windowEndMs = windowEndMs,
                collectedAtWallMs = nowMs,
                alwaysExcludedPackages = alwaysExcluded,
                userExcludedPackages = excludedPackages,
                activeMeasurementSource = MeasurementSource.NONE,
                buildCountedTotalMs = 0L,
                buildAllAppsTotalMs = 0L,
                systemDailyCountedTotalMs = 0L,
                systemDailyAllAppsTotalMs = 0L,
                eventsForegroundCountedTotalMs = 0L,
                eventsForegroundAllAppsTotalMs = 0L,
                eventsVisibleAllAppsTotalMs = 0L,
                rawDailyBucketCount = 0,
                acceptedDailyBucketCount = 0,
                overlappingBucketsDeduplicated = 0,
                timezoneSkewDetected = false,
                deviceShutdownCount = 0,
                deviceStartupCount = 0,
                lastStartupTimestampMs = null,
                hasPostMidnightActivity = false,
                firstEventTimeMs = null,
                lastEventTimeMs = null,
                eventCountsByType = emptyMap(),
                packages = emptyList()
            )
        }

        val launchableSet = getLaunchableApps().map { it.packageName }.toSet()
        val isPastDay = nowMs >= dayEndMs
        val closeOpenAtEnd = if (isPastDay) true else isScreenInteractiveAndUnlocked()
        val queryStartMs = (dayStartMs - ScreenTimeCalculator.LOOKBACK_MILLIS).coerceAtLeast(0L)
        val queryEndMs = if (isPastDay) {
            minOf(nowMs, dayEndMs + ScreenTimeCalculator.POST_WINDOW_PEEK_MILLIS)
        } else {
            windowEndMs
        }

        val scan = queryRawEventsWithStats(usageStatsManager, queryStartMs, queryEndMs)
        val fgResult = ScreenTimeCalculator.calculate(
            events = scan.events,
            dayStartMs = dayStartMs,
            windowEndMs = windowEndMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            closeOpenSessionsAtWindowEnd = closeOpenAtEnd
        )
        val visResult = ScreenTimeCalculator.calculateVisible(
            events = scan.events,
            dayStartMs = dayStartMs,
            windowEndMs = windowEndMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            closeOpenSessionsAtWindowEnd = closeOpenAtEnd
        )
        val dailyBuckets = querySystemDailyBuckets(usageStatsManager, dayStartMs, dayEndMs)
        val dailyDetailed = ScreenTimeCalculator.calculateFromSystemDailyDetailed(
            buckets = dailyBuckets,
            dayStartMs = dayStartMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            dayEndMs = dayEndMs,
            windowEndMs = windowEndMs
        )
        val sysDailyResult = dailyDetailed.result
        val actualSnapshot = readRealUsageForDate(
            date = date,
            excludedPackages = excludedPackages,
            dayStartHour = safeDayStartHour,
            forceRefresh = true
        )

        val allPackages = LinkedHashSet<String>().apply {
            addAll(actualSnapshot.durationMillisByPackage.keys)
            addAll(fgResult.durationMillisByPackage.keys)
            addAll(visResult.durationMillisByPackage.keys)
            addAll(sysDailyResult.durationMillisByPackage.keys)
        }
        val pkgEntries = allPackages
            .sortedByDescending { pkg ->
                maxOf(
                    actualSnapshot.durationMillisByPackage[pkg] ?: 0L,
                    sysDailyResult.durationMillisByPackage[pkg] ?: 0L,
                    fgResult.durationMillisByPackage[pkg] ?: 0L,
                    visResult.durationMillisByPackage[pkg] ?: 0L
                )
            }
            .map { pkg ->
                PackageCalibrationEntry(
                    packageName = pkg,
                    isLaunchable = pkg in launchableSet,
                    isExcluded = pkg in excludedPackages,
                    buildAuthoritativeMs = actualSnapshot.durationMillisByPackage[pkg] ?: 0L,
                    systemDailyMs = sysDailyResult.durationMillisByPackage[pkg] ?: 0L,
                    eventsForegroundMs = fgResult.durationMillisByPackage[pkg] ?: 0L,
                    eventsVisibleMs = visResult.durationMillisByPackage[pkg] ?: 0L
                )
            }

        val shutdownCount = scan.eventCountsByType["DEVICE_SHUTDOWN"] ?: 0
        val startupCount = scan.eventCountsByType["DEVICE_STARTUP"] ?: 0
        val lastStartupTs = scan.events
            .asReversed()
            .firstOrNull { it.kind == UsageEventKind.DEVICE_STARTUP }
            ?.timestampMs
        val postMidnightCutoff = dayStartMs + 30L * 60_000L
        val hasPostMidnight = scan.events.any { ev ->
            ev.timestampMs in dayStartMs..postMidnightCutoff &&
                (ev.kind == UsageEventKind.ACTIVITY_RESUMED || ev.kind == UsageEventKind.ACTIVITY_PAUSED)
        }
        val scenario = when {
            shutdownCount > 0 || startupCount > 0 -> CalibrationScenario.POST_RESTART
            isCurrentDay && (windowEndMs - dayStartMs) <= 30L * 60_000L -> CalibrationScenario.POST_MIDNIGHT
            isCurrentDay -> CalibrationScenario.CURRENT_DAY
            else -> CalibrationScenario.HISTORICAL_DAY
        }
        val buildAllAppsTotalMs = actualSnapshot.durationMillisByPackage.values.sum()

        return DayCalibrationSnapshot(
            dateIso = date.toIso(),
            scenario = scenario,
            timeZoneId = timeZone.id,
            utcOffsetMs = utcOffsetMs,
            dayStartHour = safeDayStartHour,
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            windowEndMs = windowEndMs,
            collectedAtWallMs = nowMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            activeMeasurementSource = actualSnapshot.measurementSource,
            buildCountedTotalMs = actualSnapshot.totalCountedMillis,
            buildAllAppsTotalMs = buildAllAppsTotalMs,
            systemDailyCountedTotalMs = sysDailyResult.countedTotalMillis,
            systemDailyAllAppsTotalMs = sysDailyResult.allAppsTotalMillis,
            eventsForegroundCountedTotalMs = fgResult.countedTotalMillis,
            eventsForegroundAllAppsTotalMs = fgResult.allAppsTotalMillis,
            eventsVisibleAllAppsTotalMs = visResult.allAppsTotalMillis,
            rawDailyBucketCount = dailyDetailed.rawBucketCount,
            acceptedDailyBucketCount = dailyDetailed.acceptedBucketCount,
            overlappingBucketsDeduplicated = dailyDetailed.overlappingBucketsDeduplicated,
            timezoneSkewDetected = dailyDetailed.timezoneSkewDetected,
            deviceShutdownCount = shutdownCount,
            deviceStartupCount = startupCount,
            lastStartupTimestampMs = lastStartupTs,
            hasPostMidnightActivity = hasPostMidnight,
            firstEventTimeMs = scan.firstEventTimeMs,
            lastEventTimeMs = scan.lastEventTimeMs,
            eventCountsByType = scan.eventCountsByType,
            packages = pkgEntries
        )
    }

    /**
     * Collects offline calibration diagnostics for [today], [yesterday], and recent history
     * comparing SYSTEM_DAILY, EVENTS (foreground), and EVENTS (visible), along with launchable
     * flags, timezone/boundary metadata, bucket deduplication stats, restart/midnight flags,
     * and explicit Digital Wellbeing verification status.
     */
    fun collectUsageDiagnosticsJson(
        today: IsleDate,
        yesterday: IsleDate,
        dayStartHour: Int,
        excludedPackages: Set<String>,
        historicalDaysCount: Int = 7
    ): JSONObject {
        val safeDayStartHour = dayStartHour.coerceIn(0, 6)
        val timeZone = TimeZone.getDefault()
        val nowMs = System.currentTimeMillis()
        val hasPerm = hasUsageAccessPermission()
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val launchableSet = getLaunchableApps().map { it.packageName }.toSet()
        val alwaysExcluded = resolveAlwaysExcludedPackages()

        val historyArray = JSONArray()
        val safeHistoryDays = historicalDaysCount.coerceIn(1, 14)
        for (offset in 0 until safeHistoryDays) {
            val d = today.plusDays(-offset)
            val snap = collectDayCalibrationSnapshot(
                date = d,
                dayStartHour = safeDayStartHour,
                excludedPackages = excludedPackages
            )
            historyArray.put(DigitalWellbeingCalibrationDiagnostic.snapshotToJson(snap))
        }

        return JSONObject().apply {
            put("deviceModel", Build.MODEL ?: "")
            put("sdkInt", Build.VERSION.SDK_INT)
            put("timeZoneId", timeZone.id)
            put("utcOffsetMinutes", timeZone.getOffset(nowMs) / 60_000)
            put("configuredSource", ScreenTimeConfig.SOURCE.name)
            put("effectiveSource", ScreenTimeCalculator.effectiveSource(ScreenTimeConfig.SOURCE, safeDayStartHour).name)
            put("dayStartHour", safeDayStartHour)
            put("hasUsagePermission", hasPerm)
            put("calibrationVerificationStatus", CalibrationVerificationStatus.UNVERIFIED_NO_DEVICE_REFERENCE.name)
            put("deviceCalibrationVerified", false)
            put("days", JSONObject().apply {
                put(
                    "today",
                    buildDayDiagnosticsJson(
                        date = today,
                        dayStartHour = safeDayStartHour,
                        excludedPackages = excludedPackages,
                        alwaysExcluded = alwaysExcluded,
                        launchablePackages = launchableSet,
                        usageStatsManager = if (hasPerm) usageStatsManager else null
                    )
                )
                put(
                    "yesterday",
                    buildDayDiagnosticsJson(
                        date = yesterday,
                        dayStartHour = safeDayStartHour,
                        excludedPackages = excludedPackages,
                        alwaysExcluded = alwaysExcluded,
                        launchablePackages = launchableSet,
                        usageStatsManager = if (hasPerm) usageStatsManager else null
                    )
                )
            })
            put("calibrationHistory", historyArray)
        }
    }

    private fun buildDayDiagnosticsJson(
        date: IsleDate,
        dayStartHour: Int,
        excludedPackages: Set<String>,
        alwaysExcluded: Set<String>,
        launchablePackages: Set<String>,
        usageStatsManager: UsageStatsManager?
    ): JSONObject {
        val timeZone = TimeZone.getDefault()
        val (dayStartMs, dayEndMs) = date.dayWindowMillis(dayStartHour, timeZone)
        val nowMs = System.currentTimeMillis()
        val windowEndMs = minOf(dayEndMs, nowMs)
        val systemDailyValid = dayStartHour == 0

        if (usageStatsManager == null || windowEndMs <= dayStartMs) {
            return JSONObject().apply {
                put("dateIso", date.toIso())
                put("timeZoneId", timeZone.id)
                put("dayStartMs", dayStartMs)
                put("windowEndMs", windowEndMs)
                put("systemDailyValid", systemDailyValid)
                put("firstEventTimeMs", JSONObject.NULL)
                put("lastEventTimeMs", JSONObject.NULL)
                put("eventCountsByType", JSONObject())
                put("totals", JSONObject())
                put("packages", JSONArray())
            }
        }

        val isPastDay = nowMs >= dayEndMs
        val closeOpenAtEnd = if (isPastDay) true else isScreenInteractiveAndUnlocked()
        val queryStartMs = (dayStartMs - ScreenTimeCalculator.LOOKBACK_MILLIS).coerceAtLeast(0L)
        val queryEndMs = if (isPastDay) {
            minOf(nowMs, dayEndMs + ScreenTimeCalculator.POST_WINDOW_PEEK_MILLIS)
        } else {
            windowEndMs
        }

        val scan = queryRawEventsWithStats(usageStatsManager, queryStartMs, queryEndMs)
        val fgResult = ScreenTimeCalculator.calculate(
            events = scan.events,
            dayStartMs = dayStartMs,
            windowEndMs = windowEndMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            closeOpenSessionsAtWindowEnd = closeOpenAtEnd
        )
        val visResult = ScreenTimeCalculator.calculateVisible(
            events = scan.events,
            dayStartMs = dayStartMs,
            windowEndMs = windowEndMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            closeOpenSessionsAtWindowEnd = closeOpenAtEnd
        )
        val dailyBuckets = querySystemDailyBuckets(usageStatsManager, dayStartMs, dayEndMs)
        val dailyDetailed = ScreenTimeCalculator.calculateFromSystemDailyDetailed(
            buckets = dailyBuckets,
            dayStartMs = dayStartMs,
            alwaysExcludedPackages = alwaysExcluded,
            userExcludedPackages = excludedPackages,
            dayEndMs = dayEndMs,
            windowEndMs = windowEndMs
        )
        val sysDailyResult = dailyDetailed.result

        val allPackages = LinkedHashSet<String>().apply {
            addAll(fgResult.durationMillisByPackage.keys)
            addAll(visResult.durationMillisByPackage.keys)
            addAll(sysDailyResult.durationMillisByPackage.keys)
        }

        var fgWithNonLaunchable = 0L
        var fgLaunchableOnly = 0L
        var visWithNonLaunchable = 0L
        var visLaunchableOnly = 0L
        var sysWithNonLaunchable = 0L
        var sysLaunchableOnly = 0L

        val sortedPackages = allPackages.sortedByDescending { pkg ->
            maxOf(
                fgResult.durationMillisByPackage[pkg] ?: 0L,
                visResult.durationMillisByPackage[pkg] ?: 0L,
                sysDailyResult.durationMillisByPackage[pkg] ?: 0L
            )
        }

        val packagesArr = JSONArray()
        for (pkg in sortedPackages) {
            val fgMs = fgResult.durationMillisByPackage[pkg] ?: 0L
            val visMs = visResult.durationMillisByPackage[pkg] ?: 0L
            val sysMs = sysDailyResult.durationMillisByPackage[pkg] ?: 0L
            val isLaunchable = pkg in launchablePackages

            fgWithNonLaunchable += fgMs
            visWithNonLaunchable += visMs
            sysWithNonLaunchable += sysMs
            if (isLaunchable) {
                fgLaunchableOnly += fgMs
                visLaunchableOnly += visMs
                sysLaunchableOnly += sysMs
            }

            packagesArr.put(JSONObject().apply {
                put("packageName", pkg)
                put("isLaunchable", isLaunchable)
                put("isExcluded", pkg in excludedPackages)
                put("eventsForegroundMs", fgMs)
                put("eventsVisibleMs", visMs)
                put("systemDailyMs", sysMs)
                put("systemDailyMinusEventsMs", sysMs - fgMs)
            })
        }

        val eventCountsObj = JSONObject().apply {
            scan.eventCountsByType.entries.sortedBy { it.key }.forEach { (typeName, count) ->
                put(typeName, count)
            }
        }

        return JSONObject().apply {
            put("dateIso", date.toIso())
            put("timeZoneId", timeZone.id)
            put("collectedAtWallMs", nowMs)
            put("dayStartMs", dayStartMs)
            put("windowEndMs", windowEndMs)
            put("systemDailyValid", systemDailyValid)
            put("rawDailyBucketCount", dailyDetailed.rawBucketCount)
            put("acceptedDailyBucketCount", dailyDetailed.acceptedBucketCount)
            put("overlappingDailyBucketsDeduplicated", dailyDetailed.overlappingBucketsDeduplicated)
            put("timezoneSkewDetected", dailyDetailed.timezoneSkewDetected)
            put(
                "deviceRestartDetectedInWindow",
                (scan.eventCountsByType["DEVICE_SHUTDOWN"] ?: 0) > 0 ||
                    (scan.eventCountsByType["DEVICE_STARTUP"] ?: 0) > 0
            )
            put("firstEventTimeMs", scan.firstEventTimeMs ?: JSONObject.NULL)
            put("lastEventTimeMs", scan.lastEventTimeMs ?: JSONObject.NULL)
            put("eventCountsByType", eventCountsObj)
            put("totals", JSONObject().apply {
                put("eventsForegroundWithNonLaunchableMs", fgWithNonLaunchable)
                put("eventsForegroundLaunchableOnlyMs", fgLaunchableOnly)
                put("eventsVisibleWithNonLaunchableMs", visWithNonLaunchable)
                put("eventsVisibleLaunchableOnlyMs", visLaunchableOnly)
                put("systemDailyWithNonLaunchableMs", sysWithNonLaunchable)
                put("systemDailyLaunchableOnlyMs", sysLaunchableOnly)
                put("eventsForegroundCountedExcludingUserExcludedMs", fgResult.countedTotalMillis)
                put("systemDailyCountedExcludingUserExcludedMs", sysDailyResult.countedTotalMillis)
                put("systemDailyVsEventsCountedDeltaMs", sysDailyResult.countedTotalMillis - fgResult.countedTotalMillis)
            })
            put("packages", packagesArr)
        }
    }

    /**
     * Reads foreground usage in milliseconds for [packageName] during today's logical day
     * via the exact same shared [readRealUsageForDate] calculation (plus any running session
     * not yet committed into the snapshot).
     */
    fun readPackageUsedMillisToday(
        packageName: String,
        excludedPackages: Set<String> = emptySet(),
        dayStartHour: Int = 0,
        forceRefresh: Boolean = false,
        foregroundSessionStartElapsedMs: Long = 0L
    ): Long {
        if (!hasUsageAccessPermission()) return 0L
        val nowWall = System.currentTimeMillis()
        val logicalToday = VacationPolicy.logicalDateFor(nowWall, dayStartHour)
        val snapshot = readRealUsageForDate(
            date = logicalToday,
            excludedPackages = excludedPackages,
            dayStartHour = dayStartHour,
            forceRefresh = forceRefresh
        )
        val baseMs = snapshot.durationMillisByPackage[packageName] ?: 0L
        if (snapshot.capturedAtElapsedMs <= 0L || !isScreenInteractiveAndUnlocked()) {
            return baseMs
        }
        val isSystemDaily = snapshot.measurementSource == MeasurementSource.SYSTEM_DAILY ||
            snapshot.measurementSource == MeasurementSource.SYSTEM_DAILY_FALLBACK
        if (forceRefresh && !isSystemDaily) {
            return baseMs
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val runningDeltaMs = if (isSystemDaily) {
            if (foregroundSessionStartElapsedMs > 0L && nowElapsed > foregroundSessionStartElapsedMs) {
                val sessionElapsedMs = (nowElapsed - foregroundSessionStartElapsedMs).coerceAtLeast(0L)
                val sessionStartWallMs = nowWall - sessionElapsedMs
                val effectiveStartWallMs = if (snapshot.dayStartWallMs > 0L) {
                    maxOf(sessionStartWallMs, snapshot.dayStartWallMs)
                } else {
                    sessionStartWallMs
                }
                val committedWallMs = snapshot.lastTimeUsedWallByPackage[packageName] ?: 0L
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
            val extraStart = if (packageName in snapshot.activeForegroundPackages) {
                snapshot.capturedAtElapsedMs
            } else {
                maxOf(snapshot.capturedAtElapsedMs, foregroundSessionStartElapsedMs)
            }
            if ((packageName in snapshot.activeForegroundPackages || foregroundSessionStartElapsedMs > 0L) &&
                nowElapsed > extraStart
            ) {
                nowElapsed - extraStart
            } else {
                0L
            }
        }
        val maxInDay = if (snapshot.dayEndWallMs > snapshot.dayStartWallMs && snapshot.dayStartWallMs > 0L) {
            (nowWall - snapshot.dayStartWallMs).coerceIn(0L, snapshot.dayEndWallMs - snapshot.dayStartWallMs)
        } else {
            Long.MAX_VALUE
        }
        return (baseMs + runningDeltaMs).coerceAtMost(maxInDay)
    }

    fun isScreenInteractive(): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return power?.isInteractive ?: true
    }

    fun isScreenInteractiveAndUnlocked(): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val interactive = power?.isInteractive ?: true
        val locked = keyguard?.isKeyguardLocked ?: false
        return interactive && !locked
    }

    private fun resolveAlwaysExcludedPackages(): Set<String> = buildSet {
        add(SYSTEM_UI_PACKAGE)
        resolveDefaultHomePackage()?.let { add(it) }
    }

    private fun querySystemDailyBuckets(
        usageStatsManager: UsageStatsManager,
        dayStartMs: Long,
        dayEndMs: Long
    ): List<SystemDailyBucket> {
        val paddedStart = (dayStartMs - DAILY_QUERY_PAD_MS).coerceAtLeast(0L)
        val paddedEnd = dayEndMs + DAILY_QUERY_PAD_MS
        val stats = runCatching {
            usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                paddedStart,
                paddedEnd
            )
        }.getOrNull().orEmpty()
        return stats.map { s ->
            SystemDailyBucket(
                packageName = s.packageName.orEmpty(),
                firstTimeStampMs = s.firstTimeStamp,
                lastTimeStampMs = s.lastTimeStamp,
                totalTimeInForegroundMs = s.totalTimeInForeground,
                lastTimeUsedMs = s.lastTimeUsed
            )
        }
    }

    private data class EventScanResult(
        val events: List<RawUsageEvent>,
        val eventCountsByType: Map<String, Int>,
        val firstEventTimeMs: Long?,
        val lastEventTimeMs: Long?
    )

    /**
     * Thin adapter from Android [UsageStatsManager.queryEvents] to pure Kotlin [RawUsageEvent]s.
     */
    private fun queryRawEvents(
        usageStatsManager: UsageStatsManager,
        startMs: Long,
        endMs: Long
    ): List<RawUsageEvent> = queryRawEventsWithStats(usageStatsManager, startMs, endMs).events

    private fun queryRawEventsWithStats(
        usageStatsManager: UsageStatsManager,
        startMs: Long,
        endMs: Long
    ): EventScanResult {
        val events = runCatching { usageStatsManager.queryEvents(startMs, endMs) }.getOrNull()
            ?: return EventScanResult(emptyList(), emptyMap(), null, null)
        val result = ArrayList<RawUsageEvent>(256)
        val counts = HashMap<String, Int>()
        var firstTs: Long? = null
        var lastTs: Long? = null
        val event = UsageEvents.Event()
        val isApi28Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val isApi29Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            if (firstTs == null || ts < firstTs) firstTs = ts
            if (lastTs == null || ts > lastTs) lastTs = ts

            val typeName = eventTypeName(event.eventType)
            counts[typeName] = (counts[typeName] ?: 0) + 1

            val kind = mapEventKind(event.eventType, isApi28Plus, isApi29Plus) ?: continue
            result.add(
                RawUsageEvent(
                    packageName = event.packageName.orEmpty(),
                    className = event.className.orEmpty(),
                    kind = kind,
                    timestampMs = ts
                )
            )
        }
        return EventScanResult(
            events = result,
            eventCountsByType = counts,
            firstEventTimeMs = firstTs,
            lastEventTimeMs = lastTs
        )
    }

    private fun eventTypeName(eventType: Int): String = when (eventType) {
        UsageEvents.Event.NONE -> "NONE"
        UsageEvents.Event.ACTIVITY_RESUMED -> "ACTIVITY_RESUMED"
        UsageEvents.Event.ACTIVITY_PAUSED -> "ACTIVITY_PAUSED"
        UsageEvents.Event.CONFIGURATION_CHANGE -> "CONFIGURATION_CHANGE"
        UsageEvents.Event.USER_INTERACTION -> "USER_INTERACTION"
        UsageEvents.Event.SHORTCUT_INVOCATION -> "SHORTCUT_INVOCATION"
        UsageEvents.Event.STANDBY_BUCKET_CHANGED -> "STANDBY_BUCKET_CHANGED"
        UsageEvents.Event.SCREEN_INTERACTIVE -> "SCREEN_INTERACTIVE"
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> "SCREEN_NON_INTERACTIVE"
        UsageEvents.Event.KEYGUARD_SHOWN -> "KEYGUARD_SHOWN"
        UsageEvents.Event.KEYGUARD_HIDDEN -> "KEYGUARD_HIDDEN"
        UsageEvents.Event.FOREGROUND_SERVICE_START -> "FOREGROUND_SERVICE_START"
        UsageEvents.Event.FOREGROUND_SERVICE_STOP -> "FOREGROUND_SERVICE_STOP"
        UsageEvents.Event.ACTIVITY_STOPPED -> "ACTIVITY_STOPPED"
        EVENT_ACTIVITY_DESTROYED -> "ACTIVITY_DESTROYED"
        UsageEvents.Event.DEVICE_SHUTDOWN -> "DEVICE_SHUTDOWN"
        UsageEvents.Event.DEVICE_STARTUP -> "DEVICE_STARTUP"
        else -> "TYPE_$eventType"
    }

    private fun mapEventKind(
        eventType: Int,
        isApi28Plus: Boolean,
        isApi29Plus: Boolean
    ): UsageEventKind? {
        return when {
            eventType == UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventKind.ACTIVITY_RESUMED
            eventType == UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventKind.ACTIVITY_PAUSED
            isApi29Plus && eventType == UsageEvents.Event.ACTIVITY_STOPPED ->
                UsageEventKind.ACTIVITY_STOPPED
            isApi29Plus && eventType == EVENT_ACTIVITY_DESTROYED ->
                UsageEventKind.ACTIVITY_DESTROYED
            isApi28Plus && eventType == UsageEvents.Event.SCREEN_INTERACTIVE ->
                UsageEventKind.SCREEN_INTERACTIVE
            isApi28Plus && eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE ->
                UsageEventKind.SCREEN_NON_INTERACTIVE
            isApi28Plus && eventType == UsageEvents.Event.KEYGUARD_SHOWN ->
                UsageEventKind.KEYGUARD_SHOWN
            isApi28Plus && eventType == UsageEvents.Event.KEYGUARD_HIDDEN ->
                UsageEventKind.KEYGUARD_HIDDEN
            isApi28Plus && eventType == UsageEvents.Event.DEVICE_SHUTDOWN ->
                UsageEventKind.DEVICE_SHUTDOWN
            isApi28Plus && eventType == UsageEvents.Event.DEVICE_STARTUP ->
                UsageEventKind.DEVICE_STARTUP
            else -> null
        }
    }

    fun resolveCategoryForName(label: String): AppCategory =
        inferCategoryByHeuristic(label.lowercase(), label.lowercase())

    fun fallbackColorForKey(key: String): Long =
        FALLBACK_PALETTE[abs(key.hashCode()) % FALLBACK_PALETTE.size]

    private fun resolveCategoryFromPackage(
        pm: PackageManager,
        pkg: String,
        label: String
    ): AppCategory {
        categoryCache[pkg]?.let { return it }
        val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        return resolveCategory(pkg, label, appInfo)
    }

    private fun resolveCategory(
        pkg: String,
        label: String,
        appInfo: ApplicationInfo?
    ): AppCategory {
        categoryCache[pkg]?.let { return it }
        val fromOs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.SOCIAL
                ApplicationInfo.CATEGORY_VIDEO -> AppCategory.VIDEO
                ApplicationInfo.CATEGORY_GAME -> AppCategory.GAMES
                ApplicationInfo.CATEGORY_AUDIO -> AppCategory.AUDIO
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.PRODUCTIVITY
                ApplicationInfo.CATEGORY_NEWS -> AppCategory.NEWS
                ApplicationInfo.CATEGORY_MAPS -> AppCategory.MAPS
                else -> null
            }
        } else {
            null
        }
        val resolved = fromOs ?: inferCategoryByHeuristic(pkg.lowercase(), label.lowercase())
        categoryCache[pkg] = resolved
        return resolved
    }

    private fun inferCategoryByHeuristic(pkg: String, label: String): AppCategory {
        val text = "$pkg $label"
        return when {
            listOf("instagram", "whatsapp", "telegram", "facebook", "snapchat", "twitter", "x.com", "reddit", "discord", "messenger", "signal", "threads", "linkedin", "chat", "social").any { text.contains(it) } ->
                AppCategory.SOCIAL
            listOf("youtube", "netflix", "tiktok", "twitch", "primevideo", "disney", "hulu", "vimeo", "video", "player", "cinema", "reels").any { text.contains(it) } ->
                AppCategory.VIDEO
            listOf("game", "clash", "minecraft", "roblox", "chess", "puzzle", "candy", "brawl", "genshin", "pubg", "steam", "playgames").any { text.contains(it) } ->
                AppCategory.GAMES
            listOf("spotify", "music", "podcast", "audible", "soundcloud", "deezer", "tidal", "audio", "radio").any { text.contains(it) } ->
                AppCategory.AUDIO
            listOf("docs", "sheets", "notion", "slack", "teams", "zoom", "gmail", "mail", "calendar", "notes", "keep", "drive", "todo", "office", "trello", "obsidian", "anki", "study").any { text.contains(it) } ->
                AppCategory.PRODUCTIVITY
            listOf("news", "nytimes", "bbc", "guardian", "medium", "substack", "flipboard", "feedly", "kindle", "reader").any { text.contains(it) } ->
                AppCategory.NEWS
            listOf("maps", "waze", "uber", "lyft", "transit", "navigation", "citymapper").any { text.contains(it) } ->
                AppCategory.MAPS
            else -> AppCategory.OTHER
        }
    }

    /**
     * Extracts a vibrant dominant color from the app's launcher icon Drawable offline,
     * sampling a 16x16 bitmap and favoring saturated non-white/non-black pixels.
     */
    private fun resolveDominantColor(pm: PackageManager, pkg: String): Long {
        colorCache[pkg]?.let { return it }
        val extracted = runCatching {
            val drawable = pm.getApplicationIcon(pkg)
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, 16, 16)
            drawable.draw(canvas)

            var bestColor = 0
            var bestScore = -1f
            val hsv = FloatArray(3)
            val buckets = HashMap<Int, Float>()

            for (x in 2 until 14) {
                for (y in 2 until 14) {
                    val pixel = bmp.getPixel(x, y)
                    val alpha = Color.alpha(pixel)
                    if (alpha < 180) continue
                    Color.colorToHSV(pixel, hsv)
                    val sat = hsv[1]
                    val value = hsv[2]
                    if (value < 0.18f || (sat < 0.14f && value > 0.85f)) continue
                    val hueBucket = ((hsv[0] / 24f).toInt() and 0xF)
                    val weight = 0.35f + sat * 1.4f + (1f - abs(value - 0.65f)) * 0.5f
                    val newWeight = (buckets[hueBucket] ?: 0f) + weight
                    buckets[hueBucket] = newWeight
                    if (newWeight > bestScore) {
                        bestScore = newWeight
                        val boostedHsv = floatArrayOf(
                            hsv[0],
                            sat.coerceIn(0.45f, 0.88f),
                            value.coerceIn(0.62f, 0.94f)
                        )
                        bestColor = Color.HSVToColor(255, boostedHsv)
                    }
                }
            }
            bmp.recycle()
            if (bestScore > 0f && bestColor != 0) bestColor.toLong() and 0xFFFFFFFFL else null
        }.getOrNull()

        val finalColor = extracted ?: fallbackColorForKey(pkg)
        colorCache[pkg] = finalColor
        return finalColor
    }

    private fun resolveLabelSafe(pm: PackageManager, pkg: String): String {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrElse {
            pkg.substringAfterLast('.').replaceFirstChar { c -> c.uppercase() }
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 15_000L
        private const val DAILY_QUERY_PAD_MS = 6L * 60L * 60L * 1000L
        private const val EVENT_ACTIVITY_DESTROYED = 24
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        private val ESSENTIAL_KEYWORDS = listOf(
            "dialer", "phone", "telecom", "contacts", "maps", "navigation", "waze",
            "bank", "wallet", "pay", "finance", "clock", "deskclock", "calendar",
            "calculator", "health", "emergency", "authenticator", "otp", "transit"
        )

        private val FALLBACK_PALETTE = longArrayOf(
            0xFF2ECC71L, // Emerald
            0xFF38BDF8L, // Sky
            0xFFF97316L, // Orange
            0xFFA78BFAL, // Violet
            0xFFF43F5EL, // Rose
            0xFFEAB308L, // Amber
            0xFF14B8A6L, // Teal
            0xFF60A5FAL  // Blue
        )

        fun isSuggestedEssential(packageName: String, label: String): Boolean {
            val combined = "${packageName.lowercase()} ${label.lowercase()}"
            return ESSENTIAL_KEYWORDS.any { combined.contains(it) }
        }
    }
}
