package io.github.meiyongai.toki.hook

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import java.lang.ref.WeakReference
import java.util.Collections
import io.github.libxposed.api.XposedModule
import java.util.WeakHashMap

/** TikTok 47.8.3 LongPressLayout dispatches its recognized hold to the cell interceptor. */
internal object FeedCornerGesture {
    const val KEY = "feed_corner_long_press"
    private data class Press(val x: Float, val y: Float, val source: WeakReference<View>)

    fun install(module: XposedModule, loader: ClassLoader, cellType: Class<*>,
        enabled: () -> Boolean, eligible: (Any) -> Boolean, toggle: (Any) -> Unit) {
        // These are the 47.8.3 contracts. Resolve the complete shape before installing either hook.
        val area = loader.loadClass("X.04TT")
        val setter = area.methods.single { it.name == "setLongPressInterceptor" && it.parameterCount == 1 }
        val interceptor = setter.parameterTypes.single()
        val owner = area.declaredFields.single { it.type == interceptor }.apply { isAccessible = true }
        val callback = interceptor.methods.single { it.parameterCount == 0 && it.returnType == Boolean::class.javaPrimitiveType }
        val hold = cellType.getDeclaredMethod(callback.name).also {
            check(interceptor.isAssignableFrom(cellType) && it.returnType == callback.returnType)
        }
        val touch = area.getDeclaredMethod("onTouchEvent", MotionEvent::class.java)
        val video = cellType.getMethod("getVideoView")
        val aweme = cellType.getMethod("getAweme")
        val isPhotoMode = loader.loadClass("com.ss.android.ugc.aweme.feed.model.AwemeExtKt")
            .getMethod("isPhotoMode", aweme.returnType)
        val getVideo = aweme.returnType.getMethod("getVideo")
        val presses = WeakHashMap<Any, Press>()
        val card = runCatching { cellType.getDeclaredField("x").apply { isAccessible = true } }.getOrNull()
        val shareViews = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        val shareAssem = runCatching {
            loader.loadClass("com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem")
        }.getOrNull()
        if (card != null && shareAssem != null) {
            val bind = shareAssem.getMethod("onViewCreated", View::class.java)
            module.trackHook("AutoCleanModeHook", bind, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                if (shareAssem.isInstance(chain.thisObject)) shareViews.add(chain.args[0] as View)
                result
            }
        }
        module.trackHook("AutoCleanModeHook", touch, requiresConfiguration = false).intercept { chain ->
            if (enabled()) {
                val source = chain.thisObject!!
                val cell = owner.get(source)
                val event = chain.args[0] as MotionEvent
                if (cellType.isInstance(cell)) when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> presses[cell] = Press(event.rawX, event.rawY, WeakReference(source as View))
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> presses.remove(cell)
                }
            }
            chain.proceed()
        }
        module.trackHook("AutoCleanModeHook", hold, requiresConfiguration = false).intercept { chain ->
            val native = chain.proceed()
            val cell = chain.thisObject!!
            val press = if (enabled()) presses.remove(cell) else null
            if (native == true || press == null || !eligible(cell)) return@intercept native
            val item = aweme.invoke(cell) ?: return@intercept native
            val photo = isPhotoMode.invoke(null, item) == true
            if (!photo && getVideo.invoke(item) == null) return@intercept native
            val surface = if (photo) press.source.get() else video.invoke(cell) as? View
            if (surface == null) return@intercept native
            if (!surface.isAttachedToWindow || !surface.hasWindowFocus() || !surface.isShown) return@intercept native
            val bounds = Rect()
            if (!surface.getLocalVisibleRect(bounds)) return@intercept native
            val location = IntArray(2)
            surface.getLocationOnScreen(location)
            bounds.offset(location[0], location[1])
            if (press.x < bounds.left || press.x >= bounds.right || press.y < bounds.top || press.y >= bounds.bottom) {
                return@intercept native
            }
            val right = press.x >= bounds.exactCenterX()
            val bottom = press.y >= bounds.exactCenterY()
            when {
                !right && bottom -> {
                    val root = card?.get(cell) as? View ?: return@intercept native
                    if (findShareButton(root, surface, shareViews) == null) return@intercept native
                    showDownloadMenu(surface, photo) {
                        if (enabled() && eligible(cell) && aweme.invoke(cell) === item) {
                            findShareButton(root, surface, shareViews)?.performClick() == true
                        } else false
                    }
                }
                !photo && right && bottom -> { toggle(cell); true }
                !photo && !right && !bottom -> showSettings(surface) || native == true
                else -> native
            }
        }
    }

    private fun findShareButton(card: View, surface: View, boundViews: Set<View>): View? {
        if (!surface.isAttachedToWindow || !belongsTo(surface, card)) return null
        val slot = boundViews.singleOrNull {
            it.isAttachedToWindow && it.isShown && it.isEnabled && belongsTo(it, card)
        } ?: return null
        if (slot.isClickable && slot.hasOnClickListeners()) return slot
        val group = slot as? ViewGroup ?: return null
        return (0 until group.childCount).map(group::getChildAt).singleOrNull {
            it.isShown && it.isEnabled && it.isClickable && it.hasOnClickListeners()
        }
    }

    private fun showDownloadMenu(anchor: View, photo: Boolean, openShare: () -> Boolean): Boolean = try {
        val locale = anchor.resources.configuration.locales[0]
        val label = when {
            locale?.language != "zh" -> if (photo) "Share / save photos" else "Share / save video"
            locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO") ->
                if (photo) "分享／儲存照片" else "分享／儲存影片"
            else -> if (photo) "分享或保存照片" else "分享或保存视频"
        }
        PopupMenu(anchor.context, anchor).apply {
            menu.add(label)
            setOnMenuItemClickListener { runCatching(openShare).getOrDefault(false) }
            show()
        }
        true
    } catch (_: RuntimeException) {
        false
    }

    private fun belongsTo(view: View, ancestor: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }

    private fun showSettings(anchor: View): Boolean = try {
        PopupMenu(anchor.context, anchor).apply {
            val chinese = anchor.resources.configuration.locales[0]?.language == "zh"
            menu.add(if (chinese) "tok 设置" else "tok Settings")
            setOnMenuItemClickListener {
                try {
                    anchor.context.startActivity(Intent().setClassName(
                        "io.github.meiyongai.toki", "io.github.meiyongai.toki.ui.MainActivity"
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                    return@setOnMenuItemClickListener false
                }
                true
            }
            show()
        }
        true
    } catch (_: RuntimeException) {
        false
    }
}
