package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class PhotoPageClockTest {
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
