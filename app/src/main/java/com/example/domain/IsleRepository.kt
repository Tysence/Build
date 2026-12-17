package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.room.withTransaction
import com.example.data.backup.AutoBackupRestoreResult
import com.example.data.backup.BackupExportResult
import com.example.data.backup.BackupImportResult
import com.example.data.backup.BackupJsonCodec
import com.example.data.backup.BackupParseOutcome
import com.example.data.backup.BackupStorage
import com.example.data.local.AppLimitEntity
import com.example.data.local.AppUsageSlice
import com.example.data.local.BlockedAppEntity
import com.example.data.local.CustomNotificationEntity
import com.example.data.local.DailyThoughtEntity
import com.example.data.local.DailyUsageEntity
import com.example.data.local.ExcludedAppEntity
import com.example.data.local.FocusSessionEntity
import com.example.data.local.FocusedWebsiteEntity
import com.example.data.local.FocusedYouTubeChannelEntity
import com.example.data.local.IsleDao
import com.example.data.local.IsleDatabase
import com.example.data.local.IslePreferences
import com.example.data.local.IslePrefsState
import com.example.data.local.NotePhotoStorage
import com.example.data.local.NoteType
import com.example.data.local.PlacedPieceEntity
import com.example.data.local.PlannedBlockEntity
import com.example.data.local.TopAppsCodec
import com.example.data.local.UserNoteEntity
import com.example.data.usage.DayUsageSnapshot
import com.example.data.usage.LaunchableAppInfo
import com.example.data.usage.LiveUsageClock
import com.example.data.usage.LiveUsageEngine
import com.example.data.usage.LiveUsageSnapshotReader
import com.example.data.usage.LiveUsageSweep
import com.example.data.usage.LedgerSyncOutcome
import com.example.data.usage.MidnightScheduler
import com.example.data.usage.ScreenTimeConfig
import com.example.data.usage.UsageEventSource
import com.example.data.usage.UsageLedgerSynchronizer
import com.example.data.usage.UsageTracker
import com.example.domain.discipline.DisciplineFocusSessionRecord
import com.example.domain.discipline.DisciplineModeState
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.discipline.DisciplineReconcileResult
import com.example.domain.discipline.DisciplineToggleResult
import com.example.domain.discipline.GrayscaleVerification
import com.example.domain.discipline.ObsessionActivationResult
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.SocialPlatform
import com.example.domain.focused.SupportedBrowsers
import com.example.domain.focused.WebsiteListType
import com.example.domain.focused.WebsiteValidationResult
import com.example.domain.focused.WebsiteValidator
import com.example.domain.focused.YouTubeChannelValidator
import com.example.domain.focused.YouTubeValidationResult
import com.example.guard.DetectedPhoneApp
import com.example.guard.DisciplinePhoneAppResolver
import com.example.guard.GuardAccessibilityHelper
import com.example.guard.GuardAccessibilityService
import com.example.guard.SystemGrayscaleHelper
import com.example.ui.theme.AutoBackupFrequency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

data class TodaySyncResult(
    val todayMillis: Long,
    val todayMinutes: Int,
    val appSlices: List<AppUsageSlice>,
    val hasUsagePermission: Boolean
)

data class AuthoritativeWidgetToday(
    val today: IsleDate,
    val todayMinutes: Int,
    val topAppLabel: String,
    val topAppMinutes: Int,
    val hasUsagePermission: Boolean
)

sealed interface PlacePieceResult {
    data class Success(
        val piece: PlacedPieceEntity,
        val leveledUp: Boolean,
        val newLevel: Int
    ) : PlacePieceResult

    data object InsufficientFunds : PlacePieceResult
    data class Invalid(val reason: IslandMapEngine.PlacementValidation) : PlacePieceResult
}

sealed interface ErasePieceResult {
    data class Success(
        val erasedPiece: PlacedPieceEntity,
        val coinsRefunded: Int
    ) : ErasePieceResult

    data object NothingToErase : ErasePieceResult
}

sealed interface ExpandIslandResult {
    data class Success(
        val newRing: Int,
        val tilesAdded: Int
    ) : ExpandIslandResult

    data object InsufficientFunds : ExpandIslandResult
    data class LevelLocked(val requiredLevel: Int) : ExpandIslandResult
    data object AlreadyMaxExpanded : ExpandIslandResult
}

class IsleRepository private constructor(
    private val context: Context,
    private val database: IsleDatabase,
    val preferences: IslePreferences,
    val usageTracker: UsageTracker,
    private val backupDirOverride: File? = null,
    private val clockOverride: VacationClock? = null,
    private val usageSnapshotOverride: ((IsleDate, Set<String>, Int, Boolean) -> DayUsageSnapshot)? = null,
    private val hasUsagePermissionOverride: (() -> Boolean)? = null,
    private val usageEventSourceOverride: UsageEventSource? = null
) {
    private val dao: IsleDao = database.isleDao()

    val prefsFlow: Flow<IslePrefsState> = preferences.stateFlow
    val historyFlow: Flow<List<DailyUsageEntity>> = dao.observeDailyUsage()
    val excludedAppsFlow: Flow<List<ExcludedAppEntity>> = dao.observeExcludedApps()
    val appLimitsFlow: Flow<List<AppLimitEntity>> = dao.observeAppLimits()
    val blockedAppsFlow: Flow<List<BlockedAppEntity>> = dao.observeBlockedApps()
    val placedPiecesFlow: Flow<List<PlacedPieceEntity>> = dao.observePlacedPieces()
    val plannedBlocksFlow: Flow<List<PlannedBlockEntity>> = dao.observePlannedBlocks()
    val focusSessionsFlow: Flow<List<FocusSessionEntity>> = dao.observeFocusSessions()
    val dailyThoughtsFlow: Flow<List<DailyThoughtEntity>> = dao.observeDailyThoughts()
    val userNotesFlow: Flow<List<UserNoteEntity>> = dao.observeUserNotes()
    val customNotificationsFlow: Flow<List<CustomNotificationEntity>> = dao.observeCustomNotifications()
    val focusedYoutubeChannelsFlow: Flow<List<FocusedYouTubeChannelEntity>> = dao.observeFocusedYoutubeChannels()
    val focusedWebsitesFlow: Flow<List<FocusedWebsiteEntity>> = dao.observeFocusedWebsites()

    private val vacationClock: VacationClock = clockOverride ?: AndroidVacationClock(context)
    private val activeEventSource: UsageEventSource = usageEventSourceOverride ?: usageTracker
    val usageLedgerSynchronizer: UsageLedgerSynchronizer = UsageLedgerSynchronizer(
        ledgerDao = database.usageLedgerDao(),
        eventSource = activeEventSource,
        clock = vacationClock,
        ownPackage = context.packageName
    )
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val liveEngineRef = java.util.concurrent.atomic.AtomicReference<LiveUsageEngine?>(null)

    private fun hasUsagePermission(): Boolean =
        hasUsagePermissionOverride?.invoke() ?: activeEventSource.hasUsageAccessPermission()

    private suspend fun readUsageSnapshot(
        date: IsleDate,
        excludedPackages: Set<String>,
        dayStartHour: Int,
        forceRefresh: Boolean = false,
        projectedPackagesFilter: Set<String>? = null
    ): DayUsageSnapshot {
        val override = usageSnapshotOverride
        if (override != null) {
            return override(date, excludedPackages, dayStartHour, forceRefresh)
        }
        return usageLedgerSynchronizer.syncAndReadDay(
            date = date,
            excludedPackages = excludedPackages,
            dayStartHour = dayStartHour,
            forceSync = forceRefresh,
            projectedPackagesFilter = projectedPackagesFilter,
            buildSlices = { byPkg, excl -> usageTracker.buildAppSlices(byPkg, excl) }
        )
    }

    /**
     * Single live screen-time source shared across Trend, Stats, Island, Plan, Guard, and Rollover.
     */
    val liveUsageEngine: LiveUsageEngine = LiveUsageEngine(
        ownPackage = context.packageName,
        reader = object : LiveUsageSnapshotReader {
            override fun invalidateCache() {
                usageTracker.invalidateCache()
            }

            override suspend fun readTodaySweep(forceRefresh: Boolean): LiveUsageSweep =
                withContext(Dispatchers.IO) {
                    val prefs = preferences.getSnapshot()
                    val excludedSet = dao.getExcludedPackageNames().toSet()
                    val tz = vacationClock.timeZone()
                    val logicalToday = VacationPolicy.logicalDateFor(
                        vacationClock.wallTimeMillis(),
                        prefs.dayStartHour,
                        tz
                    )
                    val hasPerm = hasUsagePermission()
                    val engine = liveEngineRef.get()
                    val fgFilter = when {
                        engine?.isBuildCurrentlyResumed() == true -> setOf(context.packageName)
                        else -> engine?.currentObservedForegroundPackage()?.let { setOf(it) }
                    }
                    val snapshot = readUsageSnapshot(
                        date = logicalToday,
                        excludedPackages = excludedSet,
                        dayStartHour = prefs.dayStartHour,
                        forceRefresh = forceRefresh,
                        projectedPackagesFilter = fgFilter
                    )
                    val (fallbackStartMs, fallbackEndMs) = logicalToday.dayWindowMillis(prefs.dayStartHour, tz)
                    LiveUsageSweep(
                        totalCountedMillis = snapshot.totalCountedMillis,
                        durationMillisByPackage = snapshot.durationMillisByPackage,
                        activeForegroundPackages = snapshot.activeForegroundPackages,
                        appSlices = snapshot.appSlices,
                        excludedPackages = excludedSet,
                        logicalDate = logicalToday,
                        capturedAtElapsed = snapshot.capturedAtElapsedMs,
                        hasUsagePermission = hasPerm,
                        dayStartWallMs = if (snapshot.dayStartWallMs > 0L) snapshot.dayStartWallMs else fallbackStartMs,
                        dayEndWallMs = if (snapshot.dayEndWallMs > 0L) snapshot.dayEndWallMs else fallbackEndMs,
                        measurementSource = snapshot.measurementSource,
                        collectedAtWallMs = snapshot.collectedAtWallMs,
                        hasOsSignal = snapshot.hasOsSignal,
                        lastTimeUsedWallByPackage = snapshot.lastTimeUsedWallByPackage
                    )
                }

            override fun rebuildAppSlices(
                perPackageMillis: Map<String, Long>,
                excludedPackages: Set<String>,
                fallbackSlices: List<AppUsageSlice>
            ): List<AppUsageSlice> = runCatching {
                usageTracker.buildAppSlices(perPackageMillis, excludedPackages)
            }.getOrDefault(fallbackSlices)
        },
        clock = object : LiveUsageClock {
            override fun elapsedRealtimeMillis(): Long = vacationClock.elapsedRealtimeMillis()
            override fun isScreenInteractive(): Boolean = activeEventSource.isScreenInteractive()
            override fun isDeviceUnlocked(): Boolean =
                activeEventSource.isScreenInteractive() && !activeEventSource.isKeyguardLocked()
            override fun wallTimeMillis(): Long = vacationClock.wallTimeMillis()
        },
        scope = engineScope,
        onLogicalDateChanged = { _, _ ->
            engineScope.launch {
                runCatching { syncTodayAndRollover() }
            }
        }
    ).also { liveEngineRef.set(it) }

    private val vacationController: VacationLockController = VacationLockController(
        store = object : VacationLockStore {
            override suspend fun readLockState(): VacationLockState =
                preferences.getSnapshot().vacationLockState

            override suspend fun readDayStartHour(): Int =
                preferences.getSnapshot().dayStartHour

            override suspend fun readDailyGoalMinutes(): Int =
                preferences.getSnapshot().dailyGoalMinutes

            override suspend fun saveLockState(state: VacationLockState) {
                preferences.saveVacationLock(state)
            }

            override suspend fun clearLockState() {
                preferences.clearVacationLock()
            }

            override suspend fun finalizeVacationDay(endingDayIso: String) {
                val prefs = preferences.getSnapshot()
                val existing = dao.getDay(endingDayIso)
                if (existing != null && existing.isFinalized) return
                val parsedDate = IsleDate.parse(endingDayIso)
                val excludedSet = dao.getExcludedPackageNames().toSet()
                val hasPerm = hasUsagePermission()
                val snapshot = parsedDate?.let {
                    readUsageSnapshot(
                        date = it,
                        excludedPackages = excludedSet,
                        dayStartHour = prefs.dayStartHour,
                        forceRefresh = true
                    )
                }
                val minutes = if (snapshot != null && hasPerm && (snapshot.hasOsSignal || existing == null)) {
                    snapshot.totalCountedMinutes
                } else {
                    existing?.screenTimeMinutes ?: (snapshot?.totalCountedMinutes ?: 0)
                }
                val goal = existing?.goalMinutes ?: prefs.dailyGoalMinutes
                val freshTopApps = snapshot?.let { TopAppsCodec.encode(it.appSlices) }.orEmpty()
                val topApps = freshTopApps.ifBlank { existing?.topAppsSummary.orEmpty() }

                dao.upsertDay(
                    DailyUsageEntity(
                        dateIso = endingDayIso,
                        screenTimeMinutes = minutes,
                        goalMinutes = goal,
                        energyRemaining = 0,
                        coinsEarned = 0,
                        isUnderGoal = false,
                        isVacation = true,
                        isFinalized = true,
                        topAppsSummary = topApps
                    )
                )

                val prevProcessed = IsleDate.parse(prefs.lastProcessedDateIso)
                if (parsedDate != null && (prevProcessed == null || parsedDate > prevProcessed)) {
                    preferences.updateLastProcessedDate(endingDayIso)
                }
            }

            override suspend fun markDayAsVacationInProgress(dayIso: String) {
                val prefs = preferences.getSnapshot()
                val existing = dao.getDay(dayIso)
                if (existing != null && existing.isFinalized) return
                val excludedSet = dao.getExcludedPackageNames().toSet()
                val parsedDate = IsleDate.parse(dayIso)
                    ?: VacationPolicy.logicalDateFor(
                        vacationClock.wallTimeMillis(),
                        prefs.dayStartHour,
                        vacationClock.timeZone()
                    )
                val snapshot = readUsageSnapshot(
                    date = parsedDate,
                    excludedPackages = excludedSet,
                    dayStartHour = prefs.dayStartHour,
                    forceRefresh = true
                )
                val minutes = if (hasUsagePermission() && (snapshot.hasOsSignal || existing == null)) {
                    snapshot.totalCountedMinutes
                } else {
                    existing?.screenTimeMinutes ?: snapshot.totalCountedMinutes
                }
                val freshTopApps = TopAppsCodec.encode(snapshot.appSlices)
                dao.upsertDay(
                    DailyUsageEntity(
                        dateIso = dayIso,
                        screenTimeMinutes = minutes,
                        goalMinutes = prefs.dailyGoalMinutes,
                        energyRemaining = 0,
                        coinsEarned = 0,
                        isUnderGoal = false,
                        isVacation = true,
                        isFinalized = false,
                        topAppsSummary = freshTopApps.ifBlank { existing?.topAppsSummary.orEmpty() }
                    )
                )
            }
        },
        clock = vacationClock,
        readFreshCountedTodayMinutes = { _ ->
            // Always read fresh counted screen time via the single live source.
            liveUsageEngine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true).totalMinutes
        },
        onLockScheduled = { dayStartHour, lockedUntilWallMs ->
            MidnightScheduler.scheduleNextRollover(
                context = context,
                dayStartHour = dayStartHour,
                vacationLockedUntilWallMs = lockedUntilWallMs
            )
        }
    )

    suspend fun checkAndFinalizeExpiredVacation(): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            vacationController.checkAndFinalizeIfExpired()
        }
    }

    suspend fun evaluateVacationToggleRequest(desiredEnabled: Boolean): VacationToggleDecision =
        withContext(Dispatchers.IO) {
            vacationController.evaluateToggleRequest(desiredEnabled)
        }

    suspend fun confirmStartVacationLocked(): VacationMutationResult = withContext(Dispatchers.IO) {
        vacationController.confirmStartVacation()
    }

    suspend fun readPackageUsedMillisToday(
        packageName: String,
        dayStartHour: Int,
        forceRefresh: Boolean = false,
        foregroundSessionStartElapsedMs: Long = 0L
    ): Long = withContext(Dispatchers.IO) {
        if (forceRefresh || liveUsageEngine.liveUsage.value.capturedAtElapsed == 0L) {
            liveUsageEngine.recomputeNow(
                invalidateCacheFirst = forceRefresh,
                forceRefresh = forceRefresh
            )
        }
        liveUsageEngine.currentPackageUsedMillis(
            packageName = packageName,
            foregroundSessionStartElapsedMs = foregroundSessionStartElapsedMs
        )
    }

    /**
     * Authoritative today screen-time reader for Glance widgets, using the exact same
     * LiveUsageEngine + UsageTracker pipeline and finalized/no-signal guards as the in-app UI.
     */
    suspend fun readAuthoritativeTodayForWidget(): AuthoritativeWidgetToday = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val tz = vacationClock.timeZone()
        val today = VacationPolicy.logicalDateFor(vacationClock.wallTimeMillis(), prefs.dayStartHour, tz)
        val todayIso = today.toIso()
        val existingToday = dao.getDay(todayIso)
        val hasPerm = hasUsagePermission()

        fun decodeStoredTop(): Pair<String, Int> {
            val raw = existingToday?.topAppsSummary.orEmpty()
            if (raw.isBlank()) return "" to 0
            return TopAppsCodec.decode(raw).firstOrNull() ?: ("" to 0)
        }

        if (existingToday != null && existingToday.isFinalized) {
            val (topLabel, topMins) = decodeStoredTop()
            return@withContext AuthoritativeWidgetToday(
                today = today,
                todayMinutes = existingToday.screenTimeMinutes.coerceAtLeast(0),
                topAppLabel = topLabel,
                topAppMinutes = topMins,
                hasUsagePermission = hasPerm
            )
        }

        if (!hasPerm) {
            val (topLabel, topMins) = decodeStoredTop()
            return@withContext AuthoritativeWidgetToday(
                today = today,
                todayMinutes = (existingToday?.screenTimeMinutes ?: 0).coerceAtLeast(0),
                topAppLabel = topLabel,
                topAppMinutes = topMins,
                hasUsagePermission = false
            )
        }

        val currentLive = liveUsageEngine.liveUsage.value
        val nowElapsed = vacationClock.elapsedRealtimeMillis()
        val liveIsFresh = currentLive.logicalDate == today &&
            currentLive.hasUsagePermission &&
            currentLive.hasOsSignal &&
            currentLive.capturedAtElapsed > 0L &&
            (nowElapsed - currentLive.capturedAtElapsed) in 0L..15_000L

        val effectiveLive = if (liveIsFresh) {
            currentLive
        } else {
            liveUsageEngine.recomputeNow(invalidateCacheFirst = false, forceRefresh = false)
        }

        if (effectiveLive.hasUsagePermission && effectiveLive.hasOsSignal && effectiveLive.logicalDate == today) {
            val top = effectiveLive.appSlices.firstOrNull { !it.isExcluded && it.minutes > 0 }
            val (fallbackLabel, fallbackMins) = if (top == null) decodeStoredTop() else ("" to 0)
            AuthoritativeWidgetToday(
                today = today,
                todayMinutes = effectiveLive.totalMinutes.coerceAtLeast(0),
                topAppLabel = top?.appLabel ?: fallbackLabel,
                topAppMinutes = top?.minutes ?: fallbackMins,
                hasUsagePermission = true
            )
        } else {
            val (topLabel, topMins) = decodeStoredTop()
            AuthoritativeWidgetToday(
                today = today,
                todayMinutes = (existingToday?.screenTimeMinutes ?: 0).coerceAtLeast(0),
                topAppLabel = topLabel,
                topAppMinutes = topMins,
                hasUsagePermission = hasPerm
            )
        }
    }

    suspend fun getLaunchableApps(): List<LaunchableAppInfo> =
        withContext(Dispatchers.IO) { usageTracker.getLaunchableApps() }

    suspend fun addPlannedBlock(
        title: String,
        dateIso: String,
        startMinutesOfDay: Int,
        durationMinutes: Int,
        categoryName: String
    ) = withContext(Dispatchers.IO) {
        val clean = title.trim()
        if (clean.isEmpty()) return@withContext
        dao.upsertPlannedBlock(
            PlannedBlockEntity(
                title = clean,
                dateIso = dateIso,
                startMinutesOfDay = startMinutesOfDay,
                durationMinutes = durationMinutes.coerceIn(5, 360),
                categoryName = categoryName
            )
        )
    }

    suspend fun togglePlannedBlock(block: PlannedBlockEntity, dateIso: String): Boolean =
        withContext(Dispatchers.IO) {
            val wasCompleted = block.isCompletedOn(dateIso)
            dao.upsertPlannedBlock(block.toggledForDate(dateIso))
            !wasCompleted
        }

    suspend fun deletePlannedBlock(id: Long) = withContext(Dispatchers.IO) {
        dao.deletePlannedBlockById(id)
    }

    suspend fun saveDailyThought(dateIso: String, content: String) = withContext(Dispatchers.IO) {
        val clean = content.trim().take(UserNoteEntity.MAX_CONTENT_LENGTH)
        if (clean.isEmpty()) {
            dao.deleteDailyThought(dateIso)
        } else {
            dao.upsertDailyThought(
                DailyThoughtEntity(
                    dateIso = dateIso,
                    content = clean,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteDailyThought(dateIso: String) = withContext(Dispatchers.IO) {
        dao.deleteDailyThought(dateIso)
    }

    suspend fun saveUserNote(
        id: Long,
        type: NoteType,
        content: String,
        photoPaths: List<String>,
        timeMinutesOfDay: Int,
        dateIso: String
    ): Long = withContext(Dispatchers.IO) {
        val cleanContent = content.trim().take(UserNoteEntity.MAX_CONTENT_LENGTH)
        val cleanPhotos = photoPaths.map { it.trim() }.filter { it.isNotEmpty() }
            .distinct()
            .take(UserNoteEntity.MAX_PHOTOS_PER_NOTE)
        if (cleanContent.isEmpty() && cleanPhotos.isEmpty()) return@withContext 0L

        val now = System.currentTimeMillis()
        val existing = if (id > 0L) dao.getUserNoteById(id) else null
        val savedId = dao.upsertUserNote(
            UserNoteEntity(
                id = existing?.id ?: 0L,
                type = type.name,
                content = cleanContent,
                photoPathsEncoded = UserNoteEntity.encodePhotoPaths(cleanPhotos),
                timeMinutesOfDay = if (timeMinutesOfDay in 0..1439) timeMinutesOfDay else -1,
                dateIso = existing?.dateIso ?: dateIso,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
        )
        if (existing != null) {
            val removed = existing.photoPaths().filterNot { it in cleanPhotos }
            if (removed.isNotEmpty()) {
                NotePhotoStorage.deletePhotoFiles(removed)
            }
        }
        savedId
    }

    suspend fun deleteUserNote(note: UserNoteEntity) = withContext(Dispatchers.IO) {
        dao.deleteUserNoteById(note.id)
        val photos = note.photoPaths()
        if (photos.isNotEmpty()) {
            NotePhotoStorage.deletePhotoFiles(photos)
        }
    }

    suspend fun saveNotePhotoFromUri(uri: Uri): com.example.data.local.ProfilePhotoResult =
        NotePhotoStorage.saveFromUri(context, uri)

    suspend fun deleteNotePhotoFiles(paths: Collection<String>) = withContext(Dispatchers.IO) {
        NotePhotoStorage.deletePhotoFiles(paths)
    }

    /**
     * Ensures the starter 4x4 sand patch exists on first launch or after migration from Room v3.
     * When real PNG assets are discovered in `assets/island/`, any starter tiles still pointing to
     * an absent fallback id (like `sand_tile`) are updated to [starterSandId] so real sprites render.
     */
    suspend fun ensureStarterIslandSeeded(
        starterSandId: String = IslandCatalog.STARTER_SAND_ID,
        validCatalogIds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getPlacedPiecesSnapshot()
        if (existing.isEmpty()) {
            dao.upsertPlacedPieces(IslandMapEngine.createStarterSandPatch(starterSandId))
        } else if (validCatalogIds.isNotEmpty() && starterSandId in validCatalogIds) {
            val staleStarters = existing.filter { it.isStarter && it.itemId !in validCatalogIds }
            if (staleStarters.isNotEmpty()) {
                dao.upsertPlacedPieces(staleStarters.map { it.copy(itemId = starterSandId) })
            }
        }
    }

    /**
     * Validates placement, atomically deducts coins + energy, writes the new placement to Room,
     * and reports whether the island leveled up (every 10 built pieces).
     */
    suspend fun placeIslandPiece(
        spec: IslandItemSpec,
        gx: Int,
        gy: Int,
        flipped: Boolean
    ): PlacePieceResult = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val existingPieces = dao.getPlacedPiecesSnapshot()
        val index = IslandMapEngine.OccupancyIndex(existingPieces)
        val oldLevel = IslandEconomy.calculateIslandLevel(index.piecesBuiltCount)

        val validation = IslandMapEngine.validatePlacement(
            index = index,
            spec = spec,
            gx = gx,
            gy = gy,
            flipped = flipped,
            expansionRing = prefs.islandExpansionRing,
            islandLevel = oldLevel
        )
        if (validation != IslandMapEngine.PlacementValidation.VALID) {
            return@withContext PlacePieceResult.Invalid(validation)
        }

        // One atomic spend for coins and energy together
        val paid = preferences.spendCoinsAndEnergy(
            coinCost = spec.coinCost,
            energyCost = spec.energyCost
        )
        if (!paid) {
            return@withContext PlacePieceResult.InsufficientFunds
        }

        val (fw, fh) = IslandMapEngine.effectiveFootprint(spec, flipped)
        val newEntity = PlacedPieceEntity(
            itemId = spec.id,
            layer = spec.layer.name,
            gx = gx,
            gy = gy,
            footprintW = fw,
            footprintH = fh,
            flipped = flipped,
            isStarter = false,
            coinCostPaid = spec.coinCost
        )

        // Replacing terrain keeps objects untouched on that cell
        val insertedId = dao.upsertPlacedPiece(newEntity)
        val saved = newEntity.copy(id = insertedId)

        val updatedIndex = IslandMapEngine.OccupancyIndex(dao.getPlacedPiecesSnapshot())
        val newLevel = IslandEconomy.calculateIslandLevel(updatedIndex.piecesBuiltCount)

        PlacePieceResult.Success(
            piece = saved,
            leveledUp = newLevel > oldLevel,
            newLevel = newLevel
        )
    }

    /**
     * Erases the object at ([gx], [gy]) (keeping terrain underneath) or reverts a custom terrain tile
     * back to starter sand. Refunds 50% of coins paid and 0 energy.
     */
    suspend fun eraseIslandPieceAt(
        gx: Int,
        gy: Int,
        starterSandId: String = IslandCatalog.STARTER_SAND_ID
    ): ErasePieceResult = withContext(Dispatchers.IO) {
        val index = IslandMapEngine.OccupancyIndex(dao.getPlacedPiecesSnapshot())
        val target = IslandMapEngine.findEraseTarget(index, gx, gy)
            ?: return@withContext ErasePieceResult.NothingToErase

        if (target.layer == PlacementLayer.OBJECT.name) {
            dao.deletePlacedPieceById(target.id)
        } else {
            // Reverts custom terrain to free starter sand so land stays intact under any objects
            dao.upsertPlacedPiece(
                PlacedPieceEntity(
                    itemId = starterSandId,
                    layer = PlacementLayer.TERRAIN.name,
                    gx = target.gx,
                    gy = target.gy,
                    footprintW = 1,
                    footprintH = 1,
                    flipped = false,
                    isStarter = true,
                    coinCostPaid = 0
                )
            )
        }

        val refundCoins = IslandEconomy.calculateEraseCoinRefund(target.coinCostPaid)
        if (refundCoins > 0) {
            preferences.refundCoins(refundCoins)
        }

        ErasePieceResult.Success(
            erasedPiece = target,
            coinsRefunded = refundCoins
        )
    }

    /**
     * Buys the next concentric ring of land (40c/15e, then +30c/+10e each time) if unlocked by level.
     */
    suspend fun expandIsland(starterSandId: String = IslandCatalog.STARTER_SAND_ID): ExpandIslandResult =
        withContext(Dispatchers.IO) {
            val prefs = preferences.getSnapshot()
            val nextSpec = IslandEconomy.nextExpansionCost(prefs.islandExpansionRing)
                ?: return@withContext ExpandIslandResult.AlreadyMaxExpanded

            val index = IslandMapEngine.OccupancyIndex(dao.getPlacedPiecesSnapshot())
            val level = IslandEconomy.calculateIslandLevel(index.piecesBuiltCount)
            if (level < nextSpec.requiredLevel) {
                return@withContext ExpandIslandResult.LevelLocked(nextSpec.requiredLevel)
            }

            val paid = preferences.spendCoinsAndEnergy(
                coinCost = nextSpec.coinCost,
                energyCost = nextSpec.energyCost,
                incrementExpansionRing = true
            )
            if (!paid) {
                return@withContext ExpandIslandResult.InsufficientFunds
            }

            val newRingTiles = IslandMapEngine.createRingSandTiles(nextSpec.ringIndex, starterSandId)
            dao.upsertPlacedPieces(newRingTiles)

            ExpandIslandResult.Success(
                newRing = nextSpec.ringIndex,
                tilesAdded = newRingTiles.size
            )
        }

    suspend fun toggleExcludedApp(packageName: String, appLabel: String, exclude: Boolean) =
        withContext(Dispatchers.IO) {
            if (exclude) {
                dao.addExcludedApp(ExcludedAppEntity(packageName, appLabel))
            } else {
                dao.removeExcludedApp(packageName)
            }
            liveUsageEngine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
        }

    suspend fun excludeSuggestedEssentials() =
        withContext(Dispatchers.IO) {
            val essentials = usageTracker.getLaunchableApps()
                .filter { it.isSuggestedEssential }
                .map { ExcludedAppEntity(it.packageName, it.label) }
            if (essentials.isNotEmpty()) {
                dao.addExcludedApps(essentials)
                liveUsageEngine.recomputeNow(invalidateCacheFirst = true, forceRefresh = true)
            }
        }

    suspend fun setAppLimit(packageName: String, appLabel: String, limitMinutes: Int) =
        withContext(Dispatchers.IO) {
            dao.upsertAppLimit(
                AppLimitEntity(
                    packageName = packageName,
                    appLabel = appLabel,
                    limitMinutes = limitMinutes.coerceIn(1, 480)
                )
            )
        }

    suspend fun removeAppLimit(packageName: String) =
        withContext(Dispatchers.IO) {
            dao.removeAppLimit(packageName)
        }

    suspend fun setAppBlocked(packageName: String, appLabel: String, blocked: Boolean) =
        withContext(Dispatchers.IO) {
            if (blocked) {
                dao.upsertBlockedApp(
                    BlockedAppEntity(
                        packageName = packageName,
                        appLabel = appLabel
                    )
                )
            } else {
                dao.removeBlockedApp(packageName)
            }
        }

    suspend fun recordFocusSession(
        sessionName: String,
        startedAtMs: Long,
        endedAtMs: Long,
        plannedSeconds: Int,
        durationSeconds: Int,
        completed: Boolean
    ) = withContext(Dispatchers.IO) {
        val safeDuration = durationSeconds.coerceAtLeast(1)
        val safePlanned = plannedSeconds.coerceAtLeast(safeDuration)
        val safeEnd = endedAtMs.coerceAtLeast(startedAtMs)
        val prefs = preferences.getSnapshot()
        val logicalDate = VacationPolicy.logicalDateFor(safeEnd, prefs.dayStartHour)
        val sanitizedName = FocusSessionPolicy.sanitizeSessionName(sessionName)
        dao.insertFocusSession(
            FocusSessionEntity(
                sessionName = sanitizedName,
                dateIso = logicalDate.toIso(),
                startedAtMs = startedAtMs,
                endedAtMs = safeEnd,
                plannedSeconds = safePlanned,
                durationSeconds = safeDuration,
                completed = completed
            )
        )
        if (prefs.disciplineModeEnabled && completed) {
            preferences.appendDisciplineFocusSession(
                DisciplineFocusSessionRecord(
                    id = safeEnd,
                    sessionName = sanitizedName,
                    startedAtMs = startedAtMs,
                    endedAtMs = safeEnd,
                    durationSeconds = safeDuration
                )
            )
        }
    }

    suspend fun deleteFocusSession(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteFocusSessionById(id)
    }

    suspend fun saveCustomNotification(
        id: Long = 0L,
        title: String,
        message: String,
        type: CustomNotificationType,
        hourOfDay: Int,
        minute: Int,
        repeatMode: NotificationRepeatMode,
        weekdaysMask: Int,
        thresholdMinutes: Int
    ): Long = withContext(Dispatchers.IO) {
        val cleanTitle = CustomNotificationPolicy.sanitizeTitle(title)
        val cleanMessage = CustomNotificationPolicy.sanitizeMessage(message)
        if (cleanTitle.isEmpty() || cleanMessage.isEmpty()) return@withContext 0L

        val now = System.currentTimeMillis()
        val existing = if (id > 0L) dao.getCustomNotificationById(id) else null
        val safeHour = hourOfDay.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val safeMask = weekdaysMask and CustomNotificationPolicy.ALL_WEEKDAYS_MASK
        val safeThreshold = thresholdMinutes.coerceIn(
            CustomNotificationPolicy.MIN_THRESHOLD_MINUTES,
            CustomNotificationPolicy.MAX_THRESHOLD_MINUTES
        )

        val triggerChanged = existing == null ||
            existing.type != type.name ||
            existing.hourOfDay != safeHour ||
            existing.minute != safeMinute ||
            existing.repeatMode != repeatMode.name ||
            existing.weekdaysMask != safeMask ||
            existing.thresholdMinutes != safeThreshold

        val entity = CustomNotificationEntity(
            id = existing?.id ?: 0L,
            title = cleanTitle,
            message = cleanMessage,
            type = type.name,
            isEnabled = existing?.isEnabled ?: true,
            hourOfDay = safeHour,
            minute = safeMinute,
            repeatMode = repeatMode.name,
            weekdaysMask = safeMask,
            thresholdMinutes = safeThreshold,
            lastTriggeredDateIso = if (triggerChanged) "" else existing.lastTriggeredDateIso,
            lastTriggeredAtMs = if (triggerChanged) 0L else existing.lastTriggeredAtMs,
            createdAtMs = existing?.createdAtMs ?: now,
            updatedAtMs = now
        )
        val savedId = dao.upsertCustomNotification(entity)
        runCatching {
            com.example.notifications.CustomNotificationScheduler.rescheduleAll(
                context = context,
                daoOverride = dao
            )
        }
        if (entity.isEnabled && type == CustomNotificationType.SCREEN_TIME_BASED) {
            val live = liveUsageEngine.liveUsage.value
            if (live.hasUsagePermission && live.capturedAtElapsed > 0L && live.totalMinutes > 0) {
                runCatching {
                    com.example.notifications.CustomNotificationScheduler.evaluateScreenTimeNow(
                        context = context,
                        todayScreenTimeMinutes = live.totalMinutes,
                        logicalTodayIso = live.logicalDate.toIso(),
                        daoOverride = dao
                    )
                }
            }
        }
        savedId
    }

    suspend fun setCustomNotificationEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        val existing = dao.getCustomNotificationById(id) ?: return@withContext
        val now = System.currentTimeMillis()
        if (enabled && NotificationRepeatMode.fromStored(existing.repeatMode) == NotificationRepeatMode.ONCE) {
            dao.upsertCustomNotification(
                existing.copy(
                    isEnabled = true,
                    lastTriggeredDateIso = "",
                    lastTriggeredAtMs = 0L,
                    updatedAtMs = now
                )
            )
        } else {
            dao.setCustomNotificationEnabled(id = id, enabled = enabled, updatedAtMs = now)
        }
        runCatching {
            com.example.notifications.CustomNotificationScheduler.rescheduleAll(
                context = context,
                daoOverride = dao
            )
        }
        if (enabled && CustomNotificationType.fromStored(existing.type) == CustomNotificationType.SCREEN_TIME_BASED) {
            val live = liveUsageEngine.liveUsage.value
            if (live.hasUsagePermission && live.capturedAtElapsed > 0L && live.totalMinutes > 0) {
                runCatching {
                    com.example.notifications.CustomNotificationScheduler.evaluateScreenTimeNow(
                        context = context,
                        todayScreenTimeMinutes = live.totalMinutes,
                        logicalTodayIso = live.logicalDate.toIso(),
                        daoOverride = dao
                    )
                }
            }
        }
    }

    suspend fun deleteCustomNotification(id: Long) = withContext(Dispatchers.IO) {
        runCatching {
            com.example.notifications.CustomNotificationScheduler.cancelTimeNotification(context, id)
        }
        dao.deleteCustomNotificationById(id)
        runCatching {
            com.example.notifications.CustomNotificationScheduler.rescheduleAll(
                context = context,
                daoOverride = dao
            )
        }
    }

    suspend fun readAppSlicesForDate(date: IsleDate): List<AppUsageSlice> = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val logicalToday = VacationPolicy.logicalDateFor(
            vacationClock.wallTimeMillis(),
            prefs.dayStartHour,
            vacationClock.timeZone()
        )
        if (date == logicalToday) {
            val currentLive = liveUsageEngine.liveUsage.value
            if (currentLive.logicalDate == logicalToday && currentLive.capturedAtElapsed > 0L) {
                return@withContext currentLive.appSlices
            }
            return@withContext liveUsageEngine.recomputeNow(
                invalidateCacheFirst = false,
                forceRefresh = false
            ).appSlices
        }

        val excludedSet = dao.getExcludedPackageNames().toSet()
        val pastSnapshot = readUsageSnapshot(
            date = date,
            excludedPackages = excludedSet,
            dayStartHour = prefs.dayStartHour,
            forceRefresh = false
        )
        if (pastSnapshot.appSlices.isNotEmpty()) {
            return@withContext pastSnapshot.appSlices
        }
        val stored = dao.getDay(date.toIso()) ?: return@withContext emptyList()
        TopAppsCodec.decode(stored.topAppsSummary).map { (name, mins) ->
            AppUsageSlice(
                packageName = name,
                appLabel = name,
                minutes = mins,
                isExcluded = false,
                isSuggestedEssential = false,
                category = usageTracker.resolveCategoryForName(name),
                dominantColorArgb = usageTracker.fallbackColorForKey(name)
            )
        }
    }

    suspend fun saveProfilePhotoFromUri(uri: Uri): com.example.data.local.ProfilePhotoResult =
        withContext(Dispatchers.IO) {
            val result = com.example.data.local.ProfileAvatarProcessor.saveFromUri(context, uri)
            if (result is com.example.data.local.ProfilePhotoResult.Ok) {
                com.example.ui.components.ProfileAvatarLoader.evictAll()
                preferences.setProfilePhotoPath(result.filePath)
                com.example.data.local.ProfileAvatarProcessor.deleteOldAvatars(
                    context = context,
                    keepPath = result.filePath
                )
            }
            result
        }

    suspend fun clearProfilePhoto() = withContext(Dispatchers.IO) {
        preferences.setProfilePhotoPath("")
        com.example.data.local.ProfileAvatarProcessor.deleteOldAvatars(context, keepPath = null)
        com.example.ui.components.ProfileAvatarLoader.evictAll()
    }

    suspend fun syncTodayAndRollover(): TodaySyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            ensureStarterIslandSeeded()
            vacationController.checkAndFinalizeIfExpired()

            val prefs = preferences.getSnapshot()
            val tz = vacationClock.timeZone()
            val today = VacationPolicy.logicalDateFor(vacationClock.wallTimeMillis(), prefs.dayStartHour, tz)
            val yesterday = today.minusDays(1)
            val excludedSet = dao.getExcludedPackageNames().toSet()
            val hasPerm = hasUsagePermission()

            // Incrementally harvest closed UsageEvents into the immutable Room ledger first so
            // both past-day finalization and today's dashboard read from persisted closed sessions.
            if (usageSnapshotOverride == null && hasPerm) {
                usageLedgerSynchronizer.syncIncremental(dayStartHour = prefs.dayStartHour)
            }

            var history = dao.getDailyUsageSnapshot()
            val datesToFinalize = LinkedHashSet<IsleDate>()

            val lastProcessed = IsleDate.parse(prefs.lastProcessedDateIso)
            if (lastProcessed != null && lastProcessed < yesterday) {
                // Always finalize the most recent up to 14 days ending at yesterday so a long
                // absence never leaves recent days unfinalized while querying evicted older days.
                val minRecent = yesterday.minusDays(13)
                val firstTarget = if (lastProcessed.plusDays(1) > minRecent) {
                    lastProcessed.plusDays(1)
                } else {
                    minRecent
                }
                var cursor = firstTarget
                while (cursor <= yesterday) {
                    datesToFinalize.add(cursor)
                    cursor = cursor.plusDays(1)
                }
            }

            // Also finalize any unfinalized past rows already in Room (e.g. after crash or restore).
            for (rec in history) {
                if (rec.isFinalized) continue
                val d = IsleDate.parse(rec.dateIso) ?: continue
                if (d < today) {
                    datesToFinalize.add(d)
                }
            }

            for (targetDate in datesToFinalize.sorted()) {
                val targetIso = targetDate.toIso()
                val existing = dao.getDay(targetIso)
                if (existing != null && existing.isFinalized) continue

                val snapshot = readUsageSnapshot(
                    date = targetDate,
                    excludedPackages = excludedSet,
                    dayStartHour = prefs.dayStartHour,
                    forceRefresh = true
                )
                // Trust verified OS measurement when OS returned real data; preserve existing
                // recorded minutes only when permission is absent or OS evicted events for that day.
                val minutes = if (hasPerm && (snapshot.hasOsSignal || existing == null)) {
                    snapshot.totalCountedMinutes
                } else {
                    existing?.screenTimeMinutes ?: 0
                }
                val goal = existing?.goalMinutes ?: prefs.dailyGoalMinutes
                val isVac = existing?.isVacation ?: false
                val isUnder = !isVac && minutes <= goal
                val energyLeft = if (isVac) 0 else IslandEconomy.calculateDailyEnergy(minutes, goal)

                val streakBefore = StreakCalculator.calculate(
                    records = history,
                    today = targetDate,
                    vacationActiveToday = false
                ).currentStreak

                val coins = if (isUnder) {
                    IslandEconomy.calculateCoinsForUnderGoal(streakBefore + 1)
                } else {
                    0
                }

                val freshTopApps = TopAppsCodec.encode(snapshot.appSlices)
                val finalized = DailyUsageEntity(
                    dateIso = targetIso,
                    screenTimeMinutes = minutes,
                    goalMinutes = goal,
                    energyRemaining = energyLeft,
                    coinsEarned = coins,
                    isUnderGoal = isUnder,
                    isVacation = isVac,
                    isFinalized = true,
                    topAppsSummary = freshTopApps.ifBlank { existing?.topAppsSummary.orEmpty() }
                )
                dao.upsertDay(finalized)
                history = history.filterNot { it.dateIso == targetIso } + finalized

                val curProcessed = IsleDate.parse(preferences.getSnapshot().lastProcessedDateIso)
                val nextProcessedIso = if (curProcessed == null || targetDate > curProcessed) {
                    targetIso
                } else {
                    curProcessed.toIso()
                }
                preferences.addRewards(
                    energyDelta = energyLeft,
                    coinsDelta = coins,
                    processedDateIso = nextProcessedIso,
                    celebrateUnderGoal = isUnder && targetDate == yesterday
                )
            }

            if (lastProcessed == null) {
                val curProcessed = IsleDate.parse(preferences.getSnapshot().lastProcessedDateIso)
                if (curProcessed == null || yesterday > curProcessed) {
                    preferences.updateLastProcessedDate(yesterday.toIso())
                }
            }

            val latestPrefs = preferences.getSnapshot()
            val liveToday = liveUsageEngine.recomputeNow(
                invalidateCacheFirst = true,
                forceRefresh = true
            )

            val todayIso = liveToday.logicalDate.toIso()
            val existingToday = dao.getDay(todayIso)
            val todayMinutes = liveToday.totalMinutes

            // Never clobber an already-finalized day (e.g. if traveling west across timezones
            // moves the local date back onto a day that already finalized and paid out rewards).
            if (existingToday == null || !existingToday.isFinalized) {
                val goal = latestPrefs.dailyGoalMinutes
                val isVac = latestPrefs.vacationMode
                val preserveExistingToday = (!liveToday.hasUsagePermission || !liveToday.hasOsSignal) && existingToday != null
                val effectiveMinutes = if (preserveExistingToday) {
                    existingToday!!.screenTimeMinutes
                } else {
                    todayMinutes
                }
                val isUnder = !isVac && effectiveMinutes <= goal
                val energyNow = if (isVac) 0 else IslandEconomy.calculateDailyEnergy(effectiveMinutes, goal)
                val effectiveTopApps = if (preserveExistingToday) {
                    existingToday!!.topAppsSummary
                } else {
                    TopAppsCodec.encode(liveToday.appSlices)
                }

                val todayEntity = DailyUsageEntity(
                    dateIso = todayIso,
                    screenTimeMinutes = effectiveMinutes,
                    goalMinutes = goal,
                    energyRemaining = energyNow,
                    coinsEarned = 0,
                    isUnderGoal = isUnder,
                    isVacation = isVac,
                    isFinalized = false,
                    topAppsSummary = effectiveTopApps
                )
                dao.upsertDay(todayEntity)
            }

            if (liveToday.hasUsagePermission && todayMinutes > 0) {
                runCatching {
                    com.example.notifications.CustomNotificationScheduler.evaluateScreenTimeNow(
                        context = context,
                        todayScreenTimeMinutes = todayMinutes,
                        logicalTodayIso = todayIso,
                        daoOverride = dao
                    )
                }
            }

            // Reconcile Discipline Mode daily-limit latch on rollover and latch if reached today.
            preferences.clearDisciplineDailyLimitLatchIfStale(todayIso)
            val disciplinePrefs = preferences.getSnapshot()
            if (disciplinePrefs.disciplineModeEnabled && liveToday.hasUsagePermission &&
                DisciplinePolicy.isDailyLimitEnforced(
                    disciplineEnabled = true,
                    usedMillisToday = liveToday.totalMillis,
                    dailyGoalMinutes = disciplinePrefs.dailyGoalMinutes,
                    latchedDateIso = disciplinePrefs.disciplineDailyLimitLatchDateIso,
                    todayDateIso = todayIso
                )
            ) {
                preferences.latchDisciplineDailyLimitReached(todayIso)
            }

            preferences.resetFocusedTimersForNewDayIfDue(vacationClock.wallTimeMillis())

            runAutoBackupIfDue()

            TodaySyncResult(
                todayMillis = liveToday.totalMillis,
                todayMinutes = todayMinutes,
                appSlices = liveToday.appSlices,
                hasUsagePermission = liveToday.hasUsagePermission
            )
        }
    }

    /**
     * Entry point for lightweight offline background harvesting via [com.example.data.usage.UsageSyncWorker].
     */
    suspend fun syncUsageLedgerBackground(): LedgerSyncOutcome = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val outcome = usageLedgerSynchronizer.syncIncremental(dayStartHour = prefs.dayStartHour)
        runCatching { syncTodayAndRollover() }
        outcome
    }

    suspend fun hasLocalAutoBackup(): Boolean = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        BackupStorage.findLatestAutoBackup(
            context = context,
            savedUriString = prefs.lastAutoBackupUri,
            overrideDir = backupDirOverride
        ) != null
    }

    suspend fun exportBackupDirect(
        nowMs: Long = System.currentTimeMillis()
    ): BackupExportResult = withContext(Dispatchers.IO) {
        val json = runCatching { exportToJson(nowMs) }.getOrNull()
            ?: return@withContext BackupExportResult.Error
        BackupStorage.writeManualExportToDownloads(
            context = context,
            json = json,
            nowMs = nowMs,
            overrideDir = backupDirOverride
        )
    }

    suspend fun exportBackupToUri(
        uri: Uri,
        nowMs: Long = System.currentTimeMillis()
    ): BackupExportResult = withContext(Dispatchers.IO) {
        val json = runCatching { exportToJson(nowMs) }.getOrNull()
            ?: return@withContext BackupExportResult.Error
        BackupStorage.writeExportToUri(context, uri, json)
    }

    suspend fun runAutoBackupNow(
        nowMs: Long = System.currentTimeMillis()
    ): BackupExportResult = withContext(Dispatchers.IO) {
        val json = runCatching { exportToJson(nowMs) }.getOrNull()
            ?: return@withContext BackupExportResult.Error
        val result = BackupStorage.writeAutoBackup(
            context = context,
            json = json,
            nowMs = nowMs,
            keepCount = BackupStorage.MAX_AUTO_BACKUPS,
            overrideDir = backupDirOverride
        )
        if (result is BackupExportResult.Saved) {
            preferences.setLastAutoBackup(nowMs, result.uriString)
        }
        result
    }

    suspend fun runAutoBackupIfDue() = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val intervalMs = when (prefs.autoBackupFrequency) {
            AutoBackupFrequency.OFF -> return@withContext
            AutoBackupFrequency.DAILY -> 24L * 60L * 60L * 1000L
            AutoBackupFrequency.WEEKLY -> 7L * 24L * 60L * 60L * 1000L
        }
        val now = System.currentTimeMillis()
        if (now - prefs.lastAutoBackupEpochMs >= intervalMs || !hasLocalAutoBackup()) {
            runAutoBackupNow(now)
        }
    }

    suspend fun restoreLocalAutoBackup(): AutoBackupRestoreResult = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val latest = BackupStorage.findLatestAutoBackup(
            context = context,
            savedUriString = prefs.lastAutoBackupUri,
            overrideDir = backupDirOverride
        ) ?: return@withContext AutoBackupRestoreResult.NoBackupFound

        val text = BackupStorage.readAutoBackupText(context, latest)
            ?: return@withContext AutoBackupRestoreResult.Restored(BackupImportResult.IoError)

        AutoBackupRestoreResult.Restored(importFromJson(text))
    }

    /**
     * Serializes offline Room tables & non-secret DataStore settings to JSON v4
     * (including `createdAt` and per-table `counts`; excluding App Lock, Focus sessions, and Vacation lock).
     */
    suspend fun exportToJson(createdAtEpochMs: Long = System.currentTimeMillis()): String =
        withContext(Dispatchers.IO) {
            val prefs = preferences.getSnapshot()
            val days = dao.getDailyUsageSnapshot()
            val excluded = dao.getExcludedAppsSnapshot()
            val limits = dao.getAppLimitsSnapshot()
            val placedPieces = dao.getPlacedPiecesSnapshot()
            val plannedBlocks = dao.getPlannedBlocksSnapshot()
            val diagnostics = if (ScreenTimeConfig.INCLUDE_USAGE_DIAGNOSTICS_IN_EXPORT) {
                val logicalToday = VacationPolicy.logicalDateFor(
                    vacationClock.wallTimeMillis(),
                    prefs.dayStartHour,
                    vacationClock.timeZone()
                )
                usageTracker.collectUsageDiagnosticsJson(
                    today = logicalToday,
                    yesterday = logicalToday.minusDays(1),
                    dayStartHour = prefs.dayStartHour,
                    excludedPackages = excluded.map { it.packageName }.toSet()
                )
            } else {
                null
            }
            val avatarBytes = com.example.data.local.ProfileAvatarProcessor
                .readAvatarBytesForBackup(prefs.profilePhotoPath)
            BackupJsonCodec.encode(
                prefs = prefs,
                dailyUsage = days,
                excludedApps = excluded,
                appLimits = limits,
                placedPieces = placedPieces,
                plannedBlocks = plannedBlocks,
                createdAtEpochMs = createdAtEpochMs,
                usageDiagnostics = diagnostics,
                profileAvatarBytes = avatarBytes
            )
        }

    /**
     * Validates a backup JSON completely in memory, saves a pre-restore safety copy,
     * applies all Room tables atomically inside a single `withTransaction`, and restores
     * DataStore settings only after the Room transaction commits. Never touches App Lock,
     * Focus Session state, or starts/stops/shortens an active vacation.
     */
    suspend fun importFromJson(
        jsonText: String,
        savePreRestoreCopy: Boolean = true,
        onBeforeCommitInTransaction: (suspend () -> Unit)? = null
    ): BackupImportResult = withContext(Dispatchers.IO) {
        val parsed = when (val outcome = BackupJsonCodec.parseAndValidate(jsonText)) {
            BackupParseOutcome.InvalidFile -> return@withContext BackupImportResult.InvalidFile
            BackupParseOutcome.NewerVersion -> return@withContext BackupImportResult.NewerVersion
            is BackupParseOutcome.Valid -> outcome.backup
        }

        val currentPrefs = preferences.getSnapshot()
        val activeVacation = vacationController.isCurrentlyLocked()
        val activeVacationDayIso = if (activeVacation) {
            currentPrefs.vacationDayIso.ifBlank {
                VacationPolicy.logicalDateFor(
                    vacationClock.wallTimeMillis(),
                    currentPrefs.dayStartHour,
                    vacationClock.timeZone()
                ).toIso()
            }
        } else {
            ""
        }
        val activeVacationGoal = parsed.prefs?.dailyGoalMinutes ?: currentPrefs.dailyGoalMinutes

        if (savePreRestoreCopy) {
            runCatching {
                val safetyJson = exportToJson()
                BackupStorage.writePreRestoreSafetyCopy(
                    context = context,
                    json = safetyJson,
                    overrideDir = backupDirOverride
                )
            }
        }

        try {
            database.withTransaction {
                if (parsed.dailyUsage != null) {
                    dao.clearAllDays()
                    if (parsed.dailyUsage.isNotEmpty()) {
                        dao.upsertDays(parsed.dailyUsage)
                    }
                }
                if (activeVacation) {
                    val existingVacDay = dao.getDay(activeVacationDayIso)
                    dao.upsertDay(
                        (existingVacDay ?: DailyUsageEntity(
                            dateIso = activeVacationDayIso,
                            screenTimeMinutes = 0,
                            goalMinutes = activeVacationGoal,
                            energyRemaining = 0,
                            coinsEarned = 0,
                            isUnderGoal = false,
                            isVacation = true,
                            isFinalized = false
                        )).copy(
                            energyRemaining = 0,
                            coinsEarned = 0,
                            isUnderGoal = false,
                            isVacation = true,
                            isFinalized = false
                        )
                    )
                }

                if (parsed.excludedApps != null) {
                    dao.clearExcludedApps()
                    if (parsed.excludedApps.isNotEmpty()) {
                        dao.addExcludedApps(parsed.excludedApps)
                    }
                }

                if (parsed.appLimits != null) {
                    dao.clearAppLimits()
                    if (parsed.appLimits.isNotEmpty()) {
                        dao.upsertAppLimits(parsed.appLimits)
                    }
                }

                if (parsed.placedPieces != null) {
                    dao.clearPlacedPieces()
                    if (parsed.placedPieces.isNotEmpty()) {
                        dao.upsertPlacedPieces(parsed.placedPieces)
                    } else {
                        dao.upsertPlacedPieces(
                            IslandMapEngine.createStarterSandPatch(IslandCatalog.STARTER_SAND_ID)
                        )
                    }
                } else if (dao.getPlacedPiecesSnapshot().isEmpty()) {
                    dao.upsertPlacedPieces(
                        IslandMapEngine.createStarterSandPatch(IslandCatalog.STARTER_SAND_ID)
                    )
                }

                if (parsed.plannedBlocks != null) {
                    dao.clearPlannedBlocks()
                    if (parsed.plannedBlocks.isNotEmpty()) {
                        dao.upsertPlannedBlocks(parsed.plannedBlocks)
                    }
                }

                onBeforeCommitInTransaction?.invoke()
            }

            // Restore DataStore settings ONLY after the Room transaction has committed cleanly.
            val restoredPrefs = parsed.prefs
            if (restoredPrefs != null) {
                preferences.restoreFromBackup(
                    dailyGoalMinutes = restoredPrefs.dailyGoalMinutes,
                    weekStartsMonday = restoredPrefs.weekStartsMonday,
                    profileName = restoredPrefs.profileName,
                    bankedEnergy = restoredPrefs.bankedEnergy,
                    coins = restoredPrefs.coins,
                    islandExpansionRing = restoredPrefs.islandExpansionRing,
                    designStyle = restoredPrefs.designStyle,
                    themeMode = restoredPrefs.themeMode,
                    accentOption = restoredPrefs.accentOption,
                    backgroundStyle = restoredPrefs.backgroundStyle,
                    languageMode = restoredPrefs.languageMode,
                    colorThemePreset = restoredPrefs.colorThemePreset,
                    checkStyle = restoredPrefs.checkStyle,
                    dayStartHour = restoredPrefs.dayStartHour,
                    completionEffect = restoredPrefs.completionEffect,
                    soundOnComplete = restoredPrefs.soundOnComplete,
                    focusEnabled = restoredPrefs.focusEnabled,
                    focusGoalMinutes = restoredPrefs.focusGoalMinutes,
                    showQuotes = restoredPrefs.showQuotes,
                    customQuote = restoredPrefs.customQuote,
                    autoBackupFrequency = restoredPrefs.autoBackupFrequency,
                    customAccentColorArgb = restoredPrefs.customAccentColorArgb,
                    appIconColorMode = restoredPrefs.appIconColorMode
                )
            }
            val avatarBytes = parsed.profileAvatarBytes
            if (avatarBytes != null) {
                val restoredAvatar = com.example.data.local.ProfileAvatarProcessor
                    .saveFromBackupBytes(context, avatarBytes)
                if (restoredAvatar is com.example.data.local.ProfilePhotoResult.Ok) {
                    preferences.setProfilePhotoPath(restoredAvatar.filePath)
                    com.example.data.local.ProfileAvatarProcessor.deleteOldAvatars(
                        context = context,
                        keepPath = restoredAvatar.filePath
                    )
                    com.example.ui.components.ProfileAvatarLoader.evictAll()
                }
            }
            BackupImportResult.Ok
        } catch (_: Throwable) {
            BackupImportResult.IoError
        }
    }

    /**
     * Clears usage history, coins, energy, and placed island pieces while preserving app limits,
     * excluded apps, planned blocks, and appearance/preference settings.
     */
    suspend fun clearProgressOnly() = withContext(Dispatchers.IO) {
        val activeVacation = vacationController.isCurrentlyLocked()
        dao.clearAllDays()
        database.usageLedgerDao().clearAllLedgerData()
        usageLedgerSynchronizer.clearEphemeralCache()
        dao.clearPlacedPieces()
        dao.clearFocusSessions()
        preferences.resetEconomyAndProgress(preserveActiveVacation = activeVacation)
        if (activeVacation) {
            val prefs = preferences.getSnapshot()
            val vacIso = prefs.vacationDayIso.ifBlank { IsleDate.today().toIso() }
            dao.upsertDay(
                DailyUsageEntity(
                    dateIso = vacIso,
                    screenTimeMinutes = 0,
                    goalMinutes = prefs.dailyGoalMinutes,
                    energyRemaining = 0,
                    coinsEarned = 0,
                    isUnderGoal = false,
                    isVacation = true,
                    isFinalized = false
                )
            )
        }
        ensureStarterIslandSeeded()
    }

    suspend fun resetAllLocalData() = withContext(Dispatchers.IO) {
        val activeVacation = vacationController.isCurrentlyLocked()
        dao.clearAllDays()
        database.usageLedgerDao().clearAllLedgerData()
        usageLedgerSynchronizer.clearEphemeralCache()
        dao.clearExcludedApps()
        dao.clearAppLimits()
        dao.clearBlockedApps()
        dao.clearPlacedPieces()
        dao.clearPlannedBlocks()
        dao.clearFocusSessions()
        dao.clearDailyThoughts()
        dao.clearUserNotes()
        val existingNotifications = runCatching { dao.getCustomNotificationsSnapshot() }.getOrDefault(emptyList())
        runCatching {
            com.example.notifications.CustomNotificationScheduler.cancelAll(context, existingNotifications)
        }
        dao.clearCustomNotifications()
        dao.clearFocusedYoutubeChannels()
        dao.clearFocusedWebsites()
        NotePhotoStorage.deleteAllNotePhotos(context)
        preferences.resetEconomyAndProgress(preserveActiveVacation = activeVacation)
        preferences.setFocusedYoutubeEnabled(false)
        preferences.setFocusedSocialEnabled(false)
        preferences.setFocusedInstagramBlockReels(false)
        preferences.setFocusedFacebookBlockReels(false)
        preferences.setFocusedSnapchatBlockSpotlight(false)
        preferences.setFocusedBrowserEnabled(false)
        FocusedContentCategory.entries.forEach { cat ->
            preferences.setFocusedCategoryTimerMinutes(cat, 0)
        }
        preferences.setDisciplineModeEnabled(false)
        preferences.setCustomQuote("")
        preferences.clearLastAutoBackup()
        runCatching { BackupStorage.deleteAllAutoBackups(context, backupDirOverride) }
        if (activeVacation) {
            val prefs = preferences.getSnapshot()
            val vacIso = prefs.vacationDayIso.ifBlank { IsleDate.today().toIso() }
            dao.upsertDay(
                DailyUsageEntity(
                    dateIso = vacIso,
                    screenTimeMinutes = 0,
                    goalMinutes = prefs.dailyGoalMinutes,
                    energyRemaining = 0,
                    coinsEarned = 0,
                    isUnderGoal = false,
                    isVacation = true,
                    isFinalized = false
                )
            )
        }
        ensureStarterIslandSeeded()
    }

    // ---- Focused Content persistence & device environment detection ----

    suspend fun addFocusedYoutubeChannel(
        rawInput: String,
        customDisplayName: String = ""
    ): YouTubeValidationResult = withContext(Dispatchers.IO) {
        val existing = dao.getFocusedYoutubeChannelsSnapshot()
            .map { it.channelIdentifier }
            .toSet()
        val result = YouTubeChannelValidator.validate(
            rawInput = rawInput,
            customDisplayName = customDisplayName,
            existingIdentifiers = existing
        )
        if (result is YouTubeValidationResult.Valid) {
            val parsed = result.channel
            dao.upsertFocusedYoutubeChannel(
                FocusedYouTubeChannelEntity(
                    channelIdentifier = parsed.channelIdentifier,
                    identifierType = parsed.identifierType.name,
                    displayName = parsed.displayName,
                    channelUrl = parsed.channelUrl,
                    createdAtMs = System.currentTimeMillis()
                )
            )
            GuardAccessibilityService.requestFocusedContentSync()
        }
        result
    }

    suspend fun removeFocusedYoutubeChannel(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteFocusedYoutubeChannelById(id)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun addFocusedWebsite(
        rawInput: String,
        listType: WebsiteListType
    ): WebsiteValidationResult = withContext(Dispatchers.IO) {
        val existing = dao.getFocusedWebsitesSnapshot()
            .filter { it.listTypeEnum == listType }
            .map { it.domain }
            .toSet()
        val result = WebsiteValidator.validate(rawInput = rawInput, existingDomains = existing)
        if (result is WebsiteValidationResult.Valid) {
            val now = System.currentTimeMillis()
            dao.upsertFocusedWebsite(
                FocusedWebsiteEntity(
                    domain = result.normalizedDomain,
                    listType = listType.name,
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            GuardAccessibilityService.requestFocusedContentSync()
        }
        result
    }

    suspend fun updateFocusedWebsite(
        id: Long,
        rawInput: String,
        listType: WebsiteListType
    ): WebsiteValidationResult = withContext(Dispatchers.IO) {
        val all = dao.getFocusedWebsitesSnapshot()
        val current = all.firstOrNull { it.id == id }
        val existing = all
            .filter { it.id != id && it.listTypeEnum == listType }
            .map { it.domain }
            .toSet()
        val result = WebsiteValidator.validate(rawInput = rawInput, existingDomains = existing)
        if (result is WebsiteValidationResult.Valid) {
            val now = System.currentTimeMillis()
            dao.upsertFocusedWebsite(
                FocusedWebsiteEntity(
                    id = id,
                    domain = result.normalizedDomain,
                    listType = listType.name,
                    createdAtMs = current?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
            GuardAccessibilityService.requestFocusedContentSync()
        }
        result
    }

    suspend fun removeFocusedWebsite(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteFocusedWebsiteById(id)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedYoutubeEnabled(enabled: Boolean) {
        preferences.setFocusedYoutubeEnabled(enabled)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedYoutubeBlockShorts(enabled: Boolean) {
        preferences.setFocusedYoutubeBlockShorts(enabled)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedYoutubeApprovedChannelsOnly(enabled: Boolean) {
        preferences.setFocusedYoutubeApprovedChannelsOnly(enabled)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedSocialEnabled(enabled: Boolean) {
        preferences.setFocusedSocialEnabled(enabled)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedInstagramBlockReels(enabled: Boolean) {
        preferences.setFocusedInstagramBlockReels(enabled)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedFacebookBlockReels(enabled: Boolean) {
        preferences.setFocusedFacebookBlockReels(enabled)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedSnapchatBlockSpotlight(enabled: Boolean) {
        preferences.setFocusedSnapchatBlockSpotlight(enabled)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedBrowserEnabled(enabled: Boolean) {
        preferences.setFocusedBrowserEnabled(enabled)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedBrowserMode(mode: BrowserFilterMode) {
        preferences.setFocusedBrowserMode(mode)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun setFocusedCategoryTimerMinutes(
        category: FocusedContentCategory,
        minutes: Int,
        nowWallMs: Long = System.currentTimeMillis()
    ) {
        preferences.setFocusedCategoryTimerMinutes(category, minutes, nowWallMs)
        MidnightScheduler.scheduleNextFocusedMidnightReset(context, preferences.getSnapshot().focusedContentSettings, nowWallMs)
        GuardAccessibilityService.requestFocusedContentSync()
    }

    suspend fun resetFocusedTimersForNewDayIfDue(
        nowWallMs: Long = vacationClock.wallTimeMillis(),
        notifyService: Boolean = true
    ): Boolean {
        val changed = preferences.resetFocusedTimersForNewDayIfDue(nowWallMs)
        if (changed && notifyService) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        return changed
    }

    suspend fun startFocusedCategoryTimerIfArmed(
        category: FocusedContentCategory,
        nowWallMs: Long = System.currentTimeMillis(),
        notifyService: Boolean = true
    ): Long {
        val startedEndAtMs = preferences.startFocusedCategoryTimerIfArmed(category, nowWallMs)
        if (startedEndAtMs > 0L && notifyService) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        return startedEndAtMs
    }

    suspend fun pauseFocusedCategoryTimerIfRunning(
        category: FocusedContentCategory,
        nowWallMs: Long = System.currentTimeMillis(),
        remainingOverrideMs: Long? = null,
        notifyService: Boolean = true
    ): Boolean {
        val changed = preferences.pauseFocusedCategoryTimerIfRunning(category, nowWallMs, remainingOverrideMs)
        if (changed && notifyService) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        return changed
    }

    suspend fun pauseAllRunningFocusedTimers(
        nowWallMs: Long = System.currentTimeMillis(),
        exceptCategory: FocusedContentCategory? = null,
        remainingOverrides: Map<FocusedContentCategory, Long> = emptyMap(),
        notifyService: Boolean = true
    ): Boolean {
        val changed = preferences.pauseAllRunningFocusedTimers(nowWallMs, exceptCategory, remainingOverrides)
        if (changed && notifyService) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        return changed
    }

    suspend fun reanchorRunningFocusedTimers(
        remainingByCategory: Map<FocusedContentCategory, Long>,
        nowWallMs: Long = System.currentTimeMillis(),
        notifyService: Boolean = false
    ): Boolean {
        val changed = preferences.reanchorRunningFocusedTimers(remainingByCategory, nowWallMs)
        if (changed && notifyService) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        return changed
    }

    suspend fun expireElapsedFocusedTimers(
        nowWallMs: Long = System.currentTimeMillis(),
        notifyService: Boolean = true
    ): Boolean {
        val changed = preferences.expireElapsedFocusedTimers(nowWallMs)
        if (changed && notifyService) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        return changed
    }

    suspend fun markFocusedAccessibilityExplained() {
        preferences.setFocusedAccessibilityExplained(true)
    }

    suspend fun inspectFocusedContentEnvironment(): FocusedContentEnvironment = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val accEnabled = GuardAccessibilityHelper.isServiceEnabled(context)
        val accConnected = GuardAccessibilityService.isServiceConnected()
        val youtubeInstall = SupportedBrowsers.detectPlatformInstall(
            pm = pm,
            packageNames = listOf(FocusedContentEnvironment.YOUTUBE_PACKAGE),
            displayName = "YouTube"
        )
        val socialInstalls = SocialPlatform.entries.associateWith { platform ->
            SupportedBrowsers.detectPlatformInstall(
                pm = pm,
                packageNames = platform.packageNames,
                displayName = platform.displayName
            )
        }
        val browsers = SupportedBrowsers.detectInstalledBrowsers(pm)
        FocusedContentEnvironment(
            isAccessibilityEnabledInSettings = accEnabled,
            isAccessibilityServiceConnected = accConnected,
            youtubeInstall = youtubeInstall,
            socialInstalls = socialInstalls,
            supportedBrowsers = browsers
        )
    }

    // ---- Discipline Mode & Obsession Mode operations ----

    fun currentLogicalDateIso(dayStartHour: Int): String {
        return VacationPolicy.logicalDateFor(
            vacationClock.wallTimeMillis(),
            dayStartHour,
            vacationClock.timeZone()
        ).toIso()
    }

    fun inspectSystemGrayscale(): GrayscaleVerification = SystemGrayscaleHelper.verify(context)

    fun resolveDetectedPhoneApp(): DetectedPhoneApp? = DisciplinePhoneAppResolver.resolvePhoneApp(context)

    suspend fun setDisciplineModeEnabled(
        enabled: Boolean,
        usedMillisTodayOverride: Long? = null
    ): DisciplineToggleResult = withContext(Dispatchers.IO) {
        val currentPrefs = preferences.getSnapshot()
        val nowWall = vacationClock.wallTimeMillis()
        val todayIso = currentLogicalDateIso(currentPrefs.dayStartHour)

        if (enabled) {
            if (currentPrefs.vacationMode) {
                return@withContext DisciplineToggleResult.BlockedVacationModeActive
            }
            if (!DisciplinePolicy.canEnableDiscipline(currentPrefs.dailyGoalMinutes, vacationModeActive = false)) {
                return@withContext DisciplineToggleResult.BlockedLimitExceedsMax(
                    currentLimitMinutes = currentPrefs.dailyGoalMinutes,
                    maxAllowedMinutes = DisciplinePolicy.MAX_DISCIPLINE_DAILY_LIMIT_MINUTES
                )
            }
            val result = preferences.setDisciplineModeEnabled(true, nowWallMs = nowWall)
            val live = liveUsageEngine.liveUsage.value
            val usedToday = usedMillisTodayOverride ?: if (live.hasUsagePermission && live.logicalDate.toIso() == todayIso) {
                live.totalMillis
            } else {
                0L
            }
            if (DisciplinePolicy.isDailyLimitEnforced(
                    disciplineEnabled = true,
                    usedMillisToday = usedToday,
                    dailyGoalMinutes = currentPrefs.dailyGoalMinutes,
                    latchedDateIso = currentPrefs.disciplineDailyLimitLatchDateIso,
                    todayDateIso = todayIso
                )
            ) {
                preferences.latchDisciplineDailyLimitReached(todayIso)
            }
            GuardAccessibilityService.requestFocusedContentSync()
            return@withContext DisciplineToggleResult.Updated(result)
        } else {
            val live = liveUsageEngine.liveUsage.value
            val usedToday = usedMillisTodayOverride ?: if (live.hasUsagePermission && live.logicalDate.toIso() == todayIso) {
                live.totalMillis
            } else {
                0L
            }
            val canDisable = DisciplinePolicy.canDisableDiscipline(
                usedMillisToday = usedToday,
                dailyGoalMinutes = currentPrefs.dailyGoalMinutes,
                latchedDateIso = currentPrefs.disciplineDailyLimitLatchDateIso,
                todayDateIso = todayIso
            )
            if (!canDisable) {
                val pct = DisciplinePolicy.dailyUsagePercent(usedToday, currentPrefs.dailyGoalMinutes)
                return@withContext DisciplineToggleResult.BlockedUsageAtOrAboveHalf(
                    usedPercent = pct.coerceAtLeast(DisciplinePolicy.DISCIPLINE_DISABLE_MAX_USAGE_PERCENT)
                )
            }
            val result = preferences.setDisciplineModeEnabled(false, nowWallMs = nowWall)
            GuardAccessibilityService.requestFocusedContentSync()
            return@withContext DisciplineToggleResult.Updated(result)
        }
    }

    suspend fun activateObsessionMode(
        grayscaleOverride: GrayscaleVerification? = null
    ): ObsessionActivationResult = withContext(Dispatchers.IO) {
        val verification = grayscaleOverride ?: inspectSystemGrayscale()
        val result = preferences.activateObsessionMode(
            grayscale = verification,
            nowWallMs = vacationClock.wallTimeMillis()
        )
        if (result is ObsessionActivationResult.Activated) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        result
    }

    suspend fun deactivateObsessionMode(): DisciplineModeState = withContext(Dispatchers.IO) {
        val result = preferences.deactivateObsessionMode()
        GuardAccessibilityService.requestFocusedContentSync()
        result
    }

    suspend fun revalidateDisciplineAndObsession(
        grayscaleOverride: GrayscaleVerification? = null
    ): DisciplineReconcileResult = withContext(Dispatchers.IO) {
        val prefs = preferences.getSnapshot()
        val todayIso = currentLogicalDateIso(prefs.dayStartHour)
        val verification = grayscaleOverride ?: inspectSystemGrayscale()
        val result = preferences.reconcileDisciplineAndObsession(
            grayscale = verification,
            todayDateIso = todayIso
        )
        if (result.changed) {
            GuardAccessibilityService.requestFocusedContentSync()
        }
        result
    }

    companion object {
        @Volatile
        private var INSTANCE: IsleRepository? = null

        fun getInstance(context: Context): IsleRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: IsleRepository(
                    context = context.applicationContext,
                    database = IsleDatabase.getInstance(context),
                    preferences = IslePreferences(context.applicationContext),
                    usageTracker = UsageTracker(context.applicationContext)
                ).also { INSTANCE = it }
            }
        }

        internal fun createForTest(
            context: Context,
            database: IsleDatabase,
            preferences: IslePreferences,
            backupDirOverride: File,
            clockOverride: VacationClock? = null,
            usageSnapshotOverride: ((IsleDate, Set<String>, Int, Boolean) -> DayUsageSnapshot)? = null,
            hasUsagePermissionOverride: (() -> Boolean)? = null,
            usageEventSourceOverride: UsageEventSource? = null
        ): IsleRepository = IsleRepository(
            context = context.applicationContext,
            database = database,
            preferences = preferences,
            usageTracker = UsageTracker(context.applicationContext),
            backupDirOverride = backupDirOverride,
            clockOverride = clockOverride,
            usageSnapshotOverride = usageSnapshotOverride,
            hasUsagePermissionOverride = hasUsagePermissionOverride,
            usageEventSourceOverride = usageEventSourceOverride
        )
    }
}
