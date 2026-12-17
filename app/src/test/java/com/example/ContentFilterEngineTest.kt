package com.example

import com.example.domain.model.BlockedTopic
import com.example.domain.model.ContentFilterOutcome
import com.example.domain.model.ShieldPreferences
import com.example.service.ShortFormDetector
import com.example.service.ShortFormDetector.NodeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentFilterEngineTest {

    @Test
    fun `allows regular YouTube video and untagged Shorts by default when no blocked match`() {
        val regularVideoNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/watch_player",
                className = "android.view.ViewGroup",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/title",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Morning Coffee Routine and Book Notes",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val regularDecision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = regularVideoNodes,
            prefs = ShieldPreferences(
                blockYouTubeVideos = true,
                keywordFilterEnabled = true
            )
        )
        assertFalse(regularDecision.shouldBlock)
        assertEquals(ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH, regularDecision.outcome)

        val untaggedShortNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/reel_watch_player",
                className = "android.widget.FrameLayout",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val untaggedDecision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = untaggedShortNodes,
            prefs = ShieldPreferences(
                blockYouTubeShorts = true,
                keywordFilterEnabled = true
            )
        )
        assertFalse(untaggedDecision.shouldBlock)
        assertEquals(ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH, untaggedDecision.outcome)
    }

    @Test
    fun `blocks YouTube video and Short when custom blocked keyword appears in title or description`() {
        val videoByDescriptionNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/watch_player",
                className = "android.view.ViewGroup",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/title",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Weekend Recap",
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/description",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Full playthrough spoilers included",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val videoDecision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = videoByDescriptionNodes,
            prefs = ShieldPreferences(
                blockYouTubeVideos = true,
                keywordFilterEnabled = true,
                blockedTopics = emptySet(),
                customBlockKeywords = setOf("spoiler")
            )
        )
        assertTrue(videoDecision.shouldBlock)
        assertEquals(ContentFilterOutcome.BLOCK_KEYWORD, videoDecision.outcome)

        val shortByTitleNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/reel_watch_player",
                className = "android.widget.FrameLayout",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/reel_main_title",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Top 5 anime edits today",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val shortDecision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = shortByTitleNodes,
            prefs = ShieldPreferences(
                blockYouTubeShorts = true,
                keywordFilterEnabled = true,
                blockedTopics = emptySet(),
                customBlockKeywords = setOf("anime")
            )
        )
        assertTrue(shortDecision.shouldBlock)
        assertEquals(ContentFilterOutcome.BLOCK_KEYWORD, shortDecision.outcome)
    }

    @Test
    fun `blocks enabled BlockedTopic and allows when that topic is disabled`() {
        val gamingReelNodes = listOf(
            NodeSnapshot(
                viewId = "com.instagram.android:id/clips_viewer_view_pager",
                className = "androidx.viewpager2.widget.ViewPager2",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.instagram.android:id/clips_video_caption",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Insane Valorant clutch gameplay",
                isSelected = false,
                isVisibleToUser = true
            )
        )

        val blockedDecision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_INSTAGRAM,
            nodes = gamingReelNodes,
            prefs = ShieldPreferences(
                blockInstagramReels = true,
                keywordFilterEnabled = true,
                blockedTopics = setOf(BlockedTopic.GAMING)
            )
        )
        assertTrue(blockedDecision.shouldBlock)
        assertEquals(ContentFilterOutcome.BLOCK_TOPIC, blockedDecision.outcome)

        val allowedDecision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_INSTAGRAM,
            nodes = gamingReelNodes,
            prefs = ShieldPreferences(
                blockInstagramReels = true,
                keywordFilterEnabled = true,
                blockedTopics = setOf(BlockedTopic.PRANKS_MEMES)
            )
        )
        assertFalse(allowedDecision.shouldBlock)
        assertEquals(ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH, allowedDecision.outcome)
    }

    @Test
    fun `custom allow keyword exception prevents blocking even if blocked topic word matches`() {
        val nodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/watch_player",
                className = "android.view.ViewGroup",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/title",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Game Engine Architecture Tutorial in C++",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val decision = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = nodes,
            prefs = ShieldPreferences(
                blockYouTubeVideos = true,
                keywordFilterEnabled = true,
                blockedTopics = setOf(BlockedTopic.GAMING),
                customBlockKeywords = setOf("game"),
                customAllowKeywords = setOf("tutorial")
            )
        )
        assertFalse(decision.shouldBlock)
        assertEquals(ContentFilterOutcome.ALLOW_EXCEPTION_MATCH, decision.outcome)
    }

    @Test
    fun `unconditional short form block applies only when keyword filter is off and toggle is on`() {
        val shortNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/reel_watch_player",
                className = "android.widget.FrameLayout",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val blockedAll = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = shortNodes,
            prefs = ShieldPreferences(
                blockYouTubeShorts = true,
                keywordFilterEnabled = false,
                blockAllShortsWhenFilterOff = true
            )
        )
        assertTrue(blockedAll.shouldBlock)
        assertEquals(ContentFilterOutcome.BLOCK_UNCONDITIONAL, blockedAll.outcome)

        val paused = ShortFormDetector.evaluateFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = shortNodes,
            prefs = ShieldPreferences(
                blockYouTubeShorts = true,
                keywordFilterEnabled = false,
                blockAllShortsWhenFilterOff = false
            )
        )
        assertFalse(paused.shouldBlock)
        assertEquals(ContentFilterOutcome.ALLOW_NO_BLOCKED_MATCH, paused.outcome)
    }
}
