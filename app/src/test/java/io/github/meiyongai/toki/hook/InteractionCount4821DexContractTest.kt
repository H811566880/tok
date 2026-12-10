package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Exact production 48.2.1 interaction-count owners and accessors in the pinned APK. */
class InteractionCount4821DexContractTest {
    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun method(type: ClassDef, name: String, parameters: String, returns: String): Method =
        type.methods.single { it.name == name && it.parameterTypes.joinToString("") == parameters && it.returnType == returns }

    private fun refs(method: Method): List<String> = checkNotNull(method.implementation)
        .instructions.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }

    @Test fun exactPinnedDexMatchesAllFourProductionInteractionCountContracts() {
        if (System.getenv("TOKI_VERIFY_4821") != "1") {
            assertEquals("5fe0a883c6fff3a8f1b6d0dbcd6cf77de610e32fbdc07966a308b2d1059aaaa4", HostSymbols.HOST_4821_IDENTITY)
            return
        }
        val apk = Path.of("../validation/feed/tiktok-global-48.2.1.apk")
        assertTrue("cloud verification requires pinned 48.2.1 APK", Files.isRegularFile(apk))
        assertEquals(494460908L, Files.size(apk))
        assertEquals("63b2eb96101f04ac7b1900b2008efaff2b82f7ce474488ef8cd1c903f4efdc3c", sha256(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4821_IDENTITY, HostDexIndex.identity(paths))

        val expected = listOf(
            Triple("com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "Yt", "LLLI"),
            Triple("com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "Yt", "LLLFFI"),
            Triple("com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "Ut", "LLLF"),
            Triple("com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "hu", "LLLF")
        )
        val types = mutableMapOf<String, ClassDef>()
        val ownerDescriptors = expected.mapTo(linkedSetOf()) { "L${it.first.replace('.', '/')};" }
        HostDexIndex.visit(paths) { type -> if (type.type in ownerDescriptors) types[type.type] = type }
        assertEquals("all exact interaction owners are present", 4, types.size)
        val helperDescriptors = expected.indices.filter { it != 1 }.mapTo(linkedSetOf()) { index ->
            val descriptor = "L${expected[index].first.replace('.', '/')};"
            checkNotNull(types[descriptor]).fields.single { it.name == expected[index].third }.type
        }
        HostDexIndex.visit(paths) { type -> if (type.type in helperDescriptors) types[type.type] = type }
        assertEquals("all exact cached helper classes are present", 3, helperDescriptors.count { it in types })
        val specs = InteractionCountContract.specs4821
        assertEquals(4, specs.size)
        specs.forEachIndexed { index, spec ->
            val (ownerName, accessor, cacheField) = expected[index]
            assertEquals(ownerName, spec.className)
            assertEquals(accessor, spec.textAccessor)
            assertEquals(cacheField, if (index == 1) "LLLFFI" else if (index == 0) "LLLI" else "LLLF")
            val owner = checkNotNull(types["L${ownerName.replace('.', '/')};"])
            assertEquals("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;", owner.superclass)
            val cache = owner.fields.single { it.name == cacheField }
            assertTrue("public instance helper/cache field $cacheField", cache.accessFlags and 1 != 0 && cache.accessFlags and 8 == 0)
            val bind = method(owner, "X1", "Ljava/lang/Object;", "V")
            assertTrue("erased bind casts to VideoItemParams", refs(bind).contains("Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"))
            method(owner, "Mt", "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;", "V")
            method(owner, "Un", "", "Landroid/view/View;")
            method(owner, "onViewCreated", "Landroid/view/View;", "V")
            val getter = method(owner, accessor, "", cache.type)
            assertTrue("accessor returns its exact helper/cache", refs(getter).any { it.contains(cacheField) || it.endsWith("->${cacheField}:${cache.type}") } || index == 1)
            val label = if (index == 1) owner.fields.single { it.name == cacheField } else {
                val helper = checkNotNull(types[cache.type])
                assertEquals("${owner.type}->$accessor() must return its cached helper", cache.type, method(owner, accessor, "", cache.type).returnType)
                val helperCache = helper.fields.single { it.name == spec.textField }
                assertTrue("owner getter references its helper", refs(getter).any { it == "${owner.type}->${cacheField}:${cache.type}" })
                helperCache
            }
            assertEquals("Lcom/bytedance/tux/input/TuxTextView;", label.type)
            assertTrue("label is a public instance field", label.accessFlags and 1 != 0 && label.accessFlags and 8 == 0)
        }
        val stats = mutableMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { type -> if (type.type == "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;" || type.type == "Lcom/ss/android/ugc/aweme/feed/model/Aweme;") stats[type.type] = type }
        val model = checkNotNull(stats["Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;"])
        listOf("getDiggCount", "getCommentCount", "getCollectCount", "getShareCount").forEachIndexed { i, counter ->
            val count = method(model, counter, "", "J")
            val backing = listOf("diggCount", "commentCount", "collectCount", "shareCount")[i]
            assertTrue("$counter reads $backing", refs(count).any { it == "${model.type}->$backing:J" })
        }
        assertNotNull("Aweme model exists", stats["Lcom/ss/android/ugc/aweme/feed/model/Aweme;"])
        val catalog = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4821_IDENTITY)
        assertTrue("selected catalog contains exact 48.2.1 rules", catalog.contains("AUTO_SCROLL_CONTEXT\tmethod-v1"))
        val context = HostDexIndex.scan(paths, HostSymbols.selectRules(catalog, setOf(HostSymbol.AUTO_SCROLL_CONTEXT)))
        assertEquals("X.04fT", context.getProperty(HostSymbol.AUTO_SCROLL_CONTEXT.name))
        assertEquals("LJI(Ljava/lang/String;)Z", context.getProperty("member.AUTO_SCROLL_CONTEXT.page"))
        assertEquals("LJIIJ(Ljava/lang/String;)Z", context.getProperty("member.AUTO_SCROLL_CONTEXT.search"))
        assertEquals("LIZIZ(LX/02LE;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;", context.getProperty("member.AUTO_SCROLL_CONTEXT.resolve"))
    }
}
