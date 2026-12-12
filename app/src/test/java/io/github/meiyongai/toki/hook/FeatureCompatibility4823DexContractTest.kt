package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Exact 48.2.3 structural evidence for newly restored live, metadata and counter contracts. */
class FeatureCompatibility4823DexContractTest {
    @Test fun metadataUsesExact4823ResourceRootsAndDexBoundFields() {
        val spec = PublishMetadataLayoutSpec.forAbi("tt", "d2", "Zn", "LLJLL", "LLJLILLLLZIIL", "LLL")
        assertEquals(PublishMetadataLayoutSpec.EXACT_4823, spec)
        assertEquals(0x7f0a1a56, spec.caption)
        assertEquals(0x7f0a2047, spec.description)
        assertEquals(0x7f0a2ca3, spec.author)
        assertEquals(0x7f0a8875, spec.nickname)
        assertEquals(0x7f0a9424, spec.nativeTime)
        assertEquals("48.2.1 must not inherit 48.2.3 rules", PublishMetadataLayoutSpec.LEGACY,
            PublishMetadataLayoutSpec.forAbi("Mt", "X1", "Un", "LLJLL", "LLJLILLLLZIIL", "LLL"))
    }

    @Test fun pinned4823OwnersContainTheMethodsRequiredByIdentitySpecificAdapters() {
        if (System.getenv("TOKI_VERIFY_4823") != "1") {
            assertEquals("be98063665c74fa25769e553997061806778ea31a712c91d5906c83b83eefad1", HostSymbols.HOST_4823_IDENTITY)
            return
        }
        val apk = Path.of("../validation/feed/tiktok-global-48.2.3.apk")
        assertTrue("requires exact pinned 48.2.3 APK", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4823_IDENTITY, HostDexIndex.identity(paths))
        fun literals(method: Method): Set<Long> = method.implementation!!.instructions.mapNotNull {
            (it as? org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction)?.narrowLiteral?.toLong()
        }.toSet()
        val names = setOf(
            "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;",
            "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;",
            "Lcom/ss/android/ugc/aweme/main/assems/mainfragment/BottomTabAssemBase;",
            "LX/0DWB;", "LX/0DYe;"
        )
        val found = mutableMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { if (it.type in names) found[it.type] = it }
        assertTrue("all host owners must exist", found.keys.containsAll(names))
        fun method(owner: String, name: String, signature: String): Method = checkNotNull(found[owner]).methods.single {
            it.name == name && "(${it.parameterTypes.joinToString("")})${it.returnType}" == signature
        }
        val live = "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;"
        assertEquals("Landroid/view/View;", method(live, "s2", "(Landroid/content/Context;)Landroid/view/View;").returnType)
        assertEquals("V", method(live, "LJIIL", "(Z)V").returnType)
        method("LX/0DWB;", "LIZLLL", "(Lcom/ss/android/ugc/aweme/ui/layout/FeedContentLayoutInfo;IIIIIILX/0DYa;)LX/0DYe;")
        method("LX/0DYe;", "<init>", "(Landroid/widget/ImageView\$ScaleType;FIILandroid/graphics/Rect;FFILjava/lang/String;LX/0DYe;Ljava/util/Map;Ljava/lang/Float;FF)V")
        val bottom = "Lcom/ss/android/ugc/aweme/main/assems/mainfragment/BottomTabAssemBase;"
        val bottomView = method(bottom, "Ts", "()Landroid/view/ViewGroup;")
        assertTrue("48.2.3 bottom view selector must return its exact backing container",
            bottomView.implementation!!.instructions.any { (it as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString() == "$bottom->LLJJIJI:Landroid/view/ViewGroup;" })
        val descOwner = "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;"
        val authorOwner = "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;"
        assertEquals(setOf(2131560755L), literals(method(descOwner, "contentLayoutId", "()I")))
        assertEquals(setOf(2131560767L), literals(method(authorOwner, "contentLayoutId", "()I")))
        assertTrue("description root child must match the pinned bko.xml title view",
            literals(method(descOwner, "d2", "(Ljava/lang/Object;)V")).contains(2131370055L))
        assertTrue("author DEX must bind the exact timestamp and nickname views from bl0.xml",
            literals(method(authorOwner, "onViewCreated", "(Landroid/view/View;)V")).containsAll(setOf(2131399716L, 2131396725L)))
        for (owner in names.filter { it.contains("VideoDescAssem") || it.contains("VideoAuthorInfoRelationAssem") }) {
            method(owner, "d2", "(Ljava/lang/Object;)V")
            method(owner, "tt", "(Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;)V")
            method(owner, "Zn", "()Landroid/view/View;")
        }
        val counters = listOf(
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;" to "Nt",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;" to "Nt",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;" to "Lt",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;" to "au"
        )
        counters.forEach { (owner, accessor) ->
            method(owner, "d2", "(Ljava/lang/Object;)V")
            method(owner, "onViewCreated", "(Landroid/view/View;)V")
        }
        for ((owner, accessor) in counters) assertTrue(checkNotNull(found[owner]).methods.any { it.name == accessor })
        val metadataAuthor = checkNotNull(found["Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;"])
        assertEquals("Lcom/bytedance/tux/input/TuxTextView;", metadataAuthor.fields.single { it.name == "LLJLL" }.type)
        assertEquals("Lcom/bytedance/tux/input/TuxTextView;", metadataAuthor.fields.single { it.name == "LLJLILLLLZIIL" }.type)
        assertEquals("Landroid/view/View;", metadataAuthor.fields.single { it.name == "LLL" }.type)
    }
}
