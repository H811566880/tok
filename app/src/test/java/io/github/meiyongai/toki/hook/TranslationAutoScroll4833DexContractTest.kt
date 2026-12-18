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
        val symbols = setOf(HostSymbol.DM_TRANSLATE_BIND)
        val found = HostDexIndex.scan(paths, HostSymbols.selectRules(
            HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4833_IDENTITY), symbols))
        assertNull(found.getProperty("error.DM_TRANSLATE_BIND"))
        assertEquals("com.ss.android.ugc.aweme.im.sdk.chat.ui.text.content.TextTranslateAssem",
            found.getProperty("DM_TRANSLATE_BIND"))
        assertEquals("bu(L_obfuscated_;Z)V", found.getProperty("member.DM_TRANSLATE_BIND.bind"))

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
    }
}
