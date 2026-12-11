package com.example.ui.island.voxel

import com.example.domain.IslandCategory

data class VoxelPaletteEntry(
    val rgb: Int,
    val isEmissive: Boolean = false,
    val variation: Float = 0.045f
)

/**
 * Procedural voxel prefab defined as layered text grids (y = 0 bottom layer upward).
 * Each string row runs along +X, rows run along +Z, and '.' or ' ' denotes empty air.
 */
data class VoxelPrefab(
    val id: String,
    val layers: List<List<String>>,
    val palette: Map<Char, VoxelPaletteEntry>,
    val subVoxelSize: Float = 0.20f,
    val yOffset: Float = 0f
) {
    val gridDepthZ: Int get() = layers.maxOfOrNull { it.size } ?: 1
    val gridWidthX: Int get() = layers.maxOfOrNull { layer -> layer.maxOfOrNull { it.length } ?: 1 } ?: 1
    val heightInWorldUnits: Float get() = layers.size * subVoxelSize + yOffset.coerceAtLeast(0f)
}

/**
 * Procedural library of Aegean / cozy island voxel prefabs expressed purely as layered text grids.
 * Covers pine/cypress trees, round/olive trees, palms, white cube houses with blue domes,
 * windmills, lighthouses, piers & boats, fences/walls, flowers, and props — zero art files needed.
 */
object VoxelPrefabs {

    private val COMMON_PALETTE: Map<Char, VoxelPaletteEntry> = mapOf(
        'W' to VoxelPaletteEntry(0xFFF6F5F0.toInt(), variation = 0.03f), // Whitewash plaster
        'w' to VoxelPaletteEntry(0xFFE6E3D8.toInt(), variation = 0.03f), // Warm shaded stucco
        'B' to VoxelPaletteEntry(0xFF1E78E8.toInt(), variation = 0.05f), // Aegean cobalt blue dome
        'b' to VoxelPaletteEntry(0xFF3E95F6.toInt(), variation = 0.05f), // Lighter dome / awning blue
        'D' to VoxelPaletteEntry(0xFF2B60A8.toInt(), variation = 0.04f), // Blue wooden door/trim
        'G' to VoxelPaletteEntry(0xFFFFD873.toInt(), isEmissive = true, variation = 0.02f), // Glowing window/lantern
        'R' to VoxelPaletteEntry(0xFFD94A4A.toInt(), variation = 0.05f), // Red lighthouse/terracotta accent
        'T' to VoxelPaletteEntry(0xFFC97852.toInt(), variation = 0.05f), // Terracotta clay/roof
        'K' to VoxelPaletteEntry(0xFF7B5434.toInt(), variation = 0.06f), // Bark / wood trunk
        'k' to VoxelPaletteEntry(0xFFA87B50.toInt(), variation = 0.06f), // Light pier/boat timber
        'L' to VoxelPaletteEntry(0xFF4F9C4C.toInt(), variation = 0.07f), // Round tree foliage
        'l' to VoxelPaletteEntry(0xFF6BBF59.toInt(), variation = 0.07f), // Bright leaf highlight
        'P' to VoxelPaletteEntry(0xFF2E6E46.toInt(), variation = 0.06f), // Pine / cypress deep green
        'p' to VoxelPaletteEntry(0xFF3F8A56.toInt(), variation = 0.06f), // Pine mid green
        'F' to VoxelPaletteEntry(0xFFEC4B84.toInt(), variation = 0.08f), // Magenta bougainvillea / flowers
        'Y' to VoxelPaletteEntry(0xFFF7C948.toInt(), variation = 0.07f), // Yellow blossom / sail accent
        'S' to VoxelPaletteEntry(0xFF96A3AC.toInt(), variation = 0.06f), // Stone / rock
        's' to VoxelPaletteEntry(0xFFB8C4CC.toInt(), variation = 0.05f), // Light limestone
        'C' to VoxelPaletteEntry(0xFF35C2D8.toInt(), variation = 0.04f), // Pool water cyan
        'A' to VoxelPaletteEntry(0xFFF2ECE0.toInt(), variation = 0.02f)  // Canvas sail / cream awning
    )

    val PINE_TREE = VoxelPrefab(
        id = "cypress_tree",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", "..P..", ".PPP.", "..P..", "....."),
            listOf(".....", ".PPP.", ".PPP.", ".PPP.", "....."),
            listOf(".....", "..p..", ".pPp.", "..p..", "....."),
            listOf(".....", "..P..", ".PpP.", "..P..", "....."),
            listOf(".....", ".....", "..p..", ".....", "....."),
            listOf(".....", ".....", "..p..", ".....", ".....")
        )
    )

    val ROUND_TREE = VoxelPrefab(
        id = "olive_tree",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", ".LLL.", ".LLL.", ".LLL.", "....."),
            listOf(".LLL.", "LLlLL", "LlLlL", "LLlLL", ".LLL."),
            listOf(".....", ".LlL.", ".lLl.", ".LlL.", "....."),
            listOf(".....", ".....", "..l..", ".....", ".....")
        )
    )

    val PALM_TREE = VoxelPrefab(
        id = "palm_tree",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", ".....", "..k..", ".....", "....."),
            listOf(".....", ".....", "..k..", ".....", "....."),
            listOf("..L..", ".....", "L.K.L", ".....", "..L.."),
            listOf(".....", ".l.l.", "..l..", ".l.l.", ".....")
        )
    )

    val FLOWERS = VoxelPrefab(
        id = "bougainvillea",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".L.L.", "..L..", ".L.L.", "....."),
            listOf(".....", ".F.Y.", ".LFL.", ".Y.F.", "....."),
            listOf(".....", ".....", "..F..", ".....", ".....")
        )
    )

    val GRASS_TUFT = VoxelPrefab(
        id = "grass_tuft",
        subVoxelSize = 0.14f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("...", ".L.", "L.l"),
            listOf(".l.", "l.L", ".l."),
            listOf("...", ".l.", "...")
        )
    )

    val BOULDERS = VoxelPrefab(
        id = "coastal_rocks",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".SS..", ".SSs.", "..ss.", "....."),
            listOf(".....", ".Ss..", "..s..", ".....", ".....")
        )
    )

    val FENCE_WALL = VoxelPrefab(
        id = "stone_wall",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".....", "WWWWW", ".....", "....."),
            listOf(".....", ".....", "W.W.W", ".....", ".....")
        )
    )

    val LANTERN_POST = VoxelPrefab(
        id = "lantern_post",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".....", "..S..", ".....", "....."),
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", ".....", "..K..", ".....", "....."),
            listOf(".....", ".....", "..G..", ".....", "....."),
            listOf(".....", ".....", "..D..", ".....", ".....")
        )
    )

    val AMPHORA_POTS = VoxelPrefab(
        id = "amphora_pots",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".T...", "...T.", "..T..", "....."),
            listOf(".....", ".T...", "...T.", ".....", ".....")
        )
    )

    val CAFE_TABLE = VoxelPrefab(
        id = "cafe_table",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", "..k..", ".k.k.", "..k..", "....."),
            listOf(".....", ".bbb.", ".bWb.", ".bbb.", ".....")
        )
    )

    val MARKET_STALL = VoxelPrefab(
        id = "market_awning",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", "k...k", "kTTTk", "k...k", "....."),
            listOf(".....", "k...k", ".....", "k...k", "....."),
            listOf(".....", "bWbWb", "bWbWb", "bWbWb", ".....")
        )
    )

    val PIER = VoxelPrefab(
        id = "wooden_pier",
        subVoxelSize = 0.20f,
        yOffset = 0.08f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("K...K", ".....", ".....", ".....", "K...K"),
            listOf("kkkkk", "kkkkk", "kkkkk", "kkkkk", "kkkkk"),
            listOf("K...K", ".....", ".....", ".....", "K...K")
        )
    )

    val BOAT = VoxelPrefab(
        id = "fishing_boat",
        subVoxelSize = 0.20f,
        yOffset = 0.04f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".....", ".kkk.", "kWWbk", ".kkk.", "....."),
            listOf(".....", "..b..", ".kKk.", "..b..", "....."),
            listOf(".....", ".....", "..KA.", ".....", "....."),
            listOf(".....", ".....", "..KAA", ".....", "....."),
            listOf(".....", ".....", "..KA.", ".....", ".....")
        )
    )

    val FARM = VoxelPrefab(
        id = "vineyard_farm",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("KKKKK", "LLLLL", "KKKKK", "LLLLL", "KKKKK"),
            listOf(".....", "L.F.L", ".....", "L.Y.L", ".....")
        )
    )

    val PLUNGE_POOL = VoxelPrefab(
        id = "courtyard_pool",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("WWWWW", "WCCCW", "WCCCW", "WCCCW", "WWWWW")
        )
    )

    val WHITE_COTTAGE = VoxelPrefab(
        id = "mykonos_cottage",
        subVoxelSize = 0.20f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("WWWWW", "W...W", "W...W", "W...W", "WWDWW"),
            listOf("WWGWW", "G...G", "W...W", "G...G", "WWGWW"),
            listOf("WWWWW", "W...W", "W...W", "W...W", "WWWWW"),
            listOf("wwwww", "wBBBw", "wBBBw", "wBBBw", "wwwww"),
            listOf(".....", "..B..", ".BBB.", "..B..", ".....")
        )
    )

    val BLUE_DOME_CHAPEL = VoxelPrefab(
        id = "blue_dome_chapel",
        subVoxelSize = 0.25f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf(".WWWWWW.", "WW....WW", "W......W", "W......W", "W......W", "W......W", "WW....WW", ".WWDDWW."),
            listOf(".WWGGWW.", "W......W", "G......G", "W......W", "W......W", "G......G", "W......W", ".WWDDWW."),
            listOf(".WWWWWW.", "WW....WW", "W......W", "W......W", "W......W", "W......W", "WW....WW", ".WWWWWW."),
            listOf(".wwwwww.", "wWWWWWWw", "wWBBBBWw", "wWBBBBWw", "wWBBBBWw", "wWBBBBWw", "wWWWWWWw", ".wwwwww."),
            listOf("........", "..BBBB..", ".BBBBBB.", ".BBbbBB.", ".BBbbBB.", ".BBBBBB.", "..BBBB..", "........"),
            listOf("........", "........", "..bbbb..", ".bbbbbb.", ".bbbbbb.", "..bbbb..", "........", "........"),
            listOf("........", "........", "........", "...YY...", "...YY...", "........", "........", "........")
        )
    )

    val SEASIDE_TAVERNA = VoxelPrefab(
        id = "seaside_taverna",
        subVoxelSize = 0.25f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("WWWWWWWW", "W......W", "W......W", "WWDDWWGW"),
            listOf("WWGWWGWW", "G......G", "W......W", "WWDDWWGW"),
            listOf("WWWWWWWW", "WWWWWWWW", "WWWWWWWW", "bWbWbWbW"),
            listOf("wwwwwwww", "wBBBBBBw", "wwwwwwww", "........")
        )
    )

    val WINDMILL = VoxelPrefab(
        id = "mykonos_windmill",
        subVoxelSize = 0.25f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("..WWWW..", ".WW..WW.", "WW....WW", "W......W", "W......W", "WW....WW", ".WWDDWW.", "..WWWW.."),
            listOf("..WWWW..", ".W....W.", "W......W", "G......G", "W......W", "W......W", ".W.DD.W.", "..WWWW.."),
            listOf("..WWWW..", ".W....W.", "W......W", "W......W", "W......W", "W......W", ".W....W.", "..WWWW.."),
            listOf("..WWWW..", ".W....W.", "W......W", "W..AA..W", "W......W", "W......W", ".W.GG.W.", "..WWWW.."),
            listOf("...WW...", "..WWWW..", ".W....W.", ".W.KK.W.", ".W....W.", "..WWWW..", "...WW...", "........"),
            listOf("........", "..TTTT..", ".TTTTTT.", ".TTTTTT.", ".TTTTTT.", "..TTTT..", "........", "........"),
            listOf("........", "........", "...TT...", "..TTTT..", "..TTTT..", "...TT...", "........", "........"),
            // Sails protruding on front face
            listOf("........", "........", "........", "AA.KK.AA", "........", "........", "........", "........")
        )
    )

    val LIGHTHOUSE = VoxelPrefab(
        id = "harbor_lighthouse",
        subVoxelSize = 0.25f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("..SSSS..", ".SSSSSS.", "SSWWWWSS", "SSW..WSS", "SSW..WSS", "SSWWWWSS", ".SSDDSS.", "..SSSS.."),
            listOf("..WWWW..", ".WW..WW.", "WW....WW", "W......W", "W......W", "WW....WW", ".WWDDWW.", "..WWWW.."),
            listOf("..RRRR..", ".RR..RR.", "RR....RR", "R......R", "R......R", "RR....RR", ".RR..RR.", "..RRRR.."),
            listOf("..WWWW..", ".W....W.", "W......W", "G......G", "W......W", "W......W", ".W....W.", "..WWWW.."),
            listOf("...RR...", "..R..R..", ".R....R.", ".R....R.", "..R..R..", "...RR...", "........", "........"),
            listOf("...WW...", "..W..W..", ".W....W.", ".W....W.", "..W..W..", "...WW...", "........", "........"),
            listOf("..SSSS..", ".SGGGGS.", ".SGGGGS.", ".SGGGGS.", ".SGGGGS.", "..SSSS..", "........", "........"),
            listOf("...RR...", "..RRRR..", "..RRRR..", "..RRRR..", "...RR...", "........", "........", "........")
        )
    )

    val CLIFFSIDE_VILLA = VoxelPrefab(
        id = "cliffside_villa",
        subVoxelSize = 0.25f,
        palette = COMMON_PALETTE,
        layers = listOf(
            listOf("WWWWWWWWWWWW", "W..........W", "W..........W", "W....CC....W", "W....CC....W", "W..........W", "W..........W", "WWDDWWWWDDWW"),
            listOf("WWGWWGGWWGWW", "G..........G", "W..........W", "W..........W", "W..........W", "W..........W", "G..........G", "WWDDWGGWDDWW"),
            listOf("WWWWWWWWWWWW", "WWWWWWWWWWWW", "WWWW....WWWW", "WWWW....WWWW", "WWWW....WWWW", "WWWW....WWWW", "WWWWWWWWWWWW", "WWWWWWWWWWWW"),
            listOf("wwwww..wwwww", "wBBBw..wBBBw", "wBBBw..wBBBw", "wwwww..wwwww", "............", "............", "bWbWb..bWbWb", "............")
        )
    )

    fun resolveForItem(itemId: String, category: IslandCategory): VoxelPrefab {
        val id = itemId.lowercase()
        return when {
            id.contains("cypress") || id.contains("pine") -> PINE_TREE
            id.contains("olive") || id.contains("tree") && !id.contains("palm") -> ROUND_TREE
            id.contains("palm") -> PALM_TREE
            id.contains("bougainvillea") || id.contains("flower") || id.contains("blossom") -> FLOWERS
            id.contains("rock") || id.contains("boulder") -> BOULDERS
            id.contains("wall") || id.contains("fence") -> FENCE_WALL
            id.contains("lantern") || id.contains("lamp") -> LANTERN_POST
            id.contains("amphora") || id.contains("pot") -> AMPHORA_POTS
            id.contains("table") || id.contains("cafe") -> CAFE_TABLE
            id.contains("market") || id.contains("awning") || id.contains("stall") -> MARKET_STALL
            id.contains("pier") || id.contains("dock") || id.contains("jetty") -> PIER
            id.contains("boat") || id.contains("skiff") || id.contains("yacht") -> BOAT
            id.contains("farm") || id.contains("vineyard") || id.contains("garden") -> FARM
            id.contains("pool") || id.contains("fountain") -> PLUNGE_POOL
            id.contains("windmill") -> WINDMILL
            id.contains("lighthouse") -> LIGHTHOUSE
            id.contains("chapel") || id.contains("dome") -> BLUE_DOME_CHAPEL
            id.contains("taverna") -> SEASIDE_TAVERNA
            id.contains("villa") -> CLIFFSIDE_VILLA
            id.contains("cottage") || id.contains("house") -> WHITE_COTTAGE
            category == IslandCategory.NATURE -> ROUND_TREE
            category == IslandCategory.WATER -> PIER
            category == IslandCategory.PROPS -> FENCE_WALL
            else -> WHITE_COTTAGE
        }
    }
}
