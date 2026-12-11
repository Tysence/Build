package com.example.domain

enum class IslandCategory(val folderName: String) {
    TERRAIN("terrain"),
    NATURE("nature"),
    PROPS("props"),
    WATER("water"),
    BUILDINGS("buildings")
}

enum class PlacementLayer {
    TERRAIN,
    OBJECT
}

enum class PlacementSurface {
    LAND_ONLY,
    SEA_ONLY,
    LAND_OR_SEA
}

data class ItemCost(
    val coins: Int,
    val energy: Int
)

data class IslandItemSpec(
    val id: String,
    val displayName: String,
    val category: IslandCategory,
    val assetPath: String,
    val footprintW: Int = 1,
    val footprintH: Int = 1,
    val coinCost: Int,
    val energyCost: Int,
    val unlockLevel: Int = 0,
    val surface: PlacementSurface = PlacementSurface.LAND_ONLY,
    val placeholderColorArgb: Long = 0xFF81C784L
) {
    val layer: PlacementLayer
        get() = if (category == IslandCategory.TERRAIN) PlacementLayer.TERRAIN else PlacementLayer.OBJECT
}

/**
 * Single authoritative cost data table and default Mykonos Island catalog.
 * When PNGs or metadata files (JSON/TXT) exist in assets/island/, IslandAssetRepository
 * resolves discovered files against this cost table and manifest overrides.
 */
object IslandCatalog {

    const val STARTER_SAND_ID = "sand_tile"

    /**
     * Single data table of category & building-tier costs:
     * - terrain: 5c / 2e
     * - props: 10c / 3e
     * - nature: 15c / 5e
     * - water and farm: 20c / 6e
     * - buildings: 60-250c / 20-60e
     */
    object CostTable {
        val TERRAIN = ItemCost(coins = 5, energy = 2)
        val PROPS = ItemCost(coins = 10, energy = 3)
        val NATURE = ItemCost(coins = 15, energy = 5)
        val WATER_AND_FARM = ItemCost(coins = 20, energy = 6)

        val BUILDING_TIERS: List<ItemCost> = listOf(
            ItemCost(coins = 60, energy = 20),
            ItemCost(coins = 90, energy = 28),
            ItemCost(coins = 120, energy = 35),
            ItemCost(coins = 150, energy = 42),
            ItemCost(coins = 190, energy = 50),
            ItemCost(coins = 250, energy = 60)
        )

        fun defaultFor(category: IslandCategory, itemId: String = "", buildingTierIndex: Int = 0): ItemCost {
            val lower = itemId.lowercase()
            if (lower.contains("farm") || lower.contains("crop") || lower.contains("vine") || lower.contains("garden")) {
                return WATER_AND_FARM
            }
            return when (category) {
                IslandCategory.TERRAIN -> TERRAIN
                IslandCategory.PROPS -> PROPS
                IslandCategory.NATURE -> NATURE
                IslandCategory.WATER -> WATER_AND_FARM
                IslandCategory.BUILDINGS -> {
                    val idx = buildingTierIndex.coerceIn(0, BUILDING_TIERS.lastIndex)
                    BUILDING_TIERS[idx]
                }
            }
        }
    }

    fun inferSurface(category: IslandCategory, itemId: String): PlacementSurface {
        if (category == IslandCategory.TERRAIN) return PlacementSurface.LAND_ONLY
        val lower = itemId.lowercase()
        return when {
            category == IslandCategory.WATER &&
                (lower.contains("boat") || lower.contains("sail") || lower.contains("buoy") || lower.contains("yacht")) ->
                PlacementSurface.SEA_ONLY
            category == IslandCategory.WATER &&
                (lower.contains("pier") || lower.contains("dock") || lower.contains("jetty") || lower.contains("bridge")) ->
                PlacementSurface.LAND_OR_SEA
            category == IslandCategory.WATER ->
                PlacementSurface.LAND_ONLY
            else -> PlacementSurface.LAND_ONLY
        }
    }

    fun placeholderColorFor(category: IslandCategory, itemId: String): Long {
        val lower = itemId.lowercase()
        return when {
            lower.contains("sand") || lower.contains("beach") -> 0xFFE6CE9AL
            lower.contains("grass") || lower.contains("meadow") -> 0xFF66BB6AL
            lower.contains("stone") || lower.contains("cobble") || lower.contains("path") -> 0xFFB0BEC5L
            lower.contains("terracotta") || lower.contains("clay") -> 0xFFD98A6CL
            lower.contains("blossom") || lower.contains("bougainvillea") -> 0xFFF48FB1L
            lower.contains("olive") || lower.contains("cypress") || lower.contains("pine") -> 0xFF43A047L
            lower.contains("palm") -> 0xFF7CB342L
            lower.contains("farm") || lower.contains("wheat") -> 0xFFD4B45CL
            category == IslandCategory.WATER -> 0xFF38BDF8L
            category == IslandCategory.BUILDINGS -> 0xFFECEFF1L
            category == IslandCategory.PROPS -> 0xFFFFB74DL
            category == IslandCategory.NATURE -> 0xFF4CAF50L
            else -> 0xFFC5B388L
        }
    }

    fun prettifyId(id: String): String =
        id.replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { it.uppercaseChar() }
            }

    /**
     * Built-in Mykonos Island Voxels fallback catalog used when assets/island/ has no manifest
     * or missing files (missing PNGs cleanly render labeled isometric placeholders).
     */
    val defaultItems: List<IslandItemSpec> = listOf(
        // TERRAIN (5c / 2e)
        IslandItemSpec(
            id = STARTER_SAND_ID,
            displayName = "Warm Sand",
            category = IslandCategory.TERRAIN,
            assetPath = "island/terrain/sand_tile.png",
            coinCost = CostTable.TERRAIN.coins,
            energyCost = CostTable.TERRAIN.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFFE6CE9AL
        ),
        IslandItemSpec(
            id = "grass_tile",
            displayName = "Aegean Grass",
            category = IslandCategory.TERRAIN,
            assetPath = "island/terrain/grass_tile.png",
            coinCost = CostTable.TERRAIN.coins,
            energyCost = CostTable.TERRAIN.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFF6BBF6AL
        ),
        IslandItemSpec(
            id = "cobble_path",
            displayName = "Whitewash Stone",
            category = IslandCategory.TERRAIN,
            assetPath = "island/terrain/cobble_path.png",
            coinCost = CostTable.TERRAIN.coins,
            energyCost = CostTable.TERRAIN.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFFDDE3E7L
        ),
        IslandItemSpec(
            id = "terracotta_plaza",
            displayName = "Terracotta Tile",
            category = IslandCategory.TERRAIN,
            assetPath = "island/terrain/terracotta_plaza.png",
            coinCost = CostTable.TERRAIN.coins,
            energyCost = CostTable.TERRAIN.energy,
            unlockLevel = 1,
            placeholderColorArgb = 0xFFD88868L
        ),
        IslandItemSpec(
            id = "cliff_rock",
            displayName = "Limestone Rock",
            category = IslandCategory.TERRAIN,
            assetPath = "island/terrain/cliff_rock.png",
            coinCost = CostTable.TERRAIN.coins,
            energyCost = CostTable.TERRAIN.energy,
            unlockLevel = 1,
            placeholderColorArgb = 0xFFA5B0B8L
        ),

        // NATURE (15c / 5e)
        IslandItemSpec(
            id = "olive_tree",
            displayName = "Olive Tree",
            category = IslandCategory.NATURE,
            assetPath = "island/nature/olive_tree.png",
            coinCost = CostTable.NATURE.coins,
            energyCost = CostTable.NATURE.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFF6B9E58L
        ),
        IslandItemSpec(
            id = "cypress_tree",
            displayName = "Cypress",
            category = IslandCategory.NATURE,
            assetPath = "island/nature/cypress_tree.png",
            coinCost = CostTable.NATURE.coins,
            energyCost = CostTable.NATURE.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFF3E7C4EL
        ),
        IslandItemSpec(
            id = "palm_tree",
            displayName = "Coastal Palm",
            category = IslandCategory.NATURE,
            assetPath = "island/nature/palm_tree.png",
            coinCost = CostTable.NATURE.coins,
            energyCost = CostTable.NATURE.energy,
            unlockLevel = 1,
            placeholderColorArgb = 0xFF7CB342L
        ),
        IslandItemSpec(
            id = "bougainvillea",
            displayName = "Bougainvillea",
            category = IslandCategory.NATURE,
            assetPath = "island/nature/bougainvillea.png",
            coinCost = CostTable.NATURE.coins,
            energyCost = CostTable.NATURE.energy,
            unlockLevel = 1,
            placeholderColorArgb = 0xFFEC407AL
        ),
        IslandItemSpec(
            id = "coastal_rocks",
            displayName = "Shore Boulders",
            category = IslandCategory.NATURE,
            assetPath = "island/nature/coastal_rocks.png",
            coinCost = CostTable.NATURE.coins,
            energyCost = CostTable.NATURE.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFF90A4AEL
        ),

        // PROPS (10c / 3e)
        IslandItemSpec(
            id = "lantern_post",
            displayName = "Harbor Lantern",
            category = IslandCategory.PROPS,
            assetPath = "island/props/lantern_post.png",
            coinCost = CostTable.PROPS.coins,
            energyCost = CostTable.PROPS.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFFFFCA28L
        ),
        IslandItemSpec(
            id = "amphora_pots",
            displayName = "Clay Amphorae",
            category = IslandCategory.PROPS,
            assetPath = "island/props/amphora_pots.png",
            coinCost = CostTable.PROPS.coins,
            energyCost = CostTable.PROPS.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFFD9825CL
        ),
        IslandItemSpec(
            id = "cafe_table",
            displayName = "Terrace Table",
            category = IslandCategory.PROPS,
            assetPath = "island/props/cafe_table.png",
            coinCost = CostTable.PROPS.coins,
            energyCost = CostTable.PROPS.energy,
            unlockLevel = 1,
            placeholderColorArgb = 0xFF42A5F5L
        ),
        IslandItemSpec(
            id = "stone_wall",
            displayName = "White Stone Wall",
            category = IslandCategory.PROPS,
            assetPath = "island/props/stone_wall.png",
            coinCost = CostTable.PROPS.coins,
            energyCost = CostTable.PROPS.energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFFECEFF1L
        ),
        IslandItemSpec(
            id = "market_awning",
            displayName = "Market Stall",
            category = IslandCategory.PROPS,
            assetPath = "island/props/market_awning.png",
            coinCost = CostTable.PROPS.coins,
            energyCost = CostTable.PROPS.energy,
            unlockLevel = 2,
            placeholderColorArgb = 0xFF29B6F6L
        ),

        // WATER & FARM (20c / 6e)
        IslandItemSpec(
            id = "wooden_pier",
            displayName = "Harbor Pier",
            category = IslandCategory.WATER,
            assetPath = "island/water/wooden_pier.png",
            coinCost = CostTable.WATER_AND_FARM.coins,
            energyCost = CostTable.WATER_AND_FARM.energy,
            unlockLevel = 0,
            surface = PlacementSurface.LAND_OR_SEA,
            placeholderColorArgb = 0xFFBC8F64L
        ),
        IslandItemSpec(
            id = "fishing_boat",
            displayName = "Aegean Skiff",
            category = IslandCategory.WATER,
            assetPath = "island/water/fishing_boat.png",
            coinCost = CostTable.WATER_AND_FARM.coins,
            energyCost = CostTable.WATER_AND_FARM.energy,
            unlockLevel = 1,
            surface = PlacementSurface.SEA_ONLY,
            placeholderColorArgb = 0xFF38BDF8L
        ),
        IslandItemSpec(
            id = "vineyard_farm",
            displayName = "Terrace Farm",
            category = IslandCategory.WATER,
            assetPath = "island/water/vineyard_farm.png",
            coinCost = CostTable.WATER_AND_FARM.coins,
            energyCost = CostTable.WATER_AND_FARM.energy,
            unlockLevel = 1,
            surface = PlacementSurface.LAND_ONLY,
            placeholderColorArgb = 0xFF9CCC65L
        ),
        IslandItemSpec(
            id = "courtyard_pool",
            displayName = "Plunge Pool",
            category = IslandCategory.WATER,
            assetPath = "island/water/courtyard_pool.png",
            coinCost = CostTable.WATER_AND_FARM.coins,
            energyCost = CostTable.WATER_AND_FARM.energy,
            unlockLevel = 2,
            surface = PlacementSurface.LAND_ONLY,
            placeholderColorArgb = 0xFF26C6DAL
        ),

        // BUILDINGS (60-250c / 20-60e)
        IslandItemSpec(
            id = "mykonos_cottage",
            displayName = "White Cottage",
            category = IslandCategory.BUILDINGS,
            assetPath = "island/buildings/mykonos_cottage.png",
            footprintW = 1,
            footprintH = 1,
            coinCost = CostTable.BUILDING_TIERS[0].coins,
            energyCost = CostTable.BUILDING_TIERS[0].energy,
            unlockLevel = 0,
            placeholderColorArgb = 0xFFF5F7FAL
        ),
        IslandItemSpec(
            id = "blue_dome_chapel",
            displayName = "Blue-Dome Chapel",
            category = IslandCategory.BUILDINGS,
            assetPath = "island/buildings/blue_dome_chapel.png",
            footprintW = 2,
            footprintH = 2,
            coinCost = CostTable.BUILDING_TIERS[1].coins,
            energyCost = CostTable.BUILDING_TIERS[1].energy,
            unlockLevel = 1,
            placeholderColorArgb = 0xFF2979FFL
        ),
        IslandItemSpec(
            id = "seaside_taverna",
            displayName = "Seaside Taverna",
            category = IslandCategory.BUILDINGS,
            assetPath = "island/buildings/seaside_taverna.png",
            footprintW = 2,
            footprintH = 1,
            coinCost = CostTable.BUILDING_TIERS[2].coins,
            energyCost = CostTable.BUILDING_TIERS[2].energy,
            unlockLevel = 2,
            placeholderColorArgb = 0xFF90CAF9L
        ),
        IslandItemSpec(
            id = "mykonos_windmill",
            displayName = "Mykonos Windmill",
            category = IslandCategory.BUILDINGS,
            assetPath = "island/buildings/mykonos_windmill.png",
            footprintW = 2,
            footprintH = 2,
            coinCost = CostTable.BUILDING_TIERS[3].coins,
            energyCost = CostTable.BUILDING_TIERS[3].energy,
            unlockLevel = 3,
            placeholderColorArgb = 0xFFEDE7D9L
        ),
        IslandItemSpec(
            id = "harbor_lighthouse",
            displayName = "Cape Lighthouse",
            category = IslandCategory.BUILDINGS,
            assetPath = "island/buildings/harbor_lighthouse.png",
            footprintW = 2,
            footprintH = 2,
            coinCost = CostTable.BUILDING_TIERS[4].coins,
            energyCost = CostTable.BUILDING_TIERS[4].energy,
            unlockLevel = 4,
            placeholderColorArgb = 0xFFEF5350L
        ),
        IslandItemSpec(
            id = "cliffside_villa",
            displayName = "Aegean Villa",
            category = IslandCategory.BUILDINGS,
            assetPath = "island/buildings/cliffside_villa.png",
            footprintW = 3,
            footprintH = 2,
            coinCost = CostTable.BUILDING_TIERS[5].coins,
            energyCost = CostTable.BUILDING_TIERS[5].energy,
            unlockLevel = 5,
            placeholderColorArgb = 0xFF80DEEAL
        )
    )
}
