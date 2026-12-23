package io.github.meiyongai.toki.hook

import android.content.Context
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
import android.view.WindowInsets
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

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
    private const val HORIZONTAL_INSET_DP = 12f
    internal const val VERTICAL_INSET_DP = 4f
    private const val HIDDEN_GESTURE_EXTRA_CLEARANCE_DP = 8f

    private var container = WeakReference<ViewGroup>(null)
    private data class Clearance(var baseMargin: Int, var appliedInset: Int = 0, var navigationInset: Int = 0)
    private val clearances = WeakHashMap<ViewGroup, Clearance>()
    private val freedNavigationInsets = WeakHashMap<View, Int>()
    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            (view as? ViewGroup)?.let(::bind)
        }

        override fun onViewDetachedFromWindow(view: View) = Unit
    }
    private val labelLayoutListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        (view as? ViewGroup)?.let {
            hideTabLabels(it)
            updateGestureClearance(it)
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
        HookRuntime.onDispose("GlassBottomBarHook") { clear() }
        HookRuntime.subscribe("GlassBottomBarHook") {
            if (it != null) container.get()?.let { view ->
                if (enabled()) applyGlass(view) else updateGestureClearance(view)
            }
        }
        Log.i(TAG, "玻璃底栏入口已注册：${method.declaringClass.simpleName}#${method.name}")
    }

    internal fun bind(view: ViewGroup) {
        container.get()?.takeIf { it !== view }?.let {
            it.removeOnAttachStateChangeListener(attachListener)
            it.removeOnLayoutChangeListener(labelLayoutListener)
        }
        if (container.get() !== view) {
            container = WeakReference(view)
            view.addOnAttachStateChangeListener(attachListener)
        }
        // Hook 的安装资格已按会话冻结；冷启动配置尚未就绪时也不能跳过首次绑定。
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
        val vertical = verticalInsetPx(context)
        val radius = dp(context, RADIUS_DP)
        view.background = glassBackground(context)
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
        updateGestureClearance(view)
    }

    /** Transfer only the inset actually removed from the video window to the floating bar. */
    internal fun syncWindowInsets(root: View, raw: WindowInsets, adjusted: WindowInsets?) {
        val rawBottom = navigationBottom(raw)
        // API 28 cannot rewrite stableInsetBottom; its stable value is still the released gesture
        // clearance, while systemWindowInsetBottom is the reservation consumed by actual layout.
        val adjustedBottom = adjusted?.let {
            if (Build.VERSION.SDK_INT >= 30) navigationBottom(it) else it.systemWindowInsetBottom
        } ?: rawBottom
        val freed = if (adjusted != null && adjusted !== raw && rawBottom > 0 && adjustedBottom == 0) rawBottom else 0
        freedNavigationInsets[root] = freed
        container.get()?.takeIf { it.rootView === root }?.let(::updateGestureClearance)
    }

    @Suppress("DEPRECATION")
    private fun navigationBottom(insets: WindowInsets): Int = if (Build.VERSION.SDK_INT >= 30) {
        maxOf(insets.getInsets(WindowInsets.Type.navigationBars()).bottom,
            insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom)
    } else maxOf(insets.systemWindowInsetBottom, insets.stableInsetBottom)

    private fun gestureClearanceEnabled(): Boolean = ConfigClient.isReady && enabled() &&
        ConfigClient.getBoolean(ImmersiveFullScreenHook.KEY_IMMERSIVE_FULL_SCREEN) &&
        ConfigClient.getBoolean(ImmersiveFullScreenHook.KEY_HIDE_NAVIGATION_BAR)

    /** Preserve host margins and make repeated layout/config passes idempotent. */
    private fun updateGestureClearance(view: ViewGroup) {
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val root = view.rootView
        val state = clearances.getOrPut(view) {
            Clearance(params.bottomMargin, navigationInset = freedNavigationInsets[root] ?:
                view.rootWindowInsets?.let(::navigationBottom) ?: 0)
        }
        freedNavigationInsets[root]?.let { state.navigationInset = it }
        val expected = state.baseMargin + state.appliedInset
        if (params.bottomMargin != expected) {
            // The host replaced our value: its new value becomes the margin to preserve.
            state.baseMargin = params.bottomMargin
            state.appliedInset = 0
        }
        // When the system bar is hidden, keep a smaller bottom safety gap so the glass bar
        // sits below the native seek bar instead of covering its progress/timestamp row.
        val wanted = if (gestureClearanceEnabled()) {
            (state.navigationInset - dp(view.context, HIDDEN_GESTURE_EXTRA_CLEARANCE_DP).toInt()).coerceAtLeast(0)
        } else 0
        val target = state.baseMargin + wanted
        state.appliedInset = wanted
        if (params.bottomMargin != target) {
            params.bottomMargin = target
            view.layoutParams = params
        }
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
        val vertical = verticalInsetPx(context)
        return InsetDrawable(gradient, horizontal, vertical, horizontal, vertical)
    }

    private fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    internal fun verticalInsetPx(context: Context): Int = dp(context, VERTICAL_INSET_DP).toInt()

    /** Robolectric 不保留 GradientDrawable 的描边像素，故以生产契约单独验证细高光。 */
    internal fun highlightStroke(context: Context): Pair<Int, Int> =
        dp(context, 0.7f).toInt().coerceAtLeast(1) to HIGHLIGHT

    /** 开关按会话冻结；配置刷新时只重绘当前样式，启用或停用由重启生效。 */
    fun refreshConfig(context: Context) {
        container.get()?.let { if (enabled()) applyGlass(it) else updateGestureClearance(it) }
    }

    internal fun clear() {
        container.get()?.let {
            it.removeOnAttachStateChangeListener(attachListener)
            it.removeOnLayoutChangeListener(labelLayoutListener)
        }
        for ((view, state) in clearances) {
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            if (params.bottomMargin == state.baseMargin + state.appliedInset &&
                params.bottomMargin != state.baseMargin) {
                params.bottomMargin = state.baseMargin
                view.layoutParams = params
            }
        }
        clearances.clear()
        freedNavigationInsets.clear()
        container.clear()
    }
}
