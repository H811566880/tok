package io.github.meiyongai.toki.hook

import org.jf.dexlib2.Opcode
import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Exact 48.2.3 structural evidence for newly restored live, metadata and counter contracts. */
class FeatureCompatibility4823DexContractTest {
    @Test fun onlyPureFeedEffectsCanSuppressTheSlot() {
        fun hide(vararg values: Any?) = FeedEffectSlot.onlyEffects(values.toList(), 77) { it as? Int }
        assertTrue(hide(77))
        assertTrue(hide(77, 77))
        assertFalse(hide())
        assertFalse(hide(77, 10))
        assertFalse(hide(10))
        assertFalse(hide(null, 77))
        assertFalse(hide("试用特效"))
    }

    @Test fun metadataUsesExact4823ResourceRootsAndDexBoundFields() {
        val spec = PublishMetadataLayoutSpec.forAbi(HostSymbols.HOST_4823_IDENTITY,
            "tt", "d2", "Zn", "LLJLL", "LLJLILLLLZIIL", "LLLF")
        assertEquals(PublishMetadataLayoutSpec.EXACT_4823, spec)
        assertEquals(0x7f0a1a56, spec.caption)
        assertEquals(0x7f0a2047, spec.description)
        assertEquals(0x7f0a2ca3, spec.author)
        assertEquals(0x7f0a8875, spec.nickname)
        assertEquals(0x7f0a9424, spec.nativeTime)
        assertEquals("48.2.1 must not inherit 48.2.3 rules", PublishMetadataLayoutSpec.LEGACY,
            PublishMetadataLayoutSpec.forAbi(HostSymbols.HOST_4821_IDENTITY,
                "Mt", "X1", "Un", "LLJLL", "LLJLILLLLZIIL", "LLL"))
        for (identity in listOf(null, "unknown", HostSymbols.HOST_4813_IDENTITY, HostSymbols.HOST_4821_IDENTITY)) {
            assertEquals("4823 resource IDs require the complete pinned identity: $identity",
                PublishMetadataLayoutSpec.LEGACY, PublishMetadataLayoutSpec.forAbi(identity,
                    "tt", "d2", "Zn", "LLJLL", "LLJLILLLLZIIL", "LLLF"))
        }
    }

    @Test fun story4823ContractUsesExactFfbNodesFromTopAreaDex() {
        val expected = listOf(
            Triple(0x7f0a3cf1, "mxt", -1), Triple(0x7f0a2ea9, "k_0", 0),
            Triple(0x7f0a161b, "fo4", 0), Triple(0x7f0a45f8, "oma", 2),
            Triple(0x7f0a14e0, "ffl", 2), Triple(0x7f0a2f1e, "kc6", 4),
            Triple(0x7f0a6fff, "wh4", 4), Triple(0x7f0a7000, "wh5", 4),
            Triple(0x7f0a6f21, "wb4", 2), Triple(0x7f0a6ee4, "w_g", 2),
            Triple(0x7f0a6ee5, "w_h", 2), Triple(0x7f0a6ed4, "w_1", 2),
            Triple(0x7f0a2eae, "k_5", 2), Triple(0x7f0a2ae4, "jjx", 0))
        assertEquals(expected, Story4813Contract.anchors4823.map { Triple(it.id, it.entry, it.parent) })
        assertEquals(1, Story4813Contract.anchors4823.single { it.id == 0x7f0a14e0 }.orientation)
        assertEquals(0, Story4813Contract.anchors4823.single { it.id == 0x7f0a6fff }.orientation)
        val owner = "Lcom/ss/android/ugc/aweme/story/feed/immersive/component/toparea/StoryImmersiveTopAreaComponent;"
        if (System.getenv("TOKI_VERIFY_4823") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.3.apk")
        assertTrue("requires exact pinned 48.2.3 APK", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4823_IDENTITY, HostDexIndex.identity(paths))
        val found = mutableListOf<ClassDef>()
        HostDexIndex.visit(paths) { if (it.type == owner) found += it }
        val component = found.single()
        val bind = component.methods.single { it.name == "bt" && it.parameterTypes.size == 1 }
        val refs = bind.implementation!!.instructions.mapNotNull {
            (it as? org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction)?.narrowLiteral?.toInt()
        }.toSet()
        val dexIds = setOf(0x7f0a45f8, 0x7f0a2f1e, 0x7f0a6fff, 0x7f0a7000,
            0x7f0a6ee4, 0x7f0a6f21, 0x7f0a6ee5, 0x7f0a6ed4, 0x7f0a2ae4)
        assertTrue("all 48.2.3 top-area lookup IDs must be read from the exact owner container",
            dexIds.all { it in refs })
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
        val slot = "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;"
        val maker = "Lcom/ss/android/ugc/tiktok/anchor/StickerAnchorMaker;"
        val params = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"
        val video = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
        val anchor = "Lcom/ss/android/ugc/aweme/feed/model/AnchorCommonStruct;"
        val names = setOf(slot, maker, params, video, anchor, "LX/0971;",
            "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;",
            "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;",
            "Lcom/ss/android/ugc/aweme/main/assems/mainfragment/BottomTabAssemBase;",
            "Lcom/ss/android/ugc/aweme/ui/feed/cell/BaseSimpleFeedViewCell;",
            "Lcom/ss/android/ugc/aweme/ui/feed/cell/FeedPhotosViewHolder;",
            "Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewCell;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagAssem;",
            "LX/0NCY;", "LX/0NDD;", "LX/0DWB;", "LX/0DYe;"
        )
        val found = mutableMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { if (it.type in names) found[it.type] = it }
        assertTrue("all host owners must exist", found.keys.containsAll(names))
        fun method(owner: String, name: String, signature: String): Method = checkNotNull(found[owner]).methods.single {
            it.name == name && "(${it.parameterTypes.joinToString("")})${it.returnType}" == signature
        }
        method(slot, "mt", "($params)Z")
        method(slot, "ek", "(Ljava/lang/Object;)Z")
        method(params, "getAweme", "()$video")
        method(video, "getAnchors", "()Ljava/util/List;")
        method(anchor, "getType", "()I")
        method("LX/0971;", "getTYPE", "()I")
        fun refs(m: Method) = m.implementation!!.instructions.mapNotNull {
            (it as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString()
        }
        assertTrue(refs(method(slot, "w3", "()Ljava/lang/String;")).contains("${video}->getAnchors()Ljava/util/List;"))
        assertTrue(refs(method(maker, "LJJJZ", "($video)Z")).contains("LX/0971;->PROP:LX/0971;"))
        val detailBase = checkNotNull(found["LX/0NCY;"])
        val detailOwner = checkNotNull(found["LX/0NDD;"])
        assertEquals("LX/0NCY;", detailOwner.superclass)
        assertEquals("Lcom/bytedance/tux/input/TuxTextView;",
            detailBase.fields.single { it.name == EffectVideoTagContract.LABEL_FIELD }.type)
        assertEquals("Landroid/view/View;",
            detailBase.fields.single { it.name == EffectVideoTagContract.CONTAINER_FIELD }.type)
        val detailRender = method("LX/0NDD;", EffectVideoTagContract.RENDER_METHOD,
            "(Lcom/ss/android/ugc/aweme/feed/model/Aweme;IZLandroid/os/Bundle;)V")
        assertTrue("the detail renderer must gate this label on the pinned VideoTag.EFFECT enum",
            detailRender.implementation!!.instructions.any { instruction ->
                (instruction as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString() ==
                    "Lcom/ss/android/ugc/aweme/feed/model/VideoTag;->EFFECT:Lcom/ss/android/ugc/aweme/feed/model/VideoTag;"
            })
        val effectOwner = "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagAssem;"
        val effectCreate = method(effectOwner, "onViewCreated", "(Landroid/view/View;)V")
        assertEquals(0x7f0a2c97, EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID)
        assertTrue("48.2.3 effect component resolves its exact feed TagLayout ID",
            literals(effectCreate).contains(0x7f0a2c97L))
        assertTrue("48.2.3 effect component stores that TagLayout owner field",
            effectCreate.implementation!!.instructions.any { instruction ->
                (instruction as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString() ==
                    "$effectOwner->LLJZIJLIL:Lcom/ss/android/ugc/aweme/base/ui/TagLayout;"
            })
        val live = "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;"
        assertEquals("Landroid/view/View;", method(live, "s2", "(Landroid/content/Context;)Landroid/view/View;").returnType)
        assertEquals("V", method(live, "LJIIL", "(Z)V").returnType)
        method("LX/0DWB;", "LIZLLL", "(Lcom/ss/android/ugc/aweme/ui/layout/FeedContentLayoutInfo;IIIIIILX/0DYa;)LX/0DYe;")
        method("LX/0DYe;", "<init>", "(Landroid/widget/ImageView\$ScaleType;FIILandroid/graphics/Rect;FFILjava/lang/String;LX/0DYe;Ljava/util/Map;Ljava/lang/Float;FF)V")
        val bottom = "Lcom/ss/android/ugc/aweme/main/assems/mainfragment/BottomTabAssemBase;"
        val bottomView = method(bottom, "Ts", "()Landroid/view/ViewGroup;")
        assertTrue("48.2.3 bottom view selector must return its exact backing container",
            bottomView.implementation!!.instructions.any { (it as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString() == "$bottom->LLJJIJI:Landroid/view/ViewGroup;" })
        val videoCell = "Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewCell;"
        val photoCell = "Lcom/ss/android/ugc/aweme/ui/feed/cell/BaseSimpleFeedViewCell;"
        val photoHolder = "Lcom/ss/android/ugc/aweme/ui/feed/cell/FeedPhotosViewHolder;"
        assertEquals("photo cell must retain the hooked video-cell superclass", videoCell, found[photoCell]!!.superclass)
        assertEquals("gallery holder must inherit the photo cell bind path", photoCell, found[photoHolder]!!.superclass)
        val photoBind = method(photoCell, "LJFF", "(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)V")
        assertTrue("photo bind must delegate into the exact VideoViewCell callback intercepted by metadata",
            photoBind.implementation!!.instructions.any { instruction ->
                (instruction.opcode == Opcode.INVOKE_SUPER || instruction.opcode == Opcode.INVOKE_SUPER_RANGE) &&
                    (instruction as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString() ==
                    "$videoCell->LJFF(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)V"
            })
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
        assertEquals("Landroid/view/View;", metadataAuthor.fields.single { it.name == "LLLF" }.type)
        val authorCreate = method(authorOwner, "onViewCreated", "(Landroid/view/View;)V")
        val instructions = authorCreate.implementation!!.instructions.toList()
        val stripStore = instructions.indexOfFirst { instruction ->
            instruction.opcode == Opcode.IPUT_OBJECT &&
                (instruction as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString() ==
                    "$authorOwner->LLLF:Landroid/view/View;"
        }
        assertTrue("author strip binding must exist", stripStore >= 3)
        assertEquals("the LLLF field is bound to the exact strip ID", 0x7f0a6fd2L,
            (instructions[stripStore - 3] as org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction).narrowLiteral.toLong())
    }
}
