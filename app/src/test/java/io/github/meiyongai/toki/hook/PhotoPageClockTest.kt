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
    @Test fun clockStaysAboveTabsEvenWithPositiveOffset() {
        val bottom = photoContentBottom(2560, 2418, 2560, 0, 2.75f)
        assertEquals(2418, bottom)
        val fit = checkNotNull(placeClock(24, 2490, 0, 80, 164, 36, 1163, bottom))
        assertTrue(fit.top + 36 <= 2418)
        assertEquals(2300, photoContentBottom(2300, 2418, 2560, 0, 2.75f))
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
