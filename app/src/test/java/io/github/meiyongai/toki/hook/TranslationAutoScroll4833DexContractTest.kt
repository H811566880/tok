package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Verifies only the observed 48.3.3 DM translation lifecycle candidate against pinned DEX. */
class TranslationAutoScroll4833DexContractTest {
    @Test fun pinnedDexResolvesDmTranslationLifecycleCandidate() {
        if (System.getenv("TOKI_VERIFY_4833") != "1") return
        val directory = Path.of("../validation/feed/4833")
        assertTrue("requires extracted exact 48.3.3 APK splits", Files.isDirectory(directory))
        val paths = Files.list(directory).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".apk") }.sorted()
                .map { it.toAbsolutePath().toString() }.toList()
        }
        assertTrue(paths.isNotEmpty())
        assertEquals(HostSymbols.HOST_4833_IDENTITY, HostDexIndex.identity(paths))
        val symbols = setOf(
            HostSymbol.DM_TRANSLATE_BIND, HostSymbol.DM_SELF_CHECK,
            HostSymbol.SETTINGS, HostSymbol.SEARCH_AUTO_SCROLL, HostSymbol.AUTO_SCROLL_MENU,
            HostSymbol.AUTO_SCROLL_PLAYBACK, HostSymbol.AUTO_SCROLL_CONTEXT,
            HostSymbol.AUTO_SCROLL_REGISTRATION, HostSymbol.AUTO_SCROLL_REGISTER
        )
        val found = HostDexIndex.scan(paths, HostSymbols.selectRules(
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4833_IDENTITY), symbols))
        assertNull(found.getProperty("error.DM_TRANSLATE_BIND"))
        assertEquals("com.ss.android.ugc.aweme.im.sdk.chat.ui.text.content.TextTranslateAssem",
            found.getProperty("DM_TRANSLATE_BIND"))
        assertEquals("bu(L_obfuscated_;Z)V", found.getProperty("member.DM_TRANSLATE_BIND.bind"))
        assertEquals("X.0Ypx", found.getProperty("DM_SELF_CHECK"))
        assertEquals("LJII(Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;)Z",
            found.getProperty("member.DM_SELF_CHECK.self"))
        assertEquals("bv4.m", found.getProperty("SETTINGS"))
        assertEquals("LJIIJJI(IILjava/lang/String;Z)I", found.getProperty("member.SETTINGS.readInt"))
        assertEquals("X.03Xm", found.getProperty("SEARCH_AUTO_SCROLL"))
        assertEquals("LJJIJLIJ()Z", found.getProperty("member.SEARCH_AUTO_SCROLL.gate"))
        assertEquals("X.1Mvm", found.getProperty("AUTO_SCROLL_MENU"))
        assertEquals("LJIIIIZZ(L_obfuscated_)L_obfuscated_;", found.getProperty("member.AUTO_SCROLL_MENU.build"))
        assertEquals("com.ss.android.ugc.feed.platform.panel.autoscroll.AutoScrollComponent",
            found.getProperty("AUTO_SCROLL_PLAYBACK"))
        assertEquals("Au(Z)Z", found.getProperty("member.AUTO_SCROLL_PLAYBACK.canAdvance"))
        assertEquals("X.07CX", found.getProperty("AUTO_SCROLL_CONTEXT"))
        assertEquals("LJI(Ljava/lang/String;)Z", found.getProperty("member.AUTO_SCROLL_CONTEXT.page"))
        assertEquals("LJIIJ(Ljava/lang/String;)Z", found.getProperty("member.AUTO_SCROLL_CONTEXT.search"))
        assertEquals("LIZIZ(L_obfuscated_)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
            found.getProperty("member.AUTO_SCROLL_CONTEXT.resolve"))
        assertEquals("X.07Nh", found.getProperty("AUTO_SCROLL_REGISTRATION"))
        assertEquals("invoke(Ljava/lang/Object;)Ljava/lang/Object;",
            found.getProperty("member.AUTO_SCROLL_REGISTRATION.declaration"))
        assertEquals("X.07ES", found.getProperty("AUTO_SCROLL_REGISTER"))
        assertEquals("LIZ(Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;Lkotlin/jvm/functions/Function1;)V",
            found.getProperty("member.AUTO_SCROLL_REGISTER.register"))

        lateinit var owner: ClassDef
        HostDexIndex.visit(paths) { if (it.type == "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;") owner = it }
        val bind: Method = owner.methods.single {
            it.name == "bu" && it.parameterTypes.joinToString("") == "LX/12vH;Z" && it.returnType == "V"
        }
        assertEquals(0, bind.accessFlags and 8)
        val calls = bind.implementation!!.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }.toSet()
        assertTrue(calls.contains(owner.type + "->xu()Lcom/ss/android/ugc/aweme/im/sdk/chat/feature/IMMessageListTranslationViewModel;"))
        assertTrue(calls.contains("LX/06BA;->LJIIJ(LX/03MA;Lcom/bytedance/assem/arch/viewModel/AssemViewModel;LX/02nT;LX/0695;Lkotlin/jvm/functions/Function2;I)LX/0692;"))

        lateinit var selfOwner: ClassDef
        HostDexIndex.visit(paths) { if (it.type == "LX/0Ypx;") selfOwner = it }
        val self = selfOwner.methods.single {
            it.name == "LJII" && it.parameterTypes.joinToString("") == "Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;" && it.returnType == "Z"
        }
        assertTrue(self.accessFlags and 8 != 0)
        val selfCalls = self.implementation!!.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }.toSet()
        assertTrue(selfCalls.contains("LX/071B;->LIZ()LX/06yA;"))
        assertTrue(selfCalls.contains("LX/06yA;->getCurUserId()Ljava/lang/String;"))
        assertTrue(selfCalls.contains("Lcom/ss/android/ugc/aweme/im/common/model/BaseContact;->getUid()Ljava/lang/String;"))
        assertTrue(selfCalls.contains("Lkotlin/jvm/internal/Intrinsics;->LJI(Ljava/lang/Object;Ljava/lang/Object;)Z"))
    }
}
