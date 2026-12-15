package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Cloud-only verification against the complete pinned host; fixtures never stand in for production ABI. */
class TranslationAutoScroll4821DexContractTest {
    @Test fun pinnedDexResolvesEveryTranslationAndAutoScrollDependency() {
        if (System.getenv("TOKI_VERIFY_4821") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.1.apk")
        assertTrue("requires the pinned cloud APK", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4821_IDENTITY, HostDexIndex.identity(paths))
        val symbols = setOf(HostSymbol.COMMENT_TRANSLATION, HostSymbol.TRANSLATION_REVERSE,
            HostSymbol.CAPTION_CONSUMER, HostSymbol.MENU_CAPTION_ACL, HostSymbol.DM_TRANSLATE,
            HostSymbol.DM_AUTO_TRANSLATE, HostSymbol.DM_TRANSLATE_BIND, HostSymbol.DM_SELF_CHECK,
            HostSymbol.SETTINGS, HostSymbol.SEARCH_AUTO_SCROLL, HostSymbol.AUTO_SCROLL_MENU,
            HostSymbol.AUTO_SCROLL_PLAYBACK, HostSymbol.AUTO_SCROLL_CONTEXT,
            HostSymbol.AUTO_SCROLL_REGISTRATION, HostSymbol.AUTO_SCROLL_REGISTER)
        val rules = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4821_IDENTITY)
        val found = HostDexIndex.scan(paths, rules)
        val missing = HostSymbol.entries.filter { found.getProperty(it.name) == null }
        if (missing.isNotEmpty()) {
            println("PROBE missing=$missing")
            val shapes = rules.lines().map { it.split('\t') }.filter { row -> row.size == 5 && missing.any { it.name == row[0] } && row[1].length == 64 }.associate { it[1] to it[0] }
            HostDexIndex.visit(paths) { cls ->
                val shape = HostDexIndex.shape(cls)
                if (shape in shapes) println("PROBE ${shapes[shape]} ${cls.type} $shape ${HostDexIndex.literals(cls)}")
                if (cls.type.endsWith("/TextTranslateAssem;")) cls.methods.filter { it.name in listOf("It","Pt") }.forEach { m ->
                    println("PROBE ${m.name} " + m.implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }?.filter { it.endsWith(")Z") })
                }
            }
        }
        symbols.forEach {
            assertNull("${it.name}: ${found.getProperty("error.${it.name}")}", found.getProperty("error.${it.name}"))
            assertNotNull(it.name, found.getProperty(it.name))
        }
        assertEquals("LJII()Z", found.getProperty("member.DM_AUTO_TRANSLATE.auto"))
        assertEquals("nt(L_obfuscated_;Z)V", found.getProperty("member.DM_TRANSLATE_BIND.bind"))
        assertEquals("LJJLIIIJJIZ()Z", found.getProperty("member.DM_TRANSLATE.toggle"))
        val classes = mutableMapOf<String, ClassDef>()
        val owners = symbols.mapTo(hashSetOf()) { "L${found.getProperty(it.name).replace('.', '/')};" }
        HostDexIndex.visit(paths) { if (it.type in owners) classes[it.type] = it }
        fun owner(symbol: HostSymbol) = checkNotNull(classes["L${found.getProperty(symbol.name).replace('.', '/')};"])
        fun method(type: ClassDef, name: String, signature: String): Method = type.methods.single {
            it.name == name && "(${it.parameterTypes.joinToString("")})${it.returnType}" == signature
        }
        fun calls(method: Method): Set<String> = method.implementation!!.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }.toSet()
        val comment = owner(HostSymbol.COMMENT_TRANSLATION)
        for ((name, signature) in listOf("LIZ" to "(Z)Z", "LIZIZ" to "()Z", "LIZJ" to "()Z")) {
            val gate = method(comment, name, signature)
            assertTrue(gate.accessFlags and 8 != 0)
            assertNotNull(gate.implementation)
        }
        val auto = owner(HostSymbol.DM_AUTO_TRANSLATE)
        assertTrue(calls(method(auto, "LJII", "()Z")).contains(auto.type + "->LJIIZILJ()Z"))
        val bind = owner(HostSymbol.DM_TRANSLATE_BIND)
        val concrete = method(bind, "nt", "(LX/0GTq;Z)V")
        assertEquals(0, concrete.accessFlags and (8 or 1024))
        val bindCalls = calls(concrete)
        assertTrue(bindCalls.contains(bind.type + "->It(LX/0GTq;)V"))
        assertTrue(bindCalls.contains(bind.type + "->Pt(LX/0GTq;)V"))
        val self = owner(HostSymbol.DM_SELF_CHECK)
        val selfName = found.getProperty("member.DM_SELF_CHECK.self").substringBefore('(')
        val check = self.methods.single { it.name == selfName && it.parameterTypes.size == 1 && it.returnType == "Z" }
        assertTrue(check.accessFlags and 8 != 0)
        assertTrue(calls(check).any { it.endsWith("->isSelf(J)Z") })
        val reference = self.type + "->" + check.name + "(${check.parameterTypes.joinToString("")})Z"
        assertTrue(calls(method(bind, "It", "(LX/0GTq;)V")).contains(reference))
        assertTrue(calls(method(bind, "Pt", "(LX/0GTq;)V")).contains(reference))
        val declaration = owner(HostSymbol.AUTO_SCROLL_REGISTRATION)
        val constructor = method(declaration, "<init>", "()V")
        assertNotNull(constructor.implementation)
        assertTrue(declaration.interfaces.contains("Lkotlin/jvm/functions/Function1;"))
    }
}
