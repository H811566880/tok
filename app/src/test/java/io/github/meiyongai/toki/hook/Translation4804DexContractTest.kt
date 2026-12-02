package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.MethodReference
import org.jf.dexlib2.iface.reference.StringReference
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Verifies the exact production catalog and semantic edges, not just source text. */
class Translation4804DexContractTest {
    private val symbols = linkedSetOf(HostSymbol.COMMENT_TRANSLATION, HostSymbol.TRANSLATION_REVERSE,
        HostSymbol.DM_TRANSLATE, HostSymbol.DM_AUTO_TRANSLATE, HostSymbol.DM_TRANSLATE_BIND, HostSymbol.DM_SELF_CHECK)
    private fun resource(name: String): String = checkNotNull(javaClass.getResourceAsStream(name)).bufferedReader().use { it.readText() }
    private fun translationRules(identity: String): String = HostSymbols.selectRules(HostSymbols.finalRulesForIdentity(identity), symbols)
    private fun sha(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    @Test fun legacyAndUnknownFinalCatalogsRemainByteIdentical() {
        val legacy = resource("/toki-host-rules.tsv")
        assertEquals(legacy, HostSymbols.finalRulesForIdentity("old-or-unknown"))
        assertEquals(legacy, HostSymbols.finalRulesForIdentity("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a"))
        assertEquals(legacy, HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4804_IDENTITY.dropLast(1) + "1"))
        val finalRules = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4804_IDENTITY)
        assertEquals(HostSymbols.rulesForIdentity(HostSymbols.HOST_4804_IDENTITY) + resource("/toki-host-rules-4804-translation.tsv"), finalRules)
        assertNotEquals(legacy, finalRules)
    }
    @Test fun allNewShapesHaveExactNativeNecessaryConditions() {
        val source = resource("/toki-host-rules-4804-translation.tsv")
        val shapes = source.lineSequence().filter { it.isNotBlank() && !it.startsWith('#') }.map { it.split('\t')[1] }.toSet()
        val queries = HostNativeIndex.classQueries(source)
        assertEquals(6, shapes.size)
        assertEquals(shapes.size, queries.size)
        queries.forEach { query ->
            val methods = checkNotNull(query.methodsMatcher)
            val count = checkNotNull(methods.rangeMatcher)
            assertEquals(count.min, count.max)
            assertTrue(count.min >= checkNotNull(methods.methodsMatcher).size)
            assertNotNull(query.fieldsMatcher?.rangeMatcher)
        }
    }
    private fun method(type: ClassDef, name: String, signature: String): Method = type.methods.single {
        it.name == name && "(" + it.parameterTypes.joinToString("") + ")" + it.returnType == signature
    }
    private fun references(m: Method): List<String> = checkNotNull(m.implementation).instructions.mapNotNull {
        (it as? ReferenceInstruction)?.reference?.toString()
    }.toList()
    private fun calls(m: Method): List<String> = checkNotNull(m.implementation).instructions.filter {
        it.opcode.name.startsWith("invoke-")
    }.mapNotNull { instruction ->
        val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference ?: return@mapNotNull null
        ref.toString()
    }.toList()
    private fun strings(m: Method): Set<String> = checkNotNull(m.implementation).instructions.mapNotNull {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string
    }.toSet()
    @Test fun invokeOpcodeFilterUsesDexlibMnemonicRatherThanEnumIdentifier() {
        // Opcode exposes a public lower-case mnemonic field named name.
        assertEquals("invoke-static", org.jf.dexlib2.Opcode.INVOKE_STATIC.name)
        assertTrue(org.jf.dexlib2.Opcode.INVOKE_STATIC.name.startsWith("invoke-"))
        assertFalse(org.jf.dexlib2.Opcode.CONST_STRING.name.startsWith("invoke-"))
    }
    @Test fun exact4804SixMappingsResolveWithVerifiedSemanticEdges() {
        if (System.getenv("TOKI_VERIFY_4804") != "1") {
            assertEquals(6, resource("/toki-host-rules-4804-translation.tsv").lineSequence().count { it.isNotBlank() && !it.startsWith('#') })
            return
        }
        val apk = Path.of("../validation/feed/tiktok-global-48.0.4.apk")
        assertTrue("Explicit verification requires the pinned complete APK", Files.isRegularFile(apk))
        assertEquals("596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09", sha(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4804_IDENTITY, HostDexIndex.identity(paths))
        val found = HostDexIndex.scan(paths, translationRules(HostSymbols.HOST_4804_IDENTITY))
        val expected = mapOf(HostSymbol.COMMENT_TRANSLATION to "X.07o6", HostSymbol.TRANSLATION_REVERSE to "X.07En",
            HostSymbol.DM_TRANSLATE to "com.ss.android.ugc.aweme.service.CaptionKevaServiceImpl",
            HostSymbol.DM_AUTO_TRANSLATE to "com.ss.android.ugc.aweme.im.chatroom.translation.IMTranslationServiceImpl",
            HostSymbol.DM_TRANSLATE_BIND to "com.ss.android.ugc.aweme.im.sdk.chat.ui.text.content.TextTranslateAssem", HostSymbol.DM_SELF_CHECK to "X.0I9I")
        expected.forEach { (symbol, name) ->
            assertNull(symbol.name, found.getProperty("error.${symbol.name}"))
            assertEquals(name, found.getProperty(symbol.name))
        }
        assertEquals("LIZ()Z", found.getProperty("member.TRANSLATION_REVERSE.blocked"))
        assertEquals("LJJLIIIJJIZ()Z", found.getProperty("member.DM_TRANSLATE.toggle"))
        assertEquals("LJI()Z", found.getProperty("member.DM_AUTO_TRANSLATE.auto"))
        assertEquals("Dr(L_obfuscated_;Z)V", found.getProperty("member.DM_TRANSLATE_BIND.bind"))
        assertEquals("LJI(L_obfuscated_;)Z", found.getProperty("member.DM_SELF_CHECK.self"))
        val types = expected.values.map { "L" + it.replace('.', '/') + ";" }.toMutableSet()
        types += listOf("LX/07oL;", "LX/07F9;", "LX/07G1;")
        val classes = mutableMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { c -> if (c.type in types) classes[c.type] = c }
        assertEquals(types, classes.keys)
        fun type(name: String): ClassDef = checkNotNull(classes[name])
        val comment = type("LX/07o6;")
        listOf("LIZ" to "(Z)Z", "LIZIZ" to "()Z", "LIZJ" to "()Z").forEach { (name, sig) ->
            val m = method(comment, name, sig); assertTrue(m.accessFlags and 8 != 0); assertNotNull(m.implementation)
        }
        assertTrue("comment preload refs=" + calls(method(comment,"LIZIZ","()Z")).joinToString(), calls(method(comment,"LIZIZ","()Z")).contains("LX/07En;->LIZ()Z"))
        assertTrue(strings(method(type("LX/07oL;"),"invoke","()Ljava/lang/Object;")).contains("comment_auto_translation_enabled"))
        assertTrue(strings(method(type("LX/07F9;"),"invoke","()Ljava/lang/Object;")).contains("feed_translation_reverse"))
        assertTrue(references(method(type("LX/07G1;"),"invoke","()Ljava/lang/Object;")).contains("LX/07En;->LIZIZ:LX/02px;"))
        val toggle = method(type("Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;"),"LJJLIIIJJIZ","()Z")
        assertEquals(0,toggle.accessFlags and 8)
        assertTrue(strings(toggle).contains("key_is_dm_translation_toggle_on"))
        assertTrue(calls(toggle).contains("Lcom/bytedance/keva/Keva;->getBoolean(Ljava/lang/String;Z)Z"))
        val auto = type("Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;")
        assertTrue(calls(method(auto,"LJI","()Z")).contains(auto.type + "->LJIIZILJ()Z"))
        assertTrue(calls(method(auto,"LJIIZILJ","()Z")).contains("LX/07En;->LIZ()Z"))
        val bind = type("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;")
        val concrete = method(bind,"Dr","(LX/0OMF;Z)V")
        assertEquals(0,concrete.accessFlags and (8 or 1024))
        assertTrue(calls(concrete).contains(bind.type + "->Mr(LX/0OMF;)V"))
        assertTrue(calls(concrete).contains(bind.type + "->Qr(LX/0OMF;)V"))
        assertTrue(calls(method(bind,"Mr","(LX/0OMF;)V")).contains("LX/0I9I;->LJI(LX/0DJv;)Z"))
        assertTrue(calls(method(bind,"Qr","(LX/0OMF;)V")).contains("LX/0I9I;->LJI(LX/0DJv;)Z"))
        val self = method(type("LX/0I9I;"),"LJI","(LX/0DJv;)Z")
        assertTrue(self.accessFlags and 8 != 0)
        assertTrue(calls(self).contains("LX/0DJv;->isSelf(J)Z"))
        assertFalse("Bind and self parameter types are not artificially conflated", concrete.parameterTypes[0] == self.parameterTypes[0])
        // The legacy-only rules must still reject this new host rather than reuse an old cache mapping.
        val stale = HostDexIndex.scan(paths, HostSymbols.selectRules(resource("/toki-host-rules.tsv"), symbols))
        symbols.forEach { assertNotNull("legacy falsely accepted ${it.name}", stale.getProperty("error.${it.name}")) }
    }
}
