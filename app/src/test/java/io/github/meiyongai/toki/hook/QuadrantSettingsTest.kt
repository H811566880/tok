package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

class QuadrantSettingsTest {
    @Test fun physicalGridAndDefaultActions() {
        val grid = QuadrantSettings(true)
        assertEquals(listOf(0,2,4,6), listOf(0f,100f).flatMap { y -> listOf(0f,50f).map { x -> grid.slot(x,y,100,200) } })
        assertEquals('O', grid.slots[4])
        assertEquals('C', grid.slots[6])
        assertEquals(-1, grid.slot(100f,0f,100,100))
        assertEquals(-1, QuadrantSettings().slot(0f,0f,100,100))
        val nine = QuadrantSettings(true, ConfigSchema.nineDefaults)
        for (index in 0..8) assertEquals(index*2, nine.slot((index%3)*100f,(index/3)*100f,300,300))
    }

    @Test fun onlyVerifiedHostInstallsGestureDependencies() {
        val request = ConfigSnapshot(mapOf(ConfigSchema.QUADRANT_ENABLED to true))
        for (identity in listOf(null, "unknown")) {
            val plan = HostFeaturePlan(request,identity)
            assertTrue(plan.features.isEmpty())
            assertFalse(plan.apply(request).quadrantSettings().enabled)
            assertNull(QuadrantGestureHook.panelMethod(identity))
            assertTrue(InteractionCountContract.specsForHost(identity).isEmpty())
        }
        for (identity in listOf(HostSymbols.HOST_4802_IDENTITY, HostSymbols.HOST_4804_IDENTITY,
            HostSymbols.HOST_4813_IDENTITY, HostSymbols.HOST_4821_IDENTITY,
            HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY, HostSymbols.HOST_4833_IDENTITY)) {
            val plan = HostFeaturePlan(request, identity)
            assertEquals(setOf("ProgressBarHook", "AutoCleanModeHook", "QuadrantGestureHook", "StatusBarHook"), plan.features)
            assertTrue(plan.apply(request).quadrantSettings().enabled)
            assertFalse(plan.apply(request).boolean("clean_mode_on_play"))
        }
    }

    @Test fun customDoubleTapSurvivesNativeHoldAndHostPlan() {
        for (nine in listOf(false, true)) {
            val key = if (nine) ConfigSchema.NINE_SLOTS else ConfigSchema.QUADRANT_SLOTS
            val slots = "NM".repeat(if (nine) 9 else 4)
            val config = ConfigSnapshot(mapOf(ConfigSchema.QUADRANT_ENABLED to true,
                ConfigSchema.QUADRANT_NINE to nine, key to slots))
            val grid = HostFeaturePlan(config, HostSymbols.HOST_4823_IDENTITY).apply(config).quadrantSettings()
            assertEquals(slots, grid.slots)
            assertEquals('M', grid.slots[grid.slot(80f, 80f, 100, 100) + 1])
        }
    }

    class Source(val urlList: List<String>, val dash: Boolean = false) {
        fun hasDashBitrate() = dash
    }
    class Video(val downloadNoWatermarkAddr: Source?, val playAddr: Source?) {
        fun getDownloadAddr() = Source(listOf("https://example.org/stamped"))
    }
    @Test fun cleanVideoSourcesExcludeOrdinaryDownloadAndDash() {
        val clean = Source(listOf("https://example.org/clean", "http://example.org/rejected"))
        val play = Source(listOf("https://example.org/play"))
        assertEquals(listOf(clean.urlList.first()), GestureMedia.videoSources(Video(clean, play)))
        assertTrue(GestureMedia.videoSources(Video(null, play)).isEmpty())
        assertTrue(GestureMedia.videoSources(Video(Source(play.urlList, true), play)).isEmpty())
    }
}
