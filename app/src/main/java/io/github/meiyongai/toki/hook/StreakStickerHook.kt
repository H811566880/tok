package io.github.meiyongai.toki.hook

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigSchema
import java.util.WeakHashMap

/** 点按打开原生面板，长按在支持的版本中配置每日续火。 */
internal object StreakStickerHook {
    private const val OWNER = "com.ss.android.ugc.aweme.im.chatroom.input.components.stickerbtn.InputEmojiButtonUIAssem"
    private val bound = WeakHashMap<View, Boolean>()

    fun init(module: XposedModule, loader: ClassLoader) {
        val method = loader.loadClass(OWNER).getDeclaredMethod("onViewCreated", View::class.java)
        module.trackHook("StreakStickerHook", method).intercept { chain ->
            val anchor = chain.args[0] as? View
            val result = chain.proceed()
            if (anchor != null && bound.put(anchor, true) == null) {
                val binding = Binding(anchor)
                anchor.addOnAttachStateChangeListener(binding)
                if (anchor.isAttachedToWindow) binding.onViewAttachedToWindow(anchor)
            }
            result
        }
    }

    private class Binding(private val anchor: View) : View.OnAttachStateChangeListener,
        ViewTreeObserver.OnGlobalLayoutListener {
        private val size = (40 * anchor.resources.displayMetrics.density).toInt()
        private val point = IntArray(2)
        private var root: ViewGroup? = null
        private val flame = TextView(anchor.context).apply {
            text = "🔥"
            textSize = 19f
            gravity = Gravity.CENTER
            // Keep the accessible label language-neutral; the system reads the flame emoji in its active locale.
            contentDescription = "🔥"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xfffce7dc.toInt()) }
            elevation = resources.displayMetrics.density * 3
            visibility = View.GONE
            setOnClickListener {
                if (available() && anchor.hasWindowFocus()) anchor.performClick()
            }
            setOnLongClickListener { available() && anchor.hasWindowFocus() && StreakAuto.settings(anchor) }
        }

        private fun available() = anchor.isAttachedToWindow && anchor.isShown && anchor.isEnabled &&
            anchor.hasOnClickListeners() && anchor.alpha > 0f && ConfigClient.getBoolean(ConfigSchema.STREAK_STICKER)

        override fun onViewAttachedToWindow(v: View) {
            v.post { if (v.isAttachedToWindow) mount(v) }
        }

        private fun mount(v: View) {
            val content = v.rootView.findViewById<View>(android.R.id.content) as? android.widget.FrameLayout ?: return
            if (root != null) return
            (flame.parent as? ViewGroup)?.removeView(flame)
            root = content
            content.addView(flame, android.widget.FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.LEFT))
            v.viewTreeObserver.addOnGlobalLayoutListener(this)
            onGlobalLayout()
        }

        override fun onGlobalLayout() {
            val content = root ?: return
            content.getLocationInWindow(point)
            val left = point[0]
            val top = point[1]
            anchor.getLocationInWindow(point)
            val x = point[0] - left + (anchor.width - size) / 2
            val y = point[1] - top - size * 3 / 2
            if (available() && x >= 0 && x + size <= content.width && y >= 0 && y + size <= content.height) {
                flame.x = x.toFloat()
                flame.y = y.toFloat()
                flame.visibility = View.VISIBLE
            } else flame.visibility = View.GONE
        }

        override fun onViewDetachedFromWindow(v: View) {
            root?.viewTreeObserver?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            val parent = root
            root = null
            parent?.post { if (root == null) parent.removeView(flame) }
            flame.visibility = View.GONE
        }
    }
}
