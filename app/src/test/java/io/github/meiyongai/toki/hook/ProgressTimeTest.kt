package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

class ProgressTimeTest {
    @Test fun clockUsesNativeScaleAndHandlesLongVideos() {
        assertEquals(32L, progressSeconds(65_000, 5000, 10000))
        assertEquals(0L, progressSeconds(65_000, -1, 100))
        assertEquals(65L, progressSeconds(65_000, 200, 100))
        assertNull(progressSeconds(65_000, 12, 0))
        assertNull(progressSeconds(0, 12, 100))
        assertEquals("00:05", clockTime(5))
        assertEquals("59:59", clockTime(3599))
        assertEquals("1:00:01", clockTime(3601))
    }

    @Test fun styleCanEnableProgressIndependently() {
        val snapshot = ConfigSnapshot(ConfigSchema.validate(mapOf(
            "progress_time_enabled" to true, "progress_time_color" to "#abcdef",
            "progress_time_size" to "32", "progress_time_alpha" to "0",
            "progress_time_left" to "200", "progress_time_bottom" to "0")))
        assertTrue(HostFeaturePlan.enabled("ProgressBarHook", snapshot))
        assertEquals(ProgressTimeStyle("#abcdef", 32, 0, 200, 0), ProgressTimeStyle.from(snapshot))
        assertFalse(ConfigSnapshot(emptyMap()).boolean("progress_time_enabled"))
    }

    @Test fun clockUsesMarkedSpaceAboveTrackAndAvoidsShare() {
        val share = listOf(TimeObstacle(1120, 2560, 1250, 2630))
        val edge = clockRight(1272, 2577, 25, share)
        assertEquals(1043, edge)
        assertTrue(clockFits(edge - 185, 2577, 185, 25, 2638, share))
        assertFalse(clockFits(980, 2577, 185, 25, 2638, share))
        assertFalse(clockFits(265, 2650, 185, 25, 2638, share))
        assertFalse(clockFits(-10, 2577, 1200, 25, 2638, share))
        val wideShare = listOf(TimeObstacle(990, 2560, 1250, 2630))
        assertEquals(990, clockRight(1272, 2577, 25, wideShare))
        assertFalse(clockFits(858, 2577, 185, 25, 2638, listOf(TimeObstacle(0, 2510, 1250, 2600))))
    }

    @Test fun selectedSizeSurvivesConfig() {
        for (size in 8..32) {
            val config = ConfigSchema.validate(mapOf("progress_time_size" to size.toString()))
            assertEquals(size, ProgressTimeStyle.from(ConfigSnapshot(config)).size)
        }
    }

    @Test fun dpiLimitsAndSystemDefault() {
        for (value in listOf("75", "90", "100", "125")) {
            val config = mapOf("tiktok_dpi_percent" to value)
            assertEquals(config, ConfigSchema.validate(config))
        }
        for (value in listOf("74", "126", "0", "90%")) {
            assertThrows(IllegalArgumentException::class.java) {
                ConfigSchema.validate(mapOf("tiktok_dpi_percent" to value))
            }
        }
    }

    @Test fun rejectsInvalidStyles() {
        for ((key, value) in mapOf("color" to "#abc", "size" to "7", "alpha" to "101", "left" to "-1", "bottom" to "201")) {
            assertTrue(runCatching { ConfigSchema.validate(mapOf("progress_time_$key" to value)) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test fun bothGridsAcceptFavoriteAndShareInEitherSlot() {
        for (nine in listOf(false, true)) {
            val key = if (nine) ConfigSchema.NINE_SLOTS else ConfigSchema.QUADRANT_SLOTS
            val slots = "FHHF" + "N".repeat(if (nine) 14 else 4)
            val snapshot = ConfigSnapshot(ConfigSchema.validate(mapOf(ConfigSchema.QUADRANT_NINE to nine, key to slots)))
            assertEquals(slots, snapshot.quadrantSettings().slots)
        }
    }
}
