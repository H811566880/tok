package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

class DmConfigurationTest {
    private fun config(vararg values: Pair<String, Any>) = ConfigSnapshot(mapOf(*values), 1)

    @Test fun dmKeysDefaultOffAndValidateIndependently() {
        for (key in listOf("dm_translate_enabled", "dm_translate_received_only")) {
            assertFalse(ConfigSchema.booleanDefault(key))
            assertEquals(mapOf(key to true), ConfigSchema.validate(mapOf(key to true)))
            assertThrows(IllegalArgumentException::class.java) {
                ConfigSchema.validate(mapOf(key to "true"))
            }
        }
        assertEquals(listOf("dm_translate_enabled", "dm_translate_received_only"),
            ConfigSchema.featureSwitches.getValue("DmTranslateHook"))
    }

    @Test fun dmHasItsOwnFourSymbolsAndDoesNotEnableCommentOrVideo() {
        for (key in ConfigSchema.featureSwitches.getValue("DmTranslateHook")) {
            val plan = HostFeaturePlan(config(key to true))
            assertEquals(setOf("DmTranslateHook"), plan.features)
            assertEquals(setOf(HostSymbol.DM_TRANSLATE, HostSymbol.DM_AUTO_TRANSLATE,
                HostSymbol.DM_TRANSLATE_BIND, HostSymbol.DM_SELF_CHECK), plan.symbols)
            assertFalse(plan.apply(config(key to true)).boolean("comment_translate_enabled"))
            assertFalse(plan.apply(config(key to true)).boolean("video_translate_enabled"))
        }
    }

    @Test fun lateDmCannotActivateThroughAnAlreadyInstalledTranslationHook() {
        val requested = config("comment_translate_enabled" to true, "video_translate_enabled" to true,
            "dm_translate_enabled" to true, "dm_translate_received_only" to true)
        val plan = HostFeaturePlan(config("comment_translate_enabled" to true, "video_translate_enabled" to true))
        val effective = plan.apply(requested)
        assertFalse(effective.boolean("dm_translate_enabled"))
        assertFalse(effective.boolean("dm_translate_received_only"))
        assertTrue(effective.boolean("comment_translate_enabled"))
        assertTrue(effective.boolean("video_translate_enabled"))
        assertTrue(plan.requiresRestart("DmTranslateHook", requested))
    }

    @Test fun rejectedDmDisablesOnlyDmAndInstalledDmCanRefreshBothKeys() {
        val requested = config("comment_translate_enabled" to true, "video_translate_enabled" to true,
            "dm_translate_enabled" to true, "dm_translate_received_only" to true)
        val plan = HostFeaturePlan(requested)
        assertTrue(plan.apply(requested).boolean("dm_translate_received_only"))
        val disabled = config("dm_translate_enabled" to false, "dm_translate_received_only" to false)
        assertFalse(plan.apply(disabled).boolean("dm_translate_enabled"))
        assertFalse(plan.requiresRestart("DmTranslateHook", disabled))
        plan.reject("DmTranslateHook")
        val effective = plan.apply(requested)
        assertFalse(effective.boolean("dm_translate_enabled"))
        assertFalse(effective.boolean("dm_translate_received_only"))
        assertTrue(effective.boolean("comment_translate_enabled"))
        assertTrue(effective.boolean("video_translate_enabled"))
    }
}
