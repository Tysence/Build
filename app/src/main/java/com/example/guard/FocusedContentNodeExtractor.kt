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
    private const val MAX_PIP_NODES = 48
    private const val MIN_FULL_PLAYER_HEIGHT_PX = 240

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

            if (node.isPassword) continue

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
        val activeIdentity = if (surfaceState == YouTubeSurfaceState.WATCH_PLAYER &&
            (!ownerChannelId.isNullOrBlank() || !ownerHandle.isNullOrBlank() || !resolvedDisplayName.isNullOrBlank())
        ) {
            YouTubeChannelIdentity(
                channelId = ownerChannelId,
                handle = ownerHandle,
                exactDisplayName = resolvedDisplayName,
                isFromActiveWatchOwner = true
            )
        } else {
            null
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
            if (!node.isClickable) return@findFirstVisibleNode false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val isPauseButton = localId == "player_control_play_pause_replay_button" &&
                desc.contains("pause")
            isPauseButton || desc == "pause video" || desc == "pause"
        } ?: return false

        return runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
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
            if (!node.isClickable) return@findFirstVisibleNode false
            if (localId in YOUTUBE_MINIPLAYER_CLOSE_IDS) return@findFirstVisibleNode true
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            desc.contains("close miniplayer") ||
                desc.contains("dismiss miniplayer") ||
                desc == "close player"
        } ?: return false

        return runCatching { closeNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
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

    private fun extractBrowserSnapshot(
        packageName: String,
        rootNode: AccessibilityNodeInfo,
        urlBarViewIds: List<String>
    ): WindowInspectionSnapshot {
        for (id in urlBarViewIds) {
            val matches = runCatching { rootNode.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
            if (matches.isNullOrEmpty()) continue
            val node = matches.firstOrNull { !it.isPassword } ?: continue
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
        return WindowInspectionSnapshot(packageName = packageName)
    }
}
