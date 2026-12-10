package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

/** Exact 48.2.1 contracts must remove broad alternatives before both native and JVM scans. */
class TranslationAutoScroll4821RulesTest {
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name))
        .bufferedReader().use { it.readText() }

    @Test fun exactContextReplacesEveryOldAlternativeAndRetainsUnrelatedRules() {
        val base = resource("/toki-host-rules-extended.tsv")
        val exact = resource("/toki-host-rules-4821.tsv")
        val final = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4821_IDENTITY)
        val replaced = exact.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }.toSet()
        for (symbol in replaced) {
            assertEquals(exact.lineSequence().filter { it.substringBefore('\t') == symbol }.toList(),
                final.lineSequence().filter { it.substringBefore('\t') == symbol }.toList())
        }
        assertEquals(base.lineSequence().filter { it.substringBefore('\t') == "SETTINGS" }.toList(),
            final.lineSequence().filter { it.substringBefore('\t') == "SETTINGS" }.toList())
        assertFalse(final.contains("owner:LX/06RL;"))
    }

    @Test fun replacementIsCompletePerSymbolAndDoesNotIntroduceDuplicateRoles() {
        val broad = "AUTO_SCROLL_REGISTRATION\tmethod-v1\t()V\tstring:shared\tdeclaration\n"
        val unrelated = "SEARCH_AUTO_SCROLL\tmethod-v1\t()Z\tstring:search_auto_scroll\tgate\n"
        val precise = "AUTO_SCROLL_REGISTRATION\tmethod-v1\t()V\towner:LX/Exact;|string:shared\tdeclaration\n"
        val result = HostSymbols.replaceExactRules(broad + unrelated, precise)
        assertFalse(result.contains(broad.trimEnd()))
        assertTrue(result.contains(precise))
        assertTrue(result.contains(unrelated))
        assertEquals(1, result.lineSequence().count { it.startsWith("AUTO_SCROLL_REGISTRATION\t") })
    }

    @Test fun olderAndUnknownCodeIdentitiesKeepTheirOriginalCatalogs() {
        val legacy = resource("/toki-host-rules.tsv")
        val extended = resource("/toki-host-rules-extended.tsv")
        assertEquals(legacy, HostSymbols.finalRulesForIdentity("unknown"))
        assertEquals(legacy, HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4802_IDENTITY))
        assertEquals(extended + resource("/toki-host-rules-4804-translation.tsv"),
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4804_IDENTITY))
        assertEquals(extended + resource("/toki-host-rules-4813.tsv"),
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY))
    }
}
