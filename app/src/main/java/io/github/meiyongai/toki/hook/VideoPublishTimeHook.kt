package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.model.VideoPublishTime
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.util.WeakHashMap

/** Keeps the timestamp outside the host's expandable caption text. */
internal object VideoPublishTimeHook {
    private const val FEATURE = "VideoPublishTimeHook"
    private const val DESC = "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem"
    private const val MODEL = "com.ss.android.ugc.aweme.feed.model."

    private class Binding(var createTime: Long = 0, private var view: java.lang.ref.WeakReference<TimestampView>? = null) {
        var line: TimestampView?
            get() = view?.get()
            set(value) { view = value?.let { java.lang.ref.WeakReference(it) } }
    }

    fun init(module: XposedModule, loader: ClassLoader) {
        val desc = loader.loadClass(DESC)
        val params = loader.loadClass(MODEL + "VideoItemParams")
        val aweme = loader.loadClass(MODEL + "Aweme")
        val getAweme = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val getTime = aweme.getMethod("getCreateTime").apply {
            check(returnType == Long::class.javaPrimitiveType || returnType == Long::class.javaObjectType)
        }
        val getVideo = aweme.getMethod("getVideo")
        val bind = desc.getDeclaredMethod("n4", Any::class.java).apply { check(returnType == Void.TYPE) }
        val created = desc.getDeclaredMethod("onViewCreated", View::class.java)
        val destroyed = desc.getDeclaredMethod("onDestroyView")
        // The native caption frame holds both collapsed and expanded caption variants.
        val captionView = desc.getDeclaredMethod("Sq").apply { check(android.widget.FrameLayout::class.java.isAssignableFrom(returnType)) }
        val bindings = WeakHashMap<Any, Binding>()
        val main = Handler(Looper.getMainLooper())

        fun render(binding: Binding, snapshot: ConfigSnapshot?) {
            val line = binding.line ?: return
            val text = if (snapshot?.boolean(VideoPublishTime.ENABLED) == true) {
                VideoPublishTime.format(binding.createTime)
            } else null
            line.visibility = if (text == null) View.GONE else View.VISIBLE
            line.text = text.orEmpty()
            if (text == null) return
            line.textSize = VideoPublishTime.size(snapshot?.string(VideoPublishTime.SIZE)).toFloat()
            val color = snapshot?.string(VideoPublishTime.COLOR).orEmpty()
            line.rainbow = color == VideoPublishTime.RAINBOW
            line.setTextColor(Color.parseColor(color.takeIf(VideoPublishTime::isSolidColor) ?: VideoPublishTime.DEFAULT_COLOR))
            line.invalidate()
        }

        HookRuntime.onDispose(FEATURE) {
            main.post {
                for (binding in bindings.values) binding.line?.let { (it.parent as? LinearLayout)?.removeView(it) }
                bindings.clear()
            }
        }
        HookRuntime.subscribe(FEATURE) { snapshot ->
            main.post { bindings.values.forEach { render(it, snapshot) } }
        }
        module.trackHook(FEATURE, created, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val owner = checkNotNull(chain.thisObject)
            val root = chain.args[0] as View
            val caption = captionView.invoke(owner) as? View ?: return@intercept result
            val (parent, anchor) = captionParent(root, caption) ?: return@intercept result
            val binding = bindings.getOrPut(owner, ::Binding)
            binding.line?.let { (it.parent as? LinearLayout)?.removeView(it) }
            val line = TimestampView(root).apply { visibility = View.GONE }
            parent.addView(line, parent.indexOfChild(anchor) + 1, LinearLayout.LayoutParams(-1, -2))
            binding.line = line
            render(binding, if (ConfigClient.isReady) ConfigClient.snapshot() else null)
            result
        }
        module.trackHook(FEATURE, bind, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val binding = bindings.getOrPut(checkNotNull(chain.thisObject), ::Binding)
            val item = chain.args[0]?.let { getAweme.invoke(it) }
            binding.createTime = if (item != null && getVideo.invoke(item) != null) {
                (getTime.invoke(item) as? Long) ?: 0L
            } else 0L
            render(binding, if (ConfigClient.isReady) ConfigClient.snapshot() else null)
            result
        }
        module.trackHook(FEATURE, destroyed, requiresConfiguration = false).intercept { chain ->
            bindings.remove(chain.thisObject)?.line?.let { (it.parent as? LinearLayout)?.removeView(it) }
            chain.proceed()
        }
    }

    private fun captionParent(root: View, caption: View): Pair<LinearLayout, View>? {
        var child = caption
        var candidate: Pair<LinearLayout, View>? = null
        while (child !== root) {
            val parent = child.parent as? View ?: return null
            if (parent is LinearLayout && parent.orientation == LinearLayout.VERTICAL) candidate = parent to child
            child = parent
        }
        return candidate
    }

    private class TimestampView(anchor: View) : TextView(anchor.context) {
        var rainbow = false

        init {
            setSingleLine(true)
            setShadowLayer(2f, 0f, 1f, Color.BLACK)
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            if (rainbow) {
                paint.shader = LinearGradient(
                    0f, 0f, paint.measureText(text.toString()).coerceAtLeast(1f), 0f,
                    intArrayOf(0xff52efd1.toInt(), 0xff62a7ff.toInt(), 0xffc28aff.toInt(), 0xffff6496.toInt(), 0xffff8b51.toInt()),
                    null, Shader.TileMode.CLAMP
                )
            }
            try { super.onDraw(canvas) } finally { paint.shader = null }
        }
    }
}
