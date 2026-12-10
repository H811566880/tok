package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Complete pinned APK checks; no synthetic methods can satisfy this ABI gate. */
class PublishMetadata4821DexContractTest {
    private val author = "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;"
    private val desc = "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;"
    private val params = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"
    private val aweme = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
    private val user = "Lcom/ss/android/ugc/aweme/profile/model/User;"
    private val base = "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;"
    private val slot = "Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;"
    private val ui = "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;"
    private val view = "Landroid/view/View;"
    private val tux = "Lcom/bytedance/tux/input/TuxTextView;"
    private val cell = "Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewCell;"
    private val live = "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;"
    private fun arg(i: Instruction, index: Int): Int = when (i) {
        is FiveRegisterInstruction -> if (i.registerCount > index) when (index) {
            0 -> i.registerC; 1 -> i.registerD; else -> -1
        } else -1
        is RegisterRangeInstruction -> if (i.registerCount > index) i.startRegister + index else -1
        else -> -1
    }
    // Opcode.name is dexlib's lower-case mnemonic field, not Enum.name().
    private val org.jf.dexlib2.Opcode.enumName: String get() = (this as Enum<*>).name
    private fun ref(i: Instruction) = (i as? ReferenceInstruction)?.reference?.toString()
    private fun directGetter(m: Method, field: String, wide: Boolean = false) {
        val body = checkNotNull(m.implementation)
        val code = body.instructions.toList()
        assertTrue(body.tryBlocks.isEmpty())
        assertEquals(2, code.size)
        assertEquals(if (wide) "IGET_WIDE" else "IGET_OBJECT", code[0].opcode.enumName)
        assertEquals(field, ref(code[0]))
        val get = code[0] as TwoRegisterInstruction
        assertEquals(body.registerCount - 1, get.registerB)
        assertEquals(if (wide) "RETURN_WIDE" else "RETURN_OBJECT", code[1].opcode.enumName)
        assertEquals(get.registerA, (code[1] as OneRegisterInstruction).registerA)
    }
    /** Bounded straight-line input-view/id/find/result/cast/store proof, including register moves. */
    private fun bindings(m: Method, stripField: String): Map<Int, Set<String>> {
        val body = checkNotNull(m.implementation)
        val code = body.instructions.toList()
        val self = mutableSetOf(body.registerCount - 2)
        val input = mutableSetOf(body.registerCount - 1)
        val result = mutableMapOf<Int, MutableSet<String>>()
        code.forEachIndexed { start, first ->
            if (first.opcode.enumName.startsWith("MOVE_OBJECT") && first is TwoRegisterInstruction) {
                val s = first.registerB in self; val v = first.registerB in input
                self.remove(first.registerA); input.remove(first.registerA)
                if (s) self += first.registerA
                if (v) input += first.registerA
            }
            val literal = (first as? NarrowLiteralInstruction)?.narrowLiteral
            if (!first.opcode.enumName.startsWith("CONST") || literal == null ||
                literal ushr 24 != 0x7f || first !is OneRegisterInstruction) return@forEachIndexed
            val values = mutableMapOf(first.registerA to 1)
            var pending = 0
            for (at in start + 1 until minOf(code.size, start + 17)) {
                val i = code[at]; val op = i.opcode.enumName
                if (op.startsWith("IF_") || op.startsWith("GOTO") || op.endsWith("SWITCH") || op.startsWith("RETURN") || op == "THROW") break
                if (op.startsWith("INVOKE")) {
                    pending = if (ref(i) == "Landroid/view/View;->findViewById(I)$view" &&
                        arg(i, 0) in input && values[arg(i, 1)] == 1) 2 else 0
                    continue
                }
                val value = when {
                    op == "MOVE_RESULT_OBJECT" && pending == 2 -> 2
                    op.startsWith("MOVE") && !op.startsWith("MOVE_RESULT") && i is TwoRegisterInstruction -> values[i.registerB]
                    op == "CHECK_CAST" && i is OneRegisterInstruction && values[i.registerA] == 2 && ref(i) == tux -> 3
                    else -> null
                }
                pending = 0
                if (op == "IPUT_OBJECT" && i is TwoRegisterInstruction && i.registerB in self &&
                    (values[i.registerA] == 3 || values[i.registerA] == 2 && ref(i) == stripField))
                    result.getOrPut(checkNotNull(literal)) { mutableSetOf() } += checkNotNull(ref(i))
                if (i.opcode.setsRegister() && i is OneRegisterInstruction) {
                    values.remove(i.registerA)
                    if (i.opcode.setsWideRegister()) values.remove(i.registerA + 1)
                    if (value != null) values[i.registerA] = value
                }
            }
        }
        return result
    }
    @Test fun instructionChecksUseEnumIdentifiersRatherThanDexlibMnemonicField() {
        assertEquals("IGET_OBJECT", org.jf.dexlib2.Opcode.IGET_OBJECT.enumName)
        assertEquals("MOVE_OBJECT_FROM16", org.jf.dexlib2.Opcode.MOVE_OBJECT_FROM16.enumName)
        assertEquals("CONST_HIGH16", org.jf.dexlib2.Opcode.CONST_HIGH16.enumName)
        assertEquals("iget-object", org.jf.dexlib2.Opcode.IGET_OBJECT.name)
    }
    @Test fun exact4821CallbacksAndNativeFieldsComeFromPinnedDex() {
        if (System.getenv("TOKI_VERIFY_4821") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.1.apk")
        assertTrue("48.2.1 verification requires the complete APK", Files.isRegularFile(apk))
        assertEquals(HostSymbols.HOST_4821_IDENTITY, HostDexIndex.identity(listOf(apk.toString())))
        val abi = PublishMetadataContract.exact4821Abi
        assertEquals(listOf("LLJLL", "LLJLILLLLZIIL", "LLL", "Mt", "X1", "Un"),
            listOf(abi.nativeTime, abi.nickname, abi.strip, abi.typedBind, abi.update, abi.root))
        val methods = mutableMapOf<String, Pair<Int, Boolean>>()
        val fields = mutableMapOf<String, Int>()
        val parents = mutableMapOf<String, String?>()
        var bound = emptyMap<Int, Set<String>>()
        val getters = mapOf(params + "->getAweme()" + aweme to params + "->mAweme:" + aweme,
            aweme + "->getAid()Ljava/lang/String;" to aweme + "->aid:Ljava/lang/String;",
            aweme + "->getDesc()Ljava/lang/String;" to aweme + "->desc:Ljava/lang/String;",
            aweme + "->getCreateTime()J" to aweme + "->createTime:J",
            aweme + "->getAuthor()" + user to aweme + "->author:" + user,
            user + "->getRegion()Ljava/lang/String;" to user + "->region:Ljava/lang/String;")
        val checkedGetters = mutableSetOf<String>()
        val roots = mutableSetOf<String>()
        val binds = mutableSetOf<String>()
        val liveProof = mutableSetOf<String>()
        HostDexIndex.visit(listOf(apk.toString())) { c ->
            if (c.type !in setOf(author, desc, params, aweme, user, base, slot, ui, live, cell)) return@visit
            parents[c.type] = c.superclass
            c.fields.forEach { fields[it.toString()] = it.accessFlags }
            c.methods.forEach { m ->
                val sig = m.toString()
                methods[sig] = m.accessFlags to (m.implementation != null)
                getters[sig]?.let { directGetter(m, it, m.returnType == "J"); checkedGetters += sig }
                if (c.type == author && m.name == "onViewCreated") {
                    bound = bindings(m, author + "->" + abi.strip + ":" + view)
                }
                if (c.type in setOf(author, desc) && m.name == abi.root) {
                    val code = checkNotNull(m.implementation).instructions.toList()
                    assertEquals(3, code.size)
                    assertEquals(ui + "->getContainerView()" + view, ref(code[0]))
                    assertEquals("MOVE_RESULT_OBJECT", code[1].opcode.enumName)
                    assertEquals("RETURN_OBJECT", code[2].opcode.enumName)
                    roots += c.type
                }
                if (c.type in setOf(author, desc) && m.name == abi.update) {
                    val code = checkNotNull(m.implementation).instructions.toList()
                    assertTrue(code.any { it.opcode.enumName == "CHECK_CAST" && ref(it) == params })
                    assertTrue(code.any { ref(it) == params + "->getAweme()" + aweme })
                    binds += c.type
                }
                if (c.type == live && m.name == "getTag") { directGetter(m, live + "->LLJZ:Ljava/lang/String;"); liveProof += "tag" }
                if (c.type == live && m.name == "x2") {
                    val code = checkNotNull(m.implementation).instructions.toList()
                    assertTrue(code.any { it.opcode.enumName == "IPUT_OBJECT" && ref(it) == live + "->LLJJJIL:Landroid/widget/ImageView;" })
                    assertTrue(code.any { ref(it) == live + "->LJIIL(Z)V" })
                    liveProof += "creator"
                }
                if (c.type == live && m.name == "<init>" && m.parameterTypes.isEmpty()) {
                    val code = checkNotNull(m.implementation).instructions.toList()
                    val gravity = code.indexOfFirst { it.opcode.enumName == "IPUT" && ref(it) == live + "->LLJJJ:I" }
                    assertTrue(gravity > 0)
                    assertEquals(8388627, (code[gravity - 1] as NarrowLiteralInstruction).narrowLiteral)
                    assertEquals((code[gravity - 1] as OneRegisterInstruction).registerA, (code[gravity] as TwoRegisterInstruction).registerA)
                    assertTrue(code.any { ref(it) == "LX/046y;->LIVE:LX/046y;" })
                    assertTrue(code.any { ref(it) == live + "->LLJZ:Ljava/lang/String;" })
                    liveProof += "constructor"
                }
            }
        }
        fun concrete(sig: String) {
            val m = checkNotNull(methods[sig]) { "Missing real ABI: $sig" }
            assertTrue(sig, m.first and 1 != 0)
            assertEquals(sig, 0, m.first and (8 or 0x100 or 0x400))
            assertTrue(sig, m.second)
        }
        fun field(sig: String) {
            val flags = checkNotNull(fields[sig]) { "Missing real field: $sig" }
            assertTrue(sig, flags and 1 != 0); assertEquals(sig, 0, flags and 8)
        }
        for (owner in listOf(author, desc)) {
            assertEquals(base, parents[owner])
            for (sig in listOf(abi.typedBind + "(" + params + ")V", abi.update + "(Ljava/lang/Object;)V",
                "onViewCreated(" + view + ")V", abi.root + "()" + view)) concrete(owner + "->" + sig)
        }
        assertEquals(slot, parents[base]); assertEquals(ui, parents[slot])
        concrete(slot + "->getContentView()" + view); concrete(ui + "->getContainerView()" + view)
        for (name in listOf("onDestroyView", "onHostDestroy")) concrete(desc + "->" + name + "()V")
        concrete(cell + "->LJFF(" + aweme + ")V"); concrete(cell + "->su(Z)V")
        concrete(user + "->getUid()Ljava/lang/String;")
        assertEquals(getters.keys, checkedGetters)
        assertEquals(setOf(author, desc), roots); assertEquals(setOf(author, desc), binds)
        // Resource numbers are deliberately not guessed here. XML/producer proof will
        // additionally pin them to the 48.2.1 layout once the cloud probe supplies it.
        val fieldBindings = listOf(author + "->" + abi.nativeTime + ":" + tux,
            author + "->" + abi.nickname + ":" + tux, author + "->" + abi.strip + ":" + view)
        val boundIds = fieldBindings.map { signature ->
            field(signature)
            val entry = bound.entries.single { signature in it.value }
            assertEquals("one exact field per input-view binding", setOf(signature), entry.value)
            entry.key
        }
        assertEquals("three distinct host resource IDs", 3, boundIds.toSet().size)
        for (sig in listOf("x2(Landroid/content/Context;)" + view, "LJIIL(Z)V", "getTag()Ljava/lang/String;", "onDestroyView()V")) concrete(live + "->" + sig)
        field(live + "->LLJJJIL:Landroid/widget/ImageView;"); field(live + "->LLJJJ:I"); field(live + "->LLJZ:Ljava/lang/String;")
        assertEquals(setOf("creator", "constructor", "tag"), liveProof)
    }
}
