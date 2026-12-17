package com.example.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.SocialPlatform
import com.example.domain.focused.SupportedBrowsers
import com.example.domain.focused.WindowInspectionSnapshot
import com.example.domain.focused.YouTubeChannelIdentity
import com.example.domain.focused.YouTubeChannelValidator
import com.example.domain.focused.YouTubeSurfaceState

/**
 * Privacy-preserving, bounded-cost [AccessibilityNodeInfo] inspector for Focused Content.
 *
 * Security & privacy invariants:
 * - Only invoked when the foreground package is an actively restricted target app
 *   (YouTube, Instagram, Facebook, Snapchat, or a supported Android browser).
 * - Immediately skips password nodes (`node.isPassword`).
 * - Never inspects messaging apps, banking apps, or general text fields.
 * - For browsers, reads ONLY the known address-bar view ID, and only when the address bar
 *   is not focused (never capturing in-progress keystrokes).
 * - For YouTube, refreshes nodes before reading, ignores invisible/stale nodes, distinguishes
 *   Browse vs Watch Player vs Miniplayer vs Shorts, and extracts ONLY the active playing video's
 *   creator header (never video titles and never recommended/Up-Next cards).
 * - Strictly caps traversal depth and visited node count to guarantee minimal CPU and battery usage.
 */
object FocusedContentNodeExtractor {

    private const val MAX_TRAVERSAL_DEPTH = 14
    private const val MAX_VISITED_NODES = 160
    private const val MAX_INSTAGRAM_TRAVERSAL_DEPTH = 18
    private const val MAX_INSTAGRAM_VISITED_NODES = 300
    private const val MAX_PIP_NODES = 48
    private const val MIN_FULL_PLAYER_HEIGHT_PX = 240
    private const val MIN_INSTAGRAM_REEL_OVERLAP_PX = 220

    private val INSTAGRAM_EXCLUDED_HOME_REEL_SUBTREE_IDS = setOf(
        "stories_tray",
        "story_tray",
        "tray_list",
        "tray_container",
        "stories_tray_recycler_view",
        "tab_bar",
        "bottom_navigation",
        "navigation_bar",
        "row_feed_caption",
        "row_feed_caption_text",
        "feed_caption",
        "caption_text",
        "row_feed_comment",
        "comment_text",
        "comments_sheet",
        "likes_count",
        "row_feed_likes"
    )

    private val INSTAGRAM_NON_HOME_SCREEN_IDS = setOf(
        "explore_grid",
        "discovery_grid",
        "action_bar_search_edit_text",
        "search_edit_text",
        "profile_header",
        "profile_tabs_container",
        "row_profile_header",
        "profile_scoreboard",
        "direct_inbox_recycler_view",
        "inbox_refreshable_thread_list_recyclerview",
        "direct_inbox_search_row",
        "direct_thread_recycler_view",
        "direct_thread_content_view",
        "row_thread_composer_edittext",
        "thread_title",
        "direct_thread_messages_list",
        "direct_thread_composer"
    )

    private val INSTAGRAM_OVERLAY_OR_STORIES_VIEW_IDS = setOf(
        "comments_list",
        "comments_recycler_view",
        "layout_comment_composer_edittext",
        "comment_composer_edittext",
        "reel_viewer_root",
        "reel_viewer_media_container",
        "reel_viewer_texture_view",
        "stories_viewer_root",
        "stories_viewer_container"
    )

    private val INSTAGRAM_HOME_CONTEXT_IDS = setOf(
        "feed_recycler_view",
        "main_feed_container",
        "stories_tray",
        "action_bar_inbox_button",
        "direct_inbox_button",
        "feed_tab",
        "row_feed_profile_header",
        "row_feed_button_like",
        "row_feed_ufi_container"
    )

    private val INSTAGRAM_DEDICATED_REELS_VIEWER_IDS = setOf(
        "clips_viewer_view_pager",
        "clips_swipe_refresh_container",
        "reels_viewer_root"
    )

    private val INSTAGRAM_INLINE_REEL_VIEW_IDS = setOf(
        "clips_video_container",
        "clips_media_info_container",
        "clips_author_info_component",
        "feed_inline_clips_container",
        "clips_inline_player",
        "clips_audio_indicator",
        "reels_badge",
        "reel_badge",
        "clips_video_player",
        "inline_clips_video_container"
    )

    private val INSTAGRAM_FEED_AUDIO_TOGGLE_IDS = setOf(
        "audio_toggle_button",
        "sound_button",
        "video_mute_button",
        "clips_mute_button",
        "feed_audio_button"
    )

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

    /**
     * Explicit video watch player surfaces (excludes generic browse IDs such as `subscribe_button`,
     * `channel_name`, and `watch_list` which also appear on Home, Search, Subscriptions, and Channel pages).
     */
    private val YOUTUBE_ACTIVE_PLAYER_VIEW_IDS = setOf(
        "watch_player",
        "player_view",
        "player_fragment_container",
        "watch_while_player_view",
        "watch_while_time_bar_view",
        "player_control_play_pause_replay_button",
        "watch_player_view",
        "player_collapse_button"
    )

    private val YOUTUBE_MINIPLAYER_VIEW_IDS = setOf(
        "floaty_bar",
        "miniplayer_bar",
        "watch_while_miniplayer",
        "floaty_close_button",
        "miniplayer_close_button",
        "miniplayer_play_pause_button",
        "floaty_subtitle"
    )

    private val YOUTUBE_MINIPLAYER_CLOSE_IDS = setOf(
        "floaty_close_button",
        "miniplayer_close_button"
    )

    /**
     * Dedicated watch-page owner header IDs (excludes generic feed card `channel_name` / `author`
     * nodes that belong to recommended / Up-Next video rows).
     */
    private val YOUTUBE_WATCH_OWNER_VIEW_IDS = setOf(
        "watch_metadata_channel_name",
        "slim_owner_title",
        "video_owner_name",
        "owner_name",
        "channel_owner_name",
        "watch_owner_title"
    )

    private val YOUTUBE_WATCH_OWNER_HANDLE_IDS = setOf(
        "owner_handle",
        "channel_handle",
        "watch_metadata_channel_handle"
    )

    private val YOUTUBE_SHORTS_OWNER_VIEW_IDS = setOf(
        "reel_channel_name",
        "reel_dyn_channel_name",
        "shorts_channel_name",
        "reel_author",
        "reel_channel_bar"
    )

    private val YOUTUBE_SHORTS_OWNER_HANDLE_IDS = setOf(
        "reel_channel_handle",
        "reel_handle"
    )

    /**
     * Video title view IDs: NEVER used for channel identification. Used ONLY to form an opaque
     * video-change signature so switching videos invalidates previous session approval.
     */
    private val YOUTUBE_VIDEO_TITLE_IDS = setOf(
        "title",
        "video_title",
        "watch_metadata_title",
        "watch_title",
        "player_video_title_view",
        "video_metadata_title"
    )

    /**
     * Containers whose subtrees contain recommended videos, Up-Next cards, comments, playlists,
     * or live chat and must NEVER be inspected for the active video's creator.
     */
    private val YOUTUBE_EXCLUDED_SUBTREE_IDS = setOf(
        "related_chip_cloud",
        "next_gen_watch_related",
        "related_results",
        "watch_next_results",
        "video_with_context",
        "compact_video",
        "comment_section",
        "comments_entry_point",
        "engagement_panel",
        "engagement_panel_content",
        "live_chat_container",
        "playlist_panel",
        "autonav_overlay"
    )

    private val SUBSCRIBER_SUFFIX_REGEX = Regex(
        """,?\s*[\d.,]+\s*[KMBkmb]?\s+subscribers?.*$""",
        RegexOption.IGNORE_CASE
    )

    fun extract(
        packageName: String,
        rootNode: AccessibilityNodeInfo?,
        inspectYouTubeChannels: Boolean = false
    ): WindowInspectionSnapshot? {
        if (rootNode == null) return null

        // Refresh the accessibility node snapshot to prevent reusing stale recycled data.
        runCatching { rootNode.refresh() }

        val rootPkg = rootNode.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (rootPkg != null && !rootPkg.equals(packageName, ignoreCase = true)) {
            return null
        }

        // Browser path: fast targeted lookup by known address bar view IDs only (zero full-tree walk).
        val browserSpec = SupportedBrowsers.findByPackage(packageName)
        if (browserSpec != null) {
            return extractBrowserSnapshot(packageName, rootNode, browserSpec.urlBarViewIds)
        }

        // Dedicated YouTube path with strict surface classification & active watch-owner isolation.
        if (packageName.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return extractYouTubeSnapshot(rootNode, inspectYouTubeChannels)
        }

        // Dedicated Instagram path detecting both dedicated Reels viewer and active Home-feed inline Reels.
        if (packageName.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true)) {
            return extractInstagramSnapshot(packageName, rootNode)
        }

        // Supported Social Media path (unchanged): bounded BFS over structural view IDs and selected tabs.
        val isSocial = SocialPlatform.fromPackage(packageName) != null
        if (!isSocial) return null

        val foundViewIds = LinkedHashSet<String>()
        val selectedTabs = LinkedHashSet<String>()

        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++

            if (node.isPassword || !node.isVisibleToUser) continue

            val viewId = node.viewIdResourceName
            val localId = viewId?.substringAfter(":id/", viewId)?.lowercase()
            if (localId != null && localId.isNotEmpty()) {
                foundViewIds.add(localId)
            }

            if (node.isSelected) {
                val desc = node.contentDescription?.toString()?.trim()
                    ?: node.text?.toString()?.trim()
                if (!desc.isNullOrBlank() && desc.length <= 40) {
                    selectedTabs.add(desc)
                }
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        return WindowInspectionSnapshot(
            packageName = packageName,
            viewIds = foundViewIds,
            selectedTabDescriptions = selectedTabs
        )
    }

    private fun extractInstagramSnapshot(
        packageName: String,
        rootNode: AccessibilityNodeInfo
    ): WindowInspectionSnapshot {
        val foundViewIds = LinkedHashSet<String>()
        val visibleInlineClipsIds = LinkedHashSet<String>()
        val allInlineClipsIds = LinkedHashSet<String>()
        val selectedTabs = LinkedHashSet<String>()

        val rootBounds = Rect()
        runCatching { rootNode.getBoundsInScreen(rootBounds) }

        var hasNonHomeScreenSignal = false
        var hasOverlayOrCommentSheetSignal = false
        var hasHomeContextSignal = false
        var hasDedicatedReelsViewerSignal = false
        var hasDirectInlineReelSignal = false
        var hasVisibleVideoPlayer = false
        var hasVisibleAudioToggle = false

        val tempRect = Rect()
        val queue = ArrayDeque<Triple<AccessibilityNodeInfo, Int, Boolean>>()
        queue.add(Triple(rootNode, 0, false))
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_INSTAGRAM_VISITED_NODES) {
            val (node, depth, insideExcluded) = queue.removeFirst()
            visited++

            if (node.isPassword || !node.isVisibleToUser) continue

            val viewId = node.viewIdResourceName
            val localId = viewId?.substringAfter(":id/", viewId)?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val descLower = desc.lowercase()
            val text = node.text?.toString()?.trim().orEmpty()
            val textLower = text.lowercase()

            val isSharedInlineClipsId = localId in INSTAGRAM_INLINE_REEL_VIEW_IDS &&
                localId !in INSTAGRAM_DEDICATED_REELS_VIEWER_IDS
            if (localId.isNotEmpty()) {
                if (isSharedInlineClipsId) {
                    allInlineClipsIds.add(localId)
                } else {
                    foundViewIds.add(localId)
                }
            }

            if (node.isSelected) {
                val tabLabel = desc.takeIf { it.isNotBlank() } ?: text
                if (tabLabel.isNotBlank() && tabLabel.length <= 40) {
                    selectedTabs.add(tabLabel)
                    val tabLower = tabLabel.lowercase()
                    when {
                        tabLower == "reels" || tabLower == "reels tab" || tabLower.startsWith("reels,") -> {
                            hasDedicatedReelsViewerSignal = true
                        }
                        tabLower == "home" || tabLower == "home tab" || tabLower.startsWith("home,") -> {
                            hasHomeContextSignal = true
                        }
                        tabLower == "search and explore" ||
                            tabLower == "explore" ||
                            tabLower == "search" ||
                            tabLower == "profile" ||
                            tabLower.startsWith("profile,") ||
                            tabLower == "messages" ||
                            tabLower.startsWith("messages,") ||
                            tabLower.startsWith("messages ") ||
                            tabLower == "direct" ||
                            tabLower.startsWith("direct,") ||
                            tabLower.startsWith("direct ") ||
                            tabLower == "inbox" ||
                            tabLower.startsWith("inbox,") ||
                            tabLower.endsWith("unread messages") ||
                            tabLower.endsWith("unread message") -> {
                            hasNonHomeScreenSignal = true
                        }
                    }
                }
            }

            if (localId in INSTAGRAM_NON_HOME_SCREEN_IDS) {
                hasNonHomeScreenSignal = true
            }
            if (localId in INSTAGRAM_OVERLAY_OR_STORIES_VIEW_IDS ||
                descLower.startsWith("story by ") ||
                descLower.startsWith("story from ") ||
                descLower == "story viewer"
            ) {
                hasOverlayOrCommentSheetSignal = true
            }
            if (localId in INSTAGRAM_HOME_CONTEXT_IDS) {
                hasHomeContextSignal = true
            }
            if (localId in INSTAGRAM_DEDICATED_REELS_VIEWER_IDS) {
                hasDedicatedReelsViewerSignal = true
            }

            val nextExcluded = insideExcluded || isExcludedInstagramHomeReelSubtree(localId)
            if (!nextExcluded && !isTabOrNonMediaInstagramNode(localId)) {
                val isInlineClipsId = (localId in INSTAGRAM_INLINE_REEL_VIEW_IDS) ||
                    (localId.startsWith("clips_") &&
                        !localId.startsWith("clips_tab") &&
                        !localId.contains("grid") &&
                        !localId.contains("thumbnail") &&
                        !localId.contains("profile") &&
                        !localId.contains("explore"))

                val isInlineReelDesc = descLower == "reel" ||
                    descLower.startsWith("reel by ") ||
                    descLower.startsWith("reel,") ||
                    (descLower.startsWith("reel ") &&
                        !descLower.contains("story") &&
                        !descLower.contains("viewer")) ||
                    descLower == "mute reel" ||
                    descLower == "unmute reel" ||
                    descLower == "pause reel" ||
                    descLower == "play reel" ||
                    descLower == "watch more reels" ||
                    descLower == "watch full reel" ||
                    descLower == "watch reels" ||
                    descLower.startsWith("tap to watch more reels") ||
                    descLower.startsWith("suggested reels")

                val isInlineReelBadgeText = textLower == "watch more reels" ||
                    textLower == "watch full reel" ||
                    (textLower == "reel" &&
                        (localId.contains("badge") ||
                            localId.contains("pill") ||
                            localId.contains("label") ||
                            localId.contains("indicator")))

                if (isInlineClipsId || isInlineReelDesc || isInlineReelBadgeText) {
                    val isContainer = (isInlineClipsId &&
                        localId !in setOf("clips_audio_indicator", "reels_badge", "reel_badge")) ||
                        descLower.startsWith("reel by ") ||
                        descLower.startsWith("reel,") ||
                        descLower.startsWith("reel video") ||
                        descLower.startsWith("reel posted")
                    if (isNodeMeaningfullyVisibleInViewport(node, rootBounds, isContainer, tempRect)) {
                        hasDirectInlineReelSignal = true
                        if (isSharedInlineClipsId) {
                            visibleInlineClipsIds.add(localId)
                        }
                    }
                } else if (
                    (localId.contains("video") && !localId.contains("thumbnail")) ||
                    descLower.startsWith("video by ") ||
                    descLower.startsWith("video,")
                ) {
                    if (isNodeMeaningfullyVisibleInViewport(node, rootBounds, isContainer = true, tempRect = tempRect)) {
                        hasVisibleVideoPlayer = true
                    }
                }

                val isAudioToggle = descLower == "reel audio" ||
                    descLower.startsWith("reel audio ") ||
                    descLower == "audio is muted" ||
                    descLower == "audio is on" ||
                    descLower == "turn sound on" ||
                    descLower == "turn sound off" ||
                    localId in INSTAGRAM_FEED_AUDIO_TOGGLE_IDS
                if (isAudioToggle &&
                    isNodeMeaningfullyVisibleInViewport(node, rootBounds, isContainer = false, tempRect = tempRect)
                ) {
                    hasVisibleAudioToggle = true
                }
            }

            if (depth < MAX_INSTAGRAM_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(Triple(child, depth + 1, nextExcluded))
                }
            }
        }

        val homeFeedReelVisible = !hasNonHomeScreenSignal &&
            !hasOverlayOrCommentSheetSignal &&
            !hasDedicatedReelsViewerSignal &&
            hasHomeContextSignal &&
            (hasDirectInlineReelSignal || (hasVisibleVideoPlayer && hasVisibleAudioToggle))

        when {
            hasDedicatedReelsViewerSignal -> foundViewIds.addAll(allInlineClipsIds)
            homeFeedReelVisible -> foundViewIds.addAll(visibleInlineClipsIds)
            !hasHomeContextSignal && !hasNonHomeScreenSignal && !hasOverlayOrCommentSheetSignal -> {
                foundViewIds.addAll(allInlineClipsIds)
            }
        }

        return WindowInspectionSnapshot(
            packageName = packageName,
            viewIds = foundViewIds,
            selectedTabDescriptions = selectedTabs,
            isInstagramHomeFeedReelVisible = homeFeedReelVisible
        )
    }

    private fun isExcludedInstagramHomeReelSubtree(localId: String): Boolean {
        if (localId.isEmpty()) return false
        if (localId in INSTAGRAM_EXCLUDED_HOME_REEL_SUBTREE_IDS) return true
        return localId.contains("stories_tray") ||
            localId.contains("story_tray") ||
            localId.contains("caption") ||
            localId.contains("comment_count")
    }

    private fun isTabOrNonMediaInstagramNode(localId: String): Boolean {
        if (localId.isEmpty()) return false
        return localId.contains("tab") ||
            localId.contains("caption") ||
            localId.contains("comment") ||
            localId.contains("story") ||
            localId.contains("stories") ||
            localId.contains("photo") ||
            localId.contains("likes") ||
            localId.contains("avatar") ||
            localId.contains("profile_pic") ||
            localId.contains("username") ||
            localId.contains("bio")
    }

    private fun isNodeMeaningfullyVisibleInViewport(
        node: AccessibilityNodeInfo,
        rootBounds: Rect,
        isContainer: Boolean,
        tempRect: Rect
    ): Boolean {
        if (rootBounds.isEmpty) return true
        tempRect.setEmpty()
        runCatching { node.getBoundsInScreen(tempRect) }
        if (tempRect.isEmpty) return true
        if (!Rect.intersects(rootBounds, tempRect)) return false

        val overlapHeight = minOf(rootBounds.bottom, tempRect.bottom) - maxOf(rootBounds.top, tempRect.top)
        val overlapWidth = minOf(rootBounds.right, tempRect.right) - maxOf(rootBounds.left, tempRect.left)
        if (overlapHeight <= 0 || overlapWidth <= 0) return false

        val treatAsLargeContainer = isContainer && tempRect.height() >= 120
        return if (treatAsLargeContainer) {
            val minOverlapHeight = minOf(
                MIN_INSTAGRAM_REEL_OVERLAP_PX,
                (rootBounds.height() * 0.20f).toInt().coerceAtLeast(1)
            )
            val minOverlapWidth = (rootBounds.width() * 0.25f).toInt().coerceAtLeast(1)
            overlapHeight >= minOverlapHeight && overlapWidth >= minOverlapWidth
        } else {
            val centerY = (tempRect.top + tempRect.bottom) / 2
            val minHeightOverlap = (tempRect.height() / 2).coerceAtLeast(1)
            centerY in rootBounds.top..rootBounds.bottom && overlapHeight >= minHeightOverlap
        }
    }

    private fun extractYouTubeSnapshot(
        rootNode: AccessibilityNodeInfo,
        inspectYouTubeChannels: Boolean
    ): WindowInspectionSnapshot {
        val foundViewIds = LinkedHashSet<String>()
        val selectedTabs = LinkedHashSet<String>()

        var hasShortsView = false
        var hasFullWatchPlayer = false
        var hasMiniplayer = false
        var playerBottomPx = 0

        var ownerNameText: String? = null
        var ownerNameTopPx = Int.MAX_VALUE
        var fallbackGoToChannelText: String? = null
        var fallbackGoToChannelTopPx = Int.MAX_VALUE
        var ownerChannelId: String? = null
        var ownerHandle: String? = null
        var shortsOwnerNameText: String? = null
        var shortsOwnerChannelId: String? = null
        var shortsOwnerHandle: String? = null
        var watchVideoTitleForSignature: String? = null

        val tempRect = Rect()
        val queue = ArrayDeque<Triple<AccessibilityNodeInfo, Int, Boolean>>()
        queue.add(Triple(rootNode, 0, false))
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth, insideExcludedSubtree) = queue.removeFirst()
            visited++

            if (node.isPassword) continue
            if (!node.isVisibleToUser) continue

            val viewId = node.viewIdResourceName
            val localId = viewId?.substringAfter(":id/", viewId)?.lowercase().orEmpty()
            val excludedHere = insideExcludedSubtree || isExcludedYouTubeSubtree(localId)

            if (localId.isNotEmpty()) {
                foundViewIds.add(localId)
            }

            // 1. Selected navigation tabs (used for Shorts tab detection)
            if (node.isSelected) {
                val desc = node.contentDescription?.toString()?.trim()
                    ?: node.text?.toString()?.trim()
                if (!desc.isNullOrBlank() && desc.length <= 40) {
                    selectedTabs.add(desc)
                }
            }

            // 2. Surface classification signals
            if (localId in YOUTUBE_SHORTS_VIEW_IDS) {
                hasShortsView = true
            }
            if (localId in YOUTUBE_MINIPLAYER_VIEW_IDS) {
                hasMiniplayer = true
            }
            if (localId in YOUTUBE_ACTIVE_PLAYER_VIEW_IDS) {
                tempRect.setEmpty()
                runCatching { node.getBoundsInScreen(tempRect) }
                val hasBounds = !tempRect.isEmpty
                val isCollapsedMiniplayerRect = hasBounds && tempRect.height() < MIN_FULL_PLAYER_HEIGHT_PX &&
                    localId != "watch_while_time_bar_view" &&
                    localId != "player_control_play_pause_replay_button" &&
                    localId != "player_collapse_button"
                if (!isCollapsedMiniplayerRect) {
                    hasFullWatchPlayer = true
                    if (hasBounds && tempRect.bottom > playerBottomPx) {
                        playerBottomPx = tempRect.bottom
                    }
                }
            }

            // 3. Active watch video title (used ONLY as a video-change signature, NEVER for channel matching)
            if (!excludedHere && watchVideoTitleForSignature == null &&
                (localId == "watch_metadata_title" ||
                    localId == "watch_title" ||
                    localId == "player_video_title_view" ||
                    localId == "video_metadata_title")
            ) {
                val t = node.text?.toString()?.trim()
                if (!t.isNullOrBlank() && t.length <= 160) {
                    watchVideoTitleForSignature = t
                }
            }

            // 4. Active watch creator identity extraction (strictly outside excluded recommendation subtrees
            //    and never reading video title nodes)
            if (inspectYouTubeChannels && !excludedHere && localId !in YOUTUBE_VIDEO_TITLE_IDS) {
                val rawText = node.text?.toString()?.trim().orEmpty()
                val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()

                if (localId in YOUTUBE_WATCH_OWNER_VIEW_IDS) {
                    tempRect.setEmpty()
                    runCatching { node.getBoundsInScreen(tempRect) }
                    val nodeTop = if (!tempRect.isEmpty) tempRect.top else 0

                    if (ownerChannelId == null) {
                        ownerChannelId = YouTubeChannelValidator.extractChannelIdOrNull(rawText)
                            ?: YouTubeChannelValidator.extractChannelIdOrNull(rawDesc)
                    }
                    if (ownerHandle == null) {
                        ownerHandle = YouTubeChannelValidator.extractHandleOrNull(rawText)
                            ?: YouTubeChannelValidator.extractHandleOrNull(rawDesc)
                    }

                    val candidateName = cleanOwnerLabel(rawText.ifBlank { rawDesc })
                    if (candidateName != null && nodeTop <= ownerNameTopPx) {
                        ownerNameTopPx = nodeTop
                        ownerNameText = candidateName
                    }
                } else if (localId in YOUTUBE_WATCH_OWNER_HANDLE_IDS) {
                    if (ownerHandle == null) {
                        ownerHandle = YouTubeChannelValidator.extractHandleOrNull(rawText)
                            ?: YouTubeChannelValidator.extractHandleOrNull(rawDesc)
                    }
                    if (ownerChannelId == null) {
                        ownerChannelId = YouTubeChannelValidator.extractChannelIdOrNull(rawText)
                            ?: YouTubeChannelValidator.extractChannelIdOrNull(rawDesc)
                    }
                } else if (ownerNameText == null && rawDesc.startsWith("Go to channel", ignoreCase = true)) {
                    // Fallback for newer YouTube Litho watch layouts where the active creator row
                    // exposes "Go to channel <Name>" without a dedicated owner view ID.
                    // Reject recommended video cards (which include metadata separators like "•" or "views").
                    if (!looksLikeFeedCardDescription(rawDesc)) {
                        tempRect.setEmpty()
                        runCatching { node.getBoundsInScreen(tempRect) }
                        val nodeTop = if (!tempRect.isEmpty) tempRect.top else 0
                        // Ensure node sits near the watch metadata header (not deep down in a feed list).
                        val plausibleHeaderPosition = tempRect.isEmpty ||
                            playerBottomPx == 0 ||
                            nodeTop in (playerBottomPx - 80)..(playerBottomPx + 750)
                        if (plausibleHeaderPosition && nodeTop <= fallbackGoToChannelTopPx) {
                            val extracted = cleanOwnerLabel(
                                rawDesc.substringAfter("Go to channel", "")
                                    .trim()
                                    .removePrefix(":")
                                    .trim()
                            )
                            if (extracted != null) {
                                fallbackGoToChannelTopPx = nodeTop
                                fallbackGoToChannelText = extracted
                                if (ownerChannelId == null) {
                                    ownerChannelId = YouTubeChannelValidator.extractChannelIdOrNull(extracted)
                                }
                                if (ownerHandle == null) {
                                    ownerHandle = YouTubeChannelValidator.extractHandleOrNull(extracted)
                                }
                            }
                        }
                    }
                } else if (localId in YOUTUBE_SHORTS_OWNER_VIEW_IDS) {
                    if (shortsOwnerChannelId == null) {
                        shortsOwnerChannelId = YouTubeChannelValidator.extractChannelIdOrNull(rawText)
                            ?: YouTubeChannelValidator.extractChannelIdOrNull(rawDesc)
                    }
                    if (shortsOwnerHandle == null) {
                        shortsOwnerHandle = YouTubeChannelValidator.extractHandleOrNull(rawText)
                            ?: YouTubeChannelValidator.extractHandleOrNull(rawDesc)
                    }
                    if (shortsOwnerNameText == null) {
                        shortsOwnerNameText = cleanOwnerLabel(rawText.ifBlank { rawDesc })
                    }
                } else if (localId in YOUTUBE_SHORTS_OWNER_HANDLE_IDS) {
                    if (shortsOwnerHandle == null) {
                        shortsOwnerHandle = YouTubeChannelValidator.extractHandleOrNull(rawText)
                            ?: YouTubeChannelValidator.extractHandleOrNull(rawDesc)
                    }
                    if (shortsOwnerChannelId == null) {
                        shortsOwnerChannelId = YouTubeChannelValidator.extractChannelIdOrNull(rawText)
                            ?: YouTubeChannelValidator.extractChannelIdOrNull(rawDesc)
                    }
                }
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(Triple(child, depth + 1, excludedHere))
                }
            }
        }

        val shortsTabSelected = selectedTabs.any { desc ->
            val lower = desc.trim().lowercase()
            lower == "shorts" || lower.startsWith("shorts,")
        }

        val surfaceState = when {
            hasShortsView || shortsTabSelected -> YouTubeSurfaceState.SHORTS
            hasFullWatchPlayer -> YouTubeSurfaceState.WATCH_PLAYER
            hasMiniplayer -> YouTubeSurfaceState.MINIPLAYER
            else -> YouTubeSurfaceState.BROWSE
        }

        val resolvedDisplayName = ownerNameText ?: fallbackGoToChannelText
        val resolvedShortsName = shortsOwnerNameText ?: fallbackGoToChannelText
        val resolvedShortsHandle = shortsOwnerHandle ?: ownerHandle
        val resolvedShortsChannelId = shortsOwnerChannelId ?: ownerChannelId
        val activeIdentity = when {
            surfaceState == YouTubeSurfaceState.WATCH_PLAYER &&
                (!ownerChannelId.isNullOrBlank() || !ownerHandle.isNullOrBlank() || !resolvedDisplayName.isNullOrBlank()) -> {
                YouTubeChannelIdentity(
                    channelId = ownerChannelId,
                    handle = ownerHandle,
                    exactDisplayName = resolvedDisplayName,
                    isFromActiveWatchOwner = true
                )
            }
            surfaceState == YouTubeSurfaceState.SHORTS &&
                (!resolvedShortsChannelId.isNullOrBlank() || !resolvedShortsHandle.isNullOrBlank() || !resolvedShortsName.isNullOrBlank()) -> {
                YouTubeChannelIdentity(
                    channelId = resolvedShortsChannelId,
                    handle = resolvedShortsHandle,
                    exactDisplayName = resolvedShortsName,
                    isFromActiveWatchOwner = true
                )
            }
            else -> null
        }

        val signature = if (surfaceState == YouTubeSurfaceState.WATCH_PLAYER) {
            listOfNotNull(
                watchVideoTitleForSignature?.takeIf { it.isNotBlank() },
                activeIdentity?.bestLabel?.takeIf { it.isNotBlank() }
            ).joinToString("|")
        } else {
            ""
        }

        return WindowInspectionSnapshot(
            packageName = FocusedContentEnvironment.YOUTUBE_PACKAGE,
            viewIds = foundViewIds,
            selectedTabDescriptions = selectedTabs,
            youtubeDetectedChannelCandidates = activeIdentity?.bestLabel?.takeIf { it.isNotBlank() }?.let(::listOf).orEmpty(),
            isYouTubeWatchScreen = surfaceState == YouTubeSurfaceState.WATCH_PLAYER,
            youtubeSurfaceState = surfaceState,
            youtubeActiveWatchChannel = activeIdentity,
            youtubeActiveVideoSignature = signature
        )
    }

    /**
     * Best-effort supported Accessibility action to pause an active YouTube watch player without
     * closing YouTube or interfering with browsing.
     */
    fun tryPauseYouTubeWatchPlayer(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        val target = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isEnabled) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if (desc.contains("play") || desc.contains("replay") || desc.contains("unmute")) {
                return@findFirstVisibleNode false
            }
            val isPauseButton = localId == "player_control_play_pause_replay_button" &&
                desc.contains("pause")
            (isPauseButton || desc == "pause video" || desc == "pause" || desc.startsWith("pause ")) &&
                findClickableSelfOrAncestor(node) != null
        } ?: return false

        return performClickOnNodeOrAncestor(target)
    }

    /**
     * Best-effort supported Accessibility action to quietly pause YouTube's bottom miniplayer
     * without switching tabs or showing any overlay.
     */
    fun tryQuietYouTubeMiniplayer(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        val pauseNode = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isEnabled) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if (desc.contains("play") || desc.contains("replay")) return@findFirstVisibleNode false
            val isMiniplayerPause = (localId == "miniplayer_play_pause_button" && desc.contains("pause")) ||
                desc == "pause video" ||
                desc == "pause"
            isMiniplayerPause && findClickableSelfOrAncestor(node) != null
        } ?: return false

        return performClickOnNodeOrAncestor(pauseNode)
    }

    /**
     * Best-effort supported Accessibility action to dismiss YouTube's bottom miniplayer while
     * keeping YouTube open for normal browsing.
     */
    fun tryCloseYouTubeMiniplayer(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        val closeNode = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isEnabled) return@findFirstVisibleNode false
            if (findClickableSelfOrAncestor(node) == null) return@findFirstVisibleNode false
            if (localId in YOUTUBE_MINIPLAYER_CLOSE_IDS) return@findFirstVisibleNode true
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            desc.contains("close miniplayer") ||
                desc.contains("dismiss miniplayer") ||
                desc == "close player" ||
                (desc == "close" && hasAncestorWithLocalId(node, YOUTUBE_MINIPLAYER_VIEW_IDS))
        } ?: return false

        return performClickOnNodeOrAncestor(closeNode)
    }

    /**
     * Switches YouTube (`com.google.android.youtube`) strictly to its Home tab when visible and
     * unselected (used when exiting YouTube Shorts back to YouTube Home).
     */
    fun trySwitchYouTubeToHomeTab(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        val candidates = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser || !node.isEnabled) continue

            val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()

            val clickable = findClickableSelfOrAncestor(node)
            val alreadySelected = node.isSelected || clickable?.isSelected == true
            if (!alreadySelected && clickable != null) {
                val isYouTubeHomeTab = when {
                    localId == "pivot_bar_home" || localId == "home_tab" -> 1
                    (desc == "home" || desc == "home tab" || desc.startsWith("home,") || desc.startsWith("home ") || text == "home") &&
                        !isRestrictedOrCreateControl(localId, desc, text) &&
                        !desc.contains("subscriptions") &&
                        !desc.contains("library") &&
                        !desc.contains("you") -> 2
                    else -> 0
                }
                if (isYouTubeHomeTab > 0) {
                    candidates.add(isYouTubeHomeTab to clickable)
                }
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val best = candidates.minByOrNull { it.first }?.second ?: return false
        return runCatching { best.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
    }

    /**
     * Checks whether YouTube's bottom navigation Home tab is currently visible and selected.
     */
    fun isYouTubeHomeTabSelected(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }
        return findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isSelected) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            localId == "pivot_bar_home" ||
                localId == "home_tab" ||
                desc == "home" ||
                desc == "home tab" ||
                desc.startsWith("home,") ||
                text == "home"
        } != null
    }

    /**
     * Attempts to exit or collapse an active YouTube Watch player (or fullscreen video player) so
     * restricted unapproved videos are closed rather than left active on screen.
     */
    fun tryExitYouTubeWatchPlayer(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        val candidates = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser || !node.isEnabled) continue

            val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if (desc.contains("play") || desc.contains("replay") || desc.contains("unmute") || desc == "enter fullscreen") {
                if (depth < MAX_TRAVERSAL_DEPTH) {
                    val count = node.childCount
                    for (i in 0 until count) {
                        val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                        queue.add(child to (depth + 1))
                    }
                }
                continue
            }

            val priority = when {
                localId == "player_collapse_button" ||
                    desc == "minimize" ||
                    desc == "collapse" ||
                    desc == "close player" ||
                    desc == "collapse player" -> 1
                desc.contains("exit fullscreen") || desc.contains("exit full screen") -> 2
                localId == "reel_back_button" ||
                    localId == "back_button" ||
                    localId == "close_button" ||
                    desc == "navigate up" ||
                    desc == "close" -> 3
                else -> 0
            }
            if (priority > 0 && findClickableSelfOrAncestor(node) != null) {
                candidates.add(priority to node)
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val best = candidates.minByOrNull { it.first }?.second ?: return false
        return performClickOnNodeOrAncestor(best)
    }

    private fun hasAncestorWithLocalId(node: AccessibilityNodeInfo, targetLocalIds: Set<String>): Boolean {
        var current = runCatching { node.parent }.getOrNull()
        var hops = 0
        while (current != null && hops <= 4) {
            val localId = current.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            if (localId in targetLocalIds) return true
            current = runCatching { current.parent }.getOrNull()
            hops++
        }
        return false
    }

    /**
     * Best-effort supported Accessibility action on YouTube's Picture-in-Picture window ONLY.
     * Strictly verifies `packageName == com.google.android.youtube` so unrelated apps' PiP windows
     * are never touched.
     *
     * Priority:
     * 1. Click visible Close / Dismiss button on YouTube's PiP window.
     * 2. Otherwise click visible Pause button on YouTube's PiP window.
     * 3. Otherwise tap the clickable PiP surface once to reveal controls or expand back to YouTube
     *    where standard watch-player restriction can dismiss playback.
     */
    fun tryDismissYouTubePipWindow(pipRoot: AccessibilityNodeInfo?): Boolean {
        if (pipRoot == null) return false
        runCatching { pipRoot.refresh() }
        val rootPkg = pipRoot.packageName?.toString()
        if (!rootPkg.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        var closeNode: AccessibilityNodeInfo? = null
        var pauseNode: AccessibilityNodeInfo? = null
        var fallbackClickable: AccessibilityNodeInfo? = null

        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(pipRoot to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_PIP_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser) continue

            if (node.isClickable) {
                val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
                val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val combined = "$desc $text"

                if (closeNode == null && (
                        localId.contains("close") ||
                            localId.contains("dismiss") ||
                            combined.contains("close") ||
                            combined.contains("dismiss") ||
                            combined.contains("exit picture")
                        )
                ) {
                    closeNode = node
                    break
                }
                if (pauseNode == null && (combined.contains("pause") || localId.contains("pause"))) {
                    pauseNode = node
                }
                if (fallbackClickable == null) {
                    fallbackClickable = node
                }
            }

            if (depth < 8) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val target = closeNode ?: pauseNode ?: fallbackClickable ?: return false
        return runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
    }

    private fun findFirstVisibleNode(
        rootNode: AccessibilityNodeInfo,
        maxNodes: Int,
        predicate: (AccessibilityNodeInfo, String) -> Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser) continue
            val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            if (predicate(node, localId)) return node
            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }
        return null
    }

    private fun isExcludedYouTubeSubtree(localId: String): Boolean {
        if (localId.isEmpty()) return false
        if (localId in YOUTUBE_EXCLUDED_SUBTREE_IDS) return true
        return localId.contains("related") ||
            localId.contains("compact_video") ||
            localId.contains("comment") ||
            localId.contains("engagement_panel") ||
            localId.contains("autonav")
    }

    private fun looksLikeFeedCardDescription(desc: String): Boolean {
        val lower = desc.lowercase()
        return desc.contains('•') ||
            lower.contains(" views") ||
            lower.contains(" ago") ||
            lower.contains(" watching") ||
            lower.contains(" minutes") ||
            lower.contains(" seconds")
    }

    private fun cleanOwnerLabel(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 100) return null
        if (looksLikeFeedCardDescription(trimmed)) return null
        val withoutPrefix = if (trimmed.startsWith("Go to channel", ignoreCase = true)) {
            trimmed.substringAfter("Go to channel", "").trim().removePrefix(":").trim()
        } else {
            trimmed
        }
        val cleaned = SUBSCRIBER_SUFFIX_REGEX.replace(withoutPrefix, "").trim()
        if (cleaned.isEmpty() || cleaned.length > 80) return null
        return cleaned
    }

    /**
     * Best-effort silent media quieting for short-form feeds (Shorts, Reels, Spotlight).
     * Pauses or mutes active playback only when an explicit pause/mute control is exposed,
     * never clicking "Play", "Replay", or "Unmute".
     */
    fun tryQuietShortFormMedia(packageName: String, rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(packageName, ignoreCase = true)) {
            return false
        }

        val target = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isEnabled) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if (desc.contains("unmute") || localId.contains("unmute") ||
                desc.contains("play") || desc.contains("replay")
            ) {
                return@findFirstVisibleNode false
            }
            val isPause = desc == "pause" ||
                desc == "pause video" ||
                desc == "pause short" ||
                desc == "pause reel" ||
                desc.startsWith("pause ") ||
                (localId == "player_control_play_pause_replay_button" && desc.contains("pause"))
            val isMute = desc == "mute" ||
                desc == "mute audio" ||
                desc == "mute video" ||
                desc == "mute reel" ||
                desc == "turn off sound" ||
                desc == "turn sound off" ||
                desc == "sound off" ||
                (localId.contains("mute") && !localId.contains("unmute") && desc.isEmpty())
            (isPause || isMute) && findClickableSelfOrAncestor(node) != null
        } ?: return false

        return performClickOnNodeOrAncestor(target)
    }

    /**
     * Strictly switches Instagram (`com.instagram.android`) from Reels to Instagram's Messages
     * (Direct / Inbox) tab ONLY. Never clicks Home, Search/Explore, Profile, Create, Share/Send
     * reel overlays, or any generic sibling tab, and never exits Instagram.
     */
    fun trySwitchInstagramToMessagesTab(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true)) {
            return false
        }

        val candidates = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser || !node.isEnabled) continue

            if (!node.isSelected) {
                val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
                val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
                val priority = instagramMessagesTabPriority(localId, desc, text)
                if (priority > 0 && findClickableSelfOrAncestor(node) != null) {
                    candidates.add(priority to node)
                }
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val best = candidates.minByOrNull { it.first }?.second ?: return false
        return performClickOnNodeOrAncestor(best)
    }

    /**
     * Switches to Instagram's Home tab (even if already selected, so a scrolled Home feed
     * returns to top and reveals the top-bar Messages/Inbox action button). Never clicks
     * Reels, Search/Explore, Profile, Create, Share, or Send.
     */
    fun tryClickInstagramHomeTabForMessagesHop(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true)) {
            return false
        }

        val candidates = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_INSTAGRAM_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser || !node.isEnabled) continue

            val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            if (!isRestrictedOrCreateControl(localId, desc, text)) {
                val priority = when {
                    localId in setOf("feed_tab", "tab_home", "home_tab") -> 1
                    desc == "home" || desc == "home tab" || desc.startsWith("home,") -> 2
                    text == "home" -> 3
                    else -> 0
                }
                if (priority > 0 && findClickableSelfOrAncestor(node) != null) {
                    candidates.add(priority to node)
                }
            }

            if (depth < MAX_INSTAGRAM_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val best = candidates.minByOrNull { it.first }?.second ?: return false
        return performClickOnNodeOrAncestor(best)
    }

    /**
     * Silently switches from a restricted screen (Instagram Reels -> Messages tab ONLY; Facebook
     * Reels / Snapchat Spotlight / Browser -> another safe screen inside the SAME app) without
     * displaying any overlay/toast and without exiting the app.
     *
     * YouTube Focus is strictly quiet-only and therefore NEVER switches tabs or navigates away.
     */
    fun trySwitchToSafeInAppScreen(packageName: String, rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(packageName, ignoreCase = true)) {
            return false
        }

        // YouTube Focus is strictly quiet-only: never switch tabs or navigate away.
        if (packageName.equals(FocusedContentEnvironment.YOUTUBE_PACKAGE, ignoreCase = true)) {
            return false
        }

        // Instagram Reels must switch STRICTLY to the Messages tab (never Home/Search/Profile/sibling).
        if (packageName.equals(SocialPlatform.INSTAGRAM.primaryPackage, ignoreCase = true)) {
            return trySwitchInstagramToMessagesTab(rootNode)
        }

        val isBrowser = SupportedBrowsers.isSupportedBrowser(packageName)
        if (isBrowser) {
            return trySwitchBrowserToSafeScreen(rootNode)
        }

        val candidates = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        var selectedRestrictedNode: AccessibilityNodeInfo? = null

        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser) continue

            val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()

            if (node.isSelected && isRestrictedTabLabel(localId, desc, text)) {
                selectedRestrictedNode = node
            }

            if (!node.isSelected && !isRestrictedOrCreateControl(localId, desc, text)) {
                val priority = safeInAppTabPriority(packageName, localId, desc, text)
                if (priority > 0 && findClickableSelfOrAncestor(node) != null) {
                    candidates.add(priority to node)
                }
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val best = candidates.minByOrNull { it.first }?.second
        if (best != null && performClickOnNodeOrAncestor(best)) {
            return true
        }

        // Snapchat Spotlight must only route to Chat/Messages (never Camera, Stories, or Map).
        if (packageName.equals(SocialPlatform.SNAPCHAT.primaryPackage, ignoreCase = true)) {
            return false
        }

        // Localized / updated-layout fallback: find a safe non-selected sibling tab beside the selected restricted tab.
        val restrictedTab = selectedRestrictedNode ?: return false
        return tryClickSafeSiblingTab(restrictedTab)
    }

    /**
     * Clicks an explicit in-app Back / Navigate-up / Close button inside a pushed full-screen
     * viewer (when bottom navigation tabs are temporarily hidden). Because this invokes an in-app
     * view action rather than system navigation, it returns to the parent screen inside the app
     * without risking an app exit.
     */
    fun tryClickInAppDismissButton(packageName: String, rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != null && !rootPkg.equals(packageName, ignoreCase = true)) {
            return false
        }

        val target = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isEnabled) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val isDismissId = localId == "reel_back_button" ||
                localId == "action_bar_button_back" ||
                localId == "player_collapse_button" ||
                localId == "back_button" ||
                localId == "close_button" ||
                localId == "dismiss_button"
            val isDismissDesc = desc == "navigate up" ||
                desc == "back" ||
                desc == "go back" ||
                desc == "close" ||
                desc == "minimize" ||
                desc == "collapse"
            (isDismissId || isDismissDesc) && findClickableSelfOrAncestor(node) != null
        } ?: return false

        return performClickOnNodeOrAncestor(target)
    }

    fun tryClickBrowserNewTabInSwitcher(rootNode: AccessibilityNodeInfo?): Boolean {
        if (rootNode == null) return false
        runCatching { rootNode.refresh() }
        val target = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (!node.isEnabled) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val isNewTab = localId == "new_tab_button" ||
                localId == "mozac_browser_tabs_new_tab" ||
                localId == "new_tab" ||
                localId == "add_tab" ||
                desc == "new tab" ||
                desc == "open new tab" ||
                text == "new tab"
            isNewTab && findClickableSelfOrAncestor(node) != null
        } ?: return false
        return performClickOnNodeOrAncestor(target)
    }

    fun trySwitchBrowserToSafeScreen(
        rootNode: AccessibilityNodeInfo,
        skipHome: Boolean = false
    ): Boolean {
        val candidates = ArrayList<Pair<Int, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(rootNode to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_VISITED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isPassword || !node.isVisibleToUser) continue

            val localId = node.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()

            val priority = when {
                (localId == "new_tab_button" ||
                    localId == "mozac_browser_tabs_new_tab" ||
                    localId == "new_tab" ||
                    localId == "add_tab" ||
                    desc == "new tab" ||
                    desc == "open new tab" ||
                    text == "new tab") && node.isEnabled -> 1
                (localId == "close_tab_button" ||
                    localId == "tab_close_button" ||
                    desc == "close tab" ||
                    desc.startsWith("close ") && desc.endsWith(" tab")) && node.isEnabled -> 2
                !skipHome && (localId == "home_button" ||
                    localId == "mozac_browser_toolbar_home_button" ||
                    localId == "toolbar_btn_home" ||
                    desc == "home" ||
                    desc == "homepage") && node.isEnabled -> 3
                (localId == "tab_switcher_button" ||
                    localId == "tab_button" ||
                    localId == "tabs_button" ||
                    localId == "tab_switcher" ||
                    localId == "counter_root" ||
                    desc.contains("switch or close tabs") ||
                    desc.contains("open tabs")) && node.isEnabled -> 4
                !skipHome && (localId == "back_button" ||
                    localId == "mozac_browser_toolbar_back_button" ||
                    desc == "back" ||
                    desc == "go back" ||
                    desc == "navigate back") && node.isEnabled -> 5
                else -> 0
            }
            if (priority > 0 && findClickableSelfOrAncestor(node) != null) {
                candidates.add(priority to node)
            }

            if (depth < MAX_TRAVERSAL_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.add(child to (depth + 1))
                }
            }
        }

        val best = candidates.minByOrNull { it.first }?.second ?: return false
        return performClickOnNodeOrAncestor(best)
    }

    private fun instagramMessagesTabPriority(
        localId: String,
        desc: String,
        text: String
    ): Int {
        // Strictly reject Reel overlay Share/Send buttons and non-Messages tabs (Home, Search, Profile, Create, Reels).
        val combined = "$localId $desc $text"
        if (combined.contains("share") ||
            combined.contains("send") ||
            combined.contains("comment") ||
            combined.contains("like") ||
            combined.contains("reel") ||
            combined.contains("clips") ||
            combined.contains("feed_tab") ||
            combined.contains("search_tab") ||
            combined.contains("profile_tab") ||
            combined.contains("creation_tab") ||
            desc == "home" ||
            desc == "search" ||
            desc == "search and explore" ||
            desc == "explore" ||
            desc == "profile" ||
            desc == "create"
        ) {
            return 0
        }

        // Priority 1: Bottom navigation bar Messages/Direct tab IDs
        if (localId in setOf(
                "direct_tab",
                "tab_direct",
                "messages_tab",
                "tab_messages",
                "messaging_tab",
                "inbox_tab",
                "direct_inbox_tab"
            )
        ) {
            return 1
        }

        // Priority 2: Action bar Direct/Inbox button IDs
        if (localId in setOf(
                "action_bar_inbox_button",
                "direct_inbox_button",
                "inbox_button",
                "messages_button"
            )
        ) {
            return 2
        }

        // Priority 3: Explicit Messages / Direct / Inbox / Chats accessibility labels (including unread badges)
        fun matchesMessagesLabel(value: String): Boolean {
            if (value.isEmpty()) return false
            if (value in setOf(
                    "messages",
                    "message",
                    "messages tab",
                    "direct",
                    "direct messages",
                    "direct tab",
                    "inbox",
                    "inbox tab",
                    "chats",
                    "chats tab",
                    "messenger"
                )
            ) {
                return true
            }
            val prefixes = listOf(
                "messages,", "messages ", "messages·",
                "direct,", "direct ", "direct·",
                "inbox,", "inbox ", "inbox·",
                "chats,", "chats ", "chats·"
            )
            if (prefixes.any { value.startsWith(it) }) return true
            if (value.endsWith("unread messages") || value.endsWith("unread message")) return true
            return false
        }

        if (matchesMessagesLabel(desc) || matchesMessagesLabel(text)) {
            return 3
        }
        return 0
    }

    private fun safeInAppTabPriority(
        packageName: String,
        localId: String,
        desc: String,
        text: String
    ): Int {
        fun matchesLabel(vararg labels: String): Boolean {
            return labels.any { label ->
                desc == label ||
                    desc.startsWith("$label,") ||
                    desc.startsWith("$label ") ||
                    text == label
            }
        }

        return when {
            packageName.equals("com.facebook.katana", ignoreCase = true) ||
                packageName.equals("com.facebook.lite", ignoreCase = true) -> when {
                matchesLabel("home", "feed", "news feed") -> 1
                matchesLabel("friends") -> 2
                matchesLabel("groups") -> 3
                matchesLabel("notifications") -> 4
                matchesLabel("menu") -> 5
                else -> 0
            }
            packageName.equals("com.snapchat.android", ignoreCase = true) -> when {
                localId == "ngs_chat_icon_container" ||
                    localId == "chat_tab" ||
                    matchesLabel("chat", "chats", "messages", "message") -> 1
                else -> 0
            }
            else -> 0
        }
    }

    private fun isRestrictedTabLabel(localId: String, desc: String, text: String): Boolean {
        val combined = "$localId $desc $text"
        return combined.contains("shorts") ||
            combined.contains("reels") ||
            combined.contains("clips_tab") ||
            combined.contains("spotlight")
    }

    private fun isRestrictedOrCreateControl(localId: String, desc: String, text: String): Boolean {
        val combined = "$localId $desc $text"
        return combined.contains("shorts") ||
            combined.contains("reels") ||
            combined.contains("clips_tab") ||
            combined.contains("spotlight") ||
            desc == "create" ||
            desc.startsWith("create ") ||
            text == "create" ||
            localId.contains("creation_tab") ||
            localId.contains("pivot_bar_create")
    }

    private fun tryClickSafeSiblingTab(selectedRestrictedNode: AccessibilityNodeInfo): Boolean {
        var container = runCatching { selectedRestrictedNode.parent }.getOrNull()
        var levelsUp = 0
        while (container != null && levelsUp < 3) {
            val childCount = container.childCount
            if (childCount >= 2) {
                for (i in 0 until childCount) {
                    val sibling = runCatching { container.getChild(i) }.getOrNull() ?: continue
                    if (!sibling.isVisibleToUser || sibling.isSelected || sibling.isPassword) continue
                    val localId = sibling.viewIdResourceName?.substringAfter(":id/", "")?.lowercase().orEmpty()
                    val desc = sibling.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                    val text = sibling.text?.toString()?.trim()?.lowercase().orEmpty()
                    if (isRestrictedOrCreateControl(localId, desc, text)) continue
                    if (performClickOnNodeOrAncestor(sibling)) {
                        return true
                    }
                }
            }
            container = runCatching { container.parent }.getOrNull()
            levelsUp++
        }
        return false
    }

    private fun findClickableSelfOrAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops <= 3) {
            if (current.isClickable && current.isEnabled) {
                return current
            }
            current = runCatching { current.parent }.getOrNull()
            hops++
        }
        return null
    }

    private fun performClickOnNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        val clickable = findClickableSelfOrAncestor(node) ?: return false
        return runCatching { clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
    }

    private fun extractBrowserSnapshot(
        packageName: String,
        rootNode: AccessibilityNodeInfo,
        urlBarViewIds: List<String>
    ): WindowInspectionSnapshot {
        for (id in urlBarViewIds) {
            val matches = runCatching { rootNode.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
            if (matches.isNullOrEmpty()) continue
            val node = matches.firstOrNull { !it.isPassword && it.isVisibleToUser }
                ?: matches.firstOrNull { !it.isPassword }
                ?: continue
            val focused = node.isFocused
            val text = node.text?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            return WindowInspectionSnapshot(
                packageName = packageName,
                viewIds = setOf(id),
                browserUrlBarText = text,
                isBrowserUrlBarFocused = focused
            )
        }

        val targetIds = urlBarViewIds.map { it.lowercase() }.toSet()
        val targetLocalIds = urlBarViewIds.map { it.substringAfter(":id/", it).lowercase() }.toSet()
        val fallbackNode = findFirstVisibleNode(rootNode, MAX_VISITED_NODES) { node, localId ->
            if (node.isPassword) return@findFirstVisibleNode false
            val fullId = node.viewIdResourceName?.lowercase().orEmpty()
            fullId in targetIds || localId in targetLocalIds
        }
        if (fallbackNode != null) {
            val id = fallbackNode.viewIdResourceName ?: urlBarViewIds.firstOrNull().orEmpty()
            val focused = fallbackNode.isFocused
            val text = fallbackNode.text?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: fallbackNode.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            return WindowInspectionSnapshot(
                packageName = packageName,
                viewIds = setOf(id),
                browserUrlBarText = text,
                isBrowserUrlBarFocused = focused
            )
        }
        return WindowInspectionSnapshot(packageName = packageName)
    }
}
