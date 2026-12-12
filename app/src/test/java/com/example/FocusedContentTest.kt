package com.example

import android.app.Application
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyUsageEntity
import com.example.data.local.FocusedWebsiteEntity
import com.example.data.local.FocusedYouTubeChannelEntity
import com.example.data.local.IsleDatabase
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentRuleEngine
import com.example.domain.focused.FocusedContentSettings
import com.example.domain.focused.FocusedContentStatus
import com.example.domain.focused.FocusedContentStatusEvaluator
import com.example.domain.focused.PlatformInstallInfo
import com.example.domain.focused.RestrictionEnforcementAction
import com.example.domain.focused.SocialPlatform
import com.example.domain.focused.SupportedBrowserStatus
import com.example.domain.focused.SupportedBrowsers
import com.example.domain.focused.WebsiteListType
import com.example.domain.focused.WebsiteValidationError
import com.example.domain.focused.WebsiteValidationResult
import com.example.domain.focused.WebsiteValidator
import com.example.domain.focused.WindowInspectionSnapshot
import com.example.domain.focused.YouTubeChannelIdentity
import com.example.domain.focused.YouTubeChannelValidator
import com.example.domain.focused.YouTubeIdentifierType
import com.example.domain.focused.YouTubePipTransition
import com.example.domain.focused.YouTubePlaybackVerification
import com.example.domain.focused.YouTubeSessionState
import com.example.domain.focused.YouTubeSurfaceState
import com.example.domain.focused.YouTubeValidationError
import com.example.domain.focused.YouTubeValidationResult
import com.example.guard.FocusedContentBootReceiver
import com.example.guard.FocusedContentNodeExtractor
import org.robolectric.Shadows
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusedContentTest {

    private lateinit var app: Application
    private lateinit var db: IsleDatabase

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, IsleDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ---- 1. YouTube Channel Validator ----

    @Test
    fun youtubeValidator_acceptsHandlesUrlsAndChannelIds() {
        val handleRes = YouTubeChannelValidator.validate("@Veritasium")
        assertTrue(handleRes is YouTubeValidationResult.Valid)
        val handle = (handleRes as YouTubeValidationResult.Valid).channel
        assertEquals("@veritasium", handle.channelIdentifier)
        assertEquals(YouTubeIdentifierType.HANDLE, handle.identifierType)
        assertEquals("Veritasium", handle.displayName)

        val urlRes = YouTubeChannelValidator.validate(
            "https://www.youtube.com/@3blue1brown/videos",
            customDisplayName = "3Blue1Brown"
        )
        assertTrue(urlRes is YouTubeValidationResult.Valid)
        val urlChannel = (urlRes as YouTubeValidationResult.Valid).channel
        assertEquals("@3blue1brown", urlChannel.channelIdentifier)
        assertEquals("3Blue1Brown", urlChannel.displayName)

        val ucId = "UCYO_jab_esuFRV4b17AJtAw"
        val idRes = YouTubeChannelValidator.validate("youtube.com/channel/$ucId")
        assertTrue(idRes is YouTubeValidationResult.Valid)
        val idChannel = (idRes as YouTubeValidationResult.Valid).channel
        assertEquals(ucId, idChannel.channelIdentifier)
        assertEquals(YouTubeIdentifierType.CHANNEL_ID, idChannel.identifierType)

        val directIdRes = YouTubeChannelValidator.validate(ucId)
        assertTrue(directIdRes is YouTubeValidationResult.Valid)

        val customRes = YouTubeChannelValidator.validate("https://m.youtube.com/c/Kurzgesagt")
        assertTrue(customRes is YouTubeValidationResult.Valid)
        assertEquals("c/kurzgesagt", (customRes as YouTubeValidationResult.Valid).channel.channelIdentifier)
    }

    @Test
    fun youtubeValidator_rejectsInvalidVideoShortsAndDuplicates() {
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.EMPTY),
            YouTubeChannelValidator.validate("   ")
        )
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.VIDEO_OR_SHORTS_URL),
            YouTubeChannelValidator.validate("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.VIDEO_OR_SHORTS_URL),
            YouTubeChannelValidator.validate("https://youtube.com/shorts/abc123")
        )
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.VIDEO_OR_SHORTS_URL),
            YouTubeChannelValidator.validate("https://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.NOT_YOUTUBE_DOMAIN),
            YouTubeChannelValidator.validate("https://vimeo.com/channel")
        )
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.INVALID_FORMAT),
            YouTubeChannelValidator.validate("@a")
        )
        assertEquals(
            YouTubeValidationResult.Invalid(YouTubeValidationError.DUPLICATE),
            YouTubeChannelValidator.validate("@Veritasium", existingIdentifiers = setOf("@veritasium"))
        )
    }

    // ---- 2. Website Validator ----

    @Test
    fun websiteValidator_normalizesAndMatchesSubdomainsAccurately() {
        assertEquals("reddit.com", WebsiteValidator.normalizeHostOrNull("https://WWW.Reddit.com/r/kotlin?sort=top"))
        assertEquals("docs.google.com", WebsiteValidator.normalizeHostOrNull("http://docs.google.com:443/document"))
        assertNull(WebsiteValidator.normalizeHostOrNull("not a domain"))
        assertNull(WebsiteValidator.normalizeHostOrNull("localhost"))
        assertNull(WebsiteValidator.extractHostFromAddressBar("chrome://settings"))
        assertNull(WebsiteValidator.extractHostFromAddressBar("about:blank"))
        assertNull(WebsiteValidator.extractHostFromAddressBar("kotlin coroutines tutorial"))
        assertEquals("reddit.com", WebsiteValidator.extractHostFromAddressBar("m.reddit.com/r/androiddev"))

        assertTrue(WebsiteValidator.hostMatchesRule("reddit.com", "reddit.com"))
        assertTrue(WebsiteValidator.hostMatchesRule("old.reddit.com", "reddit.com"))
        assertFalse(WebsiteValidator.hostMatchesRule("notreddit.com", "reddit.com"))

        assertEquals(
            WebsiteValidationResult.Invalid(WebsiteValidationError.DUPLICATE),
            WebsiteValidator.validate("https://www.reddit.com", existingDomains = setOf("reddit.com"))
        )
    }

    // ---- 3. Status Evaluator (Honest Status Guarantees) ----

    @Test
    fun statusEvaluator_neverReportsActiveWithoutPermissionConnectionAndInstallation() {
        val fullyInstalledEnv = FocusedContentEnvironment(
            isAccessibilityEnabledInSettings = true,
            isAccessibilityServiceConnected = true,
            youtubeInstall = PlatformInstallInfo(FocusedContentEnvironment.YOUTUBE_PACKAGE, "YouTube", true, "19.0"),
            socialInstalls = SocialPlatform.entries.associateWith {
                PlatformInstallInfo(it.primaryPackage, it.displayName, true, "1.0")
            },
            supportedBrowsers = listOf(
                SupportedBrowserStatus(SupportedBrowsers.specs.first(), isInstalled = true, versionName = "128.0")
            )
        )
        val settingsAllOn = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            socialEnabled = true,
            instagramBlockReels = true,
            browserEnabled = true,
            browserMode = BrowserFilterMode.BLOCKLIST
        )
        val blockedSite = listOf(
            FocusedWebsiteEntity(id = 1, domain = "reddit.com", listType = WebsiteListType.BLOCKLIST.name)
        )

        // All granted, connected, installed -> ACTIVE
        assertEquals(FocusedContentStatus.ACTIVE, FocusedContentStatusEvaluator.youtubeStatus(settingsAllOn, fullyInstalledEnv))
        assertEquals(FocusedContentStatus.ACTIVE, FocusedContentStatusEvaluator.socialPlatformStatus(SocialPlatform.INSTAGRAM, settingsAllOn, fullyInstalledEnv))
        assertEquals(FocusedContentStatus.INACTIVE, FocusedContentStatusEvaluator.socialPlatformStatus(SocialPlatform.FACEBOOK, settingsAllOn, fullyInstalledEnv))
        assertEquals(FocusedContentStatus.ACTIVE, FocusedContentStatusEvaluator.browserStatus(settingsAllOn, blockedSite, fullyInstalledEnv))
        assertEquals(FocusedContentStatus.ACTIVE, FocusedContentStatusEvaluator.overallStatus(settingsAllOn, blockedSite, fullyInstalledEnv))

        // Permission revoked -> PERMISSION_REQUIRED (never ACTIVE)
        val noPermEnv = fullyInstalledEnv.copy(
            isAccessibilityEnabledInSettings = false,
            isAccessibilityServiceConnected = false
        )
        assertEquals(FocusedContentStatus.PERMISSION_REQUIRED, FocusedContentStatusEvaluator.youtubeStatus(settingsAllOn, noPermEnv))
        assertEquals(FocusedContentStatus.PERMISSION_REQUIRED, FocusedContentStatusEvaluator.overallStatus(settingsAllOn, blockedSite, noPermEnv))

        // Enabled in settings but service disconnected -> SERVICE_UNAVAILABLE (never ACTIVE)
        val disconnectedEnv = fullyInstalledEnv.copy(isAccessibilityServiceConnected = false)
        assertEquals(FocusedContentStatus.SERVICE_UNAVAILABLE, FocusedContentStatusEvaluator.youtubeStatus(settingsAllOn, disconnectedEnv))
        assertEquals(FocusedContentStatus.SERVICE_UNAVAILABLE, FocusedContentStatusEvaluator.overallStatus(settingsAllOn, blockedSite, disconnectedEnv))

        // Apps uninstalled -> UNSUPPORTED (never ACTIVE)
        val noneInstalledEnv = FocusedContentEnvironment(
            isAccessibilityEnabledInSettings = true,
            isAccessibilityServiceConnected = true
        )
        assertEquals(FocusedContentStatus.UNSUPPORTED, FocusedContentStatusEvaluator.youtubeStatus(settingsAllOn, noneInstalledEnv))
        assertEquals(FocusedContentStatus.UNSUPPORTED, FocusedContentStatusEvaluator.socialPlatformStatus(SocialPlatform.INSTAGRAM, settingsAllOn, noneInstalledEnv))
        assertEquals(FocusedContentStatus.UNSUPPORTED, FocusedContentStatusEvaluator.browserStatus(settingsAllOn, blockedSite, noneInstalledEnv))
        assertEquals(FocusedContentStatus.UNSUPPORTED, FocusedContentStatusEvaluator.overallStatus(settingsAllOn, blockedSite, noneInstalledEnv))
    }

    // ---- 4. Rule Engine Evaluation ----

    @Test
    fun ruleEngine_enforcesYoutubeShortsAndApprovedChannelsIndependently() {
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )

        val shortsSnapshot = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewIds = setOf("com.google.android.youtube:id/reel_watch_fragment_root")
        )
        val shortsSettings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeApprovedChannelsOnly = false
        )
        val shortsDecision = FocusedContentRuleEngine.evaluate(shortsSnapshot, shortsSettings, approved, emptyList())
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK, shortsDecision.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_SHORTS, shortsDecision.reasonKey)

        // Independent toggle: Shorts OFF, Approved Channels ON -> Shorts not blocked
        val approvedOnlySettings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = false,
            youtubeApprovedChannelsOnly = true
        )
        val shortsAllowedDecision = FocusedContentRuleEngine.evaluate(shortsSnapshot, approvedOnlySettings, approved, emptyList())
        assertEquals(RestrictionEnforcementAction.NONE, shortsAllowedDecision.action)

        // Approved channel allowed
        val approvedWatchSnapshot = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            isYouTubeWatchScreen = true,
            youtubeSurfaceState = YouTubeSurfaceState.WATCH_PLAYER,
            youtubeActiveWatchChannel = YouTubeChannelIdentity(
                exactDisplayName = "Veritasium",
                isFromActiveWatchOwner = true
            )
        )
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(approvedWatchSnapshot, approvedOnlySettings, approved, emptyList()).action
        )

        // Unapproved channel restricted via content-only playback dismissal (NEVER blanket app shield)
        val unapprovedWatchSnapshot = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            isYouTubeWatchScreen = true,
            youtubeSurfaceState = YouTubeSurfaceState.WATCH_PLAYER,
            youtubeActiveWatchChannel = YouTubeChannelIdentity(
                exactDisplayName = "Random Distraction Channel",
                isFromActiveWatchOwner = true
            )
        )
        val blockedChannel = FocusedContentRuleEngine.evaluate(unapprovedWatchSnapshot, approvedOnlySettings, approved, emptyList())
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK, blockedChannel.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL, blockedChannel.reasonKey)
    }

    @Test
    fun ruleEngine_enforcesSocialMediaFeedsWithoutInterferingWithNormalScreens() {
        val settings = FocusedContentSettings(
            socialEnabled = true,
            instagramBlockReels = true,
            facebookBlockReels = true,
            snapchatBlockSpotlight = true
        )

        // Instagram Reels blocked; normal DM screen untouched
        assertEquals(
            RestrictionEnforcementAction.NAVIGATE_BACK,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    viewIds = setOf("com.instagram.android:id/clips_viewer_view_pager")
                ),
                settings,
                emptyList(),
                emptyList()
            ).action
        )
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    viewIds = setOf("com.instagram.android:id/direct_thread_recycler_view")
                ),
                settings,
                emptyList(),
                emptyList()
            ).action
        )

        // Facebook Reels blocked
        assertEquals(
            RestrictionEnforcementAction.NAVIGATE_BACK,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.facebook.katana",
                    selectedTabDescriptions = setOf("Reels")
                ),
                settings,
                emptyList(),
                emptyList()
            ).action
        )

        // Snapchat Spotlight blocked; chat screen untouched
        assertEquals(
            RestrictionEnforcementAction.NAVIGATE_BACK,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.snapchat.android",
                    selectedTabDescriptions = setOf("Spotlight")
                ),
                settings,
                emptyList(),
                emptyList()
            ).action
        )
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.snapchat.android",
                    selectedTabDescriptions = setOf("Chat")
                ),
                settings,
                emptyList(),
                emptyList()
            ).action
        )
    }

    @Test
    fun ruleEngine_enforcesBrowserBlocklistAllowlistExceptionsAndFocusedOmnibarSkip() {
        val sites = listOf(
            FocusedWebsiteEntity(id = 1, domain = "google.com", listType = WebsiteListType.BLOCKLIST.name),
            FocusedWebsiteEntity(id = 2, domain = "docs.google.com", listType = WebsiteListType.ALLOWLIST.name),
            FocusedWebsiteEntity(id = 3, domain = "wikipedia.org", listType = WebsiteListType.ALLOWLIST.name)
        )

        val blocklistSettings = FocusedContentSettings(
            browserEnabled = true,
            browserMode = BrowserFilterMode.BLOCKLIST
        )
        // Blocked domain + subdomain
        assertEquals(
            RestrictionEnforcementAction.SHOW_SHIELD,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.android.chrome",
                    browserUrlBarText = "https://mail.google.com/mail"
                ),
                blocklistSettings,
                emptyList(),
                sites
            ).action
        )
        // Allowlist exception overrides blocklist
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.android.chrome",
                    browserUrlBarText = "https://docs.google.com/document/d/123"
                ),
                blocklistSettings,
                emptyList(),
                sites
            ).action
        )
        // Focused omnibar never interrupts typing
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "com.android.chrome",
                    browserUrlBarText = "google.com",
                    isBrowserUrlBarFocused = true
                ),
                blocklistSettings,
                emptyList(),
                sites
            ).action
        )

        val allowlistSettings = FocusedContentSettings(
            browserEnabled = true,
            browserMode = BrowserFilterMode.ALLOWLIST
        )
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "org.mozilla.firefox",
                    browserUrlBarText = "en.wikipedia.org/wiki/Kotlin"
                ),
                allowlistSettings,
                emptyList(),
                sites
            ).action
        )
        assertEquals(
            RestrictionEnforcementAction.SHOW_SHIELD,
            FocusedContentRuleEngine.evaluate(
                WindowInspectionSnapshot(
                    packageName = "org.mozilla.firefox",
                    browserUrlBarText = "news.ycombinator.com"
                ),
                allowlistSettings,
                emptyList(),
                sites
            ).action
        )

        // Active target packages empty when nothing enabled
        assertTrue(FocusedContentRuleEngine.activeTargetPackages(FocusedContentSettings()).isEmpty())
        assertTrue("com.android.chrome" in FocusedContentRuleEngine.activeTargetPackages(allowlistSettings))
    }

    // ---- 5. Room Persistence & v9 -> v10 Migration ----

    @Test
    fun roomDao_persistsEditsAndDeletesFocusedChannelsAndWebsites() = runBlocking {
        val dao = db.isleDao()

        val chId = dao.upsertFocusedYoutubeChannel(
            FocusedYouTubeChannelEntity(
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )
        assertTrue(chId > 0L)
        assertEquals(1, dao.getFocusedYoutubeChannelsSnapshot().size)

        val siteId = dao.upsertFocusedWebsite(
            FocusedWebsiteEntity(
                domain = "reddit.com",
                listType = WebsiteListType.BLOCKLIST.name
            )
        )
        assertTrue(siteId > 0L)
        assertEquals("reddit.com", dao.getFocusedWebsitesSnapshot().single().domain)

        // Edit existing website domain cleanly
        dao.upsertFocusedWebsite(
            FocusedWebsiteEntity(
                id = siteId,
                domain = "old.reddit.com",
                listType = WebsiteListType.BLOCKLIST.name
            )
        )
        val afterEdit = dao.getFocusedWebsitesSnapshot()
        assertEquals(1, afterEdit.size)
        assertEquals("old.reddit.com", afterEdit.single().domain)

        dao.deleteFocusedYoutubeChannelById(chId)
        dao.deleteFocusedWebsiteById(siteId)
        assertTrue(dao.getFocusedYoutubeChannelsSnapshot().isEmpty())
        assertTrue(dao.getFocusedWebsitesSnapshot().isEmpty())
    }

    @Test
    fun roomMigration_9to10_createsFocusedTablesAndPreservesExistingData() = runBlocking {
        val dbFile = File(app.cacheDir, "focused_migration_9_10_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_usage` (
                `dateIso` TEXT NOT NULL, `screenTimeMinutes` INTEGER NOT NULL,
                `goalMinutes` INTEGER NOT NULL, `energyRemaining` INTEGER NOT NULL,
                `coinsEarned` INTEGER NOT NULL, `isUnderGoal` INTEGER NOT NULL,
                `isVacation` INTEGER NOT NULL, `isFinalized` INTEGER NOT NULL,
                `topAppsSummary` TEXT NOT NULL, PRIMARY KEY(`dateIso`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `excluded_apps` (
                `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL, PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `app_limits` (
                `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL,
                `limitMinutes` INTEGER NOT NULL, PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `blocked_apps` (
                `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL, PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `placed_pieces` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `itemId` TEXT NOT NULL,
                `layer` TEXT NOT NULL, `gx` INTEGER NOT NULL, `gy` INTEGER NOT NULL,
                `footprintW` INTEGER NOT NULL, `footprintH` INTEGER NOT NULL,
                `flipped` INTEGER NOT NULL, `isStarter` INTEGER NOT NULL, `coinCostPaid` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_placed_pieces_gx_gy_layer` ON `placed_pieces` (`gx`, `gy`, `layer`)"
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `planned_blocks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL,
                `dateIso` TEXT NOT NULL, `startMinutesOfDay` INTEGER NOT NULL,
                `durationMinutes` INTEGER NOT NULL, `categoryName` TEXT NOT NULL, `completedDatesCsv` TEXT NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `focus_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionName` TEXT NOT NULL,
                `dateIso` TEXT NOT NULL, `startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER NOT NULL,
                `plannedSeconds` INTEGER NOT NULL, `durationSeconds` INTEGER NOT NULL, `completed` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_dateIso` ON `focus_sessions` (`dateIso`)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_focus_sessions_endedAtMs` ON `focus_sessions` (`endedAtMs`)")
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_thoughts` (
                `dateIso` TEXT NOT NULL, `content` TEXT NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`dateIso`)
            )
            """.trimIndent()
        )
        sqlite.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `user_notes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `content` TEXT NOT NULL,
                `photoPathsEncoded` TEXT NOT NULL, `timeMinutesOfDay` INTEGER NOT NULL, `dateIso` TEXT NOT NULL,
                `createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_user_notes_createdAtMs` ON `user_notes` (`createdAtMs`)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_user_notes_dateIso` ON `user_notes` (`dateIso`)")
        sqlite.execSQL(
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
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_notifications_type` ON `custom_notifications` (`type`)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_notifications_isEnabled` ON `custom_notifications` (`isEnabled`)")
        sqlite.execSQL(
            "INSERT INTO `daily_usage` VALUES ('2026-05-01', 64, 180, 60, 20, 1, 0, 1, 'Docs|30')"
        )
        sqlite.version = 9
        sqlite.close()

        val migrated = Room.databaseBuilder(app, IsleDatabase::class.java, dbFile.absolutePath)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .addMigrations(IsleDatabase.MIGRATION_9_10)
            .allowMainThreadQueries()
            .build()

        try {
            val dao = migrated.isleDao()
            val preserved: DailyUsageEntity? = dao.getDay("2026-05-01")
            assertNotNull(preserved)
            assertEquals(64, preserved?.screenTimeMinutes)

            val savedSite = dao.upsertFocusedWebsite(
                FocusedWebsiteEntity(domain = "x.com", listType = WebsiteListType.BLOCKLIST.name)
            )
            assertTrue(savedSite > 0L)
            assertEquals(1, dao.getFocusedWebsitesSnapshot().size)
        } finally {
            migrated.close()
            dbFile.delete()
        }
    }

    // ---- 6. Boot Receiver Resilience ----

    @Test
    fun bootReceiver_handlesBootAndPackageReplacedWithoutCrashing() {
        val receiver = FocusedContentBootReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        receiver.onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        receiver.onReceive(app, Intent("com.example.UNRELATED_ACTION"))
    }

    // ---- 7. YouTube Focus Bug-Fix Verification (All 7 Required Scenarios) ----

    @Test
    fun youtubeFocus_scenario1_approvedChannelAndNormalBrowsingAlwaysAllowed() {
        val ucId = "UCYO_jab_esuFRV4b17AJtAw"
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = ucId,
                identifierType = YouTubeIdentifierType.CHANNEL_ID.name,
                displayName = "3Blue1Brown",
                channelUrl = "https://www.youtube.com/channel/$ucId"
            ),
            FocusedYouTubeChannelEntity(
                id = 2,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )
        val settings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeApprovedChannelsOnly = true
        )

        // Home/Search/Channel browse page with subscribe_button & feed channel_name must stay BROWSE and ALLOWED.
        val browseRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/results")
        val subscribeBtn = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/subscribe_button", text = "Subscribe")
        val feedChannel = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/channel_name", text = "Unapproved Creator")
        addChild(browseRoot, subscribeBtn)
        addChild(browseRoot, feedChannel)

        val browseSnap = FocusedContentNodeExtractor.extract(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            rootNode = browseRoot,
            inspectYouTubeChannels = true
        )
        assertNotNull(browseSnap)
        assertEquals(YouTubeSurfaceState.BROWSE, browseSnap!!.youtubeSurfaceState)
        val browseOutcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = browseSnap,
            settings = settings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(),
            nowElapsedMs = 1_000L
        )
        assertEquals(RestrictionEnforcementAction.NONE, browseOutcome.decision.action)

        // Approved channel by stable UC ID -> ALLOWED
        val byId = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = WindowInspectionSnapshot(
                packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
                youtubeSurfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                isYouTubeWatchScreen = true,
                youtubeActiveWatchChannel = YouTubeChannelIdentity(
                    channelId = ucId,
                    exactDisplayName = "3Blue1Brown",
                    isFromActiveWatchOwner = true
                ),
                youtubeActiveVideoSignature = "Linear Algebra|3Blue1Brown"
            ),
            settings = settings,
            approvedChannels = approved,
            previousState = browseOutcome.updatedState,
            nowElapsedMs = 2_000L
        )
        assertEquals(RestrictionEnforcementAction.NONE, byId.decision.action)
        assertEquals(YouTubePlaybackVerification.APPROVED, byId.updatedState.verification)
        assertEquals(ucId, byId.updatedState.matchedApprovedIdentifier)

        // Approved channel by @handle -> ALLOWED
        val byHandle = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = WindowInspectionSnapshot(
                packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
                youtubeSurfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                isYouTubeWatchScreen = true,
                youtubeActiveWatchChannel = YouTubeChannelIdentity(
                    handle = "@Veritasium",
                    exactDisplayName = "Veritasium",
                    isFromActiveWatchOwner = true
                ),
                youtubeActiveVideoSignature = "Why Gravity Is Not A Force|Veritasium"
            ),
            settings = settings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(),
            nowElapsedMs = 3_000L
        )
        assertEquals(RestrictionEnforcementAction.NONE, byHandle.decision.action)
        assertEquals(YouTubePlaybackVerification.APPROVED, byHandle.updatedState.verification)
    }

    @Test
    fun youtubeFocus_scenario2_unapprovedChannelIgnoresRecommendationsAndVideoTitles() {
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )
        val settings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = false,
            youtubeApprovedChannelsOnly = true
        )

        // Watch tree where:
        // - Video TITLE mentions "Veritasium" (must NEVER approve!)
        // - Active watch owner is "Random Gaming" (unapproved)
        // - Recommended / Up-Next container has an approved card "Veritasium" (must NEVER approve!)
        val root = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_while_layout")
        val player = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/watch_player",
            bounds = Rect(0, 0, 1080, 620)
        )
        val titleNode = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/watch_metadata_title",
            text = "Reacting to Veritasium latest video!"
        )
        val ownerNode = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/watch_metadata_channel_name",
            text = "Random Gaming",
            bounds = Rect(24, 720, 480, 790)
        )
        val relatedContainer = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/next_gen_watch_related"
        )
        val recommendedApprovedOwner = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/watch_metadata_channel_name",
            text = "Veritasium",
            bounds = Rect(24, 1200, 400, 1260)
        )
        addChild(relatedContainer, recommendedApprovedOwner)
        addChild(root, player)
        addChild(root, titleNode)
        addChild(root, ownerNode)
        addChild(root, relatedContainer)

        val snapshot = FocusedContentNodeExtractor.extract(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            rootNode = root,
            inspectYouTubeChannels = true
        )
        assertNotNull(snapshot)
        assertEquals(YouTubeSurfaceState.WATCH_PLAYER, snapshot!!.youtubeSurfaceState)
        assertEquals("Random Gaming", snapshot.youtubeActiveWatchChannel?.exactDisplayName)

        val outcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = snapshot,
            settings = settings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(),
            nowElapsedMs = 5_000L
        )
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK, outcome.decision.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL, outcome.decision.reasonKey)
        assertEquals(YouTubePlaybackVerification.RESTRICTED_UNAPPROVED, outcome.updatedState.verification)
    }

    @Test
    fun youtubeFocus_scenario3_similarChannelNamesAndMismatchedIdsNeverFalseMatch() {
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "UCAAAAAAAAAAAAAAAAAAAAAA",
                identifierType = YouTubeIdentifierType.CHANNEL_ID.name,
                displayName = "Tech Daily",
                channelUrl = "https://www.youtube.com/channel/UCAAAAAAAAAAAAAAAAAAAAAA"
            )
        )

        // Exact display name matches when ID/handle absent
        assertNotNull(
            FocusedContentRuleEngine.matchApprovedChannel(
                YouTubeChannelIdentity(exactDisplayName = "Tech Daily", isFromActiveWatchOwner = true),
                approved
            )
        )
        // Extra whitespace normalized, exact word boundaries preserved
        assertNotNull(
            FocusedContentRuleEngine.matchApprovedChannel(
                YouTubeChannelIdentity(exactDisplayName = "  tech   daily ", isFromActiveWatchOwner = true),
                approved
            )
        )
        // Similar names MUST NOT match (zero partial-string / collapsed-space matching!)
        assertNull(
            FocusedContentRuleEngine.matchApprovedChannel(
                YouTubeChannelIdentity(exactDisplayName = "TechDaily", isFromActiveWatchOwner = true),
                approved
            )
        )
        assertNull(
            FocusedContentRuleEngine.matchApprovedChannel(
                YouTubeChannelIdentity(exactDisplayName = "Tech Daily Clips", isFromActiveWatchOwner = true),
                approved
            )
        )
        assertNull(
            FocusedContentRuleEngine.matchApprovedChannel(
                YouTubeChannelIdentity(exactDisplayName = "Tech", isFromActiveWatchOwner = true),
                approved
            )
        )
        // Different stable UC ID MUST reject even if display name is identical!
        assertNull(
            FocusedContentRuleEngine.matchApprovedChannel(
                YouTubeChannelIdentity(
                    channelId = "UCBBBBBBBBBBBBBBBBBBBBBB",
                    exactDisplayName = "Tech Daily",
                    isFromActiveWatchOwner = true
                ),
                approved
            )
        )
    }

    @Test
    fun youtubeFocus_scenario4_missingOrIncompleteIdentityFailsClosedAndIgnoresStaleNodes() {
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )
        val settings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = false,
            youtubeApprovedChannelsOnly = true
        )

        // Watch player with ONLY an invisible/stale owner node (isVisibleToUser = false)
        val root = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_while_layout")
        val player = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/watch_player",
            bounds = Rect(0, 0, 1080, 620)
        )
        val staleHiddenOwner = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/watch_metadata_channel_name",
            text = "Veritasium",
            visible = false
        )
        addChild(root, player)
        addChild(root, staleHiddenOwner)

        val snap = FocusedContentNodeExtractor.extract(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            rootNode = root,
            inspectYouTubeChannels = true
        )
        assertNotNull(snap)
        assertEquals(YouTubeSurfaceState.WATCH_PLAYER, snap!!.youtubeSurfaceState)
        assertNull(snap.youtubeActiveWatchChannel)

        // First frame inside settle window -> schedules metadata recheck
        val t0 = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = snap,
            settings = settings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(),
            nowElapsedMs = 10_000L
        )
        assertEquals(RestrictionEnforcementAction.NONE, t0.decision.action)
        assertTrue(t0.needsMetadataRecheck)

        // After settle window expires with still-missing identity -> FAILS CLOSED (never assumes approved!)
        val tAfterSettle = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = snap,
            settings = settings,
            approvedChannels = approved,
            previousState = t0.updatedState,
            nowElapsedMs = 10_000L + FocusedContentRuleEngine.WATCH_METADATA_SETTLE_MS + 50L
        )
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK, tAfterSettle.decision.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_UNVERIFIED_CHANNEL, tAfterSettle.decision.reasonKey)
        assertEquals(YouTubePlaybackVerification.RESTRICTED_UNVERIFIED, tAfterSettle.updatedState.verification)
    }

    @Test
    fun youtubeFocus_scenario5_and_6_pipEntryExitTransitionsAndAppIsolation() {
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )
        val settings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeApprovedChannelsOnly = true
        )

        // 5A. Approved video entering PiP -> ENTERED_PIP and ALLOWED
        val approvedWatchState = YouTubeSessionState(
            surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
            verification = YouTubePlaybackVerification.APPROVED,
            matchedApprovedIdentifier = "@veritasium",
            lastWatchVideoSignature = "Video A|Veritasium",
            lastVerifiedElapsedMs = 5_000L,
            isInPip = false
        )
        val pipSnap = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            youtubeSurfaceState = YouTubeSurfaceState.PIP,
            isYouTubeInPip = true
        )
        val approvedPip = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = pipSnap,
            settings = settings,
            approvedChannels = approved,
            previousState = approvedWatchState,
            nowElapsedMs = 6_000L
        )
        assertEquals(YouTubePipTransition.ENTERED_PIP, approvedPip.pipTransition)
        assertEquals(RestrictionEnforcementAction.NONE, approvedPip.decision.action)
        assertTrue(approvedPip.updatedState.isInPip)

        // 5B. Unapproved video entering PiP -> ENTERED_PIP and RESTRICT_YOUTUBE_PIP
        val unapprovedWatchState = YouTubeSessionState(
            surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
            verification = YouTubePlaybackVerification.RESTRICTED_UNAPPROVED,
            matchedApprovedIdentifier = null,
            lastWatchVideoSignature = "Video B|Random",
            lastVerifiedElapsedMs = 7_000L,
            isInPip = false
        )
        val restrictedPip = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = pipSnap,
            settings = settings,
            approvedChannels = approved,
            previousState = unapprovedWatchState,
            nowElapsedMs = 8_000L
        )
        assertEquals(YouTubePipTransition.ENTERED_PIP, restrictedPip.pipTransition)
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PIP, restrictedPip.decision.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_PIP, restrictedPip.decision.reasonKey)
        assertTrue(restrictedPip.updatedState.isInPip)

        // 5C. Unrelated app's PiP window (e.g. Google Maps) MUST NEVER be touched by tryDismissYouTubePipWindow!
        val mapsPipRoot = makeNode(
            pkg = "com.google.android.apps.maps",
            viewId = "com.google.android.apps.maps:id/close_button",
            contentDesc = "Close",
            clickable = true
        )
        assertFalse(FocusedContentNodeExtractor.tryDismissYouTubePipWindow(mapsPipRoot))

        // 6. Leaving PiP back to YouTube Browse -> LEFT_PIP transition and clean non-PiP state
        val browseSnap = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            youtubeSurfaceState = YouTubeSurfaceState.BROWSE,
            isYouTubeInPip = false
        )
        val leftPip = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = browseSnap,
            settings = settings,
            approvedChannels = approved,
            previousState = restrictedPip.updatedState,
            nowElapsedMs = 9_000L
        )
        assertEquals(YouTubePipTransition.LEFT_PIP, leftPip.pipTransition)
        assertFalse(leftPip.updatedState.isInPip)
        assertEquals(YouTubeSurfaceState.BROWSE, leftPip.updatedState.surfaceState)
        assertEquals(RestrictionEnforcementAction.NONE, leftPip.decision.action)
    }

    @Test
    fun youtubeFocus_scenario7_persistsAcrossRestartAndNeverAssumesUnverifiedPipApproved() = runBlocking {
        val dbFile = File(app.cacheDir, "focused_restart_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val firstDb = Room.databaseBuilder(app, IsleDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            firstDb.isleDao().upsertFocusedYoutubeChannel(
                FocusedYouTubeChannelEntity(
                    channelIdentifier = "@3blue1brown",
                    identifierType = YouTubeIdentifierType.HANDLE.name,
                    displayName = "3Blue1Brown",
                    channelUrl = "https://www.youtube.com/@3blue1brown"
                )
            )
        } finally {
            firstDb.close()
        }

        // Simulate Build restarting and reopening persisted Room database + fresh in-memory YouTubeSessionState
        val reopenedDb = Room.databaseBuilder(app, IsleDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            val reloadedChannels = reopenedDb.isleDao().getFocusedYoutubeChannelsSnapshot()
            assertEquals(1, reloadedChannels.size)
            assertEquals("@3blue1brown", reloadedChannels.single().channelIdentifier)

            val settings = FocusedContentSettings(
                youtubeEnabled = true,
                youtubeBlockShorts = true,
                youtubeApprovedChannelsOnly = true
            )
            // After restart, fresh session state must NOT assume an already-running unverified PiP window is approved!
            val pipAfterRestart = FocusedContentRuleEngine.evaluateYouTube(
                snapshot = WindowInspectionSnapshot(
                    packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
                    youtubeSurfaceState = YouTubeSurfaceState.PIP,
                    isYouTubeInPip = true
                ),
                settings = settings,
                approvedChannels = reloadedChannels,
                previousState = YouTubeSessionState(),
                nowElapsedMs = 1_000L
            )
            assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PIP, pipAfterRestart.decision.action)
            assertEquals(YouTubePlaybackVerification.RESTRICTED_UNVERIFIED, pipAfterRestart.updatedState.verification)
        } finally {
            reopenedDb.close()
            dbFile.delete()
        }
    }

    private fun makeNode(
        pkg: String,
        viewId: String? = null,
        text: String? = null,
        contentDesc: String? = null,
        visible: Boolean = true,
        clickable: Boolean = false,
        bounds: Rect? = null
    ): AccessibilityNodeInfo {
        val node = AccessibilityNodeInfo.obtain()
        node.packageName = pkg
        if (viewId != null) node.viewIdResourceName = viewId
        if (text != null) node.text = text
        if (contentDesc != null) node.contentDescription = contentDesc
        node.isVisibleToUser = visible
        node.isClickable = clickable
        if (bounds != null) node.setBoundsInScreen(bounds)
        return node
    }

    private fun addChild(parent: AccessibilityNodeInfo, child: AccessibilityNodeInfo) {
        Shadows.shadowOf(parent).addChild(child)
    }
}
