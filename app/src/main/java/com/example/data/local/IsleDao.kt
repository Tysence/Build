package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IsleDao {

    @Query("SELECT * FROM daily_usage ORDER BY dateIso DESC")
    fun observeDailyUsage(): Flow<List<DailyUsageEntity>>

    @Query("SELECT * FROM daily_usage ORDER BY dateIso DESC")
    suspend fun getDailyUsageSnapshot(): List<DailyUsageEntity>

    @Query("SELECT * FROM daily_usage WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getDay(dateIso: String): DailyUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDay(entity: DailyUsageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDays(entities: List<DailyUsageEntity>)

    @Query("DELETE FROM daily_usage")
    suspend fun clearAllDays()

    @Query("SELECT * FROM excluded_apps ORDER BY appLabel ASC")
    fun observeExcludedApps(): Flow<List<ExcludedAppEntity>>

    @Query("SELECT * FROM excluded_apps ORDER BY appLabel ASC")
    suspend fun getExcludedAppsSnapshot(): List<ExcludedAppEntity>

    @Query("SELECT packageName FROM excluded_apps")
    suspend fun getExcludedPackageNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addExcludedApp(app: ExcludedAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addExcludedApps(apps: List<ExcludedAppEntity>)

    @Query("DELETE FROM excluded_apps WHERE packageName = :packageName")
    suspend fun removeExcludedApp(packageName: String)

    @Query("DELETE FROM excluded_apps")
    suspend fun clearExcludedApps()

    // Per-app daily limits (Room v3)
    @Query("SELECT * FROM app_limits ORDER BY appLabel ASC")
    fun observeAppLimits(): Flow<List<AppLimitEntity>>

    @Query("SELECT * FROM app_limits ORDER BY appLabel ASC")
    suspend fun getAppLimitsSnapshot(): List<AppLimitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppLimit(limit: AppLimitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppLimits(limits: List<AppLimitEntity>)

    @Query("DELETE FROM app_limits WHERE packageName = :packageName")
    suspend fun removeAppLimit(packageName: String)

    @Query("DELETE FROM app_limits")
    suspend fun clearAppLimits()

    // Completely blocked apps (Room v8)
    @Query("SELECT * FROM blocked_apps ORDER BY appLabel ASC")
    fun observeBlockedApps(): Flow<List<BlockedAppEntity>>

    @Query("SELECT * FROM blocked_apps ORDER BY appLabel ASC")
    suspend fun getBlockedAppsSnapshot(): List<BlockedAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlockedApp(app: BlockedAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlockedApps(apps: List<BlockedAppEntity>)

    @Query("DELETE FROM blocked_apps WHERE packageName = :packageName")
    suspend fun removeBlockedApp(packageName: String)

    @Query("DELETE FROM blocked_apps")
    suspend fun clearBlockedApps()

    // Isometric island placed pieces (Room v4)
    @Query("SELECT * FROM placed_pieces ORDER BY id ASC")
    fun observePlacedPieces(): Flow<List<PlacedPieceEntity>>

    @Query("SELECT * FROM placed_pieces ORDER BY id ASC")
    suspend fun getPlacedPiecesSnapshot(): List<PlacedPieceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlacedPiece(piece: PlacedPieceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlacedPieces(pieces: List<PlacedPieceEntity>)

    @Query("DELETE FROM placed_pieces WHERE id = :id")
    suspend fun deletePlacedPieceById(id: Long)

    @Query("DELETE FROM placed_pieces WHERE gx = :gx AND gy = :gy AND layer = 'TERRAIN'")
    suspend fun deleteTerrainAt(gx: Int, gy: Int)

    @Query("DELETE FROM placed_pieces")
    suspend fun clearPlacedPieces()

    // Planned offline focus blocks (Room v5)
    @Query("SELECT * FROM planned_blocks ORDER BY startMinutesOfDay ASC, id ASC")
    fun observePlannedBlocks(): Flow<List<PlannedBlockEntity>>

    @Query("SELECT * FROM planned_blocks ORDER BY startMinutesOfDay ASC, id ASC")
    suspend fun getPlannedBlocksSnapshot(): List<PlannedBlockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannedBlock(block: PlannedBlockEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannedBlocks(blocks: List<PlannedBlockEntity>)

    @Query("DELETE FROM planned_blocks WHERE id = :id")
    suspend fun deletePlannedBlockById(id: Long)

    @Query("DELETE FROM planned_blocks")
    suspend fun clearPlannedBlocks()

    // Focus timer session history (Room v6)
    @Query("SELECT * FROM focus_sessions ORDER BY endedAtMs DESC, id DESC")
    fun observeFocusSessions(): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions ORDER BY endedAtMs DESC, id DESC")
    suspend fun getFocusSessionsSnapshot(): List<FocusSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFocusSession(session: FocusSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFocusSessions(sessions: List<FocusSessionEntity>)

    @Query("DELETE FROM focus_sessions WHERE id = :id")
    suspend fun deleteFocusSessionById(id: Long)

    @Query("DELETE FROM focus_sessions")
    suspend fun clearFocusSessions()

    // Day-specific thoughts of the day (Room v7)
    @Query("SELECT * FROM daily_thoughts ORDER BY dateIso DESC")
    fun observeDailyThoughts(): Flow<List<DailyThoughtEntity>>

    @Query("SELECT * FROM daily_thoughts WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getDailyThought(dateIso: String): DailyThoughtEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyThought(thought: DailyThoughtEntity)

    @Query("DELETE FROM daily_thoughts WHERE dateIso = :dateIso")
    suspend fun deleteDailyThought(dateIso: String)

    @Query("DELETE FROM daily_thoughts")
    suspend fun clearDailyThoughts()

    // Normal user notes (Room v7)
    @Query("SELECT * FROM user_notes ORDER BY updatedAtMs DESC, id DESC")
    fun observeUserNotes(): Flow<List<UserNoteEntity>>

    @Query("SELECT * FROM user_notes WHERE id = :id LIMIT 1")
    suspend fun getUserNoteById(id: Long): UserNoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserNote(note: UserNoteEntity): Long

    @Query("DELETE FROM user_notes WHERE id = :id")
    suspend fun deleteUserNoteById(id: Long)

    @Query("DELETE FROM user_notes")
    suspend fun clearUserNotes()

    // Custom notifications (Room v9)
    @Query("SELECT * FROM custom_notifications ORDER BY createdAtMs DESC, id DESC")
    fun observeCustomNotifications(): Flow<List<CustomNotificationEntity>>

    @Query("SELECT * FROM custom_notifications ORDER BY createdAtMs DESC, id DESC")
    suspend fun getCustomNotificationsSnapshot(): List<CustomNotificationEntity>

    @Query("SELECT * FROM custom_notifications WHERE id = :id LIMIT 1")
    suspend fun getCustomNotificationById(id: Long): CustomNotificationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomNotification(entity: CustomNotificationEntity): Long

    @Query("DELETE FROM custom_notifications WHERE id = :id")
    suspend fun deleteCustomNotificationById(id: Long)

    @Query("UPDATE custom_notifications SET isEnabled = :enabled, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setCustomNotificationEnabled(id: Long, enabled: Boolean, updatedAtMs: Long)

    @Query(
        "UPDATE custom_notifications SET lastTriggeredDateIso = :dateIso, lastTriggeredAtMs = :triggeredAtMs, isEnabled = :keepEnabled, updatedAtMs = :triggeredAtMs WHERE id = :id"
    )
    suspend fun markCustomNotificationTriggered(
        id: Long,
        dateIso: String,
        triggeredAtMs: Long,
        keepEnabled: Boolean
    )

    @Query("DELETE FROM custom_notifications")
    suspend fun clearCustomNotifications()

    // Focused Content: YouTube approved channels (Room v10)
    @Query("SELECT * FROM focused_youtube_channels ORDER BY displayName COLLATE NOCASE ASC, id ASC")
    fun observeFocusedYoutubeChannels(): Flow<List<FocusedYouTubeChannelEntity>>

    @Query("SELECT * FROM focused_youtube_channels ORDER BY displayName COLLATE NOCASE ASC, id ASC")
    suspend fun getFocusedYoutubeChannelsSnapshot(): List<FocusedYouTubeChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFocusedYoutubeChannel(entity: FocusedYouTubeChannelEntity): Long

    @Query("DELETE FROM focused_youtube_channels WHERE id = :id")
    suspend fun deleteFocusedYoutubeChannelById(id: Long)

    @Query("DELETE FROM focused_youtube_channels")
    suspend fun clearFocusedYoutubeChannels()

    // Focused Content: Browser allowlist & blocklist websites (Room v10)
    @Query("SELECT * FROM focused_websites ORDER BY domain COLLATE NOCASE ASC, id ASC")
    fun observeFocusedWebsites(): Flow<List<FocusedWebsiteEntity>>

    @Query("SELECT * FROM focused_websites ORDER BY domain COLLATE NOCASE ASC, id ASC")
    suspend fun getFocusedWebsitesSnapshot(): List<FocusedWebsiteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFocusedWebsite(entity: FocusedWebsiteEntity): Long

    @Query("DELETE FROM focused_websites WHERE id = :id")
    suspend fun deleteFocusedWebsiteById(id: Long)

    @Query("DELETE FROM focused_websites")
    suspend fun clearFocusedWebsites()
}
