package com.example.ui.island

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.BuildConfig
import com.example.domain.IslandCatalog
import com.example.domain.IslandCategory
import com.example.domain.IslandItemSpec
import com.example.domain.PlacementSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.min

/**
 * Decoded sprite cached in memory with pixel-calibrated opaque bounds.
 * [isPlaceholder] is true ONLY when the PNG file is missing or unreadable.
 */
data class LoadedSprite(
    val id: String,
    val bitmap: ImageBitmap?,
    val pixelWidth: Int = 0,
    val pixelHeight: Int = 0,
    val bounds: SpritePixelBounds? = null,
    val sampleSize: Int = 1,
    val decodedForTilePx: Int = 0,
    val isPlaceholder: Boolean = true
)

/**
 * Result of discovering and pixel-calibrating `assets/island/`.
 */
data class CalibratedIslandAssets(
    val catalog: List<IslandItemSpec>,
    val sprites: Map<String, LoadedSprite>,
    val terrainRefWidthPx: Float,
    val usedFallbackCatalog: Boolean
)

private data class ManifestEntry(
    val normalizedKey: String,
    val rawId: String,
    val displayName: String? = null,
    val category: IslandCategory? = null,
    val footprintW: Int? = null,
    val footprintH: Int? = null,
    val coinCost: Int? = null,
    val energyCost: Int? = null,
    val unlockLevel: Int? = null,
    val orderIndex: Int = Int.MAX_VALUE,
    val surface: PlacementSurface? = null
)

private data class DiscoveredPng(
    val id: String,
    val assetPath: String,
    val nearestFolderCategory: IslandCategory?
)

/**
 * Offline recursive asset loader & pixel calibrator for `app/src/main/assets/island/`
 * (Mykonos Island Voxels by boona13, MIT).
 *
 * - Recursively walks `assets/island/` to any folder depth.
 * - `id = file name` (without `.png`).
 * - Resolves category from JSON/TXT metadata -> nearest parent folder name -> keyword heuristic (logged).
 * - Built-in catalog is ONLY a fallback when `assets/island/` has no PNG files; never overrides real files.
 * - Calibrates scale from the median opaque width of terrain sprites (`scale = TILE_W / medianTerrainWidth`)
 *   and infers missing object footprints from their scaled opaque width.
 * - Decodes sprites at the requested cache tile width and upgrades in memory if zoom settles higher.
 */
class IslandAssetManager private constructor(private val context: Context) {

    private val spriteCache = ConcurrentHashMap<String, LoadedSprite>()
    private val explicitFootprintIds = ConcurrentHashMap.newKeySet<String>()
    private val loadLock = Any()

    @Volatile
    private var cachedCatalog: List<IslandItemSpec>? = null

    @Volatile
    private var cachedCatalogById: Map<String, IslandItemSpec> = emptyMap()

    @Volatile
    private var cachedTerrainRefWidthPx: Float = DEFAULT_REF_WIDTH_PX

    @Volatile
    private var usedFallbackCatalog: Boolean = true

    @Volatile
    private var debugCatalogLogged: Boolean = false

    fun getTerrainRefWidthPx(): Float = cachedTerrainRefWidthPx

    fun getItemSpec(itemId: String): IslandItemSpec? = cachedCatalogById[itemId]

    fun getCachedSprite(itemId: String): LoadedSprite? = spriteCache[itemId]

    fun snapshotCache(): Map<String, LoadedSprite> = spriteCache.toMap()

    /**
     * Discovers all PNGs/metadata recursively, calibrates terrain median width, infers missing
     * object footprints from opaque pixels, and decodes sprites at [cacheTilePx].
     */
    suspend fun loadAndCalibrate(cacheTilePx: Int): CalibratedIslandAssets =
        withContext(Dispatchers.IO) {
            val safeTilePx = cacheTilePx.coerceIn(MIN_DECODE_TILE_PX, MAX_DECODE_TILE_PX)
            synchronized(loadLock) {
                val existing = cachedCatalog
                if (existing != null) {
                    val upgraded = upgradeSpritesForTileWidthLocked(existing, safeTilePx)
                    return@synchronized CalibratedIslandAssets(
                        catalog = existing,
                        sprites = upgraded,
                        terrainRefWidthPx = cachedTerrainRefWidthPx,
                        usedFallbackCatalog = usedFallbackCatalog
                    )
                }

                val discovery = discoverCatalogLocked(context.assets)
                usedFallbackCatalog = discovery.usedFallback

                val calibratedCatalog = calibrateAndDecodeLocked(
                    assets = context.assets,
                    initialCatalog = discovery.specs,
                    cacheTilePx = safeTilePx
                )
                cachedCatalog = calibratedCatalog
                cachedCatalogById = calibratedCatalog.associateBy { it.id }

                CalibratedIslandAssets(
                    catalog = calibratedCatalog,
                    sprites = spriteCache.toMap(),
                    terrainRefWidthPx = cachedTerrainRefWidthPx,
                    usedFallbackCatalog = usedFallbackCatalog
                )
            }
        }

    /**
     * Upgrades cached sprite bitmaps if zoom settled at a sharper [cacheTilePx].
     * Sprites already decoded at `sampleSize == 1` (full original PNG resolution) are untouched.
     */
    suspend fun decodeSpritesForTileWidth(cacheTilePx: Int): Map<String, LoadedSprite> =
        withContext(Dispatchers.IO) {
            val safeTilePx = cacheTilePx.coerceIn(MIN_DECODE_TILE_PX, MAX_DECODE_TILE_PX)
            synchronized(loadLock) {
                val catalog = cachedCatalog ?: return@synchronized spriteCache.toMap()
                upgradeSpritesForTileWidthLocked(catalog, safeTilePx)
            }
        }

    private data class DiscoveryResult(
        val specs: List<IslandItemSpec>,
        val usedFallback: Boolean
    )

    private fun discoverCatalogLocked(assets: AssetManager): DiscoveryResult {
        val jsonPaths = ArrayList<String>()
        val textPaths = ArrayList<Pair<String, IslandCategory?>>()
        val discoveredPngs = ArrayList<DiscoveredPng>()

        walkAssetsRecursively(
            assets = assets,
            currentPath = ROOT_FOLDER,
            ancestorFolders = emptyList(),
            outJsonPaths = jsonPaths,
            outTextPaths = textPaths,
            outPngs = discoveredPngs
        )

        // Built-in catalog is ONLY a fallback for an empty/missing folder.
        if (discoveredPngs.isEmpty()) {
            explicitFootprintIds.clear()
            IslandCatalog.defaultItems.forEach { explicitFootprintIds.add(it.id) }
            return DiscoveryResult(specs = IslandCatalog.defaultItems, usedFallback = true)
        }

        // Parse every JSON / TXT metadata file discovered at any depth
        val metadataByNormalizedKey = LinkedHashMap<String, ManifestEntry>()
        for (jsonPath in jsonPaths.sorted()) {
            parseJsonMetadata(assets, jsonPath, metadataByNormalizedKey)
        }
        for ((txtPath, folderCat) in textPaths.sortedBy { it.first }) {
            parseTextMetadata(assets, txtPath, folderCat, metadataByNormalizedKey)
        }

        // Deduplicate PNGs by exact id (file name without .png), preserving deterministic path sort order
        val uniquePngs = LinkedHashMap<String, DiscoveredPng>()
        for (png in discoveredPngs.sortedBy { it.assetPath }) {
            uniquePngs.putIfAbsent(png.id, png)
        }

        // Sort discovered PNGs by metadata orderIndex (when present), then alphabetically by id
        val orderedPngs = uniquePngs.values.sortedWith(
            compareBy<DiscoveredPng> {
                metadataByNormalizedKey[normalizeKey(it.id)]?.orderIndex ?: Int.MAX_VALUE
            }.thenBy { it.id.lowercase() }
        )

        explicitFootprintIds.clear()
        var buildingCounter = 0

        val resolved = orderedPngs.map { png ->
            val meta = metadataByNormalizedKey[normalizeKey(png.id)]

            val category = meta?.category
                ?: png.nearestFolderCategory
                ?: run {
                    val (guessed, matchedKeyword) = IslandSpriteCalibrator.inferCategoryByKeywords(png.id)
                    Log.i(
                        TAG,
                        "Category guess: id='${png.id}' -> ${guessed.folderName} " +
                            "(keyword=${matchedKeyword ?: "fallback_default"})"
                    )
                    guessed
                }

            val tierIdx = if (category == IslandCategory.BUILDINGS) {
                val t = buildingCounter
                buildingCounter++
                t
            } else 0

            val defaultCost = IslandCatalog.CostTable.defaultFor(category, png.id, tierIdx)

            val hasMetaFootprint = meta?.footprintW != null || meta?.footprintH != null
            if (hasMetaFootprint || category == IslandCategory.TERRAIN) {
                explicitFootprintIds.add(png.id)
            }
            val footprintW = if (category == IslandCategory.TERRAIN) {
                1
            } else {
                (meta?.footprintW ?: 1).coerceIn(1, 4)
            }
            val footprintH = if (category == IslandCategory.TERRAIN) {
                1
            } else {
                (meta?.footprintH ?: footprintW).coerceIn(1, 4)
            }
            val unlockLevel = (meta?.unlockLevel ?: defaultUnlockLevel(category, tierIdx))
                .coerceAtLeast(0)

            IslandItemSpec(
                id = png.id,
                displayName = meta?.displayName ?: IslandCatalog.prettifyId(png.id),
                category = category,
                assetPath = png.assetPath,
                footprintW = footprintW,
                footprintH = footprintH,
                coinCost = (meta?.coinCost ?: defaultCost.coins).coerceAtLeast(0),
                energyCost = (meta?.energyCost ?: defaultCost.energy).coerceAtLeast(0),
                unlockLevel = unlockLevel,
                surface = meta?.surface ?: IslandCatalog.inferSurface(category, png.id),
                placeholderColorArgb = IslandCatalog.placeholderColorFor(category, png.id)
            )
        }

        return DiscoveryResult(specs = resolved, usedFallback = false)
    }

    /**
     * Recursively traverses `assets/island/` to arbitrary nesting depth.
     */
    private fun walkAssetsRecursively(
        assets: AssetManager,
        currentPath: String,
        ancestorFolders: List<String>,
        outJsonPaths: MutableList<String>,
        outTextPaths: MutableList<Pair<String, IslandCategory?>>,
        outPngs: MutableList<DiscoveredPng>
    ) {
        val entries = runCatching { assets.list(currentPath)?.toList() ?: emptyList() }
            .getOrDefault(emptyList())
        if (entries.isEmpty()) return

        for (entry in entries.sorted()) {
            val childPath = "$currentPath/$entry"
            val subEntries = runCatching { assets.list(childPath)?.toList() ?: emptyList() }
                .getOrDefault(emptyList())

            if (subEntries.isNotEmpty()) {
                walkAssetsRecursively(
                    assets = assets,
                    currentPath = childPath,
                    ancestorFolders = ancestorFolders + entry,
                    outJsonPaths = outJsonPaths,
                    outTextPaths = outTextPaths,
                    outPngs = outPngs
                )
            } else {
                val lower = entry.lowercase()
                val nearestCat = resolveNearestFolderCategory(ancestorFolders)
                when {
                    lower.endsWith(".json") -> outJsonPaths += childPath
                    lower.endsWith(".txt") || lower.endsWith(".csv") -> outTextPaths += (childPath to nearestCat)
                    lower.endsWith(".png") -> {
                        val fileNameId = entry.substringBeforeLast('.').trim()
                        if (fileNameId.isNotEmpty()) {
                            outPngs += DiscoveredPng(
                                id = fileNameId,
                                assetPath = childPath,
                                nearestFolderCategory = nearestCat
                            )
                        }
                    }
                }
            }
        }
    }

    private fun resolveNearestFolderCategory(ancestorFolders: List<String>): IslandCategory? {
        for (folder in ancestorFolders.asReversed()) {
            val parsed = parseCategory(folder)
            if (parsed != null) return parsed
        }
        return null
    }

    /**
     * Two-pass pixel calibration:
     * 1. Decode all TERRAIN sprites at [cacheTilePx] (using original bounds) and compute the
     *    median opaque width (`terrainRefWidthPx`).
     * 2. Compute `scale = cacheTilePx / terrainRefWidthPx`, decode every remaining sprite at
     *    its exact scaled cache size, and infer `(W, H)` footprints for any non-terrain item
     *    without explicit metadata.
     * 3. In debug builds, emit one concise log line per sprite.
     */
    private fun calibrateAndDecodeLocked(
        assets: AssetManager,
        initialCatalog: List<IslandItemSpec>,
        cacheTilePx: Int
    ): List<IslandItemSpec> {
        val terrainSpecs = initialCatalog.filter { it.category == IslandCategory.TERRAIN }
        val objectSpecs = initialCatalog.filter { it.category != IslandCategory.TERRAIN }

        // Pass 1: Decode terrain sprites to measure median opaque terrain width
        val terrainOpaqueWidths = ArrayList<Float>()
        for (spec in terrainSpecs) {
            val loaded = decodeSpriteForTarget(
                assets = assets,
                spec = spec,
                reqW = cacheTilePx,
                reqH = cacheTilePx,
                cacheTilePx = cacheTilePx
            )
            spriteCache[spec.id] = loaded
            val bounds = loaded.bounds
            if (!loaded.isPlaceholder && bounds != null && bounds.hasOpaquePixels) {
                terrainOpaqueWidths += bounds.opaqueWidth
            }
        }

        val allMeasuredWidths = ArrayList<Float>()
        if (terrainOpaqueWidths.isNotEmpty()) {
            cachedTerrainRefWidthPx = IslandSpriteCalibrator.computeMedianTerrainWidth(terrainOpaqueWidths)
        } else {
            // If the pack has no terrain PNGs at all, probe objects to establish a sensible reference width
            for (spec in objectSpecs) {
                val loaded = decodeSpriteForTarget(
                    assets = assets,
                    spec = spec,
                    reqW = cacheTilePx * spec.footprintW,
                    reqH = cacheTilePx * spec.footprintH,
                    cacheTilePx = cacheTilePx
                )
                spriteCache[spec.id] = loaded
                val bounds = loaded.bounds
                if (!loaded.isPlaceholder && bounds != null && bounds.hasOpaquePixels) {
                    allMeasuredWidths += bounds.opaqueWidth
                }
            }
            cachedTerrainRefWidthPx = if (allMeasuredWidths.isNotEmpty()) {
                IslandSpriteCalibrator.computeMedianTerrainWidth(allMeasuredWidths)
            } else {
                DEFAULT_REF_WIDTH_PX
            }
        }

        val scale = IslandSpriteCalibrator.computeUniformScale(
            tileWidthPx = cacheTilePx.toFloat(),
            terrainRefOpaqueWidthPx = cachedTerrainRefWidthPx
        )

        // Ensure every terrain sprite is decoded cleanly at its exact uniform-scaled size
        for (spec in terrainSpecs) {
            val current = spriteCache[spec.id]
            val bounds = current?.bounds
            if (current != null && !current.isPlaceholder && bounds != null) {
                val targetW = ceil(bounds.imageWidth * scale).toInt()
                val targetH = ceil(bounds.imageHeight * scale).toInt()
                val neededSample = IslandSpriteCalibrator.computeInSampleSize(
                    srcW = bounds.imageWidth,
                    srcH = bounds.imageHeight,
                    reqW = targetW,
                    reqH = targetH
                )
                if (neededSample < current.sampleSize) {
                    spriteCache[spec.id] = decodeSpriteWithSample(
                        assets = assets,
                        spec = spec,
                        origW = bounds.imageWidth,
                        origH = bounds.imageHeight,
                        sampleSize = neededSample,
                        cacheTilePx = cacheTilePx,
                        knownBounds = bounds
                    )
                }
            }
        }

        // Pass 2: Decode object sprites at uniform scale and infer footprints where metadata didn't give one
        val calibratedSpecs = initialCatalog.map { spec ->
            if (spec.category == IslandCategory.TERRAIN) {
                spec
            } else {
                val loaded = decodeSpriteAtUniformScale(
                    assets = assets,
                    spec = spec,
                    scale = scale,
                    cacheTilePx = cacheTilePx
                )
                spriteCache[spec.id] = loaded
                val bounds = loaded.bounds
                if (!explicitFootprintIds.contains(spec.id) &&
                    !loaded.isPlaceholder &&
                    bounds != null &&
                    bounds.hasOpaquePixels
                ) {
                    val scaledOpaqueW = bounds.opaqueWidth * scale
                    val (inferredW, inferredH) = IslandSpriteCalibrator.inferFootprintFromScaledWidth(
                        scaledOpaqueWidthPx = scaledOpaqueW,
                        tileWidthPx = cacheTilePx.toFloat()
                    )
                    spec.copy(footprintW = inferredW, footprintH = inferredH)
                } else {
                    spec
                }
            }
        }

        // Debug builds only: log one line per sprite (id, category, size, scale, footprint)
        if (BuildConfig.DEBUG && !debugCatalogLogged) {
            debugCatalogLogged = true
            for (spec in calibratedSpecs) {
                val sp = spriteCache[spec.id]
                val b = sp?.bounds
                val sizeStr = if (b != null) "${b.imageWidth}x${b.imageHeight} (opaque=${b.opaqueWidth.toInt()}x${b.opaqueHeight.toInt()})" else "missing"
                Log.d(
                    TAG,
                    "sprite id=${spec.id} category=${spec.category.folderName} " +
                        "size=$sizeStr scale=${"%.4f".format(scale)} footprint=${spec.footprintW}x${spec.footprintH}"
                )
            }
        }

        return calibratedSpecs
    }

    /**
     * Re-decodes only sprites whose required `inSampleSize` decreased for the new [cacheTilePx].
     */
    private fun upgradeSpritesForTileWidthLocked(
        catalog: List<IslandItemSpec>,
        cacheTilePx: Int
    ): Map<String, LoadedSprite> {
        val scale = IslandSpriteCalibrator.computeUniformScale(
            tileWidthPx = cacheTilePx.toFloat(),
            terrainRefOpaqueWidthPx = cachedTerrainRefWidthPx
        )
        for (spec in catalog) {
            val current = spriteCache[spec.id]
            if (current == null) {
                spriteCache[spec.id] = decodeSpriteAtUniformScale(context.assets, spec, scale, cacheTilePx)
                continue
            }
            if (current.isPlaceholder) continue
            val bounds = current.bounds ?: continue
            val targetW = ceil(bounds.imageWidth * scale).toInt()
            val targetH = ceil(bounds.imageHeight * scale).toInt()
            val neededSample = IslandSpriteCalibrator.computeInSampleSize(
                srcW = bounds.imageWidth,
                srcH = bounds.imageHeight,
                reqW = targetW,
                reqH = targetH
            )
            // Only re-decode if we need sharper resolution (smaller inSampleSize)
            if (neededSample < current.sampleSize) {
                spriteCache[spec.id] = decodeSpriteWithSample(
                    assets = context.assets,
                    spec = spec,
                    origW = bounds.imageWidth,
                    origH = bounds.imageHeight,
                    sampleSize = neededSample,
                    cacheTilePx = cacheTilePx,
                    knownBounds = bounds
                )
            }
        }
        return spriteCache.toMap()
    }

    private fun decodeSpriteAtUniformScale(
        assets: AssetManager,
        spec: IslandItemSpec,
        scale: Float,
        cacheTilePx: Int
    ): LoadedSprite {
        val existing = spriteCache[spec.id]
        val origDims = existing?.bounds?.let { it.imageWidth to it.imageHeight }
            ?: readImageDimensions(assets, spec.assetPath)
            ?: return LoadedSprite(id = spec.id, bitmap = null, isPlaceholder = true)

        val (origW, origH) = origDims
        val targetW = ceil(origW * scale).toInt().coerceAtLeast(1)
        val targetH = ceil(origH * scale).toInt().coerceAtLeast(1)
        val sampleSize = IslandSpriteCalibrator.computeInSampleSize(
            srcW = origW,
            srcH = origH,
            reqW = targetW,
            reqH = targetH
        )
        if (existing != null && !existing.isPlaceholder && existing.sampleSize <= sampleSize) {
            return existing
        }
        return decodeSpriteWithSample(
            assets = assets,
            spec = spec,
            origW = origW,
            origH = origH,
            sampleSize = sampleSize,
            cacheTilePx = cacheTilePx,
            knownBounds = existing?.bounds
        )
    }

    private fun decodeSpriteForTarget(
        assets: AssetManager,
        spec: IslandItemSpec,
        reqW: Int,
        reqH: Int,
        cacheTilePx: Int
    ): LoadedSprite {
        val origDims = readImageDimensions(assets, spec.assetPath)
            ?: return LoadedSprite(id = spec.id, bitmap = null, isPlaceholder = true)
        val (origW, origH) = origDims
        val sampleSize = IslandSpriteCalibrator.computeInSampleSize(
            srcW = origW,
            srcH = origH,
            reqW = reqW,
            reqH = reqH
        )
        return decodeSpriteWithSample(
            assets = assets,
            spec = spec,
            origW = origW,
            origH = origH,
            sampleSize = sampleSize,
            cacheTilePx = cacheTilePx,
            knownBounds = null
        )
    }

    private fun readImageDimensions(assets: AssetManager, assetPath: String): Pair<Int, Int>? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
        }.getOrNull()
    }

    private fun decodeSpriteWithSample(
        assets: AssetManager,
        spec: IslandItemSpec,
        origW: Int,
        origH: Int,
        sampleSize: Int,
        cacheTilePx: Int,
        knownBounds: SpritePixelBounds?
    ): LoadedSprite {
        return runCatching {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize.coerceAtLeast(1)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBmp = assets.open(spec.assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return LoadedSprite(id = spec.id, bitmap = null, isPlaceholder = true)

            val bounds = if (knownBounds != null && sampleSize >= 1) {
                // Refine bounds when upgrading to a sharper bitmap
                measureBitmapBounds(rawBmp, origW, origH)
            } else {
                measureBitmapBounds(rawBmp, origW, origH)
            }

            LoadedSprite(
                id = spec.id,
                bitmap = rawBmp.asImageBitmap(),
                pixelWidth = rawBmp.width,
                pixelHeight = rawBmp.height,
                bounds = bounds,
                sampleSize = sampleSize.coerceAtLeast(1),
                decodedForTilePx = cacheTilePx,
                isPlaceholder = false
            )
        }.getOrElse {
            LoadedSprite(id = spec.id, bitmap = null, isPlaceholder = true)
        }
    }

    private fun measureBitmapBounds(bitmap: Bitmap, originalWidth: Int, originalHeight: Int): SpritePixelBounds {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return IslandSpriteCalibrator.measureOpaqueBounds(
            pixels = pixels,
            decodedWidth = w,
            decodedHeight = h,
            originalWidth = originalWidth,
            originalHeight = originalHeight
        )
    }

    // ---- Metadata parsers (JSON / TXT / CSV at any depth) ----

    private fun parseJsonMetadata(
        assets: AssetManager,
        path: String,
        out: MutableMap<String, ManifestEntry>
    ) {
        val text = runCatching {
            assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return

        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        runCatching {
            if (trimmed.startsWith("[")) {
                parseJsonArray(JSONArray(trimmed), out)
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val listKeys = listOf("items", "sprites", "assets", "tiles", "pieces", "catalog")
                var foundList = false
                for (k in listKeys) {
                    val arr = obj.optJSONArray(k)
                    if (arr != null) {
                        parseJsonArray(arr, out)
                        foundList = true
                    }
                }
                if (!foundList) {
                    val keys = obj.keys()
                    var order = out.size
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = obj.optJSONObject(key) ?: continue
                        val rawId = child.optString("id", key).substringAfterLast('/').substringBeforeLast('.').trim()
                        val normKey = normalizeKey(rawId)
                        if (normKey.isEmpty()) continue
                        mergeManifestEntry(out, extractJsonEntry(normKey, rawId, child, order++))
                    }
                }
            }
        }
    }

    private fun parseJsonArray(arr: JSONArray, out: MutableMap<String, ManifestEntry>) {
        val baseOrder = out.size
        for (i in 0 until arr.length()) {
            val elem = arr.opt(i)
            when (elem) {
                is JSONObject -> {
                    val raw = elem.optString("id")
                        .ifBlank { elem.optString("file") }
                        .ifBlank { elem.optString("name") }
                    val rawId = raw.substringAfterLast('/').substringBeforeLast('.').trim()
                    val normKey = normalizeKey(rawId)
                    if (normKey.isNotEmpty()) {
                        mergeManifestEntry(out, extractJsonEntry(normKey, rawId, elem, baseOrder + i))
                    }
                }
                is String -> {
                    val rawId = elem.substringAfterLast('/').substringBeforeLast('.').trim()
                    val normKey = normalizeKey(rawId)
                    if (normKey.isNotEmpty()) {
                        mergeManifestEntry(
                            out,
                            ManifestEntry(normalizedKey = normKey, rawId = rawId, orderIndex = baseOrder + i)
                        )
                    }
                }
            }
        }
    }

    private fun extractJsonEntry(
        normalizedKey: String,
        rawId: String,
        obj: JSONObject,
        orderIndex: Int
    ): ManifestEntry {
        val (fw, fh) = parseFootprintFromJson(obj)
        val costObj = obj.optJSONObject("cost")
        val coinCost = when {
            costObj != null && costObj.has("coins") -> costObj.optInt("coins")
            obj.has("coinCost") -> obj.optInt("coinCost")
            obj.has("coins") -> obj.optInt("coins")
            obj.has("cost") && obj.opt("cost") is Number -> obj.optInt("cost")
            else -> null
        }
        val energyCost = when {
            costObj != null && costObj.has("energy") -> costObj.optInt("energy")
            obj.has("energyCost") -> obj.optInt("energyCost")
            obj.has("energy") -> obj.optInt("energy")
            else -> null
        }
        val unlockLevel = when {
            obj.has("unlockLevel") -> obj.optInt("unlockLevel")
            obj.has("level") -> obj.optInt("level")
            else -> null
        }
        val explicitOrder = if (obj.has("order")) obj.optInt("order") else orderIndex
        val cat = parseCategory(obj.optString("category", ""))
        val displayName = obj.optString("displayName", "")
            .ifBlank { obj.optString("title", "") }
            .ifBlank { obj.optString("label", "") }
            .ifBlank { null }
        val surface = when (obj.optString("surface", "").lowercase()) {
            "sea", "water", "sea_only" -> PlacementSurface.SEA_ONLY
            "both", "any", "land_or_sea" -> PlacementSurface.LAND_OR_SEA
            "land", "land_only" -> PlacementSurface.LAND_ONLY
            else -> null
        }
        return ManifestEntry(
            normalizedKey = normalizedKey,
            rawId = rawId,
            displayName = displayName,
            category = cat,
            footprintW = fw,
            footprintH = fh,
            coinCost = coinCost,
            energyCost = energyCost,
            unlockLevel = unlockLevel,
            orderIndex = explicitOrder,
            surface = surface
        )
    }

    private fun parseFootprintFromJson(obj: JSONObject): Pair<Int?, Int?> {
        if (obj.has("footprintW") || obj.has("footprintH")) {
            val w = if (obj.has("footprintW")) obj.optInt("footprintW", 1) else 1
            val h = if (obj.has("footprintH")) obj.optInt("footprintH", w) else w
            return w to h
        }
        if (obj.has("width") || obj.has("height")) {
            val w = obj.optInt("width", 1)
            val h = obj.optInt("height", w)
            if (w in 1..4 && h in 1..4) return w to h
        }
        val fp = obj.opt("footprint") ?: return null to null
        return when (fp) {
            is Number -> fp.toInt().let { it to it }
            is JSONArray -> {
                val w = fp.optInt(0, 1)
                val h = if (fp.length() > 1) fp.optInt(1, w) else w
                w to h
            }
            is JSONObject -> {
                val w = fp.optInt("w", fp.optInt("width", 1))
                val h = fp.optInt("h", fp.optInt("height", w))
                w to h
            }
            is String -> parseFootprintString(fp)
            else -> null to null
        }
    }

    private fun parseFootprintString(raw: String): Pair<Int?, Int?> {
        val parts = raw.lowercase().split("x", ",", " ").mapNotNull { it.trim().toIntOrNull() }
        return when {
            parts.size >= 2 -> parts[0] to parts[1]
            parts.size == 1 -> parts[0] to parts[0]
            else -> null to null
        }
    }

    private fun parseTextMetadata(
        assets: AssetManager,
        path: String,
        folderCategory: IslandCategory?,
        out: MutableMap<String, ManifestEntry>
    ) {
        val fileName = path.substringAfterLast('/').lowercase()
        if (fileName.contains("license") || fileName.contains("readme") || fileName.contains("credit")) {
            return
        }
        val lines = runCatching {
            assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readLines() }
        }.getOrNull() ?: return

        var order = out.size
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
            val cols = line.split(',', ';', '|', '\t').map { it.trim() }
            if (cols.isEmpty()) continue
            val rawId = cols[0].substringAfterLast('/').substringBeforeLast('.').trim()
            if (rawId.contains(' ') && cols.size == 1) continue // skip prose lines
            val normKey = normalizeKey(rawId)
            if (normKey.isEmpty()) continue

            var cat = folderCategory
            var fw: Int? = null
            var fh: Int? = null
            var coins: Int? = null
            var energy: Int? = null
            var level: Int? = null

            for (col in cols.drop(1)) {
                val parsedCat = parseCategory(col)
                when {
                    parsedCat != null -> cat = parsedCat
                    col.lowercase().matches(Regex("\\d+x\\d+")) -> {
                        val (w, h) = parseFootprintString(col)
                        fw = w
                        fh = h
                    }
                    col.lowercase().endsWith("c") -> coins = col.dropLast(1).toIntOrNull()
                    col.lowercase().endsWith("e") -> energy = col.dropLast(1).toIntOrNull()
                    col.lowercase().startsWith("lv") -> level = col.drop(2).trim('.', ' ').toIntOrNull()
                    col.toIntOrNull() != null -> {
                        val n = col.toInt()
                        when {
                            coins == null -> coins = n
                            energy == null -> energy = n
                            level == null -> level = n
                        }
                    }
                }
            }
            mergeManifestEntry(
                out,
                ManifestEntry(
                    normalizedKey = normKey,
                    rawId = rawId,
                    category = cat,
                    footprintW = fw,
                    footprintH = fh,
                    coinCost = coins,
                    energyCost = energy,
                    unlockLevel = level,
                    orderIndex = order++
                )
            )
        }
    }

    private fun mergeManifestEntry(map: MutableMap<String, ManifestEntry>, incoming: ManifestEntry) {
        val prev = map[incoming.normalizedKey]
        map[incoming.normalizedKey] = if (prev == null) {
            incoming
        } else {
            prev.copy(
                displayName = incoming.displayName ?: prev.displayName,
                category = incoming.category ?: prev.category,
                footprintW = incoming.footprintW ?: prev.footprintW,
                footprintH = incoming.footprintH ?: prev.footprintH,
                coinCost = incoming.coinCost ?: prev.coinCost,
                energyCost = incoming.energyCost ?: prev.energyCost,
                unlockLevel = incoming.unlockLevel ?: prev.unlockLevel,
                orderIndex = min(prev.orderIndex, incoming.orderIndex),
                surface = incoming.surface ?: prev.surface
            )
        }
    }

    private fun parseCategory(raw: String): IslandCategory? = when (raw.trim().lowercase()) {
        "terrain", "ground", "tiles", "floor", "paths", "stairs", "walls" -> IslandCategory.TERRAIN
        "nature", "trees", "plants", "foliage", "rocks", "flora", "vegetation" -> IslandCategory.NATURE
        "props", "prop", "decor", "decorations", "furniture", "items", "details" -> IslandCategory.PROPS
        "water", "sea", "farm", "farms", "harbor", "harbour", "boats", "garden", "crops" -> IslandCategory.WATER
        "buildings", "building", "houses", "structures", "architecture" -> IslandCategory.BUILDINGS
        else -> null
    }

    private fun defaultUnlockLevel(category: IslandCategory, buildingTierIdx: Int): Int = when (category) {
        IslandCategory.TERRAIN -> 0
        IslandCategory.PROPS -> 0
        IslandCategory.NATURE -> 0
        IslandCategory.WATER -> 1
        IslandCategory.BUILDINGS -> buildingTierIdx.coerceIn(0, 6)
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9]"), "_")

    companion object {
        private const val TAG = "IslandAssetManager"
        const val ROOT_FOLDER = "island"
        private const val DEFAULT_REF_WIDTH_PX = 64f
        private const val MIN_DECODE_TILE_PX = 48
        private const val MAX_DECODE_TILE_PX = 256

        @Volatile
        private var INSTANCE: IslandAssetManager? = null

        fun getInstance(context: Context): IslandAssetManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: IslandAssetManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
