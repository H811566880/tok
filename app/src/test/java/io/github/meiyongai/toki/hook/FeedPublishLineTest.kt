package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedPublishLineTest {
    @Test fun epochSecondsRejectMissingAndOverflow() {
        assertEquals(1795592230000L, FeedPublishLine.fromEpochSeconds(1795592230L))
        for (v in listOf(null, 0L, -1L, Long.MAX_VALUE)) assertNull(FeedPublishLine.fromEpochSeconds(v))
    }

    @Test fun appendsOnlyVerifiedPostLocationAfterYearTimestamp() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        assertEquals("2026-11-25 07:37:10 发布地: 山东 青岛市",
            FeedPublishLine.format(1_795_592_230_000L, " 山东 青岛市 ", "yyyy-MM-dd HH:mm:ss", utc, java.util.Locale.US))
    }

    @Test fun customFormatKeepsYearAndCanUseShortDisplay() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        assertEquals("2026/11/25 07:37", FeedPublishLine.format(
            1_795_592_230_000L, null, "yyyy/MM/dd HH:mm", utc, java.util.Locale.US))
    }

    @Test fun missingPostLocationLeavesTimestampWithoutCreatorRegionFallback() {
        assertEquals("2026-11-25 07:37:10", FeedPublishLine.format(
            1_795_592_230_000L, null, "yyyy-MM-dd HH:mm:ss", java.util.TimeZone.getTimeZone("UTC"), java.util.Locale.US))
        assertEquals("2026-11-25 07:37:10", FeedPublishLine.format(
            1_795_592_230_000L, " ", "yyyy-MM-dd HH:mm:ss", java.util.TimeZone.getTimeZone("UTC"), java.util.Locale.US))
    }

    @Test fun missingOrInvalidTimestampNeverCreatesLocationOnlyOrNowText() {
        assertNull(FeedPublishLine.format(null, "山东 青岛市"))
        assertNull(FeedPublishLine.format(0L, "山东 青岛市"))
        assertNull(FeedPublishLine.format(-1L, "山东 青岛市"))
        assertNull(FeedPublishLine.format(1_795_592_230_000L, "山东", "'"))
        assertNull(FeedPublishLine.format(1_795_592_230_000L, "山东", "yyyy-QQQ"))
    }
}
