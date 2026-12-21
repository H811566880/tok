package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact 48.3.2 additions must remain isolated and limited to cloud-evidenced auto-scroll contracts. */
class Host4832CatalogTest {
    private fun resource(path: String) = checkNotNull(javaClass.getResourceAsStream(path))
        .bufferedReader().use { it.readText() }

    @Test fun exactIdentityAddsOnlyVerifiedAutoScrollRules() {
        val exact = resource("/toki-host-rules-4832.tsv")
        assertEquals(HostSymbols.replaceExactRules(HostSymbols.rulesForIdentity(HostSymbols.HOST_4832_IDENTITY), exact),
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4832_IDENTITY))
        assertTrue(HostSymbols.isSupportedHost(HostSymbols.HOST_4832_IDENTITY))
        assertTrue(HostSymbols.is4832(HostSymbols.HOST_4832_IDENTITY))
        assertFalse(HostSymbols.is482x(HostSymbols.HOST_4832_IDENTITY))
        assertFalse(HostSymbols.isSupportedHost(HostSymbols.HOST_4832_IDENTITY.dropLast(1) + "d"))
        assertEquals(resource("/toki-host-rules.tsv"),
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4832_IDENTITY.dropLast(1) + "d"))
        assertTrue(exact.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .all { it.substringBefore('\t') in setOf("AUTO_SCROLL_CONTEXT", "AUTO_SCROLL_REGISTER", "AUTO_SCROLL_REGISTRATION") })
    }
}
