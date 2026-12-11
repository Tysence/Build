package com.example

import com.example.data.local.DailyUsageEntity
import com.example.data.local.PlacedPieceEntity
import com.example.domain.IslandCatalog
import com.example.domain.IslandCategory
import com.example.domain.IslandEconomy
import com.example.domain.IslandMapEngine
import com.example.domain.IsleDate
import com.example.domain.PlacementLayer
import com.example.domain.StreakCalculator
import com.example.domain.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun dailyEnergyStartsAt100AndReaches0AtGoal() {
        assertEquals(100, IslandEconomy.calculateDailyEnergy(usedMinutes = 0, goalMinutes = 180))
        assertEquals(50, IslandEconomy.calculateDailyEnergy(usedMinutes = 90, goalMinutes = 180))
        assertEquals(0, IslandEconomy.calculateDailyEnergy(usedMinutes = 180, goalMinutes = 180))
        assertEquals(0, IslandEconomy.calculateDailyEnergy(usedMinutes = 240, goalMinutes = 180))
    }

    @Test
    fun coinsRewardBasePlusStreakBonusAndWeatherReactsCalmly() {
        assertEquals(10, IslandEconomy.calculateCoinsForUnderGoal(streakAfterDay = 1))
        assertEquals(18, IslandEconomy.calculateCoinsForUnderGoal(streakAfterDay = 5))
        assertEquals(30, IslandEconomy.calculateCoinsForUnderGoal(streakAfterDay = 20)) // capped bonus
        assertEquals(WeatherState.SUNNY, IslandEconomy.resolveWeather(45, 180, isVacation = false))
        assertEquals(WeatherState.BREEZY, IslandEconomy.resolveWeather(120, 180, isVacation = false))
        assertEquals(WeatherState.MISTY, IslandEconomy.resolveWeather(170, 180, isVacation = false))
        assertEquals(WeatherState.CLOUDY, IslandEconomy.resolveWeather(210, 180, isVacation = false))
        assertEquals(WeatherState.VACATION, IslandEconomy.resolveWeather(250, 180, isVacation = true))
    }

    @Test
    fun vacationModePreservesStreakWithoutBreaking() {
        val today = IsleDate(2026, 11, 23)
        val records = listOf(
            DailyUsageEntity(today.minusDays(3).toIso(), 80, 180, 56, 10, true, false, true),
            DailyUsageEntity(today.minusDays(2).toIso(), 190, 180, 0, 0, false, true, true),
            DailyUsageEntity(today.minusDays(1).toIso(), 70, 180, 61, 12, true, false, true),
            DailyUsageEntity(today.toIso(), 60, 180, 67, 0, true, false, false) // unfinished today excluded
        )
        val summary = StreakCalculator.calculate(records, today = today, vacationActiveToday = false)
        assertEquals(2, summary.currentStreak)
        assertEquals(2, summary.bestStreak)
    }

    @Test
    fun streakAndStatsUpdateOnlyAfterDayCompletes() {
        val day1 = IsleDate(2026, 11, 28)
        val day2 = IsleDate(2026, 11, 29)

        // On Day 1 while still in progress (isFinalized = false), streak & completions remain 0
        val day1InProgress = listOf(
            DailyUsageEntity(day1.toIso(), 40, 180, 78, 0, isUnderGoal = true, isVacation = false, isFinalized = false)
        )
        val day1Streak = StreakCalculator.calculate(day1InProgress, today = day1, vacationActiveToday = false)
        assertEquals(0, day1Streak.currentStreak)
        assertEquals(0, day1Streak.bestStreak)
        assertEquals(0, day1Streak.totalCalmDays)
        assertEquals(0, StreakCalculator.consistencyPercent(day1InProgress, endDate = day1, today = day1, windowDays = 7))
        assertEquals(0, StreakCalculator.daysUnderGoalInRange(day1InProgress, day1, day1, today = day1))

        val day1Overview = com.example.domain.ExpressStatsCalculator.computeOverviewMetrics(
            records = day1InProgress,
            selectedYear = 2026,
            today = day1,
            weekStartsMonday = true,
            last12MonthsMode = false,
            vacationActiveToday = false
        )
        assertEquals(0, day1Overview.currentStreak)
        assertEquals(0, day1Overview.completions)
        assertEquals(0, day1Overview.perfectDays)
        assertEquals(0, day1Overview.activeDays)

        // On Day 2 after Day 1 is finalized under limit, Day 1 now appears in streak & stats (Day 2 in-progress excluded)
        val day2Records = listOf(
            DailyUsageEntity(day1.toIso(), 40, 180, 78, 10, isUnderGoal = true, isVacation = false, isFinalized = true),
            DailyUsageEntity(day2.toIso(), 20, 180, 89, 0, isUnderGoal = true, isVacation = false, isFinalized = false)
        )
        val day2Streak = StreakCalculator.calculate(day2Records, today = day2, vacationActiveToday = false)
        assertEquals(1, day2Streak.currentStreak)
        assertEquals(1, day2Streak.bestStreak)
        assertEquals(1, day2Streak.totalCalmDays)
        assertEquals(100, StreakCalculator.consistencyPercent(day2Records, endDate = day2, today = day2, windowDays = 7))
        assertEquals(1, StreakCalculator.daysUnderGoalInRange(day2Records, day1, day2, today = day2))

        val day2Overview = com.example.domain.ExpressStatsCalculator.computeOverviewMetrics(
            records = day2Records,
            selectedYear = 2026,
            today = day2,
            weekStartsMonday = true,
            last12MonthsMode = false,
            vacationActiveToday = false
        )
        assertEquals(1, day2Overview.currentStreak)
        assertEquals(1, day2Overview.completions)
        assertEquals(1, day2Overview.perfectDays)
        assertEquals(1, day2Overview.activeDays)
        assertEquals(100, day2Overview.completionRate)
    }

    @Test
    fun starterSandPatchAndExpansionRingsFillFull16x16Grid() {
        val starter = IslandMapEngine.createStarterSandPatch()
        assertEquals(16, starter.size)
        assertTrue(starter.all { it.isStarter && it.coinCostPaid == 0 && it.gx in 6..9 && it.gy in 6..9 })

        val allTerrain = starter.toMutableList()
        for (ring in 1..IslandEconomy.MAX_EXPANSION_RING) {
            allTerrain += IslandMapEngine.createRingSandTiles(ring)
        }
        val index = IslandMapEngine.OccupancyIndex(allTerrain)
        assertEquals(256, index.builtTileCount)
        assertEquals(0, index.piecesBuiltCount)
    }

    @Test
    fun placementRulesValidateFootprintsSurfacesLocksAndLayers() {
        val grass = IslandCatalog.defaultItems.first { it.id == "grass_tile" }
        val sand = IslandCatalog.defaultItems.first { it.id == IslandCatalog.STARTER_SAND_ID }
        val olive = IslandCatalog.defaultItems.first { it.id == "olive_tree" }
        val boat = IslandCatalog.defaultItems.first { it.id == "fishing_boat" }
        val pier = IslandCatalog.defaultItems.first { it.id == "wooden_pier" }
        val taverna = IslandCatalog.defaultItems.first { it.id == "seaside_taverna" } // 2x1, unlockLevel = 2

        val starter = IslandMapEngine.createStarterSandPatch()
        val baseIndex = IslandMapEngine.OccupancyIndex(starter)

        // Starter sand already sits at (6,6); same terrain is blocked, different terrain is valid
        assertEquals(
            IslandMapEngine.PlacementValidation.SAME_TERRAIN,
            IslandMapEngine.validatePlacement(baseIndex, sand, 6, 6, flipped = false, expansionRing = 0, islandLevel = 0)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.VALID,
            IslandMapEngine.validatePlacement(baseIndex, grass, 6, 6, flipped = false, expansionRing = 0, islandLevel = 0)
        )
        // Terrain outside unlocked ring 0 is blocked
        assertEquals(
            IslandMapEngine.PlacementValidation.LOCKED_LAND,
            IslandMapEngine.validatePlacement(baseIndex, grass, 5, 6, flipped = false, expansionRing = 0, islandLevel = 0)
        )

        // Land-only object needs land; sea-only object needs sea; land-or-sea works on both
        assertEquals(
            IslandMapEngine.PlacementValidation.VALID,
            IslandMapEngine.validatePlacement(baseIndex, olive, 6, 6, flipped = false, expansionRing = 0, islandLevel = 0)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.NEEDS_LAND,
            IslandMapEngine.validatePlacement(baseIndex, olive, 2, 2, flipped = false, expansionRing = 0, islandLevel = 0)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.NEEDS_SEA,
            IslandMapEngine.validatePlacement(baseIndex, boat, 6, 6, flipped = false, expansionRing = 0, islandLevel = 2)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.VALID,
            IslandMapEngine.validatePlacement(baseIndex, boat, 3, 3, flipped = false, expansionRing = 0, islandLevel = 2)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.VALID,
            IslandMapEngine.validatePlacement(baseIndex, pier, 5, 6, flipped = false, expansionRing = 0, islandLevel = 0)
        )

        // Level-locked item cannot be placed before its unlock level
        assertEquals(
            IslandMapEngine.PlacementValidation.ITEM_LOCKED,
            IslandMapEngine.validatePlacement(baseIndex, taverna, 6, 6, flipped = false, expansionRing = 0, islandLevel = 1)
        )
        // Flipping a 2x1 building swaps its footprint to 1x2
        assertEquals(2 to 1, IslandMapEngine.effectiveFootprint(taverna, flipped = false))
        assertEquals(1 to 2, IslandMapEngine.effectiveFootprint(taverna, flipped = true))
        // Placing 2x1 at (9,6) goes off land at (10,6); flipping to 1x2 keeps it on (9,6)-(9,7)
        assertEquals(
            IslandMapEngine.PlacementValidation.NEEDS_LAND,
            IslandMapEngine.validatePlacement(baseIndex, taverna, 9, 6, flipped = false, expansionRing = 0, islandLevel = 3)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.VALID,
            IslandMapEngine.validatePlacement(baseIndex, taverna, 9, 6, flipped = true, expansionRing = 0, islandLevel = 3)
        )
        // Out of bounds near grid edge
        assertEquals(
            IslandMapEngine.PlacementValidation.OUT_OF_BOUNDS,
            IslandMapEngine.validatePlacement(baseIndex, taverna, 15, 15, flipped = false, expansionRing = 6, islandLevel = 5)
        )

        // Multi-cell object occupies all footprint cells, while replacing terrain underneath stays valid
        val placedTaverna = PlacedPieceEntity(
            id = 42,
            itemId = taverna.id,
            layer = PlacementLayer.OBJECT.name,
            gx = 6,
            gy = 6,
            footprintW = 2,
            footprintH = 1,
            flipped = false,
            isStarter = false,
            coinCostPaid = taverna.coinCost
        )
        val occupiedIndex = IslandMapEngine.OccupancyIndex(starter + placedTaverna)
        assertEquals(
            IslandMapEngine.PlacementValidation.CELL_OCCUPIED,
            IslandMapEngine.validatePlacement(occupiedIndex, olive, 7, 6, flipped = false, expansionRing = 0, islandLevel = 3)
        )
        assertEquals(
            IslandMapEngine.PlacementValidation.VALID,
            IslandMapEngine.validatePlacement(occupiedIndex, grass, 7, 6, flipped = false, expansionRing = 0, islandLevel = 3)
        )
    }

    @Test
    fun eraseTargetsObjectFirstKeepsTerrainAndProtectsStarterSand() {
        val starter = IslandMapEngine.createStarterSandPatch()
        val customGrass = PlacedPieceEntity(
            id = 10,
            itemId = "grass_tile",
            layer = PlacementLayer.TERRAIN.name,
            gx = 7,
            gy = 7,
            footprintW = 1,
            footprintH = 1,
            flipped = false,
            isStarter = false,
            coinCostPaid = 5
        )
        val chapel = PlacedPieceEntity(
            id = 11,
            itemId = "blue_dome_chapel",
            layer = PlacementLayer.OBJECT.name,
            gx = 6,
            gy = 6,
            footprintW = 2,
            footprintH = 2,
            flipped = false,
            isStarter = false,
            coinCostPaid = 90
        )
        val pieces = starter.filterNot { it.gx == 7 && it.gy == 7 } + customGrass + chapel
        val index = IslandMapEngine.OccupancyIndex(pieces)

        // Tapping secondary footprint cell (7,7) targets the 2x2 chapel, keeping custom grass underneath
        val firstErase = IslandMapEngine.findEraseTarget(index, 7, 7)
        assertNotNull(firstErase)
        assertEquals(chapel.id, firstErase?.id)

        // After erasing the object, tapping (7,7) targets the custom grass terrain
        val withoutChapel = IslandMapEngine.OccupancyIndex(pieces.filterNot { it.id == chapel.id })
        val secondErase = IslandMapEngine.findEraseTarget(withoutChapel, 7, 7)
        assertEquals(customGrass.id, secondErase?.id)

        // Starter sand with no object cannot be erased
        assertNull(IslandMapEngine.findEraseTarget(withoutChapel, 6, 6))
    }

    @Test
    fun costTableExpansionProgressionLevelAndRefundRulesMatchSpec() {
        // Single cost table
        assertEquals(5, IslandCatalog.CostTable.TERRAIN.coins)
        assertEquals(2, IslandCatalog.CostTable.TERRAIN.energy)
        assertEquals(10, IslandCatalog.CostTable.PROPS.coins)
        assertEquals(3, IslandCatalog.CostTable.PROPS.energy)
        assertEquals(15, IslandCatalog.CostTable.NATURE.coins)
        assertEquals(5, IslandCatalog.CostTable.NATURE.energy)
        assertEquals(20, IslandCatalog.CostTable.WATER_AND_FARM.coins)
        assertEquals(6, IslandCatalog.CostTable.WATER_AND_FARM.energy)
        assertEquals(60, IslandCatalog.CostTable.BUILDING_TIERS.first().coins)
        assertEquals(20, IslandCatalog.CostTable.BUILDING_TIERS.first().energy)
        assertEquals(250, IslandCatalog.CostTable.BUILDING_TIERS.last().coins)
        assertEquals(60, IslandCatalog.CostTable.BUILDING_TIERS.last().energy)
        assertEquals(
            IslandCatalog.CostTable.WATER_AND_FARM,
            IslandCatalog.CostTable.defaultFor(IslandCategory.NATURE, itemId = "olive_farm")
        )

        // Expand island: 40c/15e, then +30c/+10e each time up to ring 6
        val ring1 = IslandEconomy.nextExpansionCost(currentRing = 0)
        val ring2 = IslandEconomy.nextExpansionCost(currentRing = 1)
        val ring6 = IslandEconomy.nextExpansionCost(currentRing = 5)
        assertEquals(40, ring1?.coinCost)
        assertEquals(15, ring1?.energyCost)
        assertEquals(70, ring2?.coinCost)
        assertEquals(25, ring2?.energyCost)
        assertEquals(190, ring6?.coinCost)
        assertEquals(65, ring6?.energyCost)
        assertNull(IslandEconomy.nextExpansionCost(currentRing = 6))

        // Island level = pieces built / 10
        assertEquals(0, IslandEconomy.calculateIslandLevel(0))
        assertEquals(0, IslandEconomy.calculateIslandLevel(9))
        assertEquals(1, IslandEconomy.calculateIslandLevel(10))
        assertEquals(3, IslandEconomy.calculateIslandLevel(37))

        // Erase refunds 50% of coins (integer floor), 0 energy
        assertEquals(2, IslandEconomy.calculateEraseCoinRefund(5))
        assertEquals(5, IslandEconomy.calculateEraseCoinRefund(10))
        assertEquals(45, IslandEconomy.calculateEraseCoinRefund(90))
        assertEquals(0, IslandEconomy.calculateEraseCoinRefund(0))
    }

    @Test
    fun consistencyAndDaysUnderGoalExcludeVacationDays() {
        val today = IsleDate(2026, 11, 23)
        val records = listOf(
            DailyUsageEntity(today.minusDays(4).toIso(), 90, 180, 50, 10, true, false, true),
            DailyUsageEntity(today.minusDays(3).toIso(), 220, 180, 0, 0, false, false, true),
            DailyUsageEntity(today.minusDays(2).toIso(), 240, 180, 0, 0, false, true, true), // vacation excluded
            DailyUsageEntity(today.minusDays(1).toIso(), 120, 180, 33, 12, true, false, true),
            DailyUsageEntity(today.toIso(), 60, 180, 67, 0, true, false, false)
        )

        // 2 under goal out of 3 completed non-vacation days (unfinished today excluded) = 67%
        assertEquals(67, StreakCalculator.consistencyPercent(records, today, windowDays = 7))
        assertEquals(67, StreakCalculator.consistencyPercentForYear(records, year = 2026, today = today, windowDays = 7))
        assertEquals(0, StreakCalculator.consistencyPercentForYear(records, year = 2025, today = today, windowDays = 7))
        assertEquals(2, StreakCalculator.daysUnderGoalInRange(records, today.minusDays(6), today, today = today))
        assertEquals(1, StreakCalculator.daysUnderGoalInRange(records, today.minusDays(1), today, today = today))
    }

    @Test
    fun plannedBlockTogglesCompletionDatesIndependently() {
        val block = com.example.data.local.PlannedBlockEntity(
            id = 1L,
            title = "Deep work",
            dateIso = "",
            startMinutesOfDay = 9 * 60,
            durationMinutes = 45,
            categoryName = "PRODUCTIVITY",
            completedDatesCsv = ""
        )
        assertEquals(false, block.isCompletedOn("2026-11-24"))

        val afterDay1 = block.toggledForDate("2026-11-24")
        assertTrue(afterDay1.isCompletedOn("2026-11-24"))
        assertEquals(false, afterDay1.isCompletedOn("2026-11-25"))

        val afterDay2 = afterDay1.toggledForDate("2026-11-25")
        assertTrue(afterDay2.isCompletedOn("2026-11-24"))
        assertTrue(afterDay2.isCompletedOn("2026-11-25"))

        val afterUntoggleDay1 = afterDay2.toggledForDate("2026-11-24")
        assertEquals(false, afterUntoggleDay1.isCompletedOn("2026-11-24"))
        assertTrue(afterUntoggleDay1.isCompletedOn("2026-11-25"))
    }

    /**
     * Helper creating a synthetic ARGB pixel buffer of size [width]x[height] with an opaque rectangle
     * spanning [opaqueLeft..opaqueRightExclusive) x [opaqueTop..opaqueBottomExclusive).
     */
    private fun syntheticBitmapPixels(
        width: Int,
        height: Int,
        opaqueLeft: Int,
        opaqueRightExclusive: Int,
        opaqueTop: Int,
        opaqueBottomExclusive: Int
    ): IntArray {
        val pixels = IntArray(width * height) // default 0x00000000 (transparent)
        val opaqueArgb = 0xFFE6CE9A.toInt()
        for (y in opaqueTop until opaqueBottomExclusive) {
            for (x in opaqueLeft until opaqueRightExclusive) {
                pixels[y * width + x] = opaqueArgb
            }
        }
        return pixels
    }

    @Test
    fun syntheticBitmapsCalibrateMedianTerrainScaleWithoutFudgeFactors() {
        // 5 terrain sprites with varied transparent padding and opaque widths: 120, 128, 128, 130, 200 -> median = 128
        val terrainWidths = listOf(
            com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
                pixels = syntheticBitmapPixels(256, 256, 68, 188, 40, 140),
                decodedWidth = 256,
                decodedHeight = 256
            ).opaqueWidth,
            com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
                pixels = syntheticBitmapPixels(256, 256, 64, 192, 50, 150),
                decodedWidth = 256,
                decodedHeight = 256
            ).opaqueWidth,
            com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
                // Simulates inSampleSize = 2 decode of a 512x512 image whose original opaque width is 128
                pixels = syntheticBitmapPixels(256, 256, 96, 160, 40, 110),
                decodedWidth = 256,
                decodedHeight = 256,
                originalWidth = 512,
                originalHeight = 512
            ).opaqueWidth,
            com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
                pixels = syntheticBitmapPixels(256, 256, 63, 193, 40, 140),
                decodedWidth = 256,
                decodedHeight = 256
            ).opaqueWidth,
            com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
                pixels = syntheticBitmapPixels(256, 256, 28, 228, 40, 140),
                decodedWidth = 256,
                decodedHeight = 256
            ).opaqueWidth
        )

        val medianWidth = com.example.ui.island.IslandSpriteCalibrator.computeMedianTerrainWidth(terrainWidths)
        assertEquals(128f, medianWidth, 0.01f)

        val tileW = 96f
        val scale = com.example.ui.island.IslandSpriteCalibrator.computeUniformScale(tileW, medianWidth)
        assertEquals(96f / 128f, scale, 0.0001f)

        // A terrain sprite with 128px opaque width draws at EXACTLY tileW (no 1.04 multiplier)
        assertEquals(tileW, 128f * scale, 0.01f)
        // A 2-tile-wide building with 256px opaque width draws at EXACTLY 2 * tileW (no 1.12 multiplier)
        assertEquals(tileW * 2f, 256f * scale, 0.01f)
    }

    @Test
    fun syntheticBitmapsAnchorTerrainTopCenterAndObjectBottomCenterAccurately() {
        val metrics = com.example.ui.island.IsoMetrics.forTargetWidth(1408)
        val scale = com.example.ui.island.IslandSpriteCalibrator.computeUniformScale(
            tileWidthPx = metrics.tileW,
            terrainRefOpaqueWidthPx = 100f
        )

        // 1. Terrain bitmap (200x200) with asymmetric padding: opaque x in [60, 160) (center=110), y in [30, 150) (top=30)
        val terrainBounds = com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
            pixels = syntheticBitmapPixels(200, 200, 60, 160, 30, 150),
            decodedWidth = 200,
            decodedHeight = 200
        )
        val topVertex = metrics.terrainTopVertex(7, 8)
        val terrainRect = com.example.ui.island.IslandSpriteCalibrator.computeTerrainPlacementRect(
            bounds = terrainBounds,
            scale = scale,
            cellTopVertexX = topVertex.x,
            cellTopVertexY = topVertex.y
        )
        val drawnOpaqueCenterX = terrainRect.dstLeft + terrainRect.drawW * terrainBounds.opaqueCenterXFraction
        val drawnOpaqueTopY = terrainRect.dstTop + terrainRect.drawH * terrainBounds.opaqueTopYFraction
        val drawnOpaqueBottomY = terrainRect.dstTop + terrainRect.drawH * terrainBounds.opaqueBottomYFraction
        assertEquals(topVertex.x, drawnOpaqueCenterX, 0.01f)
        assertEquals(topVertex.y, drawnOpaqueTopY, 0.01f)
        // Side thickness (opaqueHeight = 120 > top diamond height 50) hangs cleanly below the cell's bottom vertex
        assertTrue(drawnOpaqueBottomY > topVertex.y + metrics.tileH)

        // 2. Object bitmap (300x320) with padding: opaque x in [50, 250) (center=150, width=200), y in [20, 280) (bottom=280)
        val objBounds = com.example.ui.island.IslandSpriteCalibrator.measureOpaqueBounds(
            pixels = syntheticBitmapPixels(300, 320, 50, 250, 20, 280),
            decodedWidth = 300,
            decodedHeight = 320
        )
        val frontVertex2x1 = metrics.footprintFrontVertex(gx = 6, gy = 7, fw = 2, fh = 1)
        val objRect = com.example.ui.island.IslandSpriteCalibrator.computeObjectPlacementRect(
            bounds = objBounds,
            scale = scale,
            footprintFrontVertexX = frontVertex2x1.x,
            footprintFrontVertexY = frontVertex2x1.y
        )
        val drawnObjCenterX = objRect.dstLeft + objRect.drawW * objBounds.opaqueCenterXFraction
        val drawnObjBottomY = objRect.dstTop + objRect.drawH * objBounds.opaqueBottomYFraction
        assertEquals(frontVertex2x1.x, drawnObjCenterX, 0.01f)
        assertEquals(frontVertex2x1.y, drawnObjBottomY, 0.01f)
        // Verify frontVertex matches the front corner of footprintCorners
        val corners = metrics.footprintCorners(6, 7, 2, 1)
        assertEquals(corners[2].x, frontVertex2x1.x, 0.001f)
        assertEquals(corners[2].y, frontVertex2x1.y, 0.001f)
    }

    @Test
    fun footprintInferenceFollowsSpanFormulaWithWGreaterOrEqualHAndClamp1To4() {
        val tileW = 100f
        assertEquals(1 to 1, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(55f, tileW))
        assertEquals(1 to 1, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(100f, tileW))
        assertEquals(2 to 1, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(150f, tileW))
        assertEquals(2 to 2, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(200f, tileW))
        assertEquals(3 to 2, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(250f, tileW))
        assertEquals(3 to 3, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(300f, tileW))
        assertEquals(4 to 3, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(350f, tileW))
        assertEquals(4 to 4, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(400f, tileW))
        assertEquals(4 to 4, com.example.ui.island.IslandSpriteCalibrator.inferFootprintFromScaledWidth(650f, tileW))
    }

    @Test
    fun keywordCategorizationAndDynamicCacheRespectCaps() {
        assertEquals(IslandCategory.TERRAIN, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("sea_wall_corner").first)
        assertEquals(IslandCategory.TERRAIN, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("stone_stairs_01").first)
        assertEquals(IslandCategory.NATURE, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("olive_tree_a").first)
        assertEquals(IslandCategory.PROPS, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("harbor_lantern").first)
        assertEquals(IslandCategory.WATER, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("raised_garden_bed").first)
        assertEquals(IslandCategory.WATER, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("stone_bridge").first)
        assertEquals(IslandCategory.BUILDINGS, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("mykonos_windmill").first)
        assertEquals(IslandCategory.BUILDINGS, com.example.ui.island.IslandSpriteCalibrator.inferCategoryByKeywords("stone_house_blue").first)

        // Verify cache targets ~2x on-screen width, caps at 2560px wide, and stays strictly under 20 MB
        val zoomedIn = com.example.ui.island.IsoMetrics.forViewport(1080f, 1920f, settledZoom = 2.5f)
        assertTrue(zoomedIn.cacheW <= 2560)
        assertTrue(zoomedIn.byteCount < 20L * 1024L * 1024L)
        assertTrue(zoomedIn.tileW > 120f)
    }

    @Test
    fun accentHexHelpersAndContrastColorWorkCorrectly() {
        assertEquals(0xFF2ECC71.toInt(), com.example.ui.components.parseHexToArgb("#2ECC71"))
        assertEquals(0xFFFF5733.toInt(), com.example.ui.components.parseHexToArgb("ff5733"))
        assertNull(com.example.ui.components.parseHexToArgb("bad"))
        assertNull(com.example.ui.components.parseHexToArgb("#12345"))
        assertEquals("#2ECC71", com.example.ui.components.formatRgbHex(0xFF2ECC71.toInt()))
        assertEquals("#000000", com.example.ui.components.formatRgbHex(0xFF000000.toInt()))
        assertEquals(
            androidx.compose.ui.graphics.Color.White,
            com.example.ui.theme.contrastingOnColor(androidx.compose.ui.graphics.Color(0xFF1A1A1A))
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF0A140E),
            com.example.ui.theme.contrastingOnColor(androidx.compose.ui.graphics.Color.White)
        )
    }

    @Test
    fun biometricPolicyRespectsAndroidApiCompatibilityMatrix() {
        val strongAndCred = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val weakAndCred = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val ok = androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        val noneEnrolled = androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        val noHardware = androidx.biometric.BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        val hwUnavailable = androidx.biometric.BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE

        // API 30+ with strong biometric enrolled -> BIOMETRIC_STRONG | DEVICE_CREDENTIAL
        val api34Strong = com.example.security.BiometricAuthHelper.resolveAuthenticatorPolicy(
            sdkInt = 34,
            strongBiometricStatus = ok,
            weakBiometricStatus = ok,
            combinedStatus = ok
        )
        assertTrue(api34Strong.canAuthenticate)
        assertEquals(strongAndCred, api34Strong.allowedAuthenticators)

        // API 30+ with only Class 2 (weak) face unlock enrolled -> BIOMETRIC_WEAK | DEVICE_CREDENTIAL
        val api30WeakFace = com.example.security.BiometricAuthHelper.resolveAuthenticatorPolicy(
            sdkInt = 30,
            strongBiometricStatus = noneEnrolled,
            weakBiometricStatus = ok,
            combinedStatus = ok
        )
        assertTrue(api30WeakFace.canAuthenticate)
        assertEquals(weakAndCred, api30WeakFace.allowedAuthenticators)

        // API 30+ with no biometrics enrolled but device PIN/pattern/password enrolled -> BIOMETRIC_STRONG | DEVICE_CREDENTIAL
        val api36DevicePinOnly = com.example.security.BiometricAuthHelper.resolveAuthenticatorPolicy(
            sdkInt = 36,
            strongBiometricStatus = noHardware,
            weakBiometricStatus = noHardware,
            combinedStatus = ok
        )
        assertTrue(api36DevicePinOnly.canAuthenticate)
        assertEquals(strongAndCred, api36DevicePinOnly.allowedAuthenticators)

        // API 30+ with neither biometrics nor device screen lock -> NONE_ENROLLED
        val api34Nothing = com.example.security.BiometricAuthHelper.resolveAuthenticatorPolicy(
            sdkInt = 34,
            strongBiometricStatus = noneEnrolled,
            weakBiometricStatus = noneEnrolled,
            combinedStatus = noneEnrolled
        )
        assertEquals(false, api34Nothing.canAuthenticate)
        assertEquals(com.example.security.BiometricAvailability.NONE_ENROLLED, api34Nothing.availability)

        // API 29 & API 24 MUST use BIOMETRIC_WEAK | DEVICE_CREDENTIAL (never BIOMETRIC_STRONG | DEVICE_CREDENTIAL)
        for (legacyApi in listOf(24, 28, 29)) {
            val legacyOk = com.example.security.BiometricAuthHelper.resolveAuthenticatorPolicy(
                sdkInt = legacyApi,
                strongBiometricStatus = noHardware,
                weakBiometricStatus = noHardware,
                combinedStatus = ok
            )
            assertTrue(legacyOk.canAuthenticate)
            assertEquals(weakAndCred, legacyOk.allowedAuthenticators)

            val legacyBusy = com.example.security.BiometricAuthHelper.resolveAuthenticatorPolicy(
                sdkInt = legacyApi,
                strongBiometricStatus = hwUnavailable,
                weakBiometricStatus = hwUnavailable,
                combinedStatus = hwUnavailable
            )
            assertEquals(false, legacyBusy.canAuthenticate)
            assertEquals(com.example.security.BiometricAvailability.HARDWARE_UNAVAILABLE, legacyBusy.availability)
        }
    }

    @Test
    fun appLockControllerEnforcesLifecycleAndPreventsBypass() {
        val fakeStore = object : com.example.security.AppLockStore {
            var enabled = false
            override fun isAppLockEnabled(): Boolean = enabled
            override fun setAppLockEnabled(enabled: Boolean) {
                this.enabled = enabled
            }
        }

        // 1. Fresh launch with App Lock disabled starts unlocked
        val controller = com.example.security.AppLockController(fakeStore)
        assertEquals(false, controller.state.value.isEnabled)
        assertEquals(false, controller.state.value.isLocked)
        assertEquals(false, controller.state.value.shouldSecureWindow)
        assertEquals(false, controller.shouldAutoPromptOnForeground())

        // 2. Enabling App Lock requires auth success; cancelling leaves it disabled
        controller.onPromptStarted(com.example.security.PendingAuthPurpose.ENABLE_APP_LOCK, isAutoPrompt = false)
        controller.onAuthenticationError(androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED)
        assertEquals(false, controller.state.value.isEnabled)
        assertEquals(false, fakeStore.enabled)
        assertEquals(com.example.security.AppLockFeedback.CANCELLED, controller.state.value.feedback)

        // Succeeding enable persists preference and keeps current session unlocked
        controller.onPromptStarted(com.example.security.PendingAuthPurpose.ENABLE_APP_LOCK, isAutoPrompt = false)
        controller.onAuthenticationSucceeded()
        assertTrue(controller.state.value.isEnabled)
        assertTrue(fakeStore.enabled)
        assertEquals(false, controller.state.value.isLocked)
        assertTrue(controller.state.value.shouldSecureWindow)

        // 3. Configuration change (rotation) while unlocked does NOT spuriously lock
        controller.onBackgrounded(isChangingConfigurations = true)
        assertEquals(false, controller.state.value.isLocked)

        // 4. Leaving to background immediately re-locks and arms foreground prompt
        controller.onBackgrounded(isChangingConfigurations = false)
        assertTrue(controller.state.value.isLocked)
        assertTrue(controller.shouldAutoPromptOnForeground())

        // 5. Configuration change while locked CANNOT bypass lock
        controller.onBackgrounded(isChangingConfigurations = true)
        assertTrue(controller.state.value.isLocked)

        // 6. Auto-prompt triggers once; failed scan & cancellation keep app locked and do NOT loop
        controller.onPromptStarted(com.example.security.PendingAuthPurpose.UNLOCK_APP, isAutoPrompt = true)
        assertEquals(false, controller.shouldAutoPromptOnForeground())
        controller.onAuthenticationFailedAttempt()
        assertTrue(controller.state.value.isLocked)
        // Backgrounding while ConfirmDeviceCredential is in flight does not reset prompt state
        controller.onBackgrounded(isChangingConfigurations = false)
        assertTrue(controller.state.value.isPromptInFlight)

        controller.onAuthenticationError(androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED)
        assertTrue(controller.state.value.isLocked)
        assertEquals(false, controller.shouldAutoPromptOnForeground()) // prevents infinite prompt loop
        assertEquals(com.example.security.AppLockFeedback.CANCELLED, controller.state.value.feedback)

        // 7. Manual Unlock succeeds and reveals app
        controller.onPromptStarted(com.example.security.PendingAuthPurpose.UNLOCK_APP, isAutoPrompt = false)
        controller.onAuthenticationSucceeded()
        assertEquals(false, controller.state.value.isLocked)

        // 8. Simulated process restart with App Lock enabled ALWAYS starts locked
        val restartedController = com.example.security.AppLockController(fakeStore)
        assertTrue(restartedController.state.value.isEnabled)
        assertTrue(restartedController.state.value.isLocked)
        assertTrue(restartedController.state.value.shouldSecureWindow)
        assertTrue(restartedController.shouldAutoPromptOnForeground())

        // Unlock after restart, then disable App Lock via BiometricPrompt
        restartedController.onPromptStarted(com.example.security.PendingAuthPurpose.UNLOCK_APP, isAutoPrompt = true)
        restartedController.onAuthenticationSucceeded()
        assertEquals(false, restartedController.state.value.isLocked)

        restartedController.onPromptStarted(com.example.security.PendingAuthPurpose.DISABLE_APP_LOCK, isAutoPrompt = false)
        restartedController.onAuthenticationSucceeded()
        assertEquals(false, restartedController.state.value.isEnabled)
        assertEquals(false, fakeStore.enabled)
        assertEquals(false, restartedController.state.value.shouldSecureWindow)

        // Restarting after disable starts unlocked
        val afterDisableRestart = com.example.security.AppLockController(fakeStore)
        assertEquals(false, afterDisableRestart.state.value.isEnabled)
        assertEquals(false, afterDisableRestart.state.value.isLocked)
    }

    @Test
    fun appIconManagerMapsDefaultAndFollowAccentColorsAccurately() {
        val defaultMode = com.example.ui.theme.AppIconColorMode.DEFAULT
        val followMode = com.example.ui.theme.AppIconColorMode.FOLLOW_ACCENT

        // Default mode always returns DEFAULT regardless of accent color
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.DEFAULT,
            com.example.ui.theme.AppIconManager.resolveVariant(defaultMode, 0xFF2ECC71.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.DEFAULT,
            com.example.ui.theme.AppIconManager.resolveVariant(defaultMode, 0xFFFF453A.toInt())
        )

        // Follow accent color matches chromatic presets and curated swatches cleanly
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.DEFAULT,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFFA78BFA.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.EMERALD,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFF2ECC71.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.RED,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFFFF453A.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.ORANGE,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFFFF9500.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.AMBER,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFFF0AD3C.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.TEAL,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFF2AB7A9.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.BLUE,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFF0A84FF.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.PINK,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFFFF69B4.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.BROWN,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFF8E5538.toInt())
        )

        // Neutral/achromatic colors map cleanly to SLATE
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.SLATE,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFFFFFFFF.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.SLATE,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFF262626.toInt())
        )
        assertEquals(
            com.example.ui.theme.LauncherIconVariant.SLATE,
            com.example.ui.theme.AppIconManager.resolveVariant(followMode, 0xFF9E9E9E.toInt())
        )
    }

    private class FakeVacationClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var boot: Int,
        private val tz: java.util.TimeZone = java.util.TimeZone.getTimeZone("UTC")
    ) : com.example.domain.VacationClock {
        override fun wallTimeMillis(): Long = wallMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun bootCount(): Int = boot
        override fun timeZone(): java.util.TimeZone = tz
    }

    private class FakeVacationStore(
        var lockState: com.example.domain.VacationLockState = com.example.domain.VacationLockState(),
        var dayStartHour: Int = 0,
        var dailyGoalMinutes: Int = 100
    ) : com.example.domain.VacationLockStore {
        val finalizedDays = mutableListOf<String>()
        val markedInProgressDays = mutableListOf<String>()

        override suspend fun readLockState() = lockState
        override suspend fun readDayStartHour() = dayStartHour
        override suspend fun readDailyGoalMinutes() = dailyGoalMinutes
        override suspend fun saveLockState(state: com.example.domain.VacationLockState) {
            lockState = state
        }
        override suspend fun clearLockState() {
            lockState = com.example.domain.VacationLockState()
        }
        override suspend fun finalizeVacationDay(endingDayIso: String) {
            finalizedDays.add(endingDayIso)
        }
        override suspend fun markDayAsVacationInProgress(dayIso: String) {
            markedInProgressDays.add(dayIso)
        }
    }

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(java.util.Calendar.YEAR, year)
            set(java.util.Calendar.MONTH, month - 1)
            set(java.util.Calendar.DAY_OF_MONTH, day)
            set(java.util.Calendar.HOUR_OF_DAY, hour)
            set(java.util.Calendar.MINUTE, minute)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun vacationStartThresholdAllows49And50PercentAndRefuses51Percent() {
        val nowWall = utcMillis(2026, 11, 26, 14, 0)
        val nowElapsed = 5_000_000L
        val boot = 7
        val unlocked = com.example.domain.VacationLockState()

        // 49% of 100m goal -> allowed
        assertEquals(
            com.example.domain.VacationStartCheck.Allowed,
            com.example.domain.VacationPolicy.evaluateStartEligibility(
                currentLock = unlocked,
                countedMinutes = 49,
                dailyGoalMinutes = 100,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        )

        // 50% of 100m goal (and 90/180) -> allowed
        assertEquals(
            com.example.domain.VacationStartCheck.Allowed,
            com.example.domain.VacationPolicy.evaluateStartEligibility(
                currentLock = unlocked,
                countedMinutes = 50,
                dailyGoalMinutes = 100,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        )
        assertEquals(
            com.example.domain.VacationStartCheck.Allowed,
            com.example.domain.VacationPolicy.evaluateStartEligibility(
                currentLock = unlocked,
                countedMinutes = 90,
                dailyGoalMinutes = 180,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        )

        // 51% of 100m goal -> refused with 51%
        assertEquals(
            com.example.domain.VacationStartCheck.OverThreshold(51),
            com.example.domain.VacationPolicy.evaluateStartEligibility(
                currentLock = unlocked,
                countedMinutes = 51,
                dailyGoalMinutes = 100,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        )

        // 62% of 100m goal -> refused with 62%
        assertEquals(
            com.example.domain.VacationStartCheck.OverThreshold(62),
            com.example.domain.VacationPolicy.evaluateStartEligibility(
                currentLock = unlocked,
                countedMinutes = 62,
                dailyGoalMinutes = 100,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot
            )
        )
    }

    @Test
    fun vacationTurningOffIsRejectedFromEveryEntryPointWhileLocked() = kotlinx.coroutines.runBlocking {
        val nowWall = utcMillis(2026, 11, 26, 15, 0)
        val clock = FakeVacationClock(wallMs = nowWall, elapsedMs = 1_000_000L, boot = 3)
        val store = FakeVacationStore(dayStartHour = 0, dailyGoalMinutes = 180)
        var freshUsage = 90 // exactly 50%

        val controller = com.example.domain.VacationLockController(
            store = store,
            clock = clock,
            readFreshCountedTodayMinutes = { freshUsage }
        )

        // Request start -> requires confirmation for 12:00 AM next day
        val req = controller.evaluateToggleRequest(desiredEnabled = true)
        assertTrue(req is com.example.domain.VacationToggleDecision.NeedsConfirmation)
        val expectedUnlockWall = utcMillis(2026, 11, 27, 0, 0)
        assertEquals(
            expectedUnlockWall,
            (req as com.example.domain.VacationToggleDecision.NeedsConfirmation).lockedUntilWallMs
        )
        assertEquals(
            "12:00 AM",
            com.example.domain.VacationPolicy.formatUnlockTime(
                expectedUnlockWall,
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            )
        )
        // Before confirmation, nothing has changed
        assertEquals(false, store.lockState.vacationMode)

        // Confirm start -> lock saved
        val started = controller.confirmStartVacation()
        assertTrue(started is com.example.domain.VacationMutationResult.Started)
        assertTrue(store.lockState.vacationMode)
        assertEquals(expectedUnlockWall, store.lockState.lockedUntilWallMs)
        assertEquals("2026-11-26", store.lockState.vacationDayIso)

        // Every UI entry point routes through evaluateToggleRequest(false) / setVacationMode(false):
        // 1. Trend Classic vacation button
        // 2. Trend Express vacation button
        // 3. Trend Minimal overflow menu
        // 4. Preferences settings_vacation_switch
        val entryPoints = listOf("trend_classic", "trend_express", "trend_minimal", "settings_vacation_switch")
        for (entry in entryPoints) {
            val turnOffDecision = controller.evaluateToggleRequest(desiredEnabled = false)
            assertEquals(
                "Entry point $entry must be rejected while locked",
                com.example.domain.VacationToggleDecision.RefusedLocked(expectedUnlockWall),
                turnOffDecision
            )
            // Even calling evaluateToggleRequest(true) or confirmStartVacation() while locked refuses
            assertEquals(
                com.example.domain.VacationToggleDecision.RefusedLocked(expectedUnlockWall),
                controller.evaluateToggleRequest(desiredEnabled = true)
            )
            assertEquals(
                com.example.domain.VacationMutationResult.RefusedLocked(expectedUnlockWall),
                controller.confirmStartVacation()
            )
            assertTrue("Vacation must remain active after $entry attempt", store.lockState.vacationMode)
        }
    }

    @Test
    fun vacationAutoEndsAtNextDayStartHonoringDayStartHourAndFinalizesDay() = kotlinx.coroutines.runBlocking {
        // Custom "Day starts at" = 4:00 AM; started at 10:00 PM on Nov 26 -> locked until 4:00 AM Nov 27
        val startWall = utcMillis(2026, 11, 26, 22, 0)
        val expectedUnlockWall = utcMillis(2026, 11, 27, 4, 0)
        val sixHoursMs = 6L * 60L * 60L * 1000L

        val clock = FakeVacationClock(wallMs = startWall, elapsedMs = 10_000_000L, boot = 5)
        val store = FakeVacationStore(dayStartHour = 4, dailyGoalMinutes = 180)
        val controller = com.example.domain.VacationLockController(
            store = store,
            clock = clock,
            readFreshCountedTodayMinutes = { 60 }
        )

        val started = controller.confirmStartVacation()
        assertTrue(started is com.example.domain.VacationMutationResult.Started)
        assertEquals(expectedUnlockWall, store.lockState.lockedUntilWallMs)
        assertEquals("2026-11-26", store.lockState.vacationDayIso)
        assertEquals(
            "4:00 AM",
            com.example.domain.VacationPolicy.formatUnlockTime(
                expectedUnlockWall,
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            )
        )

        // 1 second before 4:00 AM -> still locked, not finalized
        clock.wallMs = expectedUnlockWall - 1_000L
        clock.elapsedMs = 10_000_000L + sixHoursMs - 1_000L
        assertEquals(false, controller.checkAndFinalizeIfExpired())
        assertTrue(controller.isCurrentlyLocked())
        assertTrue(store.finalizedDays.isEmpty())

        // Exactly at 4:00 AM -> auto-ends, finalizes ending day as vacation day, clears lock
        clock.wallMs = expectedUnlockWall
        clock.elapsedMs = 10_000_000L + sixHoursMs
        assertTrue(controller.checkAndFinalizeIfExpired())
        assertEquals(listOf("2026-11-26"), store.finalizedDays)
        assertEquals(false, store.lockState.vacationMode)
        assertEquals(0L, store.lockState.lockedUntilWallMs)
        assertEquals(false, controller.isCurrentlyLocked())
    }

    @Test
    fun vacationClockForwardAndBackwardTamperingCannotEndLockEarlyWhileBootUnchanged() = kotlinx.coroutines.runBlocking {
        val startWall = utcMillis(2026, 11, 26, 12, 0)
        val twelveHoursMs = 12L * 60L * 60L * 1000L
        val clock = FakeVacationClock(wallMs = startWall, elapsedMs = 2_000_000L, boot = 9)
        val store = FakeVacationStore(dayStartHour = 0, dailyGoalMinutes = 180)
        val controller = com.example.domain.VacationLockController(
            store = store,
            clock = clock,
            readFreshCountedTodayMinutes = { 30 }
        )

        assertTrue(controller.confirmStartVacation() is com.example.domain.VacationMutationResult.Started)

        // Move system wall clock FORWARD by 3 days while boot count is unchanged and only 1 hour elapsed
        clock.wallMs = startWall + 3L * 24L * 60L * 60L * 1000L
        clock.elapsedMs = 2_000_000L + 60L * 60L * 1000L
        assertTrue(controller.isCurrentlyLocked())
        assertEquals(false, controller.checkAndFinalizeIfExpired())
        assertTrue(
            controller.evaluateToggleRequest(desiredEnabled = false) is com.example.domain.VacationToggleDecision.RefusedLocked
        )

        // Move system wall clock BACKWARD by 3 days while only 2 hours elapsed -> still locked
        clock.wallMs = startWall - 3L * 24L * 60L * 60L * 1000L
        clock.elapsedMs = 2_000_000L + 2L * 60L * 60L * 1000L
        assertTrue(controller.isCurrentlyLocked())
        assertEquals(false, controller.checkAndFinalizeIfExpired())

        // Once real elapsedRealtime reaches the 12-hour deadline (even if wall clock is still backward), it expires
        clock.elapsedMs = 2_000_000L + twelveHoursMs
        assertTrue(controller.checkAndFinalizeIfExpired())
        assertEquals(false, store.lockState.vacationMode)
    }

    @Test
    fun vacationRebootDuringLockTrustsWallClockDeadlineAndMigratesLegacyState() = kotlinx.coroutines.runBlocking {
        val startWall = utcMillis(2026, 11, 26, 20, 0)
        val unlockWall = utcMillis(2026, 11, 27, 0, 0)
        val clock = FakeVacationClock(wallMs = startWall, elapsedMs = 50_000_000L, boot = 12)
        val store = FakeVacationStore(dayStartHour = 0, dailyGoalMinutes = 180)
        val controller = com.example.domain.VacationLockController(
            store = store,
            clock = clock,
            readFreshCountedTodayMinutes = { 45 }
        )

        assertTrue(controller.confirmStartVacation() is com.example.domain.VacationMutationResult.Started)

        // Device reboots at 11:00 PM: boot count increments and elapsedRealtime resets near 0
        clock.boot = 13
        clock.elapsedMs = 30_000L
        clock.wallMs = utcMillis(2026, 11, 26, 23, 0)
        assertTrue(controller.isCurrentlyLocked())
        assertEquals(false, controller.checkAndFinalizeIfExpired())
        assertTrue(
            controller.evaluateToggleRequest(desiredEnabled = false) is com.example.domain.VacationToggleDecision.RefusedLocked
        )

        // After reboot, once wall clock crosses 12:00 AM, lock expires and finalizes
        clock.wallMs = unlockWall
        clock.elapsedMs = 3_630_000L
        assertTrue(controller.checkAndFinalizeIfExpired())
        assertEquals(listOf("2026-11-26"), store.finalizedDays)
        assertEquals(false, store.lockState.vacationMode)

        // Legacy upgrade migration: vacationMode=true with no stored deadline locks until next day start
        val legacyStore = FakeVacationStore(
            lockState = com.example.domain.VacationLockState(vacationMode = true, lockedUntilWallMs = 0L),
            dayStartHour = 0
        )
        val legacyClock = FakeVacationClock(wallMs = startWall, elapsedMs = 5_000L, boot = 2)
        val legacyController = com.example.domain.VacationLockController(
            store = legacyStore,
            clock = legacyClock,
            readFreshCountedTodayMinutes = { 180 }
        )
        val migrated = legacyController.ensureLegacyLockInitialized()
        assertTrue(migrated.vacationMode)
        assertEquals(unlockWall, migrated.lockedUntilWallMs)
        assertTrue(legacyController.isCurrentlyLocked())
    }

    @Test
    fun limitGuardSuspendsDailyLimitBlockingDuringVacationThenRestoresWhileFocusLockUnaffected() {
        val startWall = utcMillis(2026, 11, 26, 18, 0)
        val sixHoursMs = 6L * 60L * 60L * 1000L
        val lock = com.example.domain.VacationPolicy.createLockState(
            nowWallMs = startWall,
            nowElapsedMs = 1_000_000L,
            currentBootCount = 4,
            dayStartHour = 0,
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        )

        val limitedPkg = "com.example.distracting"
        val ownPkg = "com.aistudio.isle"

        // 1. While vacation is locked on: over-limit app is ALLOWED (no BlockedActivity, no scheduled check)
        val duringVacationOverLimit = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = limitedPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = lock,
            limitMinutesForPackage = 30,
            usedMillisToday = 45L * 60_000L,
            nowWallMs = startWall + 60_000L,
            nowElapsedMs = 1_060_000L,
            currentBootCount = 4
        )
        assertEquals(com.example.guard.GuardAction.ALLOW, duringVacationOverLimit.action)
        assertEquals(false, duringVacationOverLimit.vacationExpired)

        // Under-limit app during vacation also does NOT schedule any limit check
        val duringVacationUnderLimit = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = limitedPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = lock,
            limitMinutesForPackage = 30,
            usedMillisToday = 10L * 60_000L,
            nowWallMs = startWall + 60_000L,
            nowElapsedMs = 1_060_000L,
            currentBootCount = 4
        )
        assertEquals(com.example.guard.GuardAction.ALLOW, duringVacationUnderLimit.action)
        assertEquals(0L, duringVacationUnderLimit.scheduleDelayMs)

        // 2. Focus-timer lock is NOT affected by vacation mode
        val focusDuringVacation = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = limitedPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = true,
            vacationLock = lock,
            limitMinutesForPackage = 30,
            usedMillisToday = 0L,
            nowWallMs = startWall + 60_000L,
            nowElapsedMs = 1_060_000L,
            currentBootCount = 4
        )
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, focusDuringVacation.action)

        // 3. The exact moment the vacation lock ends: daily-limit blocking immediately restores
        val afterVacationOverLimit = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = limitedPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = lock,
            limitMinutesForPackage = 30,
            usedMillisToday = 30L * 60_000L,
            nowWallMs = startWall + sixHoursMs,
            nowElapsedMs = 1_000_000L + sixHoursMs,
            currentBootCount = 4
        )
        assertEquals(com.example.guard.GuardAction.BLOCK_DAILY_LIMIT, afterVacationOverLimit.action)
        assertTrue(afterVacationOverLimit.vacationExpired)

        val afterVacationUnderLimit = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = limitedPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = lock,
            limitMinutesForPackage = 30,
            usedMillisToday = 20L * 60_000L,
            nowWallMs = startWall + sixHoursMs,
            nowElapsedMs = 1_000_000L + sixHoursMs,
            currentBootCount = 4
        )
        assertEquals(com.example.guard.GuardAction.SCHEDULE_LIMIT_CHECK, afterVacationUnderLimit.action)
        assertEquals(10L * 60_000L, afterVacationUnderLimit.scheduleDelayMs)
    }

    @Test
    fun screenTimeCalculatorTracksPerActivityOverlappingSessionsWithoutDoubleCounting() {
        val dayStart = utcMillis(2026, 11, 26, 0, 0)
        val dayEnd = utcMillis(2026, 11, 27, 0, 0)
        val events = listOf(
            // Activity A opens at 10:00:00
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.browser",
                className = "MainActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = dayStart + 10L * 3_600_000L
            ),
            // Activity B opens in same package at 10:05:00 while A is still resumed
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.browser",
                className = "SettingsActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = dayStart + 10L * 3_600_000L + 5L * 60_000L
            ),
            // Activity A pauses at 10:05:02 — package must stay active because B is still resumed
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.browser",
                className = "MainActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                timestampMs = dayStart + 10L * 3_600_000L + 5L * 60_000L + 2_000L
            ),
            // Activity B pauses at 10:15:00 — now last activity closes, total must be exactly 15 min
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.browser",
                className = "SettingsActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                timestampMs = dayStart + 10L * 3_600_000L + 15L * 60_000L
            )
        )

        val result = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = setOf("com.android.systemui", "com.android.launcher"),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(15L * 60_000L, result.durationMillisByPackage["com.example.browser"])
        assertEquals(15L * 60_000L, result.countedTotalMillis)
        assertEquals(15, result.countedTotalMinutes)
    }

    @Test
    fun screenTimeCalculatorClipsMidnightCrossingFromSixHourLookback() {
        val dayStart = utcMillis(2026, 11, 26, 0, 0)
        val windowEnd = utcMillis(2026, 11, 26, 12, 0)
        val events = listOf(
            // App opened at 23:30 the previous night (inside 6-hour lookback)
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.reader",
                className = "ReaderActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = dayStart - 30L * 60_000L
            ),
            // Closed at 00:20 after midnight -> exactly 20 minutes counted on today
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.reader",
                className = "ReaderActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                timestampMs = dayStart + 20L * 60_000L
            )
        )

        val result = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = windowEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )

        assertEquals(20L * 60_000L, result.durationMillisByPackage["com.example.reader"])
        assertEquals(20, result.countedTotalMinutes)
    }

    @Test
    fun screenTimeCalculatorClosesOpenSessionsOnScreenOffKeyguardShutdownAndRespectsInteractiveFlag() {
        val dayStart = utcMillis(2026, 11, 26, 0, 0)
        val now = dayStart + 3L * 3_600_000L

        // 1. Screen off while app is open closes at SCREEN_NON_INTERACTIVE
        val screenOffEvents = listOf(
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.video",
                className = "PlayerActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = dayStart + 60L * 60_000L
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "android",
                kind = com.example.data.usage.UsageEventKind.SCREEN_NON_INTERACTIVE,
                timestampMs = dayStart + 72L * 60_000L
            )
        )
        val screenOffResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = screenOffEvents,
            dayStartMs = dayStart,
            windowEndMs = now,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(12L * 60_000L, screenOffResult.countedTotalMillis)
        assertEquals(12, screenOffResult.countedTotalMinutes)

        // 2. Keyguard shown closes open session immediately
        val keyguardEvents = listOf(
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.chat",
                className = "ChatActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = dayStart + 10L * 60_000L
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "android",
                kind = com.example.data.usage.UsageEventKind.KEYGUARD_SHOWN,
                timestampMs = dayStart + 18L * 60_000L
            )
        )
        val keyguardResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = keyguardEvents,
            dayStartMs = dayStart,
            windowEndMs = now,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(8L * 60_000L, keyguardResult.countedTotalMillis)

        // 3. Device shutdown closes open session immediately
        val shutdownEvents = listOf(
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.game",
                className = "GameActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = dayStart + 20L * 60_000L
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "android",
                kind = com.example.data.usage.UsageEventKind.DEVICE_SHUTDOWN,
                timestampMs = dayStart + 45L * 60_000L
            )
        )
        val shutdownResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = shutdownEvents,
            dayStartMs = dayStart,
            windowEndMs = now,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(25L * 60_000L, shutdownResult.countedTotalMillis)
        assertEquals(25, shutdownResult.countedTotalMinutes)

        // 4. Still-open session at window end is counted ONLY if screen is interactive & unlocked
        val openEvents = listOf(
            com.example.data.usage.RawUsageEvent(
                packageName = "com.example.notes",
                className = "EditorActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = now - 10L * 60_000L
            )
        )
        val interactiveResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = openEvents,
            dayStartMs = dayStart,
            windowEndMs = now,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = true
        )
        assertEquals(10L * 60_000L, interactiveResult.countedTotalMillis)

        val lockedOrOffResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = openEvents,
            dayStartMs = dayStart,
            windowEndMs = now,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )
        assertEquals(0L, lockedOrOffResult.countedTotalMillis)
    }

    @Test
    fun screenTimeCalculatorSumsMillisecondsKeepingUnder30sAppsAndRoundsOnce30AppsBy40sEquals20Min() {
        val dayStart = utcMillis(2026, 11, 26, 0, 0)
        val dayEnd = utcMillis(2026, 11, 27, 0, 0)

        // 30 distinct apps x 40 seconds = 1200 seconds = exactly 20 minutes (not 30 min from per-app rounding!)
        val events40s = ArrayList<com.example.data.usage.RawUsageEvent>()
        var cursor = dayStart + 60_000L
        for (i in 1..30) {
            val pkg = "com.example.app$i"
            events40s.add(
                com.example.data.usage.RawUsageEvent(
                    packageName = pkg,
                    className = "MainActivity",
                    kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                    timestampMs = cursor
                )
            )
            cursor += 40_000L
            events40s.add(
                com.example.data.usage.RawUsageEvent(
                    packageName = pkg,
                    className = "MainActivity",
                    kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                    timestampMs = cursor
                )
            )
            cursor += 5_000L
        }

        val result40s = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = events40s,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )
        assertEquals(30L * 40_000L, result40s.countedTotalMillis)
        assertEquals(20, result40s.countedTotalMinutes)

        // Sub-30-second apps (30 apps x 20 seconds = 600s = 10 minutes) must stay in total
        val events20s = ArrayList<com.example.data.usage.RawUsageEvent>()
        cursor = dayStart + 60_000L
        for (i in 1..30) {
            val pkg = "com.example.quick$i"
            events20s.add(
                com.example.data.usage.RawUsageEvent(
                    packageName = pkg,
                    className = "QuickActivity",
                    kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                    timestampMs = cursor
                )
            )
            cursor += 20_000L
            events20s.add(
                com.example.data.usage.RawUsageEvent(
                    packageName = pkg,
                    className = "QuickActivity",
                    kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                    timestampMs = cursor
                )
            )
            cursor += 1_000L
        }
        val result20s = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = events20s,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )
        assertEquals(30L * 20_000L, result20s.countedTotalMillis)
        assertEquals(10, result20s.countedTotalMinutes)
    }

    @Test
    fun screenTimeCalculatorHandlesDstSpringForwardAndFallBackDaysAndCountsBuildExcludingHomeAndSystemUi() {
        val nyTz = java.util.TimeZone.getTimeZone("America/New_York")

        // Spring-forward day in America/New_York: 2026-03-08 (23 hours = 82,800,000 ms)
        val springDate = IsleDate(2026, 3, 8)
        val (springStart, springEnd) = springDate.dayWindowMillis(dayStartHour = 0, timeZone = nyTz)
        assertEquals(23L * 3_600_000L, springEnd - springStart)

        // App stays open across the 2:00 AM -> 3:00 AM jump (1:30 AM EST to 3:30 AM EDT = 1 real hour)
        val springEvents = listOf(
            com.example.data.usage.RawUsageEvent(
                packageName = "com.aistudio.isle", // Build itself is counted like Digital Wellbeing
                className = "MainActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = springStart + 90L * 60_000L // 01:30 EST
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "com.aistudio.isle",
                className = "MainActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                timestampMs = springStart + 150L * 60_000L // 03:30 EDT (60 real mins later)
            ),
            // Default home launcher and SystemUI are excluded automatically
            com.example.data.usage.RawUsageEvent(
                packageName = "com.google.android.apps.nexuslauncher",
                className = "NexusLauncherActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = springStart + 150L * 60_000L
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "com.google.android.apps.nexuslauncher",
                className = "NexusLauncherActivity",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                timestampMs = springStart + 180L * 60_000L
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "com.android.systemui",
                className = "Shade",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED,
                timestampMs = springStart + 180L * 60_000L
            ),
            com.example.data.usage.RawUsageEvent(
                packageName = "com.android.systemui",
                className = "Shade",
                kind = com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED,
                timestampMs = springStart + 190L * 60_000L
            )
        )
        val springResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = springEvents,
            dayStartMs = springStart,
            windowEndMs = springEnd,
            alwaysExcludedPackages = setOf("com.android.systemui", "com.google.android.apps.nexuslauncher"),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )
        assertEquals(60L * 60_000L, springResult.countedTotalMillis)
        assertEquals(60, springResult.countedTotalMinutes)
        assertNull(springResult.durationMillisByPackage["com.google.android.apps.nexuslauncher"])
        assertNull(springResult.durationMillisByPackage["com.android.systemui"])

        // When user explicitly excludes Build in Excluded apps, Build's time is left out of total
        val excludedBuildResult = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = springEvents,
            dayStartMs = springStart,
            windowEndMs = springEnd,
            alwaysExcludedPackages = setOf("com.android.systemui", "com.google.android.apps.nexuslauncher"),
            userExcludedPackages = setOf("com.aistudio.isle"),
            closeOpenSessionsAtWindowEnd = false
        )
        assertEquals(0L, excludedBuildResult.countedTotalMillis)

        // Fall-back day in America/New_York: 2026-11-01 (25 hours = 90,000,000 ms)
        val fallDate = IsleDate(2026, 11, 1)
        val (fallStart, fallEnd) = fallDate.dayWindowMillis(dayStartHour = 0, timeZone = nyTz)
        assertEquals(25L * 3_600_000L, fallEnd - fallStart)
    }

    @Test
    fun focusSessionPolicyPersistsPausesResetsAndClaimsRewardOnceEvenAfterAppClosed() {
        val t0 = utcMillis(2026, 11, 26, 15, 0)
        val started = com.example.domain.FocusSessionPolicy.start(minutes = 25, nowWallMs = t0)
        assertTrue(started.isRunningAt(t0))
        assertTrue(started.isActiveAt(t0))
        assertEquals(25L * 60_000L, started.remainingMillisAt(t0))
        assertEquals(
            "12:30",
            com.example.domain.FocusSessionPolicy.formatRemainingTime(12L * 60_000L + 30_000L)
        )

        // Pause after 10 minutes -> 15 minutes remaining, still active/locked
        val paused = com.example.domain.FocusSessionPolicy.pause(started, nowWallMs = t0 + 10L * 60_000L)
        assertTrue(paused.isPaused)
        assertTrue(paused.isActiveAt(t0 + 12L * 60_000L))
        assertEquals(15L * 60_000L, paused.remainingMillisAt(t0 + 12L * 60_000L))

        // Resume at t0 + 20m -> ends at t0 + 35m
        val resumed = com.example.domain.FocusSessionPolicy.resume(paused, nowWallMs = t0 + 20L * 60_000L)
        assertTrue(resumed.isRunningAt(t0 + 20L * 60_000L))
        assertEquals(t0 + 35L * 60_000L, resumed.endAtMs)

        // App closed while running; reopened 5 minutes after endAtMs -> claims reward ONCE
        val (afterFirstClaim, firstMinutes) = com.example.domain.FocusSessionPolicy.claimCompletionIfDue(
            resumed,
            nowWallMs = t0 + 40L * 60_000L
        )
        assertEquals(25, firstMinutes)
        assertTrue(afterFirstClaim.rewardClaimed)
        assertEquals(false, afterFirstClaim.isActiveAt(t0 + 40L * 60_000L))

        // Second claim attempt returns null (never double-rewards)
        val (_, secondMinutes) = com.example.domain.FocusSessionPolicy.claimCompletionIfDue(
            afterFirstClaim,
            nowWallMs = t0 + 41L * 60_000L
        )
        assertNull(secondMinutes)

        // Reset ends session with no reward
        val resetState = com.example.domain.FocusSessionPolicy.reset()
        assertEquals(false, resetState.isActiveAt(t0))
        assertEquals(false, resetState.rewardClaimed)
        assertEquals(0, resetState.minutes)
    }

    @Test
    fun focusLockBouncesLauncherRecentsSettingsAndInstallerWhileAllowingCallsAndSuppressingAppLockBounce() {
        val nowWall = utcMillis(2026, 11, 26, 16, 0)
        val ownPkg = "com.aistudio.isle"
        val exempt = setOf(ownPkg, "com.google.android.dialer", "com.google.android.inputmethod.latin")

        fun eval(pkg: String, cls: String = "") = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = pkg,
            ownPackage = ownPkg,
            exemptPackages = exempt,
            focusSessionActive = true,
            vacationLock = com.example.domain.VacationLockState(),
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = nowWall,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            foregroundClassName = cls
        ).action

        // Blocked / bounced immediately during Focus Lock
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, eval("com.google.android.apps.nexuslauncher"))
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, eval("com.android.systemui", "com.android.systemui.recents.RecentsActivity"))
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, eval("com.android.settings"))
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, eval("com.google.android.packageinstaller"))
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, eval("com.instagram.android"))

        // Allowed during Focus Lock
        assertEquals(com.example.guard.GuardAction.ALLOW, eval(ownPkg))
        assertEquals(com.example.guard.GuardAction.ALLOW, eval("com.google.android.dialer"))
        assertEquals(com.example.guard.GuardAction.ALLOW, eval("com.android.emergency"))
        assertEquals(com.example.guard.GuardAction.ALLOW, eval("com.android.systemui", "StatusBar"))
        assertEquals(com.example.guard.GuardAction.ALLOW, eval("com.google.android.inputmethod.latin"))

        // AppLockController does NOT re-lock when bouncing back during Focus Lock
        val fakeStore = object : com.example.security.AppLockStore {
            private var enabled = true
            override fun isAppLockEnabled(): Boolean = enabled
            override fun setAppLockEnabled(enabled: Boolean) { this.enabled = enabled }
        }
        val controller = com.example.security.AppLockController(fakeStore)
        controller.onPromptStarted(com.example.security.PendingAuthPurpose.UNLOCK_APP, isAutoPrompt = true)
        controller.onAuthenticationSucceeded()
        assertEquals(false, controller.state.value.isLocked)

        // Focus bounce backgrounding must keep the unlocked session unlocked
        controller.onBackgrounded(isChangingConfigurations = false, suppressLockForFocusBounce = true)
        assertEquals(false, controller.state.value.isLocked)

        // Normal backgrounding (outside focus lock) still locks immediately
        controller.onBackgrounded(isChangingConfigurations = false, suppressLockForFocusBounce = false)
        assertTrue(controller.state.value.isLocked)
    }

    @Test
    fun focusSessionPolicySupportsCustomHoursUpToSixHoursAndFormatsHoursMinutesSeconds() {
        val t0 = utcMillis(2026, 11, 26, 9, 0)

        // Custom 2h 15m (135m) session
        val custom = com.example.domain.FocusSessionPolicy.start(minutes = 135, nowWallMs = t0)
        assertEquals(135, custom.minutes)
        assertEquals("2:15:00", com.example.domain.FocusSessionPolicy.formatRemainingTime(custom.remainingMillisAt(t0)))

        // Clamps above 99h 59m (5999m) cleanly
        val clampedMax = com.example.domain.FocusSessionPolicy.start(minutes = 7000, nowWallMs = t0)
        assertEquals(5999, clampedMax.minutes)
        assertEquals("99:59:00", com.example.domain.FocusSessionPolicy.formatRemainingTime(clampedMax.remainingMillisAt(t0)))

        // Under 1h still formats MM:SS
        assertEquals("12:30", com.example.domain.FocusSessionPolicy.formatRemainingTime((12 * 60 + 30) * 1_000L))
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun liveUsageEngineTickingNeverDoubleCountsAndStopsWhenPausedOrScreenOff() =
        kotlinx.coroutines.test.runTest {
            val ownPkg = "com.aistudio.isle.vxmrtk"
            val baseElapsed = 100_000L
            var screenOn = true
            var baseTotalMs = 60_000L
            var baseOwnMs = 10_000L
            var lastSweepElapsed = baseElapsed

            val clock = object : com.example.data.usage.LiveUsageClock {
                override fun elapsedRealtimeMillis(): Long = baseElapsed + testScheduler.currentTime
                override fun isScreenInteractive(): Boolean = screenOn
            }
            val reader = object : com.example.data.usage.LiveUsageSnapshotReader {
                override fun invalidateCache() = Unit
                override suspend fun readTodaySweep(forceRefresh: Boolean): com.example.data.usage.LiveUsageSweep {
                    val now = clock.elapsedRealtimeMillis()
                    if (screenOn && now > lastSweepElapsed) {
                        val delta = now - lastSweepElapsed
                        baseTotalMs += delta
                        baseOwnMs += delta
                    }
                    lastSweepElapsed = now
                    return com.example.data.usage.LiveUsageSweep(
                        totalCountedMillis = baseTotalMs,
                        durationMillisByPackage = mapOf(
                            "com.other.app" to 50_000L,
                            ownPkg to baseOwnMs
                        ),
                        activeForegroundPackages = if (screenOn) setOf(ownPkg) else emptySet(),
                        appSlices = emptyList(),
                        excludedPackages = emptySet(),
                        logicalDate = IsleDate(2026, 11, 28),
                        capturedAtElapsed = now,
                        hasUsagePermission = true
                    )
                }

                override fun rebuildAppSlices(
                    perPackageMillis: Map<String, Long>,
                    excludedPackages: Set<String>,
                    fallbackSlices: List<com.example.data.local.AppUsageSlice>
                ) = fallbackSlices
            }

            val engine = com.example.data.usage.LiveUsageEngine(
                ownPackage = ownPkg,
                reader = reader,
                clock = clock,
                scope = backgroundScope
            )

            engine.onAppResumed()
            testScheduler.runCurrent()
            assertEquals(60_000L, engine.liveUsage.value.totalMillis)
            assertEquals(10_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            // Ticks 1s..4s smoothly without double counting
            testScheduler.advanceTimeBy(1_000L); testScheduler.runCurrent()
            assertEquals(61_000L, engine.liveUsage.value.totalMillis)
            testScheduler.advanceTimeBy(3_000L); testScheduler.runCurrent()
            assertEquals(64_000L, engine.liveUsage.value.totalMillis)

            // 5s poll recomputes full day to 65_000L -> never double counts
            testScheduler.advanceTimeBy(1_000L); testScheduler.runCurrent()
            assertEquals(65_000L, engine.liveUsage.value.totalMillis)
            assertEquals(15_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            // Next tick at 6s advances to 66_000L
            testScheduler.advanceTimeBy(1_000L); testScheduler.runCurrent()
            assertEquals(66_000L, engine.liveUsage.value.totalMillis)

            // Screen turns off -> ticking stops immediately
            screenOn = false
            engine.onWindowOrScreenEvent(foregroundPackage = ownPkg, screenInteractive = false)
            testScheduler.runCurrent()
            val frozenAtScreenOff = engine.liveUsage.value.totalMillis
            assertEquals(false, engine.liveUsage.value.screenInteractive)
            testScheduler.advanceTimeBy(10_000L); testScheduler.runCurrent()
            assertEquals(frozenAtScreenOff, engine.liveUsage.value.totalMillis)

            // Turn screen back on, then pause Build -> ticking stops immediately while paused
            screenOn = true
            engine.onWindowOrScreenEvent(foregroundPackage = ownPkg, screenInteractive = true)
            testScheduler.runCurrent()
            engine.onAppPaused()
            testScheduler.runCurrent()
            val frozenAtPause = engine.liveUsage.value.totalMillis
            testScheduler.advanceTimeBy(12_000L); testScheduler.runCurrent()
            assertEquals(frozenAtPause, engine.liveUsage.value.totalMillis)
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun liveUsageEngineLaggingResumeEventAddsBuildTimeOnceNeverTwice() =
        kotlinx.coroutines.test.runTest {
            val ownPkg = "com.aistudio.isle.vxmrtk"
            val resumeElapsed = 200_000L
            var osHasFlushedResumeEvent = false

            val clock = object : com.example.data.usage.LiveUsageClock {
                override fun elapsedRealtimeMillis(): Long = resumeElapsed + testScheduler.currentTime
                override fun isScreenInteractive(): Boolean = true
            }
            val reader = object : com.example.data.usage.LiveUsageSnapshotReader {
                override fun invalidateCache() = Unit
                override suspend fun readTodaySweep(forceRefresh: Boolean): com.example.data.usage.LiveUsageSweep {
                    val now = clock.elapsedRealtimeMillis()
                    val elapsedSinceResume = (now - resumeElapsed).coerceAtLeast(0L)
                    return if (!osHasFlushedResumeEvent) {
                        // Lagging ACTIVITY_RESUMED: Build is not in activeForegroundPackages yet
                        com.example.data.usage.LiveUsageSweep(
                            totalCountedMillis = 120_000L,
                            durationMillisByPackage = mapOf("com.other.app" to 120_000L),
                            activeForegroundPackages = emptySet(),
                            appSlices = emptyList(),
                            excludedPackages = emptySet(),
                            logicalDate = IsleDate(2026, 11, 28),
                            capturedAtElapsed = now,
                            hasUsagePermission = true
                        )
                    } else {
                        // OS finally flushed ACTIVITY_RESUMED at resumeElapsed
                        com.example.data.usage.LiveUsageSweep(
                            totalCountedMillis = 120_000L + elapsedSinceResume,
                            durationMillisByPackage = mapOf(
                                "com.other.app" to 120_000L,
                                ownPkg to elapsedSinceResume
                            ),
                            activeForegroundPackages = setOf(ownPkg),
                            appSlices = emptyList(),
                            excludedPackages = emptySet(),
                            logicalDate = IsleDate(2026, 11, 28),
                            capturedAtElapsed = now,
                            hasUsagePermission = true
                        )
                    }
                }

                override fun rebuildAppSlices(
                    perPackageMillis: Map<String, Long>,
                    excludedPackages: Set<String>,
                    fallbackSlices: List<com.example.data.local.AppUsageSlice>
                ) = fallbackSlices
            }

            val engine = com.example.data.usage.LiveUsageEngine(
                ownPackage = ownPkg,
                reader = reader,
                clock = clock,
                scope = backgroundScope
            )

            engine.onAppResumed()
            testScheduler.runCurrent()
            assertEquals(120_000L, engine.liveUsage.value.totalMillis)

            // 1s and 3s later with lagging resume event: adds Build's time since onResume ONCE
            testScheduler.advanceTimeBy(1_000L); testScheduler.runCurrent()
            assertEquals(121_000L, engine.liveUsage.value.totalMillis)
            assertEquals(1_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            testScheduler.advanceTimeBy(2_000L); testScheduler.runCurrent()
            assertEquals(123_000L, engine.liveUsage.value.totalMillis)
            assertEquals(3_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            // At 5s, poll still lags -> total must be 125_000L (added once, NOT 130_000L!)
            testScheduler.advanceTimeBy(2_000L); testScheduler.runCurrent()
            assertEquals(125_000L, engine.liveUsage.value.totalMillis)
            assertEquals(5_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            // At 10s, OS flushes ACTIVITY_RESUMED -> sweep now has 130_000L with Build open.
            // Must transition seamlessly to 130_000L (never 140_000L!)
            osHasFlushedResumeEvent = true
            testScheduler.advanceTimeBy(5_000L); testScheduler.runCurrent()
            assertEquals(130_000L, engine.liveUsage.value.totalMillis)
            assertEquals(10_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            // Subsequent ticks continue smoothly from the OS snapshot
            testScheduler.advanceTimeBy(2_000L); testScheduler.runCurrent()
            assertEquals(132_000L, engine.liveUsage.value.totalMillis)
            assertEquals(12_000L, engine.liveUsage.value.perPackageMillis[ownPkg])

            engine.onAppPaused()
        }

    @Test
    fun systemDailyIgnoresMismatchedFirstTimestampMergesDuplicatesAndFallsBackWhenNotMidnight() {
        val dayStartMs = utcMillis(2026, 11, 28, 0, 0)
        val dayEndMs = utcMillis(2026, 11, 29, 0, 0)
        val yesterdayStartMs = utcMillis(2026, 11, 27, 0, 0)
        val shiftedStartMs = dayStartMs + 3_600_000L

        val buckets = listOf(
            // Yesterday's bucket -> must be ignored
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.video.app",
                firstTimeStampMs = yesterdayStartMs,
                lastTimeStampMs = dayStartMs,
                totalTimeInForegroundMs = 999_000L
            ),
            // Tomorrow's bucket -> must be ignored
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.chat.app",
                firstTimeStampMs = dayEndMs,
                lastTimeStampMs = dayEndMs + 3_600_000L,
                totalTimeInForegroundMs = 500_000L
            ),
            // Valid in-day bucket starting after midnight (e.g. OEM boot/first-launch timestamp) -> must be included
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.chat.app",
                firstTimeStampMs = shiftedStartMs,
                lastTimeStampMs = shiftedStartMs + 60_000L,
                totalTimeInForegroundMs = 30_000L
            ),
            // Distinct disjoint sub-buckets for com.video.app within today -> must be merged
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.video.app",
                firstTimeStampMs = dayStartMs,
                lastTimeStampMs = dayStartMs + 300_000L,
                totalTimeInForegroundMs = 45_000L
            ),
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.video.app",
                firstTimeStampMs = dayStartMs + 300_000L,
                lastTimeStampMs = dayStartMs + 600_000L,
                totalTimeInForegroundMs = 75_000L
            ),
            // Exact duplicate of the second com.video.app bucket -> must be deduplicated
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.video.app",
                firstTimeStampMs = dayStartMs + 300_000L,
                lastTimeStampMs = dayStartMs + 600_000L,
                totalTimeInForegroundMs = 75_000L
            ),
            // Always excluded (SystemUI)
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.android.systemui",
                firstTimeStampMs = dayStartMs,
                lastTimeStampMs = dayStartMs + 600_000L,
                totalTimeInForegroundMs = 60_000L
            ),
            // User excluded (Maps)
            com.example.data.usage.SystemDailyBucket(
                packageName = "com.maps.app",
                firstTimeStampMs = dayStartMs,
                lastTimeStampMs = dayStartMs + 600_000L,
                totalTimeInForegroundMs = 180_000L
            )
        )

        val res = com.example.data.usage.ScreenTimeCalculator.calculateFromSystemDaily(
            buckets = buckets,
            dayStartMs = dayStartMs,
            alwaysExcludedPackages = setOf("com.android.systemui"),
            userExcludedPackages = setOf("com.maps.app"),
            dayEndMs = dayEndMs
        )

        assertEquals(120_000L, res.durationMillisByPackage["com.video.app"])
        assertEquals(30_000L, res.durationMillisByPackage["com.chat.app"])
        assertEquals(180_000L, res.durationMillisByPackage["com.maps.app"])
        assertNull(res.durationMillisByPackage["com.android.systemui"])
        assertEquals(150_000L, res.countedTotalMillis)
        assertEquals(330_000L, res.allAppsTotalMillis)
        assertEquals(3, res.countedTotalMinutes) // 150s = 2.5m -> rounds once to 3m

        // SYSTEM_DAILY is valid ONLY when dayStartHour == 0 (Midnight); falls back to EVENTS otherwise
        assertEquals(
            com.example.data.usage.ScreenTimeSource.SYSTEM_DAILY,
            com.example.data.usage.ScreenTimeCalculator.effectiveSource(
                com.example.data.usage.ScreenTimeSource.SYSTEM_DAILY,
                dayStartHour = 0
            )
        )
        assertEquals(
            com.example.data.usage.ScreenTimeSource.EVENTS,
            com.example.data.usage.ScreenTimeCalculator.effectiveSource(
                com.example.data.usage.ScreenTimeSource.SYSTEM_DAILY,
                dayStartHour = 4
            )
        )
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun liveUsageEngineWindowChangesTriggerFreshReadAndPauseStopsFiveSecondPolling() =
        kotlinx.coroutines.test.runTest {
            val ownPkg = "com.aistudio.isle.vxmrtk"
            var invalidateCount = 0
            var readCount = 0
            var lastForceRefresh = false
            val eventsOrder = mutableListOf<String>()
            var interactive = true

            val clock = object : com.example.data.usage.LiveUsageClock {
                override fun elapsedRealtimeMillis(): Long = 50_000L + testScheduler.currentTime
                override fun isScreenInteractive(): Boolean = interactive
            }
            val reader = object : com.example.data.usage.LiveUsageSnapshotReader {
                override fun invalidateCache() {
                    invalidateCount += 1
                    eventsOrder.add("invalidate")
                }

                override suspend fun readTodaySweep(forceRefresh: Boolean): com.example.data.usage.LiveUsageSweep {
                    readCount += 1
                    lastForceRefresh = forceRefresh
                    eventsOrder.add("read")
                    return com.example.data.usage.LiveUsageSweep(
                        totalCountedMillis = readCount * 10_000L,
                        durationMillisByPackage = mapOf("com.instagram.android" to readCount * 10_000L),
                        activeForegroundPackages = emptySet(),
                        appSlices = emptyList(),
                        excludedPackages = emptySet(),
                        logicalDate = IsleDate(2026, 11, 28),
                        capturedAtElapsed = clock.elapsedRealtimeMillis(),
                        hasUsagePermission = true
                    )
                }

                override fun rebuildAppSlices(
                    perPackageMillis: Map<String, Long>,
                    excludedPackages: Set<String>,
                    fallbackSlices: List<com.example.data.local.AppUsageSlice>
                ) = fallbackSlices
            }

            val engine = com.example.data.usage.LiveUsageEngine(
                ownPackage = ownPkg,
                reader = reader,
                clock = clock,
                scope = backgroundScope
            )

            // Resume triggers an immediate fresh read and starts 5-second polling
            engine.onAppResumed()
            testScheduler.runCurrent()
            assertEquals(1, readCount)
            assertEquals(1, invalidateCount)
            assertTrue(lastForceRefresh)

            // Advance 10 seconds -> exactly 2 more 5-second polls (total 3 reads)
            testScheduler.advanceTimeBy(10_000L)
            testScheduler.runCurrent()
            assertEquals(3, readCount)

            // Pause immediately stops all 5-second polling
            engine.onAppPaused()
            testScheduler.runCurrent()
            val readsAtPause = readCount
            testScheduler.advanceTimeBy(30_000L)
            testScheduler.runCurrent()
            assertEquals(readsAtPause, readCount)

            // Window change invalidates cache FIRST and triggers a fresh read
            eventsOrder.clear()
            engine.onWindowOrScreenEvent(
                foregroundPackage = "com.instagram.android",
                screenInteractive = true
            )
            testScheduler.runCurrent()
            assertEquals(readsAtPause + 1, readCount)
            assertEquals(listOf("invalidate", "read"), eventsOrder)
            assertEquals("com.instagram.android", engine.liveUsage.value.foregroundPackage)
            assertEquals(readCount * 10_000L, engine.liveUsage.value.totalMillis)

            // Screen-off event also invalidates cache first and refreshes
            eventsOrder.clear()
            interactive = false
            engine.onWindowOrScreenEvent(
                foregroundPackage = "com.instagram.android",
                screenInteractive = false
            )
            testScheduler.runCurrent()
            assertEquals(readsAtPause + 2, readCount)
            assertEquals(listOf("invalidate", "read"), eventsOrder)
            assertEquals(false, engine.liveUsage.value.screenInteractive)
        }

    @Test
    fun screenTimeCalculatorVisibleModeStaysOpenAcrossPauseUntilStopped() {
        val dayStart = utcMillis(2026, 11, 28, 0, 0)
        val dayEnd = utcMillis(2026, 11, 29, 0, 0)
        val events = listOf(
            com.example.data.usage.RawUsageEvent("com.reader.app", "Main", com.example.data.usage.UsageEventKind.ACTIVITY_RESUMED, dayStart + 10_000L),
            com.example.data.usage.RawUsageEvent("com.reader.app", "Main", com.example.data.usage.UsageEventKind.ACTIVITY_PAUSED, dayStart + 40_000L),
            com.example.data.usage.RawUsageEvent("com.reader.app", "Main", com.example.data.usage.UsageEventKind.ACTIVITY_STOPPED, dayStart + 90_000L)
        )

        val fg = com.example.data.usage.ScreenTimeCalculator.calculate(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )
        val visible = com.example.data.usage.ScreenTimeCalculator.calculateVisible(
            events = events,
            dayStartMs = dayStart,
            windowEndMs = dayEnd,
            alwaysExcludedPackages = emptySet(),
            userExcludedPackages = emptySet(),
            closeOpenSessionsAtWindowEnd = false
        )

        assertEquals(30_000L, fg.durationMillisByPackage["com.reader.app"])
        assertEquals(80_000L, visible.durationMillisByPackage["com.reader.app"])
    }

    @Test
    fun focusSessionPolicySanitizesAndPreservesCustomSessionNameWithoutFreeSession() {
        val now = 1_000_000L
        val started = com.example.domain.FocusSessionPolicy.start(
            minutes = 30,
            nowWallMs = now,
            sessionName = "   Deep   Math   Study   "
        )
        assertEquals("Deep Math Study", started.sessionName)
        assertTrue(started.isRunningAt(now + 1_000L))

        val (completed, claimed) = com.example.domain.FocusSessionPolicy.claimCompletionIfDue(
            current = started,
            nowWallMs = started.endAtMs
        )
        assertEquals(30, claimed)
        assertEquals("Deep Math Study", completed.sessionName)

        // Blank session name stays empty (never defaults to "Free session")
        val blank = com.example.domain.FocusSessionPolicy.start(25, now, "   ")
        assertEquals("", blank.sessionName)

        // Overlong custom name is capped cleanly
        val longName = "A".repeat(80)
        assertEquals(
            com.example.domain.FocusSessionPolicy.MAX_SESSION_NAME_LENGTH,
            com.example.domain.FocusSessionPolicy.sanitizeSessionName(longName).length
        )
    }

    @Test
    fun appLockControllerStopFocusSessionAuthDoesNotMutateAppLockSetting() {
        val fakeStore = object : com.example.security.AppLockStore {
            var enabled = false
            override fun isAppLockEnabled(): Boolean = enabled
            override fun setAppLockEnabled(enabled: Boolean) {
                this.enabled = enabled
            }
        }
        val controller = com.example.security.AppLockController(fakeStore)

        // Start risk-stop biometric prompt while App Lock itself is disabled
        controller.onPromptStarted(
            purpose = com.example.security.PendingAuthPurpose.STOP_FOCUS_SESSION,
            isAutoPrompt = false
        )
        assertTrue(controller.state.value.isPromptInFlight)
        assertEquals(
            com.example.security.PendingAuthPurpose.STOP_FOCUS_SESSION,
            controller.state.value.pendingPurpose
        )

        // Cancelled verification clears prompt cleanly and never toggles App Lock
        controller.onAuthenticationError(androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED)
        assertFalse(controller.state.value.isPromptInFlight)
        assertEquals(com.example.security.PendingAuthPurpose.NONE, controller.state.value.pendingPurpose)
        assertFalse(fakeStore.enabled)

        // Successful verification returns STOP_FOCUS_SESSION and leaves App Lock untouched
        controller.onPromptStarted(
            purpose = com.example.security.PendingAuthPurpose.STOP_FOCUS_SESSION,
            isAutoPrompt = false
        )
        val completedPurpose = controller.onAuthenticationSucceeded()
        assertEquals(com.example.security.PendingAuthPurpose.STOP_FOCUS_SESSION, completedPurpose)
        assertFalse(controller.state.value.isPromptInFlight)
        assertFalse(fakeStore.enabled)
    }

    @Test
    fun limitGuardPolicyAllowsSystemCredentialPromptDuringActiveFocusLock() {
        val ownPkg = "com.aistudio.isle.vxmrtk"
        val credDecision = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = "com.android.settings",
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = true,
            vacationLock = com.example.domain.VacationLockState(),
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = 10_000L,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            foregroundClassName = "com.android.settings.password.ConfirmDeviceCredentialActivity"
        )
        assertEquals(com.example.guard.GuardAction.ALLOW, credDecision.action)

        // Regular Settings screen is still bounced during active focus lock
        val settingsDecision = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = "com.android.settings",
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = true,
            vacationLock = com.example.domain.VacationLockState(),
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = 10_000L,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            foregroundClassName = "com.android.settings.Settings"
        )
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, settingsDecision.action)
    }

    @Test
    fun expressStatsCalculatorConsistencyDeltaAndOverviewMetrics() {
        val today = IsleDate(2026, 11, 27)
        // Previous 7-day window (Nov 14..20): 2 under goal out of 4 tracked = 50%
        // Current 7-day window (Nov 21..27): 1 under goal out of 4 tracked = 25% -> delta = -25
        val records = listOf(
            // Earlier year record to verify All time > This year
            DailyUsageEntity("2025-12-30", 60, 180, 100, 10, isUnderGoal = true, isVacation = false, isFinalized = true),
            // Previous 7d window
            DailyUsageEntity("2026-11-15", 90, 180, 90, 10, isUnderGoal = true, isVacation = false, isFinalized = true),
            DailyUsageEntity("2026-11-16", 100, 180, 80, 10, isUnderGoal = true, isVacation = false, isFinalized = true),
            DailyUsageEntity("2026-11-17", 210, 180, 0, 0, isUnderGoal = false, isVacation = false, isFinalized = true),
            DailyUsageEntity("2026-11-18", 220, 180, 0, 0, isUnderGoal = false, isVacation = false, isFinalized = true),
            // Current 7d window
            DailyUsageEntity("2026-11-24", 200, 180, 0, 0, isUnderGoal = false, isVacation = false, isFinalized = true),
            DailyUsageEntity("2026-11-25", 200, 180, 0, 0, isUnderGoal = false, isVacation = false, isFinalized = true),
            DailyUsageEntity("2026-11-26", 120, 180, 60, 10, isUnderGoal = true, isVacation = false, isFinalized = true), // perfect day (<=75% of 180)
            DailyUsageEntity("2026-11-27", 190, 180, 0, 0, isUnderGoal = false, isVacation = false, isFinalized = false)
        )

        val cmp = com.example.domain.ExpressStatsCalculator.computeConsistencyComparison(
            records = records,
            year = 2026,
            today = today,
            windowDays = 7
        )
        // Current 7d window (Nov 21..27) excludes unfinished Nov 27: 1 under goal out of 3 finalized = 33%
        assertTrue(cmp.hasPreviousData)
        assertEquals(33, cmp.currentPercent)
        assertEquals(50, cmp.previousPercent)
        assertEquals(-17, cmp.deltaPercent)

        val overview = com.example.domain.ExpressStatsCalculator.computeOverviewMetrics(
            records = records,
            selectedYear = 2026,
            today = today,
            weekStartsMonday = false,
            last12MonthsMode = false,
            vacationActiveToday = false
        )
        assertEquals(1, overview.thisWeek)
        assertEquals(3, overview.thisMonth)
        assertEquals(3, overview.thisYear)
        assertEquals(4, overview.allTime)
        assertEquals(1, overview.currentStreak)
        assertEquals(2, overview.bestStreak)
        assertEquals(1, overview.perfectDayStreak)
        assertEquals(3, overview.completions)
        assertEquals(3, overview.perfectDays)
        assertEquals(7, overview.activeDays)
        assertEquals(43, overview.completionRate)
        assertEquals(11, overview.bestMonthNumber)
    }

    @Test
    fun expressStatsCalculatorActivityAndFocusMetricsAndPeriodCharts() {
        val today = IsleDate(2026, 11, 27) // Friday
        val records = listOf(
            DailyUsageEntity("2026-11-26", 90, 180, 90, 10, isUnderGoal = true, isVacation = false, isFinalized = true),  // Thu
            DailyUsageEntity("2026-11-27", 80, 180, 100, 10, isUnderGoal = true, isVacation = false, isFinalized = false) // Fri
        )
        val sessions = listOf(
            // Previous week session (Nov 19, 60 min)
            com.example.data.local.FocusSessionEntity(
                id = 1,
                sessionName = "Study",
                dateIso = "2026-11-19",
                startedAtMs = utcMillis(2026, 11, 19, 9, 0),
                endedAtMs = utcMillis(2026, 11, 19, 10, 0),
                plannedSeconds = 3600,
                durationSeconds = 3600,
                completed = true
            ),
            // Current week session yesterday (Nov 26, 30 min)
            com.example.data.local.FocusSessionEntity(
                id = 2,
                sessionName = "Deep work",
                dateIso = "2026-11-26",
                startedAtMs = utcMillis(2026, 11, 26, 14, 0),
                endedAtMs = utcMillis(2026, 11, 26, 14, 30),
                plannedSeconds = 1800,
                durationSeconds = 1800,
                completed = true
            ),
            // Current week session today (Nov 27, 15 min)
            com.example.data.local.FocusSessionEntity(
                id = 3,
                sessionName = "",
                dateIso = "2026-11-27",
                startedAtMs = utcMillis(2026, 11, 27, 19, 0),
                endedAtMs = utcMillis(2026, 11, 27, 19, 15),
                plannedSeconds = 1500,
                durationSeconds = 900,
                completed = false
            )
        )

        val activity = com.example.domain.ExpressStatsCalculator.computeActivityMetrics(
            records = records,
            focusSessions = sessions,
            selectedYear = 2026,
            today = today,
            weekStartsMonday = false
        )
        // Nov 26 (Thu) finalized is counted; Nov 27 (Fri) is in-progress so excluded until finalized
        assertEquals(1, activity.monthlyCompletions[10]) // November = index 10
        assertEquals(1, activity.weekdayCompletions[4])  // Thu when Sunday-first
        assertEquals(0, activity.weekdayCompletions[5])  // Fri not finalized yet
        assertEquals(90, activity.streakEvolution.size)
        assertEquals(1, activity.streakEvolution.last().streak)
        assertEquals(3, activity.totalTimedEvents)

        val focus = com.example.domain.ExpressStatsCalculator.computeFocusStats(
            sessions = sessions,
            today = today,
            weekStartsMonday = false
        )
        assertEquals(6300, focus.totalSeconds)
        assertEquals(900, focus.todaySeconds)
        assertEquals(3, focus.sessionCount)
        assertEquals(2100, focus.averageSeconds)
        assertEquals(2700, focus.weekSeconds)
        assertEquals(6300, focus.monthSeconds)
        assertEquals(2, focus.focusStreakDays)

        val weekChart = com.example.domain.ExpressStatsCalculator.computeFocusPeriodChart(
            sessions = sessions,
            range = com.example.domain.FocusChartRange.WEEK,
            periodOffset = 0,
            today = today,
            weekStartsMonday = false
        )
        assertEquals(7, weekChart.bars.size)
        assertEquals(2700, weekChart.totalSeconds)
        assertEquals(2, weekChart.sessionCount)
        assertEquals(3600, weekChart.previousPeriodTotalSeconds)
        assertEquals(-25, weekChart.deltaPercentVsPrevious)

        // Formatting checks
        assertEquals("0s", com.example.domain.ExpressStatsCalculator.formatFocusSeconds(0))
        assertEquals("45s", com.example.domain.ExpressStatsCalculator.formatFocusSeconds(45))
        assertEquals("23m", com.example.domain.ExpressStatsCalculator.formatFocusSeconds(23 * 60))
        assertEquals("7h 23m", com.example.domain.ExpressStatsCalculator.formatFocusSeconds(7 * 3600 + 23 * 60))
        assertEquals("1h", com.example.domain.ExpressStatsCalculator.formatFocusSeconds(3600))
    }

    @Test
    fun classicStatsTopAppsBreakdownAndFullMonthNameWorkAccurately() {
        val today = IsleDate(2026, 11, 29)
        fun slice(name: String, mins: Int, excluded: Boolean = false) = com.example.data.local.AppUsageSlice(
            packageName = "pkg.${name.lowercase()}",
            appLabel = name,
            category = com.example.data.local.AppCategory.OTHER,
            minutes = mins,
            isExcluded = excluded
        )
        val records = listOf(
            DailyUsageEntity(
                dateIso = "2026-11-27",
                screenTimeMinutes = 120,
                goalMinutes = 180,
                energyRemaining = 33,
                coinsEarned = 10,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = true,
                topAppsSummary = com.example.data.local.TopAppsCodec.encode(
                    listOf(slice("YouTube", 60), slice("Instagram", 40), slice("Reddit", 20))
                )
            ),
            DailyUsageEntity(
                dateIso = "2026-11-28",
                screenTimeMinutes = 80,
                goalMinutes = 180,
                energyRemaining = 55,
                coinsEarned = 12,
                isUnderGoal = true,
                isVacation = false,
                isFinalized = true,
                topAppsSummary = com.example.data.local.TopAppsCodec.encode(
                    listOf(slice("YouTube", 50), slice("Spotify", 30))
                )
            ),
            // Different year should be ignored when viewing 2026
            DailyUsageEntity(
                dateIso = "2025-11-28",
                screenTimeMinutes = 200,
                goalMinutes = 180,
                energyRemaining = 0,
                coinsEarned = 0,
                isUnderGoal = false,
                isVacation = false,
                isFinalized = true,
                topAppsSummary = com.example.data.local.TopAppsCodec.encode(
                    listOf(slice("TikTok", 200))
                )
            )
        )
        // Today's live apps (not yet in records) should merge in, excluding isExcluded apps
        val todayApps = listOf(
            slice("Instagram", 30, excluded = false),
            slice("ExcludedApp", 999, excluded = true)
        )

        val breakdown = com.example.domain.ExpressStatsCalculator.computeTopAppsBreakdown(
            records = records,
            todayApps = todayApps,
            selectedYear = 2026,
            today = today,
            maxSlices = 3
        )
        // Expected totals: YouTube=110, Instagram=70, Spotify=30, Reddit=20 -> top 3 sum = 210
        assertEquals(3, breakdown.size)
        assertEquals("YouTube", breakdown[0].label)
        assertEquals(110, breakdown[0].totalMinutes)
        assertEquals(52, breakdown[0].percent)
        assertEquals("Instagram", breakdown[1].label)
        assertEquals(70, breakdown[1].totalMinutes)
        assertEquals(33, breakdown[1].percent)
        assertEquals("Spotify", breakdown[2].label)
        assertEquals(30, breakdown[2].totalMinutes)
        assertEquals(14, breakdown[2].percent)

        assertEquals(
            "November",
            com.example.domain.ExpressStatsCalculator.formatFullMonthName(11, java.util.Locale.ENGLISH)
        )
        assertEquals(
            "January",
            com.example.domain.ExpressStatsCalculator.formatFullMonthName(1, java.util.Locale.ENGLISH)
        )
    }

    @Test
    fun focusTimerRewardStartsAtFourHoursWithFiveCoinsAndTenEnergy() {
        // Below 4 hours (240 minutes): zero rewards
        for (mins in listOf(0, 1, 25, 60, 180, 239)) {
            val r = com.example.domain.FocusSessionPolicy.calculateReward(mins)
            assertEquals("Expected 0 coins for $mins min", 0, r.coins)
            assertEquals("Expected 0 energy for $mins min", 0, r.energy)
            assertFalse("Expected hasReward=false for $mins min", r.hasReward)
        }

        // Exactly 4 hours (240 minutes): 5 coins and 10 energy
        val fourHours = com.example.domain.FocusSessionPolicy.calculateReward(240)
        assertEquals(5, fourHours.coins)
        assertEquals(10, fourHours.energy)
        assertTrue(fourHours.hasReward)

        // Longer sessions (up to 6h max) scale proportionally
        val fiveHours = com.example.domain.FocusSessionPolicy.calculateReward(300)
        assertEquals(6, fiveHours.coins)
        assertEquals(12, fiveHours.energy)

        val sixHours = com.example.domain.FocusSessionPolicy.calculateReward(360)
        assertEquals(7, sixHours.coins)
        assertEquals(15, sixHours.energy)

        // Values above MAX_FOCUS_MINUTES clamp cleanly to max
        val overMax = com.example.domain.FocusSessionPolicy.calculateReward(600)
        assertEquals(sixHours, overMax)
    }

    @Test
    fun islandAtmosphereUnifiesSkyHorizonAndWaterFogAcrossAllStates() {
        for (tod in com.example.domain.TimeOfDay.entries) {
            for (weather in com.example.domain.WeatherState.entries) {
                val atmo = com.example.ui.island.voxel.VoxelAtmospherePalette.resolve(tod, weather)
                assertEquals(
                    "skyHorizon must match fogColor for $tod / $weather so sky and water blend seamlessly",
                    atmo.skyHorizon,
                    atmo.fogColor
                )
            }
        }
    }

    @Test
    fun blockedAppPolicyAlwaysBlocksUnlessExemptOrFocusLocked() {
        val ownPkg = "com.aistudio.isle"
        val targetPkg = "com.android.chrome"
        val idleVacation = com.example.domain.VacationLockState()

        // Completely blocked app is blocked immediately even with 0ms usage and no daily limit
        val blockedEval = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = targetPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = idleVacation,
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = 10_000L,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            isAppBlocked = true
        )
        assertEquals(com.example.guard.GuardAction.BLOCK_APP_PERMANENT, blockedEval.action)

        // Focus lock still takes precedence over blocked app
        val focusEval = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = targetPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = true,
            vacationLock = idleVacation,
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = 10_000L,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            isAppBlocked = true
        )
        assertEquals(com.example.guard.GuardAction.BOUNCE_FOCUS_LOCK, focusEval.action)

        // Build itself and system dialer are never blocked even if flagged
        val ownEval = com.example.guard.LimitGuardPolicy.evaluateForegroundApp(
            foregroundPackage = ownPkg,
            ownPackage = ownPkg,
            exemptPackages = emptySet(),
            focusSessionActive = false,
            vacationLock = idleVacation,
            limitMinutesForPackage = null,
            usedMillisToday = 0L,
            nowWallMs = 10_000L,
            nowElapsedMs = 10_000L,
            currentBootCount = 1,
            isAppBlocked = true
        )
        assertEquals(com.example.guard.GuardAction.ALLOW, ownEval.action)

        assertEquals(com.example.guard.ShieldMode.APP_BLOCKED, com.example.guard.ShieldMode.fromExtra("APP_BLOCKED"))
        assertEquals(com.example.guard.ShieldMode.DAILY_LIMIT, com.example.guard.ShieldMode.fromExtra("DAILY_LIMIT"))
        assertEquals(com.example.guard.ShieldMode.DAILY_LIMIT, com.example.guard.ShieldMode.fromExtra(null))
    }
}

