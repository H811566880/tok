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
        for (identity in listOf(null,"unknown",HostSymbols.HOST_4821_IDENTITY,HostSymbols.HOST_4813_IDENTITY,HostSymbols.HOST_4804_IDENTITY)) {
            val plan = HostFeaturePlan(request,identity)
            assertTrue(plan.features.isEmpty())
            assertFalse(plan.apply(request).quadrantSettings().enabled)
        }
        val plan = HostFeaturePlan(request,HostSymbols.HOST_4823_IDENTITY)
        assertEquals(setOf("ProgressBarHook","AutoCleanModeHook","QuadrantGestureHook"),plan.features)
        assertFalse(plan.apply(request).boolean("clean_mode_on_play"))
    }
}
