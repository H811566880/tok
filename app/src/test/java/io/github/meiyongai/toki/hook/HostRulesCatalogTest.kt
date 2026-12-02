package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

/** Ruleset routing is identity-bound; legacy resources are never projected into 48.0.4. */
class HostRulesCatalogTest {
    private fun resource(path: String): String =
        checkNotNull(javaClass.getResourceAsStream(path)).bufferedReader().use { it.readText() }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    @Test fun legacyCatalogBytesRemainTheStableBaseline() {
        val legacy = resource("/toki-host-rules.tsv")
        assertEquals("6216fd1d6ef39d8d9c83066d8b31d945bc9b41939c843350b65239380dcd6971", sha256(legacy))
        val extended = resource("/toki-host-rules-extended.tsv")
        assertTrue(extended.startsWith(legacy))
        assertEquals(3, extended.removePrefix(legacy).lineSequence().count { it.isNotBlank() })
    }

    @Test fun onlyExact4804IdentitySelectsExtendedCatalog() {
        val legacy = resource("/toki-host-rules.tsv")
        val extended = resource("/toki-host-rules-extended.tsv")
        assertEquals(legacy, HostSymbols.rulesForIdentity("old-or-unknown"))
        assertEquals(extended, HostSymbols.rulesForIdentity(HostSymbols.HOST_4804_IDENTITY))
        assertNotEquals(extended, HostSymbols.rulesForIdentity("2873a724c4cb1556e29c4ea6d5377621b8e0be03b18a1f0dcd62d66e954e4ac1"))
    }

    @Test fun exact4804HasNoUnverifiedBundledProfile() {
        val extended = resource("/toki-host-rules-extended.tsv")
        assertNull(HostBundledProfiles.load(HostSymbols.HOST_4804_IDENTITY, extended))
    }

    @Test fun extendedCatalogUsesOnlyDexProvenAutoScrollMembers() {
        val suffix = resource("/toki-host-rules-extended.tsv").removePrefix(resource("/toki-host-rules.tsv"))
        assertTrue(suffix.contains("owner:LX/06RL;|name:LJI"))
        assertTrue(suffix.contains("owner:LX/06RL;|name:LJIIJ"))
        assertTrue(suffix.contains("owner:LX/06RL;|name:LIZIZ|string:For You"))
        assertTrue(suffix.contains("field:LX/06RL;->LIZ:Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;"))
        assertFalse(suffix.contains("LX/06Sa"))
        assertFalse(suffix.contains("LX/06Qv"))
    }
}
