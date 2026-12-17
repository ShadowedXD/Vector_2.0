package com.example.service

import android.view.accessibility.AccessibilityNodeInfo
import com.example.domain.model.ContentFilterDecision
import com.example.domain.model.ContentFilterOutcome
import com.example.domain.model.ShieldPreferences

/**
 * Inspects AccessibilityNodeInfo trees for YouTube (Shorts, regular videos, mini-player),
 * Instagram Reels, and Facebook Reels, extracts title & description metadata, and evaluates
 * blocklist rules via [ContentFilterEngine].
 */
object ShortFormDetector {

    const val PKG_YOUTUBE = "com.google.android.youtube"
    const val PKG_YOUTUBE_REVANCED = "app.revanced.android.youtube"
    const val PKG_INSTAGRAM = "com.instagram.android"
    const val PKG_FACEBOOK = "com.facebook.katana"
    const val PKG_FACEBOOK_LITE = "com.facebook.lite"

    val TARGET_PACKAGES = setOf(
        PKG_YOUTUBE,
        PKG_YOUTUBE_REVANCED,
        PKG_INSTAGRAM,
        PKG_FACEBOOK,
        PKG_FACEBOOK_LITE
    )

    private val YOUTUBE_SHORTS_VIEW_IDS = setOf(
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/reel_player_page_container",
        "com.google.android.youtube:id/reel_watch_player",
        "com.google.android.youtube:id/shorts_player_view",
        "com.google.android.youtube:id/reel_progress_bar",
        "com.google.android.youtube:id/reel_player_overlay_view",
        "app.revanced.android.youtube:id/reel_recycler",
        "app.revanced.android.youtube:id/reel_player_page_container",
        "app.revanced.android.youtube:id/reel_watch_player"
    )

    private val YOUTUBE_LONGFORM_IDS = setOf(
        "com.google.android.youtube:id/watch_player",
        "com.google.android.youtube:id/player_fragment_container",
        "app.revanced.android.youtube:id/watch_player",
        "app.revanced.android.youtube:id/player_fragment_container"
    )

    private val YOUTUBE_MINIPLAYER_CONTAINER_IDS = setOf(
        "com.google.android.youtube:id/floaty_bar_controls_view",
        "com.google.android.youtube:id/next_gen_watch_mini_player",
        "com.google.android.youtube:id/watch_while_time_bar_view",
        "app.revanced.android.youtube:id/floaty_bar_controls_view",
        "app.revanced.android.youtube:id/next_gen_watch_mini_player"
    )

    private val YOUTUBE_MINIPLAYER_CLOSE_IDS = setOf(
        "com.google.android.youtube:id/mini_player_close_button",
        "com.google.android.youtube:id/miniplayer_close_button",
        "com.google.android.youtube:id/floaty_bar_close_button",
        "app.revanced.android.youtube:id/mini_player_close_button",
        "app.revanced.android.youtube:id/miniplayer_close_button"
    )

    private val YOUTUBE_PLAY_PAUSE_IDS = setOf(
        "com.google.android.youtube:id/player_control_play_pause_replay_button",
        "com.google.android.youtube:id/mini_player_play_pause_replay_button",
        "app.revanced.android.youtube:id/player_control_play_pause_replay_button"
    )

    private val YOUTUBE_TITLE_DESCRIPTION_VIEW_IDS = setOf(
        "com.google.android.youtube:id/title",
        "com.google.android.youtube:id/video_title",
        "com.google.android.youtube:id/description",
        "com.google.android.youtube:id/expanded_description",
        "com.google.android.youtube:id/attributed_description",
        "com.google.android.youtube:id/video_metadata_layout",
        "com.google.android.youtube:id/channel_name",
        "com.google.android.youtube:id/reel_main_title",
        "com.google.android.youtube:id/reel_channel_name",
        "com.google.android.youtube:id/reel_player_overlay_view",
        "app.revanced.android.youtube:id/title",
        "app.revanced.android.youtube:id/description",
        "app.revanced.android.youtube:id/channel_name",
        "app.revanced.android.youtube:id/reel_main_title"
    )

    private val INSTAGRAM_REELS_VIEW_IDS = setOf(
        "com.instagram.android:id/clips_viewer_view_pager",
        "com.instagram.android:id/clips_video_container",
        "com.instagram.android:id/clips_ufi_component",
        "com.instagram.android:id/clips_author_username",
        "com.instagram.android:id/clips_viewer_root"
    )

    private val INSTAGRAM_METADATA_VIEW_IDS = setOf(
        "com.instagram.android:id/clips_video_caption",
        "com.instagram.android:id/clips_caption_text",
        "com.instagram.android:id/clips_author_username",
        "com.instagram.android:id/clips_audio_attribution_label"
    )

    private val INSTAGRAM_DM_SAFE_IDS = setOf(
        "com.instagram.android:id/direct_thread_recycler_view",
        "com.instagram.android:id/row_thread_composer_edittext",
        "com.instagram.android:id/inbox_refreshable_thread_list_recyclerview"
    )

    private val FACEBOOK_REELS_ID_TOKENS = listOf(
        "reels_viewer",
        "fb_shorts_viewer",
        "reels_player",
        "reels_unified_player",
        "fb_shorts_player"
    )

    private val UI_CHROME_NOISE = setOf(
        "like", "dislike", "comment", "comments", "share", "remix", "subscribe",
        "subscribed", "save", "download", "clip", "more", "back", "pause", "play",
        "mute", "unmute", "follow", "following", "reels", "shorts", "home", "search",
        "skip", "next", "previous", "autoplay", "captions", "settings", "close"
    )

    data class NodeSnapshot(
        val viewId: String?,
        val className: String?,
        val contentDescription: String?,
        val text: String?,
        val isSelected: Boolean,
        val isVisibleToUser: Boolean
    )

    fun evaluateActiveWindow(
        packageName: String,
        rootNode: AccessibilityNodeInfo?,
        prefs: ShieldPreferences
    ): ContentFilterDecision {
        if (rootNode == null) {
            return ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, packageName)
        }
        val snapshots = flattenVisibleNodes(rootNode, maxNodes = 200)
        return evaluateFromSnapshots(packageName, snapshots, prefs)
    }

    fun detectBlockedShortForm(
        packageName: String,
        rootNode: AccessibilityNodeInfo?,
        prefs: ShieldPreferences
    ): String? {
        val decision = evaluateActiveWindow(packageName, rootNode, prefs)
        return if (decision.shouldBlock) decision.platformName else null
    }

    /**
     * Locates YouTube's mini-player close ("X") button so minimized videos don't keep playing
     * in a floating bar or pop-up after being blocked.
     */
    fun findYouTubeMiniPlayerCloseNode(rootNode: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (rootNode == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        var visited = 0
        var hasMiniPlayerContainer = false
        var fallbackCloseNode: AccessibilityNodeInfo? = null

        while (queue.isNotEmpty() && visited < 200) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName
            if (viewId in YOUTUBE_MINIPLAYER_CONTAINER_IDS && node.isVisibleToUser) {
                hasMiniPlayerContainer = true
            }
            if (viewId in YOUTUBE_MINIPLAYER_CLOSE_IDS && node.isVisibleToUser && node.isClickable) {
                return node
            }
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            if (node.isVisibleToUser && node.isClickable &&
                (desc.contains("close miniplayer") || desc.contains("close player") || desc == "close")
            ) {
                fallbackCloseNode = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return if (hasMiniPlayerContainer) fallbackCloseNode else null
    }

    /**
     * Locates a clickable Pause control in an active player so playback can be paused
     * before navigating back, preventing Android Picture-in-Picture pop-up launch.
     */
    fun findPauseButtonNode(rootNode: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (rootNode == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        var visited = 0

        while (queue.isNotEmpty() && visited < 180) {
            val node = queue.removeFirst()
            visited++
            if (node.isVisibleToUser && node.isClickable) {
                val viewId = node.viewIdResourceName
                val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                if ((viewId in YOUTUBE_PLAY_PAUSE_IDS && desc.contains("pause")) ||
                    desc == "pause video" || desc == "pause" || desc == "pause reel"
                ) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /**
     * Locates a close/dismiss button inside a floating PiP window.
     */
    fun findPipCloseNode(rootNode: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (rootNode == null) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        var visited = 0
        while (queue.isNotEmpty() && visited < 80) {
            val node = queue.removeFirst()
            visited++
            if (node.isVisibleToUser && node.isClickable) {
                val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
                val viewId = node.viewIdResourceName?.lowercase().orEmpty()
                if (desc.contains("close") || desc.contains("dismiss") ||
                    viewId.contains("close") || viewId.contains("dismiss")
                ) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    internal fun evaluateFromSnapshots(
        packageName: String,
        nodes: List<NodeSnapshot>,
        prefs: ShieldPreferences
    ): ContentFilterDecision {
        return when (packageName) {
            PKG_YOUTUBE, PKG_YOUTUBE_REVANCED -> {
                when {
                    isYouTubeShortsActive(nodes) -> {
                        if (!prefs.blockYouTubeShorts) {
                            ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, "YouTube Shorts")
                        } else {
                            val metadata = extractYouTubeMetadata(nodes)
                            ContentFilterEngine.evaluate("YouTube Shorts", isShortFormFeed = true, metadata, prefs)
                        }
                    }

                    isYouTubeLongFormActive(nodes) -> {
                        if (!prefs.blockYouTubeVideos || !prefs.keywordFilterEnabled) {
                            ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, "YouTube Video")
                        } else {
                            val metadata = extractYouTubeMetadata(nodes)
                            ContentFilterEngine.evaluate("YouTube Video", isShortFormFeed = false, metadata, prefs)
                        }
                    }

                    else -> ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, "YouTube")
                }
            }

            PKG_INSTAGRAM -> {
                if (!prefs.blockInstagramReels || !isInstagramReelsActive(nodes)) {
                    ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, "Instagram")
                } else {
                    val metadata = extractInstagramReelsMetadata(nodes)
                    ContentFilterEngine.evaluate("Instagram Reels", isShortFormFeed = true, metadata, prefs)
                }
            }

            PKG_FACEBOOK, PKG_FACEBOOK_LITE -> {
                if (!prefs.blockFacebookReels || !isFacebookReelsActive(nodes)) {
                    ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, "Facebook")
                } else {
                    val metadata = extractGenericFeedMetadata(nodes)
                    ContentFilterEngine.evaluate("Facebook Reels", isShortFormFeed = true, metadata, prefs)
                }
            }

            else -> ContentFilterDecision(ContentFilterOutcome.PASS_NON_VIDEO, packageName)
        }
    }

    internal fun detectFromSnapshots(
        packageName: String,
        nodes: List<NodeSnapshot>,
        prefs: ShieldPreferences
    ): String? {
        val decision = evaluateFromSnapshots(packageName, nodes, prefs)
        return if (decision.shouldBlock) decision.platformName else null
    }

    internal fun isYouTubeShortsActive(nodes: List<NodeSnapshot>): Boolean {
        val hasLongFormPlayer = isYouTubeLongFormActive(nodes)
        val hasShortsContainer = nodes.any { it.viewId in YOUTUBE_SHORTS_VIEW_IDS && it.isVisibleToUser }
        if (hasShortsContainer) return true

        if (!hasLongFormPlayer) {
            val shortsTabSelected = nodes.any { node ->
                node.isSelected &&
                    node.isVisibleToUser &&
                    (node.contentDescription?.equals("Shorts", ignoreCase = true) == true ||
                        node.viewId?.contains("shorts_pivot", ignoreCase = true) == true)
            }
            if (shortsTabSelected) return true
        }
        return false
    }

    internal fun isYouTubeLongFormActive(nodes: List<NodeSnapshot>): Boolean {
        return nodes.any { it.viewId in YOUTUBE_LONGFORM_IDS && it.isVisibleToUser }
    }

    internal fun isInstagramReelsActive(nodes: List<NodeSnapshot>): Boolean {
        val inDirectMessages = nodes.any { it.viewId in INSTAGRAM_DM_SAFE_IDS && it.isVisibleToUser }
        if (inDirectMessages) return false

        val hasClipsContainer = nodes.any { it.viewId in INSTAGRAM_REELS_VIEW_IDS && it.isVisibleToUser }
        if (hasClipsContainer) return true

        return nodes.any { node ->
            node.isSelected &&
                node.isVisibleToUser &&
                (node.viewId == "com.instagram.android:id/clips_tab" ||
                    node.contentDescription?.equals("Reels", ignoreCase = true) == true)
        }
    }

    internal fun isFacebookReelsActive(nodes: List<NodeSnapshot>): Boolean {
        val hasFacebookReelsId = nodes.any { node ->
            val id = node.viewId.orEmpty()
            node.isVisibleToUser && FACEBOOK_REELS_ID_TOKENS.any { token ->
                id.contains(token, ignoreCase = true)
            }
        }
        if (hasFacebookReelsId) return true

        val hasSelectedReelsTab = nodes.any { node ->
            node.isVisibleToUser &&
                node.isSelected &&
                (node.contentDescription?.contains("Reels", ignoreCase = true) == true ||
                    node.text?.equals("Reels", ignoreCase = true) == true)
        }
        val hasFullScreenPager = nodes.any { node ->
            node.isVisibleToUser &&
                (node.className?.contains("ViewPager", ignoreCase = true) == true)
        }
        return hasSelectedReelsTab && hasFullScreenPager
    }

    private fun extractYouTubeMetadata(nodes: List<NodeSnapshot>): List<String> {
        val prioritized = nodes.asSequence()
            .filter { it.isVisibleToUser && it.viewId in YOUTUBE_TITLE_DESCRIPTION_VIEW_IDS }
            .flatMap { listOfNotNull(it.text, it.contentDescription).asSequence() }
            .filter { isUsefulMetadataText(it) }
            .toList()
        val extraText = extractGenericFeedMetadata(nodes)
        return (prioritized + extraText).distinct().take(20)
    }

    private fun extractInstagramReelsMetadata(nodes: List<NodeSnapshot>): List<String> {
        val prioritized = nodes.asSequence()
            .filter { it.isVisibleToUser && it.viewId in INSTAGRAM_METADATA_VIEW_IDS }
            .flatMap { listOfNotNull(it.text, it.contentDescription).asSequence() }
            .filter { isUsefulMetadataText(it) }
            .toList()
        val extraText = extractGenericFeedMetadata(nodes)
        return (prioritized + extraText).distinct().take(20)
    }

    private fun extractGenericFeedMetadata(nodes: List<NodeSnapshot>): List<String> {
        return nodes.asSequence()
            .filter { it.isVisibleToUser }
            .flatMap { listOfNotNull(it.text, it.contentDescription).asSequence() }
            .map { it.trim() }
            .filter { isUsefulMetadataText(it) }
            .distinct()
            .take(18)
            .toList()
    }

    private fun isUsefulMetadataText(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.length < 3) return false
        val lower = trimmed.lowercase()
        if (lower in UI_CHROME_NOISE) return false
        if (trimmed.all { it.isDigit() || it == ':' || it == '.' || it == ',' }) return false
        return true
    }

    private fun flattenVisibleNodes(
        root: AccessibilityNodeInfo,
        maxNodes: Int
    ): List<NodeSnapshot> {
        val result = ArrayList<NodeSnapshot>(64)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty() && result.size < maxNodes) {
            val node = queue.removeFirst()
            result.add(
                NodeSnapshot(
                    viewId = node.viewIdResourceName,
                    className = node.className?.toString(),
                    contentDescription = node.contentDescription?.toString(),
                    text = node.text?.toString(),
                    isSelected = node.isSelected,
                    isVisibleToUser = node.isVisibleToUser
                )
            )
            val childCount = node.childCount
            for (i in 0 until childCount) {
                node.getChild(i)?.let { child ->
                    if (result.size + queue.size < maxNodes) {
                        queue.add(child)
                    }
                }
            }
        }
        return result
    }
}
