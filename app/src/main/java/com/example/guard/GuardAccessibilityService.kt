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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.TelecomManager
import android.util.TypedValue
import android.view.Gravity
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
import com.example.domain.focused.FocusedContentDecision
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentRuleEngine
import com.example.domain.focused.FocusedContentSettings
import com.example.domain.focused.RestrictionEnforcementAction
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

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

    private var scheduledLimitRunnable: Runnable? = null
    private var scheduledVacationEndRunnable: Runnable? = null
    private var overlayFallbackCheckRunnable: Runnable? = null
    private var scheduledYoutubeRecheckRunnable: Runnable? = null
    private var scheduledYoutubePipFollowUpRunnable: Runnable? = null
    private var overlayShieldView: View? = null
    private var lastFocusToastElapsedMs: Long = 0L
    private var systemEventReceiver: BroadcastReceiver? = null

    private val repository: IsleRepository by lazy { IsleRepository.getInstance(applicationContext) }
    private val clock: AndroidVacationClock by lazy { AndroidVacationClock(applicationContext) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)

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
            repository.prefsFlow.collectLatest { prefs ->
                latestPrefs = prefs
                val newTargets = FocusedContentRuleEngine.activeTargetPackages(prefs.focusedContentSettings)
                val enableYouTubeWindows = isYouTubeFocusActive(prefs.focusedContentSettings)
                val targetsChanged = newTargets != latestFocusedTargetPackages
                val ytWindowsChanged = enableYouTubeWindows != lastYouTubeWindowsEnabled
                latestFocusedTargetPackages = newTargets
                lastYouTubeWindowsEnabled = enableYouTubeWindows
                if (targetsChanged || ytWindowsChanged) {
                    syncAccessibilityEventMask(
                        enableContentEvents = newTargets.isNotEmpty(),
                        enableYouTubeWindows = enableYouTubeWindows
                    )
                }
                if (!enableYouTubeWindows) {
                    resetYouTubeSessionState()
                }
                syncVacationTimer(prefs)
                val nowWall = clock.wallTimeMillis()
                val nowElapsed = clock.elapsedRealtimeMillis()
                val boot = clock.bootCount()
                val focusActive = prefs.focusSessionState.isActiveAt(nowWall)
                val vacationActive = VacationPolicy.isLockActive(
                    state = prefs.vacationLockState,
                    nowWallMs = nowWall,
                    nowElapsedMs = nowElapsed,
                    currentBootCount = boot
                )
                if (focusActive) {
                    cancelScheduledLimitCheck()
                    dismissOverlayShield()
                    reevaluateCurrentForeground(forceRefresh = false)
                } else if (vacationActive) {
                    cancelScheduledLimitCheck()
                    reevaluateCurrentForeground(forceRefresh = false)
                } else {
                    reevaluateCurrentForeground(forceRefresh = false)
                }
                if (!focusActive) {
                    reevaluateFocusedContentIfRelevant()
                }
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        cancelScheduledLimitCheck()
                        resetYouTubeSessionState()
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

        // Detect YouTube Picture-in-Picture window appearance/disappearance cleanly across app switches.
        if (eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (isYouTubeFocusActive(latestPrefs.focusedContentSettings)) {
                inspectYouTubePipWindows(throttled = true)
            }
            return
        }

        val pkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return

        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (pkg in latestFocusedTargetPackages && !isTransientSystemOrImePackage(pkg)) {
                currentForegroundPkg = pkg
                evaluateFocusedContentForActiveWindow(pkg, throttled = true)
            }
            return
        }

        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (isTransientSystemOrImePackage(pkg)) return
        val cls = event.className?.toString().orEmpty()

        val pkgChanged = pkg != currentForegroundPkg
        if (pkgChanged) {
            cancelScheduledLimitCheck()
            currentForegroundPkg = pkg
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            foregroundSessionStartElapsedMs = if (repository.usageTracker.isScreenInteractiveAndUnlocked()) {
                SystemClock.elapsedRealtime()
            } else {
                0L
            }
            if (pkg == packageName) {
                dismissOverlayShield()
            } else if (pkg != lastShieldTargetPkg) {
                // User navigated away (e.g. to Home or another app), so re-opening the blocked app
                // immediately triggers the shield again without waiting for any cooldown.
                lastShieldTargetPkg = null
            }
        }
        currentForegroundClass = cls

        // Every window change invalidates the cache first and triggers a fresh LiveUsageEngine read.
        evaluatePackage(pkg = pkg, cls = cls, forceRefresh = true, fromWindowChange = true)

        // Independent Focused Content inspection for targeted apps/browsers only.
        if (pkg in latestFocusedTargetPackages) {
            evaluateFocusedContentForActiveWindow(pkg, throttled = false)
        } else if (pkgChanged && isYouTubeFocusActive(latestPrefs.focusedContentSettings)) {
            // User switched away from YouTube (e.g. to Home or another app): inspect whether YouTube
            // entered Picture-in-Picture, or clear stale YouTube playback state if it exited cleanly.
            inspectYouTubePipWindows(throttled = false)
        }
    }

    override fun onInterrupt() {
        cancelScheduledLimitCheck()
        resetYouTubeSessionState()
    }

    override fun onDestroy() {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        cancelScheduledLimitCheck()
        cancelVacationEndTimer()
        cancelOverlayFallbackCheck()
        resetYouTubeSessionState()
        dismissOverlayShield()
        systemEventReceiver?.let { runCatching { unregisterReceiver(it) } }
        systemEventReceiver = null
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

        // 1. Fast synchronous path for Focus Timer phone lock.
        if (focusActive) {
            if (fromWindowChange) {
                repository.liveUsageEngine.onWindowOrScreenEvent(
                    foregroundPackage = pkg,
                    screenInteractive = repository.usageTracker.isScreenInteractiveAndUnlocked()
                )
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
                bounceBackToBuildForFocus(
                    isFlowtime = focusSession.isFlowtime,
                    timeFormatted = if (focusSession.isFlowtime) {
                        FocusSessionPolicy.formatElapsedTime(focusSession.elapsedMillisAt(nowWall))
                    } else {
                        FocusSessionPolicy.formatRemainingTime(focusSession.remainingMillisAt(nowWall))
                    }
                )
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
            val evalFocusSession = latestPrefs.focusSessionState
            val decision = LimitGuardPolicy.evaluateForegroundApp(
                foregroundPackage = pkg,
                ownPackage = packageName,
                exemptPackages = resolveExemptPackages(),
                focusSessionActive = evalFocusSession.isActiveAt(evalNowWall),
                vacationLock = latestPrefs.vacationLockState,
                limitMinutesForPackage = limitEntity?.limitMinutes,
                usedMillisToday = usedMillis,
                nowWallMs = evalNowWall,
                nowElapsedMs = clock.elapsedRealtimeMillis(),
                currentBootCount = clock.bootCount(),
                foregroundClassName = cls,
                isAppBlocked = currentBlocked != null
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
                if (!BlockedActivity.isCurrentlyVisible &&
                    BlockedActivity.lastResumedElapsedMs < nowElapsed &&
                    currentForegroundPkg == targetPkg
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
                dismissOverlayShield()
                lastShieldTargetPkg = null
                performGlobalAction(GLOBAL_ACTION_HOME)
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
        runCatching {
            val telecom = getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage?.let { set.add(it) }
        }
        runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.let { set.add(it) }
            }
        }
        return set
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

    private fun scheduleYouTubePipFollowUp(delayMs: Long = YOUTUBE_PIP_FOLLOWUP_MS) {
        cancelScheduledYouTubePipFollowUp()
        val runnable = Runnable {
            scheduledYoutubePipFollowUpRunnable = null
            if (isYouTubeFocusActive(latestPrefs.focusedContentSettings)) {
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
     * - When no Focused Content rules are enabled, subscribes ONLY to `TYPE_WINDOW_STATE_CHANGED`
     *   for zero extra event traffic or battery overhead.
     * - When at least one Focused Content category is enabled, adds `TYPE_WINDOW_CONTENT_CHANGED`
     *   with `FLAG_REPORT_VIEW_IDS` and 150ms throttling.
     * - When YouTube Focus is enabled, also enables `TYPE_WINDOWS_CHANGED` +
     *   `FLAG_RETRIEVE_INTERACTIVE_WINDOWS` so YouTube Picture-in-Picture windows can be detected
     *   without interfering with unrelated apps.
     */
    private fun syncAccessibilityEventMask(
        enableContentEvents: Boolean,
        enableYouTubeWindows: Boolean
    ) {
        mainHandler.post {
            runCatching {
                val info = serviceInfo ?: return@post
                var eventMask = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                if (enableContentEvents) {
                    eventMask = eventMask or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                }
                if (enableYouTubeWindows) {
                    eventMask = eventMask or AccessibilityEvent.TYPE_WINDOWS_CHANGED
                }
                info.eventTypes = eventMask

                var flags = AccessibilityServiceInfo.DEFAULT or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                if (enableYouTubeWindows) {
                    flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                }
                info.flags = flags
                info.notificationTimeout = if (enableContentEvents) 150L else 100L
                serviceInfo = info
            }
        }
    }

    private fun reevaluateFocusedContentIfRelevant() {
        val pkg = currentForegroundPkg
        if (pkg != null && pkg in latestFocusedTargetPackages) {
            mainHandler.post {
                evaluateFocusedContentForActiveWindow(pkg, throttled = false)
            }
        } else if (isYouTubeFocusActive(latestPrefs.focusedContentSettings)) {
            mainHandler.post {
                inspectYouTubePipWindows(throttled = false)
            }
        }
    }

    private fun evaluateFocusedContentForActiveWindow(pkg: String, throttled: Boolean) {
        val prefs = latestPrefs
        // Focus Session phone lock takes top priority if active.
        if (prefs.focusSessionState.isActiveAt(clock.wallTimeMillis())) return
        // Already completely blocked by App Blocker.
        if (pkg in latestBlockedApps) return

        val settings = prefs.focusedContentSettings
        if (!settings.hasAnyEffectiveRuleConfigured) return
        if (pkg !in latestFocusedTargetPackages) return

        val nowElapsed = SystemClock.elapsedRealtime()
        if (throttled && (nowElapsed - lastFocusedContentInspectElapsedMs) < FOCUSED_CONTENT_THROTTLE_MS) {
            return
        }
        lastFocusedContentInspectElapsedMs = nowElapsed

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return

        // Dedicated YouTube Focus path: content-only playback enforcement (never closes YouTube or launches BlockedActivity).
        if (pkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            evaluateYouTubeForegroundWindow(root, settings, nowElapsed)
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
            consecutiveBackAttemptsForReason = 0
            lastFocusedReasonKey = ""
            return
        }

        enforceFocusedContentDecision(pkg, decision, nowElapsed)
    }

    private fun evaluateYouTubeForegroundWindow(
        root: AccessibilityNodeInfo,
        settings: FocusedContentSettings,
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
            return
        }

        enforceYouTubeContentRestriction(root, outcome.decision, nowElapsed)
    }

    /**
     * Inspects interactive windows strictly for YouTube Picture-in-Picture (`com.google.android.youtube`).
     * Never inspects or interacts with PiP windows from any unrelated application.
     */
    private fun inspectYouTubePipWindows(throttled: Boolean) {
        val prefs = latestPrefs
        if (prefs.focusSessionState.isActiveAt(clock.wallTimeMillis())) return
        if (FocusedContentEnvironment.YOUTUBE_PACKAGE in latestBlockedApps) return

        val settings = prefs.focusedContentSettings
        if (!isYouTubeFocusActive(settings)) {
            resetYouTubeSessionState()
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (throttled && (nowElapsed - lastYouTubePipInspectElapsedMs) < YOUTUBE_PIP_INSPECT_THROTTLE_MS) {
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
                    // YouTube PiP was closed/dismissed while another app is active: clear stale state.
                    youtubeSessionState = YouTubeSessionState()
                }
            } else if (!currentForegroundPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true) &&
                youtubeSessionState.surfaceState != YouTubeSurfaceState.BROWSE
            ) {
                // User navigated away from YouTube without entering PiP: clear stale playback state.
                youtubeSessionState = YouTubeSessionState()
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
            enforceYouTubePipRestriction(pipRoot, nowElapsed)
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
     * Content-only YouTube restriction: dismisses violating Shorts, unapproved/unverified watch
     * playback, or restricted miniplayer while keeping YouTube open and usable for browsing.
     * NEVER launches [BlockedActivity] or calls `GLOBAL_ACTION_HOME`.
     */
    private fun enforceYouTubeContentRestriction(
        root: AccessibilityNodeInfo,
        decision: FocusedContentDecision,
        nowElapsed: Long
    ) {
        if ((nowElapsed - lastYouTubeActionElapsedMs) < FOCUSED_BACK_COOLDOWN_MS) return
        lastYouTubeActionElapsedMs = nowElapsed

        when (decision.reasonKey) {
            FocusedContentRuleEngine.REASON_YOUTUBE_MINIPLAYER -> {
                FocusedContentNodeExtractor.tryCloseYouTubeMiniplayer(root)
                showThrottledYouTubeToast(
                    getString(R.string.focused_youtube_toast_unapproved),
                    nowElapsed
                )
            }
            FocusedContentRuleEngine.REASON_YOUTUBE_SHORTS -> {
                mainHandler.post {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                showThrottledYouTubeToast(
                    getString(R.string.focused_youtube_toast_shorts),
                    nowElapsed
                )
            }
            FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL,
            FocusedContentRuleEngine.REASON_YOUTUBE_UNVERIFIED_CHANNEL -> {
                // First pause active watch playback if the control is exposed, then navigate back
                // out of the watch player (keeping YouTube open) and schedule a quick follow-up to
                // close the miniplayer if YouTube collapsed playback into it.
                FocusedContentNodeExtractor.tryPauseYouTubeWatchPlayer(root)
                mainHandler.post {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                scheduleYouTubeMetadataRecheck(YOUTUBE_MINIPLAYER_FOLLOWUP_MS)
                val msg = if (decision.reasonKey == FocusedContentRuleEngine.REASON_YOUTUBE_UNVERIFIED_CHANNEL) {
                    getString(R.string.focused_youtube_toast_unverified)
                } else {
                    getString(R.string.focused_youtube_toast_unapproved)
                }
                showThrottledYouTubeToast(msg, nowElapsed)
            }
        }
    }

    /**
     * Supported Accessibility-based enforcement on YouTube's PiP window ONLY.
     * Bounded retry count avoids infinite loops if a YouTube/OEM build hides PiP controls.
     */
    private fun enforceYouTubePipRestriction(
        pipRoot: AccessibilityNodeInfo,
        nowElapsed: Long
    ) {
        if ((nowElapsed - lastYouTubePipActionElapsedMs) < YOUTUBE_PIP_ACTION_COOLDOWN_MS) return
        if (consecutiveYouTubePipAttempts >= MAX_YOUTUBE_PIP_ATTEMPTS) return

        lastYouTubePipActionElapsedMs = nowElapsed
        consecutiveYouTubePipAttempts++

        val acted = FocusedContentNodeExtractor.tryDismissYouTubePipWindow(pipRoot)
        if (acted && consecutiveYouTubePipAttempts < MAX_YOUTUBE_PIP_ATTEMPTS) {
            // A first tap on YouTube's PiP surface often reveals the Close/Pause buttons;
            // schedule one follow-up pass to click Close/Pause if PiP is still active.
            scheduleYouTubePipFollowUp()
        }
        showThrottledYouTubeToast(
            getString(R.string.focused_youtube_toast_pip),
            nowElapsed
        )
    }

    private fun showThrottledYouTubeToast(message: String, nowElapsed: Long) {
        if ((nowElapsed - lastYouTubeToastElapsedMs) < YOUTUBE_TOAST_THROTTLE_MS) return
        lastYouTubeToastElapsedMs = nowElapsed
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun enforceFocusedContentDecision(
        pkg: String,
        decision: FocusedContentDecision,
        nowElapsed: Long
    ) {
        val reasonDetail = formatFocusedReasonDetail(decision)
        when (decision.action) {
            RestrictionEnforcementAction.NONE,
            RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
            RestrictionEnforcementAction.RESTRICT_YOUTUBE_PIP -> Unit
            RestrictionEnforcementAction.NAVIGATE_BACK -> {
                if ((nowElapsed - lastFocusedBackActionElapsedMs) < FOCUSED_BACK_COOLDOWN_MS) return
                lastFocusedBackActionElapsedMs = nowElapsed
                if (lastFocusedReasonKey == decision.reasonKey) {
                    consecutiveBackAttemptsForReason++
                } else {
                    lastFocusedReasonKey = decision.reasonKey
                    consecutiveBackAttemptsForReason = 1
                }

                // If in-app Back did not exit the restricted tab after two attempts, escalate to shield.
                if (consecutiveBackAttemptsForReason >= 3) {
                    consecutiveBackAttemptsForReason = 0
                    showAppShield(
                        targetPkg = pkg,
                        appLabel = decision.title,
                        mode = ShieldMode.FOCUSED_CONTENT,
                        reasonDetail = reasonDetail
                    )
                } else {
                    mainHandler.post {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                }
            }
            RestrictionEnforcementAction.SHOW_SHIELD -> {
                showAppShield(
                    targetPkg = pkg,
                    appLabel = decision.title,
                    mode = ShieldMode.FOCUSED_CONTENT,
                    reasonDetail = reasonDetail
                )
            }
        }
    }

    private fun formatFocusedReasonDetail(decision: FocusedContentDecision): String {
        return when (decision.reasonKey) {
            FocusedContentRuleEngine.REASON_YOUTUBE_SHORTS ->
                getString(R.string.focused_shield_reason_youtube_shorts)
            FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL ->
                getString(R.string.focused_shield_reason_youtube_channel, decision.detail)
            FocusedContentRuleEngine.REASON_INSTAGRAM_REELS ->
                getString(R.string.focused_shield_reason_instagram_reels)
            FocusedContentRuleEngine.REASON_FACEBOOK_REELS ->
                getString(R.string.focused_shield_reason_facebook_reels)
            FocusedContentRuleEngine.REASON_SNAPCHAT_SPOTLIGHT ->
                getString(R.string.focused_shield_reason_snapchat_spotlight)
            FocusedContentRuleEngine.REASON_BROWSER_WEBSITE ->
                getString(R.string.focused_shield_reason_browser_site, decision.detail)
            else -> decision.detail
        }
    }

    companion object {
        private const val FOCUS_TOAST_THROTTLE_MS = 1_500L
        private const val OVERLAY_FALLBACK_VERIFY_MS = 650L
        private const val SHIELD_DEDUPE_WINDOW_MS = 650L
        private const val FOCUSED_CONTENT_THROTTLE_MS = 180L
        private const val FOCUSED_BACK_COOLDOWN_MS = 650L
        private const val YOUTUBE_METADATA_RECHECK_MS = 450L
        private const val YOUTUBE_MINIPLAYER_FOLLOWUP_MS = 380L
        private const val YOUTUBE_PIP_INSPECT_THROTTLE_MS = 220L
        private const val YOUTUBE_PIP_ACTION_COOLDOWN_MS = 900L
        private const val YOUTUBE_PIP_FOLLOWUP_MS = 650L
        private const val YOUTUBE_TOAST_THROTTLE_MS = 2_500L
        private const val MAX_YOUTUBE_PIP_ATTEMPTS = 4

        @Volatile
        private var activeInstance: WeakReference<GuardAccessibilityService>? = null

        fun isServiceConnected(): Boolean = activeInstance?.get() != null

        fun requestFocusedContentSync() {
            val svc = activeInstance?.get() ?: return
            val settings = svc.latestPrefs.focusedContentSettings
            val targets = FocusedContentRuleEngine.activeTargetPackages(settings)
            val enableYouTubeWindows = svc.isYouTubeFocusActive(settings)
            svc.latestFocusedTargetPackages = targets
            svc.lastYouTubeWindowsEnabled = enableYouTubeWindows
            svc.syncAccessibilityEventMask(
                enableContentEvents = targets.isNotEmpty(),
                enableYouTubeWindows = enableYouTubeWindows
            )
            svc.reevaluateFocusedContentIfRelevant()
        }

        fun requestGoHome(): Boolean {
            val svc = activeInstance?.get() ?: return false
            svc.mainHandler.post {
                svc.lastShieldTargetPkg = null
                svc.dismissOverlayShield()
                svc.performGlobalAction(GLOBAL_ACTION_HOME)
            }
            return true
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
