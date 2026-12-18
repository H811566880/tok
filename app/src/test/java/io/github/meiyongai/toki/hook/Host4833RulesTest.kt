package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact, evidence-backed contracts for the pinned TikTok 48.3.3 identity. */
class Host4833RulesTest {
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name))
        .bufferedReader().use { it.readText() }

    @Test
    fun identitySelects4833CatalogWithoutProjectingItToUnknownHosts() {
        val exact = resource("/toki-host-rules-4833.tsv")
        val final = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4833_IDENTITY)
        val replaced = exact.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }.toSet()
        for (symbol in replaced) {
            assertEquals(
                exact.lineSequence().filter { it.substringBefore('\t') == symbol }.toList(),
                final.lineSequence().filter { it.substringBefore('\t') == symbol }.toList(),
            )
        }
        assertEquals(resource("/toki-host-rules.tsv"), HostSymbols.finalRulesForIdentity("unknown"))
    }

    @Test
    fun exact4833ContractsMatchObservedOwnersMembersAndDescriptors() {
        val exact = resource("/toki-host-rules-4833.tsv")
        assertTrue(exact.contains("DM_TRANSLATE\tmethod-v1\t()Z\towner:Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;|name:LJJLIIIJJI|"))
        assertTrue(exact.contains("string:key_is_dm_translation_toggle_on"))
        assertTrue(exact.contains("DM_AUTO_TRANSLATE\tmethod-v1\t()Z\towner:Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;|name:LJIIZILJ|"))
        assertTrue(exact.contains("call:LX/06yy;->LIZ()Z"))
        assertTrue(exact.contains("field:LX/0GPI;->LIZ:LX/02mt;"))
        assertTrue(exact.contains("DM_SELF_CHECK\tmethod-v1\t(Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;)Z\tstatic|owner:LX/0Ypx;|name:LJII|"))
        assertTrue(exact.contains("call:LX/06yA;->getCurUserId()Ljava/lang/String;"))
        assertTrue(exact.contains("call:Lcom/ss/android/ugc/aweme/im/common/model/BaseContact;->getUid()Ljava/lang/String;"))
        assertTrue(exact.contains("DM_TRANSLATE_BIND\tmethod-v1\t(LX/12vH;Z)V\towner:Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;|name:bu|"))
        assertTrue(exact.contains("call:Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;->xu()Lcom/ss/android/ugc/aweme/im/sdk/chat/feature/IMMessageListTranslationViewModel;"))
        assertTrue(exact.contains("call:LX/06BA;->LJIIJ(LX/03MA;Lcom/bytedance/assem/arch/viewModel/AssemViewModel;LX/02nT;LX/0695;Lkotlin/jvm/functions/Function2;I)LX/0692;"))
        assertTrue(exact.contains("AUTO_SCROLL_CONTEXT\tmethod-v1\t(Ljava/lang/String;)Z\tstatic|owner:LX/07CX;|name:LJI|"))
        assertTrue(exact.contains("static|owner:LX/07CX;|name:LJIIJ|string:general_search|string:search_result"))
        assertTrue(exact.contains("AUTO_SCROLL_CONTEXT\tmethod-v1\t(LX/02H7;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;\tstatic|owner:LX/07CX;|name:LIZIZ|"))
        assertTrue(exact.contains("AUTO_SCROLL_PLAYBACK\tmethod-v1\t(Z)Z\towner:Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;|name:Au|"))
        assertTrue(exact.contains("call:Lcom/ss/android/ugc/aweme/feed/model/AwemeExtKt;->isAdTraffic(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z"))
        assertTrue(exact.contains("call:Lcom/ss/android/ugc/aweme/feed/model/AwemeRawAd;->getShowMaskTimes()I"))
        // Registration participation is proven in DEX, but its policy is not a runtime hook contract.
        assertFalse(exact.lineSequence().any { it.startsWith("AUTO_SCROLL_REGISTRATION\t") })
    }
}
