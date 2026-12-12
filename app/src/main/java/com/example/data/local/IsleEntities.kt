package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class AppCategory {
    ALL,
    SOCIAL,
    VIDEO,
    GAMES,
    AUDIO,
    PRODUCTIVITY,
    NEWS,
    MAPS,
    OTHER
}

/**
 * Persists daily screen time totals permanently in Room so history outlives
 * Android UsageStatsManager's rolling retention window.
 */
@Entity(tableName = "daily_usage")
data class DailyUsageEntity(
    @PrimaryKey val dateIso: String,
    val screenTimeMinutes: Int,
    val goalMinutes: Int,
    val energyRemaining: Int,
    val coinsEarned: Int,
    val isUnderGoal: Boolean,
    val isVacation: Boolean,
    val isFinalized: Boolean,
    val topAppsSummary: String = "" // Encoded as "AppName|minutes;AppName|minutes"
)

@Entity(tableName = "excluded_apps")
data class ExcludedAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String
)

/**
 * Stores user-defined per-app daily screen-time limits (added in Room DB v3).
 */
@Entity(tableName = "app_limits")
data class AppLimitEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val limitMinutes: Int
)

/**
 * Stores user-selected apps that are completely blocked (added in Room DB v8).
 */
@Entity(tableName = "blocked_apps")
data class BlockedAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String
)

/**
 * Persists every terrain tile and placed object on the 16x16 isometric island (added in Room DB v4).
 */
@Entity(
    tableName = "placed_pieces",
    indices = [Index(value = ["gx", "gy", "layer"], unique = true)]
)
data class PlacedPieceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val itemId: String,
    val layer: String, // "TERRAIN" or "OBJECT"
    val gx: Int,
    val gy: Int,
    val footprintW: Int = 1,
    val footprintH: Int = 1,
    val flipped: Boolean = false,
    val isStarter: Boolean = false,
    val coinCostPaid: Int = 0
)

/**
 * Stores user-planned offline focus blocks or daily routines shown on the Plan calendar (added in Room DB v5).
 * startMinutesOfDay == -1 indicates an "Anytime" routine; 0..1439 indicates a scheduled time-of-day block.
 */
@Entity(tableName = "planned_blocks")
data class PlannedBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val dateIso: String = "",
    val startMinutesOfDay: Int = -1,
    val durationMinutes: Int = 60,
    val categoryName: String = AppCategory.PRODUCTIVITY.name,
    val completedDatesCsv: String = ""
) {
    fun isCompletedOn(iso: String): Boolean {
        if (completedDatesCsv.isBlank()) return false
        return completedDatesCsv.split(",").any { it == iso }
    }

    fun toggledForDate(iso: String): PlannedBlockEntity {
        val current = completedDatesCsv.split(",").filter { it.isNotBlank() }.toMutableSet()
        if (iso in current) current.remove(iso) else current.add(iso)
        return copy(completedDatesCsv = current.sorted().joinToString(","))
    }
}

/**
 * Stores real completed or early-stopped focus timer sessions locally in Room (added in Room DB v6).
 */
@Entity(
    tableName = "focus_sessions",
    indices = [Index(value = ["dateIso"]), Index(value = ["endedAtMs"])]
)
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionName: String = "",
    val dateIso: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val plannedSeconds: Int,
    val durationSeconds: Int,
    val completed: Boolean = true
)

enum class NoteType {
    NOTE,
    PLANNED,
    COMPLETED;

    companion object {
        fun fromStored(raw: String): NoteType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOTE
    }
}

/**
 * Stores a day-specific "Thought of the day" keyed by ISO date (added in Room DB v7).
 */
@Entity(tableName = "daily_thoughts")
data class DailyThoughtEntity(
    @PrimaryKey val dateIso: String,
    val content: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Stores normal user notes with type (Note / Planned / Completed), optional attached local photos,
 * and optional time-of-day (added in Room DB v7).
 */
@Entity(
    tableName = "user_notes",
    indices = [Index(value = ["createdAtMs"]), Index(value = ["dateIso"])]
)
data class UserNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String = NoteType.NOTE.name,
    val content: String,
    val photoPathsEncoded: String = "",
    val timeMinutesOfDay: Int = -1, // -1 = none; 0..1439 = hour * 60 + minute
    val dateIso: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val noteType: NoteType
        get() = NoteType.fromStored(type)

    fun photoPaths(): List<String> =
        if (photoPathsEncoded.isBlank()) emptyList()
        else photoPathsEncoded.split(PHOTO_PATH_DELIMITER).map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val MAX_CONTENT_LENGTH = 500
        const val MAX_PHOTOS_PER_NOTE = 4
        const val PHOTO_PATH_DELIMITER = "|"

        fun encodePhotoPaths(paths: List<String>): String =
            paths.map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_PHOTOS_PER_NOTE)
                .joinToString(PHOTO_PATH_DELIMITER)
    }
}

/**
 * Stores user-configured offline custom notifications (Time-Based and Screen-Time-Based) in Room (added in Room DB v9).
 * Duplicate triggers within the same logical day/schedule slot are prevented via [lastTriggeredDateIso].
 */
@Entity(
    tableName = "custom_notifications",
    indices = [Index(value = ["type"]), Index(value = ["isEnabled"])]
)
data class CustomNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val message: String,
    val type: String, // "TIME_BASED" or "SCREEN_TIME_BASED"
    val isEnabled: Boolean = true,
    val hourOfDay: Int = 9, // 0..23 for TIME_BASED
    val minute: Int = 0, // 0..59 for TIME_BASED
    val repeatMode: String = "DAILY", // "ONCE", "DAILY", or "WEEKDAYS"
    val weekdaysMask: Int = 0, // Bitmask Mon=(1<<0)..Sun=(1<<6)
    val thresholdMinutes: Int = 60, // Accumulated daily screen-time minutes for SCREEN_TIME_BASED
    val lastTriggeredDateIso: String = "", // Logical/calendar date ISO of last delivered notification
    val lastTriggeredAtMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Stores user-approved educational/productive YouTube channels for Focused Content (added in Room DB v10).
 */
@Entity(
    tableName = "focused_youtube_channels",
    indices = [Index(value = ["channelIdentifier"], unique = true)]
)
data class FocusedYouTubeChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val channelIdentifier: String,
    val identifierType: String,
    val displayName: String,
    val channelUrl: String,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val identifierTypeEnum: com.example.domain.focused.YouTubeIdentifierType
        get() = com.example.domain.focused.YouTubeIdentifierType.fromStored(identifierType)
}

/**
 * Stores Browser Focus allowlist and blocklist website domains in Room (added in Room DB v10).
 */
@Entity(
    tableName = "focused_websites",
    indices = [Index(value = ["domain", "listType"], unique = true), Index(value = ["listType"])]
)
data class FocusedWebsiteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val domain: String,
    val listType: String, // "ALLOWLIST" or "BLOCKLIST"
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val listTypeEnum: com.example.domain.focused.WebsiteListType
        get() = com.example.domain.focused.WebsiteListType.fromStored(listType)
}


data class AppUsageSlice(
    val packageName: String,
    val appLabel: String,
    val minutes: Int,
    val isExcluded: Boolean,
    val isSuggestedEssential: Boolean = false,
    val category: AppCategory = AppCategory.OTHER,
    val dominantColorArgb: Long = 0xFF2ECC71L
)

object TopAppsCodec {
    fun encode(items: List<AppUsageSlice>): String {
        return items
            .filter { !it.isExcluded && it.minutes > 0 }
            .sortedByDescending { it.minutes }
            .take(6)
            .joinToString(";") { slice ->
                val cleanName = slice.appLabel.replace("|", " ").replace(";", " ").trim()
                "$cleanName|${slice.minutes}"
            }
    }

    fun decode(encoded: String): List<Pair<String, Int>> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(";").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size != 2) return@mapNotNull null
            val mins = parts[1].toIntOrNull() ?: return@mapNotNull null
            parts[0] to mins
        }
    }
}
