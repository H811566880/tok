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
            Triple("com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "Yt", "LJFF"),
            Triple("com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "Yt", ""),
            Triple("com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "Ut", "LJI"),
            Triple("com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "hu", "LJI")
        )
        val types = mutableMapOf<String, ClassDef>()
        val ownerDescriptors = expected.mapTo(linkedSetOf()) { "L${it.first.replace('.', '/')};" }
        HostDexIndex.visit(paths) { type -> if (type.type in ownerDescriptors) types[type.type] = type }
        assertEquals("all exact interaction owners are present", 4, types.size)
        val specs = InteractionCountContract.specs4821
        assertEquals(4, specs.size)
        specs.forEachIndexed { index, spec ->
            val (ownerName, accessor, cacheField) = expected[index]
            assertEquals(ownerName, spec.className)
            assertEquals(accessor, spec.textAccessor)
            assertEquals(cacheField, spec.textField ?: "")
            val owner = checkNotNull(types["L${ownerName.replace('.', '/')};"])
            assertEquals("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;", owner.superclass)
            val cache = cacheField.takeIf { it.isNotEmpty() }?.let { field -> owner.fields.single { it.name == field } }
            if (cache != null) assertTrue("public instance helper/cache field $cacheField", cache.accessFlags and 1 != 0 && cache.accessFlags and 8 == 0)
            val bind = method(owner, "X1", "Ljava/lang/Object;", "V")
            assertNotNull("erased bind implementation exists", bind.implementation)
            method(owner, "onViewCreated", "Landroid/view/View;", "V")
            val getter = method(owner, accessor, "", "Lcom/bytedance/tux/input/TuxTextView;")
            assertNotNull("${owner.type} accessor is implemented", getter.implementation)
            if (cache != null) assertTrue("accessor references the configured field", refs(getter).any { it.contains("->$cacheField:") })
        }
        val catalog = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4821_IDENTITY)
        assertTrue("selected catalog contains exact 48.2.1 rules", catalog.contains("AUTO_SCROLL_CONTEXT\tmethod-v1"))
        val context = HostDexIndex.scan(paths, HostSymbols.selectRules(catalog, setOf(HostSymbol.AUTO_SCROLL_CONTEXT)))
        assertEquals("X.04fT", context.getProperty(HostSymbol.AUTO_SCROLL_CONTEXT.name))
        assertEquals("LJI(Ljava/lang/String;)Z", context.getProperty("member.AUTO_SCROLL_CONTEXT.page"))
        assertEquals("LJIIJ(Ljava/lang/String;)Z", context.getProperty("member.AUTO_SCROLL_CONTEXT.search"))
        assertEquals("LIZIZ(LX/02LE;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;", context.getProperty("member.AUTO_SCROLL_CONTEXT.resolve"))
    }
}
