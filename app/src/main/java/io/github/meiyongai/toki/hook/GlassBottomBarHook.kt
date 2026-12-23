package io.github.meiyongai.toki.hook

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * 宿主原生底栏的半透明玻璃胶囊样式。
 *
 * 修改底栏容器样式并隐藏与图标重叠的文字标签，不增删、排序、隐藏或染色任何 Tab；
 * 宿主原有页面集合、用户隐藏设置、未读角标、选中状态与点击导航均保持不变。
 */
object GlassBottomBarHook {
    private const val TAG = "TokiGlassBar"
    const val KEY_GLASS_BAR_ENABLED = "glass_bottom_bar_enabled"
    private const val BOTTOM = "com.ss.android.ugc.aweme.main.assems.mainfragment.BottomTabAssemBase"

    // 日间较亮、夜间更通透的白色玻璃；两种模式都不使用黑色或深灰填充。
    private val DAY_GLASS_TOP = 0x38FFFFFF
    private val DAY_GLASS_BOTTOM = 0x18FFFFFF
    private val NIGHT_GLASS_TOP = 0x20FFFFFF
    private val NIGHT_GLASS_BOTTOM = 0x0DFFFFFF
    private val HIGHLIGHT = 0x45FFFFFF
    private const val RADIUS_DP = 28f
    private const val ELEVATION_DP = 10f
    private const val HORIZONTAL_INSET_DP = 14f
    private const val VERTICAL_INSET_DP = 4f
    private const val HIDDEN_GESTURE_CLEARANCE_DP = 6f

    private data class BottomMargin(var original: Int, var applied: Int)
    private val bottomMargins = WeakHashMap<ViewGroup, BottomMargin>()

    private var container = WeakReference<ViewGroup>(null)
    private var appliedBackground: Drawable? = null
    private var watcher: BottomViewWatcher? = null
    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            (view as? ViewGroup)?.let(::bind)
        }

        override fun onViewDetachedFromWindow(view: View) = Unit
    }
    private val labelLayoutListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        // 宿主可能在创建后重新设置底栏背景（冷启动尤其明显）；布局后同时恢复样式与标签隐藏。
        (view as? ViewGroup)?.let { group ->
            hideTabLabels(group)
            if (group.background !== appliedBackground) applyGlass(group)
        }
    }

    private fun enabled(): Boolean = ConfigClient.getBoolean(KEY_GLASS_BAR_ENABLED)

    /** 核对并注册宿主底栏入口；不支持的方法形状明确失败，不猜测替代入口。 */
    fun init(module: XposedModule, classLoader: ClassLoader) {
        val identity = HostSymbols.planIdentity()
        val bottomViewName = when {
            HostSymbols.is482x(identity) -> "Ts"
            identity == HostSymbols.HOST_4821_IDENTITY -> "Vs"
            else -> null
        }
        val bottom = classLoader.loadClass(BOTTOM)
        val method = ImmersiveFullScreenHook.selectBottomView(bottom, bottomViewName)
        module.trackHook("GlassBottomBarHook", method).intercept { chain ->
            val view = chain.proceed() as? ViewGroup
            view?.let(::bind)
            view
        }
        // 宿主只在服务端采样框架反射调用上面的取视图方法时才创建底栏引用；冷启动会话可能一次都不调用。
        // 因此底栏组件创建后主动取一次，并在窗口首次布局前持续重试，保证首屏就应用玻璃样式。
        val create = declared(bottom, "onCreate").apply {
            check(parameterCount == 0 && returnType == Void.TYPE && !Modifier.isStatic(modifiers)) {
                "底栏组件创建入口不符合契约"
            }
        }
        module.trackHook("GlassBottomBarHook", create, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val assem = chain.thisObject
            if (assem != null) watchForBottomView(assem, method)
            result
        }
        HookRuntime.onDispose("GlassBottomBarHook") { clear() }
        HookRuntime.subscribe("GlassBottomBarHook") {
            if (it != null && enabled()) container.get()?.let(::applyGlass)
        }
        Log.i(TAG, "玻璃底栏入口已注册：${method.declaringClass.simpleName}#${method.name}")
    }

    /** 沿宿主组件层取窗口根视图，注册到首次拿到底栏容器为止的布局监听。 */
    private fun watchForBottomView(assem: Any, method: Method) {
        val context = runCatching {
            assem.javaClass.getMethod("getContext").invoke(assem) as? Context
        }.getOrNull() ?: return
        val activity = findActivity(context) ?: return
        val decor = runCatching { activity.window?.decorView }.getOrNull() ?: return
        val observer = decor.viewTreeObserver
        val next = BottomViewWatcher(observer, { runCatching { method.invoke(assem) as? ViewGroup }.getOrNull() }, ::bind)
        watcher?.close()
        watcher = next
        // 视图可能已经就绪（热启动或父视图先创建），先立即尝试，再等布局重试。
        next.tryBind()
        if (!next.bound && observer.isAlive) observer.addOnGlobalLayoutListener(next)
    }

    private fun findActivity(context: Context): Activity? {
        var cursor: Context? = context
        while (cursor is ContextWrapper) {
            if (cursor is Activity) return cursor
            cursor = cursor.baseContext
        }
        return cursor as? Activity
    }

    private fun declared(type: Class<*>, name: String): Method {
        var cursor: Class<*>? = type
        while (cursor != null) {
            val at = cursor
            val point = runCatching { at.getDeclaredMethod(name) }.getOrNull()
            if (point != null) return point.apply { isAccessible = true }
            cursor = at.superclass
        }
        throw NoSuchMethodException(type.name + "#" + name)
    }

    /** 只保留一个窗口监听；拿到底栏容器即移除，找不到时随窗口销毁结束。 */
    internal class BottomViewWatcher(
        private val observer: ViewTreeObserver,
        private val provide: () -> ViewGroup?,
        private val onFound: (ViewGroup) -> Unit,
    ) : ViewTreeObserver.OnGlobalLayoutListener {
        var bound = false

        override fun onGlobalLayout() {
            tryBind()
            if (bound) close()
        }

        fun tryBind() {
            if (bound) return
            val view = provide() ?: return
            bound = true
            onFound(view)
        }

        fun close() {
            if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
        }
    }

    private fun bind(view: ViewGroup) {
        container.get()?.takeIf { it !== view }?.let {
            it.removeOnAttachStateChangeListener(attachListener)
            it.removeOnLayoutChangeListener(labelLayoutListener)
        }
        if (container.get() !== view) {
            container = WeakReference(view)
            view.addOnAttachStateChangeListener(attachListener)
        }
        // Hook 的安装资格已按会话冻结；冷启动配置尚未就绪时也不能跳过首次绑定。
        ImmersiveFullScreenHook.registerBottomTabs(view)
        applyInstalled(view)
    }

    internal fun applyAfterFrame(view: ViewGroup, action: (ViewGroup) -> Unit) {
        Handler(Looper.getMainLooper()).post { action(view) }
    }

    internal fun applyInstalled(view: ViewGroup) {
        applyGlass(view)
        // 沉浸 Hook 可能在同一调用链后段清除背景；本帧末尾再应用，首屏也立即生效。
        applyAfterFrame(view, ::applyGlass)
    }

    /** 重复调用幂等；只写容器样式和标签可见性，不改 Tab 结构、图标或颜色。 */
    internal fun applyGlass(view: ViewGroup) {
        val context = view.context
        val horizontal = dp(context, HORIZONTAL_INSET_DP).toInt()
        val vertical = dp(context, VERTICAL_INSET_DP).toInt()
        val radius = dp(context, RADIUS_DP)
        view.background = glassBackground(context).also { appliedBackground = it }
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(target: View, outline: Outline) {
                outline.setRoundRect(horizontal, vertical,
                    (target.width - horizontal).coerceAtLeast(horizontal),
                    (target.height - vertical).coerceAtLeast(vertical), radius)
            }
        }
        // 背景自身负责圆角；不裁剪 Tab 的触摸反馈或宿主可能超出背景的装饰。
        view.clipToOutline = false
        view.elevation = dp(context, ELEVATION_DP)
        hideTabLabels(view)
        // 宿主切换 Tab 时可能重新设置标签可见性；布局后仅重新隐藏仍可见的标签。
        view.removeOnLayoutChangeListener(labelLayoutListener)
        view.addOnLayoutChangeListener(labelLayoutListener)
    }

    /** 只隐藏含字母的标签；纯数字未读角标、99+ 和 + 发布图标保持原状。 */
    internal fun hideTabLabels(view: View) {
        if (view is TextView) {
            if (view.visibility == View.VISIBLE && view.text.any(Char::isLetter)) {
                view.visibility = View.GONE
            }
            return
        }
        val group = view as? ViewGroup ?: return
        for (index in 0 until group.childCount) hideTabLabels(group.getChildAt(index))
    }

    internal fun glassColors(context: Context): IntArray {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        return if (night) intArrayOf(NIGHT_GLASS_TOP, NIGHT_GLASS_BOTTOM)
        else intArrayOf(DAY_GLASS_TOP, DAY_GLASS_BOTTOM)
    }

    /** 随日夜间调整的透明玻璃渐变、细高光与视觉内边距；不改变宿主布局参数。 */
    internal fun glassBackground(context: Context): Drawable {
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            glassColors(context),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, RADIUS_DP)
            val (strokeWidth, strokeColor) = highlightStroke(context)
            setStroke(strokeWidth, strokeColor)
        }
        val horizontal = dp(context, HORIZONTAL_INSET_DP).toInt()
        val vertical = dp(context, VERTICAL_INSET_DP).toInt()
        return InsetDrawable(gradient, horizontal, vertical, horizontal, vertical)
    }

    private fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    /** Keep the capsule above a visible system navigation bar without changing video insets. */
    internal fun syncNavigationClearance(bar: ViewGroup, raw: WindowInsets, immersive: Boolean, hideNavigation: Boolean) {
        val params = bar.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val bottomMargin = params.bottomMargin
        val state = bottomMargins.getOrPut(bar) { BottomMargin(bottomMargin, bottomMargin) }
        if (bottomMargin != state.applied) state.original = bottomMargin
        val nav = if (Build.VERSION.SDK_INT >= 30) {
            runCatching { raw.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom }.getOrDefault(0)
        } else {
            @Suppress("DEPRECATION")
            raw.systemWindowInsetBottom
        }
        val clearance = if (!immersive || nav <= 0) 0 else if (hideNavigation)
            (nav - dp(bar.context, HIDDEN_GESTURE_CLEARANCE_DP).toInt()).coerceAtLeast(0) else nav
        val target = state.original + clearance
        if (params.bottomMargin != target) {
            params.bottomMargin = target
            state.applied = target
            bar.layoutParams = params
        } else state.applied = target
    }

    /** Robolectric 不保留 GradientDrawable 的描边像素，故以生产契约单独验证细高光。 */
    internal fun highlightStroke(context: Context): Pair<Int, Int> =
        dp(context, 0.7f).toInt().coerceAtLeast(1) to HIGHLIGHT

    /** 开关按会话冻结；配置刷新时只重绘当前样式，启用或停用由重启生效。 */
    fun refreshConfig(context: Context) {
        if (enabled()) container.get()?.let(::applyGlass)
    }

    private fun clear() {
        watcher?.close()
        watcher = null
        container.get()?.let {
            it.removeOnAttachStateChangeListener(attachListener)
            it.removeOnLayoutChangeListener(labelLayoutListener)
        }
        container.clear()
    }
}
