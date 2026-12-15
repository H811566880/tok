package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Static pinned APK evidence, separate from runtime-window tests. Never executes host code. */
class Story4813ApkContractTest {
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
                        else -> if (attrNs == null && string(nameIndex) == "layout") {
                            check(type == 0x01); "layout"
                        } else null
                    }
                    if (key != null) {
                        // The pinned APK strips both spelling and namespace, but keeps
                        // the exact framework resource-map ID. Do not accept named or foreign-namespace fallbacks.
                        val strippedFramework = attrNs == null && string(nameIndex).isEmpty()
                        check((if (key == "layout") attrNs == null else attrNs == "http://schemas.android.com/apk/res/android" || strippedFramework) && key !in attrs)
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
    private val owner = "Lcom/ss/android/ugc/aweme/story/feed/immersive/component/toparea/StoryImmersiveTopAreaComponent;"
    private val compete = "Lcom/ss/android/ugc/aweme/story/feed/immersive/component/competition/biz/standard/CompeteContainer;"
    private val reused = "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;"
    private val view = "Landroid/view/View;"
    private val apk = Path.of("../validation/feed/tiktok-global-48.1.3.apk")
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
    private fun sample() {
        assertEquals("Full Story evidence is mandatory in the full verification run", "1", System.getenv("TOKI_VERIFY_4813"))
        assertTrue(Files.isRegularFile(apk)); assertEquals(491783073L, Files.size(apk))
        val h = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(apk).use { input ->
            val b = ByteArray(1024 * 1024)
            while (true) { val n = input.read(b); if (n < 0) break; h.update(b, 0, n) }
        }
        assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10",
            h.digest().joinToString("") { "%02x".format(it) })
        assertEquals("ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32",
            HostDexIndex.identity(listOf(apk.toAbsolutePath().toString())))
    }
    private fun entry(z: ZipFile, path: String, expected: String): ByteArray {
        val bytes = z.getInputStream(checkNotNull(z.getEntry(path))).use { it.readBytes() }
        assertEquals("exact binary evidence " + path, expected, digest(bytes)); return bytes
    }
    private fun anchor(nodes: List<Node>, id: Int, type: String, parent: Int): Int {
        val matches = nodes.withIndex().filter { it.value.attrs["id"] == id }
        assertEquals("unique exact anchor " + id.toString(16), 1, matches.size)
        val row = matches.single(); assertEquals(type, row.value.name); assertEquals(parent, row.value.parent)
        return row.index
    }
    @Test fun actualNormalTopIncludeContainsProgressAndAuthorInOneLocalTree() {
        if (System.getenv("TOKI_VERIFY_4813") != "1") return
        sample()
        ZipFile(apk.toFile()).use { z ->
            val panel = xml(entry(z, "res/b/f0w.xml", "ff86fba631b1ac012ffa67fe86eac95e07b64870f5135c65b42b2459fc6d975c"))
            assertEquals("com.ss.android.ugc.aweme.story.feed.immersive.panel.ui.ImmersiveGestureMonitor", panel[0].name)
            val included = panel.single { it.attrs["id"] == 0x7f0a3d23 }
            assertEquals("include", included.name); assertEquals(0x7f0d1fdd, included.attrs["layout"])
            entry(z, "resources.arsc", "0ab9da4b644ead17e1d9eb2861f48e2348aadd699c3e1bd7769e58423a5ee2b9")
            val nodes = xml(entry(z, "res/b/f21.xml", "d81d834be36da0665804bdb753b30292db9a274d4ba9aabd4adcd84d21fe2a3a"))
            assertEquals("androidx.constraintlayout.widget.ConstraintLayout", nodes[0].name)
            anchor(nodes, 0x7f0a2ed3, "FrameLayout", 0)
            val author = anchor(nodes, 0x7f0a1636, "androidx.constraintlayout.widget.ConstraintLayout", 0)
            anchor(nodes, 0x7f0a4638, "FrameLayout", author)
            val center = anchor(nodes, 0x7f0a14f3, "LinearLayout", author)
            assertEquals(1, nodes[center].attrs["orientation"])
            anchor(nodes, 0x7f0a2f4b, "FrameLayout", center)
            val row = anchor(nodes, 0x7f0a7039, "LinearLayout", center)
            assertEquals(0, nodes[row].attrs["orientation"])
            anchor(nodes, 0x7f0a703a, "FrameLayout", center)
            anchor(nodes, 0x7f0a2ed8, "FrameLayout", author)
            anchor(nodes, 0x7f0a2b0e, "FrameLayout", 0)
            for (legacy in listOf(0x7f0a3d87, 0x7f0a2f35, 0x7f0a1553))
                assertTrue(nodes.none { it.attrs["id"] == legacy })
        }
    }
    @Test fun exact4821StoryTopAreaMatchesItsOwnFfbTree() {
        if (System.getenv("TOKI_VERIFY_4821") != "1") return
        val sample = Path.of("../validation/feed/tiktok-global-48.2.1.apk")
        assertEquals(HostSymbols.HOST_4821_IDENTITY, HostDexIndex.identity(listOf(sample.toAbsolutePath().toString())))
        ZipFile(sample.toFile()).use { z ->
            val arsc = entry(z, "resources.arsc", "8f217d95c9ea9330f17f34a13c9fb8310f86a02f8a827279ba73dda71b57aefb")
            val panel = xml(entry(z, "res/b/fe8.xml", "6b76ac3b17c05f28f7cc8a615af9d1078c968c211e5198d0ca19a1dd39576ed1"))
            val tree = xml(entry(z, "res/b/ffb.xml", "082dccd06faa8c3c9ebc6c9092ee1e0bb3e35ae1ab016c688cc450d7cd5209af"))
            val spec = Story4813Contract.anchors4821
            val include = panel.single { it.name == "include" && it.attrs["id"] == spec.first().id }
            assertEquals("res/b/ffb.xml", resource(arsc, checkNotNull(include.attrs["layout"])).single().value)
            assertEquals(spec.size, tree.size)
            spec.forEachIndexed { index, node ->
                assertEquals(setOf(Resource("com.zhiliaoapp.musically:id/${node.entry}", null)), resource(arsc, node.id))
                if (index != 0) assertEquals(node.id, tree[index].attrs["id"])
                assertEquals(node.parent, tree[index].parent)
                node.orientation?.let { assertEquals(it, tree[index].attrs["orientation"]) }
            }
        }
    }

    @Test fun exact4823StoryTopAreaMatchesPinnedFfbXmlAndDexNames() {
        if (System.getenv("TOKI_VERIFY_4823") != "1") {
            val expected = Story4813Contract.anchors4823
            assertEquals("mxt", expected.first().entry)
            assertEquals(0x7f0a3cf1, expected.first().id)
            return
        }
        verifySharedFfbLayout("48.2.3", HostSymbols.HOST_4823_IDENTITY)
    }

    @Test fun exact4824StoryTopAreaMatchesPinnedFfbXmlAndDexNames() {
        if (System.getenv("TOKI_VERIFY_4824") != "1") return
        verifySharedFfbLayout("48.2.4", HostSymbols.HOST_4824_IDENTITY)
    }

    private fun verifySharedFfbLayout(version: String, identity: String) {
        val expected = Story4813Contract.anchors4823
        val sample = Path.of("../validation/feed/tiktok-global-$version.apk")
        assertTrue("requires exact pinned $version APK", Files.isRegularFile(sample))
        val paths = listOf(sample.toAbsolutePath().toString())
        assertEquals(identity, HostDexIndex.identity(paths))
        ZipFile(sample.toFile()).use { z ->
            val arsc = entry(z, "resources.arsc", "b8d6b2eb072c385fb1bb13c2ca140fd5a2ec7de377cc0f7fc08efcc6c10f9830")
            for (node in expected) assertEquals("$version Story id ${node.id.toString(16)}",
                setOf(Resource("com.zhiliaoapp.musically:id/${node.entry}", null)), resource(arsc, node.id))
            assertEquals(setOf(Resource("com.zhiliaoapp.musically:layout/fvv", "res/b/ffb.xml")),
                resource(arsc, 0x7f0d1f77))
            assertEquals(setOf(Resource("com.zhiliaoapp.musically:layout/fur", "res/b/fe8.xml")),
                resource(arsc, 0x7f0d1f4e))
            val parent = xml(entry(z, "res/b/fe8.xml", "762b317077133957f45c6ee3ce0173ab95e68ff147a8e821fd352a85967b8ba8"))
            val include = parent.single { it.name == "include" && it.attrs["layout"] == 0x7f0d1f77 }
            assertEquals("include carries the exact synthetic root used by the component", 0x7f0a3cf1, include.attrs["id"])
            val nodes = xml(entry(z, "res/b/ffb.xml", "adee7dfd487d614327ca1b879da9edbded41151c140f182781cf3ad4a3a7b6be"))
            assertEquals(expected.size, nodes.size)
            assertEquals("androidx.constraintlayout.widget.ConstraintLayout", nodes[0].name)
            assertNull(nodes[0].attrs["id"]) // The exact parent include supplies synthetic root mxt.
            expected.forEachIndexed { index, anchor ->
                val node = nodes[index]
                if (index > 0) assertEquals(anchor.id, node.attrs["id"])
                val kind = when (anchor.kind) {
                    Story4813Contract.Kind.CONSTRAINT -> "androidx.constraintlayout.widget.ConstraintLayout"
                    Story4813Contract.Kind.FRAME -> "FrameLayout"
                    Story4813Contract.Kind.LINEAR -> "LinearLayout"
                }
                assertEquals("ffb node ${anchor.entry}", kind, node.name)
                assertEquals("ffb parent ${anchor.entry}", anchor.parent, node.parent)
                anchor.orientation?.let { assertEquals("ffb orientation ${anchor.entry}", it, node.attrs["orientation"]) }
            }
        }
        val owner = "Lcom/ss/android/ugc/aweme/story/feed/immersive/component/toparea/StoryImmersiveTopAreaComponent;"
        val component = mutableListOf<org.jf.dexlib2.iface.ClassDef>()
        HostDexIndex.visit(paths) { if (it.type == owner) component += it }
        val bind = component.single().methods.single { it.name == "bt" && it.parameterTypes.size == 1 }
        val literals = bind.implementation!!.instructions.mapNotNull {
            (it as? NarrowLiteralInstruction)?.narrowLiteral?.toInt()
        }.toSet()
        val dexIds = setOf(0x7f0a45f8, 0x7f0a2f1e, 0x7f0a6fff, 0x7f0a7000,
            0x7f0a6ee4, 0x7f0a6f21, 0x7f0a6ee5, 0x7f0a6ed4, 0x7f0a2ae4)
        assertTrue("all DEX-owned top-area lookups must be tied to the pinned ffb tree",
            dexIds.all { it in literals })
    }

    @Test fun guideVariantIsNotTheNormalAuthorContractOrTheBottomProgressLayout() {
        if (System.getenv("TOKI_VERIFY_4813") != "1") return
        sample()
        ZipFile(apk.toFile()).use { z ->
            for (path in listOf("res/b/f0x.xml", "res/b/f0y.xml")) {
                val panel = xml(entry(z, path, "914049ce790d4334648667ff184424f6c3d12f41a0f2e82bf75c22868ac871e7"))
                val included = panel.single { it.attrs["id"] == 0x7f0a3d23 }
                assertEquals("include", included.name); assertEquals(0x7f0d1fd1, included.attrs["layout"])
            }
            val guide = xml(entry(z, "res/b/f1p.xml", "9ab15cc422591dfe6baa066c6bef822749af4083f6894deed0c9aebf96d790b3"))
            anchor(guide, 0x7f0a2ed3, "FrameLayout", 0)
            val author = anchor(guide, 0x7f0a1636, "androidx.constraintlayout.widget.ConstraintLayout", 0)
            anchor(guide, 0x7f0a2ed8, "FrameLayout", author)
            assertTrue(guide.none { it.attrs["id"] in listOf(0x7f0a4638, 0x7f0a14f3) })
            val bottom = xml(entry(z, "res/b/f28.xml", "25918719cc1ccdfb2760fc9440ba0626869b95fa121ef811c9ea12bf76a35171"))
            assertEquals(1, bottom.size); assertEquals("FrameLayout", bottom[0].name)
            assertEquals(0x7f0a6768, bottom[0].attrs["id"])
        }
    }
    @Test fun exactTopOwnerRetainsAllThreeConcreteLifecycleAndContainerGetter() {
        if (System.getenv("TOKI_VERIFY_4813") != "1") return
        sample()
        val found = mutableSetOf<String>()
        val bodies = mutableMapOf<String, List<Pair<String, String?>>>()
        val parent = mutableMapOf<String, String?>()
        HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { c ->
            if (c.type !in setOf(owner, compete, reused)) return@visit
            assertTrue(found.add(c.type)); parent[c.type] = c.superclass
            for (m in c.methods) {
                val signature = m.name + "(" + m.parameterTypes.joinToString("") + ")" + m.returnType
                if (c.type == reused && signature == "onViewCreated(" + view + ")V") {
                    // The abstract base declares this callback; the exact owner and parent below implement it.
                    assertEquals(0x400, m.accessFlags and (8 or 0x100 or 0x400))
                    assertTrue(m.accessFlags and 1 != 0)
                    assertNull(m.implementation)
                    continue
                }
                val required = if (c.type == reused) setOf("getContainerView()" + view)
                    else setOf("onViewCreated(" + view + ")V", "unBind()V", "onHostDestroy()V")
                if (signature !in required) continue
                assertEquals(0, m.accessFlags and (8 or 0x100 or 0x400))
                assertTrue(m.accessFlags and 1 != 0)
                val code = checkNotNull(m.implementation)
                assertTrue(code.instructions.any())
                bodies[c.type + "->" + signature] = code.instructions.map { i ->
                    i.opcode.toString() to ((i as? ReferenceInstruction)?.reference?.toString())
                }.toList()
            }
        }
        assertEquals(setOf(owner, compete, reused), found); assertEquals(compete, parent[owner])
        for (name in listOf("onViewCreated(" + view + ")V", "unBind()V", "onHostDestroy()V")) {
            val body = checkNotNull(bodies[owner + "->" + name])
            assertTrue("exact lifecycle delegates unchanged: " + name,
                body.any { it.first == "INVOKE_SUPER" && it.second == compete + "->" + name })
        }
        val get = checkNotNull(bodies[reused + "->getContainerView()" + view])
        assertTrue(get.any { it.first == "IGET_OBJECT" && it.second == reused + "->containerView:" + view })
    }
    private data class Resource(val name: String, val value: String?)
    private fun resource(raw: ByteArray, id: Int): Set<Resource> {
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        fun checkRange(at: Int, n: Int, end: Int = raw.size) { check(at >= 0 && n >= 0 && at <= end && n <= end - at) }
        fun u16(at: Int): Int { checkRange(at, 2); return b.getShort(at).toInt() and 65535 }
        fun i32(at: Int): Int { checkRange(at, 4); return b.getInt(at) }
        fun chunk(at: Int, end: Int): Triple<Int, Int, Int> {
            checkRange(at, 8, end); val h = u16(at + 2); val n = i32(at + 4)
            check(h >= 8 && n >= h && n <= end - at); return Triple(u16(at), h, n)
        }
        fun pool(at: Int): (Int) -> String {
            val c = chunk(at, raw.size); check(c.first == 1 && c.second >= 28)
            val count = i32(at + 8); val flags = i32(at + 16); val start = i32(at + 20)
            check(count >= 0 && count <= (c.third - c.second) / 4 && start in c.second..c.third)
            val end = at + c.third
            return { index ->
                check(index in 0 until count); val offset = i32(at + c.second + index * 4)
                check(offset >= 0 && offset < c.third - start); var cursor = at + start + offset
                fun len8(): Int {
                    checkRange(cursor, 1, end); val one = raw[cursor++].toInt() and 255
                    if (one and 128 == 0) return one
                    checkRange(cursor, 1, end); return ((one and 127) shl 8) or (raw[cursor++].toInt() and 255)
                }
                fun len16(): Int {
                    checkRange(cursor, 2, end); val one = u16(cursor); cursor += 2
                    if (one and 32768 == 0) return one
                    checkRange(cursor, 2, end); val two = u16(cursor); cursor += 2; return ((one and 32767) shl 16) or two
                }
                if (flags and 256 != 0) {
                    val chars = len8(); val size = len8(); checkRange(cursor, size + 1, end); check(raw[cursor + size].toInt() == 0)
                    String(raw, cursor, size, Charsets.UTF_8).also { check(it.length == chars) }
                } else {
                    val chars = len16(); check(chars >= 0 && chars <= (end - cursor - 2) / 2)
                    check(u16(cursor + chars * 2) == 0); String(raw, cursor, chars * 2, Charsets.UTF_16LE)
                }
            }
        }
        val table = chunk(0, raw.size); check(table.first == 2 && table.third == raw.size)
        var cursor = table.second; var global: ((Int) -> String)? = null
        val result = mutableSetOf<Resource>()
        while (cursor < raw.size) {
            val c = chunk(cursor, raw.size)
            if (c.first == 1) { check(global == null); global = pool(cursor) }
            if (c.first == 0x200) {
                check(c.second >= 284)
                val packageId = i32(cursor + 8)
                if (packageId == (id ushr 24)) {
                    val rawName = String(raw, cursor + 12, 256, Charsets.UTF_16LE)
                    val packageName = rawName.takeWhile { it != '\u0000' }
                    val types = pool(cursor + i32(cursor + 268)); val keys = pool(cursor + i32(cursor + 276))
                    val offset = if (c.second >= 288) i32(cursor + 284) else 0
                    var at = cursor + c.second
                    while (at < cursor + c.third) {
                        val type = chunk(at, cursor + c.third)
                        if (type.first == 0x201) {
                            val typeId = raw[at + 8].toInt() and 255
                            if (typeId + offset == (id ushr 16 and 255)) {
                                val flags = raw[at + 9].toInt() and 255; val count = i32(at + 12); val start = i32(at + 16)
                                check(count >= 0 && start in type.second..type.third)
                                val wanted = id and 65535
                                val relative = when {
                                    flags and 1 != 0 -> {
                                        checkRange(at + type.second, count * 4, at + start)
                                        var found = -1
                                        for (i in 0 until count) if (u16(at + type.second + i * 4) == wanted) {
                                            check(found == -1); found = u16(at + type.second + i * 4 + 2) * 4
                                        }
                                        found
                                    }
                                    wanted >= count -> -1
                                    flags and 2 != 0 -> {
                                        checkRange(at + type.second, count * 2, at + start)
                                        val value = u16(at + type.second + wanted * 2); if (value == 65535) -1 else value * 4
                                    }
                                    else -> { checkRange(at + type.second, count * 4, at + start); i32(at + type.second + wanted * 4) }
                                }
                                if (relative != -1) {
                                    check(relative >= 0 && relative < type.third - start)
                                    val entry = at + start + relative; checkRange(entry, 8, at + type.third)
                                    val size = u16(entry); val entryFlags = u16(entry + 2); check(size >= 8)
                                    check(entryFlags and 1 == 0) // exact required anchors are simple, not complex bags
                                    val key = keys(i32(entry + 4)); checkRange(entry, size + 8, at + type.third)
                                    val value = entry + size; check(u16(value) == 8)
                                    val dataType = raw[value + 3].toInt() and 255
                                    val text = if (dataType == 3) checkNotNull(global)(i32(value + 4)) else null
                                    result += Resource(packageName + ":" + types(typeId - 1) + "/" + key, text)
                                }
                            }
                        }
                        at += type.third
                    }
                    check(at == cursor + c.third)
                }
            }
            cursor += c.third
        }
        check(cursor == raw.size); assertTrue("required exact resource " + id.toString(16), result.isNotEmpty())
        return result
    }
    @Test fun productionDescriptorMatchesArscNamesAndDirectParentXmlRoles() {
        val expected = listOf(
            Triple(0x7f0a3d23, "lln", -1), Triple(0x7f0a2ed3, "ixm", 0),
            Triple(0x7f0a1636, "ebb", 0), Triple(0x7f0a4638, "nah", 2),
            Triple(0x7f0a14f3, "e3l", 2), Triple(0x7f0a2f4b, "j0v", 4),
            Triple(0x7f0a7039, "v66", 4), Triple(0x7f0a703a, "v67", 4),
            Triple(0x7f0a6f57, "v02", 2), Triple(0x7f0a6f1a, "uye", 2),
            Triple(0x7f0a6f1b, "uyf", 2), Triple(0x7f0a6f0a, "uxz", 2),
            Triple(0x7f0a2ed8, "ixr", 2), Triple(0x7f0a2b0e, "i8j", 0))
        assertEquals(expected, Story4813Contract.anchors.map { Triple(it.id, it.entry, it.parent) })
        assertEquals(0x7f0a3d23, Story4813Contract.ROOT_ID)
        assertEquals("com.zhiliaoapp.musically", Story4813Contract.HOST_PACKAGE)
        assertEquals("androidx.constraintlayout.widget.ConstraintLayout", Story4813Contract.CONSTRAINT_TYPE)
        if (System.getenv("TOKI_VERIFY_4813") != "1") return
        sample()
        ZipFile(apk.toFile()).use { z ->
            val arsc = entry(z, "resources.arsc", "0ab9da4b644ead17e1d9eb2861f48e2348aadd699c3e1bd7769e58423a5ee2b9")
            for ((id, name) in expected.map { it.first to it.second })
                assertEquals(setOf(Resource("com.zhiliaoapp.musically:id/" + name, null)), resource(arsc, id))
            for ((id, name, path) in listOf(
                Triple(0x7f0d1fdd, "fgy", "res/b/f21.xml"),
                Triple(0x7f0d1fd1, "fgm", "res/b/f1p.xml"),
                Triple(0x7f0d1fe4, "fh5", "res/b/f28.xml")))
                assertEquals(setOf(Resource("com.zhiliaoapp.musically:layout/" + name, path)), resource(arsc, id))
            val normal = xml(entry(z, "res/b/f21.xml", "d81d834be36da0665804bdb753b30292db9a274d4ba9aabd4adcd84d21fe2a3a"))
            val indices = expected.mapIndexed { index, item ->
                if (index == 0) 0 else normal.indices.single { normal[it].attrs["id"] == item.first }
            }
            for ((index, item) in Story4813Contract.anchors.withIndex()) {
                val n = normal[indices[index]]
                val type = when (item.kind) {
                    Story4813Contract.Kind.CONSTRAINT -> "androidx.constraintlayout.widget.ConstraintLayout"
                    Story4813Contract.Kind.FRAME -> "FrameLayout"
                    Story4813Contract.Kind.LINEAR -> "LinearLayout"
                }
                assertEquals(type, n.name)
                assertEquals(if (item.parent == -1) -1 else indices[item.parent], n.parent)
            }
        }
    }
    @Test fun exactProductionOrientationAndFrameKindsCannotBeMixed() {
        val anchors = Story4813Contract.anchors
        assertEquals(1, anchors.single { it.id == 0x7f0a14f3 }.orientation)
        assertEquals(0, anchors.single { it.id == 0x7f0a7039 }.orientation)
        assertTrue(anchors.filter { it.id !in listOf(0x7f0a14f3, 0x7f0a7039) }.all { it.orientation == null })
        assertEquals(setOf(0x7f0a3d23, 0x7f0a1636), anchors.filter { it.kind == Story4813Contract.Kind.CONSTRAINT }.map { it.id }.toSet())
        assertEquals(setOf(0x7f0a14f3, 0x7f0a7039), anchors.filter { it.kind == Story4813Contract.Kind.LINEAR }.map { it.id }.toSet())
    }
    @Test fun finiteResourceParserRejectsTruncatedHeaderAndWrongChunkSize() {
        val bad = listOf(ByteArray(0), ByteArray(7), ByteArray(8),
            ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putShort(2.toShort()).putShort(8.toShort()).putInt(9).array())
        for (raw in bad) assertThrows(IllegalStateException::class.java) { resource(raw, 0x7f0a3d23) }
    }
}
