package com.example.ui.island.voxel

/**
 * Runtime rendering quality tier for the 3D Kool island scene.
 *
 * - [HIGH]: Sun shadow map + SSAO + vertex-shader wind sway.
 * - [MEDIUM]: Sun shadow map + vertex-shader wind sway (no SSAO).
 * - [LOW]: Drops shadows, SSAO, and vertex-shader wind sway for smooth performance on low-end GPUs.
 */
enum class VoxelQualityTier {
    HIGH,
    MEDIUM,
    LOW
}

data class VoxelQualitySettings(
    val tier: VoxelQualityTier,
    val shadowsEnabled: Boolean,
    val ssaoEnabled: Boolean,
    val windSwayEnabled: Boolean
)

/**
 * Pure-Kotlin frame-time quality controller (zero GL/Android dependencies so it can be unit-tested).
 *
 * Measures frame times at startup (first [initialSampleCount] rendered frames) to pick the initial
 * tier, then re-evaluates every [recheckIntervalMs] (60 seconds by default) using the median
 * measured frame time in the window.
 */
class VoxelQualityController(
    private val initialSampleCount: Int = DEFAULT_INITIAL_SAMPLE_COUNT,
    private val recheckIntervalMs: Long = DEFAULT_RECHECK_INTERVAL_MS,
    private val highThresholdMs: Float = DEFAULT_HIGH_THRESHOLD_MS,
    private val mediumThresholdMs: Float = DEFAULT_MEDIUM_THRESHOLD_MS
) {
    var currentTier: VoxelQualityTier = VoxelQualityTier.MEDIUM
        private set

    var hasCompletedInitialCalibration: Boolean = false
        private set

    private var lastEvalWallMs: Long = 0L
    private val frameSamplesMs = ArrayList<Float>(64)

    val currentSettings: VoxelQualitySettings
        get() = settingsFor(currentTier)

    /**
     * Records a single rendered frame's GPU/CPU draw time in milliseconds.
     *
     * @return the newly selected [VoxelQualityTier] if an evaluation happened and changed the tier
     *         (or completed initial calibration), or `null` if no tier update is needed.
     */
    fun recordFrameTimeMs(frameTimeMs: Float, nowMs: Long): VoxelQualityTier? {
        if (!frameTimeMs.isFinite() || frameTimeMs < 0f) return null
        if (lastEvalWallMs == 0L) {
            lastEvalWallMs = nowMs
        }

        // Ignore huge outlier spikes (> 500ms) caused by app switching / debugger pauses
        val clamped = frameTimeMs.coerceIn(0.5f, 250f)
        if (frameSamplesMs.size >= MAX_STORED_SAMPLES) {
            frameSamplesMs.removeAt(0)
        }
        frameSamplesMs.add(clamped)

        if (!hasCompletedInitialCalibration) {
            if (frameSamplesMs.size >= initialSampleCount) {
                hasCompletedInitialCalibration = true
                lastEvalWallMs = nowMs
                val chosen = selectTierForFrameTime(computeMedian(frameSamplesMs))
                frameSamplesMs.clear()
                currentTier = chosen
                return chosen
            }
            return null
        }

        if (nowMs - lastEvalWallMs >= recheckIntervalMs && frameSamplesMs.size >= MIN_RECHECK_SAMPLES) {
            lastEvalWallMs = nowMs
            val medianMs = computeMedian(frameSamplesMs)
            frameSamplesMs.clear()
            val next = selectTierForFrameTime(medianMs)
            if (next != currentTier) {
                currentTier = next
                return next
            }
        }
        return null
    }

    fun selectTierForFrameTime(medianFrameTimeMs: Float): VoxelQualityTier = when {
        medianFrameTimeMs <= highThresholdMs -> VoxelQualityTier.HIGH
        medianFrameTimeMs <= mediumThresholdMs -> VoxelQualityTier.MEDIUM
        else -> VoxelQualityTier.LOW
    }

    fun reset() {
        currentTier = VoxelQualityTier.MEDIUM
        hasCompletedInitialCalibration = false
        lastEvalWallMs = 0L
        frameSamplesMs.clear()
    }

    private fun computeMedian(samples: List<Float>): Float {
        if (samples.isEmpty()) return mediumThresholdMs
        val sorted = samples.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) * 0.5f
        }
    }

    companion object {
        const val DEFAULT_INITIAL_SAMPLE_COUNT = 12
        const val DEFAULT_RECHECK_INTERVAL_MS = 60_000L
        const val DEFAULT_HIGH_THRESHOLD_MS = 18.0f
        const val DEFAULT_MEDIUM_THRESHOLD_MS = 30.0f
        private const val MIN_RECHECK_SAMPLES = 4
        private const val MAX_STORED_SAMPLES = 120

        fun settingsFor(tier: VoxelQualityTier): VoxelQualitySettings = when (tier) {
            VoxelQualityTier.HIGH -> VoxelQualitySettings(
                tier = VoxelQualityTier.HIGH,
                shadowsEnabled = true,
                ssaoEnabled = true,
                windSwayEnabled = true
            )
            VoxelQualityTier.MEDIUM -> VoxelQualitySettings(
                tier = VoxelQualityTier.MEDIUM,
                shadowsEnabled = true,
                ssaoEnabled = false,
                windSwayEnabled = true
            )
            VoxelQualityTier.LOW -> VoxelQualitySettings(
                tier = VoxelQualityTier.LOW,
                shadowsEnabled = false,
                ssaoEnabled = false,
                windSwayEnabled = false
            )
        }
    }
}
