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
class Translation4813DexContractTest {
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
        assertEquals(legacy, HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY.dropLast(1) + "3"))
        val finalRules = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY)
        assertEquals(HostSymbols.rulesForIdentity(HostSymbols.HOST_4813_IDENTITY) + resource("/toki-host-rules-4813.tsv"), finalRules)
        assertNotEquals(legacy, finalRules)
    }
    @Test fun allNewShapesHaveExactNativeNecessaryConditions() {
        val source = resource("/toki-host-rules-4813.tsv")
        val shapes = source.lineSequence().filter { it.isNotBlank() && !it.startsWith('#') }.map { it.split('\t')[1] }.filter { it.matches(Regex("[0-9a-f]{64}")) }.toSet()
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
    private fun instructionAt(m: Method, address: Int): org.jf.dexlib2.iface.instruction.Instruction {
        var cursor = 0
        for (instruction in checkNotNull(m.implementation).instructions) {
            if (cursor == address) return instruction
            cursor += instruction.codeUnits
        }
        error("Missing exact instruction at $address in $m")
    }
    private fun edge(m: Method, at: Int, opcode: org.jf.dexlib2.Opcode, reference: String? = null) {
        val instruction = instructionAt(m, at)
        assertEquals(opcode, instruction.opcode)
        if (reference != null) assertEquals(reference, (instruction as ReferenceInstruction).reference.toString())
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
    @Test fun exact4813SixMappingsResolveWithVerifiedSemanticEdges() {
        if (System.getenv("TOKI_VERIFY_4813") != "1") {
            assertEquals(9, resource("/toki-host-rules-4813.tsv").lineSequence().count { it.isNotBlank() && !it.startsWith('#') })
            return
        }
        val apk = Path.of("../validation/feed/tiktok-global-48.1.3.apk")
        assertTrue("Explicit verification requires the pinned complete APK", Files.isRegularFile(apk))
        assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10", sha(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4813_IDENTITY, HostDexIndex.identity(paths))
        val found = HostDexIndex.scan(paths, translationRules(HostSymbols.HOST_4813_IDENTITY))
        val expected = mapOf(HostSymbol.COMMENT_TRANSLATION to "X.05bh", HostSymbol.TRANSLATION_REVERSE to "X.05SU",
            HostSymbol.DM_TRANSLATE to "com.ss.android.ugc.aweme.service.CaptionKevaServiceImpl",
            HostSymbol.DM_AUTO_TRANSLATE to "com.ss.android.ugc.aweme.im.chatroom.translation.IMTranslationServiceImpl",
            HostSymbol.DM_TRANSLATE_BIND to "com.ss.android.ugc.aweme.im.sdk.chat.ui.text.content.TextTranslateAssem", HostSymbol.DM_SELF_CHECK to "X.03vG")
        expected.forEach { (symbol, name) ->
            assertNull(symbol.name, found.getProperty("error.${symbol.name}"))
            assertEquals(name, found.getProperty(symbol.name))
        }
        assertEquals("LIZ()Z", found.getProperty("member.TRANSLATION_REVERSE.blocked"))
        assertEquals("LJJLIIIJJIZ()Z", found.getProperty("member.DM_TRANSLATE.toggle"))
        assertEquals("LJI()Z", found.getProperty("member.DM_AUTO_TRANSLATE.auto"))
        assertEquals("Qs(L_obfuscated_;Z)V", found.getProperty("member.DM_TRANSLATE_BIND.bind"))
        assertEquals("LJI(L_obfuscated_;)Z", found.getProperty("member.DM_SELF_CHECK.self"))
        val types = expected.values.map { "L" + it.replace('.', '/') + ";" }.toMutableSet()
        types += listOf("LX/05bq;", "LX/05SZ;", "LX/05SW;", "LX/0FdC;")
        val classes = mutableMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { c -> if (c.type in types) classes[c.type] = c }
        assertEquals(types, classes.keys)
        fun type(name: String): ClassDef = checkNotNull(classes[name])
        val comment = type("LX/05bh;")
        listOf("LIZ" to "(Z)Z", "LIZIZ" to "()Z", "LIZJ" to "()Z").forEach { (name, sig) ->
            val m = method(comment, name, sig); assertTrue(m.accessFlags and 8 != 0); assertNotNull(m.implementation)
        }
        assertTrue("comment preload refs=" + calls(method(comment,"LIZIZ","()Z")).joinToString(), calls(method(comment,"LIZIZ","()Z")).contains("LX/05SU;->LIZ()Z"))
        assertTrue(strings(method(type("LX/05bq;"),"invoke","()Ljava/lang/Object;")).contains("comment_auto_translation_enabled"))
        assertTrue(strings(method(type("LX/05SZ;"),"invoke","()Ljava/lang/Object;")).contains("feed_translation_reverse"))
        assertTrue(references(method(type("LX/05SW;"),"invoke","()Ljava/lang/Object;")).contains("LX/05SU;->LIZIZ:LX/0302;"))
        val toggle = method(type("Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;"),"LJJLIIIJJIZ","()Z")
        assertEquals(0,toggle.accessFlags and 8)
        assertTrue(strings(toggle).contains("key_is_dm_translation_toggle_on"))
        assertTrue(calls(toggle).contains("Lcom/bytedance/keva/Keva;->getBoolean(Ljava/lang/String;Z)Z"))
        val auto = type("Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;")
        assertTrue(calls(method(auto,"LJI","()Z")).contains(auto.type + "->LJIIZILJ()Z"))
        assertTrue(calls(method(auto,"LJIIZILJ","()Z")).contains("LX/05SU;->LIZ()Z"))
        val bind = type("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;")
        val concrete = method(bind,"Qs","(LX/0Q4B;Z)V")
        assertEquals(0,concrete.accessFlags and (8 or 1024))
        assertTrue(calls(concrete).contains(bind.type + "->Us(LX/0Q4B;)V"))
        assertTrue(calls(concrete).contains(bind.type + "->Zs(LX/0Q4B;)V"))
        assertTrue(calls(method(bind,"Us","(LX/0Q4B;)V")).contains("LX/03vG;->LJI(LX/0DaS;)Z"))
        assertTrue(calls(method(bind,"Zs","(LX/0Q4B;)V")).contains("LX/03vG;->LJI(LX/0DaS;)Z"))
        val abstractRenderer = method(bind, "Ts", "(LX/0PrQ;Z)V")
        assertEquals(1024, abstractRenderer.accessFlags and 1024)
        assertNull(abstractRenderer.implementation)
        assertNotEquals(abstractRenderer.name, concrete.name)
        val z = method(bind, "Zs", "(LX/0Q4B;)V")
        edge(z, 0x005a, org.jf.dexlib2.Opcode.INVOKE_STATIC, "LX/03vG;->LJI(LX/0DaS;)Z")
        edge(z, 0x005d, org.jf.dexlib2.Opcode.MOVE_RESULT)
        edge(z, 0x005e, org.jf.dexlib2.Opcode.IF_NEZ)
        val branch = instructionAt(z, 0x005e) as org.jf.dexlib2.iface.instruction.OffsetInstruction
        assertEquals(0x0064, 0x005e + branch.codeOffset)
        assertEquals((instructionAt(z, 0x005d) as org.jf.dexlib2.iface.instruction.OneRegisterInstruction).registerA,
            (instructionAt(z, 0x005e) as org.jf.dexlib2.iface.instruction.OneRegisterInstruction).registerA)
        edge(z, 0x0060, org.jf.dexlib2.Opcode.INVOKE_VIRTUAL, bind.type + "->ot(LX/0Q4B;)V")
        edge(z, 0x0064, org.jf.dexlib2.Opcode.INVOKE_VIRTUAL, bind.type + "->Ss(LX/0Q4B;)V")
        val reverseGate = method(auto,"LJIIZILJ","()Z")
        edge(reverseGate,0x0011,org.jf.dexlib2.Opcode.INVOKE_STATIC,"LX/05SU;->LIZ()Z")
        edge(reverseGate,0x0014,org.jf.dexlib2.Opcode.MOVE_RESULT)
        edge(reverseGate,0x0016,org.jf.dexlib2.Opcode.IF_EQZ)
        assertEquals(0x0019,0x0016 + (instructionAt(reverseGate,0x0016) as org.jf.dexlib2.iface.instruction.OffsetInstruction).codeOffset)
        edge(reverseGate,0x0018,org.jf.dexlib2.Opcode.RETURN)
        val delegate = type("LX/0FdC;")
        assertTrue(references(method(delegate,"<init>","()V")).contains("Lcom/ss/android/ugc/aweme/IIMTranslationService;"))
        val delegatedAuto = method(delegate,"LJI","()Z")
        edge(delegatedAuto,0,org.jf.dexlib2.Opcode.IGET_OBJECT,"LX/0FdC;->LIZ:Lcom/ss/android/ugc/aweme/IIMTranslationService;")
        edge(delegatedAuto,2,org.jf.dexlib2.Opcode.INVOKE_INTERFACE,"Lcom/ss/android/ugc/aweme/IIMTranslationService;->LJI()Z")
        edge(delegatedAuto,5,org.jf.dexlib2.Opcode.MOVE_RESULT)
        edge(delegatedAuto,6,org.jf.dexlib2.Opcode.RETURN)
        // SPI may supply a fallback service; this proves delegation, not runtime service availability.
        val self = method(type("LX/03vG;"),"LJI","(LX/0DaS;)Z")
        assertTrue(self.accessFlags and 8 != 0)
        assertTrue(calls(self).contains("LX/0DaS;->isSelf(J)Z"))
        assertFalse("Bind and self parameter types are not artificially conflated", concrete.parameterTypes[0] == self.parameterTypes[0])
        // The legacy-only rules must still reject this new host rather than reuse an old cache mapping.
        val stale = HostDexIndex.scan(paths, HostSymbols.selectRules(resource("/toki-host-rules.tsv"), symbols))
        symbols.forEach { assertNotNull("legacy falsely accepted ${it.name}", stale.getProperty("error.${it.name}")) }
    }
}
