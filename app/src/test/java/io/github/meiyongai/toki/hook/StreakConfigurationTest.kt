package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigArchive
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

class StreakConfigurationTest {
    private fun config(enabled: Boolean) = ConfigSnapshot(mapOf("streak_enabled" to enabled))

    @Test fun streakHasOneValidatedDefaultOffSwitchAndArchiveRoundTrip() {
        assertEquals(listOf("streak_enabled"), ConfigSchema.featureSwitches.getValue("StreakInboxHook"))
        assertFalse(ConfigSchema.booleanDefault("streak_enabled"))
        assertFalse(ConfigSnapshot(emptyMap()).boolean("streak_enabled"))
        for (enabled in listOf(false, true)) {
            val values = mapOf("streak_enabled" to enabled)
            assertEquals(values, ConfigSchema.validate(values))
            assertEquals(values, ConfigArchive.decode(String(ConfigArchive.encode(values), Charsets.UTF_8)))
            assertEquals(values, config(enabled).configuration())
        }
        assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("streak_enabled" to "true")) }
    }

    @Test fun streakIsIndependentDirectHostWithoutSymbolsOrScanning() {
        val plan = HostFeaturePlan(config(true))
        assertEquals(setOf("StreakInboxHook"), plan.features)
        assertEquals(setOf("StreakInboxHook"), plan.directHostFeatures)
        assertTrue(plan.platformFeatures.isEmpty())
        assertTrue(plan.adaptedFeatures.isEmpty())
        assertTrue(plan.symbols.isEmpty())
        assertFalse(plan.requiresScan)
        assertTrue(HostFeaturePlan(config(false)).features.isEmpty())
    }

    @Test fun installedStreakCanHotDisableAndReenableWithoutChangingOtherFeatures() {
        val plan = HostFeaturePlan(config(true))
        assertFalse(plan.apply(config(false)).boolean("streak_enabled"))
        assertFalse(plan.requiresRestart("StreakInboxHook", config(false)))
        assertTrue(plan.apply(config(true)).boolean("streak_enabled"))
        assertFalse(plan.apply(config(true)).boolean("dm_translate_enabled"))
    }

    @Test fun defaultOffAndUnavailableStartupCannotLateInstallStreak() {
        for (plan in listOf(HostFeaturePlan(config(false)), HostFeaturePlan(null))) {
            assertTrue(plan.features.isEmpty())
            assertFalse(plan.apply(config(true)).boolean("streak_enabled"))
            assertTrue(plan.requiresRestart("StreakInboxHook", config(true)))
            assertFalse(plan.requiresScan)
        }
    }

    @Test fun rejectingStreakDoesNotDisableAnExistingPlatformFeature() {
        val requested = ConfigSnapshot(mapOf("streak_enabled" to true, "sim_spoof_enabled" to true))
        val plan = HostFeaturePlan(requested)
        plan.reject("StreakInboxHook")
        assertFalse(plan.apply(requested).boolean("streak_enabled"))
        assertTrue(plan.apply(requested).boolean("sim_spoof_enabled"))
    }

    @Test fun onlyExactGlobalMainVersionIsSupported() {
        val global = "com.zhiliaoapp.musically"
        assertTrue(StreakHostSupport.supports(global, global, "48.0.2"))
        for (version in listOf(null, "", "48.0.1", "48.0.3", "48.0.2-beta"))
            assertFalse(StreakHostSupport.supports(global, global, version))
        assertFalse(StreakHostSupport.supports(global, "$global:push", "48.0.2"))
        assertFalse(StreakHostSupport.supports("com.ss.android.ugc.trill", "com.ss.android.ugc.trill", "48.0.2"))
        assertFalse(StreakHostSupport.supports("foreign", "foreign", "48.0.2"))
    }
}
