package com.example.domain.focused

import android.content.pm.PackageManager
import com.example.data.local.FocusedWebsiteEntity
import com.example.data.local.FocusedYouTubeChannelEntity

/**
 * Registry of supported Android browsers whose address bar exposes a readable URL node via
 * Accessibility APIs without requiring network inspection or VPN permissions.
 */
object SupportedBrowsers {

    val specs: List<SupportedBrowserSpec> = listOf(
        SupportedBrowserSpec(
            packageName = "com.android.chrome",
            displayName = "Google Chrome",
            urlBarViewIds = listOf("com.android.chrome:id/url_bar")
        ),
        SupportedBrowserSpec(
            packageName = "com.chrome.beta",
            displayName = "Chrome Beta",
            urlBarViewIds = listOf("com.chrome.beta:id/url_bar")
        ),
        SupportedBrowserSpec(
            packageName = "com.brave.browser",
            displayName = "Brave",
            urlBarViewIds = listOf("com.brave.browser:id/url_bar")
        ),
        SupportedBrowserSpec(
            packageName = "com.microsoft.emmx",
            displayName = "Microsoft Edge",
            urlBarViewIds = listOf("com.microsoft.emmx:id/url_bar")
        ),
        SupportedBrowserSpec(
            packageName = "org.mozilla.firefox",
            displayName = "Firefox",
            urlBarViewIds = listOf(
                "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
                "org.mozilla.firefox:id/url_bar_title"
            )
        ),
        SupportedBrowserSpec(
            packageName = "org.mozilla.firefox_beta",
            displayName = "Firefox Beta",
            urlBarViewIds = listOf(
                "org.mozilla.firefox_beta:id/mozac_browser_toolbar_url_view",
                "org.mozilla.firefox_beta:id/url_bar_title"
            )
        ),
        SupportedBrowserSpec(
            packageName = "org.mozilla.focus",
            displayName = "Firefox Focus",
            urlBarViewIds = listOf(
                "org.mozilla.focus:id/mozac_browser_toolbar_url_view",
                "org.mozilla.focus:id/display_url"
            )
        ),
        SupportedBrowserSpec(
            packageName = "com.sec.android.app.sbrowser",
            displayName = "Samsung Internet",
            urlBarViewIds = listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text")
        ),
        SupportedBrowserSpec(
            packageName = "com.opera.browser",
            displayName = "Opera",
            urlBarViewIds = listOf("com.opera.browser:id/url_field")
        ),
        SupportedBrowserSpec(
            packageName = "com.opera.mini.native",
            displayName = "Opera Mini",
            urlBarViewIds = listOf("com.opera.mini.native:id/url_field")
        ),
        SupportedBrowserSpec(
            packageName = "com.vivaldi.browser",
            displayName = "Vivaldi",
            urlBarViewIds = listOf("com.vivaldi.browser:id/url_bar")
        ),
        SupportedBrowserSpec(
            packageName = "com.duckduckgo.mobile.android",
            displayName = "DuckDuckGo",
            urlBarViewIds = listOf(
                "com.duckduckgo.mobile.android:id/omnibarTextInput",
                "com.duckduckgo.mobile.android:id/omnibarTextInputView"
            )
        ),
        SupportedBrowserSpec(
            packageName = "com.kiwibrowser.browser",
            displayName = "Kiwi Browser",
            urlBarViewIds = listOf("com.kiwibrowser.browser:id/url_bar")
        ),
        SupportedBrowserSpec(
            packageName = "org.cromite.cromite",
            displayName = "Cromite",
            urlBarViewIds = listOf("org.cromite.cromite:id/url_bar")
        )
    )

    private val byPackage: Map<String, SupportedBrowserSpec> = specs.associateBy { it.packageName }

    fun findByPackage(packageName: String): SupportedBrowserSpec? = byPackage[packageName]

    fun isSupportedBrowser(packageName: String): Boolean = packageName in byPackage

    fun detectInstalledBrowsers(pm: PackageManager): List<SupportedBrowserStatus> {
        return specs.map { spec ->
            val version = resolveVersionOrNull(pm, spec.packageName)
            SupportedBrowserStatus(
                spec = spec,
                isInstalled = version != null,
                versionName = version.orEmpty()
            )
        }
    }

    fun detectPlatformInstall(
        pm: PackageManager,
        packageNames: List<String>,
        displayName: String
    ): PlatformInstallInfo {
        for (pkg in packageNames) {
            val version = resolveVersionOrNull(pm, pkg)
            if (version != null) {
                return PlatformInstallInfo(
                    packageName = pkg,
                    displayName = displayName,
                    isInstalled = true,
                    versionName = version
                )
            }
        }
        return PlatformInstallInfo(
            packageName = packageNames.first(),
            displayName = displayName,
            isInstalled = false,
            versionName = ""
        )
    }

    @Suppress("DEPRECATION")
    private fun resolveVersionOrNull(pm: PackageManager, packageName: String): String? {
        return runCatching {
            val info = pm.getPackageInfo(packageName, 0)
            info.versionName.orEmpty()
        }.getOrNull()
    }
}

/**
 * Pure Kotlin status resolver that strictly honors real device state:
 * - Never displays [FocusedContentStatus.ACTIVE] when permission is revoked, the service is
 *   disconnected, or the target app / supported browser is not installed.
 */
object FocusedContentStatusEvaluator {

    fun youtubeStatus(
        settings: FocusedContentSettings,
        env: FocusedContentEnvironment
    ): FocusedContentStatus {
        if (!env.youtubeInstall.isInstalled) return FocusedContentStatus.UNSUPPORTED
        if (!settings.youtubeEnabled || (!settings.youtubeBlockShorts && !settings.youtubeApprovedChannelsOnly)) {
            return FocusedContentStatus.INACTIVE
        }
        return serviceBackedStatus(env)
    }

    fun socialPlatformStatus(
        platform: SocialPlatform,
        settings: FocusedContentSettings,
        env: FocusedContentEnvironment
    ): FocusedContentStatus {
        val installed = env.socialInstalls[platform]?.isInstalled == true
        if (!installed) return FocusedContentStatus.UNSUPPORTED
        val platformEnabled = when (platform) {
            SocialPlatform.INSTAGRAM -> settings.instagramBlockReels
            SocialPlatform.FACEBOOK -> settings.facebookBlockReels
            SocialPlatform.SNAPCHAT -> settings.snapchatBlockSpotlight
        }
        if (!settings.socialEnabled || !platformEnabled) return FocusedContentStatus.INACTIVE
        return serviceBackedStatus(env)
    }

    fun socialCategoryStatus(
        settings: FocusedContentSettings,
        env: FocusedContentEnvironment
    ): FocusedContentStatus {
        val anyInstalled = env.socialInstalls.values.any { it.isInstalled }
        if (!anyInstalled) return FocusedContentStatus.UNSUPPORTED
        val anyRuleEnabled = settings.instagramBlockReels ||
            settings.facebookBlockReels ||
            settings.snapchatBlockSpotlight
        if (!settings.socialEnabled || !anyRuleEnabled) return FocusedContentStatus.INACTIVE

        val anyEnabledInstalled = (settings.instagramBlockReels && env.socialInstalls[SocialPlatform.INSTAGRAM]?.isInstalled == true) ||
            (settings.facebookBlockReels && env.socialInstalls[SocialPlatform.FACEBOOK]?.isInstalled == true) ||
            (settings.snapchatBlockSpotlight && env.socialInstalls[SocialPlatform.SNAPCHAT]?.isInstalled == true)
        if (!anyEnabledInstalled) return FocusedContentStatus.UNSUPPORTED
        return serviceBackedStatus(env)
    }

    fun browserStatus(
        settings: FocusedContentSettings,
        websites: List<FocusedWebsiteEntity>,
        env: FocusedContentEnvironment
    ): FocusedContentStatus {
        if (!env.hasAnySupportedBrowserInstalled) return FocusedContentStatus.UNSUPPORTED
        if (!settings.browserEnabled) return FocusedContentStatus.INACTIVE
        val hasRuleForMode = when (settings.browserMode) {
            BrowserFilterMode.BLOCKLIST -> websites.any { it.listTypeEnum == WebsiteListType.BLOCKLIST }
            BrowserFilterMode.ALLOWLIST -> true // Allowlist mode restricts all non-allowlisted sites even when empty
        }
        if (!hasRuleForMode) return FocusedContentStatus.INACTIVE
        return serviceBackedStatus(env)
    }

    fun overallStatus(
        settings: FocusedContentSettings,
        websites: List<FocusedWebsiteEntity>,
        env: FocusedContentEnvironment
    ): FocusedContentStatus {
        val statuses = listOf(
            youtubeStatus(settings, env),
            socialCategoryStatus(settings, env),
            browserStatus(settings, websites, env)
        )
        return when {
            statuses.any { it == FocusedContentStatus.ACTIVE } -> FocusedContentStatus.ACTIVE
            statuses.any { it == FocusedContentStatus.PERMISSION_REQUIRED } -> FocusedContentStatus.PERMISSION_REQUIRED
            statuses.any { it == FocusedContentStatus.SERVICE_UNAVAILABLE } -> FocusedContentStatus.SERVICE_UNAVAILABLE
            statuses.all { it == FocusedContentStatus.UNSUPPORTED } -> FocusedContentStatus.UNSUPPORTED
            else -> FocusedContentStatus.INACTIVE
        }
    }

    private fun serviceBackedStatus(env: FocusedContentEnvironment): FocusedContentStatus {
        if (!env.isAccessibilityEnabledInSettings) return FocusedContentStatus.PERMISSION_REQUIRED
        if (!env.isAccessibilityServiceConnected) return FocusedContentStatus.SERVICE_UNAVAILABLE
        return FocusedContentStatus.ACTIVE
    }
}

/**
 * High-level YouTube screen / playback state derived from fresh accessibility inspection.
 * Browse screens (Home, Search, Subscriptions, Channel pages) are ALWAYS allowed.
 */
enum class YouTubeSurfaceState {
    BROWSE,
    WATCH_PLAYER,
    MINIPLAYER,
    SHORTS,
    PIP
}

/**
 * Structured creator identity extracted exclusively from the currently playing video's owner header.
 * Never populated from video titles or recommended/Up-Next cards.
 */
data class YouTubeChannelIdentity(
    val channelId: String? = null,
    val handle: String? = null,
    val exactDisplayName: String? = null,
    val isFromActiveWatchOwner: Boolean = false
) {
    val hasAnyIdentity: Boolean
        get() = !channelId.isNullOrBlank() || !handle.isNullOrBlank() || !exactDisplayName.isNullOrBlank()

    val bestLabel: String
        get() = exactDisplayName?.takeIf { it.isNotBlank() }
            ?: handle?.takeIf { it.isNotBlank() }
            ?: channelId?.takeIf { it.isNotBlank() }
            ?: ""
}

enum class YouTubePlaybackVerification {
    NONE,
    APPROVED,
    RESTRICTED_UNAPPROVED,
    RESTRICTED_UNVERIFIED,
    RESTRICTED_SHORTS
}

enum class YouTubePipTransition {
    NONE,
    ENTERED_PIP,
    STAYED_IN_PIP,
    LEFT_PIP
}

/**
 * Tracks the active YouTube playback and PiP verification state across window/content transitions
 * without reusing stale accessibility nodes.
 */
data class YouTubeSessionState(
    val surfaceState: YouTubeSurfaceState = YouTubeSurfaceState.BROWSE,
    val verification: YouTubePlaybackVerification = YouTubePlaybackVerification.NONE,
    val matchedApprovedIdentifier: String? = null,
    val lastWatchVideoSignature: String = "",
    val lastVerifiedElapsedMs: Long = 0L,
    val watchUnverifiedSinceElapsedMs: Long = 0L,
    val isInPip: Boolean = false
)

data class YouTubeEvaluationOutcome(
    val decision: FocusedContentDecision = FocusedContentDecision(),
    val updatedState: YouTubeSessionState = YouTubeSessionState(),
    val pipTransition: YouTubePipTransition = YouTubePipTransition.NONE,
    val needsMetadataRecheck: Boolean = false
)

/**
 * Pure Kotlin snapshot of the minimal non-sensitive signals extracted from the active window
 * of a targeted app by [com.example.guard.FocusedContentNodeExtractor].
 */
data class WindowInspectionSnapshot(
    val packageName: String,
    val viewIds: Set<String> = emptySet(),
    val selectedTabDescriptions: Set<String> = emptySet(),
    val youtubeDetectedChannelCandidates: List<String> = emptyList(),
    val isYouTubeWatchScreen: Boolean = false,
    val youtubeSurfaceState: YouTubeSurfaceState = YouTubeSurfaceState.BROWSE,
    val youtubeActiveWatchChannel: YouTubeChannelIdentity? = null,
    val youtubeActiveVideoSignature: String = "",
    val isYouTubeInPip: Boolean = false,
    val browserUrlBarText: String? = null,
    val isBrowserUrlBarFocused: Boolean = false,
    val isInstagramHomeFeedReelVisible: Boolean = false
)

enum class RestrictionEnforcementAction {
    NONE,
    NAVIGATE_BACK,
    SILENT_SWITCH_IN_APP,
    SHOW_SHIELD,
    RESTRICT_YOUTUBE_PLAYBACK,
    RESTRICT_YOUTUBE_PIP
}

data class FocusedContentDecision(
    val action: RestrictionEnforcementAction = RestrictionEnforcementAction.NONE,
    val title: String = "",
    val reasonKey: String = "",
    val detail: String = ""
)

enum class InstagramSurfaceContext {
    UNKNOWN,
    HOME,
    EXPLORE,
    PROFILE,
    DIRECT_INBOX,
    CHAT_THREAD,
    REELS
}

enum class SnapchatSurfaceContext {
    UNKNOWN,
    MESSAGES_LIST,
    CHAT_THREAD,
    OTHER,
    SPOTLIGHT
}

/**
 * Pure Kotlin rule evaluation engine shared by [com.example.guard.GuardAccessibilityService]
 * and local JVM/Robolectric tests.
 */
object FocusedContentRuleEngine {

    /**
     * Brief window allowing YouTube's watch metadata header to finish inflating right after
     * tapping a video before treating missing channel identity as unverified.
     */
    const val WATCH_METADATA_SETTLE_MS = 1_200L

    /**
     * While the user stays continuously inside the same watch session (e.g. rotating an already
     * verified approved video into landscape fullscreen where YouTube hides the metadata header),
     * preserve that video's approval until the video changes or watch playback ends.
     */
    const val FULLSCREEN_APPROVAL_HOLD_MS = 4 * 60 * 60 * 1_000L

    private val YOUTUBE_SHORTS_VIEW_IDS = setOf(
        "reel_recycler",
        "reel_watch_fragment_root",
        "reel_player_page_container",
        "reel_progress_bar",
        "shorts_player_container",
        "reel_dyn_remix",
        "reel_player_overlay",
        "reel_watch_player"
    )

    private val INSTAGRAM_REELS_VIEW_IDS = setOf(
        "clips_viewer_view_pager",
        "clips_video_container",
        "clips_swipe_refresh_container",
        "clips_author_info_component",
        "reels_viewer_root",
        "clips_media_info_container"
    )

    private val FACEBOOK_REELS_VIEW_IDS = setOf(
        "fb_shorts_viewer",
        "fb_shorts_unified_player",
        "reels_viewer",
        "shorts_video_container",
        "fb_shorts_video_player",
        "fb_shorts_pager",
        "fb_shorts_container",
        "reels_player_container",
        "fb_shorts_viewer_container"
    )

    private val SNAPCHAT_SPOTLIGHT_VIEW_IDS = setOf(
        "spotlight_feed",
        "spotlight_view",
        "opera_spotlight",
        "spotlight_story_viewer",
        "spotlight_player_container"
    )

    private val INSTAGRAM_CHAT_THREAD_VIEW_IDS = setOf(
        "direct_thread_recycler_view",
        "direct_thread_content_view",
        "row_thread_composer_edittext",
        "thread_title",
        "direct_thread_messages_list",
        "direct_thread_composer"
    )

    private val INSTAGRAM_DIRECT_INBOX_VIEW_IDS = setOf(
        "direct_inbox_recycler_view",
        "inbox_refreshable_thread_list_recyclerview",
        "direct_inbox_search_row"
    )

    private val INSTAGRAM_EXPLORE_VIEW_IDS = setOf(
        "explore_grid",
        "discovery_grid",
        "action_bar_search_edit_text",
        "search_edit_text"
    )

    private val INSTAGRAM_PROFILE_VIEW_IDS = setOf(
        "profile_header",
        "profile_tabs_container",
        "row_profile_header",
        "profile_scoreboard"
    )

    private val INSTAGRAM_HOME_VIEW_IDS = setOf(
        "stories_tray",
        "feed_recycler_view",
        "main_feed_container",
        "action_bar_inbox_button",
        "direct_inbox_button"
    )

    private val SNAPCHAT_CHAT_THREAD_VIEW_IDS = setOf(
        "chat_message_list",
        "chat_input_text_field",
        "input_bar_edit_text",
        "chat_header_title"
    )

    private val SNAPCHAT_MESSAGES_LIST_VIEW_IDS = setOf(
        "friends_feed",
        "feed_recycler_view"
    )

    /**
     * Stateful YouTube evaluation that handles:
     * - Content-only restriction (never blocks YouTube launch, Home, Search, Subscriptions, or Channel pages).
     * - Strict channel verification (Channel ID > @handle > exact full display name; no partial matching).
     * - Fail-closed handling when active video playback has missing/unrecognized channel identity.
     * - Explicit Picture-in-Picture (PiP) entry/exit state tracking.
     */
    fun evaluateYouTube(
        snapshot: WindowInspectionSnapshot,
        settings: FocusedContentSettings,
        approvedChannels: List<FocusedYouTubeChannelEntity>,
        previousState: YouTubeSessionState,
        nowElapsedMs: Long
    ): YouTubeEvaluationOutcome {
        if (!snapshot.packageName.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true) ||
            !settings.youtubeEnabled
        ) {
            val leftPip = if (previousState.isInPip) YouTubePipTransition.LEFT_PIP else YouTubePipTransition.NONE
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = YouTubeSessionState(),
                pipTransition = leftPip
            )
        }

        val resolvedSurface = resolveYouTubeSurfaceState(snapshot)
        val inPipNow = resolvedSurface == YouTubeSurfaceState.PIP || snapshot.isYouTubeInPip
        val pipTransition = when {
            !previousState.isInPip && inPipNow -> YouTubePipTransition.ENTERED_PIP
            previousState.isInPip && inPipNow -> YouTubePipTransition.STAYED_IN_PIP
            previousState.isInPip && !inPipNow -> YouTubePipTransition.LEFT_PIP
            else -> YouTubePipTransition.NONE
        }

        // 1. YouTube Shorts — restricted when Shorts blocking is active, OR when Approved Channels Only
        //    identifies an unapproved Shorts creator.
        if (resolvedSurface == YouTubeSurfaceState.SHORTS) {
            if (settings.youtubeBlockShorts) {
                return YouTubeEvaluationOutcome(
                    decision = FocusedContentDecision(
                        action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
                        title = "YouTube Shorts",
                        reasonKey = REASON_YOUTUBE_SHORTS,
                        detail = "YouTube Shorts is restricted by Focused Content."
                    ),
                    updatedState = YouTubeSessionState(
                        surfaceState = YouTubeSurfaceState.SHORTS,
                        verification = YouTubePlaybackVerification.RESTRICTED_SHORTS,
                        isInPip = false
                    ),
                    pipTransition = pipTransition
                )
            }
            if (settings.youtubeApprovedChannelsOnly) {
                val shortsIdentity = resolveEffectiveWatchIdentity(snapshot)
                if (shortsIdentity != null && shortsIdentity.hasAnyIdentity) {
                    val matched = matchApprovedChannel(shortsIdentity, approvedChannels)
                    return if (matched != null) {
                        YouTubeEvaluationOutcome(
                            decision = FocusedContentDecision(),
                            updatedState = YouTubeSessionState(
                                surfaceState = YouTubeSurfaceState.SHORTS,
                                verification = YouTubePlaybackVerification.APPROVED,
                                matchedApprovedIdentifier = matched.channelIdentifier,
                                lastVerifiedElapsedMs = nowElapsedMs,
                                isInPip = false
                            ),
                            pipTransition = pipTransition
                        )
                    } else {
                        YouTubeEvaluationOutcome(
                            decision = FocusedContentDecision(
                                action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
                                title = "YouTube Focus",
                                reasonKey = REASON_YOUTUBE_CHANNEL,
                                detail = shortsIdentity.bestLabel
                            ),
                            updatedState = YouTubeSessionState(
                                surfaceState = YouTubeSurfaceState.SHORTS,
                                verification = YouTubePlaybackVerification.RESTRICTED_UNAPPROVED,
                                matchedApprovedIdentifier = null,
                                lastVerifiedElapsedMs = nowElapsedMs,
                                isInPip = false
                            ),
                            pipTransition = pipTransition
                        )
                    }
                }
            }
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = YouTubeSessionState(
                    surfaceState = YouTubeSurfaceState.SHORTS,
                    verification = YouTubePlaybackVerification.NONE,
                    isInPip = false
                ),
                pipTransition = pipTransition
            )
        }

        // 2. Picture-in-Picture (PiP) playback state — separate from normal browse/watch.
        if (inPipNow) {
            val stillApprovedInConfig = previousState.verification == YouTubePlaybackVerification.APPROVED &&
                !previousState.matchedApprovedIdentifier.isNullOrBlank() &&
                approvedChannels.any {
                    it.channelIdentifier.equals(previousState.matchedApprovedIdentifier, ignoreCase = true)
                }

            val shouldRestrictPip = when {
                previousState.verification == YouTubePlaybackVerification.RESTRICTED_SHORTS &&
                    settings.youtubeBlockShorts -> true
                settings.youtubeApprovedChannelsOnly -> !stillApprovedInConfig
                else -> false
            }

            if (shouldRestrictPip) {
                return YouTubeEvaluationOutcome(
                    decision = FocusedContentDecision(
                        action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PIP,
                        title = "YouTube Picture-in-Picture",
                        reasonKey = REASON_YOUTUBE_PIP,
                        detail = "Picture-in-Picture playback is restricted for unapproved or unverified YouTube videos."
                    ),
                    updatedState = previousState.copy(
                        surfaceState = YouTubeSurfaceState.PIP,
                        verification = if (previousState.verification == YouTubePlaybackVerification.NONE) {
                            YouTubePlaybackVerification.RESTRICTED_UNVERIFIED
                        } else {
                            previousState.verification
                        },
                        isInPip = true
                    ),
                    pipTransition = pipTransition
                )
            }

            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = previousState.copy(
                    surfaceState = YouTubeSurfaceState.PIP,
                    isInPip = true
                ),
                pipTransition = pipTransition
            )
        }

        // 3. Browse screens (Home, Search, Subscriptions, Channel pages) — ALWAYS allowed!
        if (resolvedSurface == YouTubeSurfaceState.BROWSE) {
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = YouTubeSessionState(
                    surfaceState = YouTubeSurfaceState.BROWSE,
                    verification = YouTubePlaybackVerification.NONE,
                    isInPip = false
                ),
                pipTransition = pipTransition
            )
        }

        // 4. Miniplayer — keep approved video playing; dismiss restricted or unverified miniplayer.
        if (resolvedSurface == YouTubeSurfaceState.MINIPLAYER) {
            if (!settings.youtubeApprovedChannelsOnly) {
                return YouTubeEvaluationOutcome(
                    decision = FocusedContentDecision(),
                    updatedState = previousState.copy(
                        surfaceState = YouTubeSurfaceState.MINIPLAYER,
                        isInPip = false
                    ),
                    pipTransition = pipTransition
                )
            }
            val stillApproved = previousState.verification == YouTubePlaybackVerification.APPROVED &&
                !previousState.matchedApprovedIdentifier.isNullOrBlank() &&
                approvedChannels.any {
                    it.channelIdentifier.equals(previousState.matchedApprovedIdentifier, ignoreCase = true)
                }
            if (stillApproved) {
                return YouTubeEvaluationOutcome(
                    decision = FocusedContentDecision(),
                    updatedState = previousState.copy(
                        surfaceState = YouTubeSurfaceState.MINIPLAYER,
                        isInPip = false
                    ),
                    pipTransition = pipTransition
                )
            }
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(
                    action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
                    title = "YouTube Focus",
                    reasonKey = REASON_YOUTUBE_MINIPLAYER,
                    detail = "Restricted YouTube miniplayer playback dismissed."
                ),
                updatedState = previousState.copy(
                    surfaceState = YouTubeSurfaceState.MINIPLAYER,
                    verification = if (previousState.verification == YouTubePlaybackVerification.RESTRICTED_UNAPPROVED) {
                        YouTubePlaybackVerification.RESTRICTED_UNAPPROVED
                    } else {
                        YouTubePlaybackVerification.RESTRICTED_UNVERIFIED
                    },
                    isInPip = false
                ),
                pipTransition = pipTransition
            )
        }

        // 5. Active Watch Player — enforce approved-channels-only if enabled.
        if (!settings.youtubeApprovedChannelsOnly) {
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = YouTubeSessionState(
                    surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                    verification = YouTubePlaybackVerification.NONE,
                    lastWatchVideoSignature = snapshot.youtubeActiveVideoSignature,
                    isInPip = false
                ),
                pipTransition = pipTransition
            )
        }

        val effectiveIdentity = resolveEffectiveWatchIdentity(snapshot)
        val currentSignature = snapshot.youtubeActiveVideoSignature
        val videoChanged = currentSignature.isNotBlank() &&
            previousState.lastWatchVideoSignature.isNotBlank() &&
            currentSignature != previousState.lastWatchVideoSignature

        if (effectiveIdentity != null && effectiveIdentity.hasAnyIdentity) {
            val matched = matchApprovedChannel(effectiveIdentity, approvedChannels)
            return if (matched != null) {
                YouTubeEvaluationOutcome(
                    decision = FocusedContentDecision(),
                    updatedState = YouTubeSessionState(
                        surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                        verification = YouTubePlaybackVerification.APPROVED,
                        matchedApprovedIdentifier = matched.channelIdentifier,
                        lastWatchVideoSignature = currentSignature.ifBlank { effectiveIdentity.bestLabel },
                        lastVerifiedElapsedMs = nowElapsedMs,
                        watchUnverifiedSinceElapsedMs = 0L,
                        isInPip = false
                    ),
                    pipTransition = pipTransition
                )
            } else {
                YouTubeEvaluationOutcome(
                    decision = FocusedContentDecision(
                        action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
                        title = "YouTube Focus",
                        reasonKey = REASON_YOUTUBE_CHANNEL,
                        detail = effectiveIdentity.bestLabel
                    ),
                    updatedState = YouTubeSessionState(
                        surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                        verification = YouTubePlaybackVerification.RESTRICTED_UNAPPROVED,
                        matchedApprovedIdentifier = null,
                        lastWatchVideoSignature = currentSignature,
                        lastVerifiedElapsedMs = nowElapsedMs,
                        watchUnverifiedSinceElapsedMs = 0L,
                        isInPip = false
                    ),
                    pipTransition = pipTransition
                )
            }
        }

        // Missing or incomplete channel identity on active watch player:
        // Case A: User was ALREADY watching an approved video and rotated to fullscreen (hiding owner header),
        // or just expanded an approved PiP back into fullscreen without switching videos.
        val sameApprovedWatchSession = !videoChanged &&
            previousState.verification == YouTubePlaybackVerification.APPROVED &&
            (previousState.surfaceState == YouTubeSurfaceState.WATCH_PLAYER ||
                previousState.surfaceState == YouTubeSurfaceState.PIP) &&
            !previousState.matchedApprovedIdentifier.isNullOrBlank() &&
            approvedChannels.any {
                it.channelIdentifier.equals(previousState.matchedApprovedIdentifier, ignoreCase = true)
            } &&
            (nowElapsedMs - previousState.lastVerifiedElapsedMs) in 0L..FULLSCREEN_APPROVAL_HOLD_MS

        if (sameApprovedWatchSession) {
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = previousState.copy(
                    surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                    isInPip = false
                ),
                pipTransition = pipTransition
            )
        }

        // Case A2: Same watch session already known to be unapproved/unverified (e.g., rotated to fullscreen
        // or timer expired while controls are hidden): restrict immediately without another settle wait.
        if (!videoChanged &&
            previousState.surfaceState == YouTubeSurfaceState.WATCH_PLAYER &&
            (previousState.verification == YouTubePlaybackVerification.RESTRICTED_UNAPPROVED ||
                previousState.verification == YouTubePlaybackVerification.RESTRICTED_UNVERIFIED)
        ) {
            val isUnapproved = previousState.verification == YouTubePlaybackVerification.RESTRICTED_UNAPPROVED
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(
                    action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
                    title = "YouTube Focus",
                    reasonKey = if (isUnapproved) REASON_YOUTUBE_CHANNEL else REASON_YOUTUBE_UNVERIFIED_CHANNEL,
                    detail = if (isUnapproved) "Unapproved YouTube channel" else "Channel identity could not be verified."
                ),
                updatedState = previousState.copy(
                    surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                    isInPip = false
                ),
                pipTransition = pipTransition
            )
        }

        // Case B: Brief metadata settle window when opening a video so fast layout inflation doesn't
        // falsely interrupt an approved creator before YouTube renders the owner row.
        val unverifiedStart = if (previousState.watchUnverifiedSinceElapsedMs > 0L && !videoChanged) {
            previousState.watchUnverifiedSinceElapsedMs
        } else {
            nowElapsedMs
        }
        if ((nowElapsedMs - unverifiedStart) < WATCH_METADATA_SETTLE_MS) {
            return YouTubeEvaluationOutcome(
                decision = FocusedContentDecision(),
                updatedState = YouTubeSessionState(
                    surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                    verification = YouTubePlaybackVerification.NONE,
                    lastWatchVideoSignature = currentSignature,
                    watchUnverifiedSinceElapsedMs = unverifiedStart,
                    isInPip = false
                ),
                pipTransition = pipTransition,
                needsMetadataRecheck = true
            )
        }

        // Case C: Identity remains missing or unrecognized — NEVER assume an unrecognized channel is approved!
        return YouTubeEvaluationOutcome(
            decision = FocusedContentDecision(
                action = RestrictionEnforcementAction.RESTRICT_YOUTUBE_PLAYBACK,
                title = "YouTube Focus",
                reasonKey = REASON_YOUTUBE_UNVERIFIED_CHANNEL,
                detail = "Channel identity could not be verified."
            ),
            updatedState = YouTubeSessionState(
                surfaceState = YouTubeSurfaceState.WATCH_PLAYER,
                verification = YouTubePlaybackVerification.RESTRICTED_UNVERIFIED,
                matchedApprovedIdentifier = null,
                lastWatchVideoSignature = currentSignature,
                watchUnverifiedSinceElapsedMs = unverifiedStart,
                isInPip = false
            ),
            pipTransition = pipTransition
        )
    }

    /**
     * Evaluates whether the foreground window of [snapshot.packageName] violates any enabled
     * Focused Content restriction (stateless convenience wrapper for Social, Browser, and single-shot tests).
     */
    fun evaluate(
        snapshot: WindowInspectionSnapshot,
        settings: FocusedContentSettings,
        approvedChannels: List<FocusedYouTubeChannelEntity>,
        websites: List<FocusedWebsiteEntity>
    ): FocusedContentDecision {
        val pkg = snapshot.packageName

        // 1. YouTube Focus
        if (pkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return evaluateYouTube(
                snapshot = snapshot,
                settings = settings,
                approvedChannels = approvedChannels,
                previousState = YouTubeSessionState(
                    watchUnverifiedSinceElapsedMs = 1L
                ),
                nowElapsedMs = WATCH_METADATA_SETTLE_MS + 10L
            ).decision
        }

        // 2. Social Media Focus
        val socialPlatform = SocialPlatform.fromPackage(pkg)
        if (socialPlatform != null) {
            if (!settings.socialEnabled) return FocusedContentDecision()
            return when (socialPlatform) {
                SocialPlatform.INSTAGRAM -> {
                    if (settings.instagramBlockReels && isInstagramReelsScreen(snapshot)) {
                        FocusedContentDecision(
                            action = RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
                            title = "Instagram Reels",
                            reasonKey = REASON_INSTAGRAM_REELS,
                            detail = "Instagram Reels is restricted by Focused Content."
                        )
                    } else FocusedContentDecision()
                }
                SocialPlatform.FACEBOOK -> {
                    if (settings.facebookBlockReels && isFacebookReelsScreen(snapshot)) {
                        FocusedContentDecision(
                            action = RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
                            title = "Facebook Reels",
                            reasonKey = REASON_FACEBOOK_REELS,
                            detail = "Facebook Reels is restricted by Focused Content."
                        )
                    } else FocusedContentDecision()
                }
                SocialPlatform.SNAPCHAT -> {
                    if (settings.snapchatBlockSpotlight && isSnapchatSpotlightScreen(snapshot)) {
                        FocusedContentDecision(
                            action = RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
                            title = "Snapchat Spotlight",
                            reasonKey = REASON_SNAPCHAT_SPOTLIGHT,
                            detail = "Snapchat Spotlight is restricted by Focused Content."
                        )
                    } else FocusedContentDecision()
                }
            }
        }

        // 3. Browser Focus
        if (settings.browserEnabled && SupportedBrowsers.isSupportedBrowser(pkg)) {
            // Never interrupt the user while they are actively typing in the address bar.
            if (snapshot.isBrowserUrlBarFocused) return FocusedContentDecision()
            val rawUrl = snapshot.browserUrlBarText ?: return FocusedContentDecision()
            val host = WebsiteValidator.extractHostFromAddressBar(rawUrl) ?: return FocusedContentDecision()
            if (shouldBlockWebsite(host, settings.browserMode, websites)) {
                return FocusedContentDecision(
                    action = RestrictionEnforcementAction.SILENT_SWITCH_IN_APP,
                    title = "Browser Focus",
                    reasonKey = REASON_BROWSER_WEBSITE,
                    detail = host
                )
            }
        }

        return FocusedContentDecision()
    }

    private fun resolveYouTubeSurfaceState(snapshot: WindowInspectionSnapshot): YouTubeSurfaceState {
        if (snapshot.isYouTubeInPip || snapshot.youtubeSurfaceState == YouTubeSurfaceState.PIP) {
            return YouTubeSurfaceState.PIP
        }
        if (snapshot.youtubeSurfaceState == YouTubeSurfaceState.SHORTS || isYouTubeShortsScreen(snapshot)) {
            return YouTubeSurfaceState.SHORTS
        }
        if (snapshot.youtubeSurfaceState == YouTubeSurfaceState.WATCH_PLAYER || snapshot.isYouTubeWatchScreen) {
            return YouTubeSurfaceState.WATCH_PLAYER
        }
        if (snapshot.youtubeSurfaceState == YouTubeSurfaceState.MINIPLAYER) {
            return YouTubeSurfaceState.MINIPLAYER
        }
        return YouTubeSurfaceState.BROWSE
    }

    private fun resolveEffectiveWatchIdentity(snapshot: WindowInspectionSnapshot): YouTubeChannelIdentity? {
        val structured = snapshot.youtubeActiveWatchChannel
        if (structured != null) {
            return if (structured.isFromActiveWatchOwner && structured.hasAnyIdentity) structured else null
        }
        // Compatibility fallback ONLY when a test explicitly passes a single owner candidate on a watch screen.
        val first = snapshot.youtubeDetectedChannelCandidates.firstOrNull()?.trim() ?: return null
        if (first.isEmpty()) return null
        return YouTubeChannelIdentity(
            channelId = YouTubeChannelValidator.extractChannelIdOrNull(first),
            handle = YouTubeChannelValidator.extractHandleOrNull(first),
            exactDisplayName = first,
            isFromActiveWatchOwner = true
        )
    }

    /**
     * Strict YouTube channel matcher:
     * 1. Prefers canonical stable `UC...` channel ID (exact case-sensitive match; no fuzzy fallback if ID mismatches).
     * 2. Next prefers canonical `@handle` (exact case-insensitive match; no fuzzy fallback if handle mismatches).
     * 3. Only when YouTube's Accessibility tree exposes neither ID nor handle, compares the exact
     *    full creator display name (trimmed, single-space normalized, case-insensitive) with ZERO
     *    partial-string or collapsed-word matching.
     */
    fun matchApprovedChannel(
        identity: YouTubeChannelIdentity,
        approvedChannels: List<FocusedYouTubeChannelEntity>
    ): FocusedYouTubeChannelEntity? {
        if (!identity.isFromActiveWatchOwner || !identity.hasAnyIdentity) return null
        if (approvedChannels.isEmpty()) return null

        // Priority 1: Canonical UC... channel ID
        val observedId = identity.channelId?.trim()?.takeIf { it.isNotEmpty() }
        if (observedId != null) {
            return approvedChannels.firstOrNull { stored ->
                stored.identifierTypeEnum == YouTubeIdentifierType.CHANNEL_ID &&
                    stored.channelIdentifier == observedId
            }
        }

        // Priority 2: Canonical @handle
        val observedHandle = identity.handle?.trim()?.takeIf { it.isNotEmpty() }
        if (observedHandle != null) {
            val canonicalHandle = if (observedHandle.startsWith("@")) {
                observedHandle.lowercase()
            } else {
                "@${observedHandle.lowercase()}"
            }
            return approvedChannels.firstOrNull { stored ->
                stored.identifierTypeEnum == YouTubeIdentifierType.HANDLE &&
                    stored.channelIdentifier.equals(canonicalHandle, ignoreCase = true)
            }
        }

        // Priority 3: Exact display name (full-string equality preserving spaces/word boundaries)
        val rawName = identity.exactDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalizedObserved = YouTubeChannelValidator.normalizeExactDisplayName(rawName)
        if (normalizedObserved.isEmpty()) return null

        return approvedChannels.firstOrNull { stored ->
            // Do not match a raw UC... ID placeholder as a display name.
            val isUnlabeledChannelId = stored.identifierTypeEnum == YouTubeIdentifierType.CHANNEL_ID &&
                stored.displayName == stored.channelIdentifier
            if (isUnlabeledChannelId) return@firstOrNull false

            val storedExactName = YouTubeChannelValidator.normalizeExactDisplayName(stored.displayName)
            storedExactName == normalizedObserved
        }
    }

    fun isYouTubeShortsScreen(snapshot: WindowInspectionSnapshot): Boolean {
        val localIds = snapshot.viewIds.map { it.substringAfter(":id/", it).lowercase() }
        if (localIds.any { it in YOUTUBE_SHORTS_VIEW_IDS }) return true
        return snapshot.selectedTabDescriptions.any { desc ->
            val lower = desc.trim().lowercase()
            lower == "shorts" || lower.startsWith("shorts,")
        }
    }

    fun isInstagramReelsScreen(snapshot: WindowInspectionSnapshot): Boolean {
        if (snapshot.isInstagramHomeFeedReelVisible) return true
        val localIds = snapshot.viewIds.map { it.substringAfter(":id/", it).lowercase() }
        if (localIds.any { it in INSTAGRAM_REELS_VIEW_IDS }) return true
        return snapshot.selectedTabDescriptions.any { desc ->
            val lower = desc.trim().lowercase()
            lower == "reels" || lower == "reels tab" || lower.startsWith("reels,")
        }
    }

    fun isFacebookReelsScreen(snapshot: WindowInspectionSnapshot): Boolean {
        val localIds = snapshot.viewIds.map { it.substringAfter(":id/", it).lowercase() }
        if (localIds.any { it in FACEBOOK_REELS_VIEW_IDS }) return true
        return snapshot.selectedTabDescriptions.any { desc ->
            val lower = desc.trim().lowercase()
            lower == "reels" || lower.startsWith("reels,")
        }
    }

    fun isSnapchatSpotlightScreen(snapshot: WindowInspectionSnapshot): Boolean {
        val localIds = snapshot.viewIds.map { it.substringAfter(":id/", it).lowercase() }
        if (localIds.any { it in SNAPCHAT_SPOTLIGHT_VIEW_IDS }) return true
        return snapshot.selectedTabDescriptions.any { desc ->
            val lower = desc.trim().lowercase()
            lower == "spotlight" || lower.startsWith("spotlight,")
        }
    }

    fun classifyInstagramSurface(snapshot: WindowInspectionSnapshot): InstagramSurfaceContext {
        if (isInstagramReelsScreen(snapshot)) return InstagramSurfaceContext.REELS
        val localIds = snapshot.viewIds.map { it.substringAfter(":id/", it).lowercase() }.toSet()
        val selectedLower = snapshot.selectedTabDescriptions.map { it.trim().lowercase() }

        if (localIds.any { it in INSTAGRAM_CHAT_THREAD_VIEW_IDS }) {
            return InstagramSurfaceContext.CHAT_THREAD
        }
        if (localIds.any { it in INSTAGRAM_DIRECT_INBOX_VIEW_IDS } ||
            selectedLower.any {
                it == "messages" || it.startsWith("messages,") || it.startsWith("messages ") ||
                    it == "direct" || it.startsWith("direct,") || it.startsWith("direct ") ||
                    it == "inbox" || it.startsWith("inbox,") ||
                    it.endsWith("unread messages") || it.endsWith("unread message")
            }
        ) {
            return InstagramSurfaceContext.DIRECT_INBOX
        }
        if (localIds.any { it in INSTAGRAM_EXPLORE_VIEW_IDS } ||
            selectedLower.any { it == "search and explore" || it == "explore" || it == "search" }
        ) {
            return InstagramSurfaceContext.EXPLORE
        }
        if (localIds.any { it in INSTAGRAM_PROFILE_VIEW_IDS } ||
            selectedLower.any { it == "profile" || it.startsWith("profile,") }
        ) {
            return InstagramSurfaceContext.PROFILE
        }
        if (localIds.any { it in INSTAGRAM_HOME_VIEW_IDS } ||
            selectedLower.any { it == "home" || it.startsWith("home,") }
        ) {
            return InstagramSurfaceContext.HOME
        }
        return InstagramSurfaceContext.UNKNOWN
    }

    fun classifySnapchatSurface(snapshot: WindowInspectionSnapshot): SnapchatSurfaceContext {
        if (isSnapchatSpotlightScreen(snapshot)) return SnapchatSurfaceContext.SPOTLIGHT
        val localIds = snapshot.viewIds.map { it.substringAfter(":id/", it).lowercase() }.toSet()
        val selectedLower = snapshot.selectedTabDescriptions.map { it.trim().lowercase() }

        if (localIds.any { it in SNAPCHAT_CHAT_THREAD_VIEW_IDS }) {
            return SnapchatSurfaceContext.CHAT_THREAD
        }
        if (localIds.any { it in SNAPCHAT_MESSAGES_LIST_VIEW_IDS } ||
            selectedLower.any {
                it == "chat" || it.startsWith("chat,") || it.startsWith("chat ") ||
                    it == "chats" || it.startsWith("chats,") ||
                    it == "messages" || it.startsWith("messages,")
            }
        ) {
            return SnapchatSurfaceContext.MESSAGES_LIST
        }
        if (localIds.isNotEmpty() || selectedLower.isNotEmpty()) {
            return SnapchatSurfaceContext.OTHER
        }
        return SnapchatSurfaceContext.UNKNOWN
    }

    /**
     * Evaluates browser domain rules:
     * - [BrowserFilterMode.BLOCKLIST]: blocks domains matching any blocklist rule unless
     *   explicitly exempted by an allowlist entry (e.g. `docs.google.com` allowed when
     *   `google.com` is blocked).
     * - [BrowserFilterMode.ALLOWLIST]: allows ONLY domains matching an allowlist entry
     *   (and blocks all other websites).
     */
    fun shouldBlockWebsite(
        host: String,
        mode: BrowserFilterMode,
        websites: List<FocusedWebsiteEntity>
    ): Boolean {
        val cleanHost = WebsiteValidator.normalizeHostOrNull(host) ?: return false
        val allowlist = websites.filter { it.listTypeEnum == WebsiteListType.ALLOWLIST }
        val blocklist = websites.filter { it.listTypeEnum == WebsiteListType.BLOCKLIST }

        val isAllowed = allowlist.any { WebsiteValidator.hostMatchesRule(cleanHost, it.domain) }
        val isBlocked = blocklist.any { WebsiteValidator.hostMatchesRule(cleanHost, it.domain) }

        return when (mode) {
            BrowserFilterMode.BLOCKLIST -> isBlocked && !isAllowed
            BrowserFilterMode.ALLOWLIST -> !isAllowed
        }
    }

    /**
     * Returns the exact set of Android package names that need active window content inspection
     * given the current [settings]. When empty, AccessibilityService does zero content inspection.
     */
    fun activeTargetPackages(settings: FocusedContentSettings): Set<String> {
        val packages = LinkedHashSet<String>()
        if (settings.youtubeEnabled && (settings.youtubeBlockShorts || settings.youtubeApprovedChannelsOnly)) {
            packages.add(FocusedContentEnvironment.YOUTUBE_PACKAGE)
        }
        if (settings.socialEnabled) {
            if (settings.instagramBlockReels) packages.addAll(SocialPlatform.INSTAGRAM.packageNames)
            if (settings.facebookBlockReels) packages.addAll(SocialPlatform.FACEBOOK.packageNames)
            if (settings.snapchatBlockSpotlight) packages.addAll(SocialPlatform.SNAPCHAT.packageNames)
        }
        if (settings.browserEnabled) {
            SupportedBrowsers.specs.forEach { packages.add(it.packageName) }
        }
        return packages
    }

    const val REASON_YOUTUBE_SHORTS = "youtube_shorts"
    const val REASON_YOUTUBE_CHANNEL = "youtube_channel"
    const val REASON_YOUTUBE_UNVERIFIED_CHANNEL = "youtube_unverified_channel"
    const val REASON_YOUTUBE_MINIPLAYER = "youtube_miniplayer"
    const val REASON_YOUTUBE_PIP = "youtube_pip"
    const val REASON_INSTAGRAM_REELS = "instagram_reels"
    const val REASON_FACEBOOK_REELS = "facebook_reels"
    const val REASON_SNAPCHAT_SPOTLIGHT = "snapchat_spotlight"
    const val REASON_BROWSER_WEBSITE = "browser_website"
}
