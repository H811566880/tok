package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class PhotoPageClockTest {
    class Post(val isTikTokStory: Boolean = false, val userStory: Any? = null, val story: Any? = null,
        val isStoryToNormal: Boolean = false) {
        fun getIsTikTokStory() = isTikTokStory
        fun getIsStoryToNormal() = isStoryToNormal
    }
    @Test fun skipsStoriesAndPreviewsButAllowsNormalPostsAfterSwipe() {
        val filter = StoryClockFilter(Post::class.java)
        assertFalse(filter.matches(Post()))
        assertTrue(filter.matches(Post(isTikTokStory = true)))
        assertTrue(filter.matches(Post(userStory = Any())))
        assertTrue(filter.matches(Post(story = Any())))
        assertFalse(filter.matches(Post(story = Any(), isStoryToNormal = true)))
        assertFalse(filter.matches(Post()))
    }
    @Test fun photoFollowsVideoEvenWhenTextExtendsBelowDivider() {
        val video = TrackAnchor(1272, 2800, 38, 2649)
        val photo = photoTrack(video, 1272, 2800, 2645, 0, 3.2f)
        for (dy in listOf(-15, 0, 25)) {
            assertEquals(TimePlacement(44, 2649 + dy),
                placeClock(photo.left, photo.bottom, 6, dy, 178, 23, photo.width, photo.height))
        }
    }
    @Test fun firstPhotoAndResizedWindowUseDivider() {
        val stale = TrackAnchor(2800, 1272, 66, 1100)
        for (video in listOf(null, stale)) {
            assertEquals(TrackAnchor(1272, 2800, 38, 2649), photoTrack(video, 1272, 2800, 2645, 0, 3.2f))
        }
    }
    @Test fun handlesDetailPagesWithoutTabsAndAlreadyInsetPages() {
        assertEquals(2417, photoContentBottom(2560, null, 2560, 0, 2.75f))
        assertEquals(2217, photoContentBottom(2440, null, 2560 - 120, 80, 2.75f))
        assertEquals(2100, photoContentBottom(2100, null, 2440, 80, 2.75f))
        assertEquals(0, photoContentBottom(100, null, 100, 0, 3f))
    }
    @Test fun partialClockDoesNotInventMusicLength() {
        assertEquals("00:07 / --:--", photoClockLabel(7500L, null))
        assertEquals("--:-- / 00:30", photoClockLabel(null, 30000))
        assertNull(photoClockLabel(null, null))
    }
    @Test fun formatsPlaybackAndLoopRestart() {
        assertEquals("01:01 / 01:30", photoClockLabel(61500L, 90000))
        assertEquals("00:00 / 01:30", photoClockLabel(0L, 90000))
    }
}
