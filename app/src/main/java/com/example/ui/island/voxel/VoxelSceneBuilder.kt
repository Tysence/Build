package com.example.ui.island.voxel

import com.example.data.local.PlacedPieceEntity
import com.example.domain.IslandCategory
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.ui.island.SelectedCellState
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin procedural voxel scene generator from [IslandMapEngine.OccupancyIndex].
 *
 * Builds:
 * - 16x16 voxel-styled height-map terrain (heights 0..3: sand=1, grass/terracotta/stone=2,
 *   cliff_rock=3, sea=0) with smooth stepped beach slopes, sculpted rocky cliff ledges,
 *   tapered rocky underside, underwater seabed, and shoreline foam ring.
 * - Instanced vegetation transforms for palms, pines/cypress, grass tufts, and flowers
 *   (rendered with vertex-shader wind sway) plus analytic bobbing boat transforms.
 * - Merged static buildings/props mesh + merged emissive night windows/lanterns mesh.
 * - Optional `.glb` override placement records when `.glb` files exist under `assets/island3d/`.
 *
 * Runs with zero GL dependencies so all geometry building can be unit-tested on the JVM.
 */
object VoxelSceneBuilder {

    const val GRID_SIZE = IslandMapEngine.GRID_SIZE
    const val VOXEL_HEIGHT_UNIT = 0.50f
    const val MAX_COLUMN_HEIGHT = 3

    private const val COLOR_SAND = 0xFFEDD69E.toInt()
    private const val COLOR_WET_SAND = 0xFFD9BE82.toInt()
    private const val COLOR_SEABED_SHALLOW = 0xFFB8C9A2.toInt()
    private const val COLOR_SEABED_DEEP = 0xFF5D9BA6.toInt()
    private const val COLOR_GRASS = 0xFF69BC66.toInt()
    private const val COLOR_DIRT = 0xFFB08A5B.toInt()
    private const val COLOR_STONE = 0xFFD9DFE3.toInt()
    private const val COLOR_TERRACOTTA = 0xFFD68565.toInt()
    private const val COLOR_CLIFF = 0xFF8C9AA3.toInt()
    private const val COLOR_CLIFF_DARK = 0xFF6E7D87.toInt()
    private const val COLOR_UNDERSIDE_TOP = 0xFF7D8B94.toInt()
    private const val COLOR_UNDERSIDE_DEEP = 0xFF5A6770.toInt()
    private const val COLOR_FOAM = 0xFFF2FAFF.toInt()

    /** Maps a terrain piece itemId to an integer voxel column height in 1..3 (0 = sea). */
    fun terrainColumnHeight(terrainPiece: PlacedPieceEntity?): Int {
        if (terrainPiece == null) return 0
        val id = terrainPiece.itemId.lowercase()
        return when {
            id.contains("cliff") || id.contains("rock") || id.contains("hill") -> 3
            id.contains("grass") || id.contains("meadow") ||
                id.contains("cobble") || id.contains("stone") ||
                id.contains("terracotta") || id.contains("plaza") -> 2
            else -> 1 // Warm sand / beach sits right above sea level
        }.coerceIn(1, MAX_COLUMN_HEIGHT)
    }

    fun terrainTopColor(itemId: String): Int {
        val id = itemId.lowercase()
        return when {
            id.contains("grass") || id.contains("meadow") -> COLOR_GRASS
            id.contains("cobble") || id.contains("stone") || id.contains("path") -> COLOR_STONE
            id.contains("terracotta") || id.contains("plaza") -> COLOR_TERRACOTTA
            id.contains("cliff") || id.contains("rock") -> COLOR_CLIFF
            else -> COLOR_SAND
        }
    }

    fun columnTopWorldY(heightLayers: Int): Float = heightLayers * VOXEL_HEIGHT_UNIT

    fun buildScene(
        occupancyIndex: IslandMapEngine.OccupancyIndex,
        catalogById: Map<String, IslandItemSpec>,
        excludedPieceId: Long? = null,
        availableGlbIds: Set<String> = emptySet()
    ): VoxelSceneGeometry {
        val heights = IntArray(GRID_SIZE * GRID_SIZE)
        val pickTop = FloatArray(GRID_SIZE * GRID_SIZE)
        val terrainIds = arrayOfNulls<String>(GRID_SIZE * GRID_SIZE)
        val occupiedByObject = BooleanArray(GRID_SIZE * GRID_SIZE)

        for (gy in 0 until GRID_SIZE) {
            for (gx in 0 until GRID_SIZE) {
                val idx = gy * GRID_SIZE + gx
                val t = occupancyIndex.terrainAt(gx, gy)
                val h = terrainColumnHeight(t)
                heights[idx] = h
                pickTop[idx] = columnTopWorldY(h)
                terrainIds[idx] = t?.itemId
            }
        }

        for (piece in occupancyIndex.objectList) {
            for (dy in 0 until piece.footprintH.coerceAtLeast(1)) {
                for (dx in 0 until piece.footprintW.coerceAtLeast(1)) {
                    val cx = piece.gx + dx
                    val cy = piece.gy + dy
                    if (cx in 0 until GRID_SIZE && cy in 0 until GRID_SIZE) {
                        occupiedByObject[cy * GRID_SIZE + cx] = true
                    }
                }
            }
        }

        val terrainBuilder = VoxelMeshBuilder(initialQuads = 1536)
        val foamBuilder = VoxelMeshBuilder(initialQuads = 160)

        fun heightAt(gx: Int, gy: Int): Int {
            if (gx !in 0 until GRID_SIZE || gy !in 0 until GRID_SIZE) return 0
            return heights[gy * GRID_SIZE + gx]
        }

        // Precompute Chebyshev distance to nearest land cell for sculpted seabed depth gradient
        val distToLand = IntArray(GRID_SIZE * GRID_SIZE) { 99 }
        for (gy in 0 until GRID_SIZE) {
            for (gx in 0 until GRID_SIZE) {
                if (heights[gy * GRID_SIZE + gx] > 0) {
                    distToLand[gy * GRID_SIZE + gx] = 0
                }
            }
        }
        for (pass in 0 until 4) {
            for (gy in 0 until GRID_SIZE) {
                for (gx in 0 until GRID_SIZE) {
                    val idx = gy * GRID_SIZE + gx
                    var d = distToLand[idx]
                    if (gx > 0) d = min(d, distToLand[idx - 1] + 1)
                    if (gx < GRID_SIZE - 1) d = min(d, distToLand[idx + 1] + 1)
                    if (gy > 0) d = min(d, distToLand[idx - GRID_SIZE] + 1)
                    if (gy < GRID_SIZE - 1) d = min(d, distToLand[idx + GRID_SIZE] + 1)
                    distToLand[idx] = d
                }
            }
        }

        val palmInstances = ArrayList<VoxelInstanceTransform>()
        val pineInstances = ArrayList<VoxelInstanceTransform>()
        val grassTuftInstances = ArrayList<VoxelInstanceTransform>()
        val flowerInstances = ArrayList<VoxelInstanceTransform>()
        val boatInstances = ArrayList<VoxelInstanceTransform>()
        val glbOverrides = ArrayList<VoxelGlbPlacement>()

        // 1. Build 16x16 height-map terrain: smooth stepped beach slopes, rocky cliffs, underside, seabed, foam
        for (gy in 0 until GRID_SIZE) {
            for (gx in 0 until GRID_SIZE) {
                val idx = gy * GRID_SIZE + gx
                val h = heights[idx]
                val x0 = gx.toFloat()
                val z0 = gy.toFloat()
                val x1 = x0 + 1f
                val z1 = z0 + 1f

                if (h <= 0) {
                    // Sea cells rely on the smooth organic turquoise lagoon gradient in VoxelWaterShader
                    // rather than blocky square underwater slabs.
                    continue
                }

                val itemId = terrainIds[idx] ?: "sand_tile"
                val topRgb = terrainTopColor(itemId)
                val isCliff = h >= 3 || itemId.contains("cliff", ignoreCase = true) || itemId.contains("rock", ignoreCase = true)
                val isSand = h == 1
                val isGrass = itemId.contains("grass", ignoreCase = true) || itemId.contains("meadow", ignoreCase = true)

                val hNorth = heightAt(gx, gy - 1)
                val hSouth = heightAt(gx, gy + 1)
                val hWest = heightAt(gx - 1, gy)
                val hEast = heightAt(gx + 1, gy)

                for (layer in 0 until h) {
                    val y0 = layer * VOXEL_HEIGHT_UNIT
                    val y1 = (layer + 1) * VOXEL_HEIGHT_UNIT
                    val isTopLayer = layer == h - 1
                    val rgb = when {
                        isTopLayer -> topRgb
                        isCliff -> if (layer == 0) COLOR_CLIFF_DARK else COLOR_CLIFF
                        isGrass -> COLOR_DIRT
                        else -> COLOR_SAND
                    }
                    val col = VoxelMeshBuilder.variedColor(rgb, gx, layer, gy, strength = 0.055f)
                    terrainBuilder.addBox(
                        minX = x0, minY = y0, minZ = z0,
                        maxX = x1, maxY = y1, maxZ = z1,
                        color = col,
                        drawTop = isTopLayer,
                        drawBottom = false,
                        drawNorth = layer >= hNorth,
                        drawSouth = layer >= hSouth,
                        drawWest = layer >= hWest,
                        drawEast = layer >= hEast
                    )
                }

                // Smooth stepped beach slopes along water-adjacent sand edges (voxel-styled coastal taper)
                if (isSand) {
                    val wetCol = VoxelMeshBuilder.variedColor(COLOR_WET_SAND, gx, 0, gy, strength = 0.04f)
                    val slopeDepth = 0.24f
                    val stepY0 = -0.22f
                    val stepY1 = 0.24f
                    if (hNorth == 0) {
                        terrainBuilder.addBox(x0, stepY0, z0 - slopeDepth, x1, stepY1, z0 + 0.02f, wetCol, drawBottom = false)
                    }
                    if (hSouth == 0) {
                        terrainBuilder.addBox(x0, stepY0, z1 - 0.02f, x1, stepY1, z1 + slopeDepth, wetCol, drawBottom = false)
                    }
                    if (hWest == 0) {
                        terrainBuilder.addBox(x0 - slopeDepth, stepY0, z0, x0 + 0.02f, stepY1, z1, wetCol, drawBottom = false)
                    }
                    if (hEast == 0) {
                        terrainBuilder.addBox(x1 - 0.02f, stepY0, z0, x1 + slopeDepth, stepY1, z1, wetCol, drawBottom = false)
                    }
                }

                // Sculpted rocky cliff buttresses / terraced limestone ledges on height-3 cliffs
                if (isCliff) {
                    val buttressCol = VoxelMeshBuilder.variedColor(COLOR_CLIFF_DARK, gx, 4, gy, strength = 0.06f)
                    val ledgeOut = 0.14f
                    if (hNorth < h) {
                        terrainBuilder.addBox(x0 + 0.08f, 0f, z0 - ledgeOut, x1 - 0.08f, 0.72f, z0 + 0.02f, buttressCol, drawBottom = false)
                    }
                    if (hSouth < h) {
                        terrainBuilder.addBox(x0 + 0.08f, 0f, z1 - 0.02f, x1 - 0.08f, 0.72f, z1 + ledgeOut, buttressCol, drawBottom = false)
                    }
                    if (hWest < h) {
                        terrainBuilder.addBox(x0 - ledgeOut, 0f, z0 + 0.08f, x0 + 0.02f, 0.72f, z1 - 0.08f, buttressCol, drawBottom = false)
                    }
                    if (hEast < h) {
                        terrainBuilder.addBox(x1 - 0.02f, 0f, z0 + 0.08f, x1 + ledgeOut, 0.72f, z1 - 0.08f, buttressCol, drawBottom = false)
                    }
                }

                // Rocky underside tapering beneath land cells (depth 1 on edges, depth 2 inland)
                val isEdgeLand = hNorth == 0 || hSouth == 0 || hWest == 0 || hEast == 0
                val undersideDepth = if (isEdgeLand) 1 else 2
                for (d in 0 until undersideDepth) {
                    val inset = if (d == 0) 0.04f else 0.14f
                    val uy1 = -d * VOXEL_HEIGHT_UNIT
                    val uy0 = -(d + 1) * VOXEL_HEIGHT_UNIT
                    val rockRgb = if (d == 0) COLOR_UNDERSIDE_TOP else COLOR_UNDERSIDE_DEEP
                    val rockCol = VoxelMeshBuilder.variedColor(rockRgb, gx, -d - 1, gy, strength = 0.07f)
                    terrainBuilder.addBox(
                        minX = x0 + inset, minY = uy0, minZ = z0 + inset,
                        maxX = x1 - inset, maxY = uy1, maxZ = z1 - inset,
                        color = rockCol,
                        drawTop = false,
                        drawBottom = d == undersideDepth - 1,
                        drawNorth = isEdgeLand || d > 0 || hNorth == 0,
                        drawSouth = isEdgeLand || d > 0 || hSouth == 0,
                        drawWest = isEdgeLand || d > 0 || hWest == 0,
                        drawEast = isEdgeLand || d > 0 || hEast == 0
                    )
                }

                // Delicate translucent shoreline foam strips hugging the coast
                val foamY0 = 0.012f
                val foamY1 = 0.032f
                val foamWidth = if (isSand) 0.16f else 0.10f
                val foamCol = VoxelMeshBuilder.variedColor(COLOR_FOAM, gx, 9, gy, strength = 0.015f, alpha = 0.36f)
                if (hNorth == 0) {
                    foamBuilder.addBox(x0 - 0.03f, foamY0, z0 - foamWidth, x1 + 0.03f, foamY1, z0 + 0.01f, foamCol, drawBottom = false)
                }
                if (hSouth == 0) {
                    foamBuilder.addBox(x0 - 0.03f, foamY0, z1 - 0.01f, x1 + 0.03f, foamY1, z1 + foamWidth, foamCol, drawBottom = false)
                }
                if (hWest == 0) {
                    foamBuilder.addBox(x0 - foamWidth, foamY0, z0 - 0.03f, x0 + 0.01f, foamY1, z1 + 0.03f, foamCol, drawBottom = false)
                }
                if (hEast == 0) {
                    foamBuilder.addBox(x1 - 0.01f, foamY0, z0 - 0.03f, x1 + foamWidth, foamY1, z1 + 0.03f, foamCol, drawBottom = false)
                }

                // Scatter lush procedural grass tufts on unoccupied grass/meadow tiles for instanced wind sway
                if (isGrass && !occupiedByObject[idx]) {
                    val topY = columnTopWorldY(h)
                    val tuftCount = if (VoxelMeshBuilder.hash01(gx, 13, gy) > 0.35f) 2 else 1
                    for (t in 0 until tuftCount) {
                        val ox = 0.22f + VoxelMeshBuilder.hash01(gx * 5 + t, 19, gy * 3) * 0.56f
                        val oz = 0.22f + VoxelMeshBuilder.hash01(gx * 3, 29, gy * 7 + t) * 0.56f
                        val sc = 0.72f + VoxelMeshBuilder.hash01(gx + t, 37, gy) * 0.42f
                        val rot = VoxelMeshBuilder.hash01(gx, 41 + t, gy) * 360f
                        grassTuftInstances += VoxelInstanceTransform(
                            x = gx + ox,
                            y = topY,
                            z = gy + oz,
                            scale = sc,
                            rotYDeg = rot,
                            phaseSeed = (gx * 0.73f + gy * 1.19f + t * 2.1f)
                        )
                    }
                }
            }
        }

        // 2. Partition placed objects into: optional .glb overrides, instanced swaying vegetation,
        //    analytic bobbing boats, and merged static buildings/props + glowing night windows
        val objectsBuilder = VoxelMeshBuilder(initialQuads = 1024)
        val glowBuilder = VoxelMeshBuilder(initialQuads = 128)

        for (piece in occupancyIndex.objectList) {
            if (excludedPieceId != null && piece.id == excludedPieceId) continue
            val spec = catalogById[piece.itemId]
            val category = spec?.category ?: IslandCategory.PROPS
            val prefab = VoxelPrefabs.resolveForItem(piece.itemId, category)
            val fw = piece.footprintW.coerceAtLeast(1)
            val fh = piece.footprintH.coerceAtLeast(1)
            val baseY = resolveObjectBaseY(heights, piece.gx, piece.gy, fw, fh)
            val centerX = piece.gx + fw * 0.5f
            val centerZ = piece.gy + fh * 0.5f

            // Always update pickTopHeights so tapping tall buildings/trees/boats picks their exact cells!
            val topY = baseY + prefab.heightInWorldUnits
            for (dy in 0 until fh) {
                for (dx in 0 until fw) {
                    val cx = piece.gx + dx
                    val cy = piece.gy + dy
                    if (cx in 0 until GRID_SIZE && cy in 0 until GRID_SIZE) {
                        val pIdx = cy * GRID_SIZE + cx
                        pickTop[pIdx] = max(pickTop[pIdx], topY)
                    }
                }
            }

            // Optional .glb asset override for buildings & trees if assets/island3d/<id>.glb exists
            val normalizedId = piece.itemId.lowercase()
            val supportsGlb = category == IslandCategory.BUILDINGS ||
                category == IslandCategory.NATURE ||
                prefab == VoxelPrefabs.WHITE_COTTAGE ||
                prefab == VoxelPrefabs.BLUE_DOME_CHAPEL ||
                prefab == VoxelPrefabs.SEASIDE_TAVERNA ||
                prefab == VoxelPrefabs.WINDMILL ||
                prefab == VoxelPrefabs.LIGHTHOUSE ||
                prefab == VoxelPrefabs.CLIFFSIDE_VILLA ||
                prefab == VoxelPrefabs.PALM_TREE ||
                prefab == VoxelPrefabs.PINE_TREE ||
                prefab == VoxelPrefabs.ROUND_TREE
            if (supportsGlb && availableGlbIds.contains(normalizedId)) {
                glbOverrides += VoxelGlbPlacement(
                    pieceId = piece.id,
                    itemId = normalizedId,
                    x = centerX,
                    y = baseY,
                    z = centerZ,
                    scale = ((fw + fh) * 0.5f).coerceAtLeast(1f),
                    rotYDeg = if (piece.flipped) 90f else 0f
                )
                continue
            }

            // Route swaying flora to GPU-instanced vegetation meshes & boats to analytic bobbing mesh
            val rotY = (if (piece.flipped) 90f else 0f) +
                (VoxelMeshBuilder.hash01(piece.gx, 53, piece.gy) - 0.5f) * 28f
            val scaleVar = (0.94f + VoxelMeshBuilder.hash01(piece.gx, 61, piece.gy) * 0.14f) *
                min(fw, fh).toFloat()
            val seed = piece.gx * 0.85f + piece.gy * 1.37f

            when (prefab) {
                VoxelPrefabs.PALM_TREE -> {
                    palmInstances += VoxelInstanceTransform(centerX, baseY, centerZ, scaleVar, rotY, seed)
                    continue
                }
                VoxelPrefabs.PINE_TREE -> {
                    pineInstances += VoxelInstanceTransform(centerX, baseY, centerZ, scaleVar, rotY, seed)
                    continue
                }
                VoxelPrefabs.FLOWERS -> {
                    flowerInstances += VoxelInstanceTransform(centerX, baseY, centerZ, scaleVar, rotY, seed)
                    continue
                }
                VoxelPrefabs.BOAT -> {
                    boatInstances += VoxelInstanceTransform(
                        x = centerX,
                        y = max(baseY, 0f) + prefab.yOffset,
                        z = centerZ,
                        scale = min(fw, fh).toFloat(),
                        rotYDeg = if (piece.flipped) 90f else 0f,
                        phaseSeed = seed
                    )
                    continue
                }
            }

            // Merge all static buildings, walls, olive trees, piers, lanterns, and props into 1 mesh (+ glow windows)
            appendPrefabVoxels(
                prefab = prefab,
                gx = piece.gx,
                gy = piece.gy,
                footprintW = fw,
                footprintH = fh,
                flipped = piece.flipped,
                baseY = baseY,
                opaqueBuilder = objectsBuilder,
                emissiveBuilder = glowBuilder,
                alphaOverride = 1f
            )
        }

        val terrainMesh = terrainBuilder.build()
        val foamMesh = foamBuilder.build()
        val objectsMesh = objectsBuilder.build()
        val glowMesh = glowBuilder.build()

        var staticMeshes = 0
        if (!terrainMesh.isEmpty) staticMeshes++
        if (!foamMesh.isEmpty) staticMeshes++
        if (!objectsMesh.isEmpty) staticMeshes++
        if (!glowMesh.isEmpty) staticMeshes++

        return VoxelSceneGeometry(
            terrainMesh = terrainMesh,
            shorelineFoamMesh = foamMesh,
            objectsMesh = objectsMesh,
            glowWindowsMesh = glowMesh,
            columnHeights = heights,
            pickTopHeights = pickTop,
            staticMeshCount = staticMeshes,
            palmInstances = palmInstances,
            pineInstances = pineInstances,
            grassTuftInstances = grassTuftInstances,
            flowerInstances = flowerInstances,
            boatInstances = boatInstances,
            glbOverrides = glbOverrides
        )
    }

    /**
     * Builds a reusable centered prototype mesh for an instanced prefab (palm, pine, grass tuft,
     * flower, or bobbing boat) with its base anchored cleanly at `y = 0`.
     */
    fun buildPrefabPrototypeMesh(prefab: VoxelPrefab, footprintSize: Int = 1): VoxelMeshData {
        val builder = VoxelMeshBuilder(initialQuads = 128)
        appendPrefabAtOrigin(
            prefab = prefab,
            originX = 0f,
            originY = 0f,
            originZ = 0f,
            footprintW = footprintSize.coerceAtLeast(1),
            footprintH = footprintSize.coerceAtLeast(1),
            flipped = false,
            seedOffsetX = 7,
            seedOffsetZ = 13,
            opaqueBuilder = builder,
            emissiveBuilder = builder,
            alphaOverride = 1f,
            tintRgbOverride = null
        )
        return builder.build()
    }

    /**
     * Builds a single-piece mesh (used for translucent placement ghost or spring pop-in animation)
     * centered around local origin `(0, 0, 0)` so the Kool Node can animate its scale cleanly!
     */
    fun buildSinglePieceMesh(
        spec: IslandItemSpec,
        footprintW: Int,
        footprintH: Int,
        flipped: Boolean,
        alpha: Float = 1f,
        tintRgbOverride: Int? = null
    ): VoxelMeshData {
        val builder = VoxelMeshBuilder(initialQuads = 128)
        if (spec.category == IslandCategory.TERRAIN) {
            val h = terrainColumnHeight(
                PlacedPieceEntity(
                    itemId = spec.id,
                    layer = "TERRAIN",
                    gx = 0,
                    gy = 0
                )
            )
            val rgb = tintRgbOverride ?: terrainTopColor(spec.id)
            val col = VoxelRgba.fromRgb(rgb, alpha)
            builder.addBox(
                minX = -0.5f, minY = 0f, minZ = -0.5f,
                maxX = 0.5f, maxY = h * VOXEL_HEIGHT_UNIT, maxZ = 0.5f,
                color = col
            )
            return builder.build()
        }

        val prefab = VoxelPrefabs.resolveForItem(spec.id, spec.category)
        appendPrefabVoxelsCentered(
            prefab = prefab,
            footprintW = footprintW.coerceAtLeast(1),
            footprintH = footprintH.coerceAtLeast(1),
            flipped = flipped,
            opaqueBuilder = builder,
            emissiveBuilder = builder,
            alphaOverride = alpha,
            tintRgbOverride = tintRgbOverride
        )
        return builder.build()
    }

    /**
     * Builds a translucent cell selection indicator conforming to the column heights underneath
     * the footprint (green when valid, red when invalid).
     */
    fun buildSelectionMesh(
        selectedCell: SelectedCellState,
        columnHeights: IntArray
    ): VoxelMeshData {
        val builder = VoxelMeshBuilder(initialQuads = 32)
        val fillColor = if (selectedCell.isValid) {
            VoxelRgba(0.18f, 0.85f, 0.44f, 0.42f)
        } else {
            VoxelRgba(0.94f, 0.28f, 0.28f, 0.46f)
        }
        val borderColor = if (selectedCell.isValid) {
            VoxelRgba(0.24f, 0.96f, 0.52f, 0.90f)
        } else {
            VoxelRgba(1.0f, 0.34f, 0.34f, 0.92f)
        }

        for (dy in 0 until selectedCell.footprintH.coerceAtLeast(1)) {
            for (dx in 0 until selectedCell.footprintW.coerceAtLeast(1)) {
                val cx = selectedCell.gx + dx
                val cy = selectedCell.gy + dy
                if (cx !in 0 until GRID_SIZE || cy !in 0 until GRID_SIZE) continue
                val h = columnHeights[cy * GRID_SIZE + cx]
                val y = columnTopWorldY(h) + 0.03f
                val x0 = cx.toFloat() + 0.03f
                val z0 = cy.toFloat() + 0.03f
                val x1 = cx.toFloat() + 0.97f
                val z1 = cy.toFloat() + 0.97f
                builder.addBox(x0, y, z0, x1, y + 0.05f, z1, fillColor, drawBottom = false)
                // Crisp raised perimeter bars
                val bar = 0.06f
                builder.addBox(x0, y + 0.04f, z0, x1, y + 0.10f, z0 + bar, borderColor, drawBottom = false)
                builder.addBox(x0, y + 0.04f, z1 - bar, x1, y + 0.10f, z1, borderColor, drawBottom = false)
                builder.addBox(x0, y + 0.04f, z0, x0 + bar, y + 0.10f, z1, borderColor, drawBottom = false)
                builder.addBox(x1 - bar, y + 0.04f, z0, x1, y + 0.10f, z1, borderColor, drawBottom = false)
            }
        }
        return builder.build()
    }

    /** Subtle unlocked build-grid overlay conforming to terrain heights. */
    fun buildGridOverlayMesh(
        expansionRing: Int,
        columnHeights: IntArray
    ): VoxelMeshData {
        val builder = VoxelMeshBuilder(initialQuads = 256)
        val minC = IslandMapEngine.unlockedMin(expansionRing)
        val maxC = IslandMapEngine.unlockedMax(expansionRing)
        val col = VoxelRgba(1f, 1f, 1f, 0.24f)
        val thick = 0.025f
        for (gy in minC..maxC) {
            for (gx in minC..maxC) {
                val h = columnHeights[gy * GRID_SIZE + gx]
                val y = columnTopWorldY(h) + 0.015f
                builder.addBox(gx.toFloat(), y, gy.toFloat(), gx + 1f, y + 0.012f, gy + thick, col, drawBottom = false)
                builder.addBox(gx.toFloat(), y, gy.toFloat(), gx + thick, y + 0.012f, gy + 1f, col, drawBottom = false)
            }
        }
        return builder.build()
    }

    fun resolveObjectBaseY(
        columnHeights: IntArray,
        gx: Int,
        gy: Int,
        footprintW: Int,
        footprintH: Int
    ): Float {
        var maxH = 0
        for (dy in 0 until footprintH.coerceAtLeast(1)) {
            for (dx in 0 until footprintW.coerceAtLeast(1)) {
                val cx = gx + dx
                val cy = gy + dy
                if (cx in 0 until GRID_SIZE && cy in 0 until GRID_SIZE) {
                    maxH = max(maxH, columnHeights[cy * GRID_SIZE + cx])
                }
            }
        }
        return columnTopWorldY(maxH)
    }

    private fun appendPrefabVoxels(
        prefab: VoxelPrefab,
        gx: Int,
        gy: Int,
        footprintW: Int,
        footprintH: Int,
        flipped: Boolean,
        baseY: Float,
        opaqueBuilder: VoxelMeshBuilder,
        emissiveBuilder: VoxelMeshBuilder,
        alphaOverride: Float
    ) {
        val centerX = gx + footprintW * 0.5f
        val centerZ = gy + footprintH * 0.5f
        appendPrefabAtOrigin(
            prefab = prefab,
            originX = centerX,
            originY = baseY + prefab.yOffset,
            originZ = centerZ,
            footprintW = footprintW,
            footprintH = footprintH,
            flipped = flipped,
            seedOffsetX = gx * 7,
            seedOffsetZ = gy * 11,
            opaqueBuilder = opaqueBuilder,
            emissiveBuilder = emissiveBuilder,
            alphaOverride = alphaOverride,
            tintRgbOverride = null
        )
    }

    private fun appendPrefabVoxelsCentered(
        prefab: VoxelPrefab,
        footprintW: Int,
        footprintH: Int,
        flipped: Boolean,
        opaqueBuilder: VoxelMeshBuilder,
        emissiveBuilder: VoxelMeshBuilder,
        alphaOverride: Float,
        tintRgbOverride: Int?
    ) {
        appendPrefabAtOrigin(
            prefab = prefab,
            originX = 0f,
            originY = prefab.yOffset,
            originZ = 0f,
            footprintW = footprintW,
            footprintH = footprintH,
            flipped = flipped,
            seedOffsetX = 3,
            seedOffsetZ = 5,
            opaqueBuilder = opaqueBuilder,
            emissiveBuilder = emissiveBuilder,
            alphaOverride = alphaOverride,
            tintRgbOverride = tintRgbOverride
        )
    }

    private fun appendPrefabAtOrigin(
        prefab: VoxelPrefab,
        originX: Float,
        originY: Float,
        originZ: Float,
        footprintW: Int,
        footprintH: Int,
        flipped: Boolean,
        seedOffsetX: Int,
        seedOffsetZ: Int,
        opaqueBuilder: VoxelMeshBuilder,
        emissiveBuilder: VoxelMeshBuilder,
        alphaOverride: Float,
        tintRgbOverride: Int?
    ) {
        val srcW = prefab.gridWidthX
        val srcD = prefab.gridDepthZ
        val effW = if (flipped) srcD else srcW
        val effD = if (flipped) srcW else srcD

        // Fit prefab neatly inside its footprint (preserving aspect ratio)
        val scaleX = (footprintW * 0.94f) / (effW * prefab.subVoxelSize).coerceAtLeast(0.01f)
        val scaleZ = (footprintH * 0.94f) / (effD * prefab.subVoxelSize).coerceAtLeast(0.01f)
        val fitScale = minOf(scaleX, scaleZ, 1.15f)
        val voxSize = prefab.subVoxelSize * fitScale

        val startX = originX - (effW * voxSize) * 0.5f
        val startZ = originZ - (effD * voxSize) * 0.5f

        val layerCount = prefab.layers.size
        fun charAt(ly: Int, ex: Int, ez: Int): Char {
            if (ly !in 0 until layerCount || ex !in 0 until effW || ez !in 0 until effD) return '.'
            val sx = if (flipped) ez else ex
            val sz = if (flipped) (srcD - 1 - ex) else ez
            val rows = prefab.layers[ly]
            if (sz !in rows.indices) return '.'
            val row = rows[sz]
            return if (sx in row.indices) row[sx] else '.'
        }

        fun isSolid(ly: Int, ex: Int, ez: Int): Boolean {
            val ch = charAt(ly, ex, ez)
            return ch != '.' && ch != ' ' && prefab.palette.containsKey(ch)
        }

        for (ly in 0 until layerCount) {
            val y0 = originY + ly * voxSize
            val y1 = y0 + voxSize
            for (ez in 0 until effD) {
                for (ex in 0 until effW) {
                    val ch = charAt(ly, ex, ez)
                    if (ch == '.' || ch == ' ') continue
                    val entry = prefab.palette[ch] ?: continue
                    val targetBuilder = if (entry.isEmissive) emissiveBuilder else opaqueBuilder
                    val rgb = tintRgbOverride ?: entry.rgb
                    val col = VoxelMeshBuilder.variedColor(
                        baseRgb = rgb,
                        vx = ex + seedOffsetX,
                        vy = ly,
                        vz = ez + seedOffsetZ,
                        strength = if (tintRgbOverride != null) 0.02f else entry.variation,
                        alpha = alphaOverride
                    )
                    val x0 = startX + ex * voxSize
                    val x1 = x0 + voxSize
                    val z0 = startZ + ez * voxSize
                    val z1 = z0 + voxSize
                    targetBuilder.addBox(
                        minX = x0, minY = y0, minZ = z0,
                        maxX = x1, maxY = y1, maxZ = z1,
                        color = col,
                        drawTop = !isSolid(ly + 1, ex, ez),
                        drawBottom = ly > 0 && !isSolid(ly - 1, ex, ez),
                        drawNorth = !isSolid(ly, ex, ez - 1),
                        drawSouth = !isSolid(ly, ex, ez + 1),
                        drawWest = !isSolid(ly, ex - 1, ez),
                        drawEast = !isSolid(ly, ex + 1, ez)
                    )
                }
            }
        }
    }
}
