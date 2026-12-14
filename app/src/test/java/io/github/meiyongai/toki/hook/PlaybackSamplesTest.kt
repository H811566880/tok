package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class PlaybackSamplesTest {
    @Test fun playbackPauseSeekLoopAndSwitch() {
        val samples = PlaybackSamples()
        for (ms in listOf(0L, 1100L, 2400L, 2400L, 9000L, 1000L, 0L)) {
            samples.record("one", ms, 12000L)
            assertEquals(ms, samples.position("one", 12000))
            assertNull(samples.position("two", 12000))
        }
        samples.record("two", 12000L, 3500L)
        assertNull(samples.position("one", 12000))
        assertEquals(3500L, samples.position("two", 12000))
        assertNull(samples.position("two", 25000))
        samples.record("two", -1L, 12000L)
        assertNull(samples.position("two", 12000))
    }
}
