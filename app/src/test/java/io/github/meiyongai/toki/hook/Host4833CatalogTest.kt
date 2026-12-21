package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact 48.3.3 additions must stay isolated and pinned to verified comment translation gates. */
class Host4833CatalogTest {
    private fun resource(path: String) = checkNotNull(javaClass.getResourceAsStream(path))
        .bufferedReader().use { it.readText() }

    @Test fun exactIdentityAddsOnlyVerifiedCommentTranslationRules() {
        val exact = resource("/toki-host-rules-4833.tsv")
        assertEquals(HostSymbols.replaceExactRules(HostSymbols.rulesForIdentity(HostSymbols.HOST_4833_IDENTITY), exact),
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4833_IDENTITY))
        assertTrue(HostSymbols.isSupportedHost(HostSymbols.HOST_4833_IDENTITY))
        assertTrue(HostSymbols.is4833(HostSymbols.HOST_4833_IDENTITY))
        assertFalse(HostSymbols.is482x(HostSymbols.HOST_4833_IDENTITY))
        assertFalse(HostSymbols.is4832(HostSymbols.HOST_4833_IDENTITY))
        assertFalse(HostSymbols.isSupportedHost(HostSymbols.HOST_4833_IDENTITY.dropLast(1) + "d"))
        assertEquals(resource("/toki-host-rules.tsv"),
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4833_IDENTITY.dropLast(1) + "d"))
    }

    @Test fun pinnedRulesCoverEveryCommentTranslationGateOnTheVerifiedOwner() {
        val exact = resource("/toki-host-rules-4833.tsv")
        val lines = exact.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        assertTrue(lines.all { it.substringBefore('\t') in setOf("COMMENT_TRANSLATION", "TRANSLATION_REVERSE") })
        val gates = lines.filter { it.startsWith("COMMENT_TRANSLATION\t") }.map { it.split('\t') }
        assertEquals(setOf("button", "translation", "preload"), gates.map { it[4] }.toSet())
        assertTrue(gates.all { it[2].contains("owner:LX/07DN;") && it[2].contains("static") })
        assertTrue(gates.single { it[4] == "button" }[3] == "()Z")
        assertTrue(gates.single { it[4] == "translation" }[3] == "(Z)Z")
        assertTrue(gates.single { it[4] == "preload" }[3] == "()Z")
        val reverse = lines.single { it.startsWith("TRANSLATION_REVERSE\t") }.split('\t')
        assertEquals("blocked", reverse[4])
        assertTrue(reverse[2].contains("owner:LX/06yy;") && reverse[2].contains("static"))
    }
}
