package com.example.ui.island.effects

import com.example.ui.island.voxel.VoxelVec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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

data class SkyBird(
    val orbitCenterX: Float,
    val orbitCenterZ: Float,
    val orbitRadiusX: Float,
    val orbitRadiusZ: Float,
    val altitudeY: Float,
    var orbitAngleRad: Float,
    val angularSpeedRadPerSec: Float,
    var flapPhaseRad: Float,
    val wingSpanDp: Float,
    val bobAmplitude: Float = 0.22f
) {
    fun worldX(angleRad: Float = orbitAngleRad): Float =
        orbitCenterX + cos(angleRad) * orbitRadiusX

    fun worldZ(angleRad: Float = orbitAngleRad): Float =
        orbitCenterZ + sin(angleRad) * orbitRadiusZ

    fun worldY(angleRad: Float = orbitAngleRad): Float =
        altitudeY + sin(angleRad * 2f + flapPhaseRad * 0.25f) * bobAmplitude

    fun velocityX(): Float =
        -sin(orbitAngleRad) * orbitRadiusX * angularSpeedRadPerSec

    fun velocityZ(): Float =
        cos(orbitAngleRad) * orbitRadiusZ * angularSpeedRadPerSec

    fun velocityY(): Float =
        cos(orbitAngleRad * 2f + flapPhaseRad * 0.25f) *
            (2f * angularSpeedRadPerSec + IslandEffectsEngine.BIRD_FLAP_SPEED_RAD_PER_SEC * 0.25f) *
            bobAmplitude

    fun worldPositionAt(angleRad: Float = orbitAngleRad): VoxelVec3 =
        VoxelVec3(worldX(angleRad), worldY(angleRad), worldZ(angleRad))

    fun groundShadowPosition(): VoxelVec3 =
        VoxelVec3(worldX(), 0.08f, worldZ())
}

/**
 * Pure-Kotlin 2D effects & lightweight coin physics engine layered over the 3D Kool island.
 *
 * - Vector shapes only (zero image files).
 * - Zero GL or Android framework dependencies so every trigger, bounce, and pause condition
 *   can be deterministically unit-tested on the JVM.
 * - Pauses completely when no transient effects or ambient birds are active, when the Island
 *   tab is hidden, when Build is paused, or when the device screen is off.
 */
class IslandEffectsEngine(
    initialBirdsEnabled: Boolean = true
) {
    private val _particles = ArrayList<EffectParticle>(64)
    val particles: List<EffectParticle> get() = _particles

    private val _fallingCoins = ArrayList<FallingCoin>(24)
    val fallingCoins: List<FallingCoin> get() = _fallingCoins

    private val _birds = ArrayList<SkyBird>(4)
    val birds: List<SkyBird> get() = _birds

    private var seedCounter: Int = 1

    var ambientClockSec: Float = 0f
        private set

    val hasActiveTransientEffects: Boolean
        get() = _particles.isNotEmpty() || _fallingCoins.isNotEmpty()

    init {
        setAmbientBirdsEnabled(initialBirdsEnabled)
    }

    fun setAmbientBirdsEnabled(enabled: Boolean) {
        if (!enabled) {
            _birds.clear()
            return
        }
        if (_birds.isEmpty()) {
            // Flock of sea birds circling and gliding directly above the island canopy & shoreline
            _birds.add(
                SkyBird(
                    orbitCenterX = 8.0f,
                    orbitCenterZ = 8.0f,
                    orbitRadiusX = 3.2f,
                    orbitRadiusZ = 2.6f,
                    altitudeY = 3.3f,
                    orbitAngleRad = 0.4f,
                    angularSpeedRadPerSec = 0.34f,
                    flapPhaseRad = 0f,
                    wingSpanDp = 12.5f
                )
            )
            _birds.add(
                SkyBird(
                    orbitCenterX = 7.6f,
                    orbitCenterZ = 8.2f,
                    orbitRadiusX = 3.6f,
                    orbitRadiusZ = 2.9f,
                    altitudeY = 3.55f,
                    orbitAngleRad = 0.82f,
                    angularSpeedRadPerSec = 0.34f,
                    flapPhaseRad = 1.9f,
                    wingSpanDp = 10.5f
                )
            )
            _birds.add(
                SkyBird(
                    orbitCenterX = 8.2f,
                    orbitCenterZ = 7.7f,
                    orbitRadiusX = 4.6f,
                    orbitRadiusZ = 4.0f,
                    altitudeY = 4.1f,
                    orbitAngleRad = 2.65f,
                    angularSpeedRadPerSec = -0.26f,
                    flapPhaseRad = 3.1f,
                    wingSpanDp = 11.5f
                )
            )
            _birds.add(
                SkyBird(
                    orbitCenterX = 7.9f,
                    orbitCenterZ = 8.4f,
                    orbitRadiusX = 5.1f,
                    orbitRadiusZ = 4.3f,
                    altitudeY = 4.35f,
                    orbitAngleRad = 3.05f,
                    angularSpeedRadPerSec = -0.26f,
                    flapPhaseRad = 4.6f,
                    wingSpanDp = 9.8f
                )
            )
            _birds.add(
                SkyBird(
                    orbitCenterX = 8.0f,
                    orbitCenterZ = 8.0f,
                    orbitRadiusX = 2.3f,
                    orbitRadiusZ = 2.1f,
                    altitudeY = 2.9f,
                    orbitAngleRad = 4.9f,
                    angularSpeedRadPerSec = 0.40f,
                    flapPhaseRad = 2.3f,
                    wingSpanDp = 10.8f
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
        return hasActiveTransientEffects || (ambientEnabled && _birds.isNotEmpty())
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
     * Advances particles, 2D coin gravity & bounce collision, and ambient sky birds by [dtSec].
     */
    fun step(dtSec: Float, ambientEnabled: Boolean) {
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

        // 3. Advance ambient sky clock & 3D island-orbiting soaring birds
        if (ambientEnabled) {
            ambientClockSec += dt
            for (i in 0 until _birds.size) {
                val bird = _birds[i]
                var nextAngle = (bird.orbitAngleRad + bird.angularSpeedRadPerSec * dt) % TWO_PI
                if (nextAngle < 0f) nextAngle += TWO_PI
                bird.orbitAngleRad = nextAngle

                // Wrap flapPhaseRad modulo 8*PI so sin(flapPhaseRad), sin(flapPhaseRad * 0.5),
                // and sin(2*angle + flapPhaseRad * 0.25) are all C-infinity continuous across wraparound.
                var nextFlap = (bird.flapPhaseRad + dt * BIRD_FLAP_SPEED_RAD_PER_SEC) % EIGHT_PI
                if (nextFlap < 0f) nextFlap += EIGHT_PI
                bird.flapPhaseRad = nextFlap
            }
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
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val EIGHT_PI = (8.0 * PI).toFloat()
        private const val MAX_PARTICLES = 120
        private const val MAX_FALLING_COINS = 32
    }
}
