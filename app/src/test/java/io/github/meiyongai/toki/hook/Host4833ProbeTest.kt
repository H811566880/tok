package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Read-only DEX inventory for the pinned musically 48.3.3 APK; never mutates host rules. */
class Host4833ProbeTest {
    @Test fun inventoryFeatureContracts() {
        if (System.getenv("TOKI_PROBE_HOST_4833") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.3.3.apk").toAbsolutePath()
        assertTrue("probe requires pinned TikTok 48.3.3 APK", Files.isRegularFile(apk))
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(apk))
            .joinToString("") { "%02x".format(it) }
        assertTrue("unexpected TikTok 48.3.3 APK digest", sha == "1440dacb5f574e5fa2a4d0010914e056543e2667395cad8978a662e0db8cf890")
        val paths = listOf(apk.toString())
        val required = setOf(
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;",
            "Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;",
            "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/FcpBottomTagContainerAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/VideoBottomDescLabelContainer;",
            "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/next/standardized/assem/FcpContainerAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/component/adaption/FeedCellAdaptionComponentV2;",
            "Lcom/ss/android/ugc/aweme/story/feed/immersive/component/toparea/StoryImmersiveTopAreaComponent;",
            "Lcom/ss/android/ugc/aweme/story/feed/immersive/component/competition/biz/standard/CompeteContainer;",
            "Lcom/ss/android/ugc/feed/platform/panel/adaption/ScreenAdaptionComponent;",
            "Lcom/ss/android/ugc/feed/platform/panel/adaption/impl/StoryDetailScreenAdaptionComponent;",
            "Lcom/ss/android/ugc/feed/platform/cell/component/adaption/StoryCellAdaptionComponentV2;",
            "Lcom/ss/android/ugc/aweme/screenadaption/adaptionparams/ScreenAdaptionResult;",
            "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;",
            "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
            "Lcom/ss/android/ugc/aweme/commentv2/actionbar/CommentPageActionBarAssem;",
            "Lcom/ss/android/ugc/aweme/comment/translation/TranslationCommentAssemVM;",
            "LX/067o;", "LX/067a;",
            "LX/07DN;", "LX/0L3n;", "LX/0B0H;", "LX/0GOz;", "LX/12nU;", "LX/0H2k;", "LX/0Doh;", "LX/0Ahk;",
            "LX/0UFq;", "LX/1D2r;", "LX/1D2y;", "LX/06ww;",
            "Lcom/ss/android/ugc/aweme/feed/controller/PlayerController;",
            "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;",
            "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;",
            "LX/02nb;", "LX/02ps;", "LX/02pr;", "LX/06qs;", "LX/09Dd;",
            "LX/06ad;", "LX/05v5;", "LX/05OD;",
            "Lcom/ss/android/ugc/aweme/feed/controller/I18nPlayerController;"
        )
        val exact = linkedMapOf<String, org.jf.dexlib2.iface.ClassDef>()
        HostDexIndex.visit(paths) { type -> if (type.type in required) exact[type.type] = type }
        val commentName = "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;"
        val comment = checkNotNull(exact[commentName])
        val commentBind = comment.methods.single {
            it.name == "c2" && it.parameterTypes.joinToString("") == "Ljava/lang/Object;" && it.returnType == "V"
        }
        val commentBindCode = checkNotNull(commentBind.implementation).instructions.toList()
        check(commentBindCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;" })
        check(commentBindCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;->getContentView()Landroid/view/View;" })
        check(comment.methods.none { it.name == "pu" })
        check(comment.fields.any { it.name == "LLLIIII" && it.type == "Lcom/bytedance/tux/input/TuxTextView;" })
        val route = comment.methods.single { it.name == "CU2" && it.parameterTypes.joinToString("") == "I" && it.returnType == "V" }
        val routeCode = checkNotNull(route.implementation).instructions.toList()
        check(routeCode.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == 2 })
        check(routeCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "$commentName->Cu(Landroid/view/View;Ljava/lang/String;)V" })
        val effectName = "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagAssem;"
        val effect = checkNotNull(exact[effectName])
        val layout = "Lcom/ss/android/ugc/aweme/base/ui/TagLayout;"
        check(effect.fields.any { it.name == "LLLFFI" && it.type == layout })
        val effectBind = effect.methods.single { it.name == "onViewCreated" && it.parameterTypes.joinToString("") == "Landroid/view/View;" }
        val effectCode = checkNotNull(effectBind.implementation).instructions.toList()
        check(effectCode.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == 2131373120 })
        check(effectCode.any { (it as? ReferenceInstruction)?.reference?.toString() == "$effectName->LLLFFI:$layout" })
        val effectRender = effect.methods.single {
            it.name == "uu" && it.parameterTypes.joinToString("") ==
                "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;" && it.returnType == "V"
        }
        check(checkNotNull(effectRender.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "$effectName->LLLFFI:$layout"
        })
        val detail = checkNotNull(exact["LX/1D2r;"])
        val detailBase = checkNotNull(exact["LX/1D2y;"])
        check(detail.superclass == "LX/1D2y;")
        check(detailBase.fields.any { it.name == "LLL" && it.type == "Lcom/bytedance/tux/input/TuxTextView;" })
        val detailRender = detail.methods.single {
            it.name == "K6" && it.parameterTypes.joinToString("") ==
                "Lcom/ss/android/ugc/aweme/feed/model/Aweme;IZLandroid/os/Bundle;" && it.returnType == "V"
        }
        check(checkNotNull(detailRender.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() ==
                "Lcom/ss/android/ugc/aweme/feed/model/VideoTag;->EFFECT:Lcom/ss/android/ugc/aweme/feed/model/VideoTag;"
        })
        val feed = checkNotNull(exact["LX/0UFq;"])
        val feedRender = feed.methods.single {
            it.name == "LJFF" && it.parameterTypes.joinToString("") ==
                "Lcom/ss/android/ugc/aweme/feed/model/Aweme;Landroid/view/View;IIIII" && it.returnType == "V"
        }
        check(feedRender.accessFlags and 0x8 != 0)
        val feedCode = checkNotNull(feedRender.implementation).instructions.toList()
        check(feedCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "Landroid/view/View;->setBackgroundResource(I)V" })
        check(feedCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "LX/0UFq;->LIZIZ(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z" })
        val author = checkNotNull(exact["Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;"])
        check(author.fields.any { it.name == "LLJZ" && it.type == "Lcom/bytedance/tux/input/TuxTextView;" })
        check(author.fields.any { it.name == "LLLI" && it.type == "Landroid/view/View;" })
        val authorCreate = author.methods.single { it.name == "onViewCreated" }
        val authorLiterals = checkNotNull(authorCreate.implementation).instructions.mapNotNull {
            (it as? NarrowLiteralInstruction)?.narrowLiteral
        }
        check(authorLiterals.containsAll(listOf(2131373132, 2131399617, 2131396661, 2131390368)))
        val desc = checkNotNull(exact["Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;"])
        val descCreate = desc.methods.single { it.name == "onViewCreated" }
        check(checkNotNull(descCreate.implementation).instructions.any {
            (it as? NarrowLiteralInstruction)?.narrowLiteral == 2131368515
        })
        val commentGate = checkNotNull(exact["LX/06ww;"]).methods.single {
            it.name == "LIZLLL" && it.parameterTypes.isEmpty() && it.returnType == "Z"
        }
        check(commentGate.accessFlags and 0x8 != 0)
        fun concrete(owner: String, name: String, params: String, result: String) =
            checkNotNull(exact[owner]).methods.single {
                it.name == name && it.parameterTypes.joinToString("") == params && it.returnType == result
            }
        val fcpName = "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/FcpBottomTagContainerAssem;"
        val fcpBind = concrete(fcpName, "Nt", "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;", "V")
        val fcpUpdate = concrete(fcpName, "c2", "Ljava/lang/Object;", "V")
        check(listOf(fcpBind, fcpUpdate).all { checkNotNull(it.implementation).instructions.count() == 1 })
        val bottomOwner = "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/VideoBottomDescLabelContainer;"
        check(checkNotNull(exact[bottomOwner]).superclass == "Lcom/ss/android/ugc/feed/platform/container/core/BaseContainer;")
        val bottomCreated = concrete(bottomOwner, "onViewCreated", "Landroid/view/View;", "V")
        val bottomBind = concrete(bottomOwner, "Mt", "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;", "V")
        val bottomPolicy = concrete(bottomOwner, "Oh", "LX/0Ahk;", "V")
        concrete(bottomOwner, "Kn", "", "Landroid/view/View;")
        check(checkNotNull(bottomCreated.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() ==
                "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;->getContainerView()Landroid/view/View;"
        })
        val bottomBindRefs = checkNotNull(bottomBind.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }
        check(bottomBindRefs.contains("LX/08Uu;->bq(LX/0AXD;)V"))
        check(bottomBindRefs.contains("Lcom/bytedance/assem/arch/reused/ReusedUIAssem;->getContainerView()Landroid/view/View;"))
        val bottomAddViews = checkNotNull(bottomPolicy.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }.count { it.startsWith("Landroid/view/ViewGroup;->addView(") }
        check(bottomAddViews == 5)
        val multiTagOwner = "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;"
        check(checkNotNull(exact[multiTagOwner]).superclass ==
            "Lcom/ss/android/ugc/aweme/fcpanchor/access/BaseFeedMultiTagAssem;")
        val multiTagCreated = concrete(multiTagOwner, "onViewCreated", "Landroid/view/View;", "V")
        concrete(multiTagOwner, "onDestroyView", "", "V")
        concrete(multiTagOwner, "unBind", "", "V")
        val multiTagLayout = concrete(multiTagOwner, "contentLayoutId", "", "I")
        check(checkNotNull(multiTagLayout.implementation).instructions.any {
            (it as? NarrowLiteralInstruction)?.narrowLiteral == 2131563404
        })
        check(checkNotNull(exact["LX/067a;"]).superclass == "Landroid/widget/LinearLayout;")
        check(checkNotNull(exact["LX/067o;"]).superclass == "LX/067h;")
        val multiTagCode = checkNotNull(multiTagCreated.implementation).instructions.toList()
        check(multiTagCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;->getContainerView()Landroid/view/View;" })
        check(multiTagCode.any { (it as? ReferenceInstruction)?.reference?.toString() ==
            "Landroid/view/ViewGroup;->addView(Landroid/view/View;)V" })
        check(listOf(2131373090, 2131373091).all { id ->
            multiTagCode.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == id }
        })
        val commentEntry = concrete("LX/0L3n;", "LJII",
            "Lcom/ss/android/ugc/aweme/feed/model/Aweme;", "Z")
        val commentExperiment = concrete("LX/0B0H;", "LIZIZ", "", "Z")
        val commentTranslation = concrete("LX/0B0H;", "LIZ", "", "Z")
        val commentPreload = concrete("LX/0L3n;", "LJIILIIL", "", "Z")
        check(listOf(commentEntry, commentExperiment, commentTranslation, commentPreload).all { it.accessFlags and 0x8 != 0 })
        check(checkNotNull(commentPreload.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "LX/0B0H;->LIZ()Z"
        })
        val nativeCommentGate = "LX/07DN;"
        val nativeButton = concrete(nativeCommentGate, "LIZJ", "", "Z")
        val nativeTranslation = concrete(nativeCommentGate, "LIZ", "Z", "Z")
        val nativePreload = concrete(nativeCommentGate, "LIZIZ", "", "Z")
        check(listOf(nativeButton, nativeTranslation, nativePreload).all {
            it.accessFlags and 0x8 != 0 && it.accessFlags and 0x10 != 0
        })
        val actionBar = "Lcom/ss/android/ugc/aweme/commentv2/actionbar/CommentPageActionBarAssem;"
        val actionBarCreate = concrete(actionBar, "onViewCreated", "Landroid/view/View;", "V")
        check(checkNotNull(actionBarCreate.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "$nativeCommentGate->LIZJ()Z"
        })
        val translationVm = "Lcom/ss/android/ugc/aweme/comment/translation/TranslationCommentAssemVM;"
        val vmBind = concrete(translationVm, "Nb3", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;", "V")
        check(checkNotNull(vmBind.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "$nativeCommentGate->LIZJ()Z"
        })
        val dmAuto = concrete("LX/0GOz;", "LJI", "", "Z")
        val dmAvailable = concrete("LX/12nU;", "LIZJ", "LX/0Doh;Z", "Z")
        val dmSelf = concrete("LX/0H2k;", "LJFF", "LX/0Doh;", "Z")
        check(dmAuto.accessFlags and 0x8 == 0)
        check(listOf(dmAvailable, dmSelf).all { it.accessFlags and 0x8 != 0 })
        check(checkNotNull(dmSelf.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "LX/0Doh;->isSelf(J)Z"
        })
        val perAweme = concrete("Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;",
            "LJJLIIIJILLIZJL", "Ljava/lang/String;", "Z")
        check(perAweme.accessFlags and 0x8 == 0)
        check(checkNotNull(perAweme.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "LX/06ww;->LJIJJ:LX/00Xs;"
        })
        val translationOwner = "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;"
        concrete(translationOwner, "LJJJ", "Lcom/ss/android/ugc/aweme/comment/model/Comment;", "Z")
        concrete(translationOwner, "LJJZZIII", "Lcom/ss/android/ugc/aweme/comment/model/Comment;LX/03na;", "Z")
        val dmOwner = "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;"
        val dmBind = concrete(dmOwner, "bu", "LX/12xn;Z", "V")
        concrete(dmOwner, "c2", "Ljava/lang/Object;", "V")
        concrete(dmOwner, "mq", "Ljava/lang/Object;Ljava/util/List;", "V")
        val dmRender = concrete(dmOwner, "tu", "LX/12xn;", "V")
        val dmTranslate = concrete(dmOwner, "Fu", "LX/12xn;", "V")
        check(checkNotNull(dmBind.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "$dmOwner->tu(LX/12xn;)V"
        })
        val renderRefs = checkNotNull(dmRender.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }
        check(renderRefs.containsAll(listOf("LX/12nU;->LIZJ(LX/0Doh;Z)Z",
            "LX/0GOz;->LJI()Z", "LX/0H2k;->LJFF(LX/0Doh;)Z", "$dmOwner->Fu(LX/12xn;)V")))
        check(checkNotNull(dmTranslate.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() ==
                "Lcom/ss/android/ugc/aweme/translation/viewmodel/IBizCompTranslationViewModel;->Nb3(LX/0vv9;)V"
        })
        val screenOwner = "Lcom/ss/android/ugc/feed/platform/panel/adaption/ScreenAdaptionComponent;"
        val adaptation = concrete(screenOwner, "adaptation", "", "V")
        check(adaptation.accessFlags and 0x8 == 0 && adaptation.accessFlags and 0x10 != 0)
        val screenResult = "Lcom/ss/android/ugc/aweme/screenadaption/adaptionparams/ScreenAdaptionResult;"
        concrete(screenResult, "<init>", "IIIIIILjava/lang/Integer;", "V")
        val adaptationRefs = checkNotNull(adaptation.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }
        check(adaptationRefs.contains("$screenResult-><init>(IIIIIILjava/lang/Integer;)V"))
        check(adaptationRefs.contains("$screenOwner->Wt($screenResult)V"))
        val storyDetail = "Lcom/ss/android/ugc/feed/platform/panel/adaption/impl/StoryDetailScreenAdaptionComponent;"
        check(checkNotNull(exact[storyDetail]).superclass == screenOwner)
        val storyWrite = concrete(storyDetail, "Wt", screenResult, "V")
        val storyWriteRefs = checkNotNull(storyWrite.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }
        check(storyWriteRefs.contains("$screenResult->getTopSpaceHeight()I"))
        check(storyWriteRefs.contains("$screenResult->getBottomSpaceHeight()I"))
        val storyCell = "Lcom/ss/android/ugc/feed/platform/cell/component/adaption/StoryCellAdaptionComponentV2;"
        check(checkNotNull(exact[storyCell]).superclass ==
            "Lcom/ss/android/ugc/feed/platform/cell/component/adaption/CellAdaptionComponentV2;")
        val storyViewport = concrete(storyCell, "Cb1",
            "Ljava/lang/String;Ljava/lang/Integer;Ljava/lang/Integer;[Landroid/view/View;", "V")
        check(checkNotNull(storyViewport.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "$screenResult->getContainerHeight()I"
        })
        val storyApply = concrete(storyCell, "uu",
            "Lcom/ss/android/ugc/aweme/videoadaption/adaptionparams/VideoAdaptionResult;Ljava/lang/String;", "V")
        check(checkNotNull(storyApply.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() ==
                "Lcom/ss/android/ugc/feed/platform/cell/component/adaption/CellAdaptionComponentV2;->uu(Lcom/ss/android/ugc/aweme/videoadaption/adaptionparams/VideoAdaptionResult;Ljava/lang/String;)V"
        })
        val auto = "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;"
        concrete(auto, "co2", "", "LX/09Dd;")
        concrete(auto, "gP", "ZZ", "V")
        concrete(auto, "iT1", "Ljava/lang/String;Z", "V")
        check(checkNotNull(exact["LX/09Dd;"]).fields.any { it.name == "AUTO_SCROLL_STATE_STOP" })
        val key = concrete("LX/02nb;", "LIZ", "Ljava/lang/Class;", "LX/02ps;")
        val assemble = concrete("LX/06qs;", "LJIIJJI", "Landroidx/fragment/app/Fragment;LX/02pr;", "V")
        check(key.accessFlags and 0x8 != 0 && assemble.accessFlags and 0x8 != 0)
        check(checkNotNull(exact["LX/02ps;"]).interfaces.contains("LX/02pr;"))
        val base = "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;"
        concrete(base, "LLIILII", "", "Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;")
        concrete(base, "getCurrentAweme", "", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;")
        check(checkNotNull(exact[base]).fields.any {
            it.name == "LLLLLZL" && it.type == "Lcom/ss/android/ugc/aweme/feed/controller/I18nPlayerController;"
        })
        val player = "Lcom/ss/android/ugc/aweme/feed/controller/PlayerController;"
        val post = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
        concrete(post, "getIsTikTokStory", "", "Z")
        concrete(post, "getIsStoryToNormal", "", "Z")
        concrete(post, "getUserStory", "", "Lcom/ss/android/ugc/aweme/feed/model/story/UserStory;")
        concrete(post, "getStory", "", "Lcom/ss/android/ugc/aweme/feed/model/story/Story;")
        concrete(player, "LIZLLL", "", post)
        concrete(player, "LJJIJIL", "", "Lcom/ss/android/ugc/aweme/feed/panel/IBaseListFragmentPanel;")
        val position = concrete(player, "LJJ", "", "J")
        val positionRefs = checkNotNull(position.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }
        check(positionRefs.contains("$player->LIZLLL()$post"))
        check(positionRefs.any { it.endsWith("->getCurrentPosition()J") })
        val postDuration = concrete(player, "LLLJIL", post, "J")
        val durationRefs = checkNotNull(postDuration.implementation).instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference?.toString()
        }
        check(durationRefs.contains("$player->LIZLLL()$post"))
        check(durationRefs.any { it.endsWith("->getDuration()J") })
        val duration = concrete(player, "lp", "", "J")
        check(checkNotNull(duration.implementation).instructions.any {
            (it as? ReferenceInstruction)?.reference?.toString() == "$player->LLLJIL($post)J"
        })
        val seekController = checkNotNull(exact["LX/06ad;"])
        check(seekController.fields.count {
            it.type == "Lcom/ss/android/ugc/aweme/feed/panel/IBaseListFragmentPanel;"
        } == 1)
        check(seekController.fields.count { it.type == "LX/05v5;" } == 1)
        check(seekController.fields.count { it.type == "Landroid/view/ViewGroup;" } == 1)
        check(checkNotNull(exact["Lcom/ss/android/ugc/aweme/feed/controller/I18nPlayerController;"]).superclass == player)
        val mutableSeek = checkNotNull(exact["LX/05v5;"]).methods.single { it.name == "getMutableSeekBar" }
        check(mutableSeek.parameterTypes.isEmpty() && mutableSeek.returnType.startsWith("L") && mutableSeek.implementation != null)
        val identity = HostDexIndex.identity(paths)
        val rules = HostSymbols.finalRulesForIdentity(identity)
        assertTrue("scan uses the real pinned host identity", identity == HostSymbols.HOST_4833_IDENTITY)
        val found = HostDexIndex.scan(paths, rules)
        val catalog = found.stringPropertyNames().sorted().joinToString("") { "$it=${found.getProperty(it)}\n" }
        val selected = linkedSetOf<String>()
        val owners = listOf(
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagAssem;",
            "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/VideoTagContainer;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagTrigger;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/FcpBottomTagContainerAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/FeedBottomLabelLayout;",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;",
            "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
            "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;",
            "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;",
            "Lcom/ss/android/ugc/aweme/feed/assem/base/FeedBaseViewModel;"
        )
        val countClassPrefixes = listOf(
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggVM;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentVM;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareViewModel;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoVM;"
        )
        val suffixes = listOf(
            "/BaseCellSlotComponent;", "/ReusedUISlotAssem;", "/ReusedUIAssem;",
            "/MainTabStrip;", "/BottomTabAssemBase;", "/TextTranslateAssem;",
            "/CaptionKevaServiceImpl;", "/IMTranslationServiceImpl;", "/AutoScrollComponent;",
            "/VideoDescVM;", "/InteractionAreaCommonAbility;", "/PhotoNumIndicatorAssem;",
            "/FeedCellSlotComponent;", "/RootPanelComponent;", "/AutoScrollAbility;"
        )
        val strings = listOf("comment_translation", "translate_reverse", "auto_translate",
            "comment_translate", "getAutoScrollAbility enterFrom=", "key_is_dm_translation_toggle_on",
            "B2C_AUTO_TRANSLATION", "homepage_series")
        HostDexIndex.visit(paths) { type ->
            if (type.type in owners || countClassPrefixes.any { type.type.startsWith(it) } || suffixes.any { type.type.endsWith(it) } ||
                type.methods.any { method -> method.implementation?.instructions?.any { ins ->
                    val value = ((ins as? ReferenceInstruction)?.reference as? StringReference)?.string
                    value != null && strings.any { value.contains(it, ignoreCase = true) }
                } == true }) selected += type.type
        }
        HostDexIndex.visit(paths) { type ->
            if (type.type in owners || countClassPrefixes.any { type.type.startsWith(it) } || suffixes.any { type.type.endsWith(it) } ||
                type.type == "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;" ||
                type.type.contains("Gesture", ignoreCase = true) || type.type.contains("Quadrant", ignoreCase = true))
                selected += type.type
        }
        val helperTypes = linkedSetOf<String>()
        HostDexIndex.visit(paths) { type ->
            if (type.type in owners) {
                type.fields.mapNotNullTo(helperTypes) { f -> f.type.takeIf { it.startsWith("L") } }
                type.methods.filter { it.parameterTypes.isEmpty() && it.returnType.startsWith("L") }
                    .mapTo(helperTypes) { it.returnType }
            }
        }
        HostDexIndex.visit(paths) { type ->
            if (type.type in helperTypes) selected += type.type
        }
        val exactProbeTypes = setOf(
            "LX/07CX;", "LX/06ww;", "LX/06xx;", "LX/06yG;", "LX/06yO;", "LX/0DDr;",
            "LX/06xa;", "LX/06xd;", "LX/06yy;", "LX/0Ypz;", "LX/0kN0;", "LX/0GPc;", "LX/0GOX;", "LX/0MXn;", "LX/073L;",
            "Lcom/ss/android/ugc/aweme/service/ICaptionKevaService;",
            "Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;",
            "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;",
            "Lcom/ss/android/ugc/aweme/feed/platform/panel/RootPanelComponent;",
            "Lcom/ss/android/ugc/aweme/feed/platform/panel/CommonPanelConfiguration;",
            "Lcom/ss/android/ugc/aweme/feed/controller/PlayerController;",
            "Lcom/ss/android/ugc/aweme/feed/controller/I18nPlayerController;",
            "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;",
            "Lcom/ss/android/ugc/aweme/feed/panel/IBaseListFragmentPanel;",
            "Lcom/ss/android/ugc/aweme/feed/adapter/VideoViewCell;",
            "Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;",
            "LX/02nb;", "LX/02ps;", "LX/02pr;", "LX/06qs;", "LX/09Dd;",
            "LX/06ad;", "LX/05v5;", "LX/05OD;",
            "Lcom/ss/android/ugc/aweme/feed/controller/I18nPlayerController;",
            "LX/0Twl;", "LX/12xn;", "LX/12y5;", "LX/12nU;", "LX/0GOz;", "LX/0H2k;",
            "Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;",
            "Lcom/ss/android/ugc/feed/platform/panel/CommonPanelConfiguration;"
        )
        HostDexIndex.visit(paths) { type ->
            if (type.type in exactProbeTypes) selected += type.type
        }
        val constantsAndSymbols = setOf(
            "LX/07CX;", "LX/06ww;", "LX/06xx;", "LX/06yG;", "LX/06yO;", "LX/0DDr;",
            "LX/06xa;", "LX/06xd;", "LX/0GPc;", "LX/0GOX;", "LX/0MXn;", "LX/073L;",
            "LX/04Uq;", "LX/09Dd;", "Lcom/bytedance/keva/Keva;",
            "Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;",
            "Lcom/ss/android/ugc/aweme/service/ICaptionKevaService;",
            "Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;",
            "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;",
            "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;",
            "Lcom/ss/android/ugc/aweme/feed/platform/panel/RootPanelComponent;",
            "Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;",
            "Lcom/ss/android/ugc/feed/platform/panel/CommonPanelConfiguration;",
            "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;",
            "Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;"
        )
        HostDexIndex.visit(paths) { type ->
            if (type.type in constantsAndSymbols) selected += type.type
        }
        val translationReferences = setOf(
            "LX/06ww;->LIZLLL()Z",
            "Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;->LJJZZI()Z",
            "Lcom/ss/android/ugc/aweme/service/ICaptionKevaService;->LJJZZI()Z",
            "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;->LJJJ(Lcom/ss/android/ugc/aweme/comment/model/Comment;)Z",
            "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;->LJJIZ(ZZ)Z",
            "Lcom/ss/android/ugc/aweme/translation/service/TranslationServiceImpl;->LJJZZIII(Lcom/ss/android/ugc/aweme/comment/model/Comment;LX/03na;)Z",
            "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;->Fu(LX/12xn;)V"
        )
        HostDexIndex.visit(paths) { type ->
            val relevant = type.methods.any { method ->
                (method.name == "LLJJL" && method.parameterTypes.isEmpty() && method.returnType == "Z" && method.implementation != null) ||
                    method.implementation?.instructions?.any { instruction ->
                        (instruction as? ReferenceInstruction)?.reference?.toString() in translationReferences
                    } == true
            }
            if (relevant) selected += type.type
        }
        HostDexIndex.visit(paths) { type ->
            val relevant = type.methods.any { method ->
                val instructions = method.implementation?.instructions?.toList().orEmpty()
                instructions.any { instruction ->
                    val reference = (instruction as? ReferenceInstruction)?.reference?.toString().orEmpty()
                    val literal = (instruction as? NarrowLiteralInstruction)?.narrowLiteral
                    reference.contains("AwemeTextLabelModel") || reference.contains("textVideoLabels") ||
                        reference == "Lcom/ss/android/ugc/aweme/feed/model/Aweme;->getDetailPageVideoTag()Lcom/ss/android/ugc/aweme/feed/model/VideoTag;" ||
                        literal == 2130971069
                }
            }
            if (relevant) {
                selected += type.type
                type.superclass?.let { selected += it }
            }
        }
        val effectReference = "Lcom/ss/android/ugc/aweme/feed/model/VideoTag;->EFFECT:Lcom/ss/android/ugc/aweme/feed/model/VideoTag;"
        val effectConsumers = linkedSetOf<String>()
        HostDexIndex.visit(paths) { type ->
            val consumesEffect = type.methods.any { method ->
                method.implementation?.instructions?.any { instruction ->
                    (instruction as? ReferenceInstruction)?.reference?.toString() == effectReference
                } == true
            }
            if (consumesEffect) {
                effectConsumers += type.type
                selected += type.type
                type.superclass?.let { selected += it }
            }
        }
        // Resource extraction consumes exact owner blocks too, not only heuristic
        // candidates. Keep every pinned contract class in the textual probe.
        selected += exact.keys
        val output = Path.of("build/reports/tests/host-4833-probe.txt")
        Files.createDirectories(output.parent)
        Files.newBufferedWriter(output).use { w ->
            w.appendLine("HOST_PROBE version=48.3.3 package=com.zhiliaoapp.musically apkSha256=$sha dexIdentity=$identity candidateClasses=${selected.size}")
            w.appendLine("EFFECT_VIDEO_TAG_CONSUMERS ${effectConsumers.joinToString("|")}")
            w.append(catalog)
            HostDexIndex.visit(paths) { type ->
                if (type.type !in selected) return@visit
                w.appendLine("CLASS ${type.type} super=${type.superclass} interfaces=${type.interfaces}")
                type.fields.forEach { w.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}") }
                type.methods.forEach { m ->
                    w.appendLine(" METHOD ${m.name}(${m.parameterTypes.joinToString("")}):${m.returnType} flags=${m.accessFlags}")
                    m.implementation?.instructions?.forEachIndexed { i, ins ->
                        val literal = (ins as? NarrowLiteralInstruction)?.narrowLiteral?.let { " literal=$it" }.orEmpty()
                    w.appendLine("  OP[$i] ${ins.opcode} ref=${(ins as? ReferenceInstruction)?.reference}$literal")
                    }
                }
            }
        }
        val unresolvedCandidates = mutableListOf<String>()
        HostDexIndex.visit(paths) { type ->
            type.methods.forEach { method ->
                val descriptor = "${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
                val references = method.implementation?.instructions?.mapNotNull {
                    (it as? ReferenceInstruction)?.reference?.toString()
                }.orEmpty()
                val stringsInMethod = method.implementation?.instructions?.mapNotNull {
                    ((it as? ReferenceInstruction)?.reference as? StringReference)?.string
                }.orEmpty()
                if (method.returnType == "Z" && descriptor.contains("Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;")) {
                    unresolvedCandidates += "DM_SELF_CANDIDATE ${type.type}->$descriptor refs=${references.joinToString("|")}"
                }
                if (method.returnType == "V" && descriptor.startsWith("${method.name}(Landroid/view/View;Ljava/lang/String;)") &&
                    references.any { it.contains("Landroid/view/View;->setTag") }) {
                    unresolvedCandidates += "LAYOUT_TOOLBAR_CANDIDATE ${type.type}->$descriptor refs=${references.joinToString("|")}"
                }
                if (type.type == "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;" &&
                    method.returnType == "V" && method.parameterTypes.size == 2 && method.parameterTypes.last() == "Z") {
                    unresolvedCandidates += "DM_BIND_CANDIDATE ${type.type}->$descriptor refs=${references.joinToString("|")}"
                }
                if (stringsInMethod.contains("feed_translation_reverse")) {
                    unresolvedCandidates += "TRANSLATION_REVERSE_CANDIDATE ${type.type}->$descriptor refs=${references.joinToString("|")}"
                }
            }
        }
        Files.newBufferedWriter(output, Charsets.UTF_8, java.nio.file.StandardOpenOption.APPEND).use { w ->
            unresolvedCandidates.sorted().forEach(w::appendLine)
        }
        println("HOST_PROBE version=48.3.3 identity=$identity classes=${selected.size} report=$output")
        println("HOST_PROBE unresolvedCandidates=${unresolvedCandidates.size}")
    }
}
