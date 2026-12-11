package com.example

import com.example.data.local.PlacedPieceEntity
import com.example.domain.IslandCatalog
import com.example.domain.IslandMapEngine
import com.example.domain.PlacementLayer
import com.example.ui.island.effects.EffectParticleKind
import com.example.ui.island.effects.IslandEffectsEngine
import com.example.ui.island.fallback.IslandAtlasLoader
import com.example.ui.island.voxel.VoxelOrbitCamera
import com.example.ui.island.voxel.VoxelQualityController
import com.example.ui.island.voxel.VoxelQualityTier
import com.example.ui.island.voxel.VoxelSceneBuilder
import com.example.ui.island.voxel.VoxelVec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests (no OpenGL context / no Android surface) covering:
 * 1. Quality tier selection (startup calibration, 60-second re-evaluation, Low drops shadows/SSAO/sway).
 * 2. 2D effect triggers from placement/refund/level-up events, 2D coin gravity/bounce, and pause logic.
 * 3. KorGE (`korlibs-image`) atlas loader parsing (JSON Spriter & text) and 16x16 `TileMapData` building.
 * 4. Upgraded 3D scene instanced flora, analytic boats, optional `.glb` overrides, and `worldToScreen` projection.
 */
class IslandUpgradeUnitTest {

    private val catalogById = IslandCatalog.defaultItems.associateBy { it.id }

    @Test
    fun qualityTier_calibratesAtStartupAndRechecksEvery60Seconds() {
        val controller = VoxelQualityController()
        assertEquals(VoxelQualityTier.MEDIUM, controller.currentTier)
        assertFalse(controller.hasCompletedInitialCalibration)

        // Feed 11 fast frames (< 12 startup threshold) -> no calibration decision yet
        var now = 1_000L
        repeat(11) {
            assertNull(controller.recordFrameTimeMs(11.5f, now))
            now += 16L
        }
        // 12th fast frame -> selects HIGH (shadows + SSAO + sway)
        val startupTier = controller.recordFrameTimeMs(12.0f, now)
        assertEquals(VoxelQualityTier.HIGH, startupTier)
        assertEquals(VoxelQualityTier.HIGH, controller.currentTier)
        assertTrue(controller.hasCompletedInitialCalibration)

        val highCfg = VoxelQualityController.settingsFor(VoxelQualityTier.HIGH)
        assertTrue(highCfg.shadowsEnabled)
        assertTrue(highCfg.ssaoEnabled)
        assertTrue(highCfg.windSwayEnabled)

        // Slow frames BEFORE 60 seconds elapse must NOT flip tier prematurely
        repeat(8) {
            now += 1_000L
            assertNull(controller.recordFrameTimeMs(44.0f, now))
        }
        assertEquals(VoxelQualityTier.HIGH, controller.currentTier)

        // Advance past 60 seconds (60_000 ms) -> drops to LOW (drops shadows, SSAO, and sway)
        now += 55_000L
        val recheckTier = controller.recordFrameTimeMs(42.0f, now)
        assertEquals(VoxelQualityTier.LOW, recheckTier)
        assertEquals(VoxelQualityTier.LOW, controller.currentTier)

        val lowCfg = VoxelQualityController.settingsFor(VoxelQualityTier.LOW)
        assertFalse("LOW tier must drop shadows", lowCfg.shadowsEnabled)
        assertFalse("LOW tier must drop SSAO", lowCfg.ssaoEnabled)
        assertFalse("LOW tier must drop wind sway", lowCfg.windSwayEnabled)

        val medCfg = VoxelQualityController.settingsFor(VoxelQualityTier.MEDIUM)
        assertTrue("MEDIUM tier keeps shadows", medCfg.shadowsEnabled)
        assertFalse("MEDIUM tier disables SSAO (High only)", medCfg.ssaoEnabled)
        assertTrue("MEDIUM tier keeps wind sway", medCfg.windSwayEnabled)

        // Next 60 seconds of mid-range frames (24 ms) recovers to MEDIUM
        repeat(5) {
            now += 1_000L
            controller.recordFrameTimeMs(24.0f, now)
        }
        now += 56_000L
        val recovered = controller.recordFrameTimeMs(23.5f, now)
        assertEquals(VoxelQualityTier.MEDIUM, recovered)
    }

    @Test
    fun effectsEngine_triggersDustSparklesBouncingCoinsAndPausesWhenIdleOrHidden() {
        val engine = IslandEffectsEngine(initialBirdsEnabled = false)

        // Idle with no ambient birds -> loop MUST pause
        assertFalse(engine.hasActiveTransientEffects)
        assertFalse(engine.shouldTick(ambientEnabled = false, isVisibleAndResumed = true, screenOn = true))

        // Placement triggers dust, coin sparkles, energy sparkles, and falling coins
        val anchor = VoxelVec3(7.5f, 1.0f, 7.5f)
        engine.triggerPlacement(worldAnchor = anchor, coinCost = 75, energyCost = 20)

        assertTrue(engine.hasActiveTransientEffects)
        assertTrue(engine.particles.any { it.kind == EffectParticleKind.DUST_PUFF })
        assertTrue(engine.particles.any { it.kind == EffectParticleKind.COIN_SPARKLE })
        assertTrue(engine.particles.any { it.kind == EffectParticleKind.ENERGY_SPARKLE })
        assertTrue("Placement with coinCost should spawn falling coins", engine.fallingCoins.isNotEmpty())

        // Loop runs only while visible, resumed, AND screen is on
        assertTrue(engine.shouldTick(ambientEnabled = false, isVisibleAndResumed = true, screenOn = true))
        assertFalse(engine.shouldTick(ambientEnabled = true, isVisibleAndResumed = false, screenOn = true))
        assertFalse(engine.shouldTick(ambientEnabled = true, isVisibleAndResumed = true, screenOn = false))

        // Step 2D physics -> verify coins hit ground (offsetY == 0) and bounce
        var sawBounce = false
        repeat(45) {
            engine.step(dtSec = 0.025f, ambientEnabled = false)
            if (engine.fallingCoins.any { it.bounces >= 1 }) {
                sawBounce = true
            }
        }
        assertTrue("Falling coins should experience gravity and bounce on ground plane", sawBounce)

        // Advance until all transient effects expire -> engine becomes idle again
        repeat(100) {
            engine.step(dtSec = 0.03f, ambientEnabled = false)
        }
        assertFalse(engine.hasActiveTransientEffects)
        assertFalse(engine.shouldTick(ambientEnabled = false, isVisibleAndResumed = true, screenOn = true))

        // Refund & level-up triggers spawn sparkles and coins
        engine.triggerRefund(anchor, coinsRefunded = 60)
        assertTrue(engine.fallingCoins.isNotEmpty())
        engine.clearTransientEffects()

        engine.triggerLevelUp(anchor)
        assertTrue(engine.particles.any { it.kind == EffectParticleKind.LEVEL_UP_STAR })
        assertTrue(engine.fallingCoins.size >= 4)
    }

    @Test
    fun korgeAtlasLoader_parsesJsonSpriterTextAtlasAndBuildsTileMapData() {
        val sampleJson = """
            {
              "frames": {
                "terrain/sand_tile.png": {
                  "frame": { "x": 0, "y": 0, "w": 64, "h": 64 },
                  "rotated": false,
                  "trimmed": false,
                  "spriteSourceSize": { "x": 0, "y": 0, "w": 64, "h": 64 },
                  "sourceSize": { "w": 64, "h": 64 }
                },
                "buildings/white_cottage.png": {
                  "frame": { "x": 64, "y": 0, "w": 96, "h": 112 },
                  "rotated": false,
                  "trimmed": false,
                  "spriteSourceSize": { "x": 0, "y": 0, "w": 96, "h": 112 },
                  "sourceSize": { "w": 96, "h": 112 }
                },
                "nature/palm_tree.png": {
                  "frame": { "x": 160, "y": 0, "w": 64, "h": 96 },
                  "rotated": false,
                  "trimmed": false,
                  "spriteSourceSize": { "x": 0, "y": 0, "w": 64, "h": 96 },
                  "sourceSize": { "w": 64, "h": 96 }
                }
              },
              "meta": {
                "image": "mykonos_sheet.png",
                "size": { "w": 256, "h": 256 },
                "scale": "1"
              }
            }
        """.trimIndent()

        val parsed = IslandAtlasLoader.parseJsonSpriterAtlas(sampleJson)
        assertNotNull("Valid TexturePacker/Spriter JSON must parse via Korlibs AtlasInfo", parsed)
        assertEquals("mykonos_sheet.png", parsed!!.imageName)
        assertEquals(256, parsed.pageWidth)
        assertEquals(3, parsed.frames.size)

        val cottage = parsed.frames["white_cottage"]
        assertNotNull(cottage)
        assertEquals(64, cottage!!.x)
        assertEquals(0, cottage.y)
        assertEquals(96, cottage.width)
        assertEquals(112, cottage.height)

        // LibGDX text .atlas format
        val sampleTextAtlas = """
            mykonos_sheet.png
            size: 256,256
            format: RGBA8888
            filter: Linear,Linear
            repeat: none
            sand_tile
              rotate: false
              xy: 0, 0
              size: 64, 64
              orig: 64, 64
              offset: 0, 0
              index: -1
            palm_tree
              rotate: false
              xy: 64, 0
              size: 64, 96
              orig: 64, 96
              offset: 0, 0
              index: -1
        """.trimIndent()

        val parsedText = IslandAtlasLoader.parseTextAtlas(sampleTextAtlas)
        assertNotNull("Valid LibGDX text atlas must parse via Korlibs AtlasInfo", parsedText)
        assertEquals(2, parsedText!!.frames.size)
        assertEquals(64, parsedText.frames["palm_tree"]?.x)

        // Malformed / empty input fails cleanly without throwing
        assertNull(IslandAtlasLoader.parseJsonSpriterAtlas(""))
        assertNull(IslandAtlasLoader.parseJsonSpriterAtlas("{not valid json"))

        // Korlibs TileMapData built from OccupancyIndex preserves 16x16 layout
        val pieces = listOf(
            PlacedPieceEntity(id = 1, itemId = "sand_tile", layer = PlacementLayer.TERRAIN.name, gx = 6, gy = 6),
            PlacedPieceEntity(id = 2, itemId = "grass_meadow", layer = PlacementLayer.TERRAIN.name, gx = 7, gy = 7),
            PlacedPieceEntity(id = 3, itemId = "cliff_rock", layer = PlacementLayer.TERRAIN.name, gx = 8, gy = 8)
        )
        val tileMap = IslandAtlasLoader.buildTileMapData(IslandMapEngine.OccupancyIndex(pieces))
        assertEquals(16, tileMap.width)
        assertEquals(16, tileMap.height)
        assertEquals(0, tileMap[0, 0].tile) // sea
        assertEquals(1, tileMap[6, 6].tile) // sand
        assertEquals(2, tileMap[7, 7].tile) // grass
        assertEquals(5, tileMap[8, 8].tile) // cliff
    }

    @Test
    fun upgradedSceneAndCamera_supportsInstancedFloraBoatsGlbOverridesAndWorldToScreen() {
        val pieces = listOf(
            PlacedPieceEntity(id = 1, itemId = "sand_tile", layer = PlacementLayer.TERRAIN.name, gx = 6, gy = 6),
            PlacedPieceEntity(id = 2, itemId = "grass_meadow", layer = PlacementLayer.TERRAIN.name, gx = 7, gy = 6),
            PlacedPieceEntity(id = 3, itemId = "cliff_rock", layer = PlacementLayer.TERRAIN.name, gx = 8, gy = 6),
            PlacedPieceEntity(id = 10, itemId = "palm_tree", layer = PlacementLayer.OBJECT.name, gx = 6, gy = 6),
            PlacedPieceEntity(id = 11, itemId = "cypress_tree", layer = PlacementLayer.OBJECT.name, gx = 8, gy = 6),
            PlacedPieceEntity(id = 12, itemId = "fishing_boat", layer = PlacementLayer.OBJECT.name, gx = 5, gy = 6),
            PlacedPieceEntity(id = 13, itemId = "mykonos_cottage", layer = PlacementLayer.OBJECT.name, gx = 7, gy = 6)
        )
        val occ = IslandMapEngine.OccupancyIndex(pieces)

        // Without .glb overrides: palms, pines, boats instanced/animated; cottage merged into static mesh
        val scene = VoxelSceneBuilder.buildScene(occ, catalogById)
        assertEquals(1, scene.palmInstances.size)
        assertEquals(1, scene.pineInstances.size)
        assertEquals(1, scene.boatInstances.size)
        assertTrue(scene.glbOverrides.isEmpty())
        assertTrue(scene.totalEstimatedDrawCalls < 50)

        // With optional .glb override for mykonos_cottage: routed cleanly to glbOverrides
        val glbScene = VoxelSceneBuilder.buildScene(
            occupancyIndex = occ,
            catalogById = catalogById,
            availableGlbIds = setOf("mykonos_cottage")
        )
        assertEquals(1, glbScene.glbOverrides.size)
        assertEquals("mykonos_cottage", glbScene.glbOverrides.first().itemId)

        // Camera worldToScreen projects lookAt directly to viewport center; centerOnGrid clamps safely
        val cam = VoxelOrbitCamera()
        val center = cam.worldToScreen(cam.computeLookAt(), viewportWidth = 1000f, viewportHeight = 2000f)
        assertNotNull(center)
        assertEquals(500f, center!!.first, 1.0f)
        assertEquals(1000f, center.second, 1.0f)

        cam.centerOnGrid(gx = 0.2f, gy = 15.9f, immediate = true)
        assertEquals(VoxelOrbitCamera.MIN_PAN, cam.targetX, 0.001f)
        assertEquals(VoxelOrbitCamera.MAX_PAN, cam.targetZ, 0.001f)
    }

    @Test
    fun islandBirds_orbitDirectlyAboveIslandAndProjectOnScreen() {
        val engine = IslandEffectsEngine(initialBirdsEnabled = true)
        assertTrue("Ambient flock should spawn directly above island", engine.birds.size >= 3)

        val cam = VoxelOrbitCamera()
        val initialAngles = engine.birds.map { it.orbitAngleRad }

        repeat(40) {
            engine.step(dtSec = 0.05f, ambientEnabled = true)
            for (bird in engine.birds) {
                val pos = bird.worldPositionAt()
                assertTrue("Bird X=${pos.x} should stay over island", pos.x in 2.0f..14.0f)
                assertTrue("Bird Z=${pos.z} should stay over island", pos.z in 2.0f..14.0f)
                assertTrue("Bird Y=${pos.y} should fly above canopy", pos.y in 2.2f..5.0f)

                val projected = cam.worldToScreen(pos, viewportWidth = 1080f, viewportHeight = 2340f)
                assertNotNull("Bird should project onto visible viewport", projected)
            }
        }

        val updatedAngles = engine.birds.map { it.orbitAngleRad }
        assertTrue(
            "Birds should advance smoothly along their island orbits",
            initialAngles.zip(updatedAngles).all { (before, after) -> before != after }
        )
    }

    @Test
    fun islandBirds_moveAtConsistentSpeedAcross60Hz90HzAnd120Hz() {
        val engine60 = IslandEffectsEngine(initialBirdsEnabled = true)
        val engine90 = IslandEffectsEngine(initialBirdsEnabled = true)
        val engine120 = IslandEffectsEngine(initialBirdsEnabled = true)

        val totalSeconds = 4f
        repeat((totalSeconds * 60).toInt()) { engine60.step(1f / 60f, ambientEnabled = true) }
        repeat((totalSeconds * 90).toInt()) { engine90.step(1f / 90f, ambientEnabled = true) }
        repeat((totalSeconds * 120).toInt()) { engine120.step(1f / 120f, ambientEnabled = true) }

        assertEquals(engine60.birds.size, engine90.birds.size)
        assertEquals(engine60.birds.size, engine120.birds.size)

        for (i in engine60.birds.indices) {
            val b60 = engine60.birds[i]
            val b90 = engine90.birds[i]
            val b120 = engine120.birds[i]

            val p60 = b60.worldPositionAt()
            val p90 = b90.worldPositionAt()
            val p120 = b120.worldPositionAt()

            assertEquals("90Hz X should match 60Hz for bird $i", p60.x, p90.x, 1e-3f)
            assertEquals("90Hz Y should match 60Hz for bird $i", p60.y, p90.y, 1e-3f)
            assertEquals("90Hz Z should match 60Hz for bird $i", p60.z, p90.z, 1e-3f)

            assertEquals("120Hz X should match 60Hz for bird $i", p60.x, p120.x, 1e-3f)
            assertEquals("120Hz Y should match 60Hz for bird $i", p60.y, p120.y, 1e-3f)
            assertEquals("120Hz Z should match 60Hz for bird $i", p60.z, p120.z, 1e-3f)
        }
    }

    @Test
    fun islandBirds_haveZeroPositionOrVelocityDiscontinuitiesAcrossPhaseWraps() {
        val engine = IslandEffectsEngine(initialBirdsEnabled = true)
        val dt = 1f / 120f
        // Simulate 12 seconds (> 3 full 8*PI flapPhaseRad wraps and > 12 2*PI cycles)
        val prevPositions = engine.birds.map { it.worldPositionAt() }.toMutableList()
        val prevBob = engine.birds.map { kotlin.math.sin(it.flapPhaseRad * 0.5f) }.toMutableList()
        var prevBobVel = FloatArray(engine.birds.size) { Float.NaN }

        repeat(120 * 12) { frame ->
            engine.step(dt, ambientEnabled = true)
            for (i in engine.birds.indices) {
                val bird = engine.birds[i]
                val cur = bird.worldPositionAt()
                val prev = prevPositions[i]

                // World displacement per 120Hz frame must stay strictly small (no wrap teleport)
                val dx = cur.x - prev.x
                val dy = cur.y - prev.y
                val dz = cur.z - prev.z
                assertTrue("Sudden X jump on bird $i at frame $frame: $dx", kotlin.math.abs(dx) < 0.03f)
                assertTrue("Sudden Y jump on bird $i at frame $frame: $dy", kotlin.math.abs(dy) < 0.01f)
                assertTrue("Sudden Z jump on bird $i at frame $frame: $dz", kotlin.math.abs(dz) < 0.03f)

                // Screen-space bob sin(flapPhaseRad * 0.5) must be C1 continuous across all wraps
                val curBob = kotlin.math.sin(bird.flapPhaseRad * 0.5f)
                val bobVel = (curBob - prevBob[i]) / dt
                if (!prevBobVel[i].isNaN()) {
                    val bobAccel = kotlin.math.abs(bobVel - prevBobVel[i])
                    assertTrue(
                        "Bob velocity discontinuity on bird $i at frame $frame: deltaVel=$bobAccel",
                        bobAccel < 0.25f
                    )
                }
                prevBobVel[i] = bobVel
                prevBob[i] = curBob
                prevPositions[i] = cur
            }
        }
    }

    @Test
    fun islandBirds_clampResumeSpikesAndIgnoreNonPositiveDeltaTime() {
        val engine = IslandEffectsEngine(initialBirdsEnabled = true)
        val initialAngles = engine.birds.map { it.orbitAngleRad }

        // Non-positive or non-finite dt must not move birds
        engine.step(0f, ambientEnabled = true)
        engine.step(-0.016f, ambientEnabled = true)
        engine.step(Float.NaN, ambientEnabled = true)
        assertEquals(initialAngles, engine.birds.map { it.orbitAngleRad })

        // A large resume dt spike must clamp to MAX_STEP_DT_SEC so birds never teleport
        val reference = IslandEffectsEngine(initialBirdsEnabled = true)
        engine.step(2.5f, ambientEnabled = true)
        reference.step(IslandEffectsEngine.MAX_STEP_DT_SEC, ambientEnabled = true)

        for (i in engine.birds.indices) {
            assertEquals(
                reference.birds[i].orbitAngleRad,
                engine.birds[i].orbitAngleRad,
                1e-6f
            )
            assertEquals(
                reference.birds[i].flapPhaseRad,
                engine.birds[i].flapPhaseRad,
                1e-6f
            )
        }
    }
}
