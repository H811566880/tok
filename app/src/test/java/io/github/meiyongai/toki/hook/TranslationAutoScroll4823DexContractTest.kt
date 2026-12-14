package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Resolves every changed 48.2.3 translation/auto-scroll contract against the pinned production DEX. */
class TranslationAutoScroll4823DexContractTest {
    @Test fun pinnedDexResolvesChanged4823TranslationAndAutoScrollContracts() {
        if (System.getenv("TOKI_VERIFY_4823") != "1") return
        verify("48.2.3", HostSymbols.HOST_4823_IDENTITY, "LX/0mWS;")
    }

    @Test fun pinned4824TranslationAndAutoScroll() {
        if (System.getenv("TOKI_VERIFY_4824") == "1") verify("48.2.4", HostSymbols.HOST_4824_IDENTITY, "LX/0m63;")
    }

    private fun verify(version: String, identity: String, actionOwner: String) {
        val apk = Path.of("../validation/feed/tiktok-global-$version.apk")
        assertTrue("requires the exact pinned TikTok $version APK", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(identity, HostDexIndex.identity(paths))
        val symbols = setOf(HostSymbol.DM_TRANSLATE, HostSymbol.DM_AUTO_TRANSLATE,
            HostSymbol.DM_TRANSLATE_BIND, HostSymbol.DM_SELF_CHECK, HostSymbol.COMMENT_TRANSLATION,
            HostSymbol.TRANSLATION_REVERSE, HostSymbol.AUTO_SCROLL_CONTEXT,
            HostSymbol.AUTO_SCROLL_REGISTRATION, HostSymbol.AUTO_SCROLL_REGISTER, HostSymbol.RESERVED_AREA)
        val rules = HostSymbols.selectRules(HostSymbols.finalRulesForIdentity(identity), symbols)
        val found = HostDexIndex.scan(paths, rules)
        symbols.forEach {
            assertNull("${it.name}: ${found.getProperty("error.${it.name}")}", found.getProperty("error.${it.name}"))
            assertNotNull(it.name, found.getProperty(it.name))
        }
        assertEquals("LJJLIIIJJIZ()Z", found.getProperty("member.DM_TRANSLATE.toggle"))
        assertEquals("LJII()Z", found.getProperty("member.DM_AUTO_TRANSLATE.auto"))
        assertEquals("LJII(Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;)Z", found.getProperty("member.DM_SELF_CHECK.self"))
        assertEquals("LIZ()Z", found.getProperty("member.TRANSLATION_REVERSE.blocked"))
        assertEquals("LIZJ()Z", found.getProperty("member.COMMENT_TRANSLATION.button"))
        assertEquals("LIZ(Z)Z", found.getProperty("member.COMMENT_TRANSLATION.translation"))
        assertEquals("LIZIZ()Z", found.getProperty("member.COMMENT_TRANSLATION.preload"))
        assertEquals("lt(L_obfuscated_;Z)V", found.getProperty("member.DM_TRANSLATE_BIND.bind"))
        assertEquals("LJI(Ljava/lang/String;)Z", found.getProperty("member.AUTO_SCROLL_CONTEXT.page"))
        assertEquals("LJIIJ(Ljava/lang/String;)Z", found.getProperty("member.AUTO_SCROLL_CONTEXT.search"))
        assertEquals("LIZIZ(L_obfuscated_;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
            found.getProperty("member.AUTO_SCROLL_CONTEXT.resolve"))
        assertEquals("LIZ(Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;Lkotlin/jvm/functions/Function1;)V",
            found.getProperty("member.AUTO_SCROLL_REGISTER.register"))
        assertEquals("LIZ(Ljava/util/List;IL_obfuscated_;)F", found.getProperty("member.RESERVED_AREA.resolve"))

        val classes = mutableMapOf<String, ClassDef>()
        val owners = symbols.mapTo(hashSetOf()) { "L${found.getProperty(it.name).replace('.', '/')};" }
        val panel = "Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;"
        val playback = "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;"
        val listPanel = "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;"
        val videoCell = "Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewCell;"
        val pager = "Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;"
        owners.addAll(listOf(listPanel, videoCell, pager, panel, playback, "LX/02zz;", "LX/06xE;", "LX/039j;", "LX/0AhA;", actionOwner))
        HostDexIndex.visit(paths) { if (it.type in owners) classes[it.type] = it }
        fun owner(symbol: HostSymbol) = checkNotNull(classes["L${found.getProperty(symbol.name).replace('.', '/')};"])
        fun method(type: ClassDef, name: String, signature: String): Method = type.methods.single {
            it.name == name && "(${it.parameterTypes.joinToString("")})${it.returnType}" == signature
        }
        fun refs(method: Method): Set<String> = method.implementation!!.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }.toSet()
        val list = classes.getValue(listPanel)
        for (name in listOf("onResume", "onPause", "onDestroyView")) method(list, name, "()V")
        method(list, "LLIILZL", "()$pager")
        method(list, "LIZLLL", "()Lcom/ss/android/ugc/aweme/feed/model/Aweme;")
        method(list, "getEventType", "()Ljava/lang/String;")
        method(classes.getValue(videoCell), "onPlayCompleted", "(Ljava/lang/String;)V")
        method(classes.getValue(videoCell), "getFragment", "()Landroidx/fragment/app/Fragment;")
        method(classes.getValue(pager), "setCurrentItemWithDefaultVelocity", "(I)V")
        val root = classes.getValue(panel)
        method(root, "onResume", "()V")
        method(root, "onPageResume", "(I)V")
        method(root, "onDestroy", "()V")
        val component = classes.getValue(playback)
        method(component, "Tm2", "()LX/0AhA;")
        method(component, "oP", "(ZZ)V")
        method(component, "wS1", "(Ljava/lang/String;Z)V")
        assertTrue(classes.getValue("LX/0AhA;").fields.any { it.name == "AUTO_SCROLL_STATE_STOP" })
        assertTrue(classes.getValue("LX/039j;").interfaces.contains("LX/039i;"))
        assertTrue(method(classes.getValue("LX/02zz;"), "LIZ", "(Ljava/lang/Class;)LX/039j;").accessFlags and 8 != 0)
        val mountSignature = "(Landroidx/fragment/app/Fragment;LX/039i;)V"
        assertTrue(method(classes.getValue("LX/06xE;"), "LJIIJJI", mountSignature).accessFlags and 8 != 0)
        val action = classes.getValue(actionOwner).methods.single { it.name == "LJIJI" }
        val calls = refs(action)
        assertTrue(calls.contains("LX/06xE;->LJIIJJI$mountSignature"))
        assertTrue(calls.any { it.endsWith("/IAutoAScrollAbility;->oP(ZZ)V") })
        val toggle = owner(HostSymbol.DM_TRANSLATE)
        assertTrue(refs(method(toggle, "LJJLIIIJJIZ", "()Z")).any { it.contains("key_is_dm_translation_toggle_on") })
        val auto = owner(HostSymbol.DM_AUTO_TRANSLATE)
        assertTrue(refs(method(auto, "LJII", "()Z")).contains(auto.type + "->LJIIZILJ()Z"))
        val bind = owner(HostSymbol.DM_TRANSLATE_BIND)
        val bindCalls = refs(method(bind, "lt", "(LX/0MBm;Z)V"))
        assertTrue(bindCalls.contains(bind.type + "->pt(LX/0MBm;)V"))
        assertTrue(bindCalls.contains(bind.type + "->Ft(LX/0MBm;)V"))
        val comment = owner(HostSymbol.COMMENT_TRANSLATION)
        assertTrue(method(comment, "LIZJ", "()Z").accessFlags and 8 != 0)
        assertTrue(method(comment, "LIZ", "(Z)Z").accessFlags and 8 != 0)
        assertTrue(method(comment, "LIZIZ", "()Z").accessFlags and 8 != 0)
        val self = owner(HostSymbol.DM_SELF_CHECK)
        assertTrue(method(self, "LJII", "(Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;)Z").accessFlags and 8 != 0)
        val reverse = owner(HostSymbol.TRANSLATION_REVERSE)
        assertTrue(method(reverse, "LIZ", "()Z").accessFlags and 8 != 0)
        val context = owner(HostSymbol.AUTO_SCROLL_CONTEXT)
        for ((name, signature) in listOf("LJI" to "(Ljava/lang/String;)Z", "LJIIJ" to "(Ljava/lang/String;)Z")) {
            assertTrue(method(context, name, signature).accessFlags and 8 != 0)
        }
        val declaration = owner(HostSymbol.AUTO_SCROLL_REGISTRATION)
        assertNotNull(method(declaration, "<init>", "()V").implementation)
        assertTrue("registration declaration must implement Function1",
            declaration.interfaces.contains("Lkotlin/jvm/functions/Function1;"))
        val register = owner(HostSymbol.AUTO_SCROLL_REGISTER)
        assertTrue(method(register, "LIZ", "(Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;Lkotlin/jvm/functions/Function1;)V").accessFlags and 8 != 0)
        val area = owner(HostSymbol.RESERVED_AREA)
        val resolver = method(area, "LIZ", "(Ljava/util/List;ILX/09cg;)F")
        assertTrue(resolver.accessFlags and 8 != 0)
        val areaRefs = refs(resolver)
        assertTrue(areaRefs.contains("Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;"))
        assertTrue(areaRefs.contains("Ljava/util/Iterator;->hasNext()Z"))
        assertTrue(areaRefs.contains("Ljava/util/Iterator;->next()Ljava/lang/Object;"))
        assertTrue(areaRefs.contains("Ljava/lang/Float;->valueOf(F)Ljava/lang/Float;"))
        lateinit var areaContext: ClassDef
        HostDexIndex.visit(paths) { if (it.type == "LX/09cg;") areaContext = it }
        for (getter in listOf("getStatusBarHeight", "getTopTabHeight", "getBottomTabHeight", "getBottomBannerHeight")) {
            val member = areaContext.methods.single { it.name == getter && it.parameterTypes.isEmpty() }
            assertEquals("F", member.returnType)
        }
    }
}
