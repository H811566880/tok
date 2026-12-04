package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Binary XML plus exact constructor/reparent instructions from the complete pinned APK. */
class PublishMetadata4813LayoutDexTest {
    private data class Node(val name: String, val attrs: Map<String, Int>, val parent: Int)
    private fun xml(raw: ByteArray): List<Node> {
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        fun u16(at: Int) = b.getShort(at).toInt() and 65535
        fun i32(at: Int) = b.getInt(at)
        var strings = emptyList<String>(); val nodes = mutableListOf<Node>(); val stack = mutableListOf<Int>()
        var cursor = u16(2)
        while (cursor < raw.size) {
            val kind = u16(cursor); val header = u16(cursor + 2); val size = i32(cursor + 4)
            check(size >= header && size > 0 && cursor + size <= raw.size)
            if (kind == 1) {
                val count = i32(cursor + 8); val flags = i32(cursor + 16); val start = i32(cursor + 20)
                strings = (0 until count).map { index ->
                    var at = cursor + start + i32(cursor + header + index * 4)
                    fun length8(): Int { val one = raw[at++].toInt() and 255; return if (one and 128 == 0) one else ((one and 127) shl 8) or (raw[at++].toInt() and 255) }
                    fun length16(): Int { val one = u16(at); at += 2; return if (one and 32768 == 0) one else { val two = u16(at); at += 2; ((one and 32767) shl 16) or two } }
                    if (flags and 256 != 0) { length8(); val n = length8(); String(raw, at, n, Charsets.UTF_8) }
                    else { val n = length16(); String(raw, at, n * 2, Charsets.UTF_16LE) }
                }
            } else if (kind == 0x102) {
                val ext = cursor + header
                val name = strings[i32(ext + 4)]
                val attrs = linkedMapOf<String, Int>()
                val offset = u16(ext + 8); val attrSize = u16(ext + 10); val count = u16(ext + 12)
                repeat(count) { index ->
                    val at = ext + offset + index * attrSize
                    attrs[strings[i32(at + 4)]] = i32(at + 16)
                }
                nodes += Node(name, attrs, stack.lastOrNull() ?: -1); stack += nodes.lastIndex
            } else if (kind == 0x103) { check(stack.isNotEmpty()); stack.removeAt(stack.lastIndex) }
            cursor += size
        }
        assertEquals(raw.size, cursor); assertTrue(stack.isEmpty()); return nodes
    }
    private fun hash(path: Path): String {
        val d = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input -> val buf = ByteArray(1024 * 1024); while (true) { val n = input.read(buf); if (n < 0) break; d.update(buf, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
    @Test fun ordinaryRunsPinIndivisibleNewLayoutWithoutChangingLegacy() {
        val old = PublishMetadataLayoutSpec.LEGACY; val now = PublishMetadataLayoutSpec.EXACT_4813
        assertEquals(2131368691, old.caption); assertEquals(2131400082, old.nativeTime)
        assertEquals(0x7f0a1a91, now.caption); assertEquals(0x7f0a2ccc, now.author)
        assertEquals(0x7f0a700c, now.strip); assertEquals(0x7f0a1a8c, now.wrapper)
        assertEquals(0x7f0a1a8f, now.carrier); assertEquals(0x7f0a3d1b, now.slot); assertEquals(0x7f0a09d8, now.outer)
        assertNotEquals(old, now)
    }
    @Test fun binaryLayoutsAndExactDynamicConstructorsProveNewAnchors() {
        if (System.getenv("TOKI_VERIFY_4813") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.1.3.apk")
        assertTrue(Files.isRegularFile(apk)); assertEquals(491783073L, Files.size(apk))
        assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10", hash(apk))
        val spec = PublishMetadataLayoutSpec.EXACT_4813
        ZipFile(apk.toFile()).use { z ->
            val desc = xml(z.getInputStream(checkNotNull(z.getEntry("res/b/b6p.xml"))).readBytes())
            assertEquals("LinearLayout", desc.first().name); assertEquals(spec.caption, desc.first().attrs["id"])
            assertEquals(1, desc.first().attrs["orientation"])
            assertEquals(1, desc.count { it.attrs["id"] == spec.description })
            val author = xml(z.getInputStream(checkNotNull(z.getEntry("res/b/b71.xml"))).readBytes())
            assertEquals(spec.author, author.first().attrs["id"])
            val strip = author.indexOfFirst { it.attrs["id"] == spec.strip }; assertTrue(strip >= 0)
            assertEquals(0, author[strip].attrs["orientation"]); assertEquals(0, author[strip].parent)
            for (id in listOf(spec.nickname, spec.nativeTime)) {
                val node = author.single { it.attrs["id"] == id }; assertEquals(strip, node.parent)
            }
        }
        val snapshots = mutableMapOf<String, List<Pair<String, String?>>>()
        val owners = setOf("Lcom/by/andInflater/common_feed_info_area_feed;", "LX/06Gd;", "LX/0FqJ;")
        HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { c ->
            if (c.type in owners) for (m in c.methods) {
                val sig = m.name + "(" + m.parameterTypes.joinToString("") + ")" + m.returnType
                if (m.name in setOf("LIZ", "LIZIZ", "<clinit>", "run")) {
                    snapshots[c.type + "->" + sig] = checkNotNull(m.implementation).instructions.map { i ->
                        i.opcode.name to ((i as? ReferenceInstruction)?.reference?.toString() ?: (i as? org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction)?.narrowLiteral?.toString())
                    }.toList()
                }
            }
        }
        val feed = checkNotNull(snapshots["Lcom/by/andInflater/common_feed_info_area_feed;->LIZ(Landroid/content/Context;Landroid/view/ViewGroup;Z)Landroid/view/View;"])
        assertTrue(feed.any { it.second == spec.outer.toString() }); assertTrue(feed.any { it.second == spec.slot.toString() })
        assertTrue(feed.any { it.second == "Landroid/widget/LinearLayout;->setOrientation(I)V" })
        val create = snapshots.entries.single { it.key.startsWith("LX/06Gd;->LIZIZ(") }.value
        assertTrue(create.any { it.second == spec.wrapper.toString() }); assertTrue(create.any { it.second == spec.carrier.toString() })
        val reparent = checkNotNull(snapshots["LX/0FqJ;->run()V"])
        assertTrue(reparent.any { it.second == "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;->LLJLL:Lcom/bytedance/tux/input/TuxTextView;" })
        assertTrue(reparent.any { it.second == spec.carrier.toString() })
        assertTrue(reparent.any { it.second == "Landroid/view/ViewGroup;->addView(Landroid/view/View;)V" })
    }
}
