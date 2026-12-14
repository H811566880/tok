package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.util.TikTokVersionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportedHostsTest {
    @Test fun streakRequiresOptInAndKnownHost() {
        val config = io.github.meiyongai.toki.provider.ConfigSnapshot(mapOf("streak_sticker" to true))
        val feature = "StreakStickerHook"
        assertFalse(feature in HostFeaturePlan(null, HostSymbols.HOST_4823_IDENTITY).features)
        assertFalse(feature in HostFeaturePlan(config, HostSymbols.HOST_4802_IDENTITY).features)
        for (id in listOf(HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4813_IDENTITY, HostSymbols.HOST_4804_IDENTITY)) {
            val plan = HostFeaturePlan(config, id)
            assertTrue(feature in plan.directHostFeatures)
            assertTrue(plan.apply(config).boolean("streak_sticker"))
            plan.reject(feature)
            assertFalse(plan.apply(config).boolean("streak_sticker"))
        }
    }

    @Test fun streakUsesThreeMostRecentListedHosts() {
        val expected = listOf(
            "v48.2.3" to HostSymbols.HOST_4823_IDENTITY,
            "v48.1.3" to HostSymbols.HOST_4813_IDENTITY,
            "v48.0.4" to HostSymbols.HOST_4804_IDENTITY
        )
        assertEquals(TikTokVersionHelper.SUPPORTED_VERSIONS.take(3), expected.map { it.first })
        for ((version, identity) in expected) {
            assertTrue(version, SupportedHosts.contains(identity))
            assertFalse(SupportedHosts.contains(identity.dropLast(1)))
            assertFalse(SupportedHosts.contains(version))
        }
    }

    @Test fun streakExcludesLegacyProbeAndUnknownHosts() {
        assertTrue("v48.0.2" in TikTokVersionHelper.SUPPORTED_VERSIONS)
        assertFalse(SupportedHosts.contains(HostSymbols.HOST_4802_IDENTITY))
        assertFalse(SupportedHosts.contains(HostSymbols.HOST_4821_IDENTITY))
        assertFalse(SupportedHosts.contains(null))
        assertFalse(SupportedHosts.contains(""))
        assertFalse(SupportedHosts.contains("0".repeat(64)))
    }
}
