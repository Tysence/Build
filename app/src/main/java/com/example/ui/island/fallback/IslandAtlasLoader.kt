package com.example.ui.island.fallback

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.domain.IslandMapEngine
import korlibs.image.atlas.AtlasInfo
import korlibs.image.tiles.Tile
import korlibs.image.tiles.TileMapData
import korlibs.image.tiles.TileSet

/**
 * Single sprite region parsed by KorGE's `korlibs-image` [AtlasInfo].
 */
data class AtlasFrameRect(
    val id: String,
    val rawName: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val rotated: Boolean
)

/**
 * Parsed offline sprite sheet atlas descriptor produced via `korlibs.image.atlas.AtlasInfo`.
 */
data class ParsedIslandAtlas(
    val imageName: String,
    val pageWidth: Int,
    val pageHeight: Int,
    val frames: Map<String, AtlasFrameRect>
)

/**
 * Plain-library KorGE (`com.soywiz:korlibs-image:6.0.0`) sprite-atlas and tilemap tooling for
 * the 2D fallback path only.
 *
 * - Never owns an Activity and never creates an OpenGL surface.
 * - Parses TexturePacker/Spriter JSON, LibGDX `.atlas` text, or Starling `.xml` atlases for
 *   the Mykonos sprite pack offline.
 * - Maps [IslandMapEngine.OccupancyIndex] into a Korlibs [TileMapData] 16x16 grid for 2D tooling.
 */
object IslandAtlasLoader {

    fun parseJsonSpriterAtlas(jsonText: String): ParsedIslandAtlas? {
        if (jsonText.isBlank()) return null
        return runCatching {
            val info = AtlasInfo.loadJsonSpriter(jsonText)
            toParsedAtlas(info)
        }.getOrNull()
    }

    fun parseTextAtlas(atlasText: String): ParsedIslandAtlas? {
        if (atlasText.isBlank()) return null
        val normalized = if (atlasText.startsWith("\n") || atlasText.startsWith("\r\n")) {
            atlasText
        } else {
            "\n$atlasText"
        }
        return runCatching {
            val info = AtlasInfo.loadText(normalized)
            toParsedAtlas(info)
        }.getOrNull()
    }

    fun parseXmlAtlas(xmlText: String): ParsedIslandAtlas? {
        if (xmlText.isBlank()) return null
        return runCatching {
            val info = AtlasInfo.loadXml(xmlText)
            toParsedAtlas(info)
        }.getOrNull()
    }

    /**
     * Scans an offline asset folder (default `assets/island/`) for an atlas descriptor
     * (`*.atlas`, `*atlas*.json`, `*spritesheet*.json`, or `*atlas*.xml`) and slices its
     * sheet PNG into per-frame [Bitmap]s. Returns `null` silently if no atlas exists.
     */
    fun loadSlicedAtlasFromAssets(
        assets: AssetManager,
        rootFolder: String = "island"
    ): Pair<ParsedIslandAtlas, Map<String, Bitmap>>? {
        val entries = runCatching { assets.list(rootFolder)?.toList() ?: emptyList() }
            .getOrDefault(emptyList())
        if (entries.isEmpty()) return null

        val atlasEntry = entries.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".atlas") ||
                ((lower.contains("atlas") || lower.contains("sheet")) &&
                    (lower.endsWith(".json") || lower.endsWith(".xml")))
        } ?: return null

        val rawText = runCatching {
            assets.open("$rootFolder/$atlasEntry").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return null

        val lower = atlasEntry.lowercase()
        val parsed = when {
            lower.endsWith(".atlas") -> parseTextAtlas(rawText)
            lower.endsWith(".xml") -> parseXmlAtlas(rawText)
            else -> parseJsonSpriterAtlas(rawText)
        } ?: return null

        if (parsed.imageName.isBlank()) return parsed to emptyMap()

        val sheetPath = "$rootFolder/${parsed.imageName}"
        val sheetBitmap = runCatching {
            assets.open(sheetPath).use { stream -> BitmapFactory.decodeStream(stream) }
        }.getOrNull() ?: return parsed to emptyMap()

        val sliced = LinkedHashMap<String, Bitmap>(parsed.frames.size)
        for ((id, rect) in parsed.frames) {
            val sx = rect.x.coerceIn(0, (sheetBitmap.width - 1).coerceAtLeast(0))
            val sy = rect.y.coerceIn(0, (sheetBitmap.height - 1).coerceAtLeast(0))
            val sw = rect.width.coerceAtMost(sheetBitmap.width - sx)
            val sh = rect.height.coerceAtMost(sheetBitmap.height - sy)
            if (sw > 0 && sh > 0) {
                runCatching {
                    Bitmap.createBitmap(sheetBitmap, sx, sy, sw, sh)
                }.getOrNull()?.let { sliced[id] = it }
            }
        }
        if (sliced.isNotEmpty()) {
            sheetBitmap.recycle()
        }
        return parsed to sliced
    }

    /**
     * Builds a Korlibs [TileMapData] 16x16 grid directly from [IslandMapEngine.OccupancyIndex]
     * so 2D fallback terrain/object queries can use standard Korlibs tile indexing.
     * Tile index `0` represents open sea; positive indices correspond to [terrainIdToTileIndex].
     */
    fun buildTileMapData(
        occupancyIndex: IslandMapEngine.OccupancyIndex,
        terrainIdToTileIndex: Map<String, Int> = DEFAULT_TERRAIN_TILE_IDS
    ): TileMapData {
        val grid = IslandMapEngine.GRID_SIZE
        val mapData = TileMapData(width = grid, height = grid, tileSet = TileSet.EMPTY)
        for (gy in 0 until grid) {
            for (gx in 0 until grid) {
                val terrain = occupancyIndex.terrainAt(gx, gy)
                val tileIndex = if (terrain == null) {
                    0
                } else {
                    terrainIdToTileIndex[terrain.itemId]
                        ?: inferFallbackTileIndex(terrain.itemId)
                }
                mapData[gx, gy] = Tile(tile = tileIndex)
            }
        }
        return mapData
    }

    private fun toParsedAtlas(info: AtlasInfo): ParsedIslandAtlas? {
        val regions = info.frames
        if (regions.isEmpty()) return null
        val frameMap = LinkedHashMap<String, AtlasFrameRect>(regions.size)
        for (region in regions) {
            val cleanId = normalizeFrameId(region.name)
            if (cleanId.isEmpty()) continue
            val r = region.frame
            if (r.width <= 0 || r.height <= 0) continue
            frameMap[cleanId] = AtlasFrameRect(
                id = cleanId,
                rawName = region.name,
                x = r.x,
                y = r.y,
                width = r.width,
                height = r.height,
                rotated = region.rotated
            )
        }
        if (frameMap.isEmpty()) return null
        return ParsedIslandAtlas(
            imageName = info.image,
            pageWidth = info.size.width,
            pageHeight = info.size.height,
            frames = frameMap
        )
    }

    private fun normalizeFrameId(rawName: String): String =
        rawName.substringAfterLast('/').substringBeforeLast('.').trim()

    private fun inferFallbackTileIndex(itemId: String): Int {
        val lower = itemId.lowercase()
        return when {
            lower.contains("grass") || lower.contains("meadow") -> 2
            lower.contains("stone") || lower.contains("cobble") || lower.contains("path") -> 3
            lower.contains("terracotta") || lower.contains("plaza") -> 4
            lower.contains("cliff") || lower.contains("rock") -> 5
            else -> 1
        }
    }

    val DEFAULT_TERRAIN_TILE_IDS: Map<String, Int> = mapOf(
        "sand_tile" to 1,
        "grass_meadow" to 2,
        "stone_cobble" to 3,
        "terracotta_plaza" to 4,
        "cliff_rock" to 5
    )
}
