package io.github.meiyongai.toki.hook

import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets

/**
 * 平移玻璃底栏或登记的底部控件，不改变视频布局或窗口 inset。
 * 控件在两种手势条状态下都避让整个胶囊；只有隐藏手势条时才增加系统安全间距。
 * 视频仍按全屏铺满；关闭功能、弹出键盘、解除绑定或销毁时恢复宿主原有 translationY。
 */
internal class BottomSafeArea(
    private val view: View,
    private val enabled: () -> Boolean,
    private val insets: () -> WindowInsets? = { view.rootWindowInsets },
    private val additionalClearance: () -> Int = { 0 },
    private val systemClearance: () -> Boolean = { true },
    private val bottomLimit: ((Int) -> Int?)? = null,
    private val screenBottom: () -> Int = {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        location[1] + view.height
    },
    private val onOffsetChanged: (View, Int) -> Unit = { _, _ -> },
) : View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener, AutoCloseable {
    private var observer: ViewTreeObserver? = null
    private var closed = false
    private var hostTranslation = 0f
    private var lastTranslation = Float.NaN
    /** 当前由本对象施加的抬高量；0 表示没有改动宿主 translationY。 */
    internal var appliedOffset = 0
        private set

    /** 屏幕位置已包含当前 translation；仅在本对象偏移仍生效时补回宿主原位置。 */
    internal fun hostScreenBottom(): Int {
        val offset = if (view.translationY == lastTranslation) appliedOffset else 0
        return screenBottom() + offset
    }

    fun start() {
        view.addOnAttachStateChangeListener(this)
        if (view.isAttachedToWindow) attach()
    }

    private fun attach() {
        if (observer != null) return
        view.viewTreeObserver.takeIf { it.isAlive }?.let {
            it.addOnPreDrawListener(this)
            observer = it
        }
    }

    private fun detach() {
        observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
        observer = null
    }

    override fun onViewAttachedToWindow(v: View) {
        attach()
        applyNow()
    }

    override fun onViewDetachedFromWindow(v: View) {
        restore()
        detach()
    }

    override fun onPreDraw(): Boolean {
        applyNow()
        return true
    }

    fun refresh() {
        if (closed) return
        if (enabled()) applyNow() else restore()
    }

    internal fun applyNow() {
        if (closed) return
        val current = view.translationY
        val hostChanged = current != lastTranslation
        if (hostChanged) hostTranslation = current
        // If the host replaced our translated value, the current screen position no
        // longer contains last frame's offset and must not be compensated again.
        val offsetInTranslation = if (hostChanged) 0 else appliedOffset
        val reserve = if (enabled()) reserveBottom(offsetInTranslation) else 0
        val target = hostTranslation - reserve
        if (current != target) view.translationY = target
        lastTranslation = target
        appliedOffset = reserve
        onOffsetChanged(view, reserve)
    }

    private fun reserveBottom(offsetInTranslation: Int): Int {
        val input = insets()
        if (input != null && imeVisible(input)) return 0
        bottomLimit?.let { limitOf ->
            if (view.height <= 0 || !view.isAttachedToWindow) return 0
            val hostBottom = screenBottom() + offsetInTranslation
            val limit = limitOf(hostBottom) ?: return 0
            // screenBottom() already includes our translation, so add it back to recover
            // the host's original position before deciding how much lift this frame needs.
            return (hostBottom - limit).coerceAtLeast(0)
        }
        if (input == null) return fallback()
        val system = if (systemClearance()) safeBottomInset(input, view.context) + extraLift(view.context) else 0
        return system + additionalClearance()
    }

    private fun extraLift(context: Context): Int =
        (EXTRA_LIFT_DP * context.resources.displayMetrics.density).toInt()

    private fun fallback(): Int {
        val density = view.resources.displayMetrics.density
        val system = if (systemClearance()) ((MIN_SAFE_BOTTOM_DP + EXTRA_LIFT_DP) * density).toInt() else 0
        return system + additionalClearance()
    }

    private fun restore() {
        val current = view.translationY
        if (current != lastTranslation) hostTranslation = current
        if (current != hostTranslation) view.translationY = hostTranslation
        lastTranslation = hostTranslation
        appliedOffset = 0
        onOffsetChanged(view, 0)
    }

    override fun close() {
        if (closed) return
        closed = true
        restore()
        detach()
        view.removeOnAttachStateChangeListener(this)
    }

    companion object {
        private const val MIN_SAFE_BOTTOM_DP = 12f
        /** 隐藏手势条时在原生安全间距上额外抬高，只平移底栏，不改变其尺寸。 */
        private const val EXTRA_LIFT_DP = 24f

        internal fun imeVisible(insets: WindowInsets): Boolean =
            if (Build.VERSION.SDK_INT >= 30) {
                insets.isVisible(WindowInsets.Type.ime()) ||
                    insets.getInsets(WindowInsets.Type.ime()).bottom > 0
            } else {
                insets.systemWindowInsetBottom > insets.stableInsetBottom
            }

        internal fun safeBottomInset(insets: WindowInsets, context: Context): Int {
            val cutout = insets.displayCutout?.safeInsetBottom ?: 0
            val navigation = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
            } else {
                insets.stableInsetBottom
            }
            val minimum = (MIN_SAFE_BOTTOM_DP * context.resources.displayMetrics.density).toInt()
            return maxOf(navigation, cutout, minimum)
        }
    }
}
