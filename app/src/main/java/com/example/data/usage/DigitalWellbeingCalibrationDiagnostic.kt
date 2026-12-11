package com.example.data.usage

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Explicit verification status for real-device Digital Wellbeing calibration.
 * Build never fabricates Digital Wellbeing reference numbers.
 */
enum class CalibrationVerificationStatus {
    /** Real-device Digital Wellbeing reference was provided and boundaries matched. */
    VERIFIED_WITH_DEVICE_REFERENCE,

    /** Real-device reference was provided, but timezone/date/dayStartHour/exclusions differed. */
    BOUNDARY_MISMATCH,

    /** No real-device Digital Wellbeing reference data was supplied; device equivalence is unverified. */
    UNVERIFIED_NO_DEVICE_REFERENCE
}

enum class CalibrationScenario {
    CURRENT_DAY,
    HISTORICAL_DAY,
    POST_RESTART,
    POST_MIDNIGHT
}

data class PackageCalibrationEntry(
    val packageName: String,
    val isLaunchable: Boolean,
    val isExcluded: Boolean,
    val buildAuthoritativeMs: Long,
    val systemDailyMs: Long,
    val eventsForegroundMs: Long,
    val eventsVisibleMs: Long,
    val systemDailyVsEventsDeltaMs: Long = systemDailyMs - eventsForegroundMs
)

data class DayCalibrationSnapshot(
    val dateIso: String,
    val scenario: CalibrationScenario,
    val timeZoneId: String,
    val utcOffsetMs: Int,
    val dayStartHour: Int,
    val dayStartMs: Long,
    val dayEndMs: Long,
    val windowEndMs: Long,
    val collectedAtWallMs: Long,
    val alwaysExcludedPackages: Set<String>,
    val userExcludedPackages: Set<String>,
    val activeMeasurementSource: MeasurementSource,
    val buildCountedTotalMs: Long,
    val buildAllAppsTotalMs: Long,
    val systemDailyCountedTotalMs: Long,
    val systemDailyAllAppsTotalMs: Long,
    val eventsForegroundCountedTotalMs: Long,
    val eventsForegroundAllAppsTotalMs: Long,
    val eventsVisibleAllAppsTotalMs: Long,
    val rawDailyBucketCount: Int,
    val acceptedDailyBucketCount: Int,
    val overlappingBucketsDeduplicated: Int,
    val timezoneSkewDetected: Boolean,
    val deviceShutdownCount: Int,
    val deviceStartupCount: Int,
    val lastStartupTimestampMs: Long?,
    val hasPostMidnightActivity: Boolean,
    val firstEventTimeMs: Long?,
    val lastEventTimeMs: Long?,
    val eventCountsByType: Map<String, Int>,
    val packages: List<PackageCalibrationEntry>
) {
    val hasDeviceRestartInWindow: Boolean
        get() = deviceShutdownCount > 0 || deviceStartupCount > 0

    val systemDailyVsEventsCountedDeltaMs: Long
        get() = systemDailyCountedTotalMs - eventsForegroundCountedTotalMs

    val buildDurationByPackageMs: Map<String, Long>
        get() = packages.associate { it.packageName to it.buildAuthoritativeMs }
}

/**
 * Actual on-device Android Digital Wellbeing reading recorded by a human/test harness
 * for side-by-side calibration against Build. Must come from real device inspection —
 * never fabricated by production code.
 */
data class DigitalWellbeingReference(
    val dateIso: String,
    val timeZoneId: String,
    val dayStartHour: Int = 0,
    val excludedPackages: Set<String> = emptySet(),
    val referenceTotalMs: Long,
    val referencePerPackageMs: Map<String, Long> = emptyMap(),
    val scenario: CalibrationScenario = CalibrationScenario.CURRENT_DAY,
    val deviceModel: String = "",
    val androidVersion: String = ""
)

data class PackageDiscrepancy(
    val packageName: String,
    val buildMs: Long,
    val referenceMs: Long,
    val discrepancyMs: Long,
    val absoluteDiscrepancyMs: Long
)

data class DigitalWellbeingComparisonReport(
    val dateIso: String,
    val scenario: CalibrationScenario,
    val verificationStatus: CalibrationVerificationStatus,
    val deviceCalibrationVerified: Boolean,
    val boundaryMismatchReasons: List<String>,
    val activeMeasurementSource: MeasurementSource,
    val timeZoneId: String,
    val dayStartHour: Int,
    val buildTotalMs: Long,
    val referenceTotalMs: Long?,
    val totalDiscrepancyMs: Long?,
    val absoluteTotalDiscrepancyMs: Long?,
    val systemDailyVsEventsDeltaMs: Long,
    val hasDeviceRestartInWindow: Boolean,
    val hasPostMidnightActivity: Boolean,
    val packageDiscrepancies: List<PackageDiscrepancy>
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("dateIso", dateIso)
        put("scenario", scenario.name)
        put("verificationStatus", verificationStatus.name)
        put("deviceCalibrationVerified", deviceCalibrationVerified)
        put("boundaryMismatchReasons", JSONArray(boundaryMismatchReasons))
        put("activeMeasurementSource", activeMeasurementSource.name)
        put("timeZoneId", timeZoneId)
        put("dayStartHour", dayStartHour)
        put("buildTotalMs", buildTotalMs)
        put("referenceTotalMs", referenceTotalMs ?: JSONObject.NULL)
        put("totalDiscrepancyMs", totalDiscrepancyMs ?: JSONObject.NULL)
        put("absoluteTotalDiscrepancyMs", absoluteTotalDiscrepancyMs ?: JSONObject.NULL)
        put("systemDailyVsEventsDeltaMs", systemDailyVsEventsDeltaMs)
        put("hasDeviceRestartInWindow", hasDeviceRestartInWindow)
        put("hasPostMidnightActivity", hasPostMidnightActivity)
        val pkgArr = JSONArray()
        for (p in packageDiscrepancies) {
            pkgArr.put(JSONObject().apply {
                put("packageName", p.packageName)
                put("buildMs", p.buildMs)
                put("referenceMs", p.referenceMs)
                put("discrepancyMs", p.discrepancyMs)
                put("absoluteDiscrepancyMs", p.absoluteDiscrepancyMs)
            })
        }
        put("packageDiscrepancies", pkgArr)
    }
}

/**
 * Pure Kotlin offline diagnostic comparator for calibrating Build's screen-time measurements
 * against actual on-device Android Digital Wellbeing totals and per-app breakdowns.
 */
object DigitalWellbeingCalibrationDiagnostic {

    /**
     * Compares [buildSnapshot] against an optional actual on-device [reference].
     *
     * - If [reference] is null, returns [CalibrationVerificationStatus.UNVERIFIED_NO_DEVICE_REFERENCE]
     *   with `deviceCalibrationVerified = false` and null reference/discrepancy fields.
     * - If [reference] is supplied, validates that date, timezone, dayStartHour, and excluded apps
     *   match before computing exact signed & absolute discrepancies in milliseconds.
     */
    fun compare(
        buildSnapshot: DayCalibrationSnapshot,
        reference: DigitalWellbeingReference?
    ): DigitalWellbeingComparisonReport {
        if (reference == null) {
            return DigitalWellbeingComparisonReport(
                dateIso = buildSnapshot.dateIso,
                scenario = buildSnapshot.scenario,
                verificationStatus = CalibrationVerificationStatus.UNVERIFIED_NO_DEVICE_REFERENCE,
                deviceCalibrationVerified = false,
                boundaryMismatchReasons = emptyList(),
                activeMeasurementSource = buildSnapshot.activeMeasurementSource,
                timeZoneId = buildSnapshot.timeZoneId,
                dayStartHour = buildSnapshot.dayStartHour,
                buildTotalMs = buildSnapshot.buildCountedTotalMs,
                referenceTotalMs = null,
                totalDiscrepancyMs = null,
                absoluteTotalDiscrepancyMs = null,
                systemDailyVsEventsDeltaMs = buildSnapshot.systemDailyVsEventsCountedDeltaMs,
                hasDeviceRestartInWindow = buildSnapshot.hasDeviceRestartInWindow,
                hasPostMidnightActivity = buildSnapshot.hasPostMidnightActivity,
                packageDiscrepancies = emptyList()
            )
        }

        val mismatches = ArrayList<String>(4)
        if (reference.dateIso != buildSnapshot.dateIso) {
            mismatches.add("dateIso mismatch: build=${buildSnapshot.dateIso}, reference=${reference.dateIso}")
        }
        if (reference.timeZoneId != buildSnapshot.timeZoneId) {
            mismatches.add("timeZoneId mismatch: build=${buildSnapshot.timeZoneId}, reference=${reference.timeZoneId}")
        }
        if (reference.dayStartHour != buildSnapshot.dayStartHour) {
            mismatches.add("dayStartHour mismatch: build=${buildSnapshot.dayStartHour}, reference=${reference.dayStartHour}")
        }
        if (reference.excludedPackages != buildSnapshot.userExcludedPackages) {
            mismatches.add("excludedPackages mismatch")
        }

        val buildByPkg = buildSnapshot.buildDurationByPackageMs
        val allPackages = LinkedHashSet<String>().apply {
            addAll(buildByPkg.keys)
            addAll(reference.referencePerPackageMs.keys)
        }
        val pkgDiscrepancies = allPackages
            .filterNot { it in buildSnapshot.alwaysExcludedPackages || it in buildSnapshot.userExcludedPackages }
            .map { pkg ->
                val buildMs = buildByPkg[pkg] ?: 0L
                val refMs = reference.referencePerPackageMs[pkg] ?: 0L
                val diff = buildMs - refMs
                PackageDiscrepancy(
                    packageName = pkg,
                    buildMs = buildMs,
                    referenceMs = refMs,
                    discrepancyMs = diff,
                    absoluteDiscrepancyMs = abs(diff)
                )
            }
            .sortedWith(
                compareByDescending<PackageDiscrepancy> { it.absoluteDiscrepancyMs }
                    .thenBy { it.packageName }
            )

        val totalDiff = buildSnapshot.buildCountedTotalMs - reference.referenceTotalMs
        val status = if (mismatches.isEmpty()) {
            CalibrationVerificationStatus.VERIFIED_WITH_DEVICE_REFERENCE
        } else {
            CalibrationVerificationStatus.BOUNDARY_MISMATCH
        }

        return DigitalWellbeingComparisonReport(
            dateIso = buildSnapshot.dateIso,
            scenario = reference.scenario,
            verificationStatus = status,
            deviceCalibrationVerified = status == CalibrationVerificationStatus.VERIFIED_WITH_DEVICE_REFERENCE,
            boundaryMismatchReasons = mismatches,
            activeMeasurementSource = buildSnapshot.activeMeasurementSource,
            timeZoneId = buildSnapshot.timeZoneId,
            dayStartHour = buildSnapshot.dayStartHour,
            buildTotalMs = buildSnapshot.buildCountedTotalMs,
            referenceTotalMs = reference.referenceTotalMs,
            totalDiscrepancyMs = totalDiff,
            absoluteTotalDiscrepancyMs = abs(totalDiff),
            systemDailyVsEventsDeltaMs = buildSnapshot.systemDailyVsEventsCountedDeltaMs,
            hasDeviceRestartInWindow = buildSnapshot.hasDeviceRestartInWindow,
            hasPostMidnightActivity = buildSnapshot.hasPostMidnightActivity,
            packageDiscrepancies = pkgDiscrepancies
        )
    }

    fun snapshotToJson(snapshot: DayCalibrationSnapshot): JSONObject {
        var fgWithNonLaunchable = 0L
        var fgLaunchableOnly = 0L
        var visWithNonLaunchable = 0L
        var visLaunchableOnly = 0L
        var sysWithNonLaunchable = 0L
        var sysLaunchableOnly = 0L

        val packagesArr = JSONArray()
        for (entry in snapshot.packages) {
            fgWithNonLaunchable += entry.eventsForegroundMs
            visWithNonLaunchable += entry.eventsVisibleMs
            sysWithNonLaunchable += entry.systemDailyMs
            if (entry.isLaunchable) {
                fgLaunchableOnly += entry.eventsForegroundMs
                visLaunchableOnly += entry.eventsVisibleMs
                sysLaunchableOnly += entry.systemDailyMs
            }

            packagesArr.put(JSONObject().apply {
                put("packageName", entry.packageName)
                put("isLaunchable", entry.isLaunchable)
                put("isExcluded", entry.isExcluded)
                put("buildAuthoritativeMs", entry.buildAuthoritativeMs)
                put("systemDailyMs", entry.systemDailyMs)
                put("eventsForegroundMs", entry.eventsForegroundMs)
                put("eventsVisibleMs", entry.eventsVisibleMs)
                put("systemDailyVsEventsDeltaMs", entry.systemDailyVsEventsDeltaMs)
            })
        }

        val eventCountsObj = JSONObject().apply {
            snapshot.eventCountsByType.entries.sortedBy { it.key }.forEach { (typeName, count) ->
                put(typeName, count)
            }
        }

        return JSONObject().apply {
            put("dateIso", snapshot.dateIso)
            put("scenario", snapshot.scenario.name)
            put("timeZoneId", snapshot.timeZoneId)
            put("utcOffsetMs", snapshot.utcOffsetMs)
            put("dayStartHour", snapshot.dayStartHour)
            put("collectedAtWallMs", snapshot.collectedAtWallMs)
            put("dayStartMs", snapshot.dayStartMs)
            put("dayEndMs", snapshot.dayEndMs)
            put("windowEndMs", snapshot.windowEndMs)
            put("systemDailyValid", snapshot.dayStartHour == 0 && !snapshot.timezoneSkewDetected)
            put("activeMeasurementSource", snapshot.activeMeasurementSource.name)
            put("alwaysExcludedPackages", JSONArray(snapshot.alwaysExcludedPackages.sorted()))
            put("userExcludedPackages", JSONArray(snapshot.userExcludedPackages.sorted()))
            put("bucketDiagnostics", JSONObject().apply {
                put("rawDailyBucketCount", snapshot.rawDailyBucketCount)
                put("acceptedDailyBucketCount", snapshot.acceptedDailyBucketCount)
                put("overlappingBucketsDeduplicated", snapshot.overlappingBucketsDeduplicated)
                put("timezoneSkewDetected", snapshot.timezoneSkewDetected)
            })
            put("restartAndMidnightMarkers", JSONObject().apply {
                put("deviceShutdownCount", snapshot.deviceShutdownCount)
                put("deviceStartupCount", snapshot.deviceStartupCount)
                put("hasDeviceRestartInWindow", snapshot.hasDeviceRestartInWindow)
                put("lastStartupTimestampMs", snapshot.lastStartupTimestampMs ?: JSONObject.NULL)
                put("hasPostMidnightActivity", snapshot.hasPostMidnightActivity)
            })
            put("firstEventTimeMs", snapshot.firstEventTimeMs ?: JSONObject.NULL)
            put("lastEventTimeMs", snapshot.lastEventTimeMs ?: JSONObject.NULL)
            put("eventCountsByType", eventCountsObj)
            put("totals", JSONObject().apply {
                put("buildCountedTotalMs", snapshot.buildCountedTotalMs)
                put("buildAllAppsTotalMs", snapshot.buildAllAppsTotalMs)
                put("systemDailyCountedExcludingUserExcludedMs", snapshot.systemDailyCountedTotalMs)
                put("systemDailyWithNonLaunchableMs", sysWithNonLaunchable)
                put("systemDailyLaunchableOnlyMs", sysLaunchableOnly)
                put("eventsForegroundCountedExcludingUserExcludedMs", snapshot.eventsForegroundCountedTotalMs)
                put("eventsForegroundWithNonLaunchableMs", fgWithNonLaunchable)
                put("eventsForegroundLaunchableOnlyMs", fgLaunchableOnly)
                put("eventsVisibleWithNonLaunchableMs", visWithNonLaunchable)
                put("eventsVisibleLaunchableOnlyMs", visLaunchableOnly)
                put("systemDailyVsEventsCountedDeltaMs", snapshot.systemDailyVsEventsCountedDeltaMs)
            })
            put("deviceCalibration", compare(snapshot, reference = null).toJson())
            put("packages", packagesArr)
        }
    }
}
