package com.example.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class WeatherState {
    SUNNY,
    BREEZY,
    MISTY,
    CLOUDY,
    VACATION
}

enum class TimeOfDay {
    DAWN,
    DAY,
    DUSK,
    NIGHT
}

enum class TimeOfDayOverride {
    AUTO,
    DAWN,
    DAY,
    DUSK,
    NIGHT
}

object IslandEconomy {
    const val STARTING_DAILY_ENERGY = 100
    const val BASE_COINS_UNDER_GOAL = 10
    const val STREAK_BONUS_PER_DAY = 2
    const val MAX_STREAK_BONUS = 20

    const val PIECES_PER_LEVEL = 10
    const val MAX_EXPANSION_RING = 6
    const val FIRST_EXPANSION_COINS = 40
    const val FIRST_EXPANSION_ENERGY = 15
    const val EXPANSION_COIN_STEP = 30
    const val EXPANSION_ENERGY_STEP = 10

    /**
     * Energy starts at 100 each morning and drops linearly as screen time increases, reaching 0 at the goal.
     */
    fun calculateDailyEnergy(usedMinutes: Int, goalMinutes: Int): Int {
        if (goalMinutes <= 0) return 0
        val ratio = usedMinutes.toFloat() / goalMinutes.toFloat()
        val remaining = ((1f - ratio) * STARTING_DAILY_ENERGY).roundToInt()
        return remaining.coerceIn(0, STARTING_DAILY_ENERGY)
    }

    /**
     * Coins: +10 per day under goal, plus a calm streak bonus (+2 per day in streak, capped at +20).
     */
    fun calculateCoinsForUnderGoal(streakAfterDay: Int): Int {
        val streakBonus = min(max(0, streakAfterDay - 1) * STREAK_BONUS_PER_DAY, MAX_STREAK_BONUS)
        return BASE_COINS_UNDER_GOAL + streakBonus
    }

    /**
     * Island level = pieces built / 10.
     */
    fun calculateIslandLevel(piecesBuilt: Int): Int =
        piecesBuilt.coerceAtLeast(0) / PIECES_PER_LEVEL

    /**
     * Erase refunds 50% of coins (integer floor) and 0 energy.
     */
    fun calculateEraseCoinRefund(coinCostPaid: Int): Int =
        (coinCostPaid.coerceAtLeast(0)) / 2

    /**
     * "Expand island" buys the next ring of land: 40c/15e, then +30c/+10e each time.
     * Ring 1 unlocks at level 1, ring 2 at level 2, ..., ring 6 at level 6.
     */
    fun nextExpansionCost(currentRing: Int): ExpansionSpec? {
        val nextRing = currentRing + 1
        if (nextRing > MAX_EXPANSION_RING) return null
        val index = (nextRing - 1).coerceAtLeast(0)
        return ExpansionSpec(
            ringIndex = nextRing,
            coinCost = FIRST_EXPANSION_COINS + index * EXPANSION_COIN_STEP,
            energyCost = FIRST_EXPANSION_ENERGY + index * EXPANSION_ENERGY_STEP,
            requiredLevel = nextRing
        )
    }

    fun resolveWeather(
        usedMinutes: Int,
        goalMinutes: Int,
        isVacation: Boolean
    ): WeatherState {
        if (isVacation) return WeatherState.VACATION
        if (goalMinutes <= 0) return WeatherState.CLOUDY
        val ratio = usedMinutes.toFloat() / goalMinutes.toFloat()
        return when {
            ratio <= 0.50f -> WeatherState.SUNNY
            ratio <= 0.85f -> WeatherState.BREEZY
            ratio <= 1.00f -> WeatherState.MISTY
            else -> WeatherState.CLOUDY
        }
    }

    fun resolveTimeOfDay(override: TimeOfDayOverride, hour: Int = IsleDate.currentHourOfDay()): TimeOfDay {
        return when (override) {
            TimeOfDayOverride.DAWN -> TimeOfDay.DAWN
            TimeOfDayOverride.DAY -> TimeOfDay.DAY
            TimeOfDayOverride.DUSK -> TimeOfDay.DUSK
            TimeOfDayOverride.NIGHT -> TimeOfDay.NIGHT
            TimeOfDayOverride.AUTO -> when (hour) {
                in 5..7 -> TimeOfDay.DAWN
                in 8..16 -> TimeOfDay.DAY
                in 17..19 -> TimeOfDay.DUSK
                else -> TimeOfDay.NIGHT
            }
        }
    }
}

data class ExpansionSpec(
    val ringIndex: Int,
    val coinCost: Int,
    val energyCost: Int,
    val requiredLevel: Int
)
