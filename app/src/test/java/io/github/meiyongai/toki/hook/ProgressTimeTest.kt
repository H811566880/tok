package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

class ProgressTimeTest {
    @Test fun clockTracksPlayerWithFrozenSeekBar() {
        val samples = listOf(0L, 2100L, 5100L, 5100L, 11000L, 500L)
        assertEquals(listOf(0L, 2L, 5L, 5L, 11L, 0L), samples.map { playbackSeconds(12000, it, 0, 100) })
        for (position in listOf(null, -1L, 15000L)) assertEquals(6L, playbackSeconds(12000, position, 50, 100))
    }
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

    @Test fun clockFollowsTrackAndManualOffsetsWithoutMovingToNextIcon() {
        fun place(dx: Int, dy: Int) = placeClock(38, 2645, dx, dy, 188, 26, 1272, 2800)
        assertEquals(TimePlacement(38, 2648), place(0, 3))
        assertEquals(TimePlacement(8, 2605), place(-30, -40))
        assertEquals(TimePlacement(78, 2665), place(40, 20))
        assertEquals(TimePlacement(0, 0), place(-100, -3000))
        assertEquals(TimePlacement(1084, 2774), place(1300, 300))
        assertNull(placeClock(0, 0, 0, 0, 2000, 20, 1272, 2800))
        for (offset in listOf(-200, -1, 0, 1, 200)) {
            val style = ProgressTimeStyle.from(ConfigSnapshot(ConfigSchema.validate(mapOf(
                "progress_time_left" to offset.toString(), "progress_time_bottom" to offset.toString()))))
            assertEquals(offset, style.left)
            assertEquals(offset, style.bottom)
        }
    }

    @Test fun trackOpacityIsIndependentFromClockOpacity() {
        assertEquals(100, ProgressTimeStyle.from(ConfigSnapshot(emptyMap())).barAlpha)
        for (percent in 0..100) {
            val snapshot = ConfigSnapshot(ConfigSchema.validate(mapOf(
                "progress_bar_alpha" to percent.toString(), "progress_time_alpha" to "73")))
            val style = ProgressTimeStyle.from(snapshot)
            assertEquals(73, style.alpha)
            assertEquals(percent, style.barAlpha)
            assertEquals(percent < 100, HostFeaturePlan.enabled("ProgressBarHook", snapshot))
        }
        for (value in listOf("-1", "101", "50%")) {
            assertThrows(IllegalArgumentException::class.java) {
                ConfigSchema.validate(mapOf("progress_bar_alpha" to value))
            }
        }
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
        for ((key, value) in mapOf("color" to "#abc", "size" to "7", "alpha" to "101", "left" to "-201", "bottom" to "201")) {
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
