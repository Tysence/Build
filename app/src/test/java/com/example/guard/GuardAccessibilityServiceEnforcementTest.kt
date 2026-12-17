package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.app.Application
import android.content.Context
import android.graphics.Rect
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.FocusedWebsiteEntity
import com.example.data.local.FocusedYouTubeChannelEntity
import com.example.data.local.IslePrefsState
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentRuleEngine
import com.example.domain.focused.FocusedContentSettings
import com.example.domain.focused.InstagramSurfaceContext
import com.example.domain.focused.SocialPlatform
import com.example.domain.focused.WebsiteListType
import com.example.domain.focused.YouTubeIdentifierType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GuardAccessibilityServiceEnforcementTest {

    private lateinit var app: Application
    private lateinit var service: GuardAccessibilityService

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        service = Robolectric.buildService(GuardAccessibilityService::class.java).create().get()
    }

    @Test
    fun timerExpiry_youtubeShorts_exitsTabAndPushedSearchShortToHome_whileBrowseWorks() {
        val nowWall = 1_700_000_100_000L
        val settingsRunning = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeTimerMinutes = 5,
            youtubeEndAtMs = nowWall - 1_000L, // just reached 0
            youtubeRemainingMs = 300_000L
        )
        configureService(settingsRunning)

        // Case A: Shorts tab visible with Home tab -> timer expiry immediately clicks Home tab
        val ytTabRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar")
        val shortsView = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_watch_fragment_root")
        val shortsTab = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, contentDesc = "Shorts", clickable = true, selected = true)
        val homeTab = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar_home", contentDesc = "Home", clickable = true, selected = false)
        addChild(ytTabRoot, shortsView)
        addChild(ytTabRoot, shortsTab)
        addChild(ytTabRoot, homeTab)
        setActiveWindow(ytTabRoot)

        invokeTimerExpiry(nowWall = nowWall, nowElapsed = 50_000L)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(homeTab).performedActions)
        assertTrue(Shadows.shadowOf(shortsTab).performedActions.isEmpty())

        // Case B: Pushed Short from Search (bottom bar hidden, reel_back_button visible) -> dismisses Short, then hops Search -> Home tab
        val pushedShortRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_watch_fragment_root")
        val reelBackBtn = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_back_button", contentDesc = "Navigate up", clickable = true)
        addChild(pushedShortRoot, reelBackBtn)
        setActiveWindow(pushedShortRoot)

        setField("lastYouTubeActionElapsedMs", 0L)
        invokeEvaluateActiveWindow(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(reelBackBtn).performedActions)

        // Now Search results screen renders with unselected Home tab -> auto-switches to Home tab
        val searchBrowseRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/results")
        val searchHomeTab = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar_home", contentDesc = "Home", clickable = true, selected = false)
        addChild(searchBrowseRoot, searchHomeTab)
        setActiveWindow(searchBrowseRoot)

        invokeEvaluateActiveWindow(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(searchHomeTab).performedActions)

        // Subsequent normal Search browsing (pending flag now cleared) MUST NOT redirect away from Search
        val laterSearchRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/results")
        val laterHomeTab = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar_home", contentDesc = "Home", clickable = true, selected = false)
        addChild(laterSearchRoot, laterHomeTab)
        setActiveWindow(laterSearchRoot)

        invokeEvaluateActiveWindow(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        assertTrue(Shadows.shadowOf(laterHomeTab).performedActions.isEmpty())
    }

    @Test
    fun timerExpiry_youtubeUnapprovedWatch_pausesCollapsesAndClosesMiniplayer() {
        val nowWall = 1_700_000_200_000L
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )
        val settingsExpired = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeApprovedChannelsOnly = true,
            youtubeTimerMinutes = 5,
            youtubeTimerExhausted = true
        )
        configureService(settingsExpired, approvedChannels = approved)

        // Active unapproved Watch player
        val watchRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_while_layout")
        val player = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_player")
        val owner = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_metadata_channel_name", text = "Random Channel")
        val pauseBtn = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/player_control_play_pause_replay_button", contentDesc = "Pause video", clickable = true)
        val collapseBtn = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/player_collapse_button", contentDesc = "Minimize", clickable = true)
        addChild(watchRoot, player)
        addChild(watchRoot, owner)
        addChild(watchRoot, pauseBtn)
        addChild(watchRoot, collapseBtn)
        setActiveWindow(watchRoot)

        invokeEvaluateActiveWindow(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(pauseBtn).performedActions)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(collapseBtn).performedActions)

        // Next window shows collapsed Miniplayer -> service immediately closes Miniplayer too
        val miniRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/floaty_bar")
        val miniCloseBtn = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/floaty_close_button", contentDesc = "Close miniplayer", clickable = true)
        addChild(miniRoot, miniCloseBtn)
        setActiveWindow(miniRoot)

        setField("lastYouTubeActionElapsedMs", 0L)
        invokeEvaluateActiveWindow(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(miniCloseBtn).performedActions)

        // Unapproved Short when only Approved Channels Only is active -> pauses Short & exits to Home
        val unapprovedShortRoot = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_watch_fragment_root")
        val shortOwner = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_channel_name", text = "@other_creator")
        val shortHomeTab = makeNode(FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar_home", contentDesc = "Home", clickable = true, selected = false)
        addChild(unapprovedShortRoot, shortOwner)
        addChild(unapprovedShortRoot, shortHomeTab)
        setActiveWindow(unapprovedShortRoot)

        setField("lastYouTubeActionElapsedMs", 0L)
        invokeEvaluateActiveWindow(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(shortHomeTab).performedActions)
    }

    @Test
    fun timerExpiry_instagramReels_handlesReelsTabHomeExploreProfileAndChatContexts() {
        val nowWall = 1_700_000_300_000L
        val settingsExpired = FocusedContentSettings(
            socialEnabled = true,
            instagramBlockReels = true,
            socialTimerMinutes = 5,
            socialTimerExhausted = true
        )
        configureService(settingsExpired)

        // 1. Reels tab -> exits to Messages tab
        val igTabRoot = makeNode("com.instagram.android", viewId = "com.instagram.android:id/tab_bar")
        val igReelsTab = makeNode("com.instagram.android", viewId = "com.instagram.android:id/clips_tab", contentDesc = "Reels", clickable = true, selected = true)
        val igDmTab = makeNode("com.instagram.android", viewId = "com.instagram.android:id/direct_tab", contentDesc = "Messages", clickable = true, selected = false)
        addChild(igTabRoot, igReelsTab)
        addChild(igTabRoot, igDmTab)
        setActiveWindow(igTabRoot)

        invokeEvaluateActiveWindow("com.instagram.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(igDmTab).performedActions)

        // 2. Reel opened inside a Chat -> dismisses Reel back to Chat and does NOT switch away from Chat
        val chatRoot = makeNode("com.instagram.android", viewId = "com.instagram.android:id/direct_thread_recycler_view")
        setActiveWindow(chatRoot)
        invokeEvaluateActiveWindow("com.instagram.android")

        val pushedReelFromChat = makeNode("com.instagram.android", viewId = "com.instagram.android:id/clips_viewer_view_pager")
        val chatReelBack = makeNode("com.instagram.android", viewId = "com.instagram.android:id/action_bar_button_back", contentDesc = "Back", clickable = true)
        val sneakyDmShortcut = makeNode("com.instagram.android", viewId = "com.instagram.android:id/direct_tab", contentDesc = "Messages", clickable = true, selected = false)
        addChild(pushedReelFromChat, chatReelBack)
        addChild(pushedReelFromChat, sneakyDmShortcut)
        setActiveWindow(pushedReelFromChat)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.instagram.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(chatReelBack).performedActions)
        assertTrue(Shadows.shadowOf(sneakyDmShortcut).performedActions.isEmpty())

        // 3. Reel opened from Explore -> dismisses Reel cleanly without blocking Explore or jumping to Messages
        val exploreRoot = makeNode("com.instagram.android", viewId = "com.instagram.android:id/explore_grid")
        val exploreTab = makeNode("com.instagram.android", viewId = "com.instagram.android:id/search_tab", contentDesc = "Search and explore", clickable = true, selected = true)
        addChild(exploreRoot, exploreTab)
        setActiveWindow(exploreRoot)
        invokeEvaluateActiveWindow("com.instagram.android")

        val pushedReelFromExplore = makeNode("com.instagram.android", viewId = "com.instagram.android:id/clips_viewer_view_pager")
        val exploreReelBack = makeNode("com.instagram.android", viewId = "com.instagram.android:id/action_bar_button_back", contentDesc = "Back", clickable = true)
        val dmTabOnExploreReel = makeNode("com.instagram.android", viewId = "com.instagram.android:id/direct_tab", contentDesc = "Messages", clickable = true, selected = false)
        addChild(pushedReelFromExplore, exploreReelBack)
        addChild(pushedReelFromExplore, dmTabOnExploreReel)
        setActiveWindow(pushedReelFromExplore)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.instagram.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(exploreReelBack).performedActions)
        assertTrue(Shadows.shadowOf(dmTabOnExploreReel).performedActions.isEmpty())

        // 4. Reel opened from Home (hidden tab bar) -> dismisses pushed Reel, then clicks Messages inbox on Home
        val homeRoot = makeNode("com.instagram.android", viewId = "com.instagram.android:id/feed_recycler_view")
        val homeTab = makeNode("com.instagram.android", viewId = "com.instagram.android:id/feed_tab", contentDesc = "Home", clickable = true, selected = true)
        addChild(homeRoot, homeTab)
        setActiveWindow(homeRoot)
        invokeEvaluateActiveWindow("com.instagram.android")

        val pushedReelFromHome = makeNode("com.instagram.android", viewId = "com.instagram.android:id/clips_viewer_view_pager")
        val homeReelBack = makeNode("com.instagram.android", viewId = "com.instagram.android:id/action_bar_button_back", contentDesc = "Back", clickable = true)
        addChild(pushedReelFromHome, homeReelBack)
        setActiveWindow(pushedReelFromHome)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.instagram.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(homeReelBack).performedActions)

        val returnedHomeRoot = makeNode("com.instagram.android", viewId = "com.instagram.android:id/feed_recycler_view")
        val returnedHomeTab = makeNode("com.instagram.android", viewId = "com.instagram.android:id/feed_tab", contentDesc = "Home", clickable = true, selected = true)
        val topInboxBtn = makeNode("com.instagram.android", viewId = "com.instagram.android:id/action_bar_inbox_button", contentDesc = "Messages", clickable = true, selected = false)
        addChild(returnedHomeRoot, returnedHomeTab)
        addChild(returnedHomeRoot, topInboxBtn)
        setActiveWindow(returnedHomeRoot)

        invokeEvaluateActiveWindow("com.instagram.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(topInboxBtn).performedActions)

        // 5. Reel opened from a Profile -> dismisses Reel cleanly back to Profile without jumping to Messages
        val profileRoot = makeNode("com.instagram.android", viewId = "com.instagram.android:id/profile_header")
        val profileTab = makeNode("com.instagram.android", viewId = "com.instagram.android:id/profile_tab", contentDesc = "Profile", clickable = true, selected = true)
        addChild(profileRoot, profileTab)
        setActiveWindow(profileRoot)
        invokeEvaluateActiveWindow("com.instagram.android")

        val pushedReelFromProfile = makeNode("com.instagram.android", viewId = "com.instagram.android:id/clips_viewer_view_pager")
        val profileReelBack = makeNode("com.instagram.android", viewId = "com.instagram.android:id/action_bar_button_back", contentDesc = "Back", clickable = true)
        val dmTabOnProfileReel = makeNode("com.instagram.android", viewId = "com.instagram.android:id/direct_tab", contentDesc = "Messages", clickable = true, selected = false)
        addChild(pushedReelFromProfile, profileReelBack)
        addChild(pushedReelFromProfile, dmTabOnProfileReel)
        setActiveWindow(pushedReelFromProfile)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.instagram.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(profileReelBack).performedActions)
        assertTrue(Shadows.shadowOf(dmTabOnProfileReel).performedActions.isEmpty())
    }

    @Test
    fun timerExpiry_facebookReels_exitsFacebookApp_andSnapchatSpotlight_routesContextAware() {
        val nowWall = 1_700_000_400_000L
        val settingsRunning = FocusedContentSettings(
            socialEnabled = true,
            facebookBlockReels = true,
            snapchatBlockSpotlight = true,
            socialTimerMinutes = 5,
            socialEndAtMs = nowWall - 500L, // expired right now!
            socialRemainingMs = 300_000L
        )
        configureService(settingsRunning)

        // 1. Facebook Reels open when timer expires -> immediately exits Facebook via GLOBAL_ACTION_HOME
        val fbReelsRoot = makeNode("com.facebook.katana", viewId = "com.facebook.katana:id/fb_shorts_viewer")
        val fbHomeTab = makeNode("com.facebook.katana", contentDesc = "Home", clickable = true, selected = false)
        addChild(fbReelsRoot, fbHomeTab)
        setActiveWindow(fbReelsRoot)

        invokeTimerExpiry(nowWall = nowWall, nowElapsed = 60_000L)
        assertTrue(
            Shadows.shadowOf(service).globalActionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_HOME)
        )
        assertTrue(Shadows.shadowOf(fbHomeTab).performedActions.isEmpty())

        // News Feed in Facebook (non-Reels) triggers ZERO exit actions
        val prevCount = Shadows.shadowOf(service).globalActionsPerformed.size
        val fbFeedRoot = makeNode("com.facebook.katana", viewId = "com.facebook.katana:id/news_feed_recycler")
        setActiveWindow(fbFeedRoot)
        invokeEvaluateActiveWindow("com.facebook.katana")
        assertEquals(prevCount, Shadows.shadowOf(service).globalActionsPerformed.size)

        // 2. Snapchat Spotlight -> switches strictly to Chat / Messages tab
        val scSpotlightRoot = makeNode("com.snapchat.android", viewId = "com.snapchat.android:id/spotlight_feed")
        val scChatTab = makeNode("com.snapchat.android", viewId = "com.snapchat.android:id/ngs_chat_icon_container", contentDesc = "Chat", clickable = true, selected = false)
        addChild(scSpotlightRoot, scChatTab)
        setActiveWindow(scSpotlightRoot)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.snapchat.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(scChatTab).performedActions)

        // 3. Snapchat Spotlight opened inside a Chat -> dismisses back to Chat without switching tabs
        val scChatThread = makeNode("com.snapchat.android", viewId = "com.snapchat.android:id/chat_message_list")
        setActiveWindow(scChatThread)
        invokeEvaluateActiveWindow("com.snapchat.android")

        val scChatSpotlight = makeNode("com.snapchat.android", viewId = "com.snapchat.android:id/opera_spotlight")
        val scCloseBtn = makeNode("com.snapchat.android", viewId = "com.snapchat.android:id/close_button", contentDesc = "Close", clickable = true)
        addChild(scChatSpotlight, scCloseBtn)
        setActiveWindow(scChatSpotlight)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.snapchat.android")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(scCloseBtn).performedActions)
    }

    @Test
    fun timerExpiry_browserFocus_exitsBlocklistedWebsiteWithoutTouchingAllowedSites() {
        val nowWall = 1_700_000_500_000L
        val websites = listOf(
            FocusedWebsiteEntity(id = 1, domain = "reddit.com", listType = WebsiteListType.BLOCKLIST.name)
        )
        val settingsExpired = FocusedContentSettings(
            browserEnabled = true,
            browserMode = BrowserFilterMode.BLOCKLIST,
            browserTimerMinutes = 5,
            browserTimerExhausted = true
        )
        configureService(settingsExpired, websites = websites)

        // 1. Blocklisted website open -> clicks Home / New Tab to exit immediately
        val chromeBlocked = makeNode("com.android.chrome", viewId = "com.android.chrome:id/coordinator")
        val urlBar = makeNode("com.android.chrome", viewId = "com.android.chrome:id/url_bar", text = "https://www.reddit.com/r/kotlin")
        val homeBtn = makeNode("com.android.chrome", viewId = "com.android.chrome:id/home_button", contentDesc = "Home", clickable = true)
        addChild(chromeBlocked, urlBar)
        addChild(chromeBlocked, homeBtn)
        setActiveWindow(chromeBlocked)

        invokeEvaluateActiveWindow("com.android.chrome")
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(homeBtn).performedActions)

        // 2. Non-blocklisted site -> completely unaffected!
        val chromeAllowed = makeNode("com.android.chrome", viewId = "com.android.chrome:id/coordinator")
        val allowedUrlBar = makeNode("com.android.chrome", viewId = "com.android.chrome:id/url_bar", text = "https://en.wikipedia.org/wiki/Android")
        val allowedHomeBtn = makeNode("com.android.chrome", viewId = "com.android.chrome:id/home_button", contentDesc = "Home", clickable = true)
        addChild(chromeAllowed, allowedUrlBar)
        addChild(chromeAllowed, allowedHomeBtn)
        setActiveWindow(chromeAllowed)

        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow("com.android.chrome")
        assertFalse(Shadows.shadowOf(allowedHomeBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))
    }

    @Test
    fun focusSession_floatingSmallWindow_dismissesWithoutShowingOverlayView() {
        val dm = app.resources.displayMetrics
        dm.widthPixels = 1080
        dm.heightPixels = 2400

        val nowWall = System.currentTimeMillis()
        val prefs = IslePrefsState(
            focusSessionEndAtMs = nowWall + 1_500_000L,
            focusSessionMinutes = 25,
            focusSessionName = "Focus",
            focusSessionStartedAtMs = nowWall
        )
        setField("latestPrefs", prefs)
        setField("lastFocusFloatingDismissElapsedMs", -10_000L)

        // Build window (fullscreen) + Instagram small floating window
        val ownWin = AccessibilityWindowInfo.obtain()
        Shadows.shadowOf(ownWin).apply {
            setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            setBoundsInScreen(Rect(0, 0, 1080, 2400))
            setRoot(makeNode(app.packageName))
        }
        val floatingWin = AccessibilityWindowInfo.obtain()
        Shadows.shadowOf(floatingWin).apply {
            setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            setBoundsInScreen(Rect(100, 300, 700, 1300))
            setRoot(makeNode("com.instagram.android"))
        }
        Shadows.shadowOf(service).setWindows(listOf(ownWin, floatingWin))

        val inspectMethod = GuardAccessibilityService::class.java.getDeclaredMethod(
            "inspectFocusSessionWindows",
            Boolean::class.javaPrimitiveType
        )
        inspectMethod.isAccessible = true
        val violated = inspectMethod.invoke(service, true) as Boolean
        assertTrue(violated)

        // Must dismiss floating window via HOME without ever creating the Focus Session Active overlay view
        assertTrue(
            Shadows.shadowOf(service).globalActionsPerformed.contains(AccessibilityService.GLOBAL_ACTION_HOME)
        )
        assertTrue(
            "Focus floating overlay field must not exist on GuardAccessibilityService",
            GuardAccessibilityService::class.java.declaredFields.none { it.name.contains("focusFloatingOverlay") }
        )
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val wmShadow = Shadows.shadowOf(wm) as org.robolectric.shadows.ShadowWindowManagerImpl
        assertTrue("No Focus Session Active overlay window should ever be added", wmShadow.views.isEmpty())
    }

    @Test
    fun midnightRollover_exhaustedYesterdayCategoryResetsAt12AmAndAllowsWatchingFullAllowance() {
        val dec17Midnight = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 17, 0, 0, 5)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        val yesterdayExhausted = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeTimerMinutes = 5,
            youtubeEndAtMs = 0L,
            youtubeRemainingMs = 0L,
            youtubeTimerExhausted = true,
            youtubeTimerDateIso = "2026-12-16"
        )
        configureService(yesterdayExhausted)
        setField("currentForegroundPkg", FocusedContentEnvironment.YOUTUBE_PACKAGE)

        invokeTimerExpiry(nowWall = dec17Midnight, nowElapsed = 90_000L)

        val prefsField = GuardAccessibilityService::class.java.getDeclaredField("latestPrefs")
        prefsField.isAccessible = true
        val resetPrefs = (prefsField.get(service) as IslePrefsState).focusedContentSettings
        assertFalse("Yesterday's exhaustion must clear after 12:00 AM midnight", resetPrefs.youtubeTimerExhausted)
        assertEquals("2026-12-17", resetPrefs.youtubeTimerDateIso)
        assertEquals(0L, resetPrefs.youtubeEndAtMs)
        assertEquals(0L, resetPrefs.youtubeRemainingMs)
        assertTrue(resetPrefs.youtubeEnabled)
        assertFalse(resetPrefs.shouldEnforceRestrictionAt(com.example.domain.focused.FocusedContentCategory.YOUTUBE, dec17Midnight))
    }

    @Test
    fun instagramReels_tracksBothDedicatedAndHomeFeedReels_pausesOnNonReel_andNavigatesToMessagesOnExpiry() {
        val igPkg = SocialPlatform.INSTAGRAM.primaryPackage
        val screenBounds = Rect(0, 0, 1080, 1920)

        fun buildHomeInlineReelWindow(
            withInboxButton: Boolean,
            withDirectTab: Boolean = false,
            withMuteButton: Boolean = false,
            withHomeTab: Boolean = true
        ): Pair<AccessibilityNodeInfo, AccessibilityNodeInfo?> {
            val root = makeNode(igPkg, viewId = "$igPkg:id/root", bounds = screenBounds)
            val feedRv = makeNode(igPkg, viewId = "$igPkg:id/feed_recycler_view", bounds = Rect(0, 160, 1080, 1780))
            addChild(feedRv, makeNode(igPkg, contentDesc = "Reel by creator_home", bounds = Rect(0, 300, 1080, 1450)))
            if (withMuteButton) {
                addChild(feedRv, makeNode(igPkg, contentDesc = "Turn sound off", clickable = true, bounds = Rect(950, 1340, 1050, 1430)))
            }
            addChild(root, feedRv)

            var inboxNode: AccessibilityNodeInfo? = null
            if (withInboxButton) {
                inboxNode = makeNode(igPkg, viewId = "$igPkg:id/action_bar_inbox_button", contentDesc = "Messages", clickable = true, bounds = Rect(940, 20, 1060, 120))
                addChild(root, inboxNode)
            }

            val tabBar = makeNode(igPkg, viewId = "$igPkg:id/tab_bar", bounds = Rect(0, 1780, 1080, 1920))
            if (withHomeTab) {
                addChild(tabBar, makeNode(igPkg, viewId = "$igPkg:id/feed_tab", contentDesc = "Home", selected = true, clickable = true, bounds = Rect(0, 1780, 216, 1920)))
            }
            if (withDirectTab) {
                addChild(tabBar, makeNode(igPkg, viewId = "$igPkg:id/direct_tab", contentDesc = "Messages", selected = false, clickable = true, bounds = Rect(432, 1780, 648, 1920)))
            }
            addChild(tabBar, makeNode(igPkg, viewId = "$igPkg:id/clips_tab", contentDesc = "Reels", selected = false, clickable = true, bounds = Rect(648, 1780, 864, 1920)))
            addChild(root, tabBar)
            return root to inboxNode
        }

        fun latestSettings(): FocusedContentSettings {
            val prefsField = GuardAccessibilityService::class.java.getDeclaredField("latestPrefs")
            prefsField.isAccessible = true
            return (prefsField.get(service) as IslePrefsState).focusedContentSettings
        }

        // === Part 1: Timer tracking for Dedicated Reels + Home Feed Reels + Immediate Pause/Resume ===
        val armedSettings = FocusedContentSettings(
            socialEnabled = true,
            instagramBlockReels = true,
            socialTimerMinutes = 5
        )
        configureService(armedSettings)

        // 1a. Dedicated Reels viewer starts timer
        val dedicatedRoot = makeNode(igPkg, viewId = "$igPkg:id/clips_viewer_view_pager", bounds = screenBounds)
        setActiveWindow(dedicatedRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(latestSettings().socialEndAtMs > 0L)

        // 1b. Switching to Home ordinary photo post immediately pauses timer
        val homePhotoRoot = makeNode(igPkg, viewId = "$igPkg:id/feed_recycler_view", bounds = screenBounds)
        addChild(homePhotoRoot, makeNode(igPkg, contentDesc = "Photo by ordinary_user", bounds = Rect(0, 300, 1080, 1300)))
        setActiveWindow(homePhotoRoot)
        invokeEvaluateActiveWindow(igPkg)
        val pausedAfterPhoto = latestSettings()
        assertEquals(0L, pausedAfterPhoto.socialEndAtMs)
        assertTrue(pausedAfterPhoto.socialRemainingMs > 0L)

        // 1c. Scrolling to Home feed inline Reel resumes timer
        val (homeInlineRoot, _) = buildHomeInlineReelWindow(withInboxButton = true)
        setActiveWindow(homeInlineRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(latestSettings().socialEndAtMs > 0L)

        // 1d. Opening comments sheet / browsing Explore / Profile / Chat immediately pauses timer
        val commentsRoot = makeNode(igPkg, viewId = "$igPkg:id/feed_recycler_view", bounds = screenBounds)
        addChild(commentsRoot, makeNode(igPkg, contentDesc = "Reel by creator_home", bounds = Rect(0, 200, 1080, 700)))
        addChild(commentsRoot, makeNode(igPkg, viewId = "$igPkg:id/comments_list", bounds = Rect(0, 700, 1080, 1920)))
        setActiveWindow(commentsRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertEquals(0L, latestSettings().socialEndAtMs)

        // === Part 2: Expiry Navigation -> Messages (DM) ===
        val expiredSettings = FocusedContentSettings(
            socialEnabled = true,
            instagramBlockReels = true,
            socialTimerMinutes = 5,
            socialTimerExhausted = true
        )

        // 2a. Home feed inline Reel with visible top Inbox button -> quiets audio & navigates directly to Messages
        configureService(expiredSettings)
        val (inlineExpireRoot, inlineInboxBtn) = buildHomeInlineReelWindow(withInboxButton = true, withMuteButton = true)
        val muteBtn = inlineExpireRoot.getChild(0).getChild(1)
        setActiveWindow(inlineExpireRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(muteBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))
        assertTrue(Shadows.shadowOf(inlineInboxBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))
        assertTrue(Shadows.shadowOf(service).globalActionsPerformed.isEmpty())

        // 2b. Home feed inline Reel when top Inbox button scrolled away -> clicks Home tab (NEVER Back), then follow-up clicks Inbox
        configureService(expiredSettings)
        val (scrolledInlineRoot, _) = buildHomeInlineReelWindow(withInboxButton = false, withDirectTab = false)
        val homeTabBtn = scrolledInlineRoot.getChild(1).getChild(0)
        setActiveWindow(scrolledInlineRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(homeTabBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))
        assertTrue(Shadows.shadowOf(service).globalActionsPerformed.isEmpty())

        val (revealedHomeRoot, revealedInboxBtn) = buildHomeInlineReelWindow(withInboxButton = true, withDirectTab = false)
        setActiveWindow(revealedHomeRoot)
        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(revealedInboxBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))

        // 2c. Pushed Reel opened from Home feed -> exits opened Reel via dismiss, then hops Home (even with inline Reel) -> Messages
        configureService(expiredSettings)
        setField("lastInstagramSafeContext", InstagramSurfaceContext.HOME)
        val pushedFromHomeRoot = makeNode(igPkg, viewId = "$igPkg:id/clips_viewer_view_pager", bounds = screenBounds)
        val dismissReelBtn = makeNode(igPkg, viewId = "$igPkg:id/action_bar_button_back", contentDesc = "Back", clickable = true, bounds = Rect(0, 0, 120, 120))
        addChild(pushedFromHomeRoot, dismissReelBtn)
        setActiveWindow(pushedFromHomeRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(dismissReelBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))

        // Even before cooldown clears, returning from the pushed Reel to Home hops straight to Messages
        val (homeAfterDismissRoot, homeAfterDismissInbox) = buildHomeInlineReelWindow(withInboxButton = true)
        setActiveWindow(homeAfterDismissRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(homeAfterDismissInbox).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))

        // 2d. Classic Reels tab (no direct_tab) -> clicks Home tab, then follow-up clicks Inbox
        configureService(expiredSettings)
        val reelsTabRoot = makeNode(igPkg, viewId = "$igPkg:id/clips_viewer_view_pager", bounds = screenBounds)
        val reelsTabBar = makeNode(igPkg, viewId = "$igPkg:id/tab_bar", bounds = Rect(0, 1780, 1080, 1920))
        val classicHomeTab = makeNode(igPkg, viewId = "$igPkg:id/feed_tab", contentDesc = "Home", selected = false, clickable = true, bounds = Rect(0, 1780, 216, 1920))
        addChild(reelsTabBar, classicHomeTab)
        addChild(reelsTabBar, makeNode(igPkg, viewId = "$igPkg:id/clips_tab", contentDesc = "Reels", selected = true, clickable = true, bounds = Rect(648, 1780, 864, 1920)))
        addChild(reelsTabRoot, reelsTabBar)
        setActiveWindow(reelsTabRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(classicHomeTab).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))

        val (homeAfterReelsTabRoot, homeAfterReelsTabInbox) = buildHomeInlineReelWindow(withInboxButton = true)
        setActiveWindow(homeAfterReelsTabRoot)
        setField("lastFocusedBackActionElapsedMs", 0L)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(homeAfterReelsTabInbox).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))

        // 2e. Pushed Reel opened from Chat -> returns cleanly to Chat without forcing Messages tab switch
        configureService(expiredSettings)
        setField("lastInstagramSafeContext", InstagramSurfaceContext.CHAT_THREAD)
        val pushedFromChatRoot = makeNode(igPkg, viewId = "$igPkg:id/clips_viewer_view_pager", bounds = screenBounds)
        val chatBackBtn = makeNode(igPkg, viewId = "$igPkg:id/action_bar_button_back", contentDesc = "Back", clickable = true, bounds = Rect(0, 0, 120, 120))
        addChild(pushedFromChatRoot, chatBackBtn)
        setActiveWindow(pushedFromChatRoot)
        invokeEvaluateActiveWindow(igPkg)
        assertTrue(Shadows.shadowOf(chatBackBtn).performedActions.contains(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun configureService(
        settings: FocusedContentSettings,
        approvedChannels: List<FocusedYouTubeChannelEntity> = emptyList(),
        websites: List<FocusedWebsiteEntity> = emptyList()
    ) {
        val prefs = IslePrefsState().withFocusedSettings(settings)
        setField("latestPrefs", prefs)
        setField("latestFocusedChannels", approvedChannels)
        setField("latestFocusedWebsites", websites)
        setField("latestFocusedTargetPackages", FocusedContentRuleEngine.activeTargetPackages(settings))
        setField("currentForegroundPkg", null)
        setField("lastYouTubeActionElapsedMs", 0L)
        setField("lastFocusedBackActionElapsedMs", 0L)
        setField("consecutiveBackAttemptsForReason", 0)
        setField("lastFocusedReasonKey", "")
        setField("lastInstagramSafeContext", InstagramSurfaceContext.UNKNOWN)
        setField("pendingInstagramReturnMessagesUntilElapsedMs", 0L)
    }

    private fun invokeTimerExpiry(nowWall: Long, nowElapsed: Long) {
        val m = GuardAccessibilityService::class.java.getDeclaredMethod(
            "reconcileFocusedTimerClockShift",
            Long::class.javaPrimitiveType,
            Long::class.javaPrimitiveType
        )
        m.isAccessible = true
        m.invoke(service, nowWall, nowElapsed)
    }

    private fun invokeEvaluateActiveWindow(pkg: String) {
        val m = GuardAccessibilityService::class.java.getDeclaredMethod(
            "evaluateFocusedContentForActiveWindow",
            String::class.java,
            Boolean::class.javaPrimitiveType
        )
        m.isAccessible = true
        m.invoke(service, pkg, false)
    }

    private fun setField(name: String, value: Any?) {
        val f = GuardAccessibilityService::class.java.getDeclaredField(name)
        f.isAccessible = true
        f.set(service, value)
    }

    private fun setActiveWindow(root: AccessibilityNodeInfo) {
        val window = AccessibilityWindowInfo.obtain()
        val shadowWin = Shadows.shadowOf(window)
        shadowWin.setType(AccessibilityWindowInfo.TYPE_APPLICATION)
        shadowWin.setActive(true)
        shadowWin.setFocused(true)
        shadowWin.setRoot(root)
        Shadows.shadowOf(service).setWindows(listOf(window))
    }

    private fun makeNode(
        pkg: String,
        viewId: String? = null,
        text: String? = null,
        contentDesc: String? = null,
        visible: Boolean = true,
        clickable: Boolean = false,
        selected: Boolean = false,
        enabled: Boolean = true,
        bounds: Rect? = null
    ): AccessibilityNodeInfo {
        val node = AccessibilityNodeInfo.obtain()
        node.packageName = pkg
        if (viewId != null) node.viewIdResourceName = viewId
        if (text != null) node.text = text
        if (contentDesc != null) node.contentDescription = contentDesc
        node.isVisibleToUser = visible
        node.isClickable = clickable
        node.isSelected = selected
        node.isEnabled = enabled
        if (bounds != null) node.setBoundsInScreen(bounds)
        return node
    }

    private fun addChild(parent: AccessibilityNodeInfo, child: AccessibilityNodeInfo) {
        Shadows.shadowOf(parent).addChild(child)
    }
}
