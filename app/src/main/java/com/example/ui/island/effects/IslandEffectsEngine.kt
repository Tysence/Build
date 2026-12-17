package com.example.ui.island.effects

import com.example.ui.island.voxel.VoxelVec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class EffectParticleKind {
    DUST_PUFF,
    COIN_SPARKLE,
    ENERGY_SPARKLE,
    LEVEL_UP_STAR
}

data class EffectParticle(
    val kind: EffectParticleKind,
    val anchorWorld: VoxelVec3,
    var offsetX: Float,
    var offsetY: Float,
    var vx: Float,
    var vy: Float,
    var ageSec: Float,
    val maxAgeSec: Float,
    val baseSizePx: Float,
    val colorArgb: Long,
    val rotationRad: Float = 0f,
    val angularVelRad: Float = 0f
) {
    val progress: Float get() = (ageSec / maxAgeSec).coerceIn(0f, 1f)
    val isAlive: Boolean get() = ageSec < maxAgeSec
}

/**
 * A golden vector coin driven by simple 2D gravity and ground bounce physics
 * (no heavy 2D/3D physics engine required).
 */
data class FallingCoin(
    val anchorWorld: VoxelVec3,
    var offsetX: Float,
    var offsetY: Float,
    var vx: Float,
    var vy: Float,
    var bounces: Int = 0,
    var spinRad: Float = 0f,
    var ageSec: Float = 0f,
    val maxAgeSec: Float = 1.65f,
    val radiusPx: Float = 7.5f
) {
    val isAlive: Boolean get() = ageSec < maxAgeSec
}

enum class BirdEntryDirection {
    LEFT,
    RIGHT
}

/**
 * A single soaring sea bird flying across the 3D island along a smooth, randomized analytic flight
 * path with zero per-frame heap allocations.
 */
data class SkyBird(
    val entryDirection: BirdEntryDirection,
    val startX: Float,
    val startZ: Float,
    val endX: Float,
    val endZ: Float,
    val curveOffsetX: Float,
    val curveOffsetZ: Float,
    val weaveAmpX: Float,
    val weaveAmpZ: Float,
    val weavePhaseRad: Float,
    val baseAltitudeY: Float,
    val altitudeSlopeY: Float,
    val arcLiftY: Float,
    var flightProgress: Float,
    val progressSpeedPerSec: Float,
    var flapPhaseRad: Float,
    val flapSpeedRadPerSec: Float,
    val wingSpanDp: Float,
    val bobAmplitude: Float = 0.20f
) {
    val isFinished: Boolean get() = flightProgress >= 1f

    fun worldX(t: Float = flightProgress): Float {
        val s = sin(PI_F * t)
        return startX + (endX - startX) * t +
            curveOffsetX * s +
            weaveAmpX * sin(TWO_PI * t + weavePhaseRad) * s
    }

    fun worldZ(t: Float = flightProgress): Float {
        val s = sin(PI_F * t)
        return startZ + (endZ - startZ) * t +
            curveOffsetZ * s +
            weaveAmpZ * sin(TWO_PI * t + weavePhaseRad) * s
    }

    fun worldY(t: Float = flightProgress): Float {
        val s = sin(PI_F * t)
        return baseAltitudeY +
            altitudeSlopeY * (t - 0.5f) +
            arcLiftY * s +
            sin(t * FOUR_PI + flapPhaseRad * 0.25f) * bobAmplitude
    }

    fun velocityX(): Float {
        val t = flightProgress
        val s = sin(PI_F * t)
        val c = cos(PI_F * t)
        val wAngle = TWO_PI * t + weavePhaseRad
        val dWeave = TWO_PI * cos(wAngle) * s + sin(wAngle) * PI_F * c
        return ((endX - startX) + curveOffsetX * PI_F * c + weaveAmpX * dWeave) * progressSpeedPerSec
    }

    fun velocityZ(): Float {
        val t = flightProgress
        val s = sin(PI_F * t)
        val c = cos(PI_F * t)
        val wAngle = TWO_PI * t + weavePhaseRad
        val dWeave = TWO_PI * cos(wAngle) * s + sin(wAngle) * PI_F * c
        return ((endZ - startZ) + curveOffsetZ * PI_F * c + weaveAmpZ * dWeave) * progressSpeedPerSec
    }

    fun velocityY(): Float {
        val t = flightProgress
        val c = cos(PI_F * t)
        val bobPhase = t * FOUR_PI + flapPhaseRad * 0.25f
        val dBobPhaseDt = FOUR_PI * progressSpeedPerSec + flapSpeedRadPerSec * 0.25f
        return (altitudeSlopeY + arcLiftY * PI_F * c) * progressSpeedPerSec +
            cos(bobPhase) * dBobPhaseDt * bobAmplitude
    }

    fun worldPositionAt(t: Float = flightProgress): VoxelVec3 =
        VoxelVec3(worldX(t), worldY(t), worldZ(t))

    fun groundShadowPosition(): VoxelVec3 =
        VoxelVec3(worldX(), 0.08f, worldZ())

    companion object {
        private const val PI_F = PI.toFloat()
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val FOUR_PI = (4.0 * PI).toFloat()
    }
}

/**
 * Pure-Kotlin 2D effects & lightweight coin physics engine layered over the 3D Kool island.
 *
 * - Vector shapes only (zero image files).
 * - Zero GL or Android framework dependencies so every trigger, bounce, and pause condition
 *   can be deterministically unit-tested on the JVM.
 * - Pauses completely when no transient effects or ambient effects are active, when the Island
 *   tab is hidden, when Build is paused, or when the device screen is off.
 * - Bird appearances are genuinely randomized per session and per flock: randomized spawn timing,
 *   entry direction (left or right), cross-island curved flight paths, flock size, intervals, and
 *   occasional bird-free visits.
 */
class IslandEffectsEngine(
    initialBirdsEnabled: Boolean = true,
    private val birdRandom: Random = Random.Default
) {
    private val _particles = ArrayList<EffectParticle>(64)
    val particles: List<EffectParticle> get() = _particles

    private val _fallingCoins = ArrayList<FallingCoin>(24)
    val fallingCoins: List<FallingCoin> get() = _fallingCoins

    private val _birds = ArrayList<SkyBird>(4)
    val birds: List<SkyBird> get() = _birds

    private var seedCounter: Int = 1
    private var ambientBirdsEnabled: Boolean = false
    private var sessionScheduled: Boolean = false

    /** True when the current Island visit randomly rolled a calm, bird-free sky. */
    var birdsSuppressedForSession: Boolean = false
        private set

    /** Countdown in seconds until the next randomized flock spawns (when not suppressed). */
    var nextBirdSpawnDelaySec: Float = 0f
        private set

    var ambientClockSec: Float = 0f
        private set

    val hasActiveTransientEffects: Boolean
        get() = _particles.isNotEmpty() || _fallingCoins.isNotEmpty()

    init {
        setAmbientBirdsEnabled(initialBirdsEnabled)
    }

    fun setAmbientBirdsEnabled(enabled: Boolean) {
        if (!enabled) {
            ambientBirdsEnabled = false
            sessionScheduled = false
            birdsSuppressedForSession = false
            nextBirdSpawnDelaySec = 0f
            _birds.clear()
            return
        }
        ambientBirdsEnabled = true
        if (!sessionScheduled) {
            scheduleFreshBirdSession()
        }
    }

    /**
     * Called when the Island screen opens or resumes so each visit rolls a fresh randomized
     * bird appearance schedule (spawn timing, left/right entry, flight path, or no-bird visit).
     */
    fun onIslandSessionOpened(
        ambientEnabled: Boolean,
        cameraAzimuthDeg: Float = DEFAULT_CAMERA_AZIMUTH_DEG
    ) {
        if (!ambientEnabled) {
            setAmbientBirdsEnabled(false)
            return
        }
        ambientBirdsEnabled = true
        _birds.clear()
        scheduleFreshBirdSession()
        // If the randomized delay happened to roll immediate entry (0f), spawn using current camera heading
        if (!birdsSuppressedForSession && nextBirdSpawnDelaySec <= 0f) {
            spawnRandomFlock(cameraAzimuthDeg)
        }
    }

    private fun scheduleFreshBirdSession() {
        sessionScheduled = true
        _birds.clear()
        // Occasionally no birds appear at all during an Island screen visit
        if (birdRandom.nextFloat() < NO_BIRDS_VISIT_PROBABILITY) {
            birdsSuppressedForSession = true
            nextBirdSpawnDelaySec = Float.POSITIVE_INFINITY
            return
        }
        birdsSuppressedForSession = false
        // Randomized initial spawn timing so birds do not robotically appear at the exact same instant
        nextBirdSpawnDelaySec = if (birdRandom.nextFloat() < EARLY_SPAWN_PROBABILITY) {
            randomRange(INITIAL_EARLY_DELAY_MIN_SEC, INITIAL_EARLY_DELAY_MAX_SEC)
        } else {
            randomRange(INITIAL_LATER_DELAY_MIN_SEC, INITIAL_LATER_DELAY_MAX_SEC)
        }
    }

    private fun scheduleNextFlockInterval() {
        // Randomized quiet interval between flights, with occasional longer peaceful gaps
        val baseDelay = randomRange(BETWEEN_FLOCKS_MIN_SEC, BETWEEN_FLOCKS_MAX_SEC)
        nextBirdSpawnDelaySec = if (birdRandom.nextFloat() < EXTRA_QUIET_GAP_PROBABILITY) {
            baseDelay + randomRange(EXTRA_QUIET_GAP_MIN_SEC, EXTRA_QUIET_GAP_MAX_SEC)
        } else {
            baseDelay
        }
    }

    private fun spawnRandomFlock(cameraAzimuthDeg: Float) {
        val azRad = cameraAzimuthDeg * DEG_TO_RAD
        // Screen-horizontal right axis and screen-depth axis in world XZ plane
        val rightX = cos(azRad)
        val rightZ = -sin(azRad)
        val depthX = -sin(azRad)
        val depthZ = -cos(azRad)

        // Genuine 50/50 random entry direction (left edge vs right edge of current view)
        val entryDirection = if (birdRandom.nextBoolean()) {
            BirdEntryDirection.LEFT
        } else {
            BirdEntryDirection.RIGHT
        }
        val dirSign = if (entryDirection == BirdEntryDirection.LEFT) -1f else 1f

        val flockSize = when (val roll = birdRandom.nextFloat()) {
            in 0f..0.28f -> 1
            in 0.28f..0.64f -> 2
            in 0.64f..0.88f -> 3
            else -> 4
        }

        val baseEntryLateral = dirSign * randomRange(10.6f, 12.6f)
        val baseExitLateral = -dirSign * randomRange(10.6f, 12.6f)
        val baseEntryDepth = randomRange(-4.2f, 4.2f)
        val baseExitDepth = randomRange(-4.2f, 4.2f)
        val baseCurveDepth = randomRange(-3.1f, 3.1f)
        val baseWeaveDepth = randomRange(-0.85f, 0.85f)
        val baseWeavePhase = randomRange(0f, TWO_PI)
        val baseAltitude = randomRange(2.85f, 4.35f)
        val baseSlope = randomRange(-0.55f, 0.55f)
        val baseArcLift = randomRange(-0.22f, 0.62f)
        val baseDurationSec = randomRange(11.5f, 18.5f)

        for (i in 0 until flockSize) {
            // Subtle formation stagger so birds in a flock glide naturally together without overlapping
            val lateralStagger = dirSign * (i * randomRange(0.75f, 1.55f))
            val entryLateral = baseEntryLateral + lateralStagger
            val exitLateral = baseExitLateral + lateralStagger * 0.45f
            val entryDepth = (baseEntryDepth + randomRange(-1.15f, 1.15f)).coerceIn(-5.2f, 5.2f)
            val exitDepth = (baseExitDepth + randomRange(-1.15f, 1.15f)).coerceIn(-5.2f, 5.2f)

            val startX = ISLAND_CENTER + rightX * entryLateral + depthX * entryDepth
            val startZ = ISLAND_CENTER + rightZ * entryLateral + depthZ * entryDepth
            val endX = ISLAND_CENTER + rightX * exitLateral + depthX * exitDepth
            val endZ = ISLAND_CENTER + rightZ * exitLateral + depthZ * exitDepth

            val curveDepth = baseCurveDepth + randomRange(-0.55f, 0.55f)
            val weaveDepth = baseWeaveDepth + randomRange(-0.22f, 0.22f)
            val durationSec = (baseDurationSec * randomRange(0.94f, 1.07f)).coerceIn(9.5f, 22.0f)

            _birds.add(
                SkyBird(
                    entryDirection = entryDirection,
                    startX = startX,
                    startZ = startZ,
                    endX = endX,
                    endZ = endZ,
                    curveOffsetX = depthX * curveDepth,
                    curveOffsetZ = depthZ * curveDepth,
                    weaveAmpX = depthX * weaveDepth,
                    weaveAmpZ = depthZ * weaveDepth,
                    weavePhaseRad = (baseWeavePhase + randomRange(-0.4f, 0.4f) + TWO_PI) % TWO_PI,
                    baseAltitudeY = (baseAltitude + randomRange(-0.35f, 0.35f)).coerceIn(2.55f, 4.75f),
                    altitudeSlopeY = baseSlope + randomRange(-0.15f, 0.15f),
                    arcLiftY = baseArcLift + randomRange(-0.12f, 0.12f),
                    flightProgress = 0f,
                    progressSpeedPerSec = 1f / durationSec,
                    flapPhaseRad = randomRange(0f, EIGHT_PI),
                    flapSpeedRadPerSec = BIRD_FLAP_SPEED_RAD_PER_SEC * randomRange(0.88f, 1.14f),
                    wingSpanDp = randomRange(9.4f, 12.8f),
                    bobAmplitude = randomRange(0.16f, 0.25f)
                )
            )
        }
    }

    /**
     * Returns true ONLY when the overlay should run its tick loop.
     * Ensures zero background/idle work when hidden, paused, screen off, or inactive.
     */
    fun shouldTick(
        ambientEnabled: Boolean,
        isVisibleAndResumed: Boolean,
        screenOn: Boolean
    ): Boolean {
        if (!isVisibleAndResumed || !screenOn) return false
        return hasActiveTransientEffects || (ambientEnabled && ambientBirdsEnabled)
    }

    /**
     * Emits dust puffs around the placed cell, plus coin & energy sparkles and bouncing coins
     * proportional to the item's coin/energy spend.
     */
    fun triggerPlacement(
        worldAnchor: VoxelVec3,
        coinCost: Int,
        energyCost: Int
    ) {
        // 1. Expanding dust puffs at base of placed piece
        val dustCount = 9
        for (i in 0 until dustCount) {
            val angle = (i.toFloat() / dustCount) * (2f * PI).toFloat() + nextRand() * 0.25f
            val speed = 36f + nextRand() * 34f
            _particles.add(
                EffectParticle(
                    kind = EffectParticleKind.DUST_PUFF,
                    anchorWorld = worldAnchor,
                    offsetX = cos(angle) * 6f,
                    offsetY = sin(angle) * 3f,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * (speed * 0.45f) - 18f,
                    ageSec = 0f,
                    maxAgeSec = 0.58f + nextRand() * 0.22f,
                    baseSizePx = 7.5f + nextRand() * 4.5f,
                    colorArgb = 0xFFF2E6CE
                )
            )
        }

        // 2. Coin sparkles + bouncing golden coins when spending coins
        if (coinCost > 0) {
            val sparkleCount = (4 + (coinCost / 25)).coerceIn(4, 10)
            for (i in 0 until sparkleCount) {
                val spreadX = (nextRand() - 0.5f) * 84f
                _particles.add(
                    EffectParticle(
                        kind = EffectParticleKind.COIN_SPARKLE,
                        anchorWorld = worldAnchor,
                        offsetX = (nextRand() - 0.5f) * 14f,
                        offsetY = -12f - nextRand() * 14f,
                        vx = spreadX,
                        vy = -68f - nextRand() * 54f,
                        ageSec = 0f,
                        maxAgeSec = 0.72f + nextRand() * 0.28f,
                        baseSizePx = 5.5f + nextRand() * 3.5f,
                        colorArgb = 0xFFFFD54F,
                        rotationRad = nextRand() * 3.14f,
                        angularVelRad = (nextRand() - 0.5f) * 6f
                    )
                )
            }
            val coinDrops = (2 + (coinCost / 50)).coerceIn(2, 5)
            spawnFallingCoins(worldAnchor, count = coinDrops)
        }

        // 3. Electric cyan/mint energy sparkles when spending energy
        if (energyCost > 0) {
            val energySparkles = (4 + (energyCost / 10)).coerceIn(4, 10)
            for (i in 0 until energySparkles) {
                val spreadX = (nextRand() - 0.5f) * 76f
                _particles.add(
                    EffectParticle(
                        kind = EffectParticleKind.ENERGY_SPARKLE,
                        anchorWorld = worldAnchor,
                        offsetX = (nextRand() - 0.5f) * 14f,
                        offsetY = -16f - nextRand() * 16f,
                        vx = spreadX,
                        vy = -82f - nextRand() * 58f,
                        ageSec = 0f,
                        maxAgeSec = 0.78f + nextRand() * 0.24f,
                        baseSizePx = 5.0f + nextRand() * 3.0f,
                        colorArgb = 0xFF4DD0E1,
                        rotationRad = nextRand() * 3.14f,
                        angularVelRad = (nextRand() - 0.5f) * 7f
                    )
                )
            }
        }
        trimToCap()
    }

    /**
     * Emits golden bouncing refund coins + sparkles when erasing a piece.
     */
    fun triggerRefund(
        worldAnchor: VoxelVec3,
        coinsRefunded: Int
    ) {
        if (coinsRefunded <= 0) return
        val drops = (2 + coinsRefunded / 40).coerceIn(2, 6)
        spawnFallingCoins(worldAnchor, count = drops)
        for (i in 0 until 5) {
            _particles.add(
                EffectParticle(
                    kind = EffectParticleKind.COIN_SPARKLE,
                    anchorWorld = worldAnchor,
                    offsetX = (nextRand() - 0.5f) * 16f,
                    offsetY = -10f,
                    vx = (nextRand() - 0.5f) * 70f,
                    vy = -75f - nextRand() * 40f,
                    ageSec = 0f,
                    maxAgeSec = 0.65f,
                    baseSizePx = 5.5f,
                    colorArgb = 0xFFFFE082
                )
            )
        }
        trimToCap()
    }

    /**
     * Emits a radiant level-up starburst + celebratory falling golden coins.
     */
    fun triggerLevelUp(
        worldAnchor: VoxelVec3
    ) {
        val starCount = 18
        for (i in 0 until starCount) {
            val angle = (i.toFloat() / starCount) * (2f * PI).toFloat()
            val speed = 64f + nextRand() * 92f
            _particles.add(
                EffectParticle(
                    kind = EffectParticleKind.LEVEL_UP_STAR,
                    anchorWorld = worldAnchor,
                    offsetX = 0f,
                    offsetY = -22f,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 65f,
                    ageSec = 0f,
                    maxAgeSec = 1.15f + nextRand() * 0.35f,
                    baseSizePx = 7.5f + nextRand() * 4.5f,
                    colorArgb = if (i % 3 == 0) 0xFF80DEEA else 0xFFFFD54F,
                    rotationRad = nextRand() * 3.14f,
                    angularVelRad = (nextRand() - 0.5f) * 8f
                )
            )
        }
        spawnFallingCoins(worldAnchor, count = 6)
        trimToCap()
    }

    private fun spawnFallingCoins(worldAnchor: VoxelVec3, count: Int) {
        for (i in 0 until count) {
            val dir = if (i % 2 == 0) 1f else -1f
            _fallingCoins.add(
                FallingCoin(
                    anchorWorld = worldAnchor,
                    offsetX = (nextRand() - 0.5f) * 10f,
                    offsetY = -18f - nextRand() * 14f,
                    vx = dir * (28f + nextRand() * 58f),
                    vy = -(160f + nextRand() * 115f),
                    bounces = 0,
                    spinRad = nextRand() * (2f * PI).toFloat(),
                    ageSec = 0f,
                    maxAgeSec = 1.55f + nextRand() * 0.35f,
                    radiusPx = 6.5f + nextRand() * 2.0f
                )
            )
        }
    }

    /**
     * Advances particles, 2D coin gravity & bounce collision, and randomized ambient sky birds by [dtSec].
     */
    fun step(
        dtSec: Float,
        ambientEnabled: Boolean,
        cameraAzimuthDeg: Float = DEFAULT_CAMERA_AZIMUTH_DEG
    ) {
        if (!dtSec.isFinite() || dtSec <= 0f) return
        val dt = dtSec.coerceAtMost(MAX_STEP_DT_SEC)

        // 1. Advance vector particles
        val pIter = _particles.iterator()
        while (pIter.hasNext()) {
            val p = pIter.next()
            p.ageSec += dt
            if (!p.isAlive) {
                pIter.remove()
                continue
            }
            p.offsetX += p.vx * dt
            p.offsetY += p.vy * dt
            when (p.kind) {
                EffectParticleKind.DUST_PUFF -> {
                    p.vx *= (1f - 2.6f * dt).coerceAtLeast(0.4f)
                    p.vy *= (1f - 2.2f * dt).coerceAtLeast(0.4f)
                }
                EffectParticleKind.COIN_SPARKLE,
                EffectParticleKind.ENERGY_SPARKLE -> {
                    p.vy += 95f * dt
                    p.vx *= (1f - 1.2f * dt).coerceAtLeast(0.6f)
                }
                EffectParticleKind.LEVEL_UP_STAR -> {
                    p.vy += 120f * dt
                    p.vx *= (1f - 0.9f * dt).coerceAtLeast(0.7f)
                }
            }
        }

        // 2. Advance falling coins with 2D gravity & ground plane bounce collision (ground at offsetY = 0)
        val cIter = _fallingCoins.iterator()
        while (cIter.hasNext()) {
            val c = cIter.next()
            c.ageSec += dt
            if (!c.isAlive) {
                cIter.remove()
                continue
            }
            c.vy += COIN_GRAVITY_PX_PER_SEC2 * dt
            c.offsetX += c.vx * dt
            c.offsetY += c.vy * dt
            c.spinRad += dt * (9.5f - c.bounces * 2.2f).coerceAtLeast(2f)

            // Ground collision plane sits at offsetY = 0 (the projected world cell surface)
            if (c.offsetY >= 0f && c.vy > 0f) {
                c.offsetY = 0f
                c.bounces++
                if (abs(c.vy) > MIN_BOUNCE_SPEED_PX && c.bounces <= MAX_COIN_BOUNCES) {
                    c.vy = -c.vy * COIN_BOUNCE_RESTITUTION
                    c.vx *= COIN_GROUND_FRICTION
                } else {
                    c.vy = 0f
                    c.vx *= 0.5f
                }
            }
        }

        // 3. Advance ambient sky clock & randomized 3D cross-island soaring birds
        if (ambientEnabled) {
            ambientClockSec += dt
            if (!ambientBirdsEnabled) {
                setAmbientBirdsEnabled(true)
            }
            if (!birdsSuppressedForSession) {
                if (_birds.isEmpty()) {
                    nextBirdSpawnDelaySec -= dt
                    if (nextBirdSpawnDelaySec <= 0f) {
                        val overshoot = (-nextBirdSpawnDelaySec).coerceIn(0f, dt)
                        spawnRandomFlock(cameraAzimuthDeg)
                        if (overshoot > 0f) {
                            advanceActiveBirds(overshoot)
                        }
                    }
                } else {
                    advanceActiveBirds(dt)
                    if (_birds.isEmpty()) {
                        scheduleNextFlockInterval()
                    }
                }
            }
        }
    }

    private fun advanceActiveBirds(dt: Float) {
        var i = _birds.size - 1
        while (i >= 0) {
            val bird = _birds[i]
            bird.flightProgress += bird.progressSpeedPerSec * dt
            if (bird.isFinished) {
                _birds.removeAt(i)
                i--
                continue
            }
            // Wrap flapPhaseRad modulo 8*PI so sin(flapPhaseRad), sin(flapPhaseRad * 0.5),
            // and sin(4*PI*t + flapPhaseRad * 0.25) are all C-infinity continuous across wraparound.
            var nextFlap = (bird.flapPhaseRad + dt * bird.flapSpeedRadPerSec) % EIGHT_PI
            if (nextFlap < 0f) nextFlap += EIGHT_PI
            bird.flapPhaseRad = nextFlap
            i--
        }
    }

    fun clearTransientEffects() {
        _particles.clear()
        _fallingCoins.clear()
    }

    private fun trimToCap() {
        while (_particles.size > MAX_PARTICLES) {
            _particles.removeAt(0)
        }
        while (_fallingCoins.size > MAX_FALLING_COINS) {
            _fallingCoins.removeAt(0)
        }
    }

    private fun randomRange(minVal: Float, maxVal: Float): Float =
        minVal + birdRandom.nextFloat() * (maxVal - minVal)

    private fun nextRand(): Float {
        seedCounter = (seedCounter * 1664525 + 1013904223)
        return ((seedCounter ushr 8) and 0xFFFF) / 65535f
    }

    companion object {
        const val COIN_GRAVITY_PX_PER_SEC2 = 960f
        const val COIN_BOUNCE_RESTITUTION = 0.48f
        const val COIN_GROUND_FRICTION = 0.74f
        const val MIN_BOUNCE_SPEED_PX = 42f
        const val MAX_COIN_BOUNCES = 3
        const val MAX_STEP_DT_SEC = 0.05f
        const val BIRD_FLAP_SPEED_RAD_PER_SEC = 6.8f

        const val DEFAULT_CAMERA_AZIMUTH_DEG = 45f
        const val NO_BIRDS_VISIT_PROBABILITY = 0.28f
        private const val EARLY_SPAWN_PROBABILITY = 0.30f
        private const val INITIAL_EARLY_DELAY_MIN_SEC = 0.6f
        private const val INITIAL_EARLY_DELAY_MAX_SEC = 2.4f
        private const val INITIAL_LATER_DELAY_MIN_SEC = 2.6f
        private const val INITIAL_LATER_DELAY_MAX_SEC = 11.5f
        private const val BETWEEN_FLOCKS_MIN_SEC = 6.5f
        private const val BETWEEN_FLOCKS_MAX_SEC = 20.0f
        private const val EXTRA_QUIET_GAP_PROBABILITY = 0.25f
        private const val EXTRA_QUIET_GAP_MIN_SEC = 7.0f
        private const val EXTRA_QUIET_GAP_MAX_SEC = 16.0f

        private const val ISLAND_CENTER = 8.0f
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val EIGHT_PI = (8.0 * PI).toFloat()
        private const val MAX_PARTICLES = 120
        private const val MAX_FALLING_COINS = 32
    }
}
