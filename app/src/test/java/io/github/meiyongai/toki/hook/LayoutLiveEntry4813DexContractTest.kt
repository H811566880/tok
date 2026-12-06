package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import org.jf.dexlib2.Opcode
import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Pinned native DEX instructions, never reflection stand-ins or device evidence. */
class LayoutLiveEntry4813DexContractTest {
    private val owner = "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;"
    private val image = "Landroid/widget/ImageView;"
    private val view = "Landroid/view/View;"
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
    private fun sample(): Path {
        assertEquals("4813 native proof requires full preflight", "1", System.getenv("TOKI_VERIFY_4813"))
        val apk = Path.of("../validation/feed/tiktok-global-48.1.3.apk")
        assertTrue(Files.isRegularFile(apk)); assertEquals(491783073L, Files.size(apk))
        val hash = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(apk).use { input ->
            val buf = ByteArray(1024 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; hash.update(buf, 0, n) }
        }
        assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10",
            hash.digest().joinToString("") { "%02x".format(it) })
        assertEquals(HostSymbols.HOST_4813_IDENTITY, HostDexIndex.identity(listOf(apk.toAbsolutePath().toString())))
        return apk
    }
    private fun signature(method: Method) = method.name + "(" + method.parameterTypes.joinToString("") + ")" + method.returnType
    private fun reference(i: Instruction) = (i as? ReferenceInstruction)?.reference?.toString()
    private fun code(type: ClassDef, expectedSignature: String): List<Instruction> {
        val m = type.methods.single { signature(it) == expectedSignature }
        assertEquals(0, m.accessFlags and (8 or 0x100 or 0x400))
        assertTrue(m.accessFlags and 1 != 0)
        return checkNotNull(m.implementation).instructions.toList().also { assertTrue(it.isNotEmpty()) }
    }
    private fun exactBytes(raw: ByteArray, offset: Int, units: Int, expected: String) {
        val b = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertTrue(offset > 0); assertTrue(offset + 16 + units * 2 <= raw.size)
        assertEquals(units, b.getInt(offset + 12))
        assertEquals(expected, digest(raw.copyOfRange(offset + 16, offset + 16 + units * 2)))
    }
    @Test fun pinnedConcreteGeneratorBodiesReturnExactFieldAndProveLiveStartSlot() {
        if (System.getenv("TOKI_VERIFY_4813") != "1") return
        ZipFile(sample().toFile()).use { apk ->
            val raw = apk.getInputStream(checkNotNull(apk.getEntry("classes3.dex"))).use { it.readBytes() }
            val dex = DexBackedDexFile(Opcodes.getDefault(), raw)
            val type = dex.classes.single { it.type == owner }
            assertEquals(0, type.accessFlags and (0x200 or 0x400))
            for ((name, fieldType) in listOf("LLJJJIL" to image, "LLJJJ" to "I", "LLJZ" to "Ljava/lang/String;")) {
                val f = type.fields.single { it.name == name }
                assertEquals(fieldType, f.type); assertEquals(0, f.accessFlags and 8)
            }
            val q2 = code(type, "q2(Landroid/content/Context;)" + view)
            val destroy = code(type, "onDestroyView()V")
            val tag = code(type, "getTag()Ljava/lang/String;")
            val init = code(type, "<init>()V")
            val click = code(type, "j2(" + view + ")V")
            assertEquals(194, q2.sumOf { it.codeUnits }); assertEquals(208, destroy.sumOf { it.codeUnits })
            exactBytes(raw, 6574000, 194, "ffc6712ea065096ba68c471ef8c1ed83c99e8bfa36d3255e40dba3eded21dba0")
            exactBytes(raw, 5348988, 208, "7477d2feef88c1867189992d659c266c88ba1effc90b6b420992c48f8c18aaff")
            exactBytes(raw, 4009648, 3, "aa83eb600cf625e6022e076abfde73b7670c7a435e1dfcb55b92888afe362eb6")
            exactBytes(raw, 4603408, 60, "318d2e96666477bb6fdd163da02d85801b3c843779f3fbe2932677f6eb4a414b")
            exactBytes(raw, 6802704, 487, "ebee520c130e4e6920f7e1acf498294858669477fa5a204560ec6664da71f327")
            val loaded = q2.filter { it.opcode == Opcode.IGET_OBJECT && reference(it) == owner + "->LLJJJIL:" + image }
            assertTrue(loaded.size >= 3)
            assertTrue(loaded.all { (it as TwoRegisterInstruction).registerA == 0 })
            val returned = q2.filter { it.opcode == Opcode.RETURN_OBJECT }.map { (it as OneRegisterInstruction).registerA }
            assertEquals(listOf(0, 0, 5, 5), returned)
            assertTrue(q2.any { it.opcode == Opcode.CONST_4 && (it as OneRegisterInstruction).registerA == 5 && (it as NarrowLiteralInstruction).narrowLiteral == 0 })
            assertEquals(listOf(Opcode.IGET_OBJECT, Opcode.RETURN_OBJECT), tag.map { it.opcode })
            assertEquals(owner + "->LLJZ:Ljava/lang/String;", reference(tag.first()))
            assertEquals((tag.first() as TwoRegisterInstruction).registerA, (tag.last() as OneRegisterInstruction).registerA)
            val gravity = init.indexOfFirst { (it as? NarrowLiteralInstruction)?.narrowLiteral == 8388627 }
            assertTrue(gravity >= 0)
            assertEquals(owner + "->LLJJJ:I", reference(init[gravity + 1]))
            assertEquals((init[gravity] as OneRegisterInstruction).registerA, (init[gravity + 1] as TwoRegisterInstruction).registerA)
            assertTrue(init.any { reference(it) == "LX/04mr;->LIVE:LX/04mr;" })
            assertTrue(init.any { reference(it) == "LX/04mr;->getTag()Ljava/lang/String;" })
            assertTrue(init.any { it.opcode == Opcode.IPUT_OBJECT && reference(it) == owner + "->LLJZ:Ljava/lang/String;" })
            val left = click.indexOfFirst { reference(it) == owner + "->LLJJJ:I" }
            assertTrue(left >= 0)
            assertEquals(8388627, (click[left + 1] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals(Opcode.IF_NE, click[left + 2].opcode)
            assertEquals("top_left", reference(click[left + 3]))
            val enumeration = dex.classes.single { it.type == "LX/04mr;" }
            val values = enumeration.methods.single { it.name == "<clinit>" }
            assertEquals(8, values.accessFlags and (8 or 0x100 or 0x400))
            val constants = checkNotNull(values.implementation).instructions.toList()
            val live = constants.indexOfFirst { reference(it) == "live" }
            assertTrue(live >= 0)
            assertEquals("LX/04mr;-><init>(Ljava/lang/String;ILjava/lang/String;)V", reference(constants[live + 1]))
            assertEquals("LX/04mr;->LIVE:LX/04mr;", reference(constants[live + 2]))
        }
    }
}
