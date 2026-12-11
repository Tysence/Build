package com.example

import com.example.data.local.PlacedPieceEntity
import com.example.domain.IslandCatalog
import com.example.domain.IslandMapEngine
import com.example.domain.PlacementLayer
import com.example.ui.island.SelectedCellState
import com.example.ui.island.voxel.VoxelOrbitCamera
import com.example.ui.island.voxel.VoxelPrefabs
import com.example.ui.island.voxel.VoxelRay
import com.example.ui.island.voxel.VoxelRayPicker
import com.example.ui.island.voxel.VoxelSceneBuilder
import com.example.ui.island.voxel.VoxelVec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests (no OpenGL / Android surface) covering:
 * - Procedural voxel scene building from [IslandMapEngine.OccupancyIndex]
 * - Ray-to-cell picking with column heights and sea plane
 * - Orbit camera zoom, pan, elevation, 90-degree rotation, and reset limits
 */
class VoxelIslandUnitTest {

    private val catalogById = IslandCatalog.defaultItems.associateBy { it.id }

    @Test
    fun sceneBuilding_producesColumnHeightsUndersideFoamAndMergedObjectsUnder50DrawCalls() {
        val pieces = mutableListOf<PlacedPieceEntity>()
        // 4x4 starter sand (height 1) at (6..9, 6..9)
        for (gy in 6..9) {
            for (gx in 6..9) {
                pieces += PlacedPieceEntity(
                    id = (gy * 16 + gx + 1).toLong(),
                    itemId = "sand_tile",
                    layer = PlacementLayer.TERRAIN.name,
                    gx = gx,
                    gy = gy,
                    isStarter = true
                )
            }
        }
        // Grass (height 2) at (7, 7) and cliff rock (height 3) at (8, 7)
        pieces.removeAll { it.gx == 7 && it.gy == 7 }
        pieces += PlacedPieceEntity(id = 200, itemId = "grass_meadow", layer = PlacementLayer.TERRAIN.name, gx = 7, gy = 7)
        pieces.removeAll { it.gx == 8 && it.gy == 7 }
        pieces += PlacedPieceEntity(id = 201, itemId = "cliff_rock", layer = PlacementLayer.TERRAIN.name, gx = 8, gy = 7)

        // Add varied buildings & nature prefabs (including glowing windows)
        pieces += PlacedPieceEntity(id = 301, itemId = "white_cottage", layer = PlacementLayer.OBJECT.name, gx = 7, gy = 7)
        pieces += PlacedPieceEntity(id = 302, itemId = "windmill", layer = PlacementLayer.OBJECT.name, gx = 8, gy = 7)
        pieces += PlacedPieceEntity(id = 303, itemId = "lighthouse", layer = PlacementLayer.OBJECT.name, gx = 6, gy = 6)
        pieces += PlacedPieceEntity(id = 304, itemId = "palm_tree", layer = PlacementLayer.OBJECT.name, gx = 9, gy = 6)
        pieces += PlacedPieceEntity(id = 305, itemId = "cypress_tree", layer = PlacementLayer.OBJECT.name, gx = 6, gy = 9)
        pieces += PlacedPieceEntity(id = 306, itemId = "wooden_pier", layer = PlacementLayer.OBJECT.name, gx = 5, gy = 7)
        pieces += PlacedPieceEntity(id = 307, itemId = "fishing_boat", layer = PlacementLayer.OBJECT.name, gx = 4, gy = 7)
        pieces += PlacedPieceEntity(id = 308, itemId = "stone_wall", layer = PlacementLayer.OBJECT.name, gx = 9, gy = 8)
        pieces += PlacedPieceEntity(id = 309, itemId = "bougainvillea", layer = PlacementLayer.OBJECT.name, gx = 9, gy = 9)

        val occupancy = IslandMapEngine.OccupancyIndex(pieces)
        val scene = VoxelSceneBuilder.buildScene(occupancy, catalogById)

        // Column heights: sea=0, sand=1, grass=2, cliff_rock=3
        assertEquals(0, scene.columnHeights[0])
        assertEquals(1, scene.columnHeights[6 * 16 + 6])
        assertEquals(2, scene.columnHeights[7 * 16 + 7])
        assertEquals(3, scene.columnHeights[7 * 16 + 8])

        // Terrain, underside (< y=0), shoreline foam, merged objects, and night glow windows all built
        assertTrue("Terrain mesh should have triangles", scene.terrainMesh.triangleCount > 0)
        assertTrue("Shoreline foam should ring land/water edges", scene.shorelineFoamMesh.triangleCount > 0)
        assertTrue("Objects should be merged into objectsMesh", scene.objectsMesh.triangleCount > 0)
        assertTrue("Cottage/lighthouse/windmill should emit night window glow voxels", scene.glowWindowsMesh.triangleCount > 0)

        var hasRockyUnderside = false
        var i = 1
        while (i < scene.terrainMesh.positions.size) {
            if (scene.terrainMesh.positions[i] < -0.1f) {
                hasRockyUnderside = true
                break
            }
            i += 3
        }
        assertTrue("Terrain must include rocky underside voxels below y=0", hasRockyUnderside)

        // Static geometry merged cleanly under 50 draw calls
        assertTrue(
            "Total draw calls (${scene.totalEstimatedDrawCalls}) must stay well under 50",
            scene.totalEstimatedDrawCalls < 50
        )

        // Placement ghost and selection highlight build valid geometry
        val cottageSpec = IslandCatalog.defaultItems.first { it.layer == PlacementLayer.OBJECT }
        val ghost = VoxelSceneBuilder.buildSinglePieceMesh(cottageSpec, cottageSpec.footprintW, cottageSpec.footprintH, flipped = false, alpha = 0.55f)
        assertTrue("Ghost mesh must have triangles", ghost.triangleCount > 0)

        val selection = VoxelSceneBuilder.buildSelectionMesh(
            selectedCell = SelectedCellState(gx = 7, gy = 7, isValid = true, footprintW = 1, footprintH = 1),
            columnHeights = scene.columnHeights
        )
        assertTrue("Selection mesh must have triangles", selection.triangleCount > 0)

        // All catalog items resolve to non-empty prefabs
        for (spec in IslandCatalog.defaultItems) {
            if (spec.layer == PlacementLayer.OBJECT) {
                val prefab = VoxelPrefabs.resolveForItem(spec.id, spec.category)
                assertTrue("Prefab for ${spec.id} must have layers", prefab.layers.isNotEmpty())
            }
        }
    }

    @Test
    fun rayCellPicking_hitsTallColumnsBeforeOccludedCellsAndSupportsSeaCells() {
        val heights = IntArray(VoxelSceneBuilder.GRID_SIZE * VoxelSceneBuilder.GRID_SIZE)
        // Tall cliff column (height = 3 -> topY = 1.5) at (8, 8)
        heights[8 * 16 + 8] = 3
        // Flat sand column (height = 1 -> topY = 0.5) right behind it at (7, 7)
        heights[7 * 16 + 7] = 1

        // Ray starting from (11.5, 3.0, 11.5) aimed through top of (8, 8) at (8.5, 1.2, 8.5)
        // which would continue toward (7, 7) if column height were ignored.
        val origin = VoxelVec3(11.5f, 3.0f, 11.5f)
        val target = VoxelVec3(8.5f, 1.2f, 8.5f)
        val dir = VoxelOrbitCamera.normalize(
            VoxelVec3(target.x - origin.x, target.y - origin.y, target.z - origin.z)
        )
        val pickedTall = VoxelRayPicker.pickCell(VoxelRay(origin, dir), heights)
        assertEquals(8 to 8, pickedTall)

        // Straight downward ray over open sea cell (2, 13) picks sea cell on y=0 plane
        val seaRay = VoxelRay(origin = VoxelVec3(2.5f, 10f, 13.5f), direction = VoxelVec3(0f, -1f, 0f))
        assertEquals(2 to 13, VoxelRayPicker.pickCell(seaRay, heights))

        // Ray completely outside [0..16] misses
        val missRay = VoxelRay(origin = VoxelVec3(-10f, 10f, -10f), direction = VoxelVec3(0f, -1f, 0f))
        assertNull(VoxelRayPicker.pickCell(missRay, heights))

        // Default isometric camera center screen ray hits the center of the 16x16 island
        val camera = VoxelOrbitCamera()
        val centerRay = camera.screenToRay(screenX = 540f, screenY = 960f, viewportWidth = 1080f, viewportHeight = 1920f)
        val centerHit = VoxelRayPicker.pickCell(centerRay, heights)
        assertNotNull("Center ray from default isometric camera should hit the island", centerHit)
        assertTrue("Center X should be near island center (6..9), got ${centerHit!!.first}", centerHit.first in 6..9)
        assertTrue("Center Y should be near island center (6..9), got ${centerHit.second}", centerHit.second in 6..9)
    }

    @Test
    fun orbitCamera_enforcesZoomPanElevationLimitsQuarterTurnAndReset() {
        val cam = VoxelOrbitCamera()

        // Default isometric vantage
        assertEquals(VoxelOrbitCamera.DEFAULT_AZIMUTH_DEG, cam.azimuthDeg, 0.01f)
        assertEquals(VoxelOrbitCamera.DEFAULT_ELEVATION_DEG, cam.elevationDeg, 0.01f)
        assertEquals(VoxelOrbitCamera.DEFAULT_DISTANCE, cam.distance, 0.01f)

        // Extreme zoom-in clamps to MIN_DISTANCE
        cam.zoomBy(100f)
        assertEquals(VoxelOrbitCamera.MIN_DISTANCE, cam.distance, 0.001f)

        // Extreme zoom-out clamps to MAX_DISTANCE
        cam.zoomBy(0.02f)
        assertEquals(VoxelOrbitCamera.MAX_DISTANCE, cam.distance, 0.001f)

        // Elevation limits
        cam.setElevation(5f)
        assertEquals(VoxelOrbitCamera.MIN_ELEVATION_DEG, cam.elevationDeg, 0.001f)
        cam.setElevation(89f)
        assertEquals(VoxelOrbitCamera.MAX_ELEVATION_DEG, cam.elevationDeg, 0.001f)

        // Pan limits in both directions
        cam.panBy(screenDx = 50_000f, screenDy = 50_000f, viewportHeight = 1000f)
        assertTrue(cam.targetX in VoxelOrbitCamera.MIN_PAN..VoxelOrbitCamera.MAX_PAN)
        assertTrue(cam.targetZ in VoxelOrbitCamera.MIN_PAN..VoxelOrbitCamera.MAX_PAN)
        cam.panBy(screenDx = -50_000f, screenDy = -50_000f, viewportHeight = 1000f)
        assertTrue(cam.targetX in VoxelOrbitCamera.MIN_PAN..VoxelOrbitCamera.MAX_PAN)
        assertTrue(cam.targetZ in VoxelOrbitCamera.MIN_PAN..VoxelOrbitCamera.MAX_PAN)

        // 90-degree swipe rotation step
        val beforeAz = cam.targetAzimuthDeg
        cam.rotateQuarterTurn(1)
        assertEquals(beforeAz + 90f, cam.targetAzimuthDeg, 0.001f)
        assertTrue("Camera should animate toward quarter-turn target", cam.isAnimating)
        repeat(60) { cam.stepAnimation(0.033f) }
        assertEquals(beforeAz + 90f, cam.azimuthDeg, 0.1f)

        // Double-tap reset restores default isometric camera
        cam.reset(immediate = true)
        assertEquals(VoxelOrbitCamera.DEFAULT_AZIMUTH_DEG, cam.azimuthDeg, 0.001f)
        assertEquals(VoxelOrbitCamera.DEFAULT_ELEVATION_DEG, cam.elevationDeg, 0.001f)
        assertEquals(VoxelOrbitCamera.DEFAULT_DISTANCE, cam.distance, 0.001f)
        assertEquals(VoxelOrbitCamera.DEFAULT_TARGET, cam.targetX, 0.001f)
        assertEquals(VoxelOrbitCamera.DEFAULT_TARGET, cam.targetZ, 0.001f)
    }

    @Test
    fun orbitCamera_compassHeadingAndCardinalDirectionCycleAcrossQuarterTurns() {
        val cam = VoxelOrbitCamera()
        assertEquals(0f, cam.compassHeadingDeg(), 0.001f)
        assertEquals(0, cam.quarterTurnIndex())
        assertEquals("N", cam.cardinalDirection())

        cam.rotateQuarterTurn(1)
        assertEquals(90f, cam.compassHeadingDeg(), 0.001f)
        assertEquals(1, cam.quarterTurnIndex())
        assertEquals("E", cam.cardinalDirection())

        cam.rotateQuarterTurn(1)
        assertEquals(180f, cam.compassHeadingDeg(), 0.001f)
        assertEquals(2, cam.quarterTurnIndex())
        assertEquals("S", cam.cardinalDirection())

        cam.rotateQuarterTurn(1)
        assertEquals(270f, cam.compassHeadingDeg(), 0.001f)
        assertEquals(3, cam.quarterTurnIndex())
        assertEquals("W", cam.cardinalDirection())

        cam.rotateQuarterTurn(1)
        assertEquals(0f, cam.compassHeadingDeg(), 0.001f)
        assertEquals(0, cam.quarterTurnIndex())
        assertEquals("N", cam.cardinalDirection())

        cam.rotateQuarterTurn(-1)
        assertEquals(3, cam.quarterTurnIndex())
        assertEquals("W", cam.cardinalDirection())

        // Double-tap pan/zoom reset must NOT alter compass rotation
        cam.zoomBy(1.5f)
        cam.panBy(200f, 150f, 1000f)
        cam.resetPanAndZoom(immediate = true)
        assertEquals("W", cam.cardinalDirection())
        assertEquals(VoxelOrbitCamera.DEFAULT_DISTANCE, cam.distance, 0.001f)
        assertEquals(VoxelOrbitCamera.DEFAULT_TARGET, cam.targetX, 0.001f)

        // Compass long-press reset restores North
        cam.reset(immediate = true)
        assertEquals(0f, cam.compassHeadingDeg(), 0.001f)
        assertEquals("N", cam.cardinalDirection())
    }
}
