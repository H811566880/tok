package io.github.meiyongai.toki.hook

import com.ss.android.ugc.aweme.feed.model.Aweme
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedStatisticsReaderTest {
    @Test fun readsFourExactLongCountersWithoutCompactFormatting() {
        val aweme = Aweme().apply { stats = AwemeStatistics(9876543210L, 2233445566L, 7654321098L, 1122334455L) }
        val reader = FeedStatisticsReader(javaClass.classLoader!!)
        assertEquals(9876543210L, reader.read(aweme, FeedStatisticsReader.Counter.LIKES))
        assertEquals(2233445566L, reader.read(aweme, FeedStatisticsReader.Counter.COMMENTS))
        assertEquals(7654321098L, reader.read(aweme, FeedStatisticsReader.Counter.FAVORITES))
        assertEquals(1122334455L, reader.read(aweme, FeedStatisticsReader.Counter.SHARES))
    }

    @Test fun absentStatisticsReturnsNoFabricatedCount() {
        val reader = FeedStatisticsReader(javaClass.classLoader!!)
        assertNull(reader.read(NullableStatisticsAweme(), FeedStatisticsReader.Counter.LIKES))
    }

    private class NullableStatisticsAweme {
        @Suppress("unused") fun getStatistics(): AwemeStatistics? = null
    }
}
