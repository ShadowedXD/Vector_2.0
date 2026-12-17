package com.example

import com.example.domain.model.BlockedTopic
import com.example.domain.model.ShieldPreferences
import com.example.service.ShortFormDetector
import com.example.service.ShortFormDetector.NodeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortFormDetectorTest {

    @Test
    fun `detects YouTube Shorts unconditionally when keyword filter off and unconditional block enabled`() {
        val nodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/reel_watch_player",
                className = "android.widget.FrameLayout",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            )
        )
        val result = ShortFormDetector.detectFromSnapshots(
            packageName = ShortFormDetector.PKG_YOUTUBE,
            nodes = nodes,
            prefs = ShieldPreferences(
                blockYouTubeShorts = true,
                keywordFilterEnabled = false,
                blockAllShortsWhenFilterOff = true
            )
        )
        assertEquals("YouTube Shorts", result)
    }

    @Test
    fun `allows normal YouTube video and blocks when blocked keyword is in description`() {
        val cleanNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/watch_player",
                className = "android.view.ViewGroup",
                contentDescription = "Video player",
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/title",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Physics Lecture - Quantum Mechanics Tutorial",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        assertNull(
            ShortFormDetector.detectFromSnapshots(
                packageName = ShortFormDetector.PKG_YOUTUBE,
                nodes = cleanNodes,
                prefs = ShieldPreferences(blockYouTubeShorts = true, blockYouTubeVideos = true)
            )
        )

        val blockedDescriptionNodes = listOf(
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/watch_player",
                className = "android.view.ViewGroup",
                contentDescription = "Video player",
                text = null,
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/title",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Late Night Stream",
                isSelected = false,
                isVisibleToUser = true
            ),
            NodeSnapshot(
                viewId = "com.google.android.youtube:id/expanded_description",
                className = "android.widget.TextView",
                contentDescription = null,
                text = "Live gaming highlights and reactions",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        assertEquals(
            "YouTube Video",
            ShortFormDetector.detectFromSnapshots(
                packageName = ShortFormDetector.PKG_YOUTUBE,
                nodes = blockedDescriptionNodes,
                prefs = ShieldPreferences(
                    blockYouTubeVideos = true,
                    keywordFilterEnabled = true,
                    blockedTopics = setOf(BlockedTopic.GAMING)
                )
            )
        )
    }

    @Test
    fun `blocks matching Instagram Reels while allowing Direct Messages`() {
        val dmNodes = listOf(
            NodeSnapshot(
                viewId = "com.instagram.android:id/direct_thread_recycler_view",
                className = "androidx.recyclerview.widget.RecyclerView",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            )
        )
        assertNull(
            ShortFormDetector.detectFromSnapshots(
                packageName = ShortFormDetector.PKG_INSTAGRAM,
                nodes = dmNodes,
                prefs = ShieldPreferences(
                    blockInstagramReels = true,
                    keywordFilterEnabled = false,
                    blockAllShortsWhenFilterOff = true
                )
            )
        )

        val prankReelNodes = listOf(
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
                text = "Funny prank challenge gone wrong",
                isSelected = false,
                isVisibleToUser = true
            )
        )
        assertEquals(
            "Instagram Reels",
            ShortFormDetector.detectFromSnapshots(
                packageName = ShortFormDetector.PKG_INSTAGRAM,
                nodes = prankReelNodes,
                prefs = ShieldPreferences(
                    blockInstagramReels = true,
                    keywordFilterEnabled = true,
                    blockedTopics = setOf(BlockedTopic.PRANKS_MEMES)
                )
            )
        )
    }

    @Test
    fun `respects disabled toggle for Facebook Reels`() {
        val fbNodes = listOf(
            NodeSnapshot(
                viewId = "com.facebook.katana:id/fb_shorts_viewer_container",
                className = "android.widget.FrameLayout",
                contentDescription = null,
                text = null,
                isSelected = false,
                isVisibleToUser = true
            )
        )
        assertNull(
            ShortFormDetector.detectFromSnapshots(
                packageName = ShortFormDetector.PKG_FACEBOOK,
                nodes = fbNodes,
                prefs = ShieldPreferences(
                    blockFacebookReels = false,
                    keywordFilterEnabled = false,
                    blockAllShortsWhenFilterOff = true
                )
            )
        )
        assertEquals(
            "Facebook Reels",
            ShortFormDetector.detectFromSnapshots(
                packageName = ShortFormDetector.PKG_FACEBOOK,
                nodes = fbNodes,
                prefs = ShieldPreferences(
                    blockFacebookReels = true,
                    keywordFilterEnabled = false,
                    blockAllShortsWhenFilterOff = true
                )
            )
        )
    }
}
