package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DailyUsageEntity::class,
        ExcludedAppEntity::class,
        AppLimitEntity::class,
        BlockedAppEntity::class,
        PlacedPieceEntity::class,
        PlannedBlockEntity::class,
        FocusSessionEntity::class,
        DailyThoughtEntity::class,
        UserNoteEntity::class,
        CustomNotificationEntity::class,
        FocusedYouTubeChannelEntity::class,
        FocusedWebsiteEntity::class,
        UsageSessionEntity::class,
        ScreenIntervalEntity::class,
        UsageSyncStateEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class IsleDatabase : RoomDatabase() {
    abstract fun isleDao(): IsleDao
    abstract fun usageLedgerDao(): UsageLedgerDao

    companion object {
        @Volatile
        private var INSTANCE: IsleDatabase? = null

        /**
         * Non-destructive migration from v1 (composite PK dateIso+isDemo) to v2 (single PK dateIso).
         * Preserves all non-demo historical daily_usage rows and excluded_apps.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_usage_v2` (
                        `dateIso` TEXT NOT NULL,
                        `screenTimeMinutes` INTEGER NOT NULL,
                        `goalMinutes` INTEGER NOT NULL,
                        `energyRemaining` INTEGER NOT NULL,
                        `coinsEarned` INTEGER NOT NULL,
                        `isUnderGoal` INTEGER NOT NULL,
                        `isVacation` INTEGER NOT NULL,
                        `isFinalized` INTEGER NOT NULL,
                        `topAppsSummary` TEXT NOT NULL,
                        PRIMARY KEY(`dateIso`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `daily_usage_v2` (
                        `dateIso`, `screenTimeMinutes`, `goalMinutes`, `energyRemaining`,
                        `coinsEarned`, `isUnderGoal`, `isVacation`, `isFinalized`, `topAppsSummary`
                    )
                    SELECT `dateIso`, `screenTimeMinutes`, `goalMinutes`, `energyRemaining`,
                           `coinsEarned`, `isUnderGoal`, `isVacation`, `isFinalized`, `topAppsSummary`
                    FROM `daily_usage`
                    WHERE `isDemo` = 0
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `daily_usage`")
                db.execSQL("ALTER TABLE `daily_usage_v2` RENAME TO `daily_usage`")
            }
        }

        /**
         * Non-destructive migration from v2 to v3: creates the new `app_limits` table
         * for per-app daily screen-time limits while preserving all existing history and exclusions.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_limits` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        `limitMinutes` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v3 to v4: creates the `placed_pieces` table
         * for the 16x16 sprite-based isometric island builder while preserving all existing data.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `placed_pieces` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `layer` TEXT NOT NULL,
                        `gx` INTEGER NOT NULL,
                        `gy` INTEGER NOT NULL,
                        `footprintW` INTEGER NOT NULL,
                        `footprintH` INTEGER NOT NULL,
                        `flipped` INTEGER NOT NULL,
                        `isStarter` INTEGER NOT NULL,
                        `coinCostPaid` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_placed_pieces_gx_gy_layer`
                    ON `placed_pieces` (`gx`, `gy`, `layer`)
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v4 to v5: creates the `planned_blocks` table
         * for scheduled focus sessions and anytime routines on the Plan calendar.
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `planned_blocks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `startMinutesOfDay` INTEGER NOT NULL,
                        `durationMinutes` INTEGER NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `completedDatesCsv` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v5 to v6: creates the `focus_sessions` table
         * for Focus stats and Session history while preserving all existing local data.
         */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `focus_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionName` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `startedAtMs` INTEGER NOT NULL,
                        `endedAtMs` INTEGER NOT NULL,
                        `plannedSeconds` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_focus_sessions_dateIso`
                    ON `focus_sessions` (`dateIso`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_focus_sessions_endedAtMs`
                    ON `focus_sessions` (`endedAtMs`)
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v6 to v7: creates `daily_thoughts` (day-specific thoughts)
         * and `user_notes` (general notes with type, optional photos, and optional time).
         */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_thoughts` (
                        `dateIso` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`dateIso`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_notes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `type` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `photoPathsEncoded` TEXT NOT NULL,
                        `timeMinutesOfDay` INTEGER NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_user_notes_createdAtMs`
                    ON `user_notes` (`createdAtMs`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_user_notes_dateIso`
                    ON `user_notes` (`dateIso`)
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v7 to v8: creates `blocked_apps` for completely blocked apps
         * while preserving all existing history, limits, island pieces, and notes.
         */
        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocked_apps` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v8 to v9: creates `custom_notifications` for user-created
         * offline time-based and screen-time-based notifications while preserving all existing data.
         */
        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_notifications` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `hourOfDay` INTEGER NOT NULL,
                        `minute` INTEGER NOT NULL,
                        `repeatMode` TEXT NOT NULL,
                        `weekdaysMask` INTEGER NOT NULL,
                        `thresholdMinutes` INTEGER NOT NULL,
                        `lastTriggeredDateIso` TEXT NOT NULL,
                        `lastTriggeredAtMs` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_custom_notifications_type`
                    ON `custom_notifications` (`type`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_custom_notifications_isEnabled`
                    ON `custom_notifications` (`isEnabled`)
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v9 to v10: creates `focused_youtube_channels` and
         * `focused_websites` for Focused Content while preserving all existing local data.
         */
        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `focused_youtube_channels` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `channelIdentifier` TEXT NOT NULL,
                        `identifierType` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `channelUrl` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_focused_youtube_channels_channelIdentifier`
                    ON `focused_youtube_channels` (`channelIdentifier`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `focused_websites` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `domain` TEXT NOT NULL,
                        `listType` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_focused_websites_domain_listType`
                    ON `focused_websites` (`domain`, `listType`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_focused_websites_listType`
                    ON `focused_websites` (`listType`)
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive migration from v10 to v11: creates the three-tier event-sourced usage
         * ledger (`usage_sessions`, `screen_intervals`, `sync_state`) while preserving all
         * existing `daily_usage` history, exclusions, limits, island pieces, notes, and settings.
         */
        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `usage_sessions` (
                        `session_id` TEXT NOT NULL,
                        `package_name` TEXT NOT NULL,
                        `start_utc_ms` INTEGER NOT NULL,
                        `end_utc_ms` INTEGER NOT NULL,
                        `local_date` TEXT NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `is_finalized` INTEGER NOT NULL,
                        `is_multi_window_overlap` INTEGER NOT NULL,
                        `start_source` TEXT NOT NULL,
                        `close_source` TEXT NOT NULL,
                        `sync_generation` INTEGER NOT NULL,
                        PRIMARY KEY(`session_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_usage_sessions_local_date_package_name`
                    ON `usage_sessions` (`local_date`, `package_name`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_usage_sessions_start_utc_ms`
                    ON `usage_sessions` (`start_utc_ms`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `screen_intervals` (
                        `interval_id` TEXT NOT NULL,
                        `start_utc_ms` INTEGER NOT NULL,
                        `end_utc_ms` INTEGER NOT NULL,
                        `local_date` TEXT NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `sync_generation` INTEGER NOT NULL,
                        PRIMARY KEY(`interval_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_screen_intervals_local_date_start_utc_ms`
                    ON `screen_intervals` (`local_date`, `start_utc_ms`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_state` (
                        `id` INTEGER NOT NULL,
                        `last_ingested_event_utc_ms` INTEGER NOT NULL,
                        `earliest_ingested_utc_ms` INTEGER NOT NULL,
                        `last_boot_count` INTEGER NOT NULL,
                        `last_known_timezone_id` TEXT NOT NULL,
                        `last_sync_wall_utc_ms` INTEGER NOT NULL,
                        `last_sync_elapsed_ms` INTEGER NOT NULL,
                        `last_device_boundary_utc_ms` INTEGER NOT NULL,
                        `sync_generation` INTEGER NOT NULL,
                        `clock_freeze_cutoff_date_iso` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): IsleDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    IsleDatabase::class.java,
                    "isle_local_database.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
