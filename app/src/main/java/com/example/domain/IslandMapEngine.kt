package com.example.domain

import com.example.data.local.PlacedPieceEntity

/**
 * Pure-Kotlin 16x16 isometric map engine with O(1) terrain & object occupancy lookups.
 *
 * Coordinate space: gx in 0..15, gy in 0..15 (256 total tiles).
 * Starter island: centered 4x4 sand patch (6..9 x 6..9), pre-placed and free.
 * Expansion ring r in 1..6 unlocks concentric rings out to (6-r)..(9+r),
 * reaching the full 16x16 grid at ring 6.
 */
object IslandMapEngine {

    const val GRID_SIZE = 16
    const val TOTAL_TILES = GRID_SIZE * GRID_SIZE
    const val STARTER_MIN = 6
    const val STARTER_MAX = 9

    fun unlockedMin(expansionRing: Int): Int =
        (STARTER_MIN - expansionRing.coerceIn(0, IslandEconomy.MAX_EXPANSION_RING)).coerceAtLeast(0)

    fun unlockedMax(expansionRing: Int): Int =
        (STARTER_MAX + expansionRing.coerceIn(0, IslandEconomy.MAX_EXPANSION_RING)).coerceAtMost(GRID_SIZE - 1)

    fun isInsideGrid(gx: Int, gy: Int): Boolean =
        gx in 0 until GRID_SIZE && gy in 0 until GRID_SIZE

    fun isCellUnlocked(gx: Int, gy: Int, expansionRing: Int): Boolean {
        val min = unlockedMin(expansionRing)
        val max = unlockedMax(expansionRing)
        return gx in min..max && gy in min..max
    }

    /**
     * Generates the free pre-placed starter 4x4 sand patch in open sea.
     */
    fun createStarterSandPatch(sandItemId: String = IslandCatalog.STARTER_SAND_ID): List<PlacedPieceEntity> {
        val list = ArrayList<PlacedPieceEntity>(16)
        for (gy in STARTER_MIN..STARTER_MAX) {
            for (gx in STARTER_MIN..STARTER_MAX) {
                list += PlacedPieceEntity(
                    itemId = sandItemId,
                    layer = PlacementLayer.TERRAIN.name,
                    gx = gx,
                    gy = gy,
                    footprintW = 1,
                    footprintH = 1,
                    flipped = false,
                    isStarter = true,
                    coinCostPaid = 0
                )
            }
        }
        return list
    }

    /**
     * Returns the newly unlocked perimeter ring cells for [newRing] (1..6) as free sand tiles
     * added when the player buys "Expand island".
     */
    fun createRingSandTiles(
        newRing: Int,
        sandItemId: String = IslandCatalog.STARTER_SAND_ID
    ): List<PlacedPieceEntity> {
        val r = newRing.coerceIn(1, IslandEconomy.MAX_EXPANSION_RING)
        val min = unlockedMin(r)
        val max = unlockedMax(r)
        val prevMin = unlockedMin(r - 1)
        val prevMax = unlockedMax(r - 1)
        val tiles = ArrayList<PlacedPieceEntity>()
        for (gy in min..max) {
            for (gx in min..max) {
                if (gx in prevMin..prevMax && gy in prevMin..prevMax) continue
                tiles += PlacedPieceEntity(
                    itemId = sandItemId,
                    layer = PlacementLayer.TERRAIN.name,
                    gx = gx,
                    gy = gy,
                    footprintW = 1,
                    footprintH = 1,
                    flipped = false,
                    isStarter = true,
                    coinCostPaid = 0
                )
            }
        }
        return tiles
    }

    fun effectiveFootprint(spec: IslandItemSpec, flipped: Boolean): Pair<Int, Int> {
        val w = spec.footprintW.coerceAtLeast(1)
        val h = spec.footprintH.coerceAtLeast(1)
        return if (flipped && w != h) h to w else w to h
    }

    /**
     * O(1) occupancy index over the 16x16 grid for both terrain and object layers.
     */
    class OccupancyIndex(val pieces: List<PlacedPieceEntity>) {
        private val terrainCells = arrayOfNulls<PlacedPieceEntity>(TOTAL_TILES)
        private val objectCells = arrayOfNulls<PlacedPieceEntity>(TOTAL_TILES)
        val terrainList: List<PlacedPieceEntity>
        val objectList: List<PlacedPieceEntity>

        /** Count of distinct cells on the 16x16 grid that contain terrain or an object (0..256). */
        val builtTileCount: Int

        /** Count of user-built non-starter pieces (used for Island Level = piecesBuilt / 10). */
        val piecesBuiltCount: Int

        init {
            val terrains = ArrayList<PlacedPieceEntity>()
            val objects = ArrayList<PlacedPieceEntity>()
            var userPieces = 0

            for (p in pieces) {
                if (!p.isStarter) userPieces++
                if (p.layer == PlacementLayer.TERRAIN.name) {
                    if (isInsideGrid(p.gx, p.gy)) {
                        terrainCells[idx(p.gx, p.gy)] = p
                        terrains += p
                    }
                } else {
                    objects += p
                    val w = p.footprintW.coerceAtLeast(1)
                    val h = p.footprintH.coerceAtLeast(1)
                    for (dy in 0 until h) {
                        for (dx in 0 until w) {
                            val cx = p.gx + dx
                            val cy = p.gy + dy
                            if (isInsideGrid(cx, cy)) {
                                objectCells[idx(cx, cy)] = p
                            }
                        }
                    }
                }
            }

            terrainList = terrains.sortedWith(compareBy<PlacedPieceEntity> { it.gx + it.gy }.thenBy { it.gx })
            objectList = objects.sortedWith(
                compareBy<PlacedPieceEntity> { (it.gx + it.footprintW - 1) + (it.gy + it.footprintH - 1) }
                    .thenBy { it.gx }
                    .thenBy { it.id }
            )

            var occupied = 0
            for (i in 0 until TOTAL_TILES) {
                if (terrainCells[i] != null || objectCells[i] != null) occupied++
            }
            builtTileCount = occupied
            piecesBuiltCount = userPieces
        }

        fun terrainAt(gx: Int, gy: Int): PlacedPieceEntity? =
            if (isInsideGrid(gx, gy)) terrainCells[idx(gx, gy)] else null

        fun objectAt(gx: Int, gy: Int): PlacedPieceEntity? =
            if (isInsideGrid(gx, gy)) objectCells[idx(gx, gy)] else null

        private fun idx(gx: Int, gy: Int): Int = gy * GRID_SIZE + gx
    }

    enum class PlacementValidation {
        VALID,
        OUT_OF_BOUNDS,
        LOCKED_LAND,
        NEEDS_LAND,
        NEEDS_SEA,
        CELL_OCCUPIED,
        SAME_TERRAIN,
        ITEM_LOCKED
    }

    /**
     * Checks whether [spec] can be placed at ([gx], [gy]) in O(footprintW * footprintH)
     * using O(1) lookups against [index].
     *
     * Rules:
     * - Replacing terrain keeps any existing object on top of that cell.
     * - Objects require empty object cells across their full footprint.
     * - LAND_ONLY objects require terrain underneath every footprint cell.
     * - SEA_ONLY objects require open sea (no terrain) under every footprint cell.
     * - LAND_OR_SEA objects can be placed on either land or sea cells inside the 16x16 grid.
     */
    fun validatePlacement(
        index: OccupancyIndex,
        spec: IslandItemSpec,
        gx: Int,
        gy: Int,
        flipped: Boolean,
        expansionRing: Int,
        islandLevel: Int
    ): PlacementValidation {
        if (islandLevel < spec.unlockLevel) return PlacementValidation.ITEM_LOCKED

        val (fw, fh) = effectiveFootprint(spec, flipped)
        for (dy in 0 until fh) {
            for (dx in 0 until fw) {
                if (!isInsideGrid(gx + dx, gy + dy)) return PlacementValidation.OUT_OF_BOUNDS
            }
        }

        if (spec.layer == PlacementLayer.TERRAIN) {
            if (!isCellUnlocked(gx, gy, expansionRing)) return PlacementValidation.LOCKED_LAND
            val existing = index.terrainAt(gx, gy)
            if (existing != null && existing.itemId == spec.id) return PlacementValidation.SAME_TERRAIN
            return PlacementValidation.VALID
        }

        // OBJECT layer validation
        for (dy in 0 until fh) {
            for (dx in 0 until fw) {
                val cx = gx + dx
                val cy = gy + dy
                if (index.objectAt(cx, cy) != null) return PlacementValidation.CELL_OCCUPIED
                val hasLand = index.terrainAt(cx, cy) != null
                when (spec.surface) {
                    PlacementSurface.LAND_ONLY -> if (!hasLand) return PlacementValidation.NEEDS_LAND
                    PlacementSurface.SEA_ONLY -> if (hasLand) return PlacementValidation.NEEDS_SEA
                    PlacementSurface.LAND_OR_SEA -> Unit
                }
            }
        }
        return PlacementValidation.VALID
    }

    /**
     * Resolves what tapping Erase on ([gx], [gy]) will remove:
     * 1. If an object covers ([gx], [gy]), removes the object and keeps terrain untouched.
     * 2. Else if custom (non-starter) terrain is at ([gx], [gy]), reverts it to starter sand.
     * 3. Starter sand with no object on it cannot be erased.
     */
    fun findEraseTarget(index: OccupancyIndex, gx: Int, gy: Int): PlacedPieceEntity? {
        val obj = index.objectAt(gx, gy)
        if (obj != null) return obj
        val terrain = index.terrainAt(gx, gy)
        if (terrain != null && !terrain.isStarter) return terrain
        return null
    }
}
