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
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.local.IslePreferences
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedCategoryTimerPhase
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentRuleEngine
import com.example.domain.focused.FocusedContentSettings
import com.example.domain.focused.FocusedContentStatus
import com.example.domain.focused.FocusedContentStatusEvaluator
import com.example.domain.focused.FocusedTimerController
import com.example.domain.focused.InstagramSurfaceContext
import com.example.domain.focused.PlatformInstallInfo
import com.example.domain.focused.RestrictionEnforcementAction
import com.example.domain.focused.SnapchatSurfaceContext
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

        // Instagram Reels silently switches in-app; normal DM screen untouched
        assertEquals(
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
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

        // Facebook Reels silently switches in-app
        assertEquals(
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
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

        // Snapchat Spotlight silently switches in-app; chat screen untouched
        assertEquals(
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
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
        // Blocked domain + subdomain -> silent in-app navigation away (no shield/overlay)
        assertEquals(
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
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
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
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
            .addMigrations(IsleDatabase.MIGRATION_9_10, IsleDatabase.MIGRATION_10_11)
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

    // ---- 8. Watch-Triggered Allowance Timers (Max 3 Hours = 180 Minutes) ----

    @Test
    fun categoryTimers_clampedToThreeHours_autoActivateOnWatch_allowDuringWindow_thenEnforceAfterExpiry(): Unit = runBlocking {
        assertEquals(180, FocusedContentSettings.MAX_CATEGORY_TIMER_MINUTES)
        assertEquals(180, FocusedContentSettings.clampTimerMinutes(240))
        assertEquals(180, FocusedContentSettings.clampTimerMinutes(180))
        assertEquals(45, FocusedContentSettings.clampTimerMinutes(45))
        assertEquals(0, FocusedContentSettings.clampTimerMinutes(-10))

        val dsFile = File(app.cacheDir, "focused_timers_${System.nanoTime()}.preferences_pb")
        val prefs = IslePreferences(
            context = app,
            dataStore = PreferenceDataStoreFactory.create(produceFile = { dsFile })
        )
        val t0 = 1_700_000_000_000L

        // Configure distinct timers per category (including an over-cap 250m value that must clamp to 180m)
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.YOUTUBE, 30, nowWallMs = t0)
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.SOCIAL, 250, nowWallMs = t0) // clamps to 180m (3h)
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.BROWSER, 0, nowWallMs = t0) // no timer -> immediate enforce

        // Enable all 3 categories at t0
        prefs.setFocusedYoutubeEnabled(true, nowWallMs = t0)
        prefs.setFocusedSocialEnabled(true, nowWallMs = t0)
        prefs.setFocusedBrowserEnabled(true, nowWallMs = t0)

        // Enabling does NOT start counting down yet — YouTube & Social are ARMED, Browser (0m) is OFF (enforces immediately)
        val snapArmed = prefs.getSnapshot().focusedContentSettings
        assertTrue(snapArmed.youtubeEnabled)
        assertTrue(snapArmed.socialEnabled)
        assertTrue(snapArmed.browserEnabled)
        assertEquals(30, snapArmed.youtubeTimerMinutes)
        assertEquals(180, snapArmed.socialTimerMinutes)
        assertEquals(0, snapArmed.browserTimerMinutes)
        assertEquals(0L, snapArmed.youtubeEndAtMs)
        assertEquals(0L, snapArmed.socialEndAtMs)
        assertEquals(0L, snapArmed.browserEndAtMs)
        assertEquals(FocusedCategoryTimerPhase.ARMED, snapArmed.timerPhaseAt(FocusedContentCategory.YOUTUBE, t0))
        assertEquals(FocusedCategoryTimerPhase.ARMED, snapArmed.timerPhaseAt(FocusedContentCategory.SOCIAL, t0))
        assertEquals(FocusedCategoryTimerPhase.OFF, snapArmed.timerPhaseAt(FocusedContentCategory.BROWSER, t0))
        assertNull(snapArmed.nextExpirationAtMs(t0))
        assertFalse(snapArmed.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t0))
        assertFalse(snapArmed.shouldEnforceRestrictionAt(FocusedContentCategory.SOCIAL, t0))
        assertTrue(snapArmed.shouldEnforceRestrictionAt(FocusedContentCategory.BROWSER, t0))

        // User starts watching YouTube Shorts at t1 = t0 + 10m -> YouTube timer auto-activates!
        val t1 = t0 + 10 * 60_000L
        val ytEndAt = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t1)
        assertEquals(t1 + 30 * 60_000L, ytEndAt)
        // Re-triggering while RUNNING must be a no-op and preserve the original deadline
        assertEquals(0L, prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t1 + 60_000L))

        val snapYtRunning = prefs.getSnapshot().focusedContentSettings
        assertEquals(FocusedCategoryTimerPhase.RUNNING, snapYtRunning.timerPhaseAt(FocusedContentCategory.YOUTUBE, t1 + 5 * 60_000L))
        assertTrue(snapYtRunning.isAllowanceActiveAt(FocusedContentCategory.YOUTUBE, t1 + 5 * 60_000L))
        assertFalse(snapYtRunning.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t1 + 5 * 60_000L))
        // Social has NOT been watched yet -> still ARMED!
        assertEquals(FocusedCategoryTimerPhase.ARMED, snapYtRunning.timerPhaseAt(FocusedContentCategory.SOCIAL, t1 + 5 * 60_000L))
        assertEquals(ytEndAt, snapYtRunning.nextExpirationAtMs(t1 + 5 * 60_000L))

        // User starts watching Instagram Reels at t2 = t1 + 5m -> Social 3h timer auto-activates!
        val t2 = t1 + 5 * 60_000L
        val socialEndAt = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.SOCIAL, nowWallMs = t2)
        assertEquals(t2 + 180 * 60_000L, socialEndAt)

        // At t3 = t1 + 31m: YouTube allowance has run out -> Focused Content STAYS ENABLED & ENFORCES!
        // Social (3h) is still RUNNING and allowing Reels.
        val t3 = t1 + 31 * 60_000L
        val snapBeforeExpire = prefs.getSnapshot().focusedContentSettings
        val effectiveAtT3 = snapBeforeExpire.effectiveAt(t3)
        assertTrue(effectiveAtT3.youtubeEnabled)
        assertEquals(0L, effectiveAtT3.youtubeEndAtMs)
        assertTrue(effectiveAtT3.youtubeTimerExhausted)
        assertEquals(FocusedCategoryTimerPhase.EXHAUSTED, effectiveAtT3.timerPhaseAt(FocusedContentCategory.YOUTUBE, t3))
        assertTrue(effectiveAtT3.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t3))
        assertTrue(effectiveAtT3.socialEnabled)
        assertEquals(FocusedCategoryTimerPhase.RUNNING, effectiveAtT3.timerPhaseAt(FocusedContentCategory.SOCIAL, t3))
        assertFalse(effectiveAtT3.shouldEnforceRestrictionAt(FocusedContentCategory.SOCIAL, t3))

        // Persisted expiry marks YouTube EXHAUSTED without turning YouTube Focus off
        assertTrue(prefs.expireElapsedFocusedTimers(nowWallMs = t3))
        val snapAfterT3 = prefs.getSnapshot().focusedContentSettings
        assertTrue(snapAfterT3.youtubeEnabled)
        assertEquals(0L, snapAfterT3.youtubeEndAtMs)
        assertTrue(snapAfterT3.youtubeTimerExhausted)
        assertEquals(30, snapAfterT3.youtubeTimerMinutes)
        assertTrue(snapAfterT3.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t3))
        // Once exhausted, watching again must NOT restart the timer!
        assertEquals(0L, prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t3 + 60_000L))

        // Re-selecting a timer preset or toggling off & back on re-arms the timer cleanly
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.YOUTUBE, 15, nowWallMs = t3 + 60_000L)
        val snapRearmed = prefs.getSnapshot().focusedContentSettings
        assertTrue(snapRearmed.youtubeEnabled)
        assertEquals(15, snapRearmed.youtubeTimerMinutes)
        assertEquals(0L, snapRearmed.youtubeEndAtMs)
        assertFalse(snapRearmed.youtubeTimerExhausted)
        assertEquals(FocusedCategoryTimerPhase.ARMED, snapRearmed.timerPhaseAt(FocusedContentCategory.YOUTUBE, t3 + 60_000L))

        // Manual disable clears active endAtMs and exhausted state immediately
        prefs.setFocusedSocialEnabled(false, nowWallMs = t3 + 60_000L)
        val snapSocialOff = prefs.getSnapshot().focusedContentSettings
        assertFalse(snapSocialOff.socialEnabled)
        assertEquals(0L, snapSocialOff.socialEndAtMs)
        assertFalse(snapSocialOff.socialTimerExhausted)

        dsFile.delete()
        Unit
    }

    @Test
    fun categoryTimers_onlyCountWhileWatching_autoPauseWhenStopped_resumeAcrossSessions_thenEnforce(): Unit = runBlocking {
        val dsFile = File(app.cacheDir, "focused_timers_pause_resume_${System.nanoTime()}.preferences_pb")
        val prefs = IslePreferences(
            context = app,
            dataStore = PreferenceDataStoreFactory.create(produceFile = { dsFile })
        )
        val t0 = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 10, 0, 0)

        // Configure a 10-minute watch allowance for YouTube & Social and enable both.
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.YOUTUBE, 10, nowWallMs = t0)
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.SOCIAL, 10, nowWallMs = t0)
        prefs.setFocusedYoutubeEnabled(true, nowWallMs = t0)
        prefs.setFocusedSocialEnabled(true, nowWallMs = t0)

        // 1. User opens YouTube Shorts at t1 -> starts counting down from full 10m (600_000ms).
        val t1 = t0 + 5 * 60_000L
        val end1 = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t1)
        assertEquals(t1 + 10 * 60_000L, end1)

        // 2. User watches Shorts for 3 minutes, then switches to YouTube Home / leaves YouTube at t2 -> auto-pauses with 7m left!
        val t2 = t1 + 3 * 60_000L
        assertTrue(prefs.pauseFocusedCategoryTimerIfRunning(FocusedContentCategory.YOUTUBE, nowWallMs = t2))
        val snapPaused1 = prefs.getSnapshot().focusedContentSettings
        assertEquals(FocusedCategoryTimerPhase.PAUSED, snapPaused1.timerPhaseAt(FocusedContentCategory.YOUTUBE, t2))
        assertEquals(7 * 60_000L, snapPaused1.youtubeRemainingMs)
        assertEquals(0L, snapPaused1.youtubeEndAtMs)
        assertFalse(snapPaused1.youtubeTimerExhausted)
        assertFalse(snapPaused1.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t2))
        assertTrue(snapPaused1.shouldAutoStartTimerAt(FocusedContentCategory.YOUTUBE, t2))

        // 3. Two FULL HOURS pass while user is NOT watching Shorts (t3 = t2 + 120m):
        //    Remaining time MUST still be exactly 7 minutes, NOT expired!
        val t3 = t2 + 120 * 60_000L
        assertEquals(FocusedCategoryTimerPhase.PAUSED, snapPaused1.timerPhaseAt(FocusedContentCategory.YOUTUBE, t3))
        assertEquals(7 * 60_000L, snapPaused1.remainingMillisFor(FocusedContentCategory.YOUTUBE, t3))
        assertFalse(snapPaused1.hasAnyExpiredTimerAt(t3))
        assertFalse(prefs.expireElapsedFocusedTimers(nowWallMs = t3))

        // 4. User returns to YouTube Shorts at t3 -> resumes automatically from the saved 7 minutes!
        val end2 = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t3)
        assertEquals(t3 + 7 * 60_000L, end2)
        val snapResumed = prefs.getSnapshot().focusedContentSettings
        assertEquals(FocusedCategoryTimerPhase.RUNNING, snapResumed.timerPhaseAt(FocusedContentCategory.YOUTUBE, t3 + 60_000L))
        assertEquals(6 * 60_000L, snapResumed.remainingMillisFor(FocusedContentCategory.YOUTUBE, t3 + 60_000L))
        assertFalse(snapResumed.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t3 + 60_000L))

        // 5. User watches 5 more minutes (8m total watched) and locks screen at t4 -> pauseAllRunningFocusedTimers saves 2m!
        val t4 = t3 + 5 * 60_000L
        assertTrue(prefs.pauseAllRunningFocusedTimers(nowWallMs = t4))
        val snapPaused2 = prefs.getSnapshot().focusedContentSettings
        assertEquals(FocusedCategoryTimerPhase.PAUSED, snapPaused2.timerPhaseAt(FocusedContentCategory.YOUTUBE, t4))
        assertEquals(2 * 60_000L, snapPaused2.youtubeRemainingMs)
        assertEquals(FocusedCategoryTimerPhase.ARMED, snapPaused2.timerPhaseAt(FocusedContentCategory.SOCIAL, t4))

        // 6. User watches Shorts again at t5 (30m later) -> resumes with final 2m remaining.
        val t5 = t4 + 30 * 60_000L
        val end3 = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t5)
        assertEquals(t5 + 2 * 60_000L, end3)

        // 7. At t6 = t5 + 2m (10m total watch time reached): timer expires -> EXHAUSTED -> Focused Content enforces!
        val t6 = t5 + 2 * 60_000L
        val snapBeforeFinalExpire = prefs.getSnapshot().focusedContentSettings
        assertEquals(FocusedCategoryTimerPhase.EXHAUSTED, snapBeforeFinalExpire.timerPhaseAt(FocusedContentCategory.YOUTUBE, t6))
        assertTrue(snapBeforeFinalExpire.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t6))
        assertTrue(prefs.expireElapsedFocusedTimers(nowWallMs = t6))

        val snapExhausted = prefs.getSnapshot().focusedContentSettings
        assertTrue(snapExhausted.youtubeEnabled)
        assertTrue(snapExhausted.youtubeTimerExhausted)
        assertEquals(0L, snapExhausted.youtubeEndAtMs)
        assertEquals(0L, snapExhausted.youtubeRemainingMs)
        assertEquals(FocusedCategoryTimerPhase.EXHAUSTED, snapExhausted.timerPhaseAt(FocusedContentCategory.YOUTUBE, t6))
        assertTrue(snapExhausted.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, t6))
        // Once time is over, watching again MUST NOT restart the timer.
        assertEquals(0L, prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = t6 + 10_000L))

        dsFile.delete()
        Unit
    }

    // ---- 9. YouTube Quiet-Only & Instagram Messages-Tab-Only Switching ----

    @Test
    fun youtubeFocus_isStrictlyQuietOnly_neverSwitchesTabsAndNeverClicksPlayOrUnmute() {
        // 1. YouTube Shorts tab present beside Home tab -> trySwitchToSafeInAppScreen MUST return false (quiet-only!)
        val ytRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar")
        val ytShortsTab = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            contentDesc = "Shorts",
            clickable = true,
            selected = true
        )
        val ytHomeTab = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            contentDesc = "Home",
            clickable = true,
            selected = false
        )
        addChild(ytRoot, ytShortsTab)
        addChild(ytRoot, ytHomeTab)

        assertFalse(FocusedContentNodeExtractor.trySwitchToSafeInAppScreen(FocusedContentEnvironment.YOUTUBE_PACKAGE, ytRoot))
        assertTrue(Shadows.shadowOf(ytHomeTab).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(ytShortsTab).performedActions.isEmpty())

        // 2. YouTube Shorts with Pause control -> tryQuietShortFormMedia pauses silently (and never clicks Unmute/Play)
        val ytShortsPlayer = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_watch_player")
        val ytUnmuteBtn = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/unmute_button",
            contentDesc = "Unmute",
            clickable = true
        )
        val ytPauseBtn = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/player_control_play_pause_replay_button",
            contentDesc = "Pause video",
            clickable = true
        )
        addChild(ytShortsPlayer, ytUnmuteBtn)
        addChild(ytShortsPlayer, ytPauseBtn)

        assertTrue(FocusedContentNodeExtractor.tryQuietShortFormMedia(FocusedContentEnvironment.YOUTUBE_PACKAGE, ytShortsPlayer))
        assertTrue(Shadows.shadowOf(ytUnmuteBtn).performedActions.isEmpty())
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(ytPauseBtn).performedActions)

        // 3. YouTube Watch Player already paused ("Play video") -> tryPauseYouTubeWatchPlayer MUST NOT resume it!
        val ytPausedWatch = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_player")
        val ytPlayBtn = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/player_control_play_pause_replay_button",
            contentDesc = "Play video",
            clickable = true
        )
        addChild(ytPausedWatch, ytPlayBtn)

        assertFalse(FocusedContentNodeExtractor.tryPauseYouTubeWatchPlayer(ytPausedWatch))
        assertTrue(Shadows.shadowOf(ytPlayBtn).performedActions.isEmpty())

        // 4. YouTube Miniplayer playing -> tryQuietYouTubeMiniplayer clicks pause cleanly
        val ytMiniRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/floaty_bar")
        val ytMiniPause = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/miniplayer_play_pause_button",
            contentDesc = "Pause",
            clickable = true
        )
        addChild(ytMiniRoot, ytMiniPause)

        assertTrue(FocusedContentNodeExtractor.tryQuietYouTubeMiniplayer(ytMiniRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(ytMiniPause).performedActions)
    }

    @Test
    fun instagramReels_switchesStrictlyToMessagesTabOnly_neverHomeSearchProfileOrShare() {
        // 1. Instagram Reels with Home, Search, Profile, Reel Share overlay, and Messages tab -> clicks ONLY Messages tab!
        val igRoot = makeNode(pkg = "com.instagram.android", viewId = "com.instagram.android:id/tab_bar")
        val igReelsTab = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/clips_tab",
            contentDesc = "Reels",
            clickable = true,
            selected = true
        )
        val igHomeTab = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/feed_tab",
            contentDesc = "Home",
            clickable = true,
            selected = false
        )
        val igSearchTab = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/search_tab",
            contentDesc = "Search and explore",
            clickable = true,
            selected = false
        )
        val igProfileTab = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/profile_tab",
            contentDesc = "Profile",
            clickable = true,
            selected = false
        )
        val igShareOverlay = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/direct_share_button",
            contentDesc = "Share",
            clickable = true,
            selected = false
        )
        val igMessagesTab = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/direct_tab",
            contentDesc = "Messages, 2 unread",
            clickable = true,
            selected = false
        )
        addChild(igRoot, igReelsTab)
        addChild(igRoot, igHomeTab)
        addChild(igRoot, igSearchTab)
        addChild(igRoot, igProfileTab)
        addChild(igRoot, igShareOverlay)
        addChild(igRoot, igMessagesTab)

        assertTrue(FocusedContentNodeExtractor.trySwitchToSafeInAppScreen("com.instagram.android", igRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(igMessagesTab).performedActions)
        assertTrue(Shadows.shadowOf(igHomeTab).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(igSearchTab).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(igProfileTab).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(igShareOverlay).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(igReelsTab).performedActions.isEmpty())

        // 2. Instagram Reels WITHOUT Messages tab present -> MUST return false and NEVER click Home/Search/Profile/Share!
        val igNoMsgRoot = makeNode(pkg = "com.instagram.android", viewId = "com.instagram.android:id/tab_bar")
        val igOnlyReels = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/clips_tab",
            contentDesc = "Reels",
            clickable = true,
            selected = true
        )
        val igOnlyHome = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/feed_tab",
            contentDesc = "Home",
            clickable = true,
            selected = false
        )
        val igOnlyShare = makeNode(
            pkg = "com.instagram.android",
            viewId = "com.instagram.android:id/direct_share_button",
            contentDesc = "Send",
            clickable = true,
            selected = false
        )
        addChild(igNoMsgRoot, igOnlyReels)
        addChild(igNoMsgRoot, igOnlyHome)
        addChild(igNoMsgRoot, igOnlyShare)

        assertFalse(FocusedContentNodeExtractor.trySwitchInstagramToMessagesTab(igNoMsgRoot))
        assertFalse(FocusedContentNodeExtractor.trySwitchToSafeInAppScreen("com.instagram.android", igNoMsgRoot))
        assertTrue(Shadows.shadowOf(igOnlyHome).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(igOnlyShare).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(igOnlyReels).performedActions.isEmpty())

        // 3. Snapchat Spotlight -> still silently switches to Chat tab without exiting
        val scRoot = makeNode(pkg = "com.snapchat.android", viewId = "com.snapchat.android:id/nav_bar")
        val scSpotlightTab = makeNode(
            pkg = "com.snapchat.android",
            contentDesc = "Spotlight",
            clickable = true,
            selected = true
        )
        val scChatTab = makeNode(
            pkg = "com.snapchat.android",
            viewId = "com.snapchat.android:id/ngs_chat_icon_container",
            contentDesc = "Chat",
            clickable = true,
            selected = false
        )
        addChild(scRoot, scSpotlightTab)
        addChild(scRoot, scChatTab)

        assertTrue(FocusedContentNodeExtractor.trySwitchToSafeInAppScreen("com.snapchat.android", scRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(scChatTab).performedActions)
        assertTrue(Shadows.shadowOf(scSpotlightTab).performedActions.isEmpty())

        // 4. Strict package isolation: never touches unrelated app
        assertFalse(FocusedContentNodeExtractor.trySwitchInstagramToMessagesTab(scRoot))
        assertFalse(FocusedContentNodeExtractor.trySwitchToSafeInAppScreen("com.google.android.apps.maps", igRoot))
    }

    // ---- 10. Monotonic Watch-Only Timer Controller & Clock-Jump / Multi-Category Hardening ----

    @Test
    fun focusedTimerController_monotonicWatchTime_immuneToWallClockJumps_singleActiveTimer(): Unit = runBlocking {
        val controller = FocusedTimerController()
        val initialSettings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeTimerMinutes = 5, // 300_000 ms
            socialEnabled = true,
            instagramBlockReels = true,
            socialTimerMinutes = 5   // 300_000 ms
        )

        val wall0 = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 10, 0, 0)
        val elapsed0 = 100_000L

        // 1. Watching YouTube Shorts starts YOUTUBE only; SOCIAL remains ARMED.
        val ytStart = controller.onRestrictedContentObserved(
            settings = initialSettings,
            category = FocusedContentCategory.YOUTUBE,
            screenInteractiveAndUnlocked = true,
            nowWallMs = wall0,
            nowElapsedMs = elapsed0
        )
        assertTrue(ytStart.allowWatching)
        assertEquals(FocusedContentCategory.YOUTUBE, ytStart.startedCategory)
        assertEquals(300_000L, ytStart.nextExpiryDelayMs)
        assertEquals(FocusedContentCategory.YOUTUBE, controller.activeRunningCategory())
        assertEquals(
            FocusedCategoryTimerPhase.ARMED,
            ytStart.updatedSettings.timerPhaseAt(FocusedContentCategory.SOCIAL, wall0)
        )

        // 2. Wall clock jumps FORWARD +2 hours after only 30s of actual monotonic watching!
        //    Monotonic elapsed = 30_000ms -> remaining MUST be 270_000ms (NOT expired!).
        val elapsedAt30s = elapsed0 + 30_000L
        val wallJumpForward = wall0 + 2 * 3_600_000L
        val checkAfterForwardJump = controller.checkAndReconcileExpiry(
            settings = ytStart.updatedSettings,
            nowWallMs = wallJumpForward,
            nowElapsedMs = elapsedAt30s
        )
        assertTrue(checkAfterForwardJump.expiredCategories.isEmpty())
        assertEquals(270_000L, checkAfterForwardJump.reanchoredCategories[FocusedContentCategory.YOUTUBE])
        assertEquals(270_000L, checkAfterForwardJump.nextExpiryDelayMs)
        assertEquals(
            FocusedCategoryTimerPhase.RUNNING,
            checkAfterForwardJump.updatedSettings.timerPhaseAt(FocusedContentCategory.YOUTUBE, wallJumpForward)
        )

        // 3. Wall clock jumps BACKWARD -1 hour after another 20s (50s total watched):
        //    Remaining MUST be exactly 250_000ms (NO free time granted!).
        val elapsedAt50s = elapsed0 + 50_000L
        val wallJumpBackward = wallJumpForward - 3_600_000L
        val checkAfterBackwardJump = controller.checkAndReconcileExpiry(
            settings = checkAfterForwardJump.updatedSettings,
            nowWallMs = wallJumpBackward,
            nowElapsedMs = elapsedAt50s
        )
        assertTrue(checkAfterBackwardJump.expiredCategories.isEmpty())
        assertEquals(250_000L, checkAfterBackwardJump.reanchoredCategories[FocusedContentCategory.YOUTUBE])
        assertEquals(250_000L, checkAfterBackwardJump.nextExpiryDelayMs)

        // 4. Rapidly switch directly to Instagram Reels at 60s -> YOUTUBE auto-pauses at 240_000ms, SOCIAL starts.
        val elapsedAt60s = elapsed0 + 60_000L
        val socialStart = controller.onRestrictedContentObserved(
            settings = checkAfterBackwardJump.updatedSettings,
            category = FocusedContentCategory.SOCIAL,
            screenInteractiveAndUnlocked = true,
            nowWallMs = wallJumpBackward + 10_000L,
            nowElapsedMs = elapsedAt60s
        )
        assertTrue(socialStart.allowWatching)
        assertEquals(FocusedContentCategory.SOCIAL, socialStart.startedCategory)
        assertEquals(240_000L, socialStart.pausedCategories[FocusedContentCategory.YOUTUBE])
        assertEquals(300_000L, socialStart.nextExpiryDelayMs)
        assertEquals(FocusedContentCategory.SOCIAL, controller.activeRunningCategory())
        assertEquals(
            FocusedCategoryTimerPhase.PAUSED,
            socialStart.updatedSettings.timerPhaseAt(FocusedContentCategory.YOUTUBE, wallJumpBackward + 10_000L)
        )

        // 5. Screen locks while watching Reels after 10s -> pauses SOCIAL with exact 290_000ms and denies watching.
        val elapsedAt70s = elapsed0 + 70_000L
        val lockedObservation = controller.onRestrictedContentObserved(
            settings = socialStart.updatedSettings,
            category = FocusedContentCategory.SOCIAL,
            screenInteractiveAndUnlocked = false,
            nowWallMs = wallJumpBackward + 20_000L,
            nowElapsedMs = elapsedAt70s
        )
        assertFalse(lockedObservation.allowWatching)
        assertEquals(290_000L, lockedObservation.pausedCategories[FocusedContentCategory.SOCIAL])
        assertNull(controller.activeRunningCategory())

        // 6. Idle for 3 hours while locked/away -> YouTube still has 240_000ms, Social still has 290_000ms.
        val wallLater = wallJumpBackward + 3 * 3_600_000L
        val elapsedLater = elapsedAt70s + 3 * 3_600_000L
        val ytResume = controller.onRestrictedContentObserved(
            settings = lockedObservation.updatedSettings,
            category = FocusedContentCategory.YOUTUBE,
            screenInteractiveAndUnlocked = true,
            nowWallMs = wallLater,
            nowElapsedMs = elapsedLater
        )
        assertTrue(ytResume.allowWatching)
        assertEquals(240_000L, ytResume.nextExpiryDelayMs)

        // 7. After full remaining 240_000ms of YouTube Shorts watching -> checkAndReconcileExpiry exhausts YOUTUBE!
        val ytExpiredCheck = controller.checkAndReconcileExpiry(
            settings = ytResume.updatedSettings,
            nowWallMs = wallLater + 240_000L,
            nowElapsedMs = elapsedLater + 240_000L
        )
        assertEquals(setOf(FocusedContentCategory.YOUTUBE), ytExpiredCheck.expiredCategories)
        assertTrue(ytExpiredCheck.updatedSettings.youtubeTimerExhausted)
        assertTrue(
            ytExpiredCheck.updatedSettings.shouldEnforceRestrictionAt(
                FocusedContentCategory.YOUTUBE,
                wallLater + 240_000L
            )
        )
        // Re-observing Shorts after exhaustion must immediately return allowWatching = false
        val postExhaustion = controller.onRestrictedContentObserved(
            settings = ytExpiredCheck.updatedSettings,
            category = FocusedContentCategory.YOUTUBE,
            screenInteractiveAndUnlocked = true,
            nowWallMs = wallLater + 245_000L,
            nowElapsedMs = elapsedLater + 245_000L
        )
        assertFalse(postExhaustion.allowWatching)
    }

    @Test
    fun preferences_monotonicRemainingOverride_andReanchor_persistWithoutDrift(): Unit = runBlocking {
        val dsFile = File(app.cacheDir, "focused_monotonic_prefs_${System.nanoTime()}.preferences_pb")
        val prefs = IslePreferences(
            context = app,
            dataStore = PreferenceDataStoreFactory.create(produceFile = { dsFile })
        )
        val t0 = 1_700_000_000_000L
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.SOCIAL, 10, nowWallMs = t0)
        prefs.setFocusedSocialEnabled(true, nowWallMs = t0)
        prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.SOCIAL, nowWallMs = t0)

        // Re-anchor after simulated backward clock jump (-1 hour) preserving true 9m remaining
        val jumpedWall = t0 - 3_600_000L
        assertTrue(
            prefs.reanchorRunningFocusedTimers(
                remainingByCategory = mapOf(FocusedContentCategory.SOCIAL to 9 * 60_000L),
                nowWallMs = jumpedWall
            )
        )
        val afterReanchor = prefs.getSnapshot().focusedContentSettings
        assertEquals(jumpedWall + 9 * 60_000L, afterReanchor.socialEndAtMs)
        assertEquals(9 * 60_000L, afterReanchor.socialRemainingMs)
        assertFalse(afterReanchor.socialTimerExhausted)

        // Pause with explicit monotonic remainingOverrideMs
        assertTrue(
            prefs.pauseFocusedCategoryTimerIfRunning(
                category = FocusedContentCategory.SOCIAL,
                nowWallMs = jumpedWall + 60_000L,
                remainingOverrideMs = 515_000L
            )
        )
        val afterOverridePause = prefs.getSnapshot().focusedContentSettings
        assertEquals(0L, afterOverridePause.socialEndAtMs)
        assertEquals(515_000L, afterOverridePause.socialRemainingMs)
        assertEquals(FocusedCategoryTimerPhase.PAUSED, afterOverridePause.timerPhaseAt(FocusedContentCategory.SOCIAL, jumpedWall + 60_000L))

        dsFile.delete()
        Unit
    }

    // ---- 11. Category-Specific Enforcement Exit & Context Classification ----

    @Test
    fun youtubeEnforcement_exitsShortsToHome_andExitsUnapprovedWatchAndMiniplayer() {
        val approved = listOf(
            FocusedYouTubeChannelEntity(
                id = 1,
                channelIdentifier = "@veritasium",
                identifierType = YouTubeIdentifierType.HANDLE.name,
                displayName = "Veritasium",
                channelUrl = "https://www.youtube.com/@veritasium"
            )
        )

        // 1. YouTube Shorts tab -> trySwitchYouTubeToHomeTab clicks ONLY unselected Home tab
        val ytShortsTabRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/pivot_bar")
        val ytShortsTab = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            contentDesc = "Shorts",
            clickable = true,
            selected = true
        )
        val ytHomeTab = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/pivot_bar_home",
            contentDesc = "Home",
            clickable = true,
            selected = false
        )
        val ytSubsTab = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            contentDesc = "Subscriptions",
            clickable = true,
            selected = false
        )
        addChild(ytShortsTabRoot, ytHomeTab)
        addChild(ytShortsTabRoot, ytShortsTab)
        addChild(ytShortsTabRoot, ytSubsTab)

        assertFalse(FocusedContentNodeExtractor.isYouTubeHomeTabSelected(ytShortsTabRoot))
        assertTrue(FocusedContentNodeExtractor.trySwitchYouTubeToHomeTab(ytShortsTabRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(ytHomeTab).performedActions)
        assertTrue(Shadows.shadowOf(ytSubsTab).performedActions.isEmpty())

        // Already on Home tab -> isYouTubeHomeTabSelected = true and zero redundant clicks
        val ytAlreadyHome = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/pivot_bar_home",
            contentDesc = "Home",
            clickable = true,
            selected = true
        )
        assertTrue(FocusedContentNodeExtractor.isYouTubeHomeTabSelected(ytAlreadyHome))
        assertFalse(FocusedContentNodeExtractor.trySwitchYouTubeToHomeTab(ytAlreadyHome))

        // 2. Unapproved Watch Player -> tryExitYouTubeWatchPlayer clicks collapse/minimize button (never Play!)
        val ytWatchRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/watch_player")
        val ytPlayBtn = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/player_control_play_pause_replay_button",
            contentDesc = "Play video",
            clickable = true
        )
        val ytCollapseBtn = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/player_collapse_button",
            contentDesc = "Minimize",
            clickable = true
        )
        addChild(ytWatchRoot, ytPlayBtn)
        addChild(ytWatchRoot, ytCollapseBtn)

        assertTrue(FocusedContentNodeExtractor.tryExitYouTubeWatchPlayer(ytWatchRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(ytCollapseBtn).performedActions)
        assertTrue(Shadows.shadowOf(ytPlayBtn).performedActions.isEmpty())

        // 3. Collapsed Miniplayer -> tryCloseYouTubeMiniplayer clicks close button cleanly
        val ytMiniRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/floaty_bar")
        val ytMiniClose = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/floaty_close_button",
            contentDesc = "Close miniplayer",
            clickable = true
        )
        addChild(ytMiniRoot, ytMiniClose)
        assertTrue(FocusedContentNodeExtractor.tryCloseYouTubeMiniplayer(ytMiniRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(ytMiniClose).performedActions)

        // 4. Unapproved Short when youtubeApprovedChannelsOnly = true & youtubeBlockShorts = false -> restricted!
        val unapprovedShortRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_watch_fragment_root")
        val unapprovedCreator = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/reel_channel_name",
            text = "@randomcreator"
        )
        addChild(unapprovedShortRoot, unapprovedCreator)
        val unapprovedShortSnap = FocusedContentNodeExtractor.extract(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            rootNode = unapprovedShortRoot,
            inspectYouTubeChannels = true
        )!!
        assertEquals(YouTubeSurfaceState.SHORTS, unapprovedShortSnap.youtubeSurfaceState)
        assertEquals("@randomcreator", unapprovedShortSnap.youtubeActiveWatchChannel?.handle)

        val approvedOnlySettings = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = false,
            youtubeApprovedChannelsOnly = true
        )
        val unapprovedShortOutcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = unapprovedShortSnap,
            settings = approvedOnlySettings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(),
            nowElapsedMs = 5_000L
        )
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK, unapprovedShortOutcome.decision.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL, unapprovedShortOutcome.decision.reasonKey)

        // Approved Short when youtubeBlockShorts = false -> allowed!
        val approvedShortRoot = makeNode(pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE, viewId = "com.google.android.youtube:id/reel_watch_fragment_root")
        val approvedCreator = makeNode(
            pkg = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewId = "com.google.android.youtube:id/reel_channel_handle",
            text = "@Veritasium"
        )
        addChild(approvedShortRoot, approvedCreator)
        val approvedShortSnap = FocusedContentNodeExtractor.extract(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            rootNode = approvedShortRoot,
            inspectYouTubeChannels = true
        )!!
        val approvedShortOutcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = approvedShortSnap,
            settings = approvedOnlySettings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(),
            nowElapsedMs = 6_000L
        )
        assertEquals(RestrictionEnforcementAction.NONE, approvedShortOutcome.decision.action)
        assertEquals(YouTubePlaybackVerification.APPROVED, approvedShortOutcome.updatedState.verification)

        // 5. Same unapproved watch video rotated to fullscreen (header hidden) immediately stays restricted without 1.2s settle wait
        val fullscreenNoHeader = WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            youtubeSurfaceState = YouTubeSurfaceState.WATCH_PLAYER,
            isYouTubeWatchScreen = true,
            youtubeActiveVideoSignature = "Video X|Random"
        )
        val fullscreenOutcome = FocusedContentRuleEngine.evaluateYouTube(
            snapshot = fullscreenNoHeader,
            settings = approvedOnlySettings,
            approvedChannels = approved,
            previousState = YouTubeSessionState(
                surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                verification = YouTubePlaybackVerification.RESTRICTED_UNAPPROVED,
                lastWatchVideoSignature = "Video X|Random",
                watchUnverifiedSinceElapsedMs = 0L
            ),
            nowElapsedMs = 7_000L
        )
        assertEquals(RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK, fullscreenOutcome.decision.action)
        assertEquals(FocusedContentRuleEngine.REASON_YOUTUBE_CHANNEL, fullscreenOutcome.decision.reasonKey)
        assertFalse(fullscreenOutcome.needsMetadataRecheck)
    }

    @Test
    fun socialMediaContextClassifiers_andStrictSnapchatMessagesOnlySwitching() {
        // 1. Instagram context classification distinguishes Home, Explore, Profile, Chat, Direct, Reels
        assertEquals(
            InstagramSurfaceContext.CHAT_THREAD,
            FocusedContentRuleEngine.classifyInstagramSurface(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    viewIds = setOf("com.instagram.android:id/direct_thread_recycler_view")
                )
            )
        )
        assertEquals(
            InstagramSurfaceContext.EXPLORE,
            FocusedContentRuleEngine.classifyInstagramSurface(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    selectedTabDescriptions = setOf("Search and explore")
                )
            )
        )
        assertEquals(
            InstagramSurfaceContext.PROFILE,
            FocusedContentRuleEngine.classifyInstagramSurface(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    selectedTabDescriptions = setOf("Profile")
                )
            )
        )
        assertEquals(
            InstagramSurfaceContext.HOME,
            FocusedContentRuleEngine.classifyInstagramSurface(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    selectedTabDescriptions = setOf("Home")
                )
            )
        )
        assertEquals(
            InstagramSurfaceContext.REELS,
            FocusedContentRuleEngine.classifyInstagramSurface(
                WindowInspectionSnapshot(
                    packageName = "com.instagram.android",
                    viewIds = setOf("com.instagram.android:id/clips_viewer_view_pager")
                )
            )
        )

        // 2. Snapchat context classifier + strict Messages/Chat-only tab switching (NEVER Camera/Stories/Map!)
        assertEquals(
            SnapchatSurfaceContext.CHAT_THREAD,
            FocusedContentRuleEngine.classifySnapchatSurface(
                WindowInspectionSnapshot(
                    packageName = "com.snapchat.android",
                    viewIds = setOf("com.snapchat.android:id/chat_message_list")
                )
            )
        )

        val scNoChatRoot = makeNode(pkg = "com.snapchat.android", viewId = "com.snapchat.android:id/nav_bar")
        val scSpotlight = makeNode(
            pkg = "com.snapchat.android",
            contentDesc = "Spotlight",
            clickable = true,
            selected = true
        )
        val scCamera = makeNode(
            pkg = "com.snapchat.android",
            viewId = "com.snapchat.android:id/ngs_camera_icon_container",
            contentDesc = "Camera",
            clickable = true
        )
        val scStories = makeNode(
            pkg = "com.snapchat.android",
            viewId = "com.snapchat.android:id/ngs_discover_icon_container",
            contentDesc = "Stories",
            clickable = true
        )
        addChild(scNoChatRoot, scSpotlight)
        addChild(scNoChatRoot, scCamera)
        addChild(scNoChatRoot, scStories)

        assertFalse(FocusedContentNodeExtractor.trySwitchToSafeInAppScreen("com.snapchat.android", scNoChatRoot))
        assertTrue(Shadows.shadowOf(scCamera).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(scStories).performedActions.isEmpty())
    }

    @Test
    fun browserFocus_prefersVisibleUrlBarAndNewTabOrSwitcherOverBackLoop() {
        // 1. Background hidden tab URL bar must NOT shadow active visible tab URL bar
        val chromeRoot = makeNode(pkg = "com.android.chrome", viewId = "com.android.chrome:id/coordinator")
        val hiddenOldTabUrl = makeNode(
            pkg = "com.android.chrome",
            viewId = "com.android.chrome:id/url_bar",
            text = "wikipedia.org/wiki/Kotlin",
            visible = false
        )
        val visibleActiveUrl = makeNode(
            pkg = "com.android.chrome",
            viewId = "com.android.chrome:id/url_bar",
            text = "reddit.com/r/popular",
            visible = true
        )
        addChild(chromeRoot, hiddenOldTabUrl)
        addChild(chromeRoot, visibleActiveUrl)

        val extracted = FocusedContentNodeExtractor.extract("com.android.chrome", chromeRoot)!!
        assertEquals("reddit.com/r/popular", extracted.browserUrlBarText)

        // 2. When Home points to a blocked site on retry (skipHome = true), prefers Tab Switcher over Back loop
        val toolbarRoot = makeNode(pkg = "com.android.chrome", viewId = "com.android.chrome:id/toolbar")
        val homeBtn = makeNode(
            pkg = "com.android.chrome",
            viewId = "com.android.chrome:id/home_button",
            contentDesc = "Home",
            clickable = true
        )
        val backBtn = makeNode(
            pkg = "com.android.chrome",
            viewId = "com.android.chrome:id/back_button",
            contentDesc = "Back",
            clickable = true
        )
        val tabSwitcherBtn = makeNode(
            pkg = "com.android.chrome",
            viewId = "com.android.chrome:id/tab_switcher_button",
            contentDesc = "Switch or close tabs",
            clickable = true
        )
        addChild(toolbarRoot, homeBtn)
        addChild(toolbarRoot, backBtn)
        addChild(toolbarRoot, tabSwitcherBtn)

        assertTrue(FocusedContentNodeExtractor.trySwitchBrowserToSafeScreen(toolbarRoot, skipHome = true))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(tabSwitcherBtn).performedActions)
        assertTrue(Shadows.shadowOf(homeBtn).performedActions.isEmpty())
        assertTrue(Shadows.shadowOf(backBtn).performedActions.isEmpty())

        // 3. Inside Tab Switcher -> tryClickBrowserNewTabInSwitcher clicks New Tab cleanly
        val switcherRoot = makeNode(pkg = "com.android.chrome", viewId = "com.android.chrome:id/tab_list_view")
        val newTabBtn = makeNode(
            pkg = "com.android.chrome",
            viewId = "com.android.chrome:id/new_tab_button",
            contentDesc = "New tab",
            clickable = true
        )
        addChild(switcherRoot, newTabBtn)
        assertTrue(FocusedContentNodeExtractor.tryClickBrowserNewTabInSwitcher(switcherRoot))
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_CLICK), Shadows.shadowOf(newTabBtn).performedActions)
    }

    // ---- 10. Per-Category Daily 12:00 AM Midnight Timer Reset ----

    @Test
    fun categoryTimers_resetAtMidnight12Am_forExhaustedPausedAndRunningCategories_andPreserveCustomDurations(): Unit = runBlocking {
        val dsFile = File(app.cacheDir, "focused_midnight_${System.nanoTime()}.preferences_pb")
        val prefs = IslePreferences(
            context = app,
            dataStore = PreferenceDataStoreFactory.create(produceFile = { dsFile })
        )

        val dec16Early = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 22, 30, 0)
        val dec16BeforeMidnight = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 23, 59, 59)
        val dec17Midnight = localTimestamp(2026, java.util.Calendar.DECEMBER, 17, 0, 0, 0)
        val dec17Morning = localTimestamp(2026, java.util.Calendar.DECEMBER, 17, 0, 10, 0)

        // Screen-time logical dayStartHour = 4 AM must NEVER delay Focused Content's 12:00 AM reset
        prefs.setDayStartHour(4)

        // Set custom daily watch durations & enable all 3 categories on Dec 16 22:30
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.YOUTUBE, 30, nowWallMs = dec16Early)
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.SOCIAL, 45, nowWallMs = dec16Early)
        prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.BROWSER, 20, nowWallMs = dec16Early)
        prefs.setFocusedYoutubeEnabled(true, nowWallMs = dec16Early)
        prefs.setFocusedSocialEnabled(true, nowWallMs = dec16Early)
        prefs.setFocusedBrowserEnabled(true, nowWallMs = dec16Early)

        // Exhaust YouTube (22:30 -> 23:00), pause Social (25m remaining), and start Browser (23:55 -> 00:15) running across midnight
        val ytEnd = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = dec16Early)
        assertTrue(ytEnd > 0L)
        assertTrue(prefs.expireElapsedFocusedTimers(nowWallMs = ytEnd + 1_000L))

        val socialStart = dec16Early + 60_000L
        assertTrue(prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.SOCIAL, nowWallMs = socialStart) > 0L)
        assertTrue(prefs.pauseFocusedCategoryTimerIfRunning(FocusedContentCategory.SOCIAL, nowWallMs = socialStart + 20 * 60_000L))

        val browserStart = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 23, 55, 0)
        assertTrue(prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.BROWSER, nowWallMs = browserStart) > 0L)

        // Before 12:00 AM midnight (Dec 16 23:59:59): states remain exhausted / paused / running
        val beforeMidnight = prefs.getSnapshot().focusedContentSettings
        assertEquals(FocusedCategoryTimerPhase.EXHAUSTED, beforeMidnight.timerPhaseAt(FocusedContentCategory.YOUTUBE, dec16BeforeMidnight))
        assertEquals(FocusedCategoryTimerPhase.PAUSED, beforeMidnight.timerPhaseAt(FocusedContentCategory.SOCIAL, dec16BeforeMidnight))
        assertEquals(25 * 60_000L, beforeMidnight.remainingMillisFor(FocusedContentCategory.SOCIAL, dec16BeforeMidnight))
        assertEquals(FocusedCategoryTimerPhase.RUNNING, beforeMidnight.timerPhaseAt(FocusedContentCategory.BROWSER, dec16BeforeMidnight))
        assertFalse(beforeMidnight.hasAnyMidnightResetDueAt(dec16BeforeMidnight))

        // At 12:00:00 AM (Dec 17 00:00:00): domain model IMMEDIATELY reports all 3 reset to ARMED with full allowance!
        assertTrue(beforeMidnight.hasAnyMidnightResetDueAt(dec17Midnight))
        assertEquals(FocusedCategoryTimerPhase.ARMED, beforeMidnight.timerPhaseAt(FocusedContentCategory.YOUTUBE, dec17Midnight))
        assertEquals(FocusedCategoryTimerPhase.ARMED, beforeMidnight.timerPhaseAt(FocusedContentCategory.SOCIAL, dec17Midnight))
        assertEquals(FocusedCategoryTimerPhase.ARMED, beforeMidnight.timerPhaseAt(FocusedContentCategory.BROWSER, dec17Midnight))
        assertEquals(30 * 60_000L, beforeMidnight.remainingMillisFor(FocusedContentCategory.YOUTUBE, dec17Midnight))
        assertEquals(45 * 60_000L, beforeMidnight.remainingMillisFor(FocusedContentCategory.SOCIAL, dec17Midnight))
        assertEquals(20 * 60_000L, beforeMidnight.remainingMillisFor(FocusedContentCategory.BROWSER, dec17Midnight))
        assertFalse(beforeMidnight.shouldEnforceRestrictionAt(FocusedContentCategory.YOUTUBE, dec17Midnight))
        assertFalse(beforeMidnight.shouldEnforceRestrictionAt(FocusedContentCategory.SOCIAL, dec17Midnight))
        assertFalse(beforeMidnight.shouldEnforceRestrictionAt(FocusedContentCategory.BROWSER, dec17Midnight))

        // Even if expireElapsedFocusedTimers runs after midnight before explicit reset, it must reset (never exhaust today!)
        assertTrue(prefs.expireElapsedFocusedTimers(nowWallMs = dec17Midnight))
        val afterMidnight = prefs.getSnapshot().focusedContentSettings
        assertTrue(afterMidnight.youtubeEnabled)
        assertTrue(afterMidnight.socialEnabled)
        assertTrue(afterMidnight.browserEnabled)
        assertEquals(30, afterMidnight.youtubeTimerMinutes)
        assertEquals(45, afterMidnight.socialTimerMinutes)
        assertEquals(20, afterMidnight.browserTimerMinutes)
        assertFalse(afterMidnight.youtubeTimerExhausted)
        assertFalse(afterMidnight.socialTimerExhausted)
        assertFalse(afterMidnight.browserTimerExhausted)
        assertEquals("2026-12-17", afterMidnight.youtubeTimerDateIso)
        assertEquals("2026-12-17", afterMidnight.socialTimerDateIso)
        assertEquals("2026-12-17", afterMidnight.browserTimerDateIso)
        assertEquals(0L, afterMidnight.youtubeEndAtMs)
        assertEquals(0L, afterMidnight.socialRemainingMs)
        assertEquals(0L, afterMidnight.browserEndAtMs)

        // Calling resetFocusedTimersForNewDayIfDue again on the same day is a clean no-op
        assertFalse(prefs.resetFocusedTimersForNewDayIfDue(nowWallMs = dec17Morning))

        // User watches YouTube on Dec 17 -> receives full 30m custom allowance again!
        val newDayYtEnd = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.YOUTUBE, nowWallMs = dec17Morning)
        assertEquals(dec17Morning + 30 * 60_000L, newDayYtEnd)

        dsFile.delete()
        Unit
    }

    @Test
    fun focusedTimerController_andReceivers_resetExhaustedTimersAcrossMidnight(): Unit = runBlocking {
        // 1. FocusedTimerController resets stale anchors and exhausted/paused state cleanly at 12:00 AM
        val controller = FocusedTimerController()
        val dec16Night = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 23, 55, 0)
        val dec17Midnight = localTimestamp(2026, java.util.Calendar.DECEMBER, 17, 0, 0, 5)
        val initial = FocusedContentSettings(
            youtubeEnabled = true,
            youtubeBlockShorts = true,
            youtubeTimerMinutes = 15,
            youtubeTimerDateIso = "2026-12-16"
        )
        val started = controller.onRestrictedContentObserved(
            settings = initial,
            category = FocusedContentCategory.YOUTUBE,
            screenInteractiveAndUnlocked = true,
            nowWallMs = dec16Night,
            nowElapsedMs = 10_000L
        )
        assertTrue(started.allowWatching)
        assertEquals(FocusedContentCategory.YOUTUBE, started.startedCategory)

        // Cross midnight while watching -> stale yesterday anchor cleared and fresh 15m allowance starts for Dec 17
        val crossed = controller.onRestrictedContentObserved(
            settings = started.updatedSettings,
            category = FocusedContentCategory.YOUTUBE,
            screenInteractiveAndUnlocked = true,
            nowWallMs = dec17Midnight,
            nowElapsedMs = 315_000L
        )
        assertTrue(crossed.allowWatching)
        assertTrue(FocusedContentCategory.YOUTUBE in crossed.resetCategories)
        assertEquals(FocusedContentCategory.YOUTUBE, crossed.startedCategory)
        assertEquals(15 * 60_000L, crossed.nextExpiryDelayMs)
        assertEquals("2026-12-17", crossed.updatedSettings.youtubeTimerDateIso)

        // 2. MidnightRolloverReceiver (ACTION_FOCUSED_MIDNIGHT_RESET) + FocusedContentBootReceiver
        val dec16Earlier = localTimestamp(2026, java.util.Calendar.DECEMBER, 16, 22, 0, 0)
        val dec16DateIso = FocusedContentSettings.localDateIsoAt(dec16Earlier)
        val todayIso = FocusedContentSettings.localDateIsoAt(System.currentTimeMillis())
        if (dec16DateIso != todayIso) {
            val prefs = IslePreferences(app)
            prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.SOCIAL, 25, nowWallMs = dec16Earlier)
            prefs.setFocusedSocialEnabled(true, nowWallMs = dec16Earlier)
            val sEnd = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.SOCIAL, nowWallMs = dec16Earlier)
            assertTrue(prefs.expireElapsedFocusedTimers(nowWallMs = sEnd + 1_000L))
            assertTrue(prefs.getSnapshot().focusedContentSettings.socialTimerExhausted)

            val midnightReceiver = com.example.data.usage.MidnightRolloverReceiver()
            midnightReceiver.onReceive(
                app,
                Intent(com.example.data.usage.MidnightScheduler.ACTION_FOCUSED_MIDNIGHT_RESET)
            )
            val deadline1 = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < deadline1 &&
                prefs.getSnapshot().focusedContentSettings.socialTimerDateIso != todayIso
            ) {
                kotlinx.coroutines.delay(40L)
            }

            val restoredAfterAlarm = prefs.getSnapshot().focusedContentSettings
            assertTrue(restoredAfterAlarm.socialEnabled)
            assertEquals(25, restoredAfterAlarm.socialTimerMinutes)
            assertFalse(restoredAfterAlarm.socialTimerExhausted)
            assertEquals(todayIso, restoredAfterAlarm.socialTimerDateIso)

            // Also verify BootReceiver resets yesterday's exhausted timer cleanly
            prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.BROWSER, 15, nowWallMs = dec16Earlier)
            prefs.setFocusedBrowserEnabled(true, nowWallMs = dec16Earlier)
            val bEnd = prefs.startFocusedCategoryTimerIfArmed(FocusedContentCategory.BROWSER, nowWallMs = dec16Earlier)
            assertTrue(prefs.expireElapsedFocusedTimers(nowWallMs = bEnd + 1_000L))
            assertTrue(prefs.getSnapshot().focusedContentSettings.browserTimerExhausted)

            val bootReceiver = FocusedContentBootReceiver()
            bootReceiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
            val deadline2 = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < deadline2 &&
                prefs.getSnapshot().focusedContentSettings.browserTimerDateIso != todayIso
            ) {
                kotlinx.coroutines.delay(40L)
            }

            val restoredAfterBoot = prefs.getSnapshot().focusedContentSettings
            assertTrue(restoredAfterBoot.browserEnabled)
            assertEquals(15, restoredAfterBoot.browserTimerMinutes)
            assertFalse(restoredAfterBoot.browserTimerExhausted)
            assertEquals(todayIso, restoredAfterBoot.browserTimerDateIso)

            prefs.setFocusedSocialEnabled(false)
            prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.SOCIAL, 0)
            prefs.setFocusedBrowserEnabled(false)
            prefs.setFocusedCategoryTimerMinutes(FocusedContentCategory.BROWSER, 0)
        }
        Unit
    }

    @Test
    fun instagramHomeFeed_detectsVisibleInlineReelAndIgnoresOrdinaryPostsCaptionsStoriesCommentsAndNonHomeScreens() {
        val pkg = SocialPlatform.INSTAGRAM.primaryPackage
        val socialSettings = FocusedContentSettings(
            socialEnabled = true,
            instagramBlockReels = true
        )
        val screenBounds = Rect(0, 0, 1080, 1920)

        fun buildBaseHomeTree(includeFeedAndTabs: Boolean = true): AccessibilityNodeInfo {
            val root = makeNode(pkg, viewId = "$pkg:id/root", bounds = screenBounds)
            if (includeFeedAndTabs) {
                val storiesTray = makeNode(pkg, viewId = "$pkg:id/stories_tray", bounds = Rect(0, 120, 1080, 320))
                addChild(storiesTray, makeNode(pkg, contentDesc = "Your story", bounds = Rect(16, 130, 180, 310)))
                addChild(root, storiesTray)

                val tabBar = makeNode(pkg, viewId = "$pkg:id/tab_bar", bounds = Rect(0, 1800, 1080, 1920))
                addChild(tabBar, makeNode(pkg, viewId = "$pkg:id/feed_tab", contentDesc = "Home", selected = true, clickable = true, bounds = Rect(0, 1800, 216, 1920)))
                addChild(tabBar, makeNode(pkg, viewId = "$pkg:id/clips_tab", contentDesc = "Reels", selected = false, clickable = true, bounds = Rect(648, 1800, 864, 1920)))
                addChild(root, tabBar)
            }
            return root
        }

        // 1. Visible Home-feed inline Reel ("Reel by @creator") -> detected as Home feed Reel
        val homeInlineReelRoot = buildBaseHomeTree()
        val feedRv1 = makeNode(pkg, viewId = "$pkg:id/feed_recycler_view", bounds = Rect(0, 320, 1080, 1800))
        addChild(feedRv1, makeNode(pkg, contentDesc = "Reel by creator_one", bounds = Rect(0, 360, 1080, 1460)))
        addChild(homeInlineReelRoot, feedRv1)

        val inlineReelSnapshot = FocusedContentNodeExtractor.extract(pkg, homeInlineReelRoot)!!
        assertTrue(inlineReelSnapshot.isInstagramHomeFeedReelVisible)
        assertTrue(FocusedContentRuleEngine.isInstagramReelsScreen(inlineReelSnapshot))
        assertEquals(
            RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
            FocusedContentRuleEngine.evaluate(inlineReelSnapshot, socialSettings, emptyList(), emptyList()).action
        )

        // 2. Visible Home-feed inline Reel detected via Video + Sound toggle
        val homeVideoAudioRoot = buildBaseHomeTree()
        val feedRv2 = makeNode(pkg, viewId = "$pkg:id/feed_recycler_view", bounds = Rect(0, 320, 1080, 1800))
        addChild(feedRv2, makeNode(pkg, viewId = "$pkg:id/feed_video_view", contentDesc = "Video by creator_two", bounds = Rect(0, 360, 1080, 1460)))
        addChild(feedRv2, makeNode(pkg, viewId = "$pkg:id/audio_toggle_button", contentDesc = "Turn sound on", clickable = true, bounds = Rect(960, 1360, 1050, 1450)))
        addChild(homeVideoAudioRoot, feedRv2)

        val videoAudioSnapshot = FocusedContentNodeExtractor.extract(pkg, homeVideoAudioRoot)!!
        assertTrue(videoAudioSnapshot.isInstagramHomeFeedReelVisible)
        assertTrue(FocusedContentRuleEngine.isInstagramReelsScreen(videoAudioSnapshot))

        // 3. Ordinary Home-feed photo + caption mentioning "reel" + unselected Reels nav tab -> NOT a Reel
        val homePhotoRoot = buildBaseHomeTree()
        val feedRvPhoto = makeNode(pkg, viewId = "$pkg:id/feed_recycler_view", bounds = Rect(0, 320, 1080, 1800))
        addChild(feedRvPhoto, makeNode(pkg, contentDesc = "Photo by best_friend", bounds = Rect(0, 360, 1080, 1360)))
        addChild(feedRvPhoto, makeNode(pkg, viewId = "$pkg:id/row_feed_caption", text = "New reel coming tomorrow!", bounds = Rect(24, 1380, 1000, 1480)))
        addChild(homePhotoRoot, feedRvPhoto)

        val photoSnapshot = FocusedContentNodeExtractor.extract(pkg, homePhotoRoot)!!
        assertFalse(photoSnapshot.isInstagramHomeFeedReelVisible)
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(photoSnapshot))
        assertEquals(
            RestrictionEnforcementAction.NONE,
            FocusedContentRuleEngine.evaluate(photoSnapshot, socialSettings, emptyList(), emptyList()).action
        )

        // 4. Barely peeking offscreen Reel at bottom of Home feed (< 20% height visible) -> NOT counted yet
        val homePeekingReelRoot = buildBaseHomeTree()
        val feedRvPeek = makeNode(pkg, viewId = "$pkg:id/feed_recycler_view", bounds = Rect(0, 320, 1080, 1800))
        addChild(feedRvPeek, makeNode(pkg, contentDesc = "Photo by friend_two", bounds = Rect(0, 340, 1080, 1340)))
        addChild(feedRvPeek, makeNode(pkg, viewId = "$pkg:id/clips_video_container", contentDesc = "Reel by creator_three", bounds = Rect(0, 1800, 1080, 2700)))
        addChild(homePeekingReelRoot, feedRvPeek)

        val peekingSnapshot = FocusedContentNodeExtractor.extract(pkg, homePeekingReelRoot)!!
        assertFalse(peekingSnapshot.isInstagramHomeFeedReelVisible)
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(peekingSnapshot))

        // 5. Comments sheet open over an inline Home-feed Reel -> paused (not counted as watching Reel)
        val homeCommentsRoot = buildBaseHomeTree()
        val feedRvComments = makeNode(pkg, viewId = "$pkg:id/feed_recycler_view", bounds = Rect(0, 320, 1080, 1800))
        addChild(feedRvComments, makeNode(pkg, contentDesc = "Reel by creator_one", bounds = Rect(0, 360, 1080, 760)))
        addChild(homeCommentsRoot, feedRvComments)
        addChild(homeCommentsRoot, makeNode(pkg, viewId = "$pkg:id/comments_list", bounds = Rect(0, 760, 1080, 1800)))

        val commentsSnapshot = FocusedContentNodeExtractor.extract(pkg, homeCommentsRoot)!!
        assertFalse(commentsSnapshot.isInstagramHomeFeedReelVisible)
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(commentsSnapshot))

        // 6. Stories viewer (`reel_viewer_root`) -> NOT treated as Reels
        val storiesRoot = makeNode(pkg, viewId = "$pkg:id/reel_viewer_root", bounds = screenBounds)
        addChild(storiesRoot, makeNode(pkg, contentDesc = "Story by alice", bounds = screenBounds))
        val storiesSnapshot = FocusedContentNodeExtractor.extract(pkg, storiesRoot)!!
        assertFalse(storiesSnapshot.isInstagramHomeFeedReelVisible)
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(storiesSnapshot))

        // 7. Explore / Profile / Chat thread containing reel previews -> NOT treated as Reels
        val exploreRoot = makeNode(pkg, viewId = "$pkg:id/explore_grid", bounds = screenBounds)
        addChild(exploreRoot, makeNode(pkg, contentDesc = "Reel by someone", bounds = Rect(0, 200, 540, 900)))
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(FocusedContentNodeExtractor.extract(pkg, exploreRoot)!!))

        val profileRoot = makeNode(pkg, viewId = "$pkg:id/profile_header", bounds = screenBounds)
        addChild(profileRoot, makeNode(pkg, viewId = "$pkg:id/clips_video_container", bounds = Rect(0, 700, 360, 1300)))
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(FocusedContentNodeExtractor.extract(pkg, profileRoot)!!))

        val chatRoot = makeNode(pkg, viewId = "$pkg:id/direct_thread_recycler_view", bounds = screenBounds)
        addChild(chatRoot, makeNode(pkg, contentDesc = "Reel by creator_shared", bounds = Rect(120, 600, 620, 1200)))
        assertFalse(FocusedContentRuleEngine.isInstagramReelsScreen(FocusedContentNodeExtractor.extract(pkg, chatRoot)!!))

        // 8. Dedicated Reels viewer (`clips_viewer_view_pager`) -> detected as dedicated viewer (not inline flag)
        val dedicatedRoot = makeNode(pkg, viewId = "$pkg:id/clips_viewer_view_pager", bounds = screenBounds)
        val dedicatedSnapshot = FocusedContentNodeExtractor.extract(pkg, dedicatedRoot)!!
        assertFalse(dedicatedSnapshot.isInstagramHomeFeedReelVisible)
        assertTrue(FocusedContentRuleEngine.isInstagramReelsScreen(dedicatedSnapshot))
    }

    private fun localTimestamp(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Long {
        return java.util.Calendar.getInstance().apply {
            set(year, month, day, hour, minute, second)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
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
