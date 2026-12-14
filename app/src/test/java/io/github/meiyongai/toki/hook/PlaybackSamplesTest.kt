package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class PlaybackSamplesTest {
    @Test fun acceptsPlayerDurationAsIntOrLongMilliseconds() {
        assertEquals(12_345, validDurationMs(12_345))
        assertEquals(12_345, validDurationMs(12_345L))
        assertNull(validDurationMs(null))
        assertNull(validDurationMs(0L))
        assertNull(validDurationMs(-1L))
        assertNull(validDurationMs(Int.MAX_VALUE.toLong() + 1))
    }

    @Test fun movingSourceTakesOverWhenOtherSourcesFreeze() {
        val cursor = PlaybackCursor()
        fun seconds(event: Long?, player: Long?, bar: Int, drag: Boolean = false, id: String = "a") =
            cursor.read(id, 20000, event, player, bar, 20000, drag)!! / 1000
        val timeline = (0..40).map { tick ->
            val ms = tick * 250
            seconds(ms.coerceAtMost(3000).toLong(), ms.coerceIn(3000, 6000).toLong(), ms)
        }
        assertEquals((0..40).map { it / 4L }, timeline)
        repeat(12) { assertEquals(10L, seconds(3000, 6000, 10000)) }
        assertEquals(16L, seconds(3000, 6000, 16000, true))
        assertEquals(17L, seconds(17000, 6000, 16000))
        assertEquals(0L, seconds(null, 0, 0, id = "b"))
        assertEquals(1L, seconds(null, 0, 1000, id = "b"))
    }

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

    @Test fun reportsDurationOnlyForTheMatchingActivePlayerSample() {
        val samples = PlaybackSamples()
        assertNull(samples.duration("gallery"))
        samples.record("gallery", 2400L, 12000L)
        assertEquals(12000, samples.duration("gallery"))
        assertNull(samples.duration("another-post"))
        samples.record("gallery", 0L, 0L)
        assertNull(samples.duration("gallery"))
    }
}
