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
        fun bounds(at: Int, length: Int, end: Int = raw.size) {
            check(at >= 0 && length >= 0 && at <= end && length <= end - at)
        }
        fun u16(at: Int): Int { bounds(at, 2); return b.getShort(at).toInt() and 65535 }
        fun i32(at: Int): Int { bounds(at, 4); return b.getInt(at) }
        bounds(0, 8)
        check(u16(0) == 3 && u16(2) >= 8 && i32(4) == raw.size)
        var strings = emptyList<String>(); var stringsRead = false; var resources: IntArray? = null
        val nodes = mutableListOf<Node>(); val stack = mutableListOf<Int>()
        fun string(index: Int): String { check(index in strings.indices); return strings[index] }
        fun optionalString(index: Int): String? = if (index == -1) null else string(index)
        var cursor = u16(2)
        check(cursor <= raw.size)
        while (cursor < raw.size) {
            bounds(cursor, 8)
            val kind = u16(cursor); val header = u16(cursor + 2); val size = i32(cursor + 4)
            check(header >= 8 && size >= header && size <= raw.size - cursor)
            val end = cursor + size
            if (kind == 1) {
                check(!stringsRead && nodes.isEmpty() && header >= 28)
                val count = i32(cursor + 8); val styles = i32(cursor + 12)
                val flags = i32(cursor + 16); val start = i32(cursor + 20); val styleStart = i32(cursor + 24)
                check(count >= 0 && styles >= 0 && count <= (size - header) / 4)
                check(styles <= (size - header) / 4 - count)
                check(start in (header + (count + styles) * 4)..size)
                check(styleStart == 0 || styleStart in start..size)
                check(styles == 0 || styleStart != 0)
                val dataEnd = if (styleStart == 0) end else cursor + styleStart
                strings = (0 until count).map { index ->
                    val offset = i32(cursor + header + index * 4)
                    check(offset >= 0 && offset < dataEnd - cursor - start)
                    var at = cursor + start + offset
                    fun length8(): Int {
                        bounds(at, 1, dataEnd); val one = raw[at++].toInt() and 255
                        if (one and 128 == 0) return one
                        bounds(at, 1, dataEnd); return ((one and 127) shl 8) or (raw[at++].toInt() and 255)
                    }
                    fun length16(): Int {
                        bounds(at, 2, dataEnd); val one = u16(at); at += 2
                        if (one and 32768 == 0) return one
                        bounds(at, 2, dataEnd); val two = u16(at); at += 2
                        return ((one and 32767) shl 16) or two
                    }
                    if (flags and 256 != 0) {
                        val chars = length8(); val n = length8(); bounds(at, n + 1, dataEnd)
                        check(raw[at + n].toInt() == 0)
                        String(raw, at, n, Charsets.UTF_8).also { check(it.length == chars) }
                    } else {
                        val n = length16(); bounds(at, 2, dataEnd); check(n <= (dataEnd - at - 2) / 2)
                        check(u16(at + n * 2) == 0)
                        String(raw, at, n * 2, Charsets.UTF_16LE)
                    }
                }
                stringsRead = true
            } else if (kind == 0x180) {
                check(stringsRead && nodes.isEmpty() && resources == null && header == 8)
                check((size - header) % 4 == 0 && (size - header) / 4 <= strings.size)
                resources = IntArray((size - header) / 4) { i32(cursor + header + it * 4) }
            } else if (kind == 0x102) {
                check(stringsRead && header >= 16)
                val ext = cursor + header; bounds(ext, 20, end)
                optionalString(i32(ext)); val name = string(i32(ext + 4))
                val attrs = linkedMapOf<String, Int>()
                val offset = u16(ext + 8); val attrSize = u16(ext + 10); val count = u16(ext + 12)
                check(offset >= 20 && offset <= end - ext && attrSize >= 20)
                check(count <= (end - ext - offset) / attrSize)
                repeat(count) { index ->
                    val at = ext + offset + index * attrSize
                    val attrNs = optionalString(i32(at)); val nameIndex = i32(at + 4)
                    string(nameIndex); optionalString(i32(at + 8)) // Validate even unused name/raw-value indices.
                    check(u16(at + 12) == 8 && raw[at + 14].toInt() == 0)
                    val type = raw[at + 15].toInt() and 255; val value = i32(at + 16)
                    // Attribute spellings may be obfuscated; only the indexed resource map identifies anchors.
                    val key = when (resources?.getOrNull(nameIndex)) {
                        0x010100d0 -> { check(type == 0x01); "id" }
                        0x010100c4 -> { check(type == 0x10 || type == 0x11); "orientation" }
                        else -> null
                    }
                    if (key != null) {
                        // The pinned APK strips both spelling and namespace, but keeps
                        // the exact framework resource-map ID. Do not accept named or foreign-namespace fallbacks.
                        val strippedFramework = attrNs == null && string(nameIndex).isEmpty()
                        check((attrNs == "http://schemas.android.com/apk/res/android" || strippedFramework) && key !in attrs)
                        attrs[key] = value
                    }
                }
                nodes += Node(name, attrs, stack.lastOrNull() ?: -1)
                stack += nodes.lastIndex
            } else if (kind == 0x103) {
                check(header >= 16 && stack.isNotEmpty())
                val ext = cursor + header; bounds(ext, 8, end)
                stack.removeAt(stack.lastIndex)
            }
            cursor = end
        }
        assertEquals(raw.size, cursor); assertTrue(stack.isEmpty()); return nodes
    }
    private data class XmlAttr(
        val name: Int, val type: Int, val value: Int, val ns: Int = 0,
        val rawValue: Int = -1, val valueSize: Int = 8, val reserved: Int = 0
    )
    private fun syntheticXml(
        attrs: List<XmlAttr>, utf8: Boolean = true,
        resourceIds: IntArray? = intArrayOf(0, 0, 0x010100c4, 0, 0x010100d0, 0, 0, 0),
        attrSize: Int = 20, attrStart: Int = 20, strippedKeys: Boolean = false
    ): ByteArray {
        // Obfuscated keys, literal-name decoys and an unrelated namespace; no production spec feeds this fixture.
        val strings = listOf("http://schemas.android.com/apk/res/android", "LinearLayout",
            if (strippedKeys) "" else "o", "id", if (strippedKeys) "" else "x", "orientation", "urn:not-android", "raw")
        fun buffer(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        fun chunk(kind: Int, header: Int, n: Int): ByteBuffer = buffer(n).apply {
            putShort(kind.toShort()); putShort(header.toShort()); putInt(n)
        }
        val encoded = strings.map { text ->
            val bytes = text.toByteArray(if (utf8) Charsets.UTF_8 else Charsets.UTF_16LE)
            check(text.length < 128 && bytes.size < 128)
            if (utf8) byteArrayOf(text.length.toByte(), bytes.size.toByte()) + bytes + byteArrayOf(0)
            else buffer(2).putShort(text.length.toShort()).array() + bytes + byteArrayOf(0, 0)
        }
        val start = 28 + strings.size * 4
        val poolSize = (start + encoded.sumOf { it.size } + 3) and -4
        val pool = chunk(1, 28, poolSize)
        pool.putInt(strings.size); pool.putInt(0); pool.putInt(if (utf8) 256 else 0)
        pool.putInt(start); pool.putInt(0)
        var offset = 0
        for (text in encoded) { pool.putInt(offset); offset += text.size }
        for (text in encoded) pool.put(text)
        val chunks = mutableListOf(pool.array())
        resourceIds?.let { ids ->
            chunks += chunk(0x180, 8, 8 + ids.size * 4).apply { ids.forEach { putInt(it) } }.array()
        }
        fun node(kind: Int, n: Int) = chunk(kind, 16, n).apply { putInt(1); putInt(-1) }
        chunks += node(0x100, 24).apply { putInt(-1); putInt(0) }.array()
        val element = node(0x102, 16 + attrStart + attrs.size * attrSize)
        element.putInt(-1); element.putInt(1)
        element.putShort(attrStart.toShort()); element.putShort(attrSize.toShort()); element.putShort(attrs.size.toShort())
        repeat(3) { element.putShort(0.toShort()) }
        attrs.forEachIndexed { index, attr ->
            element.position(16 + attrStart + index * attrSize)
            element.putInt(attr.ns); element.putInt(attr.name); element.putInt(attr.rawValue)
            element.putShort(attr.valueSize.toShort()); element.put(attr.reserved.toByte()); element.put(attr.type.toByte()); element.putInt(attr.value)
        }
        chunks += element.array()
        chunks += node(0x103, 24).apply { putInt(-1); putInt(1) }.array()
        chunks += node(0x101, 24).apply { putInt(-1); putInt(0) }.array()
        return chunk(3, 8, 8 + chunks.sumOf { it.size }).apply { chunks.forEach { put(it) } }.array()
    }
    private fun xmlChunk(raw: ByteArray, kind: Int): Int {
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        var at = b.getShort(2).toInt() and 65535
        while (at < raw.size) {
            if ((b.getShort(at).toInt() and 65535) == kind) return at
            at += b.getInt(at + 4)
        }
        error("Missing synthetic XML chunk")
    }
    private fun mutateXml(raw: ByteArray, edit: (ByteBuffer) -> Unit): ByteArray = raw.copyOf().also {
        edit(ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN))
    }
    private fun hash(path: Path): String {
        val d = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input -> val buf = ByteArray(1024 * 1024); while (true) { val n = input.read(buf); if (n < 0) break; d.update(buf, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
    @Test fun binaryXmlUsesResourceMapDespiteObfuscatedNamesAndAttributeOrder() {
        val attrs = listOf(XmlAttr(3, 0x01, 0x7f0a0042), XmlAttr(2, 0x10, 1),
            XmlAttr(4, 0x01, 0x7f0a0041, rawValue = 7), XmlAttr(5, 0x10, 0))
        for (utf8 in listOf(true, false)) for (order in listOf(attrs, attrs.reversed())) {
            val root = xml(syntheticXml(order, utf8 = utf8, attrSize = 24, attrStart = 24)).single()
            assertEquals("LinearLayout", root.name); assertEquals(-1, root.parent)
            assertEquals(mapOf("id" to 0x7f0a0041, "orientation" to 1), root.attrs)
        }
        val changed = xml(syntheticXml(listOf(XmlAttr(4, 0x01, 0x7f0a0043), XmlAttr(2, 0x11, 0)))).single()
        assertEquals(mapOf("id" to 0x7f0a0043, "orientation" to 0), changed.attrs)
    }
    @Test fun binaryXmlAllowsOnlyExactFrameworkMapWhenNamesAndNamespacesAreStripped() {
        val id = XmlAttr(4, 0x01, 0x7f0a0041, ns = -1)
        val orientation = XmlAttr(2, 0x10, 1, ns = -1)
        for (utf8 in listOf(true, false)) {
            val parsed = xml(syntheticXml(listOf(id, orientation), utf8 = utf8, strippedKeys = true)).single()
            assertEquals(mapOf("id" to 0x7f0a0041, "orientation" to 1), parsed.attrs)
        }
        // A missing namespace alone is not permission to interpret arbitrary named attributes.
        assertThrows(IllegalStateException::class.java) { xml(syntheticXml(listOf(id))) }
        assertThrows(IllegalStateException::class.java) {
            xml(syntheticXml(listOf(id.copy(ns = 6)), strippedKeys = true))
        }
        assertThrows(IllegalStateException::class.java) {
            xml(syntheticXml(listOf(id.copy(type = 0x10)), strippedKeys = true))
        }
        assertThrows(IllegalStateException::class.java) {
            xml(syntheticXml(listOf(id, id), strippedKeys = true))
        }
        assertTrue(xml(syntheticXml(listOf(id, orientation), resourceIds = null, strippedKeys = true)).single().attrs.isEmpty())
        assertTrue(xml(syntheticXml(listOf(id, orientation),
            resourceIds = intArrayOf(0, 0, 0x7f010001, 0, 0x7f010002, 0, 0, 0), strippedKeys = true)).single().attrs.isEmpty())
    }
    @Test fun binaryXmlNeverGuessesAnchorsFromLiteralNamesOrMissingResourceIds() {
        val attrs = listOf(XmlAttr(4, 0x01, 0x7f0a0041), XmlAttr(2, 0x10, 1),
            XmlAttr(3, 0x01, 0x7f0a0042), XmlAttr(5, 0x10, 0, ns = 6))
        val maps = listOf<IntArray?>(null, intArrayOf(0, 0),
            intArrayOf(0, 0, 0x7f010001, 0, 0x7f010002, 0, 0, 0))
        for (resources in maps) assertTrue(xml(syntheticXml(attrs, resourceIds = resources)).single().attrs.isEmpty())
    }
    @Test fun binaryXmlRejectsWrongNamespacesTypesAndDuplicateAnchors() {
        val id = XmlAttr(4, 0x01, 0x7f0a0041); val orientation = XmlAttr(2, 0x10, 1)
        val invalid = listOf(id.copy(type = 0x03, value = 7), id.copy(type = 0x10), id.copy(type = 0x02),
            orientation.copy(type = 0x01), orientation.copy(type = 0x12), orientation.copy(type = 0x03, value = 7),
            id.copy(ns = -1), id.copy(ns = 6), orientation.copy(ns = -1), orientation.copy(ns = 6),
            id.copy(valueSize = 4), orientation.copy(reserved = 1))
        for (attr in invalid) assertThrows(IllegalStateException::class.java) { xml(syntheticXml(listOf(attr))) }
        for (attr in listOf(id, orientation))
            assertThrows(IllegalStateException::class.java) { xml(syntheticXml(listOf(attr, attr))) }
    }
    @Test fun binaryXmlRejectsMalformedResourceMapAndAttributeBounds() {
        val raw = syntheticXml(listOf(XmlAttr(4, 0x01, 0x7f0a0041), XmlAttr(2, 0x10, 1)))
        val element = xmlChunk(raw, 0x102); val map = xmlChunk(raw, 0x180); val pool = xmlChunk(raw, 1)
        val invalid = listOf(
            raw.copyOf(7), raw.copyOf(raw.size - 1),
            mutateXml(raw) { it.putInt(4, raw.size - 1) },
            mutateXml(raw) { it.putShort(map + 2, 12.toShort()) },
            mutateXml(raw) { it.putInt(map + 4, it.getInt(map + 4) - 1) },
            mutateXml(raw) { it.putShort(element + 24, 19.toShort()) },
            mutateXml(raw) { it.putShort(element + 26, 19.toShort()) },
            mutateXml(raw) { it.putShort(element + 28, 3.toShort()) },
            mutateXml(raw) { it.putInt(element + 40, 99) },
            mutateXml(raw) { it.putInt(element + 36, 99) },
            mutateXml(raw) { it.putInt(element + 44, 99) },
            mutateXml(raw) { it.putInt(pool + 28, Int.MAX_VALUE) })
        for (bytes in invalid) assertThrows(IllegalStateException::class.java) { xml(bytes) }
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
