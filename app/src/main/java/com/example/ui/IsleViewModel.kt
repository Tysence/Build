package com.example.ui

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.backup.AutoBackupRestoreResult
import com.example.data.backup.AutoBackupScheduler
import com.example.data.backup.BackupExportResult
import com.example.data.backup.BackupImportResult
import com.example.data.local.AppLimitEntity
import com.example.data.local.AppUsageSlice
import com.example.data.local.BlockedAppEntity
import com.example.data.local.ClaimedFocusCompletion
import com.example.data.local.CustomNotificationEntity
import com.example.data.local.DailyThoughtEntity
import com.example.data.local.DailyUsageEntity
import com.example.data.local.ExcludedAppEntity
import com.example.data.local.FocusSessionEntity
import com.example.data.local.FocusedWebsiteEntity
import com.example.data.local.FocusedYouTubeChannelEntity
import com.example.data.local.IslePrefsState
import com.example.data.local.NoteType
import com.example.data.local.PlacedPieceEntity
import com.example.data.local.PlannedBlockEntity
import com.example.data.local.TopAppsCodec
import com.example.data.local.UserNoteEntity
import com.example.data.usage.LaunchableAppInfo
import com.example.data.usage.LiveUsage
import com.example.data.usage.MidnightScheduler
import com.example.R
import com.example.data.local.FocusBackgroundStorage
import com.example.domain.AndroidVacationClock
import com.example.domain.ErasePieceResult
import com.example.domain.ExpandIslandResult
import com.example.domain.ExpansionSpec
import com.example.domain.FocusBackgroundPreset
import com.example.domain.FocusMode
import com.example.domain.FocusSessionPolicy
import com.example.domain.FocusTimerStyle
import com.example.domain.IslandCatalog
import com.example.domain.IslandEconomy
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.domain.IsleDate
import com.example.domain.IsleRepository
import com.example.domain.PlacePieceResult
import com.example.domain.StreakCalculator
import com.example.domain.StreakSummary
import com.example.domain.TimeOfDay
import com.example.domain.TimeOfDayOverride
import com.example.domain.VacationMutationResult
import com.example.domain.VacationPolicy
import com.example.domain.VacationToggleDecision
import com.example.domain.WeatherState
import com.example.domain.discipline.DisciplinePolicy
import com.example.guard.GuardAccessibilityService
import com.example.domain.discipline.DisciplineToggleResult
import com.example.domain.discipline.DisciplineUiState
import com.example.domain.discipline.GrayscaleVerification
import com.example.domain.discipline.ObsessionActivationResult
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentSettings
import com.example.domain.focused.FocusedContentStatus
import com.example.domain.focused.FocusedContentStatusEvaluator
import com.example.domain.focused.SocialPlatform
import com.example.domain.focused.WebsiteListType
import com.example.domain.focused.WebsiteValidationResult
import com.example.domain.focused.YouTubeValidationResult
import com.example.guard.GuardAccessibilityHelper
import com.example.guard.SystemGrayscaleHelper
import com.example.guard.SystemGrayscaleObserver
import com.example.security.AppLockController
import com.example.security.AppLockStorage
import com.example.security.AppLockUiState
import com.example.ui.island.IslandAssetManager
import com.example.ui.island.IsoMetrics
import com.example.ui.island.LoadedSprite
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.AccentOption
import com.example.ui.theme.AppIconColorMode
import com.example.ui.theme.AppIconManager
import com.example.ui.theme.AutoBackupFrequency
import com.example.ui.theme.BackgroundStyle
import com.example.ui.theme.CheckStyle
import com.example.ui.theme.ColorThemePreset
import com.example.ui.theme.CompletionEffect
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LanguageMode
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.TrendStartView
import com.example.widget.AllWidgetCustomizations
import com.example.widget.BuildWidgetType
import com.example.widget.BuildWidgetUpdater
import com.example.widget.WidgetCustomization
import com.example.widget.WidgetIntentHelper
import com.example.widget.WidgetPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface CelebrationEvent {
    data class DayFinishedUnderGoal(val energyBanked: Int, val coinsEarned: Int) : CelebrationEvent
}

sealed interface VacationToastEvent {
    data class OverThreshold(val usedPercent: Int) : VacationToastEvent
    data class Locked(val unlockTimeFormatted: String) : VacationToastEvent
}

sealed interface ExternalPickerRequest {
    data object PickProfilePhoto : ExternalPickerRequest
    data object PickNotePhoto : ExternalPickerRequest
    data object CaptureNotePhoto : ExternalPickerRequest
    data class PickWidgetBackground(val widgetType: BuildWidgetType) : ExternalPickerRequest
    data object PickFocusBackground : ExternalPickerRequest
    data class ExportBackup(val suggestedFileName: String) : ExternalPickerRequest
    data object ImportBackup : ExternalPickerRequest
}

data class NoteDraftState(
    val isOpen: Boolean = false,
    val editingNoteId: Long = 0L,
    val type: NoteType = NoteType.NOTE,
    val content: String = "",
    val photoPaths: List<String> = emptyList(),
    val newlyAddedPhotoPaths: List<String> = emptyList(),
    val timeMinutesOfDay: Int = -1,
    val dateIso: String = ""
)

sealed interface DataStatusEvent {
    data class Export(val result: BackupExportResult) : DataStatusEvent
    data class Import(val result: BackupImportResult) : DataStatusEvent
    data object ClearProgressDone : DataStatusEvent
    data object ResetAllDone : DataStatusEvent
    data object PickerUnavailable : DataStatusEvent
}

data class PopInAnimEvent(
    val piece: PlacedPieceEntity,
    val timestampMs: Long = System.currentTimeMillis()
)

data class FadeOutAnimEvent(
    val piece: PlacedPieceEntity,
    val timestampMs: Long = System.currentTimeMillis()
)

data class IslandTransientFeedback(
    val insufficientFundsTick: Int = 0,
    val lastPopIn: PopInAnimEvent? = null,
    val lastFadeOut: FadeOutAnimEvent? = null,
    val lastRefundCoins: Int = 0,
    val lastRefundTick: Int = 0
)

data class FocusedContentUiState(
    val settings: FocusedContentSettings = FocusedContentSettings(),
    val youtubeChannels: List<FocusedYouTubeChannelEntity> = emptyList(),
    val websites: List<FocusedWebsiteEntity> = emptyList(),
    val environment: FocusedContentEnvironment = FocusedContentEnvironment()
) {
    val allowlistWebsites: List<FocusedWebsiteEntity>
        get() = websites.filter { it.listTypeEnum == WebsiteListType.ALLOWLIST }

    val blocklistWebsites: List<FocusedWebsiteEntity>
        get() = websites.filter { it.listTypeEnum == WebsiteListType.BLOCKLIST }

    val overallStatus: FocusedContentStatus
        get() = FocusedContentStatusEvaluator.overallStatus(settings, websites, environment)

    val youtubeStatus: FocusedContentStatus
        get() = FocusedContentStatusEvaluator.youtubeStatus(settings, environment)

    val socialStatus: FocusedContentStatus
        get() = FocusedContentStatusEvaluator.socialCategoryStatus(settings, environment)

    val browserStatus: FocusedContentStatus
        get() = FocusedContentStatusEvaluator.browserStatus(settings, websites, environment)

    fun socialPlatformStatus(platform: SocialPlatform): FocusedContentStatus =
        FocusedContentStatusEvaluator.socialPlatformStatus(platform, settings, environment)
}

data class IsleUiState(
    val isReady: Boolean = false,
    val prefs: IslePrefsState = IslePrefsState(),
    val hasUsagePermission: Boolean = false,
    val todayMillis: Long = 0L,
    val todayMinutes: Int = 0,
    val todayDate: IsleDate = IsleDate.today(),
    val todayEnergy: Int = IslandEconomy.STARTING_DAILY_ENERGY,
    val todayApps: List<AppUsageSlice> = emptyList(),
    val selectedDate: IsleDate = IsleDate.today(),
    val selectedDateApps: List<AppUsageSlice> = emptyList(),
    val history: List<DailyUsageEntity> = emptyList(),
    val excludedApps: List<ExcludedAppEntity> = emptyList(),
    val appLimits: Map<String, AppLimitEntity> = emptyMap(),
    val blockedApps: Map<String, BlockedAppEntity> = emptyMap(),
    val plannedBlocks: List<PlannedBlockEntity> = emptyList(),
    val launchableApps: List<LaunchableAppInfo> = emptyList(),
    val streak: StreakSummary = StreakSummary(),
    val weather: WeatherState = WeatherState.SUNNY,
    val timeOfDay: TimeOfDay = TimeOfDay.DAY,
    // Isometric Sprite Builder state
    val islandCatalog: List<IslandItemSpec> = IslandCatalog.defaultItems,
    val loadedSprites: Map<String, LoadedSprite> = emptyMap(),
    val terrainRefWidthPx: Float = 64f,
    val placedPieces: List<PlacedPieceEntity> = emptyList(),
    val occupancyIndex: IslandMapEngine.OccupancyIndex = IslandMapEngine.OccupancyIndex(emptyList()),
    val islandLevel: Int = 0,
    val piecesBuiltCount: Int = 0,
    val builtTileCount: Int = 16,
    val nextExpansion: ExpansionSpec? = IslandEconomy.nextExpansionCost(0),
    val islandFeedback: IslandTransientFeedback = IslandTransientFeedback(),
    // Backup state
    val hasLocalAutoBackup: Boolean = false,
    // Celebrations & Confetti
    val celebration: CelebrationEvent? = null,
    val confettiBurstCounter: Int = 0,
    // Vacation lock & confirmation dialog state
    val isVacationLocked: Boolean = false,
    val pendingVacationConfirmTime: String? = null,
    // Accessibility guard & persisted Focus session state
    val hasAccessibilityPermission: Boolean = false,
    val showGuardPermissionCard: Boolean = false,
    val isFocusSheetOpen: Boolean = false,
    val isFocusSessionActive: Boolean = false,
    val focusSessions: List<FocusSessionEntity> = emptyList(),
    val dailyThoughts: Map<String, DailyThoughtEntity> = emptyMap(),
    val userNotes: List<UserNoteEntity> = emptyList(),
    val customNotifications: List<CustomNotificationEntity> = emptyList()
)

class IsleViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = IsleRepository.getInstance(application)
    private val assetManager = IslandAssetManager.getInstance(application)
    private val appLockStorage = AppLockStorage(application)
    val appLockController = AppLockController(appLockStorage)
    val appLockState: StateFlow<AppLockUiState> = appLockController.state

    val liveUsageFlow: StateFlow<LiveUsage> = repo.liveUsageEngine.liveUsage
    val liveTodayMillis: StateFlow<Long> = liveUsageFlow
        .map { it.totalMillis }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0L
        )
    private val launchableAppsFlow = MutableStateFlow<List<LaunchableAppInfo>>(emptyList())
    private val selectedDateFlow = MutableStateFlow(IsleDate.today())
    private val selectedDateAppsFlow = MutableStateFlow<List<AppUsageSlice>>(emptyList())
    private val catalogFlow = MutableStateFlow<List<IslandItemSpec>>(IslandCatalog.defaultItems)
    private val spritesFlow = MutableStateFlow<Map<String, LoadedSprite>>(emptyMap())
    private val terrainRefWidthFlow = MutableStateFlow(64f)
    private val islandFeedbackFlow = MutableStateFlow(IslandTransientFeedback())
    private val activeCelebration = MutableStateFlow<CelebrationEvent?>(null)
    private val confettiCounter = MutableStateFlow(0)
    private val isInitialized = MutableStateFlow(false)
    private val hasAutoBackupFlow = MutableStateFlow(false)
    private val pendingVacationConfirmTimeFlow = MutableStateFlow<String?>(null)
    private val hasAccessibilityFlow = MutableStateFlow(false)
    private val showGuardPermissionCardFlow = MutableStateFlow(false)
    private val focusSheetOpenFlow = MutableStateFlow(false)
    private val _isFocusSessionLocked = MutableStateFlow(false)
    val isFocusSessionLocked: StateFlow<Boolean> = _isFocusSessionLocked.asStateFlow()
    private val _showFocusStopNoLockDialog = MutableStateFlow(false)
    val showFocusStopNoLockDialog: StateFlow<Boolean> = _showFocusStopNoLockDialog.asStateFlow()
    private val _isRefreshingUsage = MutableStateFlow(false)
    val isRefreshingUsage: StateFlow<Boolean> = _isRefreshingUsage.asStateFlow()
    private val _vacationToastEvents = MutableSharedFlow<VacationToastEvent>(extraBufferCapacity = 4)
    val vacationToastEvents: SharedFlow<VacationToastEvent> = _vacationToastEvents.asSharedFlow()
    private val _pickerRequests = MutableSharedFlow<ExternalPickerRequest>(extraBufferCapacity = 4)
    val pickerRequests: SharedFlow<ExternalPickerRequest> = _pickerRequests.asSharedFlow()
    private val _dataStatusEvent = MutableStateFlow<DataStatusEvent?>(null)
    val dataStatusEvent: StateFlow<DataStatusEvent?> = _dataStatusEvent.asStateFlow()
    private val _profilePhotoErrorEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val profilePhotoErrorEvents: SharedFlow<Int> = _profilePhotoErrorEvents.asSharedFlow()
    private val _isNotesOpen = MutableStateFlow(false)
    val isNotesOpen: StateFlow<Boolean> = _isNotesOpen.asStateFlow()
    private val _notesSelectedDate = MutableStateFlow(IsleDate.today())
    val notesSelectedDate: StateFlow<IsleDate> = _notesSelectedDate.asStateFlow()
    private val _noteDraft = MutableStateFlow(NoteDraftState())
    val noteDraft: StateFlow<NoteDraftState> = _noteDraft.asStateFlow()
    private val widgetPrefsStore = WidgetPreferencesStore(application)
    val widgetCustomizations: StateFlow<AllWidgetCustomizations> = widgetPrefsStore.allCustomizationsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AllWidgetCustomizations()
        )
    private val _importedWidgetImagePath = MutableStateFlow<Pair<BuildWidgetType, String>?>(null)
    val importedWidgetImagePath: StateFlow<Pair<BuildWidgetType, String>?> = _importedWidgetImagePath.asStateFlow()
    private val _pendingWidgetTabRoute = MutableStateFlow<String?>(null)
    val pendingWidgetTabRoute: StateFlow<String?> = _pendingWidgetTabRoute.asStateFlow()
    private val focusedEnvironmentFlow = MutableStateFlow(FocusedContentEnvironment())
    val focusedContentState: StateFlow<FocusedContentUiState> = combine(
        repo.prefsFlow.map { it.focusedContentSettings }.distinctUntilChanged(),
        repo.focusedYoutubeChannelsFlow,
        repo.focusedWebsitesFlow,
        focusedEnvironmentFlow
    ) { settings, channels, websites, env ->
        FocusedContentUiState(
            settings = settings,
            youtubeChannels = channels,
            websites = websites,
            environment = env
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FocusedContentUiState()
    )
    private val grayscaleVerificationFlow = MutableStateFlow(repo.inspectSystemGrayscale())
    private val lastObsessionFailureFlow = MutableStateFlow<GrayscaleVerification?>(null)
    private val obsessionAutoDeactivatedFlow = MutableStateFlow(false)
    private val grayscaleObserver = SystemGrayscaleObserver(application) { verification ->
        onSystemGrayscaleChanged(verification)
    }
    private val vacationClock = AndroidVacationClock(application)
    private var launcherIconSyncJob: Job? = null
    private var vacationAutoEndJob: Job? = null
    private var focusCompletionJob: Job? = null
    private val focusCompletionMutex = Mutex()
    private var focusedTimerExpiryJob: Job? = null
    private var focusedMidnightResetJob: Job? = null

    // Deduplicate 1-second totalMillis ticks so uiState only recomputes when minute/slices/date/permission/signal changes
    private val uiLiveUsageFlow = liveUsageFlow.distinctUntilChanged { a, b ->
        a.totalMinutes == b.totalMinutes &&
            a.logicalDate == b.logicalDate &&
            a.hasUsagePermission == b.hasUsagePermission &&
            a.hasOsSignal == b.hasOsSignal &&
            (a.capturedAtElapsed > 0L) == (b.capturedAtElapsed > 0L) &&
            a.appSlices == b.appSlices
    }

    private val liveDataFlow = combine(
        uiLiveUsageFlow,
        launchableAppsFlow,
        combine(selectedDateFlow, selectedDateAppsFlow) { d, apps -> d to apps }
    ) { liveUsage, launchable, selPair ->
        LiveBundle(liveUsage, launchable, selPair.first, selPair.second)
    }

    private val notesAndBlocksFlow = combine(
        repo.plannedBlocksFlow,
        repo.focusSessionsFlow,
        repo.dailyThoughtsFlow,
        repo.userNotesFlow,
        combine(repo.blockedAppsFlow, repo.customNotificationsFlow) { blocked, notifs ->
            blocked to notifs
        }
    ) { blocks, sessions, thoughts, notes, blockedAndNotifs ->
        NotesAndBlocksBundle(
            plannedBlocks = blocks,
            focusSessions = sessions,
            dailyThoughts = thoughts.associateBy { it.dateIso },
            userNotes = notes,
            blockedApps = blockedAndNotifs.first.associateBy { it.packageName },
            customNotifications = blockedAndNotifs.second
        )
    }

    private val dbDataFlow = combine(
        repo.historyFlow,
        repo.excludedAppsFlow,
        repo.appLimitsFlow,
        repo.placedPiecesFlow,
        notesAndBlocksFlow
    ) { history, excluded, limits, pieces, extras ->
        DbBundle(
            history = history,
            excludedApps = excluded,
            appLimits = limits.associateBy { it.packageName },
            blockedApps = extras.blockedApps,
            placedPieces = pieces,
            occupancyIndex = IslandMapEngine.OccupancyIndex(pieces),
            plannedBlocks = extras.plannedBlocks,
            focusSessions = extras.focusSessions,
            dailyThoughts = extras.dailyThoughts,
            userNotes = extras.userNotes,
            customNotifications = extras.customNotifications
        )
    }

    private val guardExtrasFlow = combine(
        hasAutoBackupFlow,
        pendingVacationConfirmTimeFlow,
        hasAccessibilityFlow,
        showGuardPermissionCardFlow,
        focusSheetOpenFlow
    ) { hasBackup, pendingTime, hasAcc, showGuardCard, focusOpen ->
        GuardExtrasBundle(hasBackup, pendingTime, hasAcc, showGuardCard, focusOpen)
    }

    private val islandExtrasFlow = combine(
        combine(catalogFlow, spritesFlow, terrainRefWidthFlow) { cat, spr, refW -> Triple(cat, spr, refW) },
        islandFeedbackFlow,
        combine(activeCelebration, confettiCounter, isInitialized) { cel, burst, ready ->
            Triple(cel, burst, ready)
        },
        guardExtrasFlow
    ) { assetTriple, feedback, triple, guardExtras ->
        IslandExtrasBundle(
            catalog = assetTriple.first,
            sprites = assetTriple.second,
            terrainRefWidthPx = assetTriple.third,
            feedback = feedback,
            celebration = triple.first,
            confettiCounter = triple.second,
            isReady = triple.third,
            hasLocalAutoBackup = guardExtras.hasLocalAutoBackup,
            pendingVacationConfirmTime = guardExtras.pendingVacationConfirmTime,
            hasAccessibilityPermission = guardExtras.hasAccessibilityPermission,
            showGuardPermissionCard = guardExtras.showGuardPermissionCard,
            isFocusSheetOpen = guardExtras.isFocusSheetOpen
        )
    }

    val uiState: StateFlow<IsleUiState> = combine(
        repo.prefsFlow,
        dbDataFlow,
        liveDataFlow,
        islandExtrasFlow
    ) { prefs, db, live, extras ->
        val snapshot = live.usage
        val today = snapshot.logicalDate
        val todayIso = today.toIso()
        val existingTodayRec = db.history.firstOrNull { it.dateIso == todayIso }
        val hasAuthoritativeLive = snapshot.hasUsagePermission &&
            snapshot.hasOsSignal &&
            snapshot.capturedAtElapsed > 0L
        val useFinalizedToday = existingTodayRec?.isFinalized == true
        val preserveStoredToday = !useFinalizedToday && !hasAuthoritativeLive && existingTodayRec != null

        val minutes = when {
            useFinalizedToday -> existingTodayRec!!.screenTimeMinutes
            preserveStoredToday -> existingTodayRec!!.screenTimeMinutes
            else -> snapshot.totalMinutes
        }
        val todayMillis = when {
            useFinalizedToday -> existingTodayRec!!.screenTimeMinutes.toLong() * 60_000L
            preserveStoredToday -> existingTodayRec!!.screenTimeMinutes.toLong() * 60_000L
            else -> snapshot.totalMillis
        }
        val goal = prefs.dailyGoalMinutes
        val energy = if (prefs.vacationMode) 0 else IslandEconomy.calculateDailyEnergy(minutes, goal)
        val weather = IslandEconomy.resolveWeather(minutes, goal, prefs.vacationMode)
        val timeOfDay = IslandEconomy.resolveTimeOfDay(prefs.timeOverride)

        // Overlay the single live snapshot onto today's history record so Trend hero, ring,
        // chart, Stats, Island, Plan, and app list always show identical numbers, while
        // never clobbering finalized records or valid stored totals with a no-signal read.
        val isUnderToday = !prefs.vacationMode && minutes <= goal
        val topAppsEncoded = TopAppsCodec.encode(snapshot.appSlices)
        val syncedHistory = buildList(db.history.size + 1) {
            var replaced = false
            for (rec in db.history) {
                if (rec.dateIso == todayIso) {
                    if (!rec.isFinalized && hasAuthoritativeLive) {
                        add(
                            rec.copy(
                                screenTimeMinutes = minutes,
                                goalMinutes = goal,
                                energyRemaining = energy,
                                isUnderGoal = isUnderToday,
                                isVacation = prefs.vacationMode,
                                topAppsSummary = topAppsEncoded
                            )
                        )
                    } else {
                        add(rec)
                    }
                    replaced = true
                } else {
                    add(rec)
                }
            }
            if (!replaced && hasAuthoritativeLive) {
                add(
                    DailyUsageEntity(
                        dateIso = todayIso,
                        screenTimeMinutes = minutes,
                        goalMinutes = goal,
                        energyRemaining = energy,
                        coinsEarned = 0,
                        isUnderGoal = isUnderToday,
                        isVacation = prefs.vacationMode,
                        isFinalized = false,
                        topAppsSummary = topAppsEncoded
                    )
                )
            }
        }

        val occupancy = db.occupancyIndex
        val islandLevel = IslandEconomy.calculateIslandLevel(occupancy.piecesBuiltCount)
        val nextExp = IslandEconomy.nextExpansionCost(prefs.islandExpansionRing)

        val streak = StreakCalculator.calculate(
            records = syncedHistory,
            today = today,
            vacationActiveToday = prefs.vacationMode
        )

        val resolvedSelectedApps = if (live.selectedDate == today) {
            snapshot.appSlices
        } else {
            live.selectedDateApps
        }

        val nowWall = vacationClock.wallTimeMillis()
        val isVacLocked = VacationPolicy.isLockActive(
            state = prefs.vacationLockState,
            nowWallMs = nowWall,
            nowElapsedMs = vacationClock.elapsedRealtimeMillis(),
            currentBootCount = vacationClock.bootCount()
        )
        val isFocusActive = prefs.focusSessionState.isActiveAt(nowWall)

        IsleUiState(
            isReady = extras.isReady,
            prefs = prefs,
            hasUsagePermission = snapshot.hasUsagePermission,
            todayMillis = todayMillis,
            todayMinutes = minutes,
            todayDate = today,
            todayEnergy = energy,
            todayApps = snapshot.appSlices,
            selectedDate = live.selectedDate,
            selectedDateApps = resolvedSelectedApps,
            history = syncedHistory,
            excludedApps = db.excludedApps,
            appLimits = db.appLimits,
            blockedApps = db.blockedApps,
            plannedBlocks = db.plannedBlocks,
            launchableApps = live.launchableApps,
            streak = streak,
            weather = weather,
            timeOfDay = timeOfDay,
            islandCatalog = extras.catalog,
            loadedSprites = extras.sprites,
            terrainRefWidthPx = extras.terrainRefWidthPx,
            placedPieces = db.placedPieces,
            occupancyIndex = occupancy,
            islandLevel = islandLevel,
            piecesBuiltCount = occupancy.piecesBuiltCount,
            builtTileCount = occupancy.builtTileCount,
            nextExpansion = nextExp,
            islandFeedback = extras.feedback,
            hasLocalAutoBackup = extras.hasLocalAutoBackup,
            celebration = extras.celebration,
            confettiBurstCounter = extras.confettiCounter,
            isVacationLocked = isVacLocked,
            pendingVacationConfirmTime = extras.pendingVacationConfirmTime,
            hasAccessibilityPermission = extras.hasAccessibilityPermission,
            showGuardPermissionCard = extras.showGuardPermissionCard,
            isFocusSheetOpen = extras.isFocusSheetOpen || isFocusActive,
            isFocusSessionActive = isFocusActive,
            focusSessions = db.focusSessions,
            dailyThoughts = db.dailyThoughts,
            userNotes = db.userNotes,
            customNotifications = db.customNotifications
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = IsleUiState()
    )

    val disciplineState: StateFlow<DisciplineUiState> = combine(
        uiState,
        focusedEnvironmentFlow,
        grayscaleVerificationFlow,
        lastObsessionFailureFlow,
        obsessionAutoDeactivatedFlow
    ) { ui, env, grayscale, lastFailure, autoDeactivated ->
        val prefs = ui.prefs
        val todayIso = ui.todayDate.toIso()
        val dailyEnforced = DisciplinePolicy.isDailyLimitEnforced(
            disciplineEnabled = prefs.disciplineModeEnabled,
            usedMillisToday = ui.todayMillis,
            dailyGoalMinutes = prefs.dailyGoalMinutes,
            latchedDateIso = prefs.disciplineDailyLimitLatchDateIso,
            todayDateIso = todayIso
        )
        val isVacationActive = prefs.vacationMode
        val canEnable = DisciplinePolicy.canEnableDiscipline(
            dailyGoalMinutes = prefs.dailyGoalMinutes,
            vacationModeActive = isVacationActive
        )
        val canDisable = DisciplinePolicy.canDisableDiscipline(
            usedMillisToday = ui.todayMillis,
            dailyGoalMinutes = prefs.dailyGoalMinutes,
            latchedDateIso = prefs.disciplineDailyLimitLatchDateIso,
            todayDateIso = todayIso
        )
        val usagePct = DisciplinePolicy.dailyUsagePercent(
            usedMillisToday = ui.todayMillis,
            dailyGoalMinutes = prefs.dailyGoalMinutes
        )
        val detectedPhone = repo.resolveDetectedPhoneApp()
        DisciplineUiState(
            disciplineEnabled = prefs.disciplineModeEnabled,
            obsessionEnabled = prefs.obsessionModeEnabled,
            previousDesignStyle = prefs.disciplineModeState.previousDesignStyle,
            disciplineStartedAtMs = prefs.disciplineStartedAtMs,
            obsessionStartedAtMs = prefs.obsessionStartedAtMs,
            disciplineFocusSessions = prefs.disciplineFocusSessions,
            grayscaleVerification = grayscale,
            lastObsessionFailure = lastFailure,
            obsessionDeactivatedByGrayscale = autoDeactivated,
            hasUsagePermission = ui.hasUsagePermission,
            hasAccessibilityPermission = ui.hasAccessibilityPermission,
            isAccessibilityServiceConnected = env.isAccessibilityServiceConnected,
            isFocusSessionActive = ui.isFocusSessionActive,
            isDailyLimitEnforced = dailyEnforced,
            todayMillis = ui.todayMillis,
            todayMinutes = ui.todayMinutes,
            dailyLimitMinutes = prefs.dailyGoalMinutes,
            dailyUsagePercent = usagePct,
            canEnableDiscipline = canEnable,
            canDisableDiscipline = canDisable,
            isVacationModeActive = isVacationActive,
            dayStartHour = prefs.dayStartHour,
            detectedPhoneAppName = detectedPhone?.appLabel.orEmpty(),
            detectedPhoneAppPackage = detectedPhone?.packageName.orEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DisciplineUiState()
    )

    init {
        grayscaleObserver.register()
        loadIslandAssetsAndSeed()
        revalidateDisciplineAndObsession()
        refreshUsageAndSync()
        observeVacationAutoEnd()
        observeFocusSession()
        observeFocusedContentTimers()
    }

    override fun onCleared() {
        grayscaleObserver.unregister()
        super.onCleared()
    }

    private fun observeFocusSession() {
        viewModelScope.launch {
            repo.prefsFlow
                .map { it.focusSessionState }
                .distinctUntilChanged()
                .collect { session ->
                    focusCompletionJob?.cancel()
                    val now = System.currentTimeMillis()

                    if (session.isCompletedUnclaimedAt(now)) {
                        _isFocusSessionLocked.value = false
                        launch { claimAndCompleteDueFocusSession(now) }
                        return@collect
                    }

                    val active = session.isActiveAt(now)
                    _isFocusSessionLocked.value = active
                    if (active) {
                        focusSheetOpenFlow.value = true
                        if (!session.isFlowtime && session.isRunningAt(now)) {
                            val waitMs = session.remainingMillisAt(now)
                            focusCompletionJob = viewModelScope.launch {
                                delay(waitMs + 150L)
                                claimAndCompleteDueFocusSession()
                            }
                        }
                    }
                }
        }
    }

    fun checkFocusCompletionIfDue() {
        viewModelScope.launch {
            claimAndCompleteDueFocusSession()
        }
    }

    private suspend fun claimAndCompleteDueFocusSession(
        nowWallMs: Long = System.currentTimeMillis()
    ): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        focusCompletionMutex.withLock {
            val claimed = repo.preferences.claimFocusSessionCompletionIfDue(nowWallMs)
                ?: return@withLock false
            _isFocusSessionLocked.value = false
            completeFocusSessionInternal(claimed)
            true
        }
    }

    private fun observeVacationAutoEnd() {
        viewModelScope.launch {
            repo.prefsFlow.collectLatest { prefs ->
                vacationAutoEndJob?.cancel()
                val lock = prefs.vacationLockState
                if (!lock.vacationMode) return@collectLatest

                val nowWall = vacationClock.wallTimeMillis()
                val nowElapsed = vacationClock.elapsedRealtimeMillis()
                val boot = vacationClock.bootCount()

                if (lock.lockedUntilWallMs <= 0L ||
                    VacationPolicy.isLockExpired(lock, nowWall, nowElapsed, boot)
                ) {
                    val finalized = repo.checkAndFinalizeExpiredVacation()
                    if (finalized) {
                        refreshUsageAndSync()
                    }
                    return@collectLatest
                }

                val remainingMs = VacationPolicy.remainingLockMillis(lock, nowWall, nowElapsed, boot)
                vacationAutoEndJob = viewModelScope.launch {
                    delay(remainingMs + 250L)
                    if (repo.checkAndFinalizeExpiredVacation()) {
                        refreshUsageAndSync()
                    }
                }
            }
        }
    }

    private fun observeFocusedContentTimers() {
        viewModelScope.launch {
            repo.prefsFlow
                .map { it.focusedContentSettings }
                .distinctUntilChanged()
                .collectLatest { settings ->
                    focusedTimerExpiryJob?.cancel()
                    focusedMidnightResetJob?.cancel()
                    val now = System.currentTimeMillis()
                    val needsDateStamp = (settings.youtubeTimerDateIso.isEmpty() && (settings.youtubeEnabled || settings.youtubeTimerMinutes > 0 || settings.youtubeEndAtMs > 0L || settings.youtubeRemainingMs > 0L || settings.youtubeTimerExhausted)) ||
                        (settings.socialTimerDateIso.isEmpty() && (settings.socialEnabled || settings.socialTimerMinutes > 0 || settings.socialEndAtMs > 0L || settings.socialRemainingMs > 0L || settings.socialTimerExhausted)) ||
                        (settings.browserTimerDateIso.isEmpty() && (settings.browserEnabled || settings.browserTimerMinutes > 0 || settings.browserEndAtMs > 0L || settings.browserRemainingMs > 0L || settings.browserTimerExhausted))
                    if (settings.hasAnyMidnightResetDueAt(now) || needsDateStamp) {
                        repo.resetFocusedTimersForNewDayIfDue(nowWallMs = now)
                        return@collectLatest
                    }
                    MidnightScheduler.scheduleNextFocusedMidnightReset(getApplication(), settings, now)
                    if (settings.hasAnyMidnightResettableState) {
                        val nextMidnight = FocusedContentSettings.nextLocalMidnightMillis(now)
                        val delayMs = (nextMidnight - now + 250L).coerceAtLeast(1_000L)
                        focusedMidnightResetJob = viewModelScope.launch {
                            delay(delayMs)
                            val triggerWall = System.currentTimeMillis()
                            repo.resetFocusedTimersForNewDayIfDue(nowWallMs = triggerWall)
                            val latest = repo.preferences.getSnapshot().focusedContentSettings
                            MidnightScheduler.scheduleNextFocusedMidnightReset(
                                context = getApplication(),
                                focusedSettings = latest,
                                nowWallMs = triggerWall
                            )
                        }
                    }
                    if (GuardAccessibilityService.isServiceConnected()) {
                        // GuardAccessibilityService owns the monotonic watch-only timer lifecycle.
                        return@collectLatest
                    }
                    // When Accessibility Service is disconnected (e.g. just launched, revoked, or OEM-killed),
                    // never count background/app-inactive time as watched: pause stale running timers safely.
                    if (settings.hasAnyActiveTimerAt(now)) {
                        repo.pauseAllRunningFocusedTimers(nowWallMs = now, notifyService = false)
                    } else if (settings.hasAnyExpiredTimerAt(now)) {
                        repo.expireElapsedFocusedTimers(nowWallMs = now, notifyService = false)
                    }
                }
        }
    }

    private fun pickStarterTerrainId(catalog: List<IslandItemSpec>): String {
        val terrainItems = catalog.filter { it.category.name == "TERRAIN" }
        return terrainItems.firstOrNull { it.id.contains("sand", ignoreCase = true) }?.id
            ?: terrainItems.firstOrNull()?.id
            ?: catalog.firstOrNull()?.id
            ?: IslandCatalog.STARTER_SAND_ID
    }

    private fun loadIslandAssetsAndSeed() {
        viewModelScope.launch {
            val dm = getApplication<Application>().resources.displayMetrics
            val initialMetrics = IsoMetrics.forViewport(
                viewportW = dm.widthPixels.toFloat(),
                viewportH = dm.heightPixels.toFloat(),
                settledZoom = 1.15f
            )
            val calibrated = assetManager.loadAndCalibrate(initialMetrics.tileW.roundToInt())
            catalogFlow.value = calibrated.catalog
            terrainRefWidthFlow.value = calibrated.terrainRefWidthPx
            spritesFlow.value = calibrated.sprites

            val starterSandId = pickStarterTerrainId(calibrated.catalog)
            val validIds = if (calibrated.usedFallbackCatalog) {
                emptySet()
            } else {
                calibrated.catalog.map { it.id }.toSet()
            }
            repo.ensureStarterIslandSeeded(starterSandId, validIds)
        }
    }

    /**
     * Re-decodes downsampled sprites at sharper resolution when the island cache tile width grows
     * after zoom settles.
     */
    fun updateSpriteDecodeTileWidth(cacheTilePx: Int) {
        viewModelScope.launch {
            val updated = assetManager.decodeSpritesForTileWidth(cacheTilePx)
            if (updated !== spritesFlow.value) {
                spritesFlow.value = updated
            }
        }
    }

    private fun triggerCompletionFeedback(
        playSound: Boolean = true,
        prefsOverride: IslePrefsState? = null
    ) {
        val prefs = prefsOverride ?: uiState.value.prefs
        if (prefs.completionEffect != CompletionEffect.NONE && !prefs.reduceMotion) {
            confettiCounter.value += 1
        }
        if (playSound && prefs.soundOnComplete) {
            viewModelScope.launch(Dispatchers.Default) {
                runCatching {
                    val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 48)
                    tg.startTone(ToneGenerator.TONE_PROP_ACK, 120)
                    delay(180)
                    tg.release()
                }
            }
        }
    }

    fun placePiece(spec: IslandItemSpec, gx: Int, gy: Int, flipped: Boolean) {
        viewModelScope.launch {
            when (val res = repo.placeIslandPiece(spec, gx, gy, flipped)) {
                is PlacePieceResult.Success -> {
                    islandFeedbackFlow.value = islandFeedbackFlow.value.copy(
                        lastPopIn = PopInAnimEvent(res.piece)
                    )
                }
                PlacePieceResult.InsufficientFunds -> {
                    notifyInsufficientFunds()
                }
                is PlacePieceResult.Invalid -> Unit
            }
        }
    }

    fun erasePieceAt(gx: Int, gy: Int) {
        viewModelScope.launch {
            val starterSandId = pickStarterTerrainId(catalogFlow.value)
            when (val res = repo.eraseIslandPieceAt(gx, gy, starterSandId)) {
                is ErasePieceResult.Success -> {
                    val cur = islandFeedbackFlow.value
                    islandFeedbackFlow.value = cur.copy(
                        lastFadeOut = FadeOutAnimEvent(res.erasedPiece),
                        lastRefundCoins = res.coinsRefunded,
                        lastRefundTick = if (res.coinsRefunded > 0) cur.lastRefundTick + 1 else cur.lastRefundTick
                    )
                }
                ErasePieceResult.NothingToErase -> Unit
            }
        }
    }

    fun expandIsland() {
        viewModelScope.launch {
            val starterSandId = pickStarterTerrainId(catalogFlow.value)
            when (repo.expandIsland(starterSandId)) {
                is ExpandIslandResult.Success -> Unit
                ExpandIslandResult.InsufficientFunds -> {
                    notifyInsufficientFunds()
                }
                is ExpandIslandResult.LevelLocked,
                ExpandIslandResult.AlreadyMaxExpanded -> Unit
            }
        }
    }

    fun notifyInsufficientFunds() {
        val cur = islandFeedbackFlow.value
        islandFeedbackFlow.value = cur.copy(
            insufficientFundsTick = cur.insufficientFundsTick + 1
        )
    }

    fun onAppResumed() {
        repo.liveUsageEngine.onAppResumed(triggerInitialRecompute = false)
        revalidateDisciplineAndObsession()
        refreshUsageAndSync()
    }

    fun onAppPaused() {
        repo.liveUsageEngine.onAppPaused()
    }

    fun onSystemScreenOrTimeChanged(
        screenInteractive: Boolean,
        isTimeOrTimezoneChange: Boolean
    ) {
        if (isTimeOrTimezoneChange) {
            refreshUsageAndSync()
        } else {
            val fgPkg = if (screenInteractive) getApplication<Application>().packageName else null
            repo.liveUsageEngine.onWindowOrScreenEvent(
                foregroundPackage = fgPkg,
                screenInteractive = screenInteractive
            )
            if (screenInteractive) {
                viewModelScope.launch {
                    repo.resetFocusedTimersForNewDayIfDue()
                    claimAndCompleteDueFocusSession()
                }
            }
        }
    }

    fun refreshUsageAndSync() {
        viewModelScope.launch {
            val prevLogicalToday = repo.liveUsageEngine.liveUsage.value.logicalDate
            repo.syncTodayAndRollover()
            repo.resetFocusedTimersForNewDayIfDue()
            val newLogicalToday = repo.liveUsageEngine.liveUsage.value.logicalDate
            if ((selectedDateFlow.value == prevLogicalToday && newLogicalToday != prevLogicalToday) ||
                selectedDateFlow.value > newLogicalToday
            ) {
                selectedDateFlow.value = newLogicalToday
            }

            val prefs = repo.preferences.getSnapshot()
            MidnightScheduler.scheduleNextRollover(
                context = getApplication(),
                dayStartHour = prefs.dayStartHour,
                vacationLockedUntilWallMs = prefs.vacationLockedUntil
            )
            MidnightScheduler.scheduleNextFocusedMidnightReset(
                context = getApplication(),
                focusedSettings = prefs.focusedContentSettings
            )
            runCatching {
                AutoBackupScheduler.syncSchedule(getApplication(), prefs.autoBackupFrequency)
            }
            runCatching {
                com.example.notifications.CustomNotificationScheduler.rescheduleAll(getApplication())
            }
            com.example.data.usage.UsageSyncScheduler.schedulePeriodicHarvest(getApplication())
            BuildWidgetUpdater.schedulePeriodicSync(getApplication())
            hasAutoBackupFlow.value = repo.hasLocalAutoBackup()

            val accEnabled = GuardAccessibilityHelper.isServiceEnabled(getApplication())
            hasAccessibilityFlow.value = accEnabled
            focusedEnvironmentFlow.value = repo.inspectFocusedContentEnvironment()
            val grayscaleCheck = repo.inspectSystemGrayscale()
            grayscaleVerificationFlow.value = grayscaleCheck
            val reconcileRes = repo.revalidateDisciplineAndObsession(grayscaleOverride = grayscaleCheck)
            if (reconcileRes.obsessionAutoDeactivated) {
                obsessionAutoDeactivatedFlow.value = true
            }
            if (accEnabled) {
                showGuardPermissionCardFlow.value = false
                if (prefs.guardPermissionPrompted) {
                    repo.preferences.setGuardPermissionPrompted(false)
                }
            }

            // Claim focus reward once if a running session completed while the app was closed.
            val claimedFocus = claimAndCompleteDueFocusSession()
            if (!claimedFocus) {
                val latestSession = repo.preferences.getSnapshot().focusSessionState
                if (latestSession.isActiveAt(System.currentTimeMillis())) {
                    _isFocusSessionLocked.value = true
                    focusSheetOpenFlow.value = true
                }
            }

            launchableAppsFlow.value = repo.getLaunchableApps()

            val sel = selectedDateFlow.value
            if (sel != newLogicalToday) {
                selectedDateAppsFlow.value = repo.readAppSlicesForDate(sel)
            }

            if (prefs.onboardingCompleted) {
                val pending = repo.preferences.consumePendingCelebration()
                if (pending != null) {
                    activeCelebration.value = CelebrationEvent.DayFinishedUnderGoal(
                        energyBanked = pending.energyBanked,
                        coinsEarned = pending.coinsEarned
                    )
                    triggerCompletionFeedback(prefsOverride = prefs)
                }
            }
            isInitialized.value = true
            viewModelScope.launch(Dispatchers.IO) {
                BuildWidgetUpdater.refreshAllWidgets(getApplication())
            }
        }
    }

    fun refreshScreenTimeNow() {
        if (_isRefreshingUsage.value) return
        viewModelScope.launch {
            _isRefreshingUsage.value = true
            val startedElapsedMs = SystemClock.elapsedRealtime()
            try {
                val prevLogicalToday = repo.liveUsageEngine.liveUsage.value.logicalDate
                repo.syncTodayAndRollover()
                val latestLive = repo.liveUsageEngine.liveUsage.value
                val newLogicalToday = latestLive.logicalDate
                if ((selectedDateFlow.value == prevLogicalToday && newLogicalToday != prevLogicalToday) ||
                    selectedDateFlow.value > newLogicalToday
                ) {
                    selectedDateFlow.value = newLogicalToday
                }

                val sel = selectedDateFlow.value
                if (sel == newLogicalToday) {
                    selectedDateAppsFlow.value = latestLive.appSlices
                } else {
                    selectedDateAppsFlow.value = repo.readAppSlicesForDate(sel)
                }

                val elapsed = SystemClock.elapsedRealtime() - startedElapsedMs
                val minVisibleMs = 550L
                if (elapsed < minVisibleMs) {
                    delay(minVisibleMs - elapsed)
                }
                viewModelScope.launch(Dispatchers.IO) {
                    BuildWidgetUpdater.refreshAllWidgets(getApplication())
                }
            } finally {
                _isRefreshingUsage.value = false
            }
        }
    }

    fun selectTrendDate(date: IsleDate) {
        selectedDateFlow.value = date
        val logicalToday = repo.liveUsageEngine.liveUsage.value.logicalDate
        if (date == logicalToday) {
            selectedDateAppsFlow.value = repo.liveUsageEngine.liveUsage.value.appSlices
            return
        }
        viewModelScope.launch {
            selectedDateAppsFlow.value = repo.readAppSlicesForDate(date)
        }
    }

    // Planned focus blocks
    fun addPlannedBlock(
        title: String,
        dateIso: String,
        startMinutesOfDay: Int,
        durationMinutes: Int,
        categoryName: String
    ) {
        viewModelScope.launch {
            repo.addPlannedBlock(title, dateIso, startMinutesOfDay, durationMinutes, categoryName)
        }
    }

    fun togglePlannedBlock(block: PlannedBlockEntity, dateIso: String) {
        viewModelScope.launch {
            repo.togglePlannedBlock(block, dateIso)
        }
    }

    fun deletePlannedBlock(id: Long) {
        viewModelScope.launch {
            repo.deletePlannedBlock(id)
        }
    }

    // Notes & day-specific Thoughts of the day (lives in ViewModel so App Lock never wipes drafts)
    fun openNotes(initialDate: IsleDate = uiState.value.todayDate) {
        _notesSelectedDate.value = initialDate
        _isNotesOpen.value = true
    }

    fun closeNotes() {
        cancelNoteDraft()
        _isNotesOpen.value = false
    }

    fun selectNotesDate(date: IsleDate) {
        _notesSelectedDate.value = date
    }

    fun saveDailyThought(dateIso: String, content: String) {
        viewModelScope.launch {
            repo.saveDailyThought(dateIso, content)
        }
    }

    fun deleteDailyThought(dateIso: String) {
        viewModelScope.launch {
            repo.deleteDailyThought(dateIso)
        }
    }

    fun openAddNote(dateIso: String = _notesSelectedDate.value.toIso()) {
        _noteDraft.value = NoteDraftState(
            isOpen = true,
            editingNoteId = 0L,
            type = NoteType.NOTE,
            content = "",
            photoPaths = emptyList(),
            newlyAddedPhotoPaths = emptyList(),
            timeMinutesOfDay = -1,
            dateIso = dateIso
        )
    }

    fun openEditNote(note: UserNoteEntity) {
        _noteDraft.value = NoteDraftState(
            isOpen = true,
            editingNoteId = note.id,
            type = note.noteType,
            content = note.content,
            photoPaths = note.photoPaths(),
            newlyAddedPhotoPaths = emptyList(),
            timeMinutesOfDay = note.timeMinutesOfDay,
            dateIso = note.dateIso
        )
    }

    fun updateNoteDraftType(type: NoteType) {
        _noteDraft.value = _noteDraft.value.copy(type = type)
    }

    fun updateNoteDraftContent(content: String) {
        val bounded = if (content.length > UserNoteEntity.MAX_CONTENT_LENGTH) {
            content.take(UserNoteEntity.MAX_CONTENT_LENGTH)
        } else {
            content
        }
        _noteDraft.value = _noteDraft.value.copy(content = bounded)
    }

    fun updateNoteDraftTime(timeMinutesOfDay: Int) {
        val valid = if (timeMinutesOfDay in 0..1439) timeMinutesOfDay else -1
        _noteDraft.value = _noteDraft.value.copy(timeMinutesOfDay = valid)
    }

    fun removeDraftNotePhoto(path: String) {
        val cur = _noteDraft.value
        val wasNewlyAdded = path in cur.newlyAddedPhotoPaths
        _noteDraft.value = cur.copy(
            photoPaths = cur.photoPaths.filterNot { it == path },
            newlyAddedPhotoPaths = cur.newlyAddedPhotoPaths.filterNot { it == path }
        )
        if (wasNewlyAdded) {
            viewModelScope.launch { repo.deleteNotePhotoFiles(listOf(path)) }
        }
    }

    fun cancelNoteDraft() {
        val cur = _noteDraft.value
        if (cur.newlyAddedPhotoPaths.isNotEmpty()) {
            val orphans = cur.newlyAddedPhotoPaths
            viewModelScope.launch { repo.deleteNotePhotoFiles(orphans) }
        }
        _noteDraft.value = NoteDraftState(isOpen = false)
    }

    fun saveNoteDraft() {
        val draft = _noteDraft.value
        val cleanText = draft.content.trim()
        if (cleanText.isEmpty()) return
        val targetDateIso = draft.dateIso.ifBlank { uiState.value.todayDate.toIso() }
        _noteDraft.value = NoteDraftState(isOpen = false)
        viewModelScope.launch {
            repo.saveUserNote(
                id = draft.editingNoteId,
                type = draft.type,
                content = cleanText,
                photoPaths = emptyList(),
                timeMinutesOfDay = draft.timeMinutesOfDay,
                dateIso = targetDateIso
            )
        }
    }

    fun deleteUserNote(note: UserNoteEntity) {
        viewModelScope.launch {
            repo.deleteUserNote(note)
        }
    }

    fun requestPickNotePhoto() {
        if (_noteDraft.value.photoPaths.size >= UserNoteEntity.MAX_PHOTOS_PER_NOTE) {
            _profilePhotoErrorEvents.tryEmit(R.string.notes_photo_limit_reached)
            return
        }
        _pickerRequests.tryEmit(ExternalPickerRequest.PickNotePhoto)
    }

    fun requestCaptureNotePhoto() {
        if (_noteDraft.value.photoPaths.size >= UserNoteEntity.MAX_PHOTOS_PER_NOTE) {
            _profilePhotoErrorEvents.tryEmit(R.string.notes_photo_limit_reached)
            return
        }
        _pickerRequests.tryEmit(ExternalPickerRequest.CaptureNotePhoto)
    }

    fun attachNotePhotoFromUri(uri: Uri) {
        viewModelScope.launch {
            when (val res = repo.saveNotePhotoFromUri(uri)) {
                is com.example.data.local.ProfilePhotoResult.Ok -> {
                    val cur = _noteDraft.value
                    if (cur.isOpen && cur.photoPaths.size < UserNoteEntity.MAX_PHOTOS_PER_NOTE) {
                        _noteDraft.value = cur.copy(
                            photoPaths = cur.photoPaths + res.filePath,
                            newlyAddedPhotoPaths = cur.newlyAddedPhotoPaths + res.filePath
                        )
                    } else {
                        repo.deleteNotePhotoFiles(listOf(res.filePath))
                    }
                }
                com.example.data.local.ProfilePhotoResult.Unreadable -> {
                    _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_unreadable)
                }
                com.example.data.local.ProfilePhotoResult.TooLarge -> {
                    _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_too_large)
                }
                com.example.data.local.ProfilePhotoResult.IoError -> {
                    _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_io)
                }
            }
        }
    }

    fun completeFocusSession(claimed: ClaimedFocusCompletion) {
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                completeFocusSessionInternal(claimed)
            }
        }
    }

    private suspend fun completeFocusSessionInternal(claimed: ClaimedFocusCompletion) {
        val plannedSeconds = (claimed.minutes.coerceAtLeast(1)) * 60
        val endedAt = if (claimed.endedAtMs > 0L) claimed.endedAtMs else System.currentTimeMillis()
        val startedAt = (endedAt - plannedSeconds * 1000L).coerceAtLeast(0L)
        val prefs = repo.preferences.getSnapshot()
        triggerCompletionFeedback(prefsOverride = prefs)
        repo.recordFocusSession(
            sessionName = claimed.sessionName,
            startedAtMs = startedAt,
            endedAtMs = endedAt,
            plannedSeconds = plannedSeconds,
            durationSeconds = plannedSeconds,
            completed = true
        )
        viewModelScope.launch(Dispatchers.IO) {
            BuildWidgetUpdater.refreshAllWidgets(getApplication())
        }
    }

    fun deleteFocusSession(id: Long) {
        viewModelScope.launch {
            repo.deleteFocusSession(id)
            BuildWidgetUpdater.refreshAllWidgets(getApplication())
        }
    }

    fun isFocusSessionActiveNow(): Boolean =
        uiState.value.prefs.focusSessionState.isActiveAt(System.currentTimeMillis())

    fun openFocusSheet() {
        focusSheetOpenFlow.value = true
    }

    fun closeFocusSheet() {
        if (isFocusSessionActiveNow()) return
        focusSheetOpenFlow.value = false
        val session = uiState.value.prefs.focusSessionState
        if (session.rewardClaimed && session.minutes > 0 && session.endAtMs == 0L && session.pausedRemainingMs == 0L) {
            viewModelScope.launch { repo.preferences.clearFocusSession() }
        }
    }

    fun startFocusSession(minutes: Int, sessionName: String = "") {
        viewModelScope.launch {
            val accEnabled = GuardAccessibilityHelper.isServiceEnabled(getApplication())
            hasAccessibilityFlow.value = accEnabled
            val prefs = repo.preferences.getSnapshot()
            if (!accEnabled && !prefs.guardPermissionPrompted) {
                repo.preferences.setGuardPermissionPrompted(true)
                showGuardPermissionCardFlow.value = true
                return@launch
            }
            val started = FocusSessionPolicy.start(
                minutes = minutes,
                nowWallMs = System.currentTimeMillis(),
                sessionName = sessionName
            )
            repo.preferences.saveFocusSession(started)
            _showFocusStopNoLockDialog.value = false
            focusSheetOpenFlow.value = true
            _isFocusSessionLocked.value = true
        }
    }

    fun startFlowtimeSession(sessionName: String = "") {
        viewModelScope.launch {
            val prefs = repo.preferences.getSnapshot()
            val accEnabled = GuardAccessibilityHelper.isServiceEnabled(getApplication())
            hasAccessibilityFlow.value = accEnabled
            if (!accEnabled && !prefs.guardPermissionPrompted) {
                repo.preferences.setGuardPermissionPrompted(true)
                showGuardPermissionCardFlow.value = true
                return@launch
            }
            val started = FocusSessionPolicy.startFlowtime(
                nowWallMs = System.currentTimeMillis(),
                sessionName = sessionName
            )
            repo.preferences.saveFocusSession(started)
            _showFocusStopNoLockDialog.value = false
            focusSheetOpenFlow.value = true
            _isFocusSessionLocked.value = true
        }
    }

    fun setFocusQuote(quote: String) {
        viewModelScope.launch { repo.preferences.setFocusQuote(quote) }
    }

    fun setFocusTimerStyle(style: FocusTimerStyle) {
        viewModelScope.launch { repo.preferences.setFocusTimerStyle(style) }
    }

    fun setFocusBackgroundPreset(preset: FocusBackgroundPreset) {
        viewModelScope.launch {
            repo.preferences.setFocusBackgroundPreset(preset)
            if (preset != FocusBackgroundPreset.CUSTOM) {
                FocusBackgroundStorage.clearAll(getApplication())
            }
        }
    }

    fun setFocusDefaultMode(mode: FocusMode) {
        viewModelScope.launch { repo.preferences.setFocusDefaultMode(mode) }
    }

    fun requestPickFocusBackground() {
        _pickerRequests.tryEmit(ExternalPickerRequest.PickFocusBackground)
    }

    fun saveFocusBackgroundFromUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = FocusBackgroundStorage.importBackgroundFromUri(getApplication(), uri)
            if (savedPath != null) {
                repo.preferences.setFocusCustomBackgroundPath(savedPath)
            } else {
                _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_unreadable)
            }
        }
    }

    fun stopFocusSessionAfterAuth() {
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val prefs = repo.preferences.getSnapshot()
                val session = prefs.focusSessionState
                if (!DisciplinePolicy.isFocusCasualExitAllowed(prefs.disciplineModeEnabled, session.isActiveAt(now), session.isFlowtime)) {
                    return@withContext
                }
                focusCompletionJob?.cancel()
                _showFocusStopNoLockDialog.value = false
                if (session.isFlowtime && session.isActiveAt(now)) {
                    val flowStop = repo.preferences.stopFlowtimeAndClaimReward(now)
                    _isFocusSessionLocked.value = false
                    if (flowStop != null) {
                        if (flowStop.elapsedSeconds >= 10) {
                            repo.recordFocusSession(
                                sessionName = flowStop.sessionName,
                                startedAtMs = flowStop.startedAtMs,
                                endedAtMs = flowStop.endedAtMs,
                                plannedSeconds = flowStop.elapsedSeconds,
                                durationSeconds = flowStop.elapsedSeconds,
                                completed = true
                            )
                        }
                        if (flowStop.coinsEarned > 0 || flowStop.energyEarned > 0) {
                            triggerCompletionFeedback(prefsOverride = prefs)
                        }
                    }
                    BuildWidgetUpdater.refreshAllWidgets(getApplication())
                    return@withContext
                }

                if (session.minutes > 0 && session.isActiveAt(now)) {
                    val plannedSeconds = session.minutes * 60
                    val remainingSeconds = (session.remainingMillisAt(now) / 1000L).toInt()
                        .coerceIn(0, plannedSeconds)
                    val elapsedSeconds = (plannedSeconds - remainingSeconds).coerceAtLeast(0)
                    if (elapsedSeconds >= 10) {
                        repo.recordFocusSession(
                            sessionName = session.sessionName,
                            startedAtMs = (now - elapsedSeconds * 1000L).coerceAtLeast(0L),
                            endedAtMs = now,
                            plannedSeconds = plannedSeconds,
                            durationSeconds = elapsedSeconds,
                            completed = false
                        )
                    }
                }
                repo.preferences.clearFocusSession()
                _isFocusSessionLocked.value = false
                BuildWidgetUpdater.refreshAllWidgets(getApplication())
            }
        }
    }

    /**
     * Emergency exit is strictly disabled whenever Discipline Mode is active with a running Focus Session.
     */
    fun emergencyStopFocusSession() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val prefs = repo.preferences.getSnapshot()
            val session = prefs.focusSessionState
            if (!DisciplinePolicy.isFocusEmergencyExitAllowed(prefs.disciplineModeEnabled, session.isActiveAt(now), session.isFlowtime)) {
                return@launch
            }
            focusCompletionJob?.cancel()
            _showFocusStopNoLockDialog.value = false
            if (session.isActiveAt(now)) {
                if (session.isFlowtime) {
                    val elapsedSeconds = (session.elapsedMillisAt(now) / 1000L).toInt().coerceAtLeast(0)
                    if (elapsedSeconds >= 10) {
                        repo.recordFocusSession(
                            sessionName = session.sessionName,
                            startedAtMs = (now - elapsedSeconds * 1000L).coerceAtLeast(0L),
                            endedAtMs = now,
                            plannedSeconds = elapsedSeconds,
                            durationSeconds = elapsedSeconds,
                            completed = false
                        )
                    }
                } else if (session.minutes > 0) {
                    val plannedSeconds = session.minutes * 60
                    val remainingSeconds = (session.remainingMillisAt(now) / 1000L).toInt()
                        .coerceIn(0, plannedSeconds)
                    val elapsedSeconds = (plannedSeconds - remainingSeconds).coerceAtLeast(0)
                    if (elapsedSeconds >= 10) {
                        repo.recordFocusSession(
                            sessionName = session.sessionName,
                            startedAtMs = (now - elapsedSeconds * 1000L).coerceAtLeast(0L),
                            endedAtMs = now,
                            plannedSeconds = plannedSeconds,
                            durationSeconds = elapsedSeconds,
                            completed = false
                        )
                    }
                }
            }
            repo.preferences.clearFocusSession()
            _isFocusSessionLocked.value = false
            focusSheetOpenFlow.value = false
            BuildWidgetUpdater.refreshAllWidgets(getApplication())
        }
    }

    fun requestFocusStopNoLockDialog() {
        val session = uiState.value.prefs.focusSessionState
        if (isFocusSessionActiveNow() && (!uiState.value.prefs.disciplineModeEnabled || session.isFlowtime)) {
            _showFocusStopNoLockDialog.value = true
        }
    }

    fun dismissFocusStopNoLockDialog() {
        _showFocusStopNoLockDialog.value = false
    }

    fun pauseFocusSession() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val prefs = repo.preferences.getSnapshot()
            val cur = prefs.focusSessionState
            if (!DisciplinePolicy.isFocusCasualExitAllowed(prefs.disciplineModeEnabled, cur.isActiveAt(now), cur.isFlowtime)) {
                return@launch
            }
            val paused = FocusSessionPolicy.pause(cur, now)
            repo.preferences.saveFocusSession(paused)
        }
    }

    fun resumeFocusSession() {
        viewModelScope.launch {
            val cur = repo.preferences.getSnapshot().focusSessionState
            val resumed = FocusSessionPolicy.resume(cur, System.currentTimeMillis())
            repo.preferences.saveFocusSession(resumed)
        }
    }

    fun resetFocusSession() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val prefs = repo.preferences.getSnapshot()
            val session = prefs.focusSessionState
            if (!DisciplinePolicy.isFocusCasualExitAllowed(prefs.disciplineModeEnabled, session.isActiveAt(now), session.isFlowtime)) {
                return@launch
            }
            focusCompletionJob?.cancel()
            _showFocusStopNoLockDialog.value = false
            repo.preferences.clearFocusSession()
            _isFocusSessionLocked.value = false
        }
    }

    fun finishFocusSessionEarly(selectedMinutes: Int) {
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val prefs = repo.preferences.getSnapshot()
                val session = prefs.focusSessionState
                if (!DisciplinePolicy.isFocusCasualExitAllowed(prefs.disciplineModeEnabled, session.isActiveAt(now), session.isFlowtime)) {
                    return@withContext
                }
                focusCompletionJob?.cancel()
                _showFocusStopNoLockDialog.value = false
                val sessionName = prefs.focusSessionState.sessionName
                val claimedMinutes = repo.preferences.finishFocusSessionEarly(selectedMinutes)
                _isFocusSessionLocked.value = false
                if (claimedMinutes != null) {
                    completeFocusSessionInternal(
                        ClaimedFocusCompletion(
                            minutes = claimedMinutes,
                            sessionName = sessionName,
                            endedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    fun dismissGuardPermissionCard() {
        showGuardPermissionCardFlow.value = false
    }

    fun setAppLimit(packageName: String, appLabel: String, limitMinutes: Int) {
        viewModelScope.launch {
            repo.setAppLimit(packageName, appLabel, limitMinutes)
            val accEnabled = GuardAccessibilityHelper.isServiceEnabled(getApplication())
            hasAccessibilityFlow.value = accEnabled
            val prefs = repo.preferences.getSnapshot()
            if (!accEnabled && !prefs.guardPermissionPrompted) {
                repo.preferences.setGuardPermissionPrompted(true)
                showGuardPermissionCardFlow.value = true
            }
        }
    }

    fun removeAppLimit(packageName: String) {
        viewModelScope.launch {
            repo.removeAppLimit(packageName)
        }
    }

    fun setAppBlocked(packageName: String, appLabel: String, blocked: Boolean) {
        viewModelScope.launch {
            repo.setAppBlocked(packageName, appLabel, blocked)
            if (blocked) {
                val accEnabled = GuardAccessibilityHelper.isServiceEnabled(getApplication())
                hasAccessibilityFlow.value = accEnabled
                val prefs = repo.preferences.getSnapshot()
                if (!accEnabled && !prefs.guardPermissionPrompted) {
                    repo.preferences.setGuardPermissionPrompted(true)
                    showGuardPermissionCardFlow.value = true
                }
            }
        }
    }

    fun getUsageAccessIntent(): Intent = repo.usageTracker.createUsageAccessIntent()

    fun getAccessibilitySettingsIntent(): Intent = GuardAccessibilityHelper.createAccessibilitySettingsIntent()

    fun completeOnboarding() {
        viewModelScope.launch {
            repo.preferences.setOnboardingCompleted(true)
            refreshUsageAndSync()
        }
    }

    fun setDailyGoalMinutes(minutes: Int) {
        viewModelScope.launch {
            val prefs = repo.preferences.getSnapshot()
            val ui = uiState.value
            val effectiveMinutes = if (prefs.disciplineModeEnabled) {
                minutes.coerceAtMost(DisciplinePolicy.MAX_DISCIPLINE_DAILY_LIMIT_MINUTES)
            } else {
                minutes
            }
            val allowed = DisciplinePolicy.canChangeDailyGoal(
                disciplineEnabled = prefs.disciplineModeEnabled,
                requestedGoalMinutes = effectiveMinutes
            )
            if (!allowed) return@launch
            repo.preferences.setDailyGoalMinutes(effectiveMinutes)
            if (prefs.disciplineModeEnabled) {
                val todayIso = ui.todayDate.toIso()
                val newLimitMs = effectiveMinutes.toLong() * 60_000L
                if (ui.todayMillis >= newLimitMs) {
                    repo.preferences.latchDisciplineDailyLimitReached(todayIso)
                } else if (prefs.disciplineDailyLimitLatchDateIso == todayIso) {
                    repo.preferences.clearDisciplineDailyLimitLatch()
                }
            }
            refreshUsageAndSync()
        }
    }

    fun setVacationMode(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && repo.preferences.getSnapshot().disciplineModeEnabled) {
                return@launch
            }
            when (val decision = repo.evaluateVacationToggleRequest(enabled)) {
                is VacationToggleDecision.RefusedLocked -> {
                    val timeLabel = VacationPolicy.formatUnlockTime(decision.lockedUntilWallMs)
                    _vacationToastEvents.tryEmit(VacationToastEvent.Locked(timeLabel))
                }
                is VacationToggleDecision.RefusedOverThreshold -> {
                    _vacationToastEvents.tryEmit(
                        VacationToastEvent.OverThreshold(decision.usedPercent)
                    )
                }
                is VacationToggleDecision.NeedsConfirmation -> {
                    pendingVacationConfirmTimeFlow.value =
                        VacationPolicy.formatUnlockTime(decision.lockedUntilWallMs)
                }
                VacationToggleDecision.AlreadyOff -> Unit
            }
        }
    }

    fun confirmStartVacation() {
        pendingVacationConfirmTimeFlow.value = null
        viewModelScope.launch {
            if (repo.preferences.getSnapshot().disciplineModeEnabled) return@launch
            when (val result = repo.confirmStartVacationLocked()) {
                is VacationMutationResult.Started -> {
                    refreshUsageAndSync()
                }
                is VacationMutationResult.RefusedOverThreshold -> {
                    _vacationToastEvents.tryEmit(
                        VacationToastEvent.OverThreshold(result.usedPercent)
                    )
                }
                is VacationMutationResult.RefusedLocked -> {
                    val timeLabel = VacationPolicy.formatUnlockTime(result.lockedUntilWallMs)
                    _vacationToastEvents.tryEmit(VacationToastEvent.Locked(timeLabel))
                }
            }
        }
    }

    fun dismissVacationConfirmation() {
        pendingVacationConfirmTimeFlow.value = null
    }

    fun setWeekStartsMonday(monday: Boolean) {
        viewModelScope.launch { repo.preferences.setWeekStartsMonday(monday) }
    }

    fun setProfileName(name: String) {
        viewModelScope.launch { repo.preferences.setProfileName(name) }
    }

    fun requestPickProfilePhoto() {
        _pickerRequests.tryEmit(ExternalPickerRequest.PickProfilePhoto)
    }

    fun requestExportBackup(suggestedFileName: String) {
        _pickerRequests.tryEmit(ExternalPickerRequest.ExportBackup(suggestedFileName))
    }

    fun requestImportBackup() {
        _pickerRequests.tryEmit(ExternalPickerRequest.ImportBackup)
    }

    fun clearDataStatus() {
        _dataStatusEvent.value = null
    }

    fun onPickerUnavailable(request: ExternalPickerRequest) {
        when (request) {
            ExternalPickerRequest.PickProfilePhoto,
            ExternalPickerRequest.PickNotePhoto,
            ExternalPickerRequest.CaptureNotePhoto,
            is ExternalPickerRequest.PickWidgetBackground,
            ExternalPickerRequest.PickFocusBackground -> {
                _profilePhotoErrorEvents.tryEmit(R.string.picker_unavailable_error)
            }
            is ExternalPickerRequest.ExportBackup,
            ExternalPickerRequest.ImportBackup -> {
                _dataStatusEvent.value = DataStatusEvent.PickerUnavailable
            }
        }
    }

    // Home-screen widgets customization & deep-link routing
    fun requestPickWidgetBackground(type: BuildWidgetType) {
        _pickerRequests.tryEmit(ExternalPickerRequest.PickWidgetBackground(type))
    }

    fun saveWidgetBackgroundFromUri(type: BuildWidgetType, uri: Uri) {
        viewModelScope.launch {
            val savedPath = widgetPrefsStore.importBackgroundImage(type, uri)
            if (savedPath != null) {
                _importedWidgetImagePath.value = type to savedPath
            } else {
                _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_unreadable)
            }
        }
    }

    fun clearImportedWidgetImagePath() {
        _importedWidgetImagePath.value = null
    }

    fun saveWidgetCustomization(customization: WidgetCustomization) {
        viewModelScope.launch {
            widgetPrefsStore.save(customization)
            BuildWidgetUpdater.schedulePeriodicSync(getApplication())
            BuildWidgetUpdater.refreshWidget(getApplication(), customization.widgetType)
        }
    }

    fun resetWidgetCustomization(type: BuildWidgetType) {
        viewModelScope.launch {
            widgetPrefsStore.reset(type)
            BuildWidgetUpdater.refreshWidget(getApplication(), type)
        }
    }

    fun handleWidgetDestination(destination: String?) {
        when (destination) {
            WidgetIntentHelper.DEST_FOCUS_TIMER -> openFocusSheet()
            WidgetIntentHelper.DEST_STATS -> _pendingWidgetTabRoute.value = "stats"
            WidgetIntentHelper.DEST_TODAY -> _pendingWidgetTabRoute.value = "trend"
            else -> Unit
        }
    }

    fun consumePendingWidgetTabRoute() {
        _pendingWidgetTabRoute.value = null
    }

    fun saveProfilePhoto(uri: Uri) {
        viewModelScope.launch {
            when (repo.saveProfilePhotoFromUri(uri)) {
                is com.example.data.local.ProfilePhotoResult.Ok -> Unit
                com.example.data.local.ProfilePhotoResult.Unreadable -> {
                    _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_unreadable)
                }
                com.example.data.local.ProfilePhotoResult.TooLarge -> {
                    _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_too_large)
                }
                com.example.data.local.ProfilePhotoResult.IoError -> {
                    _profilePhotoErrorEvents.tryEmit(R.string.profile_photo_error_io)
                }
            }
        }
    }

    fun clearProfilePhoto() {
        viewModelScope.launch { repo.clearProfilePhoto() }
    }

    fun toggleExcludedApp(packageName: String, label: String, exclude: Boolean) {
        viewModelScope.launch {
            repo.toggleExcludedApp(packageName, label, exclude)
            refreshUsageAndSync()
        }
    }

    fun excludeSuggestedEssentials() {
        viewModelScope.launch {
            repo.excludeSuggestedEssentials()
            refreshUsageAndSync()
        }
    }

    fun dismissCelebration() {
        activeCelebration.value = null
    }

    // Appearance setters
    fun setDesignStyle(style: DesignStyle) {
        if (uiState.value.prefs.isObsessionStyleLocked && style != DesignStyle.MINIMAL) {
            return
        }
        viewModelScope.launch { repo.preferences.setDesignStyle(style) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repo.preferences.setThemeMode(mode) }
    }

    fun setColorThemePreset(preset: ColorThemePreset) {
        viewModelScope.launch { repo.preferences.setColorThemePreset(preset) }
    }

    fun setAccentOption(accent: AccentOption) {
        viewModelScope.launch {
            repo.preferences.setAccentOption(accent)
            val mode = uiState.value.prefs.appIconColorMode
            if (mode == AppIconColorMode.FOLLOW_ACCENT) {
                scheduleLauncherIconSync(mode, accent.swatchColor.toArgb(), debounceMs = 350L)
            }
        }
    }

    fun setCustomAccentColorArgb(argb: Int) {
        viewModelScope.launch {
            repo.preferences.setCustomAccentColorArgb(argb)
            val mode = uiState.value.prefs.appIconColorMode
            if (mode == AppIconColorMode.FOLLOW_ACCENT) {
                val effectiveArgb = if (argb != 0) argb else AccentOption.LAVENDER.swatchColor.toArgb()
                scheduleLauncherIconSync(mode, effectiveArgb, debounceMs = 550L)
            }
        }
    }

    fun setAppIconColorMode(mode: AppIconColorMode) {
        viewModelScope.launch {
            repo.preferences.setAppIconColorMode(mode)
            val accentArgb = uiState.value.prefs.resolvedAccentColor.toArgb()
            scheduleLauncherIconSync(mode, accentArgb, debounceMs = 0L)
        }
    }

    fun syncLauncherIconNow() {
        val hadPending = launcherIconSyncJob?.isActive == true
        launcherIconSyncJob?.cancel()
        if (hadPending) {
            val prefs = uiState.value.prefs
            AppIconManager.applyLauncherIcon(
                context = getApplication(),
                mode = prefs.appIconColorMode,
                accentArgb = prefs.resolvedAccentColor.toArgb()
            )
        }
    }

    private fun scheduleLauncherIconSync(
        mode: AppIconColorMode,
        accentArgb: Int,
        debounceMs: Long
    ) {
        launcherIconSyncJob?.cancel()
        launcherIconSyncJob = viewModelScope.launch(Dispatchers.Default) {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            AppIconManager.applyLauncherIcon(
                context = getApplication(),
                mode = mode,
                accentArgb = accentArgb
            )
        }
    }

    fun setBackgroundStyle(bg: BackgroundStyle) {
        viewModelScope.launch { repo.preferences.setBackgroundStyle(bg) }
    }

    fun setCheckStyle(style: CheckStyle) {
        viewModelScope.launch { repo.preferences.setCheckStyle(style) }
    }

    fun setReduceMotion(reduce: Boolean) {
        viewModelScope.launch { repo.preferences.setReduceMotion(reduce) }
    }

    fun setAmbientParticlesEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setAmbientParticlesEnabled(enabled) }
    }

    fun setHighGraphicIslandEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setHighGraphicIslandEnabled(enabled) }
    }

    fun setLanguageMode(lang: LanguageMode) {
        viewModelScope.launch { repo.preferences.setLanguageMode(lang) }
    }

    fun setTimeOverride(override: TimeOfDayOverride) {
        viewModelScope.launch { repo.preferences.setTimeOverride(override) }
    }

    // Preferences setters
    fun setDayStartHour(hour: Int) {
        viewModelScope.launch {
            repo.preferences.setDayStartHour(hour)
            val prefs = repo.preferences.getSnapshot()
            MidnightScheduler.scheduleNextRollover(
                context = getApplication(),
                dayStartHour = prefs.dayStartHour,
                vacationLockedUntilWallMs = prefs.vacationLockedUntil
            )
            refreshUsageAndSync()
        }
    }

    fun setCompletionEffect(effect: CompletionEffect) {
        viewModelScope.launch { repo.preferences.setCompletionEffect(effect) }
    }

    fun setSoundOnComplete(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setSoundOnComplete(enabled) }
    }

    fun setTrendStartView(view: TrendStartView) {
        viewModelScope.launch { repo.preferences.setTrendStartView(view) }
    }

    fun setLastTrendRange(range: String) {
        viewModelScope.launch { repo.preferences.setLastTrendRange(range) }
    }

    fun setShowActivityOnCards(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setShowActivityOnCards(enabled) }
    }

    fun setShowViewSwitcher(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setShowViewSwitcher(enabled) }
    }

    fun setConnectTheDays(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setConnectTheDays(enabled) }
    }

    fun setLast12Months(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setLast12Months(enabled) }
    }

    fun setCompletedLast(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setCompletedLast(enabled) }
    }

    fun setOnlyWithLimits(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setOnlyWithLimits(enabled) }
    }

    fun setHideUnderLimit(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setHideUnderLimit(enabled) }
    }

    fun setOpenPastDaysFirst(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setOpenPastDaysFirst(enabled) }
    }

    fun setFocusEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setFocusEnabled(enabled) }
    }

    fun setFocusGoalMinutes(minutes: Int) {
        viewModelScope.launch { repo.preferences.setFocusGoalMinutes(minutes) }
    }

    fun setSwipeAppCards(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setSwipeAppCards(enabled) }
    }

    fun setShowProgressOnToday(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setShowProgressOnToday(enabled) }
    }

    fun setShowWeekStrip(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setShowWeekStrip(enabled) }
    }

    fun setQuietOnceDone(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setQuietOnceDone(enabled) }
    }

    fun setShowQuotes(enabled: Boolean) {
        viewModelScope.launch { repo.preferences.setShowQuotes(enabled) }
    }

    fun setCustomQuote(quote: String) {
        viewModelScope.launch { repo.preferences.setCustomQuote(quote) }
    }

    fun setAutoBackupFrequency(freq: AutoBackupFrequency) {
        viewModelScope.launch {
            repo.preferences.setAutoBackupFrequency(freq)
            runCatching {
                AutoBackupScheduler.syncSchedule(getApplication(), freq)
            }
            if (freq != AutoBackupFrequency.OFF) {
                repo.runAutoBackupIfDue()
                hasAutoBackupFlow.value = repo.hasLocalAutoBackup()
            }
        }
    }

    fun runAutoBackupNow(onResult: ((BackupExportResult) -> Unit)? = null) {
        viewModelScope.launch {
            val result = repo.runAutoBackupNow()
            hasAutoBackupFlow.value = repo.hasLocalAutoBackup()
            _dataStatusEvent.value = DataStatusEvent.Export(result)
            onResult?.invoke(result)
        }
    }

    fun restoreLocalAutoBackup(onResult: ((AutoBackupRestoreResult) -> Unit)? = null) {
        viewModelScope.launch {
            val outcome = repo.restoreLocalAutoBackup()
            when (outcome) {
                is AutoBackupRestoreResult.Restored -> {
                    if (outcome.result is BackupImportResult.Ok) {
                        refreshUsageAndSync()
                        val restored = repo.preferences.getSnapshot()
                        runCatching {
                            AutoBackupScheduler.syncSchedule(getApplication(), restored.autoBackupFrequency)
                        }
                        scheduleLauncherIconSync(restored.appIconColorMode, restored.resolvedAccentColor.toArgb(), debounceMs = 0L)
                    }
                    _dataStatusEvent.value = DataStatusEvent.Import(outcome.result)
                }
                AutoBackupRestoreResult.NoBackupFound -> {
                    if (onResult == null) {
                        requestImportBackup()
                    }
                }
            }
            onResult?.invoke(outcome)
        }
    }

    fun exportBackupDirect(onResult: ((BackupExportResult) -> Unit)? = null) {
        viewModelScope.launch {
            val result = repo.exportBackupDirect()
            _dataStatusEvent.value = DataStatusEvent.Export(result)
            onResult?.invoke(result)
        }
    }

    fun exportBackupToUri(uri: Uri, onResult: ((BackupExportResult) -> Unit)? = null) {
        viewModelScope.launch {
            val result = repo.exportBackupToUri(uri)
            _dataStatusEvent.value = DataStatusEvent.Export(result)
            onResult?.invoke(result)
        }
    }

    fun importBackupFromUri(uri: Uri, onResult: ((BackupImportResult) -> Unit)? = null) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val text = runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                }.getOrNull() ?: return@withContext BackupImportResult.IoError
                repo.importFromJson(text)
            }
            if (result is BackupImportResult.Ok) {
                refreshUsageAndSync()
                val restored = repo.preferences.getSnapshot()
                runCatching {
                    AutoBackupScheduler.syncSchedule(getApplication(), restored.autoBackupFrequency)
                }
                scheduleLauncherIconSync(restored.appIconColorMode, restored.resolvedAccentColor.toArgb(), debounceMs = 0L)
            }
            _dataStatusEvent.value = DataStatusEvent.Import(result)
            onResult?.invoke(result)
        }
    }

    fun clearProgressOnly(onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            repo.clearProgressOnly()
            refreshUsageAndSync()
            _dataStatusEvent.value = DataStatusEvent.ClearProgressDone
            onDone?.invoke()
        }
    }

    fun resetAllLocalData(onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            repo.resetAllLocalData()
            hasAutoBackupFlow.value = false
            refreshUsageAndSync()
            _dataStatusEvent.value = DataStatusEvent.ResetAllDone
            onDone?.invoke()
        }
    }

    fun saveCustomNotification(draft: com.example.ui.screens.settings.CustomNotificationDraft) {
        viewModelScope.launch {
            repo.saveCustomNotification(
                id = draft.id,
                title = draft.title,
                message = draft.message,
                type = draft.type,
                hourOfDay = draft.hourOfDay,
                minute = draft.minute,
                repeatMode = draft.repeatMode,
                weekdaysMask = draft.weekdaysMask,
                thresholdMinutes = draft.thresholdMinutes
            )
        }
    }

    fun toggleCustomNotificationEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            repo.setCustomNotificationEnabled(id = id, enabled = enabled)
        }
    }

    fun deleteCustomNotification(id: Long) {
        viewModelScope.launch {
            repo.deleteCustomNotification(id)
        }
    }

    // ---- Focused Content actions ----

    fun refreshFocusedContentEnvironment() {
        viewModelScope.launch {
            repo.resetFocusedTimersForNewDayIfDue()
            repo.expireElapsedFocusedTimers()
            val env = repo.inspectFocusedContentEnvironment()
            focusedEnvironmentFlow.value = env
            hasAccessibilityFlow.value = env.isAccessibilityEnabledInSettings
        }
    }

    fun setFocusedCategoryTimerMinutes(category: FocusedContentCategory, minutes: Int) {
        viewModelScope.launch { repo.setFocusedCategoryTimerMinutes(category, minutes) }
    }

    fun setFocusedYoutubeEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedYoutubeEnabled(enabled) }
    }

    fun setFocusedYoutubeBlockShorts(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedYoutubeBlockShorts(enabled) }
    }

    fun setFocusedYoutubeApprovedChannelsOnly(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedYoutubeApprovedChannelsOnly(enabled) }
    }

    fun addFocusedYoutubeChannel(
        rawInput: String,
        customDisplayName: String = "",
        onResult: (YouTubeValidationResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repo.addFocusedYoutubeChannel(rawInput, customDisplayName)
            onResult(result)
        }
    }

    fun removeFocusedYoutubeChannel(id: Long) {
        viewModelScope.launch { repo.removeFocusedYoutubeChannel(id) }
    }

    fun setFocusedSocialEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedSocialEnabled(enabled) }
    }

    fun setFocusedInstagramBlockReels(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedInstagramBlockReels(enabled) }
    }

    fun setFocusedFacebookBlockReels(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedFacebookBlockReels(enabled) }
    }

    fun setFocusedSnapchatBlockSpotlight(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedSnapchatBlockSpotlight(enabled) }
    }

    fun setFocusedBrowserEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.setFocusedBrowserEnabled(enabled) }
    }

    fun setFocusedBrowserMode(mode: BrowserFilterMode) {
        viewModelScope.launch { repo.setFocusedBrowserMode(mode) }
    }

    fun addFocusedWebsite(
        rawInput: String,
        listType: WebsiteListType,
        onResult: (WebsiteValidationResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repo.addFocusedWebsite(rawInput, listType)
            onResult(result)
        }
    }

    fun updateFocusedWebsite(
        id: Long,
        rawInput: String,
        listType: WebsiteListType,
        onResult: (WebsiteValidationResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repo.updateFocusedWebsite(id, rawInput, listType)
            onResult(result)
        }
    }

    fun removeFocusedWebsite(id: Long) {
        viewModelScope.launch { repo.removeFocusedWebsite(id) }
    }

    fun markFocusedAccessibilityExplained() {
        viewModelScope.launch { repo.markFocusedAccessibilityExplained() }
    }

    // ---- Discipline Mode & Obsession Mode actions ----

    private fun onSystemGrayscaleChanged(verification: GrayscaleVerification) {
        grayscaleVerificationFlow.value = verification
        if (verification.isVerifiedGrayscale) {
            lastObsessionFailureFlow.value = null
        }
        viewModelScope.launch {
            val result = repo.revalidateDisciplineAndObsession(grayscaleOverride = verification)
            if (result.obsessionAutoDeactivated) {
                obsessionAutoDeactivatedFlow.value = true
            }
        }
    }

    fun revalidateDisciplineAndObsession() {
        viewModelScope.launch {
            val verification = repo.inspectSystemGrayscale()
            grayscaleVerificationFlow.value = verification
            if (verification.isVerifiedGrayscale) {
                lastObsessionFailureFlow.value = null
            }
            val result = repo.revalidateDisciplineAndObsession(grayscaleOverride = verification)
            if (result.obsessionAutoDeactivated) {
                obsessionAutoDeactivatedFlow.value = true
            }
        }
    }

    fun setDisciplineModeEnabled(
        enabled: Boolean,
        onResult: (DisciplineToggleResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repo.setDisciplineModeEnabled(
                enabled = enabled,
                usedMillisTodayOverride = uiState.value.todayMillis
            )
            if (result is DisciplineToggleResult.Updated && !enabled) {
                lastObsessionFailureFlow.value = null
                obsessionAutoDeactivatedFlow.value = false
            }
            grayscaleVerificationFlow.value = repo.inspectSystemGrayscale()
            val env = repo.inspectFocusedContentEnvironment()
            focusedEnvironmentFlow.value = env
            hasAccessibilityFlow.value = env.isAccessibilityEnabledInSettings
            refreshUsageAndSync()
            onResult(result)
        }
    }

    fun requestActivateObsessionMode(onResult: (ObsessionActivationResult) -> Unit = {}) {
        viewModelScope.launch {
            val verification = repo.inspectSystemGrayscale()
            grayscaleVerificationFlow.value = verification
            val result = repo.activateObsessionMode(grayscaleOverride = verification)
            when (result) {
                is ObsessionActivationResult.Activated -> {
                    lastObsessionFailureFlow.value = null
                    obsessionAutoDeactivatedFlow.value = false
                }
                is ObsessionActivationResult.FailedGrayscaleNotActive -> {
                    lastObsessionFailureFlow.value = result.verification
                    obsessionAutoDeactivatedFlow.value = false
                }
                ObsessionActivationResult.FailedRequiresDiscipline -> Unit
            }
            onResult(result)
        }
    }

    fun deactivateObsessionMode() {
        viewModelScope.launch {
            repo.deactivateObsessionMode()
            lastObsessionFailureFlow.value = null
            obsessionAutoDeactivatedFlow.value = false
        }
    }

    fun dismissObsessionFailure() {
        lastObsessionFailureFlow.value = null
    }

    fun dismissObsessionAutoDeactivatedNotice() {
        obsessionAutoDeactivatedFlow.value = false
    }

    fun getColorCorrectionSettingsIntent(): Intent =
        SystemGrayscaleHelper.createColorCorrectionSettingsIntent(getApplication())

    private data class LiveBundle(
        val usage: LiveUsage,
        val launchableApps: List<LaunchableAppInfo>,
        val selectedDate: IsleDate,
        val selectedDateApps: List<AppUsageSlice>
    )

    private data class NotesAndBlocksBundle(
        val plannedBlocks: List<PlannedBlockEntity>,
        val focusSessions: List<FocusSessionEntity>,
        val dailyThoughts: Map<String, DailyThoughtEntity>,
        val userNotes: List<UserNoteEntity>,
        val blockedApps: Map<String, BlockedAppEntity>,
        val customNotifications: List<CustomNotificationEntity>
    )

    private data class DbBundle(
        val history: List<DailyUsageEntity>,
        val excludedApps: List<ExcludedAppEntity>,
        val appLimits: Map<String, AppLimitEntity>,
        val blockedApps: Map<String, BlockedAppEntity>,
        val placedPieces: List<PlacedPieceEntity>,
        val occupancyIndex: IslandMapEngine.OccupancyIndex,
        val plannedBlocks: List<PlannedBlockEntity>,
        val focusSessions: List<FocusSessionEntity>,
        val dailyThoughts: Map<String, DailyThoughtEntity>,
        val userNotes: List<UserNoteEntity>,
        val customNotifications: List<CustomNotificationEntity>
    )

    private data class GuardExtrasBundle(
        val hasLocalAutoBackup: Boolean,
        val pendingVacationConfirmTime: String?,
        val hasAccessibilityPermission: Boolean,
        val showGuardPermissionCard: Boolean,
        val isFocusSheetOpen: Boolean
    )

    private data class IslandExtrasBundle(
        val catalog: List<IslandItemSpec>,
        val sprites: Map<String, LoadedSprite>,
        val terrainRefWidthPx: Float,
        val feedback: IslandTransientFeedback,
        val celebration: CelebrationEvent?,
        val confettiCounter: Int,
        val isReady: Boolean,
        val hasLocalAutoBackup: Boolean,
        val pendingVacationConfirmTime: String?,
        val hasAccessibilityPermission: Boolean,
        val showGuardPermissionCard: Boolean,
        val isFocusSheetOpen: Boolean
    )
}
