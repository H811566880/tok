package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import io.github.meiyongai.toki.util.TikTokVersionHelper

/** Exact final production scanner output, frozen before any candidate CI result. */
class Tiktok4813FinalCatalogDexTest {
    private fun resource(path: String) = checkNotNull(javaClass.getResourceAsStream(path)).bufferedReader().use { it.readText() }
    private fun sha(path: Path): String {
        val d = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input -> val buffer = ByteArray(1048576); while(true) { val n=input.read(buffer); if(n<0)break; d.update(buffer,0,n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
    @Test fun legacyAnd4804CatalogBytesAndNineProfilesRemainUnchanged() {
        val legacy=resource("/toki-host-rules.tsv")
        val extended=resource("/toki-host-rules-extended.tsv")
        val t4804=resource("/toki-host-rules-4804-translation.tsv")
        assertEquals("6216fd1d6ef39d8d9c83066d8b31d945bc9b41939c843350b65239380dcd6971",HostDexIndex.digest(legacy))
        assertEquals("1edeb22c1f82b1b7436b0d1c91b9d687bdd3a8fe80fc264890002d023c9d3c74",HostDexIndex.digest(extended))
        assertEquals("bc1a8ef1dd6066bdfaae1f384d6a0d21e32f6840fae5278242b2b3099e35550a",HostDexIndex.digest(t4804))
        assertEquals(legacy,HostSymbols.finalRulesForIdentity("unknown"))
        assertEquals(legacy,HostSymbols.finalRulesForIdentity("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a"))
        assertEquals(legacy,HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY.dropLast(1)+"3"))
        assertEquals(extended+t4804,HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4804_IDENTITY))
        assertEquals(extended+resource("/toki-host-rules-4813.tsv"),HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY))
        assertEquals(extended,HostSymbols.rulesForIdentity(HostSymbols.HOST_4821_IDENTITY))
        val overrides4821 = resource("/toki-host-rules-4821.tsv")
        val overriddenSymbols = overrides4821.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }.toSet()
        val retained = extended.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") && it.substringBefore('\t') !in overriddenSymbols }.toList()
        val expected4821 = retained + overrides4821.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        assertEquals(expected4821, HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4821_IDENTITY)
            .lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList())
        assertEquals(legacy,HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4821_IDENTITY.dropLast(1)+"0"))
        assertEquals(9,java.io.File("src/main/resources/toki-host-profiles").listFiles()!!.count { it.extension=="properties" })
        assertNull(HostBundledProfiles.load(HostSymbols.HOST_4813_IDENTITY,HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY)))
    }
    @Test fun supportedVersionListAddsNewHostWithoutRemovingEitherOldHost() {
        assertEquals(listOf("v48.2.3","v48.1.3","v48.0.4","v48.0.2"),TikTokVersionHelper.SUPPORTED_VERSIONS)
        assertFalse(TikTokVersionHelper.SUPPORTED_VERSIONS.contains("v48.2.1"))
        assertFalse(TikTokVersionHelper.SUPPORTED_VERSIONS.contains("v48.1.4"))
    }
    @Test fun newNativeShapeConditionsAreCompleteAndMatchExactCounts() {
        val rules=resource("/toki-host-rules-4813.tsv")
        val rules4821=resource("/toki-host-rules-4821.tsv")
        assertEquals(0,HostNativeIndex.classQueries(rules4821).size)
        assertEquals(setOf("page","search","resolve"),rules4821.lineSequence().filter { it.startsWith("AUTO_SCROLL_CONTEXT\t") }.map { it.substringAfterLast('\t') }.toSet())
        val q=HostNativeIndex.classQueries(rules)
        assertEquals(6,q.size)
        q.forEach { query ->
            val methods=checkNotNull(query.methodsMatcher);val count=checkNotNull(methods.rangeMatcher)
            assertEquals(count.min,count.max)
            assertTrue(count.min>=checkNotNull(methods.methodsMatcher).size)
            val fields=checkNotNull(query.fieldsMatcher?.rangeMatcher);assertEquals(fields.min,fields.max)
        }
        val line=resource("/toki-host-shapes.tsv").lineSequence().single { it.startsWith("915315d0cc7b00a781e3c7728b31aa91a9a1aad586bccff5dd3a1441dd008e13\t") }.split('\t')
        assertEquals("35",line[1]);assertEquals("37",line[2]);assertTrue(line[3].split('|').containsAll(listOf("Qs","Ts","Us","Zs","pt")))
    }
    @Test fun full4813CatalogHasAll41ExactOwnersAndEveryFrozenMember() {
        if(System.getenv("TOKI_VERIFY_4813")!="1") { assertEquals("ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32",HostSymbols.HOST_4813_IDENTITY);return }
        val apk=Path.of("../validation/feed/tiktok-global-48.1.3.apk")
        assertTrue(Files.isRegularFile(apk));assertEquals(491783073L,Files.size(apk));assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10",sha(apk))
        ZipFile(apk.toFile()).use { z -> assertEquals(60,z.entries().asSequence().count { it.name.matches(Regex("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")) }) }
        val paths=listOf(apk.toAbsolutePath().toString());assertEquals(HostSymbols.HOST_4813_IDENTITY,HostDexIndex.identity(paths))
        val found=HostDexIndex.scan(paths,HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4813_IDENTITY))
        val expected=mapOf(
            "AUTHOR_LOCATION" to "X.06j1",
            "AUTO_SCROLL_CONTEXT" to "X.05VF",
            "AUTO_SCROLL_MENU" to "X.1AJe",
            "AUTO_SCROLL_PLAYBACK" to "com.ss.android.ugc.feed.platform.panel.autoscroll.AutoScrollComponent",
            "AUTO_SCROLL_REGISTER" to "X.05Tu",
            "AUTO_SCROLL_REGISTRATION" to "X.05aQ",
            "BACKGROUND_AUDIO" to "X.06Ci",
            "CAPTION_CONSUMER" to "X.05RC",
            "COLD_FEED" to "X.08MH",
            "COMMENT_COPY" to "X.1AHQ",
            "COMMENT_TRANSLATION" to "X.05bh",
            "DARK_LAYER" to "X.05kc",
            "DM_AUTO_TRANSLATE" to "com.ss.android.ugc.aweme.im.chatroom.translation.IMTranslationServiceImpl",
            "DM_SELF_CHECK" to "X.03vG",
            "DM_TRANSLATE" to "com.ss.android.ugc.aweme.service.CaptionKevaServiceImpl",
            "DM_TRANSLATE_BIND" to "com.ss.android.ugc.aweme.im.sdk.chat.ui.text.content.TextTranslateAssem",
            "DOWNLOAD_SOURCE" to "X.19zb",
            "FEED_ADAPTER" to "X.05V3",
            "FEED_ADAPTION" to "com.ss.android.ugc.feed.platform.cell.component.adaption.FeedCellAdaptionComponentV2",
            "LAYOUT_BOTTOM_ITEM" to "X.05tp",
            "LAYOUT_TOOLBAR" to "X.05Bv",
            "LAYOUT_TOP_TABS" to "X.05G9",
            "MENU_CAPTION_ACL" to "X.0Lz7",
            "MUTE_INFO" to "com.ss.android.ugc.aweme.feed.model.AwemeStatus\$VideoMuteInfo",
            "OFFLINE_RECOVERY" to "X.06QX",
            "PHOTO_LAYOUT" to "X.0Frf",
            "PLAYER_CONTROLLER" to "com.ss.android.ugc.aweme.feed.controller.PlayerController",
            "PLAYER_MANAGER" to "X.091i",
            "PLAY_BUTTON" to "com.ss.android.ugc.feed.platform.panel.playbutton.PlayButtonComponent",
            "PRELOADED_FEED" to "X.04ua",
            "RECOMMEND_ADAPTER" to "X.05V6",
            "RECOMMEND_MODEL" to "X.05Xq",
            "RESERVED_AREA" to "X.0BxC",
            "SEARCH_AUTO_SCROLL" to "X.08Lh",
            "SEEK_BAR" to "X.06AQ",
            "SEEK_CONTROLLER" to "X.050f",
            "SETTINGS" to "ms4.m",
            "SPEED_MANAGER" to "X.05zU",
            "SPEED_OPTIONS" to "X.0Gna",
            "TRANSLATION_REVERSE" to "X.05SU",
            "VIDEO_CELL" to "com.ss.android.ugc.aweme.feed.adapter.VideoViewCell",
            "member.AUTHOR_LOCATION.build" to "LIZ(Ljava/lang/String;Lcom/ss/android/ugc/aweme/profile/model/User;Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Ljava/lang/String;",
            "member.AUTO_SCROLL_CONTEXT.page" to "LJI(Ljava/lang/String;)Z",
            "member.AUTO_SCROLL_CONTEXT.resolve" to "LIZIZ(L_obfuscated_;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
            "member.AUTO_SCROLL_CONTEXT.search" to "LJIIJ(Ljava/lang/String;)Z",
            "member.AUTO_SCROLL_MENU.build" to "LJIIIIZZ(L_obfuscated_;)L_obfuscated_;",
            "member.AUTO_SCROLL_PLAYBACK.canAdvance" to "jt(Z)Z",
            "member.AUTO_SCROLL_REGISTER.register" to "LIZ(Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;Lkotlin/jvm/functions/Function1;)V",
            "member.AUTO_SCROLL_REGISTRATION.declaration" to "invoke(Ljava/lang/Object;)Ljava/lang/Object;",
            "member.BACKGROUND_AUDIO.group" to "invoke()Ljava/lang/Object;",
            "member.CAPTION_CONSUMER.initialize" to "<clinit>()V",
            "member.COLD_FEED.read" to "LJIJJ()Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;",
            "member.DARK_LAYER.construct" to "<init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V",
            "member.DM_AUTO_TRANSLATE.auto" to "LJI()Z",
            "member.DM_SELF_CHECK.self" to "LJI(L_obfuscated_;)Z",
            "member.DM_TRANSLATE.toggle" to "LJJLIIIJJIZ()Z",
            "member.DM_TRANSLATE_BIND.bind" to "Qs(L_obfuscated_;Z)V",
            "member.DOWNLOAD_SOURCE.select" to "LIZ(Lcom/ss/android/ugc/aweme/feed/model/Aweme;Z)V",
            "member.FEED_ADAPTER.batch" to "LJJLIIIJILLIZJL(IILjava/util/List;)V",
            "member.FEED_ADAPTER.getData" to "LJJJLL()Ljava/util/List;",
            "member.FEED_ADAPTER.insert" to "LJJLIIIJJI(ILcom/ss/android/ugc/aweme/feed/model/Aweme;)V",
            "member.FEED_ADAPTER.remove" to "LJJJJLL(ILcom/ss/android/ugc/aweme/feed/model/Aweme;)V",
            "member.FEED_ADAPTER.removeInsert" to "LJJLJ(ILcom/ss/android/ugc/aweme/feed/model/Aweme;)V",
            "member.FEED_ADAPTER.replace" to "LJJLIL(ILcom/ss/android/ugc/aweme/feed/model/Aweme;)V",
            "member.FEED_ADAPTION.paddingContent" to "US1()Lcom/ss/android/ugc/aweme/videoadaption/adaptionparams/AdaptionPaddingValues;",
            "member.FEED_ADAPTION.paddingViewport" to "rl2()Lcom/ss/android/ugc/aweme/videoadaption/adaptionparams/AdaptionPaddingValues;",
            "member.LAYOUT_BOTTOM_ITEM.view" to "getTabTitleView()Lcom/bytedance/tux/input/TuxTextView;",
            "member.LAYOUT_TOOLBAR.tag" to "LJJIII(Landroid/view/View;Ljava/lang/String;)V",
            "member.LAYOUT_TOP_TABS.bind" to "LJIIZILJ(Landroid/view/View;L_obfuscated_;)L_obfuscated_;",
            "member.MENU_CAPTION_ACL.resolve" to "LIZIZ(Ljava/lang/String;Ljava/lang/String;Lcom/ss/android/ugc/aweme/feed/model/AwemeACLShare;)Lcom/ss/android/ugc/aweme/feed/model/ACLCommonShare;",
            "member.MUTE_INFO.copyright" to "isCopyrightViolation()Z",
            "member.OFFLINE_RECOVERY.enabled" to "LIZIZ()Z",
            "member.PHOTO_LAYOUT.plan" to "LIZJ(Lcom/ss/android/ugc/aweme/ui/layout/FeedContentLayoutInfo;IIIIIIL_obfuscated_;)L_obfuscated_;",
            "member.PLAYER_CONTROLLER.getManager" to "getPlayerManager()LX/091i;",
            "member.PLAYER_CONTROLLER.renderReady" to "onRenderReady(LX/06Bg;)V",
            "member.PLAYER_CONTROLLER.setManager" to "setPlayerManager(LX/091i;)V",
            "member.PLAYER_CONTROLLER.setSpeed" to "LIZ(F)V",
            "member.PLAYER_MANAGER.setSpeed" to "LIZ(F)V",
            "member.PLAY_BUTTON.show" to "E61()V",
            "member.PRELOADED_FEED.read" to "getData()Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;",
            "member.RECOMMEND_ADAPTER.batch" to "LJJLIIIJILLIZJL(IILjava/util/List;)V",
            "member.RECOMMEND_MODEL.append" to "LJIIL(Ljava/util/List;)V",
            "member.RECOMMEND_MODEL.batch" to "LJJIJIL(IILjava/util/List;)Ljava/util/List;",
            "member.RECOMMEND_MODEL.update" to "LJJIJL(Ljava/util/List;Z)V",
            "member.RESERVED_AREA.resolve" to "LIZ(Ljava/util/List;IL_obfuscated_;)F",
            "member.SEARCH_AUTO_SCROLL.gate" to "LJJIJL()Z",
            "member.SEEK_BAR.setShowType" to "setSeekBarShowType(I)V",
            "member.SEEK_CONTROLLER.showType" to "LJIIJ(Z)I",
            "member.SEEK_CONTROLLER.update" to "LJJI(Z)V",
            "member.SETTINGS.readInt" to "LJIIJJI(IILjava/lang/String;Z)I",
            "member.SPEED_MANAGER.current0" to "LIZJ:F",
            "member.SPEED_MANAGER.current1" to "LIZIZ:F",
            "member.SPEED_MANAGER.enabled" to "LJFF:Z",
            "member.SPEED_MANAGER.gate" to "LIZ(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z",
            "member.SPEED_MANAGER.persist" to "LJI:F",
            "member.SPEED_MANAGER.query0" to "LIZIZ(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)F",
            "member.SPEED_MANAGER.query1" to "LIZJ(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)F",
            "member.SPEED_MANAGER.reset" to "LJFF(Lcom/ss/android/ugc/aweme/feed/model/Aweme;Ljava/lang/String;ZZ)Z",
            "member.SPEED_MANAGER.restore" to "LJI(Lcom/ss/android/ugc/aweme/feed/model/Aweme;Ljava/lang/String;)V",
            "member.SPEED_MANAGER.select" to "LJ(FLcom/ss/android/ugc/aweme/feed/model/Aweme;Ljava/lang/String;Ljava/lang/String;)V",
            "member.SPEED_OPTIONS.gate" to "LIZ()Z",
            "member.TRANSLATION_REVERSE.blocked" to "LIZ()Z",
            "member.VIDEO_CELL.bind" to "LJ(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)V",
            "member.VIDEO_CELL.unselect" to "mw(Z)V",
            "members.COMMENT_COPY.cid" to "LX/0w3E;->LIZJ:Ljava/lang/String;",
            "members.COMMENT_COPY.clip" to "LX/0w3D;->LIZ(Ljava/lang/String;Ljava/lang/String;Ljava/util/List;)Landroid/content/ClipData;",
            "members.COMMENT_COPY.copy" to "LX/1AHQ;->LJIJ()V",
            "members.COMMENT_COPY.display" to "LX/0LmF;->LJII:LX/0w3E;",
            "members.COMMENT_COPY.extra" to "LX/0w3E;->LIZIZ:Ljava/util/List;",
            "members.COMMENT_COPY.getComment" to "LX/0LiD;->LIZ()Lcom/ss/android/ugc/aweme/comment/model/Comment;",
            "members.COMMENT_COPY.item" to "LX/1AHQ;->LIZLLL:LX/0LiE;",
            "members.COMMENT_COPY.menu" to "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentActionMenuVM;->pb3(Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentActionMenuVM;LX/0LiE;LX/0LmZ;LX/0raP;Landroidx/fragment/app/Fragment;Lcom/ss/android/ugc/aweme/comment/model/CommentContextSource;LX/07EV;LX/0LmF;Ljava/lang/String;ILX/0LnN;ZLjava/lang/Integer;Ljava/lang/Boolean;I)V",
            "members.COMMENT_COPY.text" to "LX/0w3E;->LIZ:Ljava/lang/String;",
            "members.COMMENT_COPY.translated" to "LX/0w3E;->LJ:Z",
            "members.SPEED_OPTIONS.sources" to "LX/19sk;->LIZ()Ljava/util/List;\nLkotlin/jvm/internal/AFwS173S0000000_32_I1;->invoke$606(Lkotlin/jvm/internal/AFwS173S0000000_32_I1;)Ljava/lang/Object;\nLkotlin/jvm/internal/AFwS185S0000000_41_I1;->invoke$115(Lkotlin/jvm/internal/AFwS185S0000000_41_I1;)Ljava/lang/Object;\nLkotlin/jvm/internal/AFwS185S0000000_41_I1;->invoke$248(Lkotlin/jvm/internal/AFwS185S0000000_41_I1;)Ljava/lang/Object;\nLkotlin/jvm/internal/AFwS185S0000000_41_I1;->invoke$347(Lkotlin/jvm/internal/AFwS185S0000000_41_I1;)Ljava/lang/Object;"
        )
        assertEquals(41,HostSymbol.entries.size)
        assertEquals(emptyList<String>(),found.stringPropertyNames().filter { it.startsWith("error.") })
        assertEquals(expected,found.stringPropertyNames().associateWith { found.getProperty(it) })
        println("TOKI_4813_FULL_CATALOG_BEGIN");found.stringPropertyNames().sorted().forEach { println("$it=${found.getProperty(it)}") };println("TOKI_4813_FULL_CATALOG_END")
    }
}
