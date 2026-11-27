package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class MessageDisplayFormatTest {
    @Test fun timestampUsesEpochMillisLocaleAndExplicitZone() {
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals("01-01 00:00:00", MessageDisplayFormat.timestamp(0L, Locale.US, utc))
        assertEquals("01-01 00:00", MessageDisplayFormat.timestamp(0L, Locale.FRANCE, utc, false))
        assertEquals("12-31 16:00:00", MessageDisplayFormat.timestamp(0L, Locale.US, TimeZone.getTimeZone("America/Los_Angeles")))
    }

    @Test fun missingTimestampNeverFallsBackToNow() {
        assertNull(MessageDisplayFormat.timestamp(null, Locale.US, TimeZone.getTimeZone("UTC")))
    }

    @Test fun countsRemainCompleteIntegers() {
        assertEquals("0", MessageDisplayFormat.count(0))
        assertEquals("-12", MessageDisplayFormat.count(-12))
        assertEquals("9223372036854775807", MessageDisplayFormat.count(Long.MAX_VALUE))
        assertEquals("1000000", MessageDisplayFormat.count(1_000_000))
    }

    @Test fun readMarkRequiresExplicitReadState() {
        assertTrue(MessageDisplayFormat.showReadDoubleCheck(true))
        assertFalse(MessageDisplayFormat.showReadDoubleCheck(false))
        assertFalse(MessageDisplayFormat.showReadDoubleCheck(null))
    }

    @Test fun measuredWidthProducesBoundedAdaptiveScale() {
        assertEquals(1f, MessageDisplayFormat.textScale(80f, 100f), 0f)
        assertEquals(0.8f, MessageDisplayFormat.textScale(100f, 80f), 0f)
        assertEquals(0.75f, MessageDisplayFormat.textScale(200f, 50f), 0f)
        assertEquals(0.75f, MessageDisplayFormat.textScale(0f, 80f), 0f)
        assertEquals(0.75f, MessageDisplayFormat.textScale(Float.NaN, 80f), 0f)
    }
}
