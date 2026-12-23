package io.github.meiyongai.toki.hook

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import java.lang.reflect.Method
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.reflect.Modifier

/** 扩展宿主显示区域；居中扩展保留原适配，智能铺满按比例限制裁切。 */
object ImmersiveFullScreenHook {
    private const val TAG = "TokiImmersiveFullScreen"
    const val KEY_IMMERSIVE_FULL_SCREEN = "immersive_full_screen"
    const val KEY_HIDE_NAVIGATION_BAR = "hide_immersive_navigation_bar"
    const val KEY_VIDEO_FIT_MODE = "video_fit_mode"
    private const val SCREEN = "com.ss.android.ugc.aweme.screenadaption.adaptionparams.ScreenAdaptionResult"
    private const val FEED = "com.ss.android.ugc.feed.platform.cell.component.adaption.FeedCellAdaptionComponentV2"
    private const val PADDING = "com.ss.android.ugc.aweme.videoadaption.adaptionparams.AdaptionPaddingValues"
    private const val BOTTOM = "com.ss.android.ugc.aweme.main.assems.mainfragment.BottomTabAssemBase"
    private const val MAIN_ACTIVITY = "com.ss.android.ugc.aweme.main.MainActivity"
    private var bottomTabs = java.lang.ref.WeakReference<ViewGroup>(null)
    private var lastWindowInsets: WindowInsets? = null
    private var lastWindowRoot = java.lang.ref.WeakReference<View>(null)
    private val bottomBarLayoutListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        (view as? ViewGroup)?.let(::syncBottomBarClearance)
    }

    internal fun tabTop(page: ViewGroup): Int? {
        val tabs = bottomTabs.get() ?: return null
        if (tabs.rootView !== page.rootView || !tabs.isShown || tabs.alpha <= 0f || tabs.height == 0) return null
        val xy = IntArray(2)
        tabs.getLocationInWindow(xy)
        val top = xy[1]
        page.getLocationInWindow(xy)
        return top - xy[1]
    }

    /** A bottom bar can be created after the decor's first inset dispatch. */
    internal fun registerBottomTabs(view: ViewGroup) {
        if (bottomTabs.get() !== view) {
            bottomTabs.get()?.removeOnLayoutChangeListener(bottomBarLayoutListener)
            bottomTabs = java.lang.ref.WeakReference(view)
        }
        view.removeOnLayoutChangeListener(bottomBarLayoutListener)
        view.addOnLayoutChangeListener(bottomBarLayoutListener)
        syncBottomBarClearance(view)
        // Other bottom-bar hooks and the host may finish writing layout params later this frame.
        view.post { if (bottomTabs.get() === view) syncBottomBarClearance(view) }
    }

    internal fun syncBottomBarClearance(view: ViewGroup) {
        if (!ConfigClient.isReady) return
        val input = lastWindowInsets?.takeIf {
            lastWindowRoot.get()?.rootView === view.rootView
        } ?: view.rootWindowInsets ?: return
        GlassBottomBarHook.syncNavigationClearance(view, input,
            immersive = enabled() && ConfigClient.getBoolean(GlassBottomBarHook.KEY_GLASS_BAR_ENABLED),
            hideNavigation = ConfigClient.getBoolean(KEY_HIDE_NAVIGATION_BAR))
    }

    private fun clearBottomTabs() {
        bottomTabs.get()?.removeOnLayoutChangeListener(bottomBarLayoutListener)
        bottomTabs.clear()
        lastWindowRoot.clear()
        lastWindowInsets = null
    }

    /**
     * 在注册前核对屏幕预留和视频区域解析器的完整类型契约。
     * @param screen 屏幕布局结果类。
     * @param area 行为规则唯一定位的区域解析类。
     * @param areaName 行为规则定位的方法名。
     * Callers: init；ImmersiveLayoutContractTest。
     */
    internal class LayoutContract(screen: Class<*>, area: Class<*>, areaName: String, allowMissingReserve: Boolean = false) {
        val screenConstructor = screen.getDeclaredConstructor(
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Integer::class.java
        ).apply { isAccessible = true }
        val reserve: Method? = area.declaredMethods.filter { it.name == areaName }.singleOrNull()?.apply {
            check(Modifier.isStatic(modifiers) && returnType == Float::class.javaPrimitiveType &&
                parameterTypes.size == 3 && parameterTypes[0] == List::class.java &&
                parameterTypes[1] == Int::class.javaPrimitiveType) { "沉浸区域解析器签名不符合契约" }
            isAccessible = true
        }.also { if (it == null && !allowMissingReserve) throw NoSuchMethodException("missing reserved-area resolver $areaName") }

        init {
            for (name in listOf("getTopSpaceHeight", "getBottomSpaceHeight", "getContainerHeight")) {
                val getter = screen.getMethod(name)
                check(!Modifier.isStatic(getter.modifiers) && getter.returnType == Int::class.javaPrimitiveType) {
                    "屏幕布局 getter 不符合契约：$name"
                }
            }
            if (reserve != null) for (name in listOf("getStatusBarHeight", "getTopTabHeight", "getBottomTabHeight", "getBottomBannerHeight")) {
                val getter = reserve.parameterTypes[2].getMethod(name)
                check(!Modifier.isStatic(getter.modifiers) && getter.returnType == Float::class.javaPrimitiveType) {
                    "视频区域上下文不符合契约：$name"
                }
            }
        }
    }

    /**
     * 一次核对宿主卡片内边距和底栏视图入口，不依赖混淆方法名或资源 ID。
     * @param feed 卡片布局组件。
     * @param padding 内边距值类型。
     * @param bottom 底栏装配组件。
     * @param paddingNames 已按行为验证的两个布局输入方法名。
     * Callers: init。
     */
    internal fun selectBottomView(bottom: Class<*>, bottomViewName: String? = null): Method = bottom.declaredMethods.filter {
        it.parameterCount == 0 && it.returnType == ViewGroup::class.java && !Modifier.isStatic(it.modifiers)
    }.let { candidates ->
        if (bottomViewName == null) candidates.single() else candidates.single { it.name == bottomViewName }
    }.apply { isAccessible = true }

    internal class ViewContract(feed: Class<*>, padding: Class<*>, bottom: Class<*>, paddingNames: List<String>, bottomViewName: String? = null) {
        val paddingConstructor = padding.getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        val paddingInputs = paddingNames.also { check(it.size == 2 && it.distinct().size == 2) }
            .map { name -> feed.getDeclaredMethod(name).apply {
                check(returnType == padding && !Modifier.isStatic(modifiers)) { "卡片布局输入类型不符合契约：$name" }
                isAccessible = true
            } }
        val bottomView = selectBottomView(bottom, bottomViewName)
    }

    /** @return 当前会话的沉浸开关。无参数。Callers: init 中注册的 Hook。 */
    private fun enabled(): Boolean = ConfigClient.getBoolean(KEY_IMMERSIVE_FULL_SCREEN)

    /** Thread-local native ScreenAdaptionResult inputs for the exact StoryDetail receiver only. */
    internal class StoryNativeResultScope {
        private val depth = ThreadLocal.withInitial<Int?> { 0 }
        val isNative: Boolean get() = (depth.get() ?: 0) > 0
        fun <T> withStory(owner: Any?, storyType: Class<*>, block: () -> T): T {
            if (owner == null || owner.javaClass != storyType) return block()
            val previous = depth.get() ?: 0
            depth.set(previous + 1)
            return try {
                block()
            } finally {
                if (previous == 0) depth.remove() else depth.set(previous)
            }
        }
    }

    /**
     * 完成全部契约检查后注册输入修正和首页底栏/窗口处理。
     * @param module 模块 Hook 上下文。
     * @param classLoader 宿主类加载器。
     * @return Unit。
     * Callers: TokiModule.installHost。
     */
    fun init(module: XposedModule, classLoader: ClassLoader) {
        val identity = HostSymbols.currentIdentity()
        val uses4823Layout = HostSymbols.is482x(identity)
        val layout = LayoutContract(classLoader.loadClass(SCREEN),
            HostSymbols.resolve(classLoader, HostSymbol.RESERVED_AREA),
            HostSymbols.member(HostSymbol.RESERVED_AREA, "resolve"),
            allowMissingReserve = uses4823Layout)
        val feed = HostSymbols.resolve(classLoader, HostSymbol.FEED_ADAPTION)
        check(feed.name == FEED) { "卡片布局输入所属类不符合契约" }
        val views = ViewContract(feed, classLoader.loadClass(PADDING), classLoader.loadClass(BOTTOM),
            listOf(HostSymbols.member(HostSymbol.FEED_ADAPTION, "paddingContent"),
                HostSymbols.member(HostSymbol.FEED_ADAPTION, "paddingViewport")),
            bottomViewName = when {
                uses4823Layout -> "Ts"
                identity == HostSymbols.HOST_4821_IDENTITY -> "Vs"
                else -> null
            })
        val mainActivity = classLoader.loadClass(MAIN_ACTIVITY)
        check(Activity::class.java.isAssignableFrom(mainActivity)) { "首页窗口所属类型不符合契约" }
        val photos = ImmersivePhotoLayout(HostSymbols.resolve(classLoader, HostSymbol.PHOTO_LAYOUT),
            HostSymbols.member(HostSymbol.PHOTO_LAYOUT, "plan"))
        val immersiveMode = ConfigClient.getString(KEY_VIDEO_FIT_MODE, "center") == "smart"
        val video = if (immersiveMode || uses4823Layout) SmartVideoLayout(feed,
            classLoader.loadClass("com.ss.android.ugc.aweme.videoadaption.adaptionparams.VideoAdaptionResult"),
            classLoader.loadClass("com.ss.android.ugc.aweme.videoadaption.adaptionparams.resultoperator.MultiContainerThresholdResultOperator")) else null

        installStorySafeArea(module, classLoader)

        if (video != null) module.trackHook("ImmersiveFullScreenHook", video.apply).intercept { chain ->
            if (enabled()) {
                val args = chain.args.toTypedArray()
                val previous = video.lastGeometry
                args[0] = video.replace(args[0], video.viewport(chain.thisObject), fill = ConfigClient.getString(KEY_VIDEO_FIT_MODE, "center") == "smart")
                if (previous != video.lastGeometry) {
                    HookRuntime.detail("ImmersiveFullScreenHook", video.lastGeometry)
                    HookRuntime.event(TAG, video.lastGeometry)
                }
                chain.proceed(args)
            } else chain.proceed()
        }

        val storyResults = if (HostSymbols.is4833(identity)) {
            val screenComponent = classLoader.loadClass(
                "com.ss.android.ugc.feed.platform.panel.adaption.ScreenAdaptionComponent")
            val storyDetail = classLoader.loadClass(
                "com.ss.android.ugc.feed.platform.panel.adaption.impl.StoryDetailScreenAdaptionComponent")
            check(screenComponent.isAssignableFrom(storyDetail))
            val adaptation = screenComponent.getDeclaredMethod("adaptation").apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers))
                isAccessible = true
            }
            val scope = StoryNativeResultScope()
            module.trackHook("ImmersiveFullScreenHook", adaptation).intercept { chain ->
                scope.withStory(chain.thisObject, storyDetail) { chain.proceed() }
            }
            scope
        } else null

        module.trackHook("ImmersiveFullScreenHook", layout.screenConstructor).intercept { chain ->
            if (enabled() && storyResults?.isNative != true) {
                val args = chain.args.toTypedArray()
                args[0] = 0
                args[1] = 0
                chain.proceed(args)
            } else chain.proceed()
        }
        layout.reserve?.let { reserve -> module.trackHook("ImmersiveFullScreenHook", reserve).intercept { chain ->
            if (enabled()) 0.0f else chain.proceed()
        } } ?: HookRuntime.event("ImmersiveFullScreenHook", "reserved-area resolver unavailable; constructor and feed padding hooks remain active")
        for (input in views.paddingInputs) {
            module.trackHook("ImmersiveFullScreenHook", input).intercept { chain ->
                if (enabled()) views.paddingConstructor.newInstance(0, 0, 0, 0) else chain.proceed()
            }
        }
        module.trackHook("ImmersiveFullScreenHook", photos.calculate).intercept { chain ->
            if (enabled() && (1..4).all { (chain.args[it] as Int) > 0 }) {
                photos.centered(chain.args[1] as Int, chain.args[2] as Int,
                    chain.args[3] as Int, chain.args[4] as Int)
            } else chain.proceed()
        }
        module.trackHook("ImmersiveFullScreenHook", views.bottomView).intercept { chain ->
            val view = chain.proceed() as? ViewGroup
            view?.let(::registerBottomTabs)
            // 玻璃底栏拥有自己的半透明背景；沉浸全屏只负责移除原生底栏底色。
            if (view != null && enabled() && !ConfigClient.getBoolean(GlassBottomBarHook.KEY_GLASS_BAR_ENABLED)) {
                view.background = null
            }
            view
        }
        val detail = runCatching { classLoader.loadClass("com.ss.android.ugc.aweme.detail.ui.DetailActivity")
            .asSubclass(Activity::class.java) }.getOrNull()
        installWindowPolicy(module, mainActivity.asSubclass(Activity::class.java), setOfNotNull(detail))
        Log.i(TAG, "沉浸布局入口已注册：${layout.reserve?.let { "${it.declaringClass.name}.${it.name}" } ?: "reserved-area unavailable"}；卡片输入=${views.paddingInputs.size}；图文=${photos.calculate.declaringClass.name}.${photos.calculate.name}")
    }

    /** Exact DEX lifecycle; missing or changed Story contracts fail closed. */
    internal fun installStorySafeArea(module: XposedModule, loader: ClassLoader) {
        val type = runCatching { loader.loadClass(
            "com.ss.android.ugc.aweme.story.feed.immersive.component.toparea.StoryImmersiveTopAreaComponent") }.getOrNull() ?: return
        val created = runCatching { type.getDeclaredMethod("onViewCreated", View::class.java) }.getOrNull() ?: return
        val cleanup = runCatching { listOf("unBind", "onHostDestroy").map { type.getDeclaredMethod(it) } }.getOrNull() ?: return
        if ((cleanup + created).any { Modifier.isStatic(it.modifiers) || it.returnType != Void.TYPE }) return
        val identity = HostSymbols.currentIdentity()
        if (HostSymbols.is4833(identity)) {
            HookRuntime.event(TAG, "Story safe area disabled: unverified 48.3.3 container contract")
            return
        }
        val safeArea = runCatching {
            StoryTopSafeArea(type, HostSymbols.is482x(identity), identity == HostSymbols.HOST_4821_IDENTITY) {
                ConfigClient.isReady && enabled()
            }
        }.getOrNull() ?: return
        HookRuntime.onDispose("ImmersiveFullScreenHook") { safeArea.close() }
        HookRuntime.subscribe("ImmersiveFullScreenHook") { safeArea.refresh() }
        module.trackHook("ImmersiveFullScreenHook", created, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val owner = chain.thisObject
            val view = chain.args[0] as? View
            if (owner != null && view != null) safeArea.bind(owner, view)
            result
        }
        for (method in cleanup) module.trackHook("ImmersiveFullScreenHook", method, requiresConfiguration = false).intercept { chain ->
            try { chain.proceed() } finally { chain.thisObject?.let(safeArea::unbind) }
        }
    }

    /** @param context 宿主应用上下文。@return Unit。Callers: TokiModule.hookApplication。 */
    fun refreshConfig(context: Context) {
        ConfigClient.init(context)
    }

    /** One registration set, exact class membership, no global setter semantics. */
    internal fun installWindowPolicy(module: XposedModule, mainActivityClass: Class<out Activity>,
        additionalActivityClasses: Set<Class<out Activity>> = emptySet()) {
        val feature = "ImmersiveFullScreenHook"
        val allowed = additionalActivityClasses + mainActivityClass
        val controller = ImmersiveWindowController(mainActivityClass, {
            ImmersiveWindowController.Policy(ConfigClient.isReady, ConfigClient.isReady && enabled(),
                ConfigClient.isReady && ConfigClient.getBoolean(KEY_HIDE_NAVIGATION_BAR))
        }, additionalActivityClasses = additionalActivityClasses)
        HookRuntime.onDispose(feature) { controller.close(); clearBottomTabs() }
        HookRuntime.subscribe(feature) {
            controller.refresh()
            // Cold start can bind the bar before the first valid config; hide toggles also arrive here.
            if (it != null) bottomTabs.get()?.let(::syncBottomBarClearance)
        }
        val registered = mutableSetOf<Method>()
        val rejected = java.util.WeakHashMap<Activity, Boolean>()
        fun declared(type: Class<*>, name: String, vararg args: Class<*>): Method {
            var cursor: Class<*>? = type
            while (cursor != null) {
                val at = cursor
                val point = try { at.getDeclaredMethod(name, *args) } catch (_: NoSuchMethodException) { null }
                if (point != null) { check(!Modifier.isStatic(point.modifiers)); point.isAccessible = true; return point }
                cursor = at.superclass
            }
            throw NoSuchMethodException(type.name + "#" + name)
        }
        fun diagnostic(error: Throwable) {
            if (error !is Exception && error !is LinkageError) throw error
            Log.w(TAG, "Window policy unavailable; native window retained: " + error.javaClass.simpleName)
        }
        val uiSetter = declared(View::class.java, "setSystemUiVisibility", Int::class.javaPrimitiveType!!)
        module.trackHook(feature, uiSetter, requiresConfiguration = false).intercept { chain ->
            val view = chain.thisObject as? View
            val value = chain.args[0] as Int
            val ui = view?.let { controller.composeUi(it, value) } ?: value
            if (ui == value) chain.proceed() else chain.proceed(arrayOf(ui))
        }
        registered.add(uiSetter)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            for (name in listOf("dispatchWindowInsetsAnimationPrepare", "dispatchWindowInsetsAnimationEnd")) {
                val point = declared(ViewGroup::class.java, name, android.view.WindowInsetsAnimation::class.java)
                module.trackHook(feature, point, requiresConfiguration = false).intercept { chain ->
                    val view = chain.thisObject as? View
                    val animation = chain.args[0] as android.view.WindowInsetsAnimation
                    if (name.endsWith("Prepare")) {
                        if (view != null) controller.animation(view, animation, true)
                        try { chain.proceed() } catch (error: Throwable) {
                            if (view != null) controller.animation(view, animation, false)
                            throw error
                        }
                    } else try { chain.proceed() } finally { if (view != null) controller.animation(view, animation, false) }
                }
                registered.add(point)
            }
        }
        val windowSetters = listOf("setNavigationBarColor", "setNavigationBarDividerColor", "setStatusBarColor",
            "setFlags", "setAttributes") + if (android.os.Build.VERSION.SDK_INT >= 29)
            listOf("setNavigationBarContrastEnforced", "setStatusBarContrastEnforced") else emptyList()
        fun rootHooks(activity: Activity): Boolean {
            if (rejected.containsKey(activity)) return false
            val pending = mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
            val added = mutableListOf<Method>()
            try {
                val w = activity.window
                val entries = mutableListOf<Pair<String, Method>>()
                entries.add("dispatch" to declared(w.decorView.javaClass, "dispatchApplyWindowInsets", WindowInsets::class.java))
                for (name in windowSetters) {
                    val args = when (name) {
                        "setFlags" -> arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
                        "setAttributes" -> arrayOf(android.view.WindowManager.LayoutParams::class.java)
                        "setNavigationBarContrastEnforced", "setStatusBarContrastEnforced" -> arrayOf(Boolean::class.javaPrimitiveType!!)
                        else -> arrayOf(Int::class.javaPrimitiveType!!)
                    }
                    entries.add(name to declared(w.javaClass, name, *args))
                }
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    entries.add("fits" to declared(w.javaClass, "setDecorFitsSystemWindows", Boolean::class.javaPrimitiveType!!))
                    val ic = w.insetsController ?: throw IllegalStateException("missing insets controller")
                    for (name in listOf("setSystemBarsBehavior", "show", "hide"))
                        entries.add(name to declared(ic.javaClass, name, Int::class.javaPrimitiveType!!))
                }
                for ((name, point) in entries) {
                    if (point in registered) continue
                    val handle = module.trackHook(feature, point, requiresConfiguration = false).intercept { chain ->
                        if (name == "dispatch") {
                            val view = chain.thisObject as? View
                            val input = chain.args[0] as? WindowInsets
                            if (view != null && input != null) {
                                lastWindowInsets = input
                                lastWindowRoot = java.lang.ref.WeakReference(view)
                            }
                            val lease = if (view != null && input != null) controller.dispatch(view, input) else null
                            if (input != null && ConfigClient.isReady) {
                                bottomTabs.get()?.let(::syncBottomBarClearance)
                            }
                            if (lease == null) chain.proceed() else try {
                                if (lease.insets === input) chain.proceed()
                                else chain.proceed(chain.args.toTypedArray().also { it[0] = lease.insets })
                            } finally { lease.close() }
                        } else {
                            val result = chain.proceed()
                            when (name) {
                                "fits" -> (chain.thisObject as? Window)?.let(controller::decorFitsWritten)
                                "setSystemBarsBehavior" -> chain.thisObject?.let { controller.behaviorWritten(it, chain.args[0] as Int) }
                                "show", "hide" -> chain.thisObject?.let { controller.requested(it, chain.args[0] as Int, name == "show") }
                                else -> (chain.thisObject as? Window)?.let {
                                    controller.windowWritten(it, name, chain.args[0]!!, if (name == "setFlags") chain.args[1] as Int else -1)
                                }
                            }
                            result
                        }
                    }
                    pending.add(handle); added.add(point)
                }
                registered.addAll(added)
                return true
            } catch (error: Throwable) {
                for (handle in pending.asReversed()) try { handle.unhook() } catch (cleanup: Exception) { error.addSuppressed(cleanup) }
                rejected[activity] = true
                controller.destroy(activity)
                diagnostic(error)
                return false
            }
        }
        val lifecycleByClass = allowed.associateWith { type -> listOf(
            declared(type, "onPostResume"),
            declared(type, "onWindowFocusChanged", Boolean::class.javaPrimitiveType!!),
            declared(type, "onConfigurationChanged", android.content.res.Configuration::class.java),
            declared(type, "onDestroy")) }
        val lifecycleEntries = lifecycleByClass.values.flatten().distinct()
        for (point in lifecycleEntries) {
            module.trackHook(feature, point, requiresConfiguration = false).intercept { chain ->
                val activity = chain.thisObject as? Activity
                if (activity == null || activity.javaClass !in allowed) chain.proceed()
                else if (point.name == "onDestroy") try { chain.proceed() } finally { controller.destroy(activity) }
                else {
                    val result = chain.proceed()
                    if (point.name != "onWindowFocusChanged" || chain.args[0] == true) {
                        if (rootHooks(activity)) controller.lifecycle(activity)
                    }
                    result
                }
            }
        }
    }
}
