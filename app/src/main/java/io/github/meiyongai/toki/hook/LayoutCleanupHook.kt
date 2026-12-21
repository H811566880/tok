package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** 在原生控件绑定入口登记隐藏所有权，视图复用和宿主重新显示均遵守当前设置。 */
object LayoutCleanupHook {
    private const val FEATURE = "LayoutCleanupHook"
    private val owners = LayoutElement.entries.associateWith { CleanViewGate.Owner(hiddenVisibility = View.GONE) }
    private val bindings = WeakHashMap<View, LayoutElement>()
    private val gate get() = HostViewVisibility.gate
    private var opacity: LayoutOpacityGate? = null
    private val metadataOpacity = LayoutMetadataOpacityBindings()
    private class ComponentOpacity {
        val token = Any()
        var callback: java.lang.ref.WeakReference<View>? = null
        val targets = mutableListOf<java.lang.ref.WeakReference<View>>()
        val watched = mutableListOf<java.lang.ref.WeakReference<View>>()
        var listener: View.OnAttachStateChangeListener? = null
        var diagnostic = ""
        var effectTagDiagnostic = ""
        val photoHideOwner = CleanViewGate.Owner(hiddenVisibility = View.GONE)
        val effectTagHideOwner = CleanViewGate.Owner(hiddenVisibility = View.GONE)
        var photoIndicator = false
    }
    private class CellEffectTagState {
        var root: java.lang.ref.WeakReference<View>? = null
        var binding: EffectTagCellBinding? = null
    }
    private class EffectVideoTagState(val binding: EffectTagLabelBinding) {
        var diagnostic = ""
    }
    /** Exact 48.3.3 cell-level multi-tag owner; no bottom-label or legacy-ID substitution. */
    private class MultiTagSlot4833Contract(
        val ownerType: Class<*>,
        val created: Method,
        val containerView: Method,
        val cleanup: List<Method>,
    ) {
        companion object {
            fun resolve(loader: ClassLoader): MultiTagSlot4833Contract {
                val owner = loader.loadClass("com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagAssem")
                val created = owner.getDeclaredMethod("onViewCreated", View::class.java)
                val containerView = owner.getMethod("getContainerView")
                // Only onDestroyView owns release. unBind is followed by bind on the
                // same Assem instance without a new onViewCreated, and the whole
                // multi-tag slot must stay hidden across that recycling.
                val cleanup = listOf("onDestroyView").map { owner.getDeclaredMethod(it) }
                (listOf(created) + cleanup).forEach {
                    check(it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers))
                    it.isAccessible = true
                }
                check(View::class.java.isAssignableFrom(containerView.returnType) &&
                    !Modifier.isStatic(containerView.modifiers))
                containerView.isAccessible = true
                return MultiTagSlot4833Contract(owner, created, containerView, cleanup)
            }
        }
    }
    private val componentOpacity = WeakHashMap<Any, ComponentOpacity>()
    private val cellEffectTags = WeakHashMap<Any, CellEffectTagState>()
    private val effectVideoTagBindings = WeakHashMap<Any, EffectVideoTagState>()
    private val multiTagEffectBindings = WeakHashMap<Any, EffectTagCellBinding>()
    private val main = Handler(Looper.getMainLooper())
    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post(action)
    }

    /** Main-thread bridge. false releases only this row's shared metadata opacity claim. */
    fun bindMetadataOpacity(view: View, enabled: Boolean = true) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Metadata opacity requires the main thread" }
        metadataOpacity.bind(view, enabled)
    }

    /**
     * 登记控件的新语义；复用到其他栏目时解除旧规则，不影响原生选择和页面控制器。
     * @param view 原生完整控件。
     * @param element 当前语义；null 表示此控件不在净化目录中。
     * @param region 实际透明度区域；顶部工具栏入口保留 TOP 覆盖。
     * @return Unit。
     * Callers: init 中的原生控件绑定回调。
     */
    private fun bind(view: View, element: LayoutElement?, region: LayoutOpacityRegion? = element?.opacityRegion) = synchronized(gate) {
        val previous = bindings.remove(view)
        checkNotNull(opacity).bindRegion(view, region)
        if (previous != null && previous != element) gate.unbind(owners.getValue(previous), view)
        if (element != null) {
            bindings[view] = element
            gate.bind(owners.getValue(element), view)
            gate.refresh(view)
        }
    }

    /** Bounded to an owner-supplied subtree; duplicate IDs are ambiguity, not first-match wins. */
    private fun uniqueOpacityId(root: View, id: Int): View? {
        val pending = java.util.ArrayDeque<View>()
        pending.add(root)
        var match: View? = null
        var visited = 0
        while (pending.isNotEmpty()) {
            if (++visited > 512) return null
            val view = pending.removeFirst()
            if (opacityTreeBoundary(view)) return null
            if (view.id == id) {
                if (match != null) return null
                match = view
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) pending.add(view.getChildAt(index))
        }
        return match
    }

    private fun localOpacityMethod(type: Class<*>, name: String, vararg args: Class<*>): java.lang.reflect.Method? {
        var current: Class<*>? = type
        while (current != null) {
            val method = try { current.getDeclaredMethod(name, *args) } catch (_: NoSuchMethodException) { null }
            if (method != null) return method.takeIf {
                !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers)
            }?.apply { isAccessible = true }
            current = current.superclass
        }
        return null
    }

    private fun opacityTreeBoundary(view: View): Boolean = view.id == android.R.id.content ||
        view.javaClass.name.let { it.contains("RecyclerView") || it.contains("ViewPager") || it.contains("DecorView") }

    private fun opacityBoundary(view: View): Boolean = opacityTreeBoundary(view) || view === view.rootView

    private fun safeOpacityTree(root: View): Boolean {
        val pending = java.util.ArrayDeque<View>()
        pending.add(root)
        var visited = 0
        while (pending.isNotEmpty()) {
            if (++visited > 512) return false
            val view = pending.removeFirst()
            if (opacityTreeBoundary(view)) return false
            if (view is ViewGroup) for (index in 0 until view.childCount) pending.add(view.getChildAt(index))
        }
        return true
    }

    private fun withinOpacityRoot(view: View, root: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === root) return true
            current = current.parent as? View
        }
        return false
    }

    private fun opacityTarget(root: View, element: LayoutElement): View? {
        if (opacityBoundary(root) || !safeOpacityTree(root)) return null
        val exactId = when (element) {
            LayoutElement.DESCRIPTION -> 2131368691 // verified vertical description container
            LayoutElement.AUTHOR -> 2131397052 // verified native nickname (not postTimeView)
            else -> null
        }
        if (element == LayoutElement.PHOTO_INDICATORS && root !is android.widget.TextView &&
            root !is android.widget.ImageView && root !is android.widget.ProgressBar) return null
        if (exactId != null) {
            val exact = uniqueOpacityId(root, exactId) ?: return null
            if (element == LayoutElement.DESCRIPTION &&
                (exact !is android.widget.LinearLayout || exact.orientation != android.widget.LinearLayout.VERTICAL)) return null
            if (element == LayoutElement.AUTHOR && exact !is android.widget.TextView) return null
            return exact
        }
        if (root.id == android.R.id.content || root.parent == null || root === root.rootView) return null
        if (root.javaClass.name.let { it.contains("RecyclerView") || it.contains("ViewPager") || it.contains("DecorView") }) return null
        // Any known LEFT slot inside another component callback proves this is a shared aggregate.
        if (root.findViewById<View>(2131368691) != null || root.findViewById<View>(2131397052) != null) return null
        return root
    }

    /**
     * 校验原生导航、视频组件和奖励入口契约后安装；不删除页面、不替换点击事件、不轮询视图树。
     * @param module 模块实例。
     * @param loader 官方 TikTok 类加载器。
     * @return Unit；契约不满足时由注册事务撤销并报告。
     * Callers: TokiModule.installHost。
     */
    fun init(module: XposedModule, loader: ClassLoader) {
        // The general tag container is cell-local; VideoTag.EFFECT is rendered by its own
        // pinned 48.2.3/4 renderer and must be hidden through that exact owner instead.
        val exact4823 = HostSymbols.is482x(HostSymbols.planIdentity())
        val exact4833 = HostSymbols.is4833(HostSymbols.planIdentity())
        val effectTagComponent = if (exact4823 || exact4833)
            EffectTagComponentContract.resolve(loader, checkNotNull(HostSymbols.planIdentity())) else null
        val effectCellBinding = if (exact4823) {
            val videoCell = HostSymbols.resolve(loader, HostSymbol.VIDEO_CELL)
            val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
            val bind = videoCell.getDeclaredMethod(HostSymbols.member(HostSymbol.VIDEO_CELL, "bind"), aweme)
                .apply { isAccessible = true }
            val root = videoCell.getMethod("getRootView").apply {
                check(View::class.java.isAssignableFrom(returnType))
                isAccessible = true
            }
            bind to root
        } else null
        val effectVideoTagContract = if (exact4823 || exact4833) runCatching {
            EffectVideoTagContract.resolve(loader, checkNotNull(HostSymbols.planIdentity()))
        }.onFailure {
            HookRuntime.event("EffectTagDiag", "build=effect-detail-tag-contract available=false error=${it.javaClass.simpleName}")
        }.getOrNull() else null
        val multiTagSlot = if (exact4833) runCatching {
            MultiTagSlot4833Contract.resolve(loader)
        }.onFailure {
            HookRuntime.event("EffectTagDiag", "build=effect-multitag-slot-v1 available=false error=${it.javaClass.simpleName}")
        }.getOrNull() else null
        val top = HostSymbols.resolve(loader, HostSymbol.LAYOUT_TOP_TABS).declaredMethods.single {
            it.name == HostSymbols.member(HostSymbol.LAYOUT_TOP_TABS, "bind")
        }.apply { isAccessible = true }
        check(top.parameterCount == 2 && top.parameterTypes[0] == View::class.java)
        val topTag = top.parameterTypes[1].getMethod("tag")
        check(topTag.returnType == String::class.java)
        val topView = top.returnType.declaredFields.single {
            it.type != View::class.java && it.type != top.declaringClass &&
                View::class.java.isAssignableFrom(it.type) && !Modifier.isStatic(it.modifiers)
        }.apply { isAccessible = true }
        val topStrip = loader.loadClass("com.ss.android.ugc.aweme.homepage.ui.view.tab.top.MainTabStrip")
        val topStripCreated = topStrip.getDeclaredConstructor(android.widget.FrameLayout::class.java)
        val topStripView = topStrip.declaredFields.single {
            !Modifier.isStatic(it.modifiers) &&
                android.widget.HorizontalScrollView::class.java.isAssignableFrom(it.type)
        }.apply { isAccessible = true }
        check(topStripView.type.getMethod("setSelectedTabIndicatorHeight", Int::class.javaPrimitiveType)
            .returnType == Void.TYPE)
        val toolbar = if (HostSymbols.isUnavailable(HostSymbol.LAYOUT_TOOLBAR)) null else
            HostSymbols.resolve(loader, HostSymbol.LAYOUT_TOOLBAR).getDeclaredMethod(
                HostSymbols.member(HostSymbol.LAYOUT_TOOLBAR, "tag"), View::class.java, String::class.java
            ).apply { check(Modifier.isStatic(modifiers)); isAccessible = true }
        val bottomType = HostSymbols.resolve(loader, HostSymbol.LAYOUT_BOTTOM_ITEM)
        check(View::class.java.isAssignableFrom(bottomType))
        val iconData = bottomType.getMethod("getIconData").returnType
        val bottom = bottomType.getConstructor(iconData)
        val parentConstructor = iconData.superclass.getDeclaredConstructor(
            android.content.Context::class.java, String::class.java, String::class.java
        ).apply { isAccessible = true }
        val tags = java.util.Collections.synchronizedMap(WeakHashMap<Any, String>())
        val components = mapOf(
            "com.ss.android.ugc.aweme.feed.landscape.LandscapeEntranceAssem" to LayoutElement.LANDSCAPE,
            "com.ss.android.ugc.aweme.ui.feed.photos.assem.PhotoNumIndicatorAssem" to LayoutElement.PHOTO_INDICATORS,
            "com.ss.android.ugc.aweme.ui.feed.photos.assem.PhotoSlideIndicatorAssem" to LayoutElement.PHOTO_INDICATORS,
            "com.ss.android.ugc.aweme.ui.feed.photos.assem.AbsPhotosDotIndicatorAssem" to LayoutElement.PHOTO_INDICATORS,
            "com.ss.android.ugc.aweme.ui.feed.photos.assem.TopPhotosDotIndicatorAssem" to LayoutElement.PHOTO_INDICATORS,
            "com.ss.android.ugc.aweme.ui.feed.photos.assem.TabletsPhotosDotIndicatorAssem" to LayoutElement.PHOTO_INDICATORS,
            "com.ss.android.ugc.aweme.ui.feed.photos.assem.PhotoSwipeHintAssem" to LayoutElement.PHOTO_INDICATORS,
            "com.ss.android.ugc.aweme.feed.assem.quickreply.QuickDMBoxAssem" to LayoutElement.QUICK_MESSAGE,
            "com.ss.android.ugc.aweme.feed.assem.quickreply.MUFQuickDMBoxAssem" to LayoutElement.QUICK_MESSAGE,
            "com.ss.android.ugc.aweme.feed.assem.story.QuickDMEntranceAssem" to LayoutElement.QUICK_MESSAGE,
            "com.ss.android.ugc.aweme.feed.assem.unreadshare.ShareUnreadVideoQuickDMAssem" to LayoutElement.QUICK_MESSAGE,
            "com.ss.android.ugc.aweme.feed.assem.sharer.VideoExposeSharerInformationAssem" to LayoutElement.QUICK_MESSAGE,
            "com.ss.android.ugc.aweme.story.feed.immersive.dm.StoryQuickDMBottomBarAssem" to LayoutElement.QUICK_MESSAGE,
            "com.ss.android.ugc.aweme.feed.assem.usercard.VideoUserCardAssem" to LayoutElement.USER_CARD,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.BottomSurveyAssem" to LayoutElement.SURVEY,
            "com.ss.android.ugc.aweme.feed.assem.pushsurvey.PushSurveyAssem" to LayoutElement.SURVEY,
            "com.ss.android.ugc.aweme.feed.assem.earlyfeedback.EarlyFeedbackButtonAssem" to LayoutElement.SURVEY,
            "com.ss.android.ugc.aweme.commercialize.feed.assem.product.AdProductTileAssem" to LayoutElement.AD_CARDS,
            "com.ss.android.ugc.aweme.commercialize.feed.assem.interactivead.AdInteractiveAssem" to LayoutElement.AD_CARDS,
            "com.ss.android.ugc.aweme.commercialize.feed.assem.playfun.AdPlayFunAssem" to LayoutElement.AD_CARDS,
            "com.ss.android.ugc.aweme.feed.assem.commoditycard.CustomCommodityCardAssem" to LayoutElement.AD_CARDS,
            "com.ss.android.ugc.aweme.ad.feed.liveshopping.AdAnoleSlotBottomBannerAssem" to LayoutElement.AD_CARDS,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.banner.FeedCommonBannerAssem" to LayoutElement.BOTTOM_BANNERS,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.banner.standard.StandardInteractBottomBannerAssem" to LayoutElement.BOTTOM_BANNERS,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.InteractReferralBottomBannerAssem" to LayoutElement.REWARDS,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.GiftBagBottomBarAssem" to LayoutElement.REWARDS,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.LiveTaskBarBottomBarAssem" to LayoutElement.REWARDS,
            "com.ss.android.ugc.aweme.feed.assem.collab.CollabInvitedButtonAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.feed.assem.analyticsinspiration.AnalyticsInspirationButtonAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.story.feed.immersive.component.bottombutton.addtostorybutton.assem.AddToStoryButtonFeedAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.feed.assem.tikbot.TakoAssem" to LayoutElement.TAKO,
            "com.ss.android.ugc.aweme.feed.assem.tikbot.TakoAssemRoof" to LayoutElement.TAKO,
            "com.ss.android.ugc.aweme.feed.assem.incentive.IncentiveBottomButtonAssem" to LayoutElement.REWARDS,
            "com.ss.android.ugc.aweme.feed.assem.incentive.IncentiveShareButtonAssem" to LayoutElement.REWARDS,
            "com.ss.android.ugc.aweme.feed.assem.quickcomment.VideoQuickCommentAssem" to LayoutElement.QUICK_COMMENT,
            "com.ss.android.ugc.aweme.feed.assem.quickcomment.ZeroCommentQuickCommentAssem" to LayoutElement.QUICK_COMMENT,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.InteractPlayListBottomBarAssem" to LayoutElement.PLAYLIST,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.PlayListStandardBannerAssem" to LayoutElement.PLAYLIST,
            "com.ss.android.ugc.aweme.feed.assem.duetbutton.VideoDuetButtonAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.feed.assem.stitchbutton.VideoStitchButtonAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.feed.assem.pugc.VideoTemplateButtonAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.feed.assem.addyours.AddYoursEntranceButtonAssem" to LayoutElement.CREATION_BUTTONS,
            "com.ss.android.ugc.aweme.feed.assem.live.LiveNoticeCTAButtonAssem" to LayoutElement.LIVE_NOTICE,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.AdFeedSearchBottomBarAssem" to LayoutElement.SEARCH_LABEL,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.FeedEcSearchBottomBarAssem" to LayoutElement.SEARCH_LABEL,
            "com.ss.android.ugc.feed.platform.panel.autoscroll.AutoScrollComponent" to LayoutElement.AUTO_SCROLL_STOP,
            "com.ss.android.ugc.aweme.feed.assem.avatar.FeedAvatarAssemWrap" to LayoutElement.AVATAR,
            "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem" to LayoutElement.LIKE,
            "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem" to LayoutElement.COMMENT,
            "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem" to LayoutElement.FAVORITE,
            "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem" to LayoutElement.SHARE,
            "com.ss.android.ugc.aweme.feed.assem.music.VideoMusicCoverAssem" to LayoutElement.MUSIC,
            "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem" to LayoutElement.AUTHOR,
            "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem" to LayoutElement.DESCRIPTION,
            "com.ss.android.ugc.aweme.feed.assem.music.VideoMusicTitleAssem" to LayoutElement.MUSIC_TITLE,
            "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoInfoGenreTagContainerAssem" to LayoutElement.TAGS,
            "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.FcpHighTagAssem" to LayoutElement.TAGS,
            "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.FcpMetaTagAssem" to LayoutElement.TAGS,
            "com.ss.android.ugc.feed.platform.cell.interact.info.bottomlabel.FcpBottomTagContainerAssem" to LayoutElement.TAGS,
            "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.FeedSearchBottomBarAssem" to LayoutElement.SEARCH_LABEL
        ).toMutableMap().apply {
            effectTagComponent?.let { put(it.ownerType.name, LayoutElement.EFFECT_TAGS) }
            // 新增变体按实际组件能力登记；主体入口仍执行严格契约验证。
            for ((name, element) in mapOf(
                "com.ss.android.ugc.aweme.feed.assem.duetbutton.VideoDuetStandardButtonAssem" to LayoutElement.CREATION_BUTTONS,
                "com.ss.android.ugc.aweme.feed.assem.quickcomment.HelpPostQuickCommentAssem" to LayoutElement.QUICK_COMMENT,
            )) {
                val variant = try {
                    loader.loadClass(name)
                } catch (missing: ClassNotFoundException) {
                    HookRuntime.event(FEATURE, "宿主未提供可选布局组件：$name")
                    null
                }
                if (variant != null) put(name, element)
            }
        }.mapNotNull { (name, element) ->
            // Feed components are version-dependent. A missing component must not roll
            // back every unrelated layout hook; retain only validated component contracts.
            val type = try {
                loader.loadClass(name)
            } catch (missing: ClassNotFoundException) {
                HookRuntime.event(FEATURE, "跳过宿主缺失布局组件：$name")
                null
            } ?: return@mapNotNull null
            val created = try {
                type.getMethod("onViewCreated", View::class.java)
            } catch (missing: NoSuchMethodException) {
                HookRuntime.event(FEATURE, "跳过生命周期契约变化的布局组件：$name")
                null
            } ?: return@mapNotNull null
            Triple(created, type, element)
        }
        val componentTypes = components.map { it.second to it.third }
        // DEX: bo() delegates to getContainerView(); getContentView() is the actual
        // ReusedUISlotAssem content (digg/favorite/share/description). The lifecycle
        // argument is NOT proof of an exclusive regional root.
        val contentRoots = components.map { it.second }.distinct().associateWith { type ->
            listOf("getContentView", "bo", "getContainerView").mapNotNull { name ->
                localOpacityMethod(type, name)?.takeIf { View::class.java.isAssignableFrom(it.returnType) }
            }
        }
        val authorType = componentTypes.single { it.second == LayoutElement.AUTHOR }.first
        val authorFields = listOf(
            Triple("LLJLILLLLZIIL", 2131397052, LayoutOpacityRegion.LEFT),
            Triple("LLJLL", 2131400082, LayoutOpacityRegion.RIGHT)
        ).mapNotNull { (name, id, region) ->
            val field = try { authorType.getDeclaredField(name).takeIf {
                !Modifier.isStatic(it.modifiers) && android.widget.TextView::class.java.isAssignableFrom(it.type)
            }?.apply { isAccessible = true } } catch (_: NoSuchFieldException) { null }
            field?.let { Triple(it, id, region) }
        }
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val componentBinds = componentTypes.flatMap { (type, _) -> listOfNotNull(
            localOpacityMethod(type, "U1", Any::class.java), localOpacityMethod(type, "Rr", params)) }.distinct()
        val componentDestroys = componentTypes.flatMap { (type, _) -> listOfNotNull(
            localOpacityMethod(type, "onDestroyView"), localOpacityMethod(type, "onHostDestroy")) }.distinct()
        val avatar = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.avatar.FeedAvatarDefaultAssem")
        val follow = avatar.declaredFields.single { it.type == ViewGroup::class.java }.apply { isAccessible = true }
        val avatarCreated = avatar.getMethod("onViewCreated", View::class.java)
        val rewardWidget = loader.loadClass("com.bytedance.touchpoint.ui.pendant.SpecActWidget")
        val rewardBind = rewardWidget.getMethod("bind", ViewGroup::class.java)
        val rewardView = rewardWidget.getDeclaredField("specActStaticView").apply {
            check(View::class.java.isAssignableFrom(type))
            isAccessible = true
        }
        val timer = loader.loadClass("com.bytedance.touchpoint.core.pendant.base.BaseTimerPendantManager")
        val timerBind = LayoutTimerContract.bindMethod(timer)
        val timerView = timer.getDeclaredMethod("LJIJ").apply {
            check(parameterCount == 0 && View::class.java.isAssignableFrom(returnType))
            isAccessible = true
        }
        val feedTimerNames = listOf(
            "com.bytedance.touchpoint.core.pendant.feed.FeedTimerPendantManger",
            "com.bytedance.touchpoint.core.pendant.ad.AdFeedTimerPendantManager",
            "com.bytedance.touchpoint.core.pendant.videodetail.DetailTaskEventPendantManager",
            "com.bytedance.touchpoint.core.pendant.ad.ADTaskEventPendantManager",
            "com.bytedance.touchpoint.core.pendant.ad.ADNewStarTimerPendantManager"
        )
        val feedTimers = feedTimerNames.mapNotNull { name ->
            try {
                loader.loadClass(name)
            } catch (_: ClassNotFoundException) {
                HookRuntime.event(FEATURE, "宿主未提供可选计时挂件：$name")
                null
            } catch (_: LinkageError) {
                HookRuntime.event(FEATURE, "宿主计时挂件依赖不可用，已跳过：$name")
                null
            }
        }

        val opacityGate = LayoutOpacityGate()
        val scope = HookRuntime.scope(FEATURE)
        fun updateCellEffectTags(cell: Any, source: String) {
            if (!scope.active || !exact4823 || effectCellBinding == null) return
            val (bindMethod, rootMethod) = effectCellBinding
            if (!bindMethod.declaringClass.isInstance(cell)) return
            val root = try { rootMethod.invoke(cell) as? View } catch (_: ReflectiveOperationException) { null } ?: return
            val state = cellEffectTags.getOrPut(cell) { CellEffectTagState() }
            if (state.root?.get() !== root || state.binding == null) {
                state.binding?.close()
                state.root = java.lang.ref.WeakReference(root)
                val weakRoot = java.lang.ref.WeakReference(root)
                state.binding = EffectTagCellBinding(root = root, gate = gate, onScan = { scanSource, enabled, scan ->
                    val currentRoot = weakRoot.get() ?: return@EffectTagCellBinding
                    val targetKinds = scan.targets.take(6).joinToString("|") { target ->
                        val entry = if (target.id == View.NO_ID) null else runCatching {
                            target.resources.getResourceEntryName(target.id)
                        }.getOrNull()
                        "${target.javaClass.simpleName}:${entry ?: target.id}:" +
                            "v${target.visibility}:shown=${target.isShown}:attached=${target.isAttachedToWindow}:" +
                            "children=${(target as? ViewGroup)?.childCount ?: 0}:" +
                            "instance=${System.identityHashCode(target)}"
                    }
                    HookRuntime.event("EffectTagDiag", "build=effect-cell-layout-v2 " +
                        "scope=exact-4823-video-cell source=$scanSource enabled=$enabled " +
                        "root=${currentRoot.javaClass.simpleName} rootInstance=${System.identityHashCode(currentRoot)} " +
                        "visited=${scan.visitedViews} matched=${scan.targets.size} " +
                        "truncated=${scan.truncated} targetKinds=$targetKinds")
                })
            }
            state.binding?.update(owners.getValue(LayoutElement.EFFECT_TAGS).clean, source)
        }
        fun updateMultiTagEffectSlot(owner: Any, source: String) {
            val contract = multiTagSlot ?: return
            if (!scope.active || !contract.ownerType.isInstance(owner)) return
            val root = runCatching { contract.containerView.invoke(owner) as? View }.getOrNull() ?: return
            var binding = multiTagEffectBindings[owner]
            if (binding?.ownsRoot(root) != true) {
                binding?.close()
                val weakRoot = java.lang.ref.WeakReference(root)
                val created = EffectTagCellBinding(
                    root = root,
                    gate = gate,
                    onScan = { scanSource, enabled, scan ->
                        val currentRoot = weakRoot.get() ?: return@EffectTagCellBinding
                        HookRuntime.event("EffectTagDiag", "build=effect-multitag-slot-v1 source=$scanSource " +
                            "enabled=$enabled root=${currentRoot.javaClass.name} id=${currentRoot.id} " +
                            "visibility=${currentRoot.visibility} attached=${currentRoot.isAttachedToWindow} " +
                            "children=${(currentRoot as? ViewGroup)?.childCount ?: -1} matched=${scan.targets.size}")
                    },
                    // This Assem owns the complete slot. Future labels may replace its
                    // contents, but never require scanning or classifying those children.
                    targetScanner = { EffectTagMatcher.ScanResult(listOf(it), 1, false) }
                )
                multiTagEffectBindings[owner] = created
                binding = created
            }
            binding?.update(owners.getValue(LayoutElement.EFFECT_TAGS).clean, source)
        }
        fun updateEffectVideoTag(owner: Any, aweme: Any, source: String) {
            val contract = effectVideoTagContract ?: return
            if (!scope.active || !contract.ownerType.isInstance(owner)) return
            val state = effectVideoTagBindings.getOrPut(owner) { EffectVideoTagState(EffectTagLabelBinding(gate)) }
            val label = contract.label(owner)
            val container = contract.container(owner)
            val isEffect = contract.isEffect(aweme)
            val enabled = owners.getValue(LayoutElement.EFFECT_TAGS).clean
            state.binding.update(container, isEffect, enabled)
            val diagnostic = "$source:$enabled:$isEffect:${container?.id}:${container?.visibility}:${container?.isAttachedToWindow}:${label?.id}:${label?.visibility}"
            if (state.diagnostic != diagnostic) {
                state.diagnostic = diagnostic
                HookRuntime.event("EffectTagDiag", "build=effect-detail-container-v2 source=$source enabled=$enabled " +
                    "isEffect=$isEffect container=${container?.javaClass?.simpleName} containerId=${container?.id} " +
                    "containerVisibility=${container?.visibility} attached=${container?.isAttachedToWindow} " +
                    "label=${label?.javaClass?.simpleName} labelId=${label?.id}")
            }
        }
        fun releaseCellEffectTags(state: CellEffectTagState) {
            state.binding?.close()
            state.binding = null
            state.root = null
        }
        fun releaseTargets(state: ComponentOpacity, releaseEffectTags: Boolean = true) {
            state.targets.mapNotNull { it.get() }.forEach { opacityGate.bindRegion(it, null, state.token) }
            state.targets.clear()
            if (releaseEffectTags) gate.detach(state.effectTagHideOwner)
            gate.detach(state.photoHideOwner)
        }
        fun clearComponent(state: ComponentOpacity) {
            state.listener?.let { listener -> state.watched.mapNotNull { it.get() }
                .forEach { it.removeOnAttachStateChangeListener(listener) } }
            state.watched.clear(); state.listener = null
            releaseTargets(state)
        }
        fun updateComponent(owner: Any, callback: View? = null, source: String) {
            if (!scope.active) return
            val element = LayoutComponentSelector.select(owner, componentTypes) ?: return
            val state = componentOpacity.getOrPut(owner) { ComponentOpacity() }
            if (callback != null) state.callback = java.lang.ref.WeakReference(callback)
            val lifecycle = state.callback?.get()
            val methods = LayoutComponentSelector.select(owner, contentRoots.entries.map { it.key to it.value }).orEmpty()
            // Photo slot containers may be the entire album. Only actual slot content
            // is eligible; bo()/getContainerView() are not proof of indicator ownership.
            val eligibleMethods = if (element == LayoutElement.PHOTO_INDICATORS)
                methods.filter { it.name == "getContentView" } else methods
            val supplied = eligibleMethods.firstNotNullOfOrNull { method ->
                try { (method.invoke(owner) as? View)?.let { method.name to it } }
                catch (_: ReflectiveOperationException) { null }
            }
            // An available owner content is authoritative, including ambiguity. Do not
            // silently fall back to another mounted video's first ID in a broad callback.
            val root = when {
                element == LayoutElement.PHOTO_INDICATORS -> supplied?.second?.takeUnless { it === lifecycle }
                // FeedSocialTextViewTagAssem binds its DEX-owned TagLayout with
                // findViewById from onViewCreated's exact callback root. Do not
                // substitute a generic content/container accessor here.
                element == LayoutElement.EFFECT_TAGS -> lifecycle
                else -> supplied?.second ?: lifecycle
            }
            val targets = if (element == LayoutElement.EFFECT_TAGS || root == null || opacityBoundary(root)) emptyList() else {
                val authorHost = if (element == LayoutElement.AUTHOR) uniqueOpacityId(root, 0x7f0a2d20) else null
                if (element == LayoutElement.AUTHOR) {
                    // DEX-proven fields have different semantics: never claim the author root/strip.
                    val exactAuthor = if (authorHost != null) authorFields.mapNotNull { (field, id, region) ->
                        (field.get(owner) as? android.widget.TextView)?.takeIf {
                            it.id == id && withinOpacityRoot(it, authorHost) && uniqueOpacityId(authorHost, id) === it
                        }?.let { it to region }
                    } else emptyList()
                    val nickname = exactAuthor.singleOrNull { it.second == LayoutOpacityRegion.LEFT }
                        ?: opacityTarget(root, element)?.let { it to LayoutOpacityRegion.LEFT }
                    val nativeTime = exactAuthor.singleOrNull { it.second == LayoutOpacityRegion.RIGHT }
                        ?: (uniqueOpacityId(root, 2131400082) as? android.widget.TextView)
                            ?.let { it to LayoutOpacityRegion.RIGHT }
                    listOfNotNull(nickname, nativeTime)
                } else {
                    listOfNotNull(opacityTarget(root, element)?.let { it to element.opacityRegion })
                }
            }.distinct()
            val effectTags = when {
                element == LayoutElement.EFFECT_TAGS -> listOfNotNull(
                    root?.let { effectTagComponent?.target(owner, it) }
                )
                element == LayoutElement.TAGS && root != null && !exact4823 && !opacityBoundary(root) ->
                    EffectTagMatcher.findTargets(root)
                else -> emptyList()
            }
            releaseTargets(state, releaseEffectTags = false)
            state.photoIndicator = element == LayoutElement.PHOTO_INDICATORS
            if (state.photoIndicator) {
                state.photoHideOwner.clean = owners.getValue(element).clean
                gate.replace(state.photoHideOwner, targets.map { it.first }.toSet())
                targets.forEach { gate.refresh(it.first) }
            }
            state.effectTagHideOwner.clean = owners.getValue(LayoutElement.EFFECT_TAGS).clean
            gate.replace(state.effectTagHideOwner, effectTags.toSet())
            effectTags.forEach(gate::refresh)
            if (element == LayoutElement.EFFECT_TAGS) {
                val targetSummary = effectTags.joinToString("|") {
                    "${it.javaClass.simpleName}:${it.id}:visibility=${it.visibility}:attached=${it.isAttachedToWindow}"
                }
                val rootInstance = root?.let { System.identityHashCode(it) }
                val effectStatus = "source=$source enabled=${state.effectTagHideOwner.clean} " +
                    "root=${root?.javaClass?.simpleName} rootId=${root?.id} " +
                    "rootInstance=$rootInstance attached=${root?.isAttachedToWindow} " +
                    "matched=${effectTags.size} targets=$targetSummary"
                if (state.effectTagDiagnostic != effectStatus) {
                    state.effectTagDiagnostic = effectStatus
                    HookRuntime.event("EffectTagDiag", "build=effect-component-root-v1 $effectStatus")
                }
            }
            targets.forEach { (target, region) ->
                state.targets += java.lang.ref.WeakReference(target)
                opacityGate.bindRegion(target, region, state.token)
            }
            state.listener?.let { listener -> state.watched.mapNotNull { it.get() }
                .forEach { it.removeOnAttachStateChangeListener(listener) } }
            state.watched.clear()
            val weakOwner = java.lang.ref.WeakReference(owner)
            val weakState = java.lang.ref.WeakReference(state)
            val listener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    weakOwner.get()?.let { updateComponent(it, source = "attach") }
                }
                override fun onViewDetachedFromWindow(v: View) {
                    // No listener -> state -> weak-key cycle; never retain the owner.
                    weakState.get()?.let { releaseTargets(it) }
                }
            }
            state.listener = listener
            listOfNotNull(root, lifecycle).distinct().forEach {
                it.addOnAttachStateChangeListener(listener)
                state.watched += java.lang.ref.WeakReference(it)
            }
            val actual = targets.joinToString(",") { (target, region) ->
                "$region:" + (View::class.java.getMethod("getTransitionAlpha").invoke(target) as Float)
            }.ifEmpty { "none" }
            val status = "element=${element.name} region=${element.opacityRegion} root=${supplied?.first ?: "callback"} " +
                "rootPresent=${root != null} attached=${root?.isAttachedToWindow == true} targets=${targets.size} transition=$actual"
            if (state.diagnostic != status) {
                state.diagnostic = status
                HookRuntime.event("LayoutOpacityDiag", "build=opacity-owner-content-v1 source=$source $status")
            }
        }
        opacity = opacityGate
        onMain { if (opacity === opacityGate) metadataOpacity.attach(opacityGate) }
        HostViewVisibility.acquire(module, FEATURE)
        LayoutLiveEntry4813.install(module, loader, FEATURE)
        HookRuntime.onDispose(FEATURE) {
            opacity = null
            onMain {
                componentOpacity.values.toList().forEach(::clearComponent); componentOpacity.clear()
                cellEffectTags.values.toList().forEach(::releaseCellEffectTags); cellEffectTags.clear()
                multiTagEffectBindings.values.toList().forEach { it.close() }; multiTagEffectBindings.clear()
                effectVideoTagBindings.values.toList().forEach { it.binding.close() }; effectVideoTagBindings.clear()
                metadataOpacity.close(); opacityGate.close()
            }
            owners.values.forEach(gate::detach)
            synchronized(gate) { bindings.clear() }
            tags.clear()
        }
        HookRuntime.subscribe(FEATURE) { snapshot ->
            val factors = LayoutOpacityRegion.entries.associateWith { it.factor(snapshot) }
            opacityGate.configureRegions(factors)
            HookRuntime.event("LayoutOpacityDiag", "build=opacity-owner-content-v1 source=config ready=${snapshot != null} " +
                "revision=${snapshot?.revision} global=${LayoutOpacityRegion.globalPercent(snapshot)} factors=$factors")
            owners.forEach { (element, owner) -> owner.clean = snapshot?.boolean(element.key) == true }
            componentOpacity.values.filter { it.photoIndicator }.forEach {
                it.photoHideOwner.clean = snapshot?.boolean(LayoutElement.PHOTO_INDICATORS.key) == true
            }
            componentOpacity.values.forEach {
                it.effectTagHideOwner.clean = snapshot?.boolean(LayoutElement.EFFECT_TAGS.key) == true
            }
            gate.refresh()
            onMain {
                effectVideoTagBindings.values.forEach {
                    it.binding.setEnabled(snapshot?.boolean(LayoutElement.EFFECT_TAGS.key) == true)
                }
                cellEffectTags.keys.toList().forEach { cell -> updateCellEffectTags(cell, "effect-tag-config") }
                multiTagEffectBindings.keys.toList().forEach { owner -> updateMultiTagEffectSlot(owner, "effect-tag-config") }
                componentOpacity.keys.toList().forEach { owner ->
                    if (LayoutComponentSelector.select(owner, componentTypes) in setOf(
                            LayoutElement.TAGS, LayoutElement.EFFECT_TAGS
                        )) updateComponent(owner, source = "effect-tag-config")
                }
            }
            if (snapshot != null) HookRuntime.appliedConfiguration(FEATURE, snapshot)
        }
        module.trackHook(FEATURE, opacityGate.setter, requiresConfiguration = false).intercept { chain ->
            val requested = chain.args[0] as Float
            val effective = opacityGate.alpha(chain.thisObject as View, requested)
            if (effective == requested) chain.proceed() else {
                HookRuntime.count(FEATURE, "透明度宿主写入")
                chain.proceed(arrayOf(effective))
            }
        }
        module.trackHook(FEATURE, top, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val tag = topTag.invoke(chain.args[1]) as String
            val view = topView.get(result) as View
            val element = LayoutElement.navigation(LayoutGroup.TOP, tag)
            bind(view, element)
            HookRuntime.event(FEATURE, "top-tab-bind tag=$tag element=${element?.name ?: "none"} view=${view.javaClass.name} id=${view.id} attached=${view.isAttachedToWindow}")
            result
        }
        module.trackHook(FEATURE, topStripCreated, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            opacityGate.bind(topStripView.get(chain.thisObject) as View, LayoutGroup.TOP)
            result
        }
        if (toolbar != null) module.trackHook(FEATURE, toolbar, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val element = LayoutElement.toolbar(chain.args[1] as String)
            bind(chain.args[0] as View, element, if (element != null) LayoutOpacityRegion.TOP else null)
            result
        }
        module.trackHook(FEATURE, parentConstructor, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            tags[checkNotNull(chain.thisObject)] = chain.args[1] as String
            result
        }
        module.trackHook(FEATURE, bottom, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val tag = checkNotNull(tags[chain.args[0]]) { "底栏控件未经过原生标签初始化" }
            bind(chain.thisObject as View, LayoutElement.navigation(LayoutGroup.BOTTOM, tag))
            result
        }
        if (exact4823) runCatching {
            loader.loadClass("com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagAssem")
                .getDeclaredMethod("onViewCreated", View::class.java).apply {
                    check(returnType == Void.TYPE)
                    isAccessible = true
                }
        }.onFailure {
            HookRuntime.event("EffectTagDiag", "feed-row unavailable=${it.javaClass.simpleName}")
        }.getOrNull()?.let { created ->
            val rowOwner = owners.getValue(LayoutElement.EFFECT_TAGS)
            module.trackHook(FEATURE, created, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val root = chain.args.firstOrNull() as? View
                if (root != null) onMain {
                    val row = root.findViewById<View>(EffectTagMatcher.FEED_ROW_PRIMARY)?.parent as? View
                    if (scope.active && row != null && EffectTagMatcher.isFeedRow(row)) {
                        gate.bind(rowOwner, row)
                        gate.refresh(row)
                        HookRuntime.count(FEATURE, "视频标签行绑定")
                    }
                }
                result
            }
        }
        effectCellBinding?.first?.let { cellBind ->
            module.trackHook(FEATURE, cellBind, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val cell = checkNotNull(chain.thisObject)
                onMain { updateCellEffectTags(cell, "cell-bind") }
                result
            }
        }
        multiTagSlot?.let { contract ->
            module.trackHook(FEATURE, contract.created, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = checkNotNull(chain.thisObject)
                onMain { updateMultiTagEffectSlot(owner, "multitag-onViewCreated") }
                result
            }
            for (method in contract.cleanup) {
                module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                    val owner = chain.thisObject
                    try {
                        chain.proceed()
                    } finally {
                        if (owner != null) onMain {
                            multiTagEffectBindings.remove(owner)?.close()
                        }
                    }
                }
            }
        }
        effectVideoTagContract?.let { contract ->
            module.trackHook(FEATURE, contract.renderMethod, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject
                val aweme = chain.args.firstOrNull()
                if (owner != null && aweme != null) {
                    onMain { updateEffectVideoTag(owner, aweme, "detail-render") }
                }
                result
            }
        }
        effectTagComponent?.renderMethod?.let { render ->
            val contract = checkNotNull(effectTagComponent)
            module.trackHook(FEATURE, render, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject
                val target = owner?.let { contract.target(it) }
                if (owner != null && target != null) onMain {
                    updateComponent(owner, target, "effect-tag-bind")
                }
                result
            }
        }
        for (method in components.map { it.first }.distinct()) {
            module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                LayoutComponentSelector.select(checkNotNull(chain.thisObject), componentTypes)?.let {
                    val root = chain.args[0] as View
                    // Lifecycle callbacks can receive a shared feed root. Only semantic targets
                    // may own regional opacity; hide ownership retains the original component root.
                    if (it != LayoutElement.PHOTO_INDICATORS && it != LayoutElement.EFFECT_TAGS) bind(root, it, null)
                    val owner = checkNotNull(chain.thisObject)
                    onMain { updateComponent(owner, root, "onViewCreated") }
                }
                result
            }
        }
        for (method in componentBinds) {
            module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = checkNotNull(chain.thisObject)
                onMain { updateComponent(owner, source = method.name) }
                result
            }
        }
        for (method in componentDestroys) {
            module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = checkNotNull(chain.thisObject)
                onMain { componentOpacity.remove(owner)?.let(::clearComponent) }
                result
            }
        }
        module.trackHook(FEATURE, avatarCreated, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            bind(checkNotNull(follow.get(chain.thisObject) as? View), LayoutElement.FOLLOW)
            result
        }
        module.trackHook(FEATURE, rewardBind, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            (rewardView.get(chain.thisObject) as? View)?.let { bind(it, LayoutElement.REWARDS) }
            result
        }
        module.trackHook(FEATURE, timerBind, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            if (feedTimers.any { it.isInstance(chain.thisObject) }) {
                (timerView.invoke(chain.thisObject) as? View)?.let { bind(it, LayoutElement.REWARDS) }
            }
            result
        }
    }
}
