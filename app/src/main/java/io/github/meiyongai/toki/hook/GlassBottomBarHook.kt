package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference

/**
 * 宿主原生底栏的半透明玻璃胶囊样式。
 *
 * 仅修改底栏容器的背景、轮廓和阴影，不增删、排序、隐藏或染色任何 Tab；
 * 宿主原有页面集合、用户隐藏设置、选中状态与点击导航均保持不变。
 */
object GlassBottomBarHook {
    private const val TAG = "TokiGlassBar"
    const val KEY_GLASS_BAR_ENABLED = "glass_bottom_bar_enabled"
    private const val BOTTOM = "com.ss.android.ugc.aweme.main.assems.mainfragment.BottomTabAssemBase"

    // 无彩色的半透明深灰；视频画面可透过底栏显示。
    private val GLASS_TOP = 0xA62C2C2C.toInt()
    private val GLASS_BOTTOM = 0x8A171717.toInt()
    private val HIGHLIGHT = 0x45FFFFFF
    private const val RADIUS_DP = 28f
    private const val ELEVATION_DP = 10f
    private const val HORIZONTAL_INSET_DP = 12f
    private const val VERTICAL_INSET_DP = 4f

    private var container = WeakReference<ViewGroup>(null)
    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            (view as? ViewGroup)?.let(::bind)
        }

        override fun onViewDetachedFromWindow(view: View) = Unit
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
            if (it != null && enabled()) container.get()?.let(::applyGlass)
        }
        Log.i(TAG, "玻璃底栏入口已注册：${method.declaringClass.simpleName}#${method.name}")
    }

    private fun bind(view: ViewGroup) {
        container.get()?.takeIf { it !== view }?.removeOnAttachStateChangeListener(attachListener)
        if (container.get() !== view) {
            container = WeakReference(view)
            view.addOnAttachStateChangeListener(attachListener)
        }
        if (enabled()) applyGlass(view)
    }

    /** 重复调用幂等；只写容器样式，不遍历或修改 Tab 子视图。 */
    internal fun applyGlass(view: ViewGroup) {
        val context = view.context
        val horizontal = dp(context, HORIZONTAL_INSET_DP).toInt()
        val vertical = dp(context, VERTICAL_INSET_DP).toInt()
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
    }

    /** 半透明深灰渐变、细白色高光与视觉内边距；不改变宿主布局参数。 */
    internal fun glassBackground(context: Context): Drawable {
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(GLASS_TOP, GLASS_BOTTOM),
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

    /** Robolectric 不保留 GradientDrawable 的描边像素，故以生产契约单独验证细高光。 */
    internal fun highlightStroke(context: Context): Pair<Int, Int> =
        dp(context, 0.7f).toInt().coerceAtLeast(1) to HIGHLIGHT

    /** 开关按会话冻结；配置刷新时只重绘当前样式，启用或停用由重启生效。 */
    fun refreshConfig(context: Context) {
        if (enabled()) container.get()?.let(::applyGlass)
    }

    private fun clear() {
        container.get()?.removeOnAttachStateChangeListener(attachListener)
        container.clear()
    }
}
