package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import android.accessibilityservice.AccessibilityServiceInfo
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppLimitEntity
import com.example.data.local.BlockedAppEntity
import com.example.data.local.FocusedWebsiteEntity
import com.example.data.local.FocusedYouTubeChannelEntity
import com.example.data.local.IslePrefsState
import com.example.data.usage.UsageTracker
import com.example.domain.AndroidVacationClock
import com.example.domain.FocusSessionPolicy
import com.example.domain.IsleRepository
import com.example.domain.VacationPolicy
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.focused.FocusedCategoryTimerPhase
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentDecision
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentRuleEngine
import com.example.domain.focused.FocusedContentSettings
import com.example.domain.focused.FocusedTimerController
import com.example.domain.focused.InstagramSurfaceContext
import com.example.domain.focused.RestrictionEnforcementAction
import com.example.domain.focused.SnapchatSurfaceContext
import com.example.domain.focused.SocialPlatform
import com.example.domain.focused.SupportedBrowsers
import com.example.domain.focused.WindowInspectionSnapshot
import com.example.domain.focused.YouTubePipTransition
import com.example.domain.focused.YouTubePlaybackVerification
import com.example.domain.focused.YouTubeSessionState
import com.example.domain.focused.YouTubeSurfaceState
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

/**
 * Offline, privacy-preserving AccessibilityService that reads ONLY the foreground package name
 * (`typeWindowStateChanged`, `canRetrieveWindowContent = false`, no view IDs, no content reading).
 *
 * - Enforces completely blocked apps (`blocked_apps`) immediately with a "<App> Blocked" shield.
 * - Enforces daily app limits configured in Room (`app_limits`) using the shared screen-time source,
 *   showing [BlockedActivity] solidly on screen (without racing `GLOBAL_ACTION_HOME` against it)
 *   and falling back to a `TYPE_ACCESSIBILITY_OVERLAY` window only if background launch is refused.
 * - Suspends daily-limit blocking ONLY while Vacation Mode is locked on, re-enabling immediately
 *   when the lock ends.
 * - Enforces Focus Timer phone lock whenever a persisted focus session is active.
 */
class GuardAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var latestLimits: Map<String, AppLimitEntity> = emptyMap()

    @Volatile
    private var latestBlockedApps: Map<String, BlockedAppEntity> = emptyMap()

    @Volatile
    private var latestPrefs: IslePrefsState = IslePrefsState()

    @Volatile
    private var latestFocusedChannels: List<FocusedYouTubeChannelEntity> = emptyList()

    @Volatile
    private var latestFocusedWebsites: List<FocusedWebsiteEntity> = emptyList()

    @Volatile
    private var latestFocusedTargetPackages: Set<String> = emptySet()

    @Volatile
    private var latestExcludedPackages: Set<String> = emptySet()

    @Volatile
    private var currentForegroundPkg: String? = null

    @Volatile
    private var currentForegroundClass: String = ""

    @Volatile
    private var foregroundSessionStartElapsedMs: Long = 0L

    @Volatile
    private var lastShieldTargetPkg: String? = null

    @Volatile
    private var lastShieldLaunchElapsedMs: Long = 0L

    @Volatile
    private var homeDismissedPkg: String? = null

    @Volatile
    private var homeDismissGraceUntilElapsedMs: Long = 0L

    @Volatile
    private var lastFocusedContentInspectElapsedMs: Long = 0L

    @Volatile
    private var lastFocusedBackActionElapsedMs: Long = 0L

    @Volatile
    private var consecutiveBackAttemptsForReason: Int = 0

    @Volatile
    private var lastFocusedReasonKey: String = ""

    @Volatile
    private var lastYouTubeWindowsEnabled: Boolean = false

    @Volatile
    private var lastFocusWindowsEnabled: Boolean = false

    @Volatile
    private var lastFocusedWindowsEnabled: Boolean = false

    @Volatile
    private var youtubeSessionState: YouTubeSessionState = YouTubeSessionState()

    @Volatile
    private var lastYouTubeActionElapsedMs: Long = 0L

    @Volatile
    private var lastYouTubeToastElapsedMs: Long = 0L

    @Volatile
    private var lastYouTubePipInspectElapsedMs: Long = 0L

    @Volatile
    private var lastYouTubePipActionElapsedMs: Long = 0L

    @Volatile
    private var consecutiveYouTubePipAttempts: Int = 0

    @Volatile
    private var lastFocusWindowInspectElapsedMs: Long = 0L

    @Volatile
    private var lastFocusSidebarActionElapsedMs: Long = 0L

    @Volatile
    private var lastFocusFloatingDismissElapsedMs: Long = 0L

    @Volatile
    private var lastFocusedWindowInspectElapsedMs: Long = 0L

    @Volatile
    private var pendingYouTubeReturnHomeUntilElapsedMs: Long = 0L

    @Volatile
    private var lastInstagramSafeContext: InstagramSurfaceContext = InstagramSurfaceContext.UNKNOWN

    @Volatile
    private var pendingInstagramReturnMessagesUntilElapsedMs: Long = 0L

    @Volatile
    private var lastSnapchatSafeContext: SnapchatSurfaceContext = SnapchatSurfaceContext.UNKNOWN

    @Volatile
    private var pendingSnapchatReturnMessagesUntilElapsedMs: Long = 0L

    @Volatile
    private var pendingBrowserNewTabInSwitcherUntilElapsedMs: Long = 0L

    @Volatile
    private var lastBlockedBrowserHost: String = ""

    @Volatile
    private var consecutiveBlockedBrowserAttempts: Int = 0

    private var scheduledLimitRunnable: Runnable? = null
    private var scheduledVacationEndRunnable: Runnable? = null
    private var scheduledFocusedTimerExpiryRunnable: Runnable? = null
    private var scheduledFocusedMidnightResetRunnable: Runnable? = null
    private var scheduledFocusedSilentFollowUpRunnable: Runnable? = null
    private var pendingFocusedReinspectRunnable: Runnable? = null
    private var pendingFocusedReinspectPkg: String? = null
    private var overlayFallbackCheckRunnable: Runnable? = null
    private var scheduledYoutubeRecheckRunnable: Runnable? = null
    private var scheduledYoutubePipFollowUpRunnable: Runnable? = null
    private var scheduledFocusWindowWatchdogRunnable: Runnable? = null
    private var scheduledFocusFloatingReboundRunnable: Runnable? = null
    private var overlayShieldView: View? = null
    private var lastFocusToastElapsedMs: Long = 0L
    private var systemEventReceiver: BroadcastReceiver? = null

    private val repository: IsleRepository by lazy { IsleRepository.getInstance(applicationContext) }
    private val clock: AndroidVacationClock by lazy { AndroidVacationClock(applicationContext) }
    private val focusedTimerController = FocusedTimerController()
    private val focusedTimerPersistChannel = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val pendingFocusedTimerOps = AtomicInteger(0)

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)

        serviceScope.launch(Dispatchers.IO) {
            for (op in focusedTimerPersistChannel) {
                try {
                    runCatching { op() }
                } finally {
                    pendingFocusedTimerOps.decrementAndGet()
                }
            }
        }

        serviceScope.launch {
            runCatching { repository.revalidateDisciplineAndObsession() }
        }

        serviceScope.launch {
            repository.excludedAppsFlow.collectLatest { list ->
                latestExcludedPackages = list.map { it.packageName }.toSet()
                reevaluateCurrentForeground(forceRefresh = false)
            }
        }

        serviceScope.launch {
            repository.appLimitsFlow.collectLatest { list ->
                latestLimits = list.associateBy { it.packageName }
                reevaluateCurrentForeground(forceRefresh = false)
            }
        }

        serviceScope.launch {
            repository.blockedAppsFlow.collectLatest { list ->
                latestBlockedApps = list.associateBy { it.packageName }
                reevaluateCurrentForeground(forceRefresh = false)
            }
        }

        serviceScope.launch {
            repository.focusedYoutubeChannelsFlow.collectLatest { channels ->
                latestFocusedChannels = channels
                // Invalidate cached YouTube approval immediately whenever the approved list changes.
                youtubeSessionState = youtubeSessionState.copy(
                    verification = YouTubePlaybackVerification.NONE,
                    matchedApprovedIdentifier = null
                )
                reevaluateFocusedContentIfRelevant()
            }
        }

        serviceScope.launch {
            repository.focusedWebsitesFlow.collectLatest { websites ->
                latestFocusedWebsites = websites
                reevaluateFocusedContentIfRelevant()
            }
        }

        serviceScope.launch {
            repository.prefsFlow.collectLatest { incomingPrefs ->
                val prefs = mergePendingFocusedTimerState(incomingPrefs)
                val nowWall = clock.wallTimeMillis()
                val nowElapsed = clock.elapsedRealtimeMillis()
                val syncedFocused = focusedTimerController.syncWithSettings(
                    settings = prefs.focusedContentSettings,
                    nowWallMs = nowWall,
                    nowElapsedMs = nowElapsed
                )
                val syncedPrefs = if (syncedFocused !== prefs.focusedContentSettings) {
                    prefs.withFocusedSettings(syncedFocused)
                } else {
                    prefs
                }
                latestPrefs = syncedPrefs
                syncFocusedContentTimerExpiry(syncedPrefs, nowWall, nowElapsed)
                val effectiveFocused = latestPrefs.focusedContentSettings.effectiveAt(nowWall)
                val newTargets = FocusedContentRuleEngine.activeTargetPackages(effectiveFocused)
                val enableYouTubeWindows = isYouTubeFocusActive(effectiveFocused)
                val enableSocialWindows = effectiveFocused.socialEnabled &&
                    (effectiveFocused.instagramBlockReels ||
                        effectiveFocused.facebookBlockReels ||
                        effectiveFocused.snapchatBlockSpotlight)
                if (effectiveFocused.youtubeEnabled && !enableYouTubeWindows) {
                    pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
                }
                if (effectiveFocused.socialEnabled && !enableSocialWindows) {
                    pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.SOCIAL, nowWall, nowElapsed)
                }
                val focusActive = latestPrefs.focusSessionState.isActiveAt(nowWall)
                val enableFocusedWindows = newTargets.isNotEmpty()
                val targetsChanged = newTargets != latestFocusedTargetPackages
                val ytWindowsChanged = enableYouTubeWindows != lastYouTubeWindowsEnabled
                val focusWindowsChanged = focusActive != lastFocusWindowsEnabled
                val focusedWindowsChanged = enableFocusedWindows != lastFocusedWindowsEnabled
                latestFocusedTargetPackages = newTargets
                lastYouTubeWindowsEnabled = enableYouTubeWindows
                lastFocusWindowsEnabled = focusActive
                lastFocusedWindowsEnabled = enableFocusedWindows
                if (targetsChanged || ytWindowsChanged || focusWindowsChanged || focusedWindowsChanged) {
                    syncAccessibilityEventMask(
                        enableContentEvents = enableFocusedWindows,
                        enableInteractiveWindows = enableYouTubeWindows || focusActive || enableFocusedWindows
                    )
                }
                if (!enableYouTubeWindows) {
                    resetYouTubeSessionState()
                }
                syncVacationTimer(latestPrefs)
                val boot = clock.bootCount()
                val vacationActive = VacationPolicy.isLockActive(
                    state = latestPrefs.vacationLockState,
                    nowWallMs = nowWall,
                    nowElapsedMs = nowElapsed,
                    currentBootCount = boot
                )
                if (focusActive) {
                    cancelTrailingFocusedReinspect()
                    pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
                    cancelScheduledLimitCheck()
                    dismissOverlayShield()
                    reevaluateCurrentForeground(forceRefresh = false)
                    mainHandler.post {
                        inspectFocusSessionWindows(forceEnforce = true)
                    }
                } else {
                    mainHandler.post {
                        cancelFocusWindowWatchdog()
                        cancelFocusFloatingRebound()
                    }
                    if (vacationActive) {
                        cancelScheduledLimitCheck()
                        reevaluateCurrentForeground(forceRefresh = false)
                    } else {
                        reevaluateCurrentForeground(forceRefresh = false)
                    }
                }
                if (!focusActive) {
                    reevaluateFocusedContentIfRelevant()
                }
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF,
                    Intent.ACTION_SHUTDOWN -> {
                        val nowWall = clock.wallTimeMillis()
                        val nowElapsed = clock.elapsedRealtimeMillis()
                        cancelTrailingFocusedReinspect()
                        pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
                        cancelScheduledLimitCheck()
                        resetYouTubeSessionState()
                        resetFocusedContextState()
                        foregroundSessionStartElapsedMs = 0L
                        lastShieldTargetPkg = null
                        repository.liveUsageEngine.onWindowOrScreenEvent(
                            foregroundPackage = null,
                            screenInteractive = false
                        )
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        val unlocked = repository.usageTracker.isScreenInteractiveAndUnlocked()
                        foregroundSessionStartElapsedMs = if (unlocked && currentForegroundPkg != null) {
                            SystemClock.elapsedRealtime()
                        } else {
                            0L
                        }
                        reconcileFocusedTimerClockShift(
                            nowWall = clock.wallTimeMillis(),
                            nowElapsed = clock.elapsedRealtimeMillis()
                        )
                        repository.liveUsageEngine.onWindowOrScreenEvent(
                            foregroundPackage = if (unlocked) currentForegroundPkg else null,
                            screenInteractive = unlocked
                        )
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        val fgPkg = currentForegroundPkg
                        if (fgPkg != null) {
                            foregroundSessionStartElapsedMs = SystemClock.elapsedRealtime()
                            reevaluateCurrentForeground(forceRefresh = true)
                        } else {
                            repository.liveUsageEngine.onWindowOrScreenEvent(
                                foregroundPackage = null,
                                screenInteractive = true
                            )
                        }
                        reevaluateFocusedContentIfRelevant()
                    }
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_DATE_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        repository.usageTracker.invalidateCache()
                        val unlocked = repository.usageTracker.isScreenInteractiveAndUnlocked()
                        foregroundSessionStartElapsedMs = if (unlocked && currentForegroundPkg != null) {
                            SystemClock.elapsedRealtime()
                        } else {
                            0L
                        }
                        syncVacationTimer(latestPrefs)
                        reconcileFocusedTimerClockShift(
                            nowWall = clock.wallTimeMillis(),
                            nowElapsed = clock.elapsedRealtimeMillis()
                        )
                        serviceScope.launch {
                            runCatching { repository.syncTodayAndRollover() }
                            if (currentForegroundPkg != null) {
                                reevaluateCurrentForeground(forceRefresh = true)
                            }
                        }
                    }
                }
            }
        }
        systemEventReceiver = receiver
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SHUTDOWN)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            registerReceiver(receiver, filter)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val eventType = event?.eventType ?: return

        // Detect floating/small windows & Smart Sidebar during Focus Sessions, SystemUI shade/recents
        // occlusion over active Focused Content timers, and YouTube Picture-in-Picture.
        if (eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val nowWall = clock.wallTimeMillis()
            val nowElapsed = clock.elapsedRealtimeMillis()
            if (latestPrefs.focusSessionState.isActiveAt(nowWall)) {
                inspectFocusSessionWindows(forceEnforce = false)
                return
            }
            if (latestFocusedTargetPackages.isNotEmpty() || focusedTimerController.hasActiveRun()) {
                inspectInteractiveWindowsForFocusedTimers(nowWall, nowElapsed, force = false)
            }
            val effectiveFocused = latestPrefs.focusedContentSettings.effectiveAt(nowWall)
            if (isYouTubeFocusActive(effectiveFocused)) {
                inspectYouTubePipWindows(throttled = true)
            }
            return
        }

        val pkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return

        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // Guard against background/animation window updates hijacking currentForegroundPkg.
            val activeRootPkg = runCatching {
                rootInActiveWindow?.packageName?.toString()?.takeIf { it.isNotBlank() }
            }.getOrNull()
            if (activeRootPkg != null && !activeRootPkg.equals(pkg, ignoreCase = true)) {
                if (!isTransientSystemOrImePackage(activeRootPkg) &&
                    !activeRootPkg.equals(currentForegroundPkg, ignoreCase = true)
                ) {
                    val nowWallSync = clock.wallTimeMillis()
                    val nowElapsedSync = clock.elapsedRealtimeMillis()
                    currentForegroundPkg = activeRootPkg
                    cancelTrailingFocusedReinspect()
                    pauseNonMatchingCategoriesOnSwitch(activeRootPkg, nowWallSync, nowElapsedSync)
                    if (activeRootPkg in latestFocusedTargetPackages) {
                        evaluateFocusedContentForActiveWindow(activeRootPkg, throttled = true)
                    }
                }
                return
            }
            if (pkg in latestFocusedTargetPackages && !isTransientSystemOrImePackage(pkg)) {
                currentForegroundPkg = pkg
                evaluateFocusedContentForActiveWindow(pkg, throttled = true)
            }
            return
        }

        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (pkg == UsageTracker.SYSTEM_UI_PACKAGE) {
            val nowWall = clock.wallTimeMillis()
            val nowElapsed = clock.elapsedRealtimeMillis()
            if (focusedTimerController.hasActiveRun() ||
                latestPrefs.focusedContentSettings.hasAnyActiveTimerAt(nowWall)
            ) {
                inspectInteractiveWindowsForFocusedTimers(nowWall, nowElapsed, force = true)
            }
            return
        }
        if (isTransientSystemOrImePackage(pkg)) return
        val cls = event.className?.toString().orEmpty()

        val pkgChanged = pkg != currentForegroundPkg
        if (pkgChanged) {
            cancelScheduledLimitCheck()
            cancelScheduledFocusedSilentFollowUp()
            cancelTrailingFocusedReinspect()
            currentForegroundPkg = pkg
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            onForegroundPackageSwitchedForFocusedContext(pkg)
            foregroundSessionStartElapsedMs = if (repository.usageTracker.isScreenInteractiveAndUnlocked()) {
                SystemClock.elapsedRealtime()
            } else {
                0L
            }
            if (pkg == packageName) {
                dismissOverlayShield()
            } else {
                if (pkg != lastShieldTargetPkg) {
                    // User navigated away (e.g. to Home or another app), so re-opening the blocked app
                    // immediately triggers the shield again without waiting for any cooldown.
                    lastShieldTargetPkg = null
                }
                if (pkg != homeDismissedPkg) {
                    homeDismissedPkg = null
                    homeDismissGraceUntilElapsedMs = 0L
                }
            }
        }
        currentForegroundClass = cls

        // Every window change invalidates the cache first and triggers a fresh LiveUsageEngine read.
        evaluatePackage(pkg = pkg, cls = cls, forceRefresh = true, fromWindowChange = true)

        // Pause any running watch-allowance timers for categories the user just navigated away from.
        if (pkgChanged) {
            val nowWallSwitch = clock.wallTimeMillis()
            val nowElapsedSwitch = clock.elapsedRealtimeMillis()
            pauseNonMatchingCategoriesOnSwitch(pkg, nowWallSwitch, nowElapsedSwitch)
        }

        // Independent Focused Content inspection for targeted apps/browsers only.
        if (pkg in latestFocusedTargetPackages) {
            evaluateFocusedContentForActiveWindow(pkg, throttled = false)
        }
    }

    override fun onInterrupt() {
        cancelTrailingFocusedReinspect()
        pauseAllRunningAllowanceTimers(clock.wallTimeMillis(), clock.elapsedRealtimeMillis())
        cancelScheduledLimitCheck()
        cancelScheduledFocusedSilentFollowUp()
        cancelFocusWindowWatchdog()
        cancelFocusFloatingRebound()
        resetYouTubeSessionState()
        resetFocusedContextState()
    }

    override fun onDestroy() {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        val destroyWall = clock.wallTimeMillis()
        val destroyElapsed = clock.elapsedRealtimeMillis()
        val pauseResult = focusedTimerController.pauseAllRunning(
            settings = latestPrefs.focusedContentSettings,
            nowWallMs = destroyWall,
            nowElapsedMs = destroyElapsed
        )
        if (pauseResult.changed) {
            latestPrefs = latestPrefs.withFocusedSettings(pauseResult.updatedSettings)
            val remainingOverrides = pauseResult.pausedCategories
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    repository.pauseAllRunningFocusedTimers(
                        nowWallMs = destroyWall,
                        remainingOverrides = remainingOverrides,
                        notifyService = false
                    )
                }
            }
        }
        cancelTrailingFocusedReinspect()
        cancelScheduledLimitCheck()
        cancelVacationEndTimer()
        cancelScheduledFocusedTimerExpiry()
        cancelScheduledFocusedMidnightReset()
        cancelScheduledFocusedSilentFollowUp()
        cancelOverlayFallbackCheck()
        cancelFocusWindowWatchdog()
        cancelFocusFloatingRebound()
        resetYouTubeSessionState()
        resetFocusedContextState()
        dismissOverlayShield()
        systemEventReceiver?.let { runCatching { unregisterReceiver(it) } }
        systemEventReceiver = null
        focusedTimerPersistChannel.close()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun syncVacationTimer(prefs: IslePrefsState) {
        cancelVacationEndTimer()
        val lock = prefs.vacationLockState
        if (!lock.vacationMode) return

        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        val boot = clock.bootCount()

        if (lock.lockedUntilWallMs <= 0L || VacationPolicy.isLockExpired(lock, nowWall, nowElapsed, boot)) {
            triggerVacationAutoEnd()
            return
        }

        val remainingMs = VacationPolicy.remainingLockMillis(lock, nowWall, nowElapsed, boot)
        if (remainingMs > 0L) {
            val runnable = Runnable { triggerVacationAutoEnd() }
            scheduledVacationEndRunnable = runnable
            mainHandler.postDelayed(runnable, remainingMs + 250L)
        }
    }

    private fun triggerVacationAutoEnd() {
        serviceScope.launch {
            repository.checkAndFinalizeExpiredVacation()
            reevaluateCurrentForeground(forceRefresh = true)
        }
    }

    private fun reevaluateCurrentForeground(forceRefresh: Boolean) {
        val pkg = currentForegroundPkg ?: return
        evaluatePackage(pkg = pkg, cls = currentForegroundClass, forceRefresh = forceRefresh)
    }

    private fun evaluatePackage(
        pkg: String,
        cls: String,
        forceRefresh: Boolean,
        fromWindowChange: Boolean = false
    ) {
        val prefs = latestPrefs
        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        val boot = clock.bootCount()
        val focusSession = prefs.focusSessionState
        val focusActive = focusSession.isActiveAt(nowWall)

        // 1. Fast synchronous path for Focus Timer phone lock (Normal & Discipline Mode),
        //    including Smart Sidebar, floating/small freeform windows, PiP, and split-screen.
        if (focusActive) {
            if (fromWindowChange) {
                repository.liveUsageEngine.onWindowOrScreenEvent(
                    foregroundPackage = pkg,
                    screenInteractive = repository.usageTracker.isScreenInteractiveAndUnlocked()
                )
            }
            val timeFormatted = if (focusSession.isFlowtime) {
                FocusSessionPolicy.formatElapsedTime(focusSession.elapsedMillisAt(nowWall))
            } else {
                FocusSessionPolicy.formatRemainingTime(focusSession.remainingMillisAt(nowWall))
            }
            if (LimitGuardPolicy.isSmartSidebarOrFloatingLauncherPackage(pkg, cls)) {
                cancelScheduledLimitCheck()
                mainHandler.post {
                    dismissSmartSidebarAndRefocus(
                        isFlowtime = focusSession.isFlowtime,
                        timeFormatted = timeFormatted
                    )
                }
                return
            }
            val focusDecision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = packageName,
                exemptPackages = resolveExemptPackages(),
                focusSessionActive = true,
                vacationLock = prefs.vacationLockState,
                limitMinutesForPackage = null,
                usedMillisToday = 0L,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot,
                foregroundClassName = cls,
                isAppBlocked = false
            )
            if (focusDecision.action == GuardAction.BOUNCE_FOCUS_LOCK) {
                cancelScheduledLimitCheck()
                mainHandler.post {
                    val handledAsWindow = inspectFocusSessionWindows(forceEnforce = true)
                    if (!handledAsWindow) {
                        bounceBackToBuildForFocus(
                            isFlowtime = focusSession.isFlowtime,
                            timeFormatted = timeFormatted
                        )
                        scheduleFocusWindowWatchdog(FOCUS_WINDOW_QUICK_RECHECK_MS)
                    }
                }
            } else if (fromWindowChange) {
                // Even when Build or an exempt package emits an event, inspect interactive windows
                // to catch any coexisting floating/small window or Smart Sidebar above Build.
                mainHandler.post {
                    inspectFocusSessionWindows(forceEnforce = false)
                }
            }
            return
        }

        // 2. Fast synchronous path for completely blocked apps (zero wait on UsageStats).
        val blockedEntity = latestBlockedApps[pkg]
        if (blockedEntity != null) {
            if (fromWindowChange) {
                repository.liveUsageEngine.onWindowOrScreenEvent(
                    foregroundPackage = pkg,
                    screenInteractive = repository.usageTracker.isScreenInteractiveAndUnlocked()
                )
            }
            val blockedDecision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = packageName,
                exemptPackages = resolveExemptPackages(),
                focusSessionActive = false,
                vacationLock = prefs.vacationLockState,
                limitMinutesForPackage = null,
                usedMillisToday = 0L,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot,
                foregroundClassName = cls,
                isAppBlocked = true
            )
            if (blockedDecision.action == GuardAction.BLOCK_APP_PERMANENT) {
                cancelScheduledLimitCheck()
                showAppShield(
                    targetPkg = pkg,
                    appLabel = blockedEntity.appLabel,
                    mode = ShieldMode.APP_BLOCKED
                )
                return
            }
        }

        // 2b. Fast synchronous path if Discipline Mode daily limit is already latched for today.
        val fastTodayIso = VacationPolicy.logicalDateFor(
            nowWallMs = nowWall,
            dayStartHour = prefs.dayStartHour
        ).toIso()
        val fastDisciplineExempt = resolveDisciplineExemptPackages()
        if (prefs.disciplineModeEnabled &&
            prefs.disciplineDailyLimitLatchDateIso == fastTodayIso
        ) {
            val fastDisciplineDecision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = packageName,
                exemptPackages = resolveExemptPackages(),
                focusSessionActive = false,
                vacationLock = prefs.vacationLockState,
                limitMinutesForPackage = null,
                usedMillisToday = 0L,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed,
                currentBootCount = boot,
                foregroundClassName = cls,
                isAppBlocked = false,
                disciplineModeEnabled = true,
                disciplineTotalUsedMillisToday = 0L,
                disciplineDailyGoalMinutes = prefs.dailyGoalMinutes,
                disciplineLimitLatchedDateIso = prefs.disciplineDailyLimitLatchDateIso,
                todayDateIso = fastTodayIso,
                isEssentialApp = false,
                disciplineExemptPackages = fastDisciplineExempt
            )
            if (fastDisciplineDecision.action == GuardAction.BLOCK_DISCIPLINE_DAILY_LIMIT) {
                cancelScheduledLimitCheck()
                showAppShield(
                    targetPkg = pkg,
                    appLabel = resolveAppLabel(pkg),
                    mode = ShieldMode.DISCIPLINE_LIMIT
                )
                return
            }
        }

        val limitEntity = latestLimits[pkg]
        val sessionStartElapsed = foregroundSessionStartElapsedMs

        serviceScope.launch {
            val freshLive = if (fromWindowChange || forceRefresh) {
                repository.liveUsageEngine.onWindowOrScreenEventAndRead(
                    foregroundPackage = pkg,
                    screenInteractive = repository.usageTracker.isScreenInteractiveAndUnlocked()
                )
            } else {
                null
            }

            if (freshLive != null && freshLive.hasUsagePermission && freshLive.totalMinutes > 0) {
                runCatching {
                    com.example.notifications.CustomNotificationScheduler.evaluateScreenTimeNow(
                        context = applicationContext,
                        todayScreenTimeMinutes = freshLive.totalMinutes,
                        logicalTodayIso = freshLive.logicalDate.toIso()
                    )
                }
            }

            val currentBlocked = latestBlockedApps[pkg]
            val vacationActive = VacationPolicy.isLockActive(
                state = prefs.vacationLockState,
                nowWallMs = clock.wallTimeMillis(),
                nowElapsedMs = clock.elapsedRealtimeMillis(),
                currentBootCount = clock.bootCount()
            )
            val usedMillis = if (limitEntity != null && !vacationActive && currentBlocked == null) {
                if (freshLive != null) {
                    repository.liveUsageEngine.currentPackageUsedMillis(
                        packageName = pkg,
                        foregroundSessionStartElapsedMs = sessionStartElapsed
                    )
                } else {
                    repository.readPackageUsedMillisToday(
                        packageName = pkg,
                        dayStartHour = prefs.dayStartHour,
                        forceRefresh = false,
                        foregroundSessionStartElapsedMs = sessionStartElapsed
                    )
                }
            } else {
                0L
            }

            val evalNowWall = clock.wallTimeMillis()
            val evalPrefs = latestPrefs
            val evalFocusSession = evalPrefs.focusSessionState
            val effectiveLive = freshLive ?: repository.liveUsageEngine.liveUsage.value
            val evalTodayIso = VacationPolicy.logicalDateFor(
                nowWallMs = evalNowWall,
                dayStartHour = evalPrefs.dayStartHour
            ).toIso()
            val disciplineTotalUsedMs = if (effectiveLive.hasUsagePermission &&
                effectiveLive.logicalDate.toIso() == evalTodayIso
            ) {
                effectiveLive.totalMillis
            } else {
                0L
            }
            if (evalPrefs.disciplineModeEnabled &&
                evalPrefs.disciplineDailyLimitLatchDateIso != evalTodayIso &&
                DisciplinePolicy.isDailyLimitEnforced(
                    disciplineEnabled = true,
                    usedMillisToday = disciplineTotalUsedMs,
                    dailyGoalMinutes = evalPrefs.dailyGoalMinutes,
                    latchedDateIso = evalPrefs.disciplineDailyLimitLatchDateIso,
                    todayDateIso = evalTodayIso
                )
            ) {
                repository.preferences.latchDisciplineDailyLimitReached(evalTodayIso)
            }

            val decision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = packageName,
                exemptPackages = resolveExemptPackages(),
                focusSessionActive = evalFocusSession.isActiveAt(evalNowWall),
                vacationLock = evalPrefs.vacationLockState,
                limitMinutesForPackage = limitEntity?.limitMinutes,
                usedMillisToday = usedMillis,
                nowWallMs = evalNowWall,
                nowElapsedMs = clock.elapsedRealtimeMillis(),
                currentBootCount = clock.bootCount(),
                foregroundClassName = cls,
                isAppBlocked = currentBlocked != null,
                disciplineModeEnabled = evalPrefs.disciplineModeEnabled,
                disciplineTotalUsedMillisToday = disciplineTotalUsedMs,
                disciplineDailyGoalMinutes = evalPrefs.dailyGoalMinutes,
                disciplineLimitLatchedDateIso = evalPrefs.disciplineDailyLimitLatchDateIso,
                todayDateIso = evalTodayIso,
                isEssentialApp = false,
                disciplineExemptPackages = resolveDisciplineExemptPackages()
            )

            if (decision.vacationExpired) {
                repository.checkAndFinalizeExpiredVacation()
            }

            when (decision.action) {
                GuardAction.ALLOW -> cancelScheduledLimitCheck()
                GuardAction.BLOCK_APP_PERMANENT -> {
                    cancelScheduledLimitCheck()
                    if (currentForegroundPkg == pkg) {
                        showAppShield(
                            targetPkg = pkg,
                            appLabel = currentBlocked?.appLabel ?: limitEntity?.appLabel ?: pkg,
                            mode = ShieldMode.APP_BLOCKED
                        )
                    }
                }
                GuardAction.BLOCK_DAILY_LIMIT -> {
                    cancelScheduledLimitCheck()
                    if (currentForegroundPkg == pkg) {
                        showAppShield(
                            targetPkg = pkg,
                            appLabel = limitEntity?.appLabel ?: pkg,
                            mode = ShieldMode.DAILY_LIMIT
                        )
                    }
                }
                GuardAction.BLOCK_DISCIPLINE_DAILY_LIMIT -> {
                    cancelScheduledLimitCheck()
                    if (currentForegroundPkg == pkg) {
                        showAppShield(
                            targetPkg = pkg,
                            appLabel = resolveAppLabel(pkg),
                            mode = ShieldMode.DISCIPLINE_LIMIT
                        )
                    }
                }
                GuardAction.SCHEDULE_LIMIT_CHECK -> {
                    if (currentForegroundPkg == pkg && decision.scheduleDelayMs > 0L) {
                        scheduleLimitCheck(pkg, decision.scheduleDelayMs)
                    }
                }
                GuardAction.BOUNCE_FOCUS_LOCK -> {
                    cancelScheduledLimitCheck()
                    bounceBackToBuildForFocus(
                        isFlowtime = evalFocusSession.isFlowtime,
                        timeFormatted = if (evalFocusSession.isFlowtime) {
                            FocusSessionPolicy.formatElapsedTime(evalFocusSession.elapsedMillisAt(evalNowWall))
                        } else {
                            FocusSessionPolicy.formatRemainingTime(evalFocusSession.remainingMillisAt(evalNowWall))
                        }
                    )
                }
            }
        }
    }

    private fun bounceBackToBuildForFocus(isFlowtime: Boolean, timeFormatted: String) {
        mainHandler.post {
            val bounceIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(MainActivity.EXTRA_FOCUS_BOUNCE, true)
            }
            runCatching { startActivity(bounceIntent) }

            val nowElapsed = SystemClock.elapsedRealtime()
            if (nowElapsed - lastFocusToastElapsedMs >= FOCUS_TOAST_THROTTLE_MS) {
                lastFocusToastElapsedMs = nowElapsed
                val msg = if (isFlowtime) {
                    getString(R.string.focus_flowtime_bounce_toast, timeFormatted)
                } else {
                    getString(R.string.focus_bounce_toast, timeFormatted)
                }
                Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Scans ALL interactive windows (`AccessibilityService.getWindows()`) during an active Focus
     * Session (Normal or Discipline Mode) so OEM Smart Sidebars and floating/small/freeform/PiP
     * windows cannot be opened or interacted with over Build.
     *
     * Returns `true` if a floating/small window or Smart Sidebar violation was detected and handled.
     */
    private fun inspectFocusSessionWindows(forceEnforce: Boolean): Boolean {
        val nowWall = clock.wallTimeMillis()
        val focusSession = latestPrefs.focusSessionState
        if (!focusSession.isActiveAt(nowWall)) {
            cancelFocusWindowWatchdog()
            cancelFocusFloatingRebound()
            return false
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (!forceEnforce &&
            (nowElapsed - lastFocusWindowInspectElapsedMs) < FOCUS_WINDOW_INSPECT_THROTTLE_MS
        ) {
            return false
        }
        lastFocusWindowInspectElapsedMs = nowElapsed

        val windowList = runCatching { windows }.getOrNull().orEmpty()
        if (windowList.isEmpty()) return false

        val displayWidth = resources.displayMetrics.widthPixels
        val displayHeight = resources.displayMetrics.heightPixels
        val bounds = Rect()
        val snapshots = ArrayList<FocusWindowSnapshot>(windowList.size)
        val rootsByPackage = HashMap<String, AccessibilityNodeInfo>()
        var unresolvedAppWindowCount = 0

        for (win in windowList) {
            val type = win.type
            if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            val isAppWin = type == AccessibilityWindowInfo.TYPE_APPLICATION
            val isSystemWin = type == AccessibilityWindowInfo.TYPE_SYSTEM
            if (!isAppWin && !isSystemWin) continue

            val root = runCatching { win.root }.getOrNull()
            val pkg = root?.packageName?.toString()?.takeIf { it.isNotBlank() }
            if (pkg == null) {
                if (isAppWin) unresolvedAppWindowCount++
                continue
            }
            val cls = root.className?.toString().orEmpty()

            val isPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                runCatching { win.isInPictureInPictureMode }.getOrDefault(false)

            bounds.setEmpty()
            runCatching { win.getBoundsInScreen(bounds) }
            val isFloatingOrSmall = !bounds.isEmpty &&
                displayWidth > 0 &&
                displayHeight > 0 &&
                (bounds.width() < (displayWidth * 0.90f) || bounds.height() < (displayHeight * 0.85f))

            snapshots.add(
                FocusWindowSnapshot(
                    packageName = pkg,
                    className = cls,
                    isApplicationWindow = isAppWin,
                    isPictureInPicture = isPip,
                    isFloatingOrSmallBounds = isFloatingOrSmall,
                    isActive = win.isActive,
                    isFocused = win.isFocused
                )
            )
            if (pkg != packageName && root != null && !rootsByPackage.containsKey(pkg)) {
                rootsByPackage[pkg] = root
            }
        }

        val evaluation = LimitGuardPolicy.evaluateFocusSessionWindows(
            windows = snapshots,
            ownPackage = packageName,
            exemptPackages = resolveExemptPackages(),
            focusSessionActive = true
        )

        val timeFormatted = if (focusSession.isFlowtime) {
            FocusSessionPolicy.formatElapsedTime(focusSession.elapsedMillisAt(nowWall))
        } else {
            FocusSessionPolicy.formatRemainingTime(focusSession.remainingMillisAt(nowWall))
        }

        return when (evaluation.violation) {
            FocusWindowViolationType.NONE -> {
                if (unresolvedAppWindowCount > 0) {
                    scheduleFocusWindowWatchdog(FOCUS_WINDOW_QUICK_RECHECK_MS)
                } else {
                    cancelFocusWindowWatchdog()
                }
                false
            }
            FocusWindowViolationType.SMART_SIDEBAR_OPEN -> {
                dismissSmartSidebarAndRefocus(
                    isFlowtime = focusSession.isFlowtime,
                    timeFormatted = timeFormatted
                )
                true
            }
            FocusWindowViolationType.FLOATING_OR_SMALL_APP_WINDOW -> {
                val offendingPkg = evaluation.offendingPackage
                val offendingRoot = offendingPkg?.let { rootsByPackage[it] }
                quietActiveMediaSilently()
                dismissFloatingWindowsAndReturnToBuild(
                    offendingRoot = offendingRoot,
                    isFlowtime = focusSession.isFlowtime,
                    timeFormatted = timeFormatted
                )
                scheduleFocusWindowWatchdog(FOCUS_WINDOW_WATCHDOG_MS)
                true
            }
            FocusWindowViolationType.FULLSCREEN_OTHER_APP_WINDOW -> {
                bounceBackToBuildForFocus(
                    isFlowtime = focusSession.isFlowtime,
                    timeFormatted = timeFormatted
                )
                scheduleFocusWindowWatchdog(FOCUS_WINDOW_QUICK_RECHECK_MS)
                false
            }
        }
    }

    private fun dismissSmartSidebarAndRefocus(
        isFlowtime: Boolean,
        timeFormatted: String
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if ((nowElapsed - lastFocusSidebarActionElapsedMs) >= FOCUS_SIDEBAR_ACTION_COOLDOWN_MS) {
            lastFocusSidebarActionElapsedMs = nowElapsed
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            bounceBackToBuildForFocus(isFlowtime = isFlowtime, timeFormatted = timeFormatted)
        }
        scheduleFocusWindowWatchdog(FOCUS_WINDOW_QUICK_RECHECK_MS)
    }

    /**
     * Actively dismisses any floating/small/freeform app window opened via Smart Sidebar:
     * 1. Attempts to click the OEM floating-window close button in its accessibility hierarchy.
     * 2. Sends `GLOBAL_ACTION_HOME` (which collapses/minimizes floating windows and split-screen on
     *    ColorOS/Realme UI, MIUI/HyperOS, and One UI) followed shortly by re-launching Build.
     */
    private fun dismissFloatingWindowsAndReturnToBuild(
        offendingRoot: AccessibilityNodeInfo?,
        isFlowtime: Boolean,
        timeFormatted: String
    ) {
        val clickedClose = offendingRoot != null && tryClickFloatingWindowCloseControl(offendingRoot)
        val nowElapsed = SystemClock.elapsedRealtime()
        if ((nowElapsed - lastFocusFloatingDismissElapsedMs) < FOCUS_FLOATING_DISMISS_COOLDOWN_MS) {
            return
        }
        lastFocusFloatingDismissElapsedMs = nowElapsed

        if (!clickedClose) {
            runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
        }
        cancelFocusFloatingRebound()
        val rebound = Runnable {
            scheduledFocusFloatingReboundRunnable = null
            val stillFocus = latestPrefs.focusSessionState.isActiveAt(clock.wallTimeMillis())
            if (stillFocus) {
                bounceBackToBuildForFocus(isFlowtime = isFlowtime, timeFormatted = timeFormatted)
                scheduleFocusWindowWatchdog(FOCUS_WINDOW_QUICK_RECHECK_MS)
            }
        }
        scheduledFocusFloatingReboundRunnable = rebound
        mainHandler.postDelayed(rebound, FOCUS_FLOATING_HOME_REBOUND_MS)
    }

    private fun tryClickFloatingWindowCloseControl(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 80) {
            val node = queue.removeFirst()
            visited++
            val viewId = runCatching { node.viewIdResourceName }.getOrNull().orEmpty().lowercase()
            val desc = runCatching { node.contentDescription }.getOrNull()?.toString().orEmpty().lowercase()
            val isFloatingCloseTarget =
                viewId.contains("freeform_close") ||
                    viewId.contains("caption_close") ||
                    viewId.contains("close_window") ||
                    viewId.contains("mini_close") ||
                    viewId.contains("exit_freeform") ||
                    viewId.contains("pop_close") ||
                    viewId.endsWith("btn_close") ||
                    viewId.endsWith("close_btn") ||
                    desc == "close" ||
                    desc == "close window" ||
                    desc == "exit floating window" ||
                    desc == "dismiss"
            if (isFloatingCloseTarget) {
                val clicked = runCatching {
                    if (node.isClickable) {
                        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    } else {
                        val parent = node.parent
                        parent != null && parent.isClickable &&
                            parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                }.getOrDefault(false)
                if (clicked) return true
            }
            val childCount = runCatching { node.childCount }.getOrDefault(0)
            for (i in 0 until childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                queue.add(child)
            }
        }
        return false
    }

    private fun scheduleFocusWindowWatchdog(delayMs: Long) {
        cancelFocusWindowWatchdog()
        val runnable = Runnable {
            scheduledFocusWindowWatchdogRunnable = null
            inspectFocusSessionWindows(forceEnforce = true)
        }
        scheduledFocusWindowWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelFocusWindowWatchdog() {
        scheduledFocusWindowWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledFocusWindowWatchdogRunnable = null
    }

    private fun cancelFocusFloatingRebound() {
        scheduledFocusFloatingReboundRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledFocusFloatingReboundRunnable = null
    }

    /**
     * Launches [BlockedActivity] directly on top of the blocked or limit-reached app WITHOUT
     * calling `performGlobalAction(GLOBAL_ACTION_HOME)` beforehand (which previously raced with
     * `startActivity` and hid the shield after a split second). The shield remains solidly on
     * screen until the user taps the Home button (which navigates to the mobile Home screen).
     */
    private fun showAppShield(
        targetPkg: String,
        appLabel: String,
        mode: ShieldMode,
        reasonDetail: String = ""
    ) {
        mainHandler.post {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (homeDismissGraceUntilElapsedMs > nowElapsed && targetPkg == homeDismissedPkg) {
                return@post
            }
            if (currentForegroundPkg != null &&
                currentForegroundPkg != targetPkg &&
                currentForegroundPkg != packageName
            ) {
                return@post
            }
            val activeRootPkg = runCatching {
                rootInActiveWindow?.packageName?.toString()?.takeIf { it.isNotBlank() }
            }.getOrNull()
            if (activeRootPkg != null &&
                activeRootPkg != targetPkg &&
                activeRootPkg != packageName &&
                !isTransientSystemOrImePackage(activeRootPkg)
            ) {
                return@post
            }
            val duplicateBurst = lastShieldTargetPkg == targetPkg &&
                (nowElapsed - lastShieldLaunchElapsedMs) < SHIELD_DEDUPE_WINDOW_MS
            if (duplicateBurst && (BlockedActivity.isCurrentlyVisible || overlayShieldView != null)) {
                return@post
            }

            cancelOverlayFallbackCheck()
            lastShieldTargetPkg = targetPkg
            lastShieldLaunchElapsedMs = nowElapsed

            val launchResult = runCatching {
                startActivity(BlockedActivity.createIntent(this, appLabel, mode, reasonDetail))
            }
            if (launchResult.isFailure) {
                showAccessibilityOverlayShield(appLabel, mode, reasonDetail)
                return@post
            }

            // Fallback to TYPE_ACCESSIBILITY_OVERLAY only if background activity start was refused.
            val verifyRunnable = Runnable {
                val verifyElapsed = SystemClock.elapsedRealtime()
                if (!BlockedActivity.isCurrentlyVisible &&
                    BlockedActivity.lastResumedElapsedMs < nowElapsed &&
                    currentForegroundPkg == targetPkg &&
                    !(homeDismissGraceUntilElapsedMs > verifyElapsed && targetPkg == homeDismissedPkg)
                ) {
                    showAccessibilityOverlayShield(appLabel, mode, reasonDetail)
                }
            }
            overlayFallbackCheckRunnable = verifyRunnable
            mainHandler.postDelayed(verifyRunnable, OVERLAY_FALLBACK_VERIFY_MS)
        }
    }

    private fun showAccessibilityOverlayShield(
        appLabel: String,
        mode: ShieldMode,
        reasonDetail: String = ""
    ) {
        dismissOverlayShield()
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val prefs = latestPrefs
        val isDark = when (prefs.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        val bgColor = if (isDark) Color.parseColor("#121318") else Color.parseColor("#F7F7FA")
        val textColor = if (isDark) Color.parseColor("#F2F2F7") else Color.parseColor("#18181E")
        val accentColor = prefs.resolvedAccentColor.toArgb()
        val onAccentColor = if (isColorLight(accentColor)) Color.parseColor("#141418") else Color.WHITE

        val dp = resources.displayMetrics.density
        fun Int.dpPx(): Int = (this * dp).toInt()

        val root = FrameLayout(this).apply {
            setBackgroundColor(bgColor)
            isClickable = true
            isFocusable = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24.dpPx(), 24.dpPx(), 24.dpPx(), 24.dpPx())
        }

        val titleView = TextView(this).apply {
            text = when (mode) {
                ShieldMode.DAILY_LIMIT -> getString(R.string.blocked_daily_limit_title, appLabel)
                ShieldMode.APP_BLOCKED -> getString(R.string.blocked_app_title, appLabel)
                ShieldMode.FOCUSED_CONTENT -> {
                    val base = getString(R.string.blocked_focused_content_title, appLabel)
                    if (reasonDetail.isNotBlank()) "$base\n$reasonDetail" else base
                }
                ShieldMode.DISCIPLINE_LIMIT -> {
                    val base = getString(R.string.blocked_discipline_limit_title)
                    val detail = reasonDetail.ifBlank { getString(R.string.blocked_discipline_limit_detail) }
                    "$base\n$detail"
                }
            }
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val homeBtnBg = GradientDrawable().apply {
            setColor(accentColor)
            cornerRadius = 28.dpPx().toFloat()
        }

        val homeButton = Button(this).apply {
            text = getString(R.string.blocked_home_button)
            setTextColor(onAccentColor)
            isAllCaps = false
            background = homeBtnBg
            setPadding(24.dpPx(), 14.dpPx(), 24.dpPx(), 14.dpPx())
            setOnClickListener {
                requestGoHome()
            }
        }

        container.addView(
            titleView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 24.dpPx()
            }
        )
        container.addView(
            homeButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52.dpPx()
            )
        )

        root.addView(
            container,
            FrameLayout.LayoutParams(
                360.dpPx().coerceAtMost(resources.displayMetrics.widthPixels - 32.dpPx()),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            wm.addView(root, params)
            overlayShieldView = root
        }
    }

    private fun dismissOverlayShield() {
        val view = overlayShieldView ?: return
        overlayShieldView = null
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching { wm.removeViewImmediate(view) }
    }

    private fun isColorLight(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return luminance > 0.58
    }

    private fun scheduleLimitCheck(targetPkg: String, delayMs: Long) {
        cancelScheduledLimitCheck()
        val runnable = Runnable {
            if (currentForegroundPkg == targetPkg) {
                evaluatePackage(pkg = targetPkg, cls = currentForegroundClass, forceRefresh = true)
            }
        }
        scheduledLimitRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledLimitCheck() {
        scheduledLimitRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledLimitRunnable = null
    }

    private fun cancelVacationEndTimer() {
        scheduledVacationEndRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledVacationEndRunnable = null
    }

    private fun cancelOverlayFallbackCheck() {
        overlayFallbackCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        overlayFallbackCheckRunnable = null
    }

    private fun isTransientSystemOrImePackage(pkg: String): Boolean {
        if (pkg == packageName) return false
        if (pkg == UsageTracker.SYSTEM_UI_PACKAGE) return true
        return runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.any { it.packageName == pkg } == true
        }.getOrDefault(false)
    }

    private fun resolveExemptPackages(): Set<String> {
        val set = HashSet<String>()
        set.add(packageName)
        set.addAll(DisciplinePhoneAppResolver.resolveAllowedCallPackages(this))
        runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.let { set.add(it) }
            }
        }
        return set
    }

    /**
     * Resolves additional packages allowed during Discipline Mode daily screen-time blocking:
     * the auto-detected Phone (Call) app, Android/OEM Settings apps, and all Home launchers
     * so the user can always access Settings, return Home, and place calls.
     */
    private fun resolveDisciplineExemptPackages(): Set<String> {
        val set = HashSet<String>()
        set.add("com.android.settings")
        set.addAll(DisciplinePhoneAppResolver.resolveAllowedCallPackages(this))
        runCatching {
            val settingsIntent = Intent(Settings.ACTION_SETTINGS)
            packageManager.resolveActivity(settingsIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
                ?.takeIf { it.isNotBlank() && it != "android" }
                ?.let { set.add(it) }
            packageManager.queryIntentActivities(settingsIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .forEach { info ->
                    info.activityInfo?.packageName
                        ?.takeIf { it.isNotBlank() && it != "android" }
                        ?.let { set.add(it) }
                }
        }
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
                ?.takeIf { it.isNotBlank() && it != "android" }
                ?.let { set.add(it) }
            packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .forEach { info ->
                    info.activityInfo?.packageName
                        ?.takeIf { it.isNotBlank() && it != "android" }
                        ?.let { set.add(it) }
                }
        }
        return set
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)
    }

    private fun isYouTubeFocusActive(settings: FocusedContentSettings): Boolean {
        return settings.youtubeEnabled &&
            (settings.youtubeBlockShorts || settings.youtubeApprovedChannelsOnly)
    }

    private fun resetYouTubeSessionState() {
        cancelScheduledYouTubeRecheck()
        cancelScheduledYouTubePipFollowUp()
        youtubeSessionState = YouTubeSessionState()
        consecutiveYouTubePipAttempts = 0
    }

    private fun scheduleYouTubeMetadataRecheck(delayMs: Long = YOUTUBE_METADATA_RECHECK_MS) {
        cancelScheduledYouTubeRecheck()
        val runnable = Runnable {
            scheduledYoutubeRecheckRunnable = null
            if (currentForegroundPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
                evaluateFocusedContentForActiveWindow(
                    FocusedContentEnvironment.YOUTUBE_PACKAGE,
                    throttled = false
                )
            }
        }
        scheduledYoutubeRecheckRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledYouTubeRecheck() {
        scheduledYoutubeRecheckRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledYoutubeRecheckRunnable = null
    }

    private fun enqueueFocusedTimerPersist(op: suspend () -> Unit) {
        pendingFocusedTimerOps.incrementAndGet()
        if (focusedTimerPersistChannel.trySend(op).isFailure) {
            pendingFocusedTimerOps.decrementAndGet()
        }
    }

    private fun mergePendingFocusedTimerState(incoming: IslePrefsState): IslePrefsState {
        if (pendingFocusedTimerOps.get() <= 0) return incoming
        val current = latestPrefs.focusedContentSettings
        val inc = incoming.focusedContentSettings
        val keepYt = current.youtubeEnabled == inc.youtubeEnabled &&
            current.youtubeTimerMinutes == inc.youtubeTimerMinutes &&
            current.youtubeTimerDateIso == inc.youtubeTimerDateIso
        val keepSocial = current.socialEnabled == inc.socialEnabled &&
            current.socialTimerMinutes == inc.socialTimerMinutes &&
            current.socialTimerDateIso == inc.socialTimerDateIso
        val keepBrowser = current.browserEnabled == inc.browserEnabled &&
            current.browserTimerMinutes == inc.browserTimerMinutes &&
            current.browserTimerDateIso == inc.browserTimerDateIso
        val merged = inc.copy(
            youtubeEndAtMs = if (keepYt) current.youtubeEndAtMs else inc.youtubeEndAtMs,
            youtubeRemainingMs = if (keepYt) current.youtubeRemainingMs else inc.youtubeRemainingMs,
            youtubeTimerExhausted = if (keepYt) current.youtubeTimerExhausted else inc.youtubeTimerExhausted,
            youtubeTimerDateIso = if (keepYt) current.youtubeTimerDateIso else inc.youtubeTimerDateIso,
            socialEndAtMs = if (keepSocial) current.socialEndAtMs else inc.socialEndAtMs,
            socialRemainingMs = if (keepSocial) current.socialRemainingMs else inc.socialRemainingMs,
            socialTimerExhausted = if (keepSocial) current.socialTimerExhausted else inc.socialTimerExhausted,
            socialTimerDateIso = if (keepSocial) current.socialTimerDateIso else inc.socialTimerDateIso,
            browserEndAtMs = if (keepBrowser) current.browserEndAtMs else inc.browserEndAtMs,
            browserRemainingMs = if (keepBrowser) current.browserRemainingMs else inc.browserRemainingMs,
            browserTimerExhausted = if (keepBrowser) current.browserTimerExhausted else inc.browserTimerExhausted,
            browserTimerDateIso = if (keepBrowser) current.browserTimerDateIso else inc.browserTimerDateIso
        )
        return incoming.withFocusedSettings(merged)
    }

    private fun focusedCategoryForPackage(pkg: String): FocusedContentCategory? = when {
        pkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true) -> FocusedContentCategory.YOUTUBE
        SocialPlatform.fromPackage(pkg) != null -> FocusedContentCategory.SOCIAL
        SupportedBrowsers.isSupportedBrowser(pkg) -> FocusedContentCategory.BROWSER
        else -> null
    }

    private fun pauseNonMatchingCategoriesOnSwitch(
        newForegroundPkg: String,
        nowWall: Long,
        nowElapsed: Long
    ) {
        val newCategory = focusedCategoryForPackage(newForegroundPkg)
        val effectiveFocused = latestPrefs.focusedContentSettings.effectiveAt(nowWall)
        if (newCategory != FocusedContentCategory.SOCIAL) {
            pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.SOCIAL, nowWall, nowElapsed)
        }
        if (newCategory != FocusedContentCategory.BROWSER) {
            pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.BROWSER, nowWall, nowElapsed)
        }
        if (newCategory != FocusedContentCategory.YOUTUBE) {
            if (isYouTubeFocusActive(effectiveFocused)) {
                // User switched away from YouTube: inspect whether YouTube entered Picture-in-Picture;
                // if not (or if PiP is approved), pause YouTube's timer immediately.
                inspectYouTubePipWindows(throttled = false)
            } else {
                pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
            }
        }
    }

    private fun syncFocusedContentTimerExpiry(
        prefs: IslePrefsState,
        nowWall: Long,
        nowElapsed: Long = clock.elapsedRealtimeMillis()
    ) {
        cancelScheduledFocusedTimerExpiry()
        val check = focusedTimerController.checkAndReconcileExpiry(
            settings = prefs.focusedContentSettings,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        )
        if (check.updatedSettings !== prefs.focusedContentSettings) {
            latestPrefs = prefs.withFocusedSettings(check.updatedSettings)
        }
        val needsDateStamp = check.updatedSettings.let { s ->
            (s.youtubeTimerDateIso.isEmpty() && (s.youtubeEnabled || s.youtubeTimerMinutes > 0 || s.youtubeEndAtMs > 0L || s.youtubeRemainingMs > 0L || s.youtubeTimerExhausted)) ||
                (s.socialTimerDateIso.isEmpty() && (s.socialEnabled || s.socialTimerMinutes > 0 || s.socialEndAtMs > 0L || s.socialRemainingMs > 0L || s.socialTimerExhausted)) ||
                (s.browserTimerDateIso.isEmpty() && (s.browserEnabled || s.browserTimerMinutes > 0 || s.browserEndAtMs > 0L || s.browserRemainingMs > 0L || s.browserTimerExhausted))
        }
        if (check.resetCategories.isNotEmpty() || needsDateStamp) {
            if (check.resetCategories.isNotEmpty()) {
                clearFocusedEnforcementCooldowns()
            }
            enqueueFocusedTimerPersist {
                repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
            }
            if (check.resetCategories.isNotEmpty()) {
                reevaluateFocusedContentIfRelevant(clearCooldowns = true)
            }
        }
        if (check.expiredCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.expireElapsedFocusedTimers(nowWallMs = nowWall, notifyService = false)
            }
            reevaluateFocusedContentIfRelevant(clearCooldowns = true)
        }
        if (check.reanchoredCategories.isNotEmpty()) {
            val reanchored = check.reanchoredCategories
            enqueueFocusedTimerPersist {
                repository.reanchorRunningFocusedTimers(
                    remainingByCategory = reanchored,
                    nowWallMs = nowWall,
                    notifyService = false
                )
            }
        }
        scheduleNextFocusedExpiry(check.nextExpiryDelayMs)
        scheduleNextFocusedMidnightReset(nowWall, latestPrefs.focusedContentSettings)
    }

    private fun reconcileFocusedTimerClockShift(nowWall: Long, nowElapsed: Long) {
        val check = focusedTimerController.checkAndReconcileExpiry(
            settings = latestPrefs.focusedContentSettings,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        )
        if (check.updatedSettings !== latestPrefs.focusedContentSettings) {
            latestPrefs = latestPrefs.withFocusedSettings(check.updatedSettings)
        }
        if (check.resetCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
            }
            reevaluateFocusedContentIfRelevant(clearCooldowns = true)
        }
        if (check.reanchoredCategories.isNotEmpty()) {
            val reanchored = check.reanchoredCategories
            enqueueFocusedTimerPersist {
                repository.reanchorRunningFocusedTimers(
                    remainingByCategory = reanchored,
                    nowWallMs = nowWall,
                    notifyService = false
                )
            }
        }
        if (check.expiredCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.expireElapsedFocusedTimers(nowWallMs = nowWall, notifyService = false)
            }
            reevaluateFocusedContentIfRelevant(clearCooldowns = true)
        }
        scheduleNextFocusedExpiry(check.nextExpiryDelayMs)
        scheduleNextFocusedMidnightReset(nowWall, latestPrefs.focusedContentSettings)
    }

    private fun scheduleNextFocusedExpiry(delayMs: Long?) {
        cancelScheduledFocusedTimerExpiry()
        if (delayMs == null) return
        val safeDelayMs = (delayMs + FOCUSED_TIMER_EXPIRY_BUFFER_MS).coerceAtLeast(FOCUSED_TIMER_EXPIRY_BUFFER_MS)
        val runnable = Runnable {
            scheduledFocusedTimerExpiryRunnable = null
            val expiredWall = clock.wallTimeMillis()
            val expiredElapsed = clock.elapsedRealtimeMillis()
            reconcileFocusedTimerClockShift(nowWall = expiredWall, nowElapsed = expiredElapsed)
        }
        scheduledFocusedTimerExpiryRunnable = runnable
        mainHandler.postDelayed(runnable, safeDelayMs)
    }

    private fun scheduleNextFocusedMidnightReset(
        nowWall: Long,
        settings: FocusedContentSettings
    ) {
        cancelScheduledFocusedMidnightReset()
        if (!settings.hasAnyMidnightResettableState) return
        val nextMidnight = FocusedContentSettings.nextLocalMidnightMillis(nowWallMs = nowWall)
        val safeDelayMs = (nextMidnight - nowWall + FOCUSED_TIMER_EXPIRY_BUFFER_MS).coerceAtLeast(1_000L)
        val runnable = Runnable {
            scheduledFocusedMidnightResetRunnable = null
            reconcileFocusedTimerClockShift(
                nowWall = clock.wallTimeMillis(),
                nowElapsed = clock.elapsedRealtimeMillis()
            )
        }
        scheduledFocusedMidnightResetRunnable = runnable
        mainHandler.postDelayed(runnable, safeDelayMs)
    }

    private fun cancelScheduledFocusedMidnightReset() {
        scheduledFocusedMidnightResetRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledFocusedMidnightResetRunnable = null
    }

    private fun pauseCategoryAllowanceTimerIfRunning(
        category: FocusedContentCategory,
        nowWall: Long,
        nowElapsed: Long = clock.elapsedRealtimeMillis()
    ) {
        val cur = latestPrefs
        val pauseResult = focusedTimerController.pauseCategoryIfRunning(
            settings = cur.focusedContentSettings,
            category = category,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        )
        if (pauseResult.changed) {
            val updatedPrefs = cur.withFocusedSettings(pauseResult.updatedSettings)
            latestPrefs = updatedPrefs
            syncFocusedContentTimerExpiry(updatedPrefs, nowWall, nowElapsed)
            val resetCats = pauseResult.resetCategories
            val remainingOverride = pauseResult.pausedCategories[category]
            enqueueFocusedTimerPersist {
                if (resetCats.isNotEmpty()) {
                    repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
                }
                repository.pauseFocusedCategoryTimerIfRunning(
                    category = category,
                    nowWallMs = nowWall,
                    remainingOverrideMs = remainingOverride,
                    notifyService = false
                )
            }
        } else if (cur.focusedContentSettings.hasAnyExpiredTimerAt(nowWall) ||
            cur.focusedContentSettings.hasAnyMidnightResetDueAt(nowWall)
        ) {
            syncFocusedContentTimerExpiry(cur, nowWall, nowElapsed)
        }
    }

    private fun pauseAllRunningAllowanceTimers(
        nowWall: Long,
        nowElapsed: Long = clock.elapsedRealtimeMillis(),
        exceptCategory: FocusedContentCategory? = null
    ) {
        val cur = latestPrefs
        val pauseResult = focusedTimerController.pauseAllRunning(
            settings = cur.focusedContentSettings,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed,
            exceptCategory = exceptCategory
        )
        if (pauseResult.changed) {
            val updatedPrefs = cur.withFocusedSettings(pauseResult.updatedSettings)
            latestPrefs = updatedPrefs
            syncFocusedContentTimerExpiry(updatedPrefs, nowWall, nowElapsed)
            val resetCats = pauseResult.resetCategories
            val overrides = pauseResult.pausedCategories
            enqueueFocusedTimerPersist {
                if (resetCats.isNotEmpty()) {
                    repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
                }
                repository.pauseAllRunningFocusedTimers(
                    nowWallMs = nowWall,
                    exceptCategory = exceptCategory,
                    remainingOverrides = overrides,
                    notifyService = false
                )
            }
        } else if (cur.focusedContentSettings.hasAnyExpiredTimerAt(nowWall) ||
            cur.focusedContentSettings.hasAnyMidnightResetDueAt(nowWall)
        ) {
            syncFocusedContentTimerExpiry(cur, nowWall, nowElapsed)
        }
    }

    /**
     * Evaluates a category's watch-allowance timer when restricted content is actively detected:
     * - [FocusedCategoryTimerPhase.ARMED] or [FocusedCategoryTimerPhase.PAUSED]: auto-activates
     *   (or resumes from saved remaining monotonic time) NOW, pauses any other running category timer,
     *   schedules automatic enforcement upon expiry, persists to DataStore, and returns `true`
     *   (allow watching).
     * - [FocusedCategoryTimerPhase.RUNNING]: user is still inside their allowed monotonic watch window;
     *   returns `true` (allow watching).
     * - [FocusedCategoryTimerPhase.OFF] or [FocusedCategoryTimerPhase.EXHAUSTED]: returns `false`
     *   so Focused Content enforces immediately.
     */
    private fun allowOrStartCategoryAllowanceTimer(
        category: FocusedContentCategory,
        settings: FocusedContentSettings,
        nowWall: Long,
        nowElapsed: Long
    ): Boolean {
        val screenUnlocked = repository.usageTracker.isScreenInteractiveAndUnlocked()
        if (!screenUnlocked) {
            pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
            return false
        }
        val result = focusedTimerController.onRestrictedContentObserved(
            settings = settings,
            category = category,
            screenInteractiveAndUnlocked = true,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        )
        if (result.updatedSettings !== settings) {
            latestPrefs = latestPrefs.withFocusedSettings(result.updatedSettings)
        }
        if (result.resetCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
        }
        if (result.resetCategories.isNotEmpty() ||
            result.pausedCategories.isNotEmpty() ||
            result.startedCategory != null ||
            result.expiredCategory != null ||
            result.reanchoredCategory != null
        ) {
            val resetCats = result.resetCategories
            val pausedOverrides = result.pausedCategories
            val startedCat = result.startedCategory
            val expiredCat = result.expiredCategory
            val reanchoredCat = result.reanchoredCategory
            val reanchoredRem = reanchoredCat?.let { result.updatedSettings.storedRemainingMsFor(it) }
            enqueueFocusedTimerPersist {
                if (resetCats.isNotEmpty()) {
                    repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
                }
                if (pausedOverrides.isNotEmpty()) {
                    repository.pauseAllRunningFocusedTimers(
                        nowWallMs = nowWall,
                        exceptCategory = startedCat ?: category,
                        remainingOverrides = pausedOverrides,
                        notifyService = false
                    )
                }
                if (startedCat != null) {
                    repository.startFocusedCategoryTimerIfArmed(
                        category = startedCat,
                        nowWallMs = nowWall,
                        notifyService = false
                    )
                }
                if (reanchoredCat != null && reanchoredRem != null) {
                    repository.reanchorRunningFocusedTimers(
                        remainingByCategory = mapOf(reanchoredCat to reanchoredRem),
                        nowWallMs = nowWall,
                        notifyService = false
                    )
                }
                if (expiredCat != null) {
                    repository.expireElapsedFocusedTimers(nowWallMs = nowWall, notifyService = false)
                }
            }
        }
        if (result.allowWatching) {
            if (result.startedCategory != null ||
                result.reanchoredCategory != null ||
                result.resetCategories.isNotEmpty() ||
                scheduledFocusedTimerExpiryRunnable == null
            ) {
                scheduleNextFocusedExpiry(result.nextExpiryDelayMs)
            }
        } else if (result.expiredCategory != null ||
            result.pausedCategories.isNotEmpty() ||
            result.resetCategories.isNotEmpty()
        ) {
            scheduleNextFocusedExpiry(result.nextExpiryDelayMs)
        }
        if (result.resetCategories.isNotEmpty() || result.startedCategory != null) {
            scheduleNextFocusedMidnightReset(nowWall, latestPrefs.focusedContentSettings)
        }
        return result.allowWatching
    }

    /**
     * Inspects interactive windows to pause immediately when Notification Shade / Lockscreen / Recents /
     * split-screen or another app occludes watched content, and to auto-resume when an occlusion dismisses
     * back onto an active target window.
     */
    private fun inspectInteractiveWindowsForFocusedTimers(
        nowWall: Long,
        nowElapsed: Long,
        force: Boolean
    ) {
        if (!force && lastFocusedWindowInspectElapsedMs > 0L &&
            (nowElapsed - lastFocusedWindowInspectElapsedMs) < FOCUSED_WINDOWS_INSPECT_THROTTLE_MS
        ) {
            return
        }
        lastFocusedWindowInspectElapsedMs = nowElapsed

        if (!repository.usageTracker.isScreenInteractiveAndUnlocked()) {
            pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
            return
        }

        val windowList = runCatching { windows }.getOrNull().orEmpty()
        if (windowList.isEmpty()) return

        val runningCat = focusedTimerController.activeRunningCategory()
            ?: FocusedContentCategory.entries.firstOrNull { cat ->
                latestPrefs.focusedContentSettings.timerPhaseAt(cat, nowWall) == FocusedCategoryTimerPhase.RUNNING
            }

        val inspection = analyzeFocusedWindowOcclusion(windowList, runningCat)

        if (runningCat != null) {
            val occluded = inspection.hasLargeSystemUiOccluder ||
                (inspection.resolvedAppCount > 0 && !inspection.hasMatchingCategoryWindow) ||
                (inspection.focusedOtherAppPkg != null)
            if (occluded) {
                pauseCategoryAllowanceTimerIfRunning(runningCat, nowWall, nowElapsed)
                return
            }
        }

        // If no large SystemUI occluder is present and an active target app window is visible/focused,
        // keep currentForegroundPkg synced and auto-resume if currently paused/armed (e.g. shade closed).
        if (!inspection.hasLargeSystemUiOccluder) {
            val activePkg = inspection.focusedAppPkg
            if (activePkg != null && !isTransientSystemOrImePackage(activePkg)) {
                if (!activePkg.equals(currentForegroundPkg, ignoreCase = true)) {
                    currentForegroundPkg = activePkg
                    pauseNonMatchingCategoriesOnSwitch(activePkg, nowWall, nowElapsed)
                }
                if (activePkg in latestFocusedTargetPackages && runningCat == null) {
                    evaluateFocusedContentForActiveWindow(activePkg, throttled = true)
                }
            }
        }
    }

    private data class FocusedWindowOcclusionSummary(
        val hasLargeSystemUiOccluder: Boolean,
        val resolvedAppCount: Int,
        val hasMatchingCategoryWindow: Boolean,
        val focusedOtherAppPkg: String?,
        val focusedAppPkg: String?
    )

    private fun analyzeFocusedWindowOcclusion(
        windowList: List<AccessibilityWindowInfo>,
        targetCategory: FocusedContentCategory?
    ): FocusedWindowOcclusionSummary {
        val displayWidth = resources.displayMetrics.widthPixels
        val displayHeight = resources.displayMetrics.heightPixels
        val bounds = Rect()

        var hasLargeSystemUiOccluder = false
        var resolvedAppCount = 0
        var hasMatchingCategoryWindow = false
        var focusedOtherAppPkg: String? = null
        var focusedAppPkg: String? = null

        for (win in windowList) {
            val type = win.type
            if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue

            if (type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                val root = runCatching { win.root }.getOrNull()
                val sysPkg = root?.packageName?.toString().orEmpty()
                if (sysPkg == UsageTracker.SYSTEM_UI_PACKAGE || sysPkg.isEmpty()) {
                    bounds.setEmpty()
                    runCatching { win.getBoundsInScreen(bounds) }
                    val coversSignificantScreen = !bounds.isEmpty &&
                        displayWidth > 0 &&
                        displayHeight > 0 &&
                        bounds.width() >= (displayWidth * 0.65f) &&
                        bounds.height() >= (displayHeight * 0.35f)
                    if (coversSignificantScreen) {
                        hasLargeSystemUiOccluder = true
                    }
                }
                continue
            }

            if (type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: continue
            resolvedAppCount++

            val pkgCategory = focusedCategoryForPackage(pkg)
            if (targetCategory != null && pkgCategory == targetCategory) {
                hasMatchingCategoryWindow = true
            }

            if (win.isFocused || win.isActive) {
                if (focusedAppPkg == null) {
                    focusedAppPkg = pkg
                }
                if (targetCategory != null &&
                    pkgCategory != targetCategory &&
                    !isTransientSystemOrImePackage(pkg)
                ) {
                    // Only treat another focused app as occluding unless YouTube is actively running in PiP.
                    val allowBecauseYouTubePip = targetCategory == FocusedContentCategory.YOUTUBE &&
                        youtubeSessionState.isInPip &&
                        hasMatchingCategoryWindow
                    if (!allowBecauseYouTubePip) {
                        focusedOtherAppPkg = pkg
                    }
                }
            }
        }

        return FocusedWindowOcclusionSummary(
            hasLargeSystemUiOccluder = hasLargeSystemUiOccluder,
            resolvedAppCount = resolvedAppCount,
            hasMatchingCategoryWindow = hasMatchingCategoryWindow,
            focusedOtherAppPkg = focusedOtherAppPkg,
            focusedAppPkg = focusedAppPkg
        )
    }

    private fun isCategoryWindowOccluded(category: FocusedContentCategory): Boolean {
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        if (windowList.isEmpty()) return false
        val summary = analyzeFocusedWindowOcclusion(windowList, category)
        return summary.hasLargeSystemUiOccluder ||
            (summary.resolvedAppCount > 0 && !summary.hasMatchingCategoryWindow) ||
            summary.focusedOtherAppPkg != null
    }

    /**
     * Dispatches an idempotent `KEYCODE_MEDIA_PAUSE` key event silently via [AudioManager] so
     * active playback (YouTube Shorts/videos/miniplayer/PiP or short-form Reels/Spotlight)
     * pauses immediately with ZERO visible UI, toast, volume HUD, or overlay.
     */
    private fun quietActiveMediaSilently() {
        runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val eventTime = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0)
            )
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0)
            )
        }
    }

    private fun cancelScheduledFocusedTimerExpiry() {
        scheduledFocusedTimerExpiryRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledFocusedTimerExpiryRunnable = null
    }

    private fun scheduleTrailingFocusedReinspect(pkg: String, delayMs: Long) {
        if (pendingFocusedReinspectRunnable != null &&
            pendingFocusedReinspectPkg.equals(pkg, ignoreCase = true)
        ) {
            return
        }
        cancelTrailingFocusedReinspect()
        pendingFocusedReinspectPkg = pkg
        val runnable = Runnable {
            val targetPkg = pendingFocusedReinspectPkg
            pendingFocusedReinspectRunnable = null
            pendingFocusedReinspectPkg = null
            if (targetPkg != null && (currentForegroundPkg.equals(targetPkg, ignoreCase = true) ||
                    resolveActiveTargetPackage().equals(targetPkg, ignoreCase = true))
            ) {
                evaluateFocusedContentForActiveWindow(targetPkg, throttled = false)
            }
        }
        pendingFocusedReinspectRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(30L))
    }

    private fun cancelTrailingFocusedReinspect() {
        pendingFocusedReinspectRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingFocusedReinspectRunnable = null
        pendingFocusedReinspectPkg = null
    }

    private fun scheduleFocusedSilentFollowUp(pkg: String, delayMs: Long = FOCUSED_SILENT_FOLLOWUP_MS) {
        cancelScheduledFocusedSilentFollowUp()
        val runnable = Runnable {
            scheduledFocusedSilentFollowUpRunnable = null
            if (currentForegroundPkg.equals(pkg, ignoreCase = true) ||
                resolveActiveTargetPackage().equals(pkg, ignoreCase = true)
            ) {
                evaluateFocusedContentForActiveWindow(pkg, throttled = false)
            }
        }
        scheduledFocusedSilentFollowUpRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledFocusedSilentFollowUp() {
        scheduledFocusedSilentFollowUpRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledFocusedSilentFollowUpRunnable = null
    }

    private fun scheduleYouTubePipFollowUp(delayMs: Long = YOUTUBE_PIP_FOLLOWUP_MS) {
        cancelScheduledYouTubePipFollowUp()
        val runnable = Runnable {
            scheduledYoutubePipFollowUpRunnable = null
            val effectiveFocused = latestPrefs.focusedContentSettings.effectiveAt(clock.wallTimeMillis())
            if (isYouTubeFocusActive(effectiveFocused)) {
                inspectYouTubePipWindows(throttled = false)
            }
        }
        scheduledYoutubePipFollowUpRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelScheduledYouTubePipFollowUp() {
        scheduledYoutubePipFollowUpRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledYoutubePipFollowUpRunnable = null
    }

    /**
     * Dynamically narrows Accessibility event delivery:
     * - When no Focused Content rules are enabled and no Focus Session is active, subscribes ONLY
     *   to `TYPE_WINDOW_STATE_CHANGED` for zero extra event traffic or battery overhead.
     * - When at least one Focused Content category is enabled, adds `TYPE_WINDOW_CONTENT_CHANGED`
     *   and `TYPE_WINDOWS_CHANGED` + `FLAG_RETRIEVE_INTERACTIVE_WINDOWS` so screen occlusion
     *   (Notification Shade/Recents/Lockscreen) and YouTube Picture-in-Picture windows pause
     *   timers accurately.
     */
    private fun syncAccessibilityEventMask(
        enableContentEvents: Boolean,
        enableInteractiveWindows: Boolean
    ) {
        mainHandler.post {
            runCatching {
                val info = serviceInfo ?: return@post
                var eventMask = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                if (enableContentEvents) {
                    eventMask = eventMask or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                }
                if (enableInteractiveWindows) {
                    eventMask = eventMask or AccessibilityEvent.TYPE_WINDOWS_CHANGED
                }
                info.eventTypes = eventMask

                var flags = AccessibilityServiceInfo.DEFAULT or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                if (enableInteractiveWindows) {
                    flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                }
                info.flags = flags
                info.notificationTimeout = if (enableContentEvents) 150L else 100L
                serviceInfo = info
            }
        }
    }

    private fun runOnMainOrNow(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun clearFocusedEnforcementCooldowns() {
        lastYouTubeActionElapsedMs = 0L
        lastFocusedBackActionElapsedMs = 0L
        lastYouTubePipActionElapsedMs = 0L
        consecutiveBackAttemptsForReason = 0
        consecutiveYouTubePipAttempts = 0
    }

    private fun resetFocusedContextState() {
        pendingYouTubeReturnHomeUntilElapsedMs = 0L
        lastInstagramSafeContext = InstagramSurfaceContext.UNKNOWN
        pendingInstagramReturnMessagesUntilElapsedMs = 0L
        lastSnapchatSafeContext = SnapchatSurfaceContext.UNKNOWN
        pendingSnapchatReturnMessagesUntilElapsedMs = 0L
        pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
        lastBlockedBrowserHost = ""
        consecutiveBlockedBrowserAttempts = 0
    }

    private fun onForegroundPackageSwitchedForFocusedContext(newPkg: String) {
        if (!newPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            pendingYouTubeReturnHomeUntilElapsedMs = 0L
        }
        if (!newPkg.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true)) {
            lastInstagramSafeContext = InstagramSurfaceContext.UNKNOWN
            pendingInstagramReturnMessagesUntilElapsedMs = 0L
        }
        if (!newPkg.equals(SocialPlatform.SNAPCHAT.primaryPackage, ignoreCase = true)) {
            lastSnapchatSafeContext = SnapchatSurfaceContext.UNKNOWN
            pendingSnapchatReturnMessagesUntilElapsedMs = 0L
        }
        if (!SupportedBrowsers.isSupportedBrowser(newPkg)) {
            pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
            lastBlockedBrowserHost = ""
            consecutiveBlockedBrowserAttempts = 0
        }
    }

    private fun resolveActiveTargetPackage(): String? {
        val targets = latestFocusedTargetPackages
        if (targets.isEmpty()) return null
        val fg = currentForegroundPkg
        if (fg != null && fg in targets) return fg

        val activeRootPkg = runCatching {
            rootInActiveWindow?.packageName?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        if (activeRootPkg != null && activeRootPkg in targets) {
            currentForegroundPkg = activeRootPkg
            return activeRootPkg
        }

        val windowList = runCatching { windows }.getOrNull().orEmpty()
        var focusedCandidate: String? = null
        var visibleCandidate: String? = null
        for (win in windowList) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            val winPkg = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: continue
            if (winPkg in targets) {
                if (win.isFocused || win.isActive) {
                    focusedCandidate = winPkg
                    break
                }
                if (visibleCandidate == null) {
                    visibleCandidate = winPkg
                }
            }
        }
        val resolved = focusedCandidate ?: visibleCandidate
        if (resolved != null && currentForegroundPkg == null) {
            currentForegroundPkg = resolved
        }
        return resolved
    }

    private fun findActiveWindowRootForPackage(pkg: String): AccessibilityNodeInfo? {
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        val activeRootPkg = activeRoot?.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (activeRoot != null && (activeRootPkg == null || activeRootPkg.equals(pkg, ignoreCase = true))) {
            return activeRoot
        }

        val windowList = runCatching { windows }.getOrNull().orEmpty()
        var fallbackRoot: AccessibilityNodeInfo? = null
        for (win in windowList) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            val winPkg = root.packageName?.toString()
            if (winPkg != null && winPkg.equals(pkg, ignoreCase = true)) {
                if (win.isFocused || win.isActive) return root
                if (fallbackRoot == null) fallbackRoot = root
            }
        }
        // Only fall back to an unfocused/inactive window if another non-transient app doesn't own focus.
        if (activeRootPkg != null &&
            !activeRootPkg.equals(pkg, ignoreCase = true) &&
            !isTransientSystemOrImePackage(activeRootPkg)
        ) {
            return null
        }
        return fallbackRoot
    }

    private fun reevaluateFocusedContentIfRelevant(clearCooldowns: Boolean = false) {
        val effectiveFocused = latestPrefs.focusedContentSettings.effectiveAt(clock.wallTimeMillis())
        runOnMainOrNow {
            if (clearCooldowns) {
                clearFocusedEnforcementCooldowns()
            }
            val pkg = resolveActiveTargetPackage()
            if (pkg != null && pkg in latestFocusedTargetPackages) {
                evaluateFocusedContentForActiveWindow(pkg, throttled = false)
            }
            if (isYouTubeFocusActive(effectiveFocused) &&
                !pkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)
            ) {
                inspectYouTubePipWindows(throttled = false)
            }
        }
    }

    private fun evaluateFocusedContentForActiveWindow(pkg: String, throttled: Boolean) {
        val prefs = latestPrefs
        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        // Never count time or trigger clicks while screen is off or locked.
        if (!repository.usageTracker.isScreenInteractiveAndUnlocked()) {
            pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
            return
        }
        // Focus Session phone lock takes top priority if active.
        if (prefs.focusSessionState.isActiveAt(nowWall)) {
            pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
            return
        }
        // Already completely blocked by App Blocker.
        if (pkg in latestBlockedApps) {
            focusedCategoryForPackage(pkg)?.let { pauseCategoryAllowanceTimerIfRunning(it, nowWall, nowElapsed) }
            return
        }

        val check = focusedTimerController.checkAndReconcileExpiry(
            settings = prefs.focusedContentSettings,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        )
        if (check.updatedSettings !== prefs.focusedContentSettings) {
            latestPrefs = prefs.withFocusedSettings(check.updatedSettings)
        }
        if (check.resetCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
            }
        }
        if (check.expiredCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.expireElapsedFocusedTimers(nowWallMs = nowWall, notifyService = false)
            }
        }
        val settings = latestPrefs.focusedContentSettings.effectiveAt(nowWall)
        if (!settings.hasAnyEffectiveRuleConfigured) return
        if (pkg !in FocusedContentRuleEngine.activeTargetPackages(settings)) return

        val sinceLast = nowElapsed - lastFocusedContentInspectElapsedMs
        if (throttled && lastFocusedContentInspectElapsedMs > 0L && sinceLast < FOCUSED_CONTENT_THROTTLE_MS) {
            // Leading + trailing-edge coalescing: guarantee a final re-inspection after rapid scrolling/tab switching.
            scheduleTrailingFocusedReinspect(
                pkg = pkg,
                delayMs = (FOCUSED_CONTENT_THROTTLE_MS - sinceLast + 20L).coerceAtLeast(30L)
            )
            return
        }
        cancelTrailingFocusedReinspect()
        lastFocusedContentInspectElapsedMs = nowElapsed

        val root = findActiveWindowRootForPackage(pkg) ?: return

        if (pkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            evaluateYouTubeForegroundWindow(root, settings, nowWall, nowElapsed)
            return
        }

        val snapshot = FocusedContentNodeExtractor.extract(
            packageName = pkg,
            rootNode = root,
            inspectYouTubeChannels = false
        ) ?: return

        val decision = FocusedContentRuleEngine.evaluate(
            snapshot = snapshot,
            settings = settings,
            approvedChannels = latestFocusedChannels,
            websites = latestFocusedWebsites
        )

        if (decision.action == RestrictionEnforcementAction.NONE) {
            focusedCategoryForPackage(pkg)?.let { pauseCategoryAllowanceTimerIfRunning(it, nowWall, nowElapsed) }
            handleSafeNonRestrictedWindow(pkg, root, snapshot, nowElapsed)
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            cancelScheduledFocusedSilentFollowUp()
            return
        }

        val category = if (decision.reasonKey == FocusedContentRuleEngine.REASON_BROWSER_WEBSITE) {
            FocusedContentCategory.BROWSER
        } else {
            FocusedContentCategory.SOCIAL
        }
        if (pkg.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true) &&
            snapshot.isInstagramHomeFeedReelVisible
        ) {
            // Watching an inline Reel on Home keeps HOME as the active origin context if opened.
            lastInstagramSafeContext = InstagramSurfaceContext.HOME
        }
        if (isCategoryWindowOccluded(category)) {
            pauseCategoryAllowanceTimerIfRunning(category, nowWall, nowElapsed)
            return
        }
        if (allowOrStartCategoryAllowanceTimer(category, settings, nowWall, nowElapsed)) {
            // Even while timer is running, record safe/active context flags cleanly without enforcing.
            if (pkg.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true)) {
                pendingInstagramReturnMessagesUntilElapsedMs = 0L
            } else if (pkg.equals(SocialPlatform.SNAPCHAT.primaryPackage, ignoreCase = true)) {
                pendingSnapchatReturnMessagesUntilElapsedMs = 0L
            } else if (SupportedBrowsers.isSupportedBrowser(pkg)) {
                pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
                consecutiveBlockedBrowserAttempts = 0
            }
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            cancelScheduledFocusedSilentFollowUp()
            return
        }

        enforceFocusedContentDecision(pkg, root, snapshot, decision, nowElapsed)
    }

    private fun handleSafeNonRestrictedWindow(
        pkg: String,
        root: AccessibilityNodeInfo,
        snapshot: WindowInspectionSnapshot,
        nowElapsed: Long
    ) {
        when {
            pkg.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true) -> {
                val igSurface = FocusedContentRuleEngine.classifyInstagramSurface(snapshot)
                if (igSurface != InstagramSurfaceContext.REELS &&
                    igSurface != InstagramSurfaceContext.UNKNOWN
                ) {
                    lastInstagramSafeContext = igSurface
                }
                if (pendingInstagramReturnMessagesUntilElapsedMs > nowElapsed) {
                    // Complete Home->Messages hop ONLY if dismissing the Reel landed on Home (not Explore/Profile/Chat/Direct).
                    when {
                        igSurface == InstagramSurfaceContext.HOME -> {
                            if (FocusedContentNodeExtractor.trySwitchInstagramToMessagesTab(root)) {
                                pendingInstagramReturnMessagesUntilElapsedMs = 0L
                            } else {
                                FocusedContentNodeExtractor.tryClickInstagramHomeTabForMessagesHop(root)
                                scheduleFocusedSilentFollowUp(pkg)
                            }
                        }
                        igSurface != InstagramSurfaceContext.UNKNOWN -> {
                            pendingInstagramReturnMessagesUntilElapsedMs = 0L
                        }
                    }
                } else {
                    pendingInstagramReturnMessagesUntilElapsedMs = 0L
                }
            }
            pkg.equals(SocialPlatform.SNAPCHAT.primaryPackage, ignoreCase = true) -> {
                val scSurface = FocusedContentRuleEngine.classifySnapchatSurface(snapshot)
                if (scSurface != SnapchatSurfaceContext.SPOTLIGHT &&
                    scSurface != SnapchatSurfaceContext.UNKNOWN
                ) {
                    lastSnapchatSafeContext = scSurface
                }
                if (pendingSnapchatReturnMessagesUntilElapsedMs > nowElapsed) {
                    when {
                        scSurface == SnapchatSurfaceContext.CHAT_THREAD ||
                            scSurface == SnapchatSurfaceContext.MESSAGES_LIST -> {
                            pendingSnapchatReturnMessagesUntilElapsedMs = 0L
                        }
                        scSurface != SnapchatSurfaceContext.UNKNOWN -> {
                            if (FocusedContentNodeExtractor.trySwitchToSafeInAppScreen(pkg, root)) {
                                pendingSnapchatReturnMessagesUntilElapsedMs = 0L
                            } else {
                                scheduleFocusedSilentFollowUp(pkg)
                            }
                        }
                    }
                } else {
                    pendingSnapchatReturnMessagesUntilElapsedMs = 0L
                }
            }
            SupportedBrowsers.isSupportedBrowser(pkg) -> {
                if (pendingBrowserNewTabInSwitcherUntilElapsedMs > nowElapsed &&
                    snapshot.browserUrlBarText == null
                ) {
                    if (FocusedContentNodeExtractor.tryClickBrowserNewTabInSwitcher(root)) {
                        pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
                        lastBlockedBrowserHost = ""
                        consecutiveBlockedBrowserAttempts = 0
                    }
                } else if (snapshot.browserUrlBarText != null && !snapshot.isBrowserUrlBarFocused) {
                    pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
                    lastBlockedBrowserHost = ""
                    consecutiveBlockedBrowserAttempts = 0
                } else if (nowElapsed > pendingBrowserNewTabInSwitcherUntilElapsedMs) {
                    pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
                }
            }
        }
    }

    private fun evaluateYouTubeForegroundWindow(
        root: AccessibilityNodeInfo,
        settings: FocusedContentSettings,
        nowWall: Long,
        nowElapsed: Long
    ) {
        val snapshot = FocusedContentNodeExtractor.extract(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            rootNode = root,
            inspectYouTubeChannels = settings.youtubeEnabled && settings.youtubeApprovedChannelsOnly
        ) ?: return

        val outcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = snapshot,
            settings = settings,
            approvedChannels = latestFocusedChannels,
            previousState = youtubeSessionState,
            nowElapsedMs = nowElapsed
        )
        youtubeSessionState = outcome.updatedState

        if (outcome.pipTransition == YouTubePipTransition.LEFT_PIP) {
            consecutiveYouTubePipAttempts = 0
            cancelScheduledYouTubePipFollowUp()
        }

        if (outcome.needsMetadataRecheck) {
            scheduleYouTubeMetadataRecheck()
        } else {
            cancelScheduledYouTubeRecheck()
        }

        if (outcome.decision.action == RestrictionEnforcementAction.NONE) {
            if (!outcome.needsMetadataRecheck) {
                pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
            }
            if (snapshot.youtubeSurfaceState == YouTubeSurfaceState.BROWSE &&
                pendingYouTubeReturnHomeUntilElapsedMs > nowElapsed
            ) {
                if (FocusedContentNodeExtractor.isYouTubeHomeTabSelected(root) ||
                    FocusedContentNodeExtractor.trySwitchYouTubeToHomeTab(root)
                ) {
                    pendingYouTubeReturnHomeUntilElapsedMs = 0L
                } else {
                    scheduleFocusedSilentFollowUp(
                        FocusedContentEnvironment.YOUTUBE_PACKAGE,
                        YOUTUBE_MINIPLAYER_FOLLOWUP_MS
                    )
                }
            } else if (snapshot.youtubeSurfaceState == YouTubeSurfaceState.BROWSE &&
                nowElapsed >= pendingYouTubeReturnHomeUntilElapsedMs
            ) {
                pendingYouTubeReturnHomeUntilElapsedMs = 0L
            }
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            return
        }

        if (isCategoryWindowOccluded(FocusedContentCategory.YOUTUBE)) {
            pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
            return
        }

        if (allowOrStartCategoryAllowanceTimer(FocusedContentCategory.YOUTUBE, settings, nowWall, nowElapsed)) {
            pendingYouTubeReturnHomeUntilElapsedMs = 0L
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            return
        }

        enforceYouTubeContentRestriction(root, snapshot, outcome.decision, nowElapsed)
    }

    /**
     * Inspects interactive windows strictly for YouTube Picture-in-Picture (`com.google.android.youtube`).
     * Never inspects or interacts with PiP windows from any unrelated application.
     */
    private fun inspectYouTubePipWindows(throttled: Boolean) {
        val prefs = latestPrefs
        val nowWall = clock.wallTimeMillis()
        val nowElapsed = clock.elapsedRealtimeMillis()
        if (!repository.usageTracker.isScreenInteractiveAndUnlocked()) {
            pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
            return
        }
        if (prefs.focusSessionState.isActiveAt(nowWall)) {
            pauseAllRunningAllowanceTimers(nowWall, nowElapsed)
            return
        }
        if (FocusedContentEnvironment.YOUTUBE_PACKAGE in latestBlockedApps) {
            pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
            return
        }

        val check = focusedTimerController.checkAndReconcileExpiry(
            settings = prefs.focusedContentSettings,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed
        )
        if (check.updatedSettings !== prefs.focusedContentSettings) {
            latestPrefs = prefs.withFocusedSettings(check.updatedSettings)
        }
        if (check.resetCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.resetFocusedTimersForNewDayIfDue(nowWallMs = nowWall, notifyService = false)
            }
        }
        if (check.expiredCategories.isNotEmpty()) {
            clearFocusedEnforcementCooldowns()
            enqueueFocusedTimerPersist {
                repository.expireElapsedFocusedTimers(nowWallMs = nowWall, notifyService = false)
            }
        }
        val settings = latestPrefs.focusedContentSettings.effectiveAt(nowWall)
        if (!isYouTubeFocusActive(settings)) {
            pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
            resetYouTubeSessionState()
            return
        }

        if (throttled && lastYouTubePipInspectElapsedMs > 0L &&
            (nowElapsed - lastYouTubePipInspectElapsedMs) < YOUTUBE_PIP_INSPECT_THROTTLE_MS
        ) {
            return
        }
        lastYouTubePipInspectElapsedMs = nowElapsed

        val pipRoot = findYouTubePipWindowRoot()
        if (pipRoot == null) {
            val wasInPip = youtubeSessionState.isInPip
            if (wasInPip) {
                consecutiveYouTubePipAttempts = 0
                cancelScheduledYouTubePipFollowUp()
                if (currentForegroundPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
                    // User expanded YouTube out of PiP back to foreground: re-verify fresh foreground state.
                    youtubeSessionState = youtubeSessionState.copy(isInPip = false)
                    evaluateFocusedContentForActiveWindow(
                        FocusedContentEnvironment.YOUTUBE_PACKAGE,
                        throttled = false
                    )
                } else {
                    // YouTube PiP was closed/dismissed while another app is active: pause timer & clear stale state.
                    pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
                    youtubeSessionState = YouTubeSessionState()
                }
            } else if (!currentForegroundPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
                // User navigated away from YouTube without entering PiP: pause timer & clear stale playback state.
                pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
                if (youtubeSessionState.surfaceState != YouTubeSurfaceState.BROWSE) {
                    youtubeSessionState = YouTubeSessionState()
                }
            }
            return
        }

        val pipSnapshot = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            youtubeSurfaceState = YouTubeSurfaceState.PIP,
            isYouTubeInPip = true
        )
        val outcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = pipSnapshot,
            settings = settings,
            approvedChannels = latestFocusedChannels,
            previousState = youtubeSessionState,
            nowElapsedMs = nowElapsed
        )
        if (outcome.pipTransition == YouTubePipTransition.ENTERED_PIP) {
            consecutiveYouTubePipAttempts = 0
        }
        youtubeSessionState = outcome.updatedState

        if (outcome.decision.action == RestrictionEnforcementAction.RESTRICT_YOUTUBE_PIP) {
            if (allowOrStartCategoryAllowanceTimer(FocusedContentCategory.YOUTUBE, settings, nowWall, nowElapsed)) {
                return
            }
            enforceYouTubePipRestriction(pipRoot, nowElapsed)
        } else {
            pauseCategoryAllowanceTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWall, nowElapsed)
        }
    }

    private fun findYouTubePipWindowRoot(): AccessibilityNodeInfo? {
        val windowList = runCatching { windows }.getOrNull() ?: return null
        val displayWidth = resources.displayMetrics.widthPixels
        val displayHeight = resources.displayMetrics.heightPixels
        val bounds = Rect()

        for (window in windowList) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { window.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString()
            // Strict isolation: never touch any non-YouTube window or PiP window.
            if (!rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
                continue
            }

            val isSystemPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                runCatching { window.isInPictureInPictureMode }.getOrDefault(false)
            if (isSystemPip) {
                return root
            }

            // Fallback for OEM builds where a floating YouTube PiP window is reported as a small
            // non-active TYPE_APPLICATION window while another app/launcher is active.
            if (!window.isActive &&
                !currentForegroundPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)
            ) {
                bounds.setEmpty()
                runCatching { window.getBoundsInScreen(bounds) }
                val isFloatingSmallWindow = !bounds.isEmpty &&
                    displayWidth > 0 &&
                    displayHeight > 0 &&
                    bounds.width() < (displayWidth * 0.72f) &&
                    bounds.height() < (displayHeight * 0.50f)
                if (isFloatingSmallWindow) {
                    return root
                }
            }
        }
        return null
    }

    /**
     * Enforces YouTube Focus immediately when timer expires:
     * - YouTube Shorts (tab, Home shelf, Search, Channel, History, or any other entry): pauses/mutes
     *   and immediately exits Shorts back to YouTube Home.
     * - Unapproved Watch Video / Miniplayer: pauses playback AND exits/dismisses the player/miniplayer
     *   so restricted content is neither playing nor left accessible.
     * - Browse screens (Home, Search, Subscriptions, Channel pages, approved videos) remain unaffected.
     */
    private fun enforceYouTubeContentRestriction(
        root: AccessibilityNodeInfo,
        snapshot: WindowInspectionSnapshot,
        decision: FocusedContentDecision,
        nowElapsed: Long
    ) {
        if (lastYouTubeActionElapsedMs > 0L &&
            (nowElapsed - lastYouTubeActionElapsedMs) < FOCUSED_BACK_COOLDOWN_MS
        ) return
        lastYouTubeActionElapsedMs = nowElapsed

        val isShortsSurface = decision.reasonKey == FocusedContentRuleEngine.REASON_YOUTUBE_SHORTS ||
            snapshot.youtubeSurfaceState == YouTubeSurfaceState.SHORTS

        when {
            decision.reasonKey == FocusedContentRuleEngine.REASON_YOUTUBE_MINIPLAYER -> {
                FocusedContentNodeExtractor.tryQuietYouTubeMiniplayer(root)
                quietActiveMediaSilently()
                FocusedContentNodeExtractor.tryCloseYouTubeMiniplayer(root)
            }
            isShortsSurface -> {
                FocusedContentNodeExtractor.tryQuietShortFormMedia(
                    FocusedContentEnvironment.YOUTUBE_PACKAGE,
                    root
                )
                quietActiveMediaSilently()

                if (FocusedContentNodeExtractor.trySwitchYouTubeToHomeTab(root)) {
                    pendingYouTubeReturnHomeUntilElapsedMs = 0L
                    consecutiveBackAttemptsForReason = 0
                    lastFocusedReasonKey = ""
                    cancelScheduledFocusedSilentFollowUp()
                    return
                }

                // Full-screen pushed Short opened from Home shelf / Search / Channel / History:
                // dismiss the Shorts viewer first, then hop to YouTube Home if needed.
                pendingYouTubeReturnHomeUntilElapsedMs = nowElapsed + FOCUSED_RETURN_PENDING_WINDOW_MS
                if (lastFocusedReasonKey == decision.reasonKey) {
                    consecutiveBackAttemptsForReason++
                } else {
                    lastFocusedReasonKey = decision.reasonKey
                    consecutiveBackAttemptsForReason = 1
                }

                val dismissed = FocusedContentNodeExtractor.tryClickInAppDismissButton(
                    FocusedContentEnvironment.YOUTUBE_PACKAGE,
                    root
                )
                if (!dismissed && consecutiveBackAttemptsForReason <= 2) {
                    runOnMainOrNow {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                }
                scheduleFocusedSilentFollowUp(
                    FocusedContentEnvironment.YOUTUBE_PACKAGE,
                    YOUTUBE_MINIPLAYER_FOLLOWUP_MS
                )
            }
            decision.reasonKey == FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL ||
            decision.reasonKey == FocusedContentRuleEngine.REASON_YOUTUBE_UNVERIFIED_CHANNEL -> {
                val pausedViaNode = FocusedContentNodeExtractor.tryPauseYouTubeWatchPlayer(root)
                if (!pausedViaNode) {
                    FocusedContentNodeExtractor.tryQuietShortFormMedia(
                        FocusedContentEnvironment.YOUTUBE_PACKAGE,
                        root
                    )
                }
                quietActiveMediaSilently()

                if (lastFocusedReasonKey == decision.reasonKey) {
                    consecutiveBackAttemptsForReason++
                } else {
                    lastFocusedReasonKey = decision.reasonKey
                    consecutiveBackAttemptsForReason = 1
                }

                val exited = FocusedContentNodeExtractor.tryExitYouTubeWatchPlayer(root)
                if (!exited && consecutiveBackAttemptsForReason <= 2) {
                    runOnMainOrNow {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                }
                // Follow up quickly so if collapsing turned Watch into Miniplayer, we dismiss Miniplayer immediately.
                scheduleFocusedSilentFollowUp(
                    FocusedContentEnvironment.YOUTUBE_PACKAGE,
                    YOUTUBE_MINIPLAYER_FOLLOWUP_MS
                )
            }
        }
    }

    /**
     * Supported silent Accessibility-based enforcement on YouTube's PiP window ONLY.
     * Bounded retry count avoids infinite loops if a YouTube/OEM build hides PiP controls.
     */
    private fun enforceYouTubePipRestriction(
        pipRoot: AccessibilityNodeInfo,
        nowElapsed: Long
    ) {
        if (lastYouTubePipActionElapsedMs > 0L &&
            (nowElapsed - lastYouTubePipActionElapsedMs) < YOUTUBE_PIP_ACTION_COOLDOWN_MS
        ) return
        if (consecutiveYouTubePipAttempts >= MAX_YOUTUBE_PIP_ATTEMPTS) return

        lastYouTubePipActionElapsedMs = nowElapsed
        consecutiveYouTubePipAttempts++

        quietActiveMediaSilently()
        val acted = FocusedContentNodeExtractor.tryDismissYouTubePipWindow(pipRoot)
        if (acted && consecutiveYouTubePipAttempts < MAX_YOUTUBE_PIP_ATTEMPTS) {
            scheduleYouTubePipFollowUp()
        }
    }

    /**
     * Category- and context-aware Focused Content enforcement for Social Media & Browsers:
     * - Instagram Reels: Reels tab / Home -> Messages (DM); Explore / Profile / Chat -> dismiss Reel cleanly back to Explore / Profile / Chat.
     * - Facebook Reels: quiets and immediately quits Facebook (without permanent app-wide block).
     * - Snapchat Spotlight: Spotlight tab / other -> Messages (Chat list); inside Chat -> dismiss Spotlight cleanly back to previous Chat.
     * - Browser Focus: immediately navigates off blocklisted websites (New Tab / Close Tab / Home / Tab Switcher->New Tab) without blocking normal browsing or whole browser.
     */
    private fun enforceFocusedContentDecision(
        pkg: String,
        root: AccessibilityNodeInfo,
        snapshot: WindowInspectionSnapshot,
        decision: FocusedContentDecision,
        nowElapsed: Long
    ) {
        when (decision.action) {
            RestrictionEnforcementAction.NONE,
            RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
            RestrictionEnforcementAction.RESTRICT_YOUTUBE_PIP -> Unit
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
            RestrictionEnforcementAction.NAVIGATE_BACK,
            RestrictionEnforcementAction.SHOW_SHIELD -> {
                val bypassPendingHomeToMessagesCooldown =
                    decision.reasonKey == FocusedContentRuleEngine.REASON_INSTAGRAM_REELS &&
                        snapshot.isInstagramHomeFeedReelVisible &&
                        pendingInstagramReturnMessagesUntilElapsedMs > nowElapsed
                if (!bypassPendingHomeToMessagesCooldown &&
                    lastFocusedBackActionElapsedMs > 0L &&
                    (nowElapsed - lastFocusedBackActionElapsedMs) < FOCUSED_BACK_COOLDOWN_MS
                ) return
                lastFocusedBackActionElapsedMs = nowElapsed

                // 1. Quiet short-form playback silently (UI pause/mute control + silent MEDIA_PAUSE).
                if (decision.reasonKey != FocusedContentRuleEngine.REASON_BROWSER_WEBSITE) {
                    FocusedContentNodeExtractor.tryQuietShortFormMedia(pkg, root)
                    quietActiveMediaSilently()
                }

                // 2. Instagram Reels: context-aware exit
                if (decision.reasonKey == FocusedContentRuleEngine.REASON_INSTAGRAM_REELS) {
                    val localIds = snapshot.viewIds
                        .map { it.substringAfter(":id/", it).lowercase() }
                        .toSet()
                    val isOnReelsTab = snapshot.selectedTabDescriptions.any { desc ->
                        val lower = desc.trim().lowercase()
                        lower == "reels" || lower == "reels tab" || lower.startsWith("reels,")
                    }
                    val hasDedicatedViewerSignal = isOnReelsTab ||
                        localIds.contains("clips_viewer_view_pager") ||
                        localIds.contains("clips_swipe_refresh_container") ||
                        localIds.contains("reels_viewer_root")
                    val isHomeFeedInlineReel =
                        snapshot.isInstagramHomeFeedReelVisible && !hasDedicatedViewerSignal
                    val openedFromSafeContext = !isOnReelsTab &&
                        !isHomeFeedInlineReel &&
                        lastInstagramSafeContext in setOf(
                            InstagramSurfaceContext.CHAT_THREAD,
                            InstagramSurfaceContext.EXPLORE,
                            InstagramSurfaceContext.PROFILE
                        )

                    if (openedFromSafeContext) {
                        // Opened from Chat, Explore, or Profile -> dismiss pushed Reel back to Chat/Explore/Profile cleanly.
                        if (lastFocusedReasonKey == decision.reasonKey) {
                            consecutiveBackAttemptsForReason++
                        } else {
                            lastFocusedReasonKey = decision.reasonKey
                            consecutiveBackAttemptsForReason = 1
                        }
                        val dismissed = FocusedContentNodeExtractor.tryClickInAppDismissButton(pkg, root)
                        if (!dismissed && consecutiveBackAttemptsForReason <= 2) {
                            runOnMainOrNow {
                                performGlobalAction(GLOBAL_ACTION_BACK)
                            }
                        }
                        if (consecutiveBackAttemptsForReason <= 2) {
                            scheduleFocusedSilentFollowUp(pkg)
                        }
                        return
                    }

                    // Dedicated Reels viewer, Home feed inline Reel, or Reel opened from Home -> navigate to Messages (DM).
                    val switchedToMessages = FocusedContentNodeExtractor.trySwitchInstagramToMessagesTab(root)
                    if (switchedToMessages) {
                        pendingInstagramReturnMessagesUntilElapsedMs = 0L
                        consecutiveBackAttemptsForReason = 0
                        lastFocusedReasonKey = ""
                        cancelScheduledFocusedSilentFollowUp()
                        return
                    }

                    pendingInstagramReturnMessagesUntilElapsedMs = nowElapsed + FOCUSED_RETURN_PENDING_WINDOW_MS
                    if (lastFocusedReasonKey == decision.reasonKey) {
                        consecutiveBackAttemptsForReason++
                    } else {
                        lastFocusedReasonKey = decision.reasonKey
                        consecutiveBackAttemptsForReason = 1
                    }

                    when {
                        isHomeFeedInlineReel -> {
                            // Top Inbox button may be hidden while scrolled on Home: tap Home tab to reveal it; never press Back on root Home.
                            FocusedContentNodeExtractor.tryClickInstagramHomeTabForMessagesHop(root)
                            if (consecutiveBackAttemptsForReason <= 2) {
                                scheduleFocusedSilentFollowUp(pkg, FOCUSED_BACK_COOLDOWN_MS + 30L)
                            }
                        }
                        isOnReelsTab -> {
                            // Classic nav without bottom direct_tab: hop to Home tab (or single Back fallback) so follow-up enters Messages.
                            val hoppedToHome = FocusedContentNodeExtractor.tryClickInstagramHomeTabForMessagesHop(root)
                            if (!hoppedToHome && consecutiveBackAttemptsForReason == 1) {
                                runOnMainOrNow {
                                    performGlobalAction(GLOBAL_ACTION_BACK)
                                }
                            }
                            if (consecutiveBackAttemptsForReason <= 2) {
                                scheduleFocusedSilentFollowUp(pkg, FOCUSED_BACK_COOLDOWN_MS + 30L)
                            }
                        }
                        else -> {
                            // Pushed Reel opened from Home/unknown: exit ONLY the opened Reel first, then hop Home -> Messages.
                            val dismissed = FocusedContentNodeExtractor.tryClickInAppDismissButton(pkg, root)
                            if (!dismissed && consecutiveBackAttemptsForReason <= 2) {
                                runOnMainOrNow {
                                    performGlobalAction(GLOBAL_ACTION_BACK)
                                }
                            }
                            if (consecutiveBackAttemptsForReason <= 2) {
                                scheduleFocusedSilentFollowUp(pkg)
                            }
                        }
                    }
                    return
                }

                // 3. Facebook Reels: immediately quit/exit Facebook (not a permanent app-wide block).
                if (decision.reasonKey == FocusedContentRuleEngine.REASON_FACEBOOK_REELS) {
                    if (lastFocusedReasonKey == decision.reasonKey) {
                        consecutiveBackAttemptsForReason++
                    } else {
                        lastFocusedReasonKey = decision.reasonKey
                        consecutiveBackAttemptsForReason = 1
                    }
                    runOnMainOrNow {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    }
                    if (consecutiveBackAttemptsForReason < 2) {
                        scheduleFocusedSilentFollowUp(pkg)
                    }
                    return
                }

                // 4. Snapchat Spotlight: context-aware exit to Messages or previous Chat
                if (decision.reasonKey == FocusedContentRuleEngine.REASON_SNAPCHAT_SPOTLIGHT) {
                    val isOnSpotlightTab = snapshot.selectedTabDescriptions.any { desc ->
                        val lower = desc.trim().lowercase()
                        lower == "spotlight" || lower.startsWith("spotlight,")
                    }
                    if (!isOnSpotlightTab && lastSnapchatSafeContext == SnapchatSurfaceContext.CHAT_THREAD) {
                        if (lastFocusedReasonKey == decision.reasonKey) {
                            consecutiveBackAttemptsForReason++
                        } else {
                            lastFocusedReasonKey = decision.reasonKey
                            consecutiveBackAttemptsForReason = 1
                        }
                        val dismissed = FocusedContentNodeExtractor.tryClickInAppDismissButton(pkg, root)
                        if (!dismissed && consecutiveBackAttemptsForReason <= 2) {
                            runOnMainOrNow {
                                performGlobalAction(GLOBAL_ACTION_BACK)
                            }
                        }
                        if (consecutiveBackAttemptsForReason <= 2) {
                            scheduleFocusedSilentFollowUp(pkg)
                        }
                        return
                    }

                    val switchedToMessages = FocusedContentNodeExtractor.trySwitchToSafeInAppScreen(pkg, root)
                    if (switchedToMessages) {
                        pendingSnapchatReturnMessagesUntilElapsedMs = 0L
                        consecutiveBackAttemptsForReason = 0
                        lastFocusedReasonKey = ""
                        cancelScheduledFocusedSilentFollowUp()
                        return
                    }

                    pendingSnapchatReturnMessagesUntilElapsedMs = nowElapsed + FOCUSED_RETURN_PENDING_WINDOW_MS
                    if (lastFocusedReasonKey == decision.reasonKey) {
                        consecutiveBackAttemptsForReason++
                    } else {
                        lastFocusedReasonKey = decision.reasonKey
                        consecutiveBackAttemptsForReason = 1
                    }
                    val dismissed = FocusedContentNodeExtractor.tryClickInAppDismissButton(pkg, root)
                    if (!dismissed && !isOnSpotlightTab && consecutiveBackAttemptsForReason <= 2) {
                        runOnMainOrNow {
                            performGlobalAction(GLOBAL_ACTION_BACK)
                        }
                    }
                    if (consecutiveBackAttemptsForReason <= 2) {
                        scheduleFocusedSilentFollowUp(pkg)
                    }
                    return
                }

                // 5. Browser Focus: exit blocklisted website immediately without blocking non-blocklisted sites or browser app.
                if (decision.reasonKey == FocusedContentRuleEngine.REASON_BROWSER_WEBSITE) {
                    val blockedHost = decision.detail
                    if (lastBlockedBrowserHost.equals(blockedHost, ignoreCase = true)) {
                        consecutiveBlockedBrowserAttempts++
                    } else {
                        lastBlockedBrowserHost = blockedHost
                        consecutiveBlockedBrowserAttempts = 1
                    }

                    // If in-browser navigation failed repeatedly on the exact same blocked host, show
                    // a domain-scoped shield so the user cannot keep accessing that restricted site.
                    if (consecutiveBlockedBrowserAttempts >= MAX_BROWSER_IN_APP_EXIT_ATTEMPTS) {
                        consecutiveBlockedBrowserAttempts = 0
                        pendingBrowserNewTabInSwitcherUntilElapsedMs = 0L
                        showAppShield(
                            targetPkg = pkg,
                            appLabel = resolveAppLabel(pkg),
                            mode = ShieldMode.FOCUSED_CONTENT,
                            reasonDetail = blockedHost
                        )
                        return
                    }

                    pendingBrowserNewTabInSwitcherUntilElapsedMs = nowElapsed + FOCUSED_RETURN_PENDING_WINDOW_MS
                    val switchedBrowser = FocusedContentNodeExtractor.trySwitchBrowserToSafeScreen(
                        rootNode = root,
                        skipHome = consecutiveBlockedBrowserAttempts >= 2
                    )
                    if (switchedBrowser) {
                        scheduleFocusedSilentFollowUp(pkg)
                        return
                    }

                    val dismissed = FocusedContentNodeExtractor.tryClickInAppDismissButton(pkg, root)
                    if (!dismissed) {
                        runOnMainOrNow {
                            performGlobalAction(GLOBAL_ACTION_BACK)
                        }
                    }
                    scheduleFocusedSilentFollowUp(pkg)
                }
            }
        }
    }

    companion object {
        private const val FOCUS_TOAST_THROTTLE_MS = 1_500L
        private const val FOCUS_WINDOW_INSPECT_THROTTLE_MS = 120L
        private const val FOCUS_SIDEBAR_ACTION_COOLDOWN_MS = 350L
        private const val FOCUS_FLOATING_DISMISS_COOLDOWN_MS = 900L
        private const val FOCUS_FLOATING_HOME_REBOUND_MS = 220L
        private const val FOCUS_WINDOW_QUICK_RECHECK_MS = 260L
        private const val FOCUS_WINDOW_WATCHDOG_MS = 450L
        private const val OVERLAY_FALLBACK_VERIFY_MS = 650L
        private const val SHIELD_DEDUPE_WINDOW_MS = 650L
        private const val HOME_DISMISS_GRACE_MS = 1_200L
        private const val FOCUSED_CONTENT_THROTTLE_MS = 180L
        private const val FOCUSED_WINDOWS_INSPECT_THROTTLE_MS = 140L
        private const val FOCUSED_TIMER_EXPIRY_BUFFER_MS = 50L
        private const val FOCUSED_BACK_COOLDOWN_MS = 650L
        private const val FOCUSED_SILENT_FOLLOWUP_MS = 350L
        private const val FOCUSED_RETURN_PENDING_WINDOW_MS = 3_000L
        private const val MAX_BROWSER_IN_APP_EXIT_ATTEMPTS = 4
        private const val YOUTUBE_METADATA_RECHECK_MS = 450L
        private const val YOUTUBE_MINIPLAYER_FOLLOWUP_MS = 280L
        private const val YOUTUBE_PIP_INSPECT_THROTTLE_MS = 220L
        private const val YOUTUBE_PIP_ACTION_COOLDOWN_MS = 900L
        private const val YOUTUBE_PIP_FOLLOWUP_MS = 650L
        private const val MAX_YOUTUBE_PIP_ATTEMPTS = 4

        @Volatile
        private var activeInstance: WeakReference<GuardAccessibilityService>? = null

        fun isServiceConnected(): Boolean = activeInstance?.get() != null

        fun requestFocusWindowCheck() {
            val svc = activeInstance?.get() ?: return
            svc.mainHandler.post {
                svc.inspectFocusSessionWindows(forceEnforce = true)
            }
        }

        fun requestFocusedContentSync() {
            val svc = activeInstance?.get() ?: return
            val nowWall = svc.clock.wallTimeMillis()
            val nowElapsed = svc.clock.elapsedRealtimeMillis()
            val syncedFocused = svc.focusedTimerController.syncWithSettings(
                settings = svc.latestPrefs.focusedContentSettings,
                nowWallMs = nowWall,
                nowElapsedMs = nowElapsed
            )
            if (syncedFocused !== svc.latestPrefs.focusedContentSettings) {
                svc.latestPrefs = svc.latestPrefs.withFocusedSettings(syncedFocused)
            }
            svc.syncFocusedContentTimerExpiry(svc.latestPrefs, nowWall, nowElapsed)
            val settings = svc.latestPrefs.focusedContentSettings.effectiveAt(nowWall)
            val targets = FocusedContentRuleEngine.activeTargetPackages(settings)
            val enableYouTubeWindows = svc.isYouTubeFocusActive(settings)
            val focusActive = svc.latestPrefs.focusSessionState.isActiveAt(nowWall)
            val enableFocusedWindows = targets.isNotEmpty()
            svc.latestFocusedTargetPackages = targets
            svc.lastYouTubeWindowsEnabled = enableYouTubeWindows
            svc.lastFocusWindowsEnabled = focusActive
            svc.lastFocusedWindowsEnabled = enableFocusedWindows
            svc.syncAccessibilityEventMask(
                enableContentEvents = enableFocusedWindows,
                enableInteractiveWindows = enableYouTubeWindows || focusActive || enableFocusedWindows
            )
            svc.reevaluateCurrentForeground(forceRefresh = true)
            if (focusActive) {
                svc.mainHandler.post {
                    svc.inspectFocusSessionWindows(forceEnforce = true)
                }
            } else {
                svc.reevaluateFocusedContentIfRelevant()
            }
        }

        fun requestGoHome(): Boolean {
            val svc = activeInstance?.get() ?: return false
            val performGoHome = {
                val dismissedPkg = svc.lastShieldTargetPkg
                    ?: svc.currentForegroundPkg?.takeIf { it != svc.packageName }
                svc.homeDismissedPkg = dismissedPkg
                svc.homeDismissGraceUntilElapsedMs = if (dismissedPkg != null) {
                    SystemClock.elapsedRealtime() + HOME_DISMISS_GRACE_MS
                } else {
                    0L
                }
                svc.lastShieldTargetPkg = null
                svc.cancelScheduledLimitCheck()
                svc.cancelOverlayFallbackCheck()
                svc.dismissOverlayShield()
                svc.performGlobalAction(GLOBAL_ACTION_HOME)
            }
            return if (Looper.myLooper() == Looper.getMainLooper()) {
                performGoHome()
            } else {
                svc.mainHandler.post { performGoHome() }
                true
            }
        }

        fun dismissActiveOverlay() {
            val svc = activeInstance?.get() ?: return
            svc.mainHandler.post {
                svc.cancelOverlayFallbackCheck()
                svc.dismissOverlayShield()
            }
        }
    }
}
