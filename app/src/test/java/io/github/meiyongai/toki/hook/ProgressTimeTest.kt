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

    @Test fun playbackTimeAvoidsNavigationIcons() {
        val icons = listOf(TimeObstacle(155, 2437, 235, 2500), TimeObstacle(540, 2437, 620, 2500))
        fun place(left: Int, width: Int, height: Int) = fitProgressTime(left, width, height, 2419, 2435, icons, 1163)
        assertEquals(TimePlacement(35, 2419), place(35, 136, 18))
        assertEquals(TimePlacement(260, 2435), place(260, 136, 18))
        assertEquals(TimePlacement(235, 2435), place(35, 160, 30))
        assertEquals(TimePlacement(235, 2435), place(160, 190, 50))
        assertEquals(TimePlacement(620, 2435), place(35, 400, 60))
        assertEquals(TimePlacement(350, 2435), place(360, 190, 50))
    }

    @Test fun largeClockHidesWhenNoGapFits() {
        val full = listOf(TimeObstacle(0, 2437, 1163, 2560))
        assertNull(fitProgressTime(35, 600, 80, 2419, 2422, full, 1163))
        assertNull(fitProgressTime(0, 1164, 80, 2419, 2422, emptyList(), 1163))
    }

    @Test fun selectedSizeSurvivesConfigAndBadgeMayBlockTheLastGap() {
        for (size in 8..32) {
            val config = ConfigSchema.validate(mapOf("progress_time_size" to size.toString()))
            assertEquals(size, ProgressTimeStyle.from(ConfigSnapshot(config)).size)
        }
        val icons = listOf(TimeObstacle(155, 2437, 235, 2500), TimeObstacle(540, 2437, 620, 2500),
            TimeObstacle(925, 2437, 1005, 2500))
        val badge = TimeObstacle(600, 2425, 645, 2470)
        fun place(width: Int, controls: List<TimeObstacle>) =
            fitProgressTime(620, width, 30, 2419, 2422, controls, 1163)
        assertEquals(TimePlacement(645, 2422), place(270, icons + badge))
        assertNull(place(306, icons + badge))
        assertEquals(TimePlacement(620, 2422), place(305, icons))
    }

    @Test fun timeStaysBelowTrackAndInsideViewport() {
        assertEquals(1, ProgressTimeStyle.from(ConfigSnapshot(emptyMap())).bottom)
        assertEquals(2404, progressTimeTop(2404, 0, 54, 2560))
        assertEquals(2407, progressTimeTop(2404, 3, 54, 2560))
        assertEquals(2506, progressTimeTop(2404, 600, 54, 2560))
        assertNull(progressTimeTop(2510, 3, 54, 2560))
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
