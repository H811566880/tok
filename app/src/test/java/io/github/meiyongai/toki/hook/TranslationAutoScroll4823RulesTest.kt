package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 48.2.3 selects only identity-pinned method contracts and never widens the 48.2.1 catalog. */
class TranslationAutoScroll4823RulesTest {
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name))
        .bufferedReader().use { it.readText() }

    @Test fun identitySelectsExact4823OverridesAndRetainsUnrelatedRules() {
        val exact = resource("/toki-host-rules-4823.tsv")
        val final = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4823_IDENTITY)
        val replaced = exact.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }.toSet()
        for (symbol in replaced) {
            assertEquals(exact.lineSequence().filter { it.substringBefore('\t') == symbol }.toList(),
                final.lineSequence().filter { it.substringBefore('\t') == symbol }.toList())
        }
        assertTrue(final.contains("field:LX/0G5F;->B2C_AUTO_TRANSLATION:LX/0G5F;"))
        assertTrue(final.contains("name:lt|call:Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;->pt(LX/0MBm;)V"))
        assertFalse(final.contains("owner:LX/04fT;"))
        assertEquals(resource("/toki-host-rules.tsv"), HostSymbols.finalRulesForIdentity("unknown"))
        val baseSymbols = HostSymbols.rulesForIdentity(HostSymbols.HOST_4821_IDENTITY).lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") && it.substringBefore('\t') !in replaced }.toList()
        val finalSymbols = final.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") && it.substringBefore('\t') !in replaced }.toList()
        assertEquals(baseSymbols, finalSymbols)
    }

    @Test fun exactContractUsesObserved48_2_3OwnersAndMembers() {
        val exact = resource("/toki-host-rules-4823.tsv")
        assertTrue(exact.contains("owner:Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;|name:LJJLIIIJJIZ"))
        assertTrue(exact.contains("owner:Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;|name:LJII"))
        assertTrue(exact.contains("owner:Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;|name:lt"))
        assertTrue(exact.contains("string:key_is_dm_translation_toggle_on"))
        assertTrue(exact.contains("owner:LX/078b;|name:LJI|string:homepage_hot|string:homepage_series|string:paid_series_detail_page"))
        assertTrue(exact.contains("owner:LX/078b;|name:LJIIJ|string:general_search|string:search_result"))
        assertTrue(exact.contains("field:LX/078b;->LIZ:Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;"))
        assertTrue(exact.contains("owner:LX/0Nos;|name:invoke|class:Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;"))
        assertTrue(exact.contains("owner:LX/07RY;|name:LIZ|call:Lkotlin/jvm/functions/Function1;->invoke(Ljava/lang/Object;)Ljava/lang/Object;"))
        assertTrue(exact.contains("owner:LX/07WD;|name:LIZJ"))
        assertTrue(exact.contains("owner:LX/07WD;|name:LIZ\t"))
        assertTrue(exact.contains("owner:LX/07WD;|name:LIZIZ"))
        assertTrue(exact.contains("owner:LX/13dR;|name:LJII"))
        assertTrue(exact.contains("owner:LX/0786;|name:LIZ"))
        assertTrue(exact.contains("(Ljava/util/List;ILX/09cg;)F\tstatic|owner:LX/0C95;|name:LIZ\tresolve"))
    }
}
