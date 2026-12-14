package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Photo pages can play audio without ever showing the video seek view. */
internal class PhotoPageClock(player: Class<*>, fragment: Class<*>, aweme: Class<*>,
    private val samples: PlaybackSamples, private val style: () -> ProgressTimeStyle?) : Runnable {
    private val page = fragment.getMethod("getView")
    private val resumed = fragment.getMethod("isResumed")
    private val visible = fragment.getMethod("isVisible")
    private val current = player.getMethod("LJ")
    private val panel = player.getMethod("LJJIZ")
    private val duration = player.getMethod("LLLILZLLLI", aweme)
    private val position = player.getMethod("LJIJJ")
    private val images = aweme.getMethod("getPhotoModeImageInfo")
    private val stories = StoryClockFilter(aweme)
    private val aid = aweme.getMethod("getAid")
    private val pages = WeakHashMap<Any, WeakReference<Any>>()
    private val handler = Handler(Looper.getMainLooper())
    private var host = WeakReference<ViewGroup>(null)
    private var label = WeakReference<TextView>(null)
    private var applied: ProgressTimeStyle? = null

    fun attach(owner: Any, screen: Any) {
        pages[owner] = WeakReference(screen)
        refresh()
    }
    fun refresh() {
        handler.removeCallbacks(this)
        handler.post(this)
    }
    fun close() {
        handler.removeCallbacks(this)
        pages.clear()
        hide()
    }
    private fun hide() {
        label.get()?.let { host.get()?.overlay?.remove(it) }
        label.clear()
        host.clear()
    }
    override fun run() {
        val config = style()
        if (config == null || config.alpha == 0 || pages.isEmpty()) return hide()
        val shown = pages.entries.toList().any { (owner, ref) ->
            val screen = ref.get() ?: return@any false
            runCatching { render(owner, screen, config) }.getOrDefault(false)
        }
        if (!shown) hide()
        handler.postDelayed(this, if (shown) 250L else 600L)
    }
    private fun render(owner: Any, screen: Any, config: ProgressTimeStyle): Boolean {
        if (resumed.invoke(screen) != true || visible.invoke(screen) != true) return false
        val root = page.invoke(screen) as? ViewGroup ?: return false
        if (!root.isShown || !root.hasWindowFocus() || !root.getGlobalVisibleRect(android.graphics.Rect())) return false
        val post = current.invoke(owner) ?: return false
        if (images.invoke(post) == null || stories.matches(post)) return false
        if (ProgressBarHook.hasVisibleClock(root.rootView)) return false
        val list = panel.invoke(owner) ?: return false
        if (!clockAllowed(AutoCleanModeHook.isCleanActive(list)) {
                ConfigClient.getBoolean(ProgressBarHook.KEY_ALWAYS_SHOW_PROGRESS_BAR)
            }) return false
        val id = aid.invoke(post) as? String
        val total = runCatching { validDurationMs(duration.invoke(owner, post)) }.getOrNull() ?: samples.duration(id)
        val now = runCatching { position.invoke(owner) as? Long }.getOrNull()?.takeIf { it >= 0 }
            ?: total?.let { samples.position(id, it) }
        val text = photoClockLabel(now, total) ?: return false
        if (host.get() !== root || config != applied) hide()
        val view = label.get() ?: TextView(root.context).apply {
            setTextColor(Color.parseColor(config.color))
            includeFontPadding = false
            textSize = config.size.toFloat()
            alpha = config.alpha / 100f
            setShadowLayer(2f, 0f, 1f, Color.BLACK)
            root.overlay.add(this)
            host = WeakReference(root)
            label = WeakReference(this)
            applied = config
        }
        if (view.text != text) view.text = text
        view.measure(0, 0)
        val dp = root.resources.displayMetrics.density
        val tabs = ImmersiveFullScreenHook.tabTop(root)
        val window = root.rootView
        val xy = IntArray(2)
        root.getLocationInWindow(xy)
        @Suppress("DEPRECATION")
        val inset = window.rootWindowInsets?.systemWindowInsetBottom ?: 0
        val bottom = photoContentBottom(root.height, tabs, window.height - xy[1], inset, dp)
        val fit = placeClock((8 * dp).toInt(), bottom - view.measuredHeight - (2 * dp).toInt(),
            (config.left * dp).toInt(), (config.bottom * dp).toInt(), view.measuredWidth, view.measuredHeight,
            root.width, bottom) ?: return false
        view.layout(fit.left, fit.top, fit.left + view.measuredWidth, fit.top + view.measuredHeight)
        return true
    }
}

// All feed entry points can extend behind the bottom controls. Subtract the fallback
// from the window once, then clip to the page if it already ends above the controls.
internal fun photoContentBottom(height: Int, tabTop: Int?, windowBottom: Int, inset: Int, dp: Float): Int {
    val safe = (windowBottom - inset).coerceAtLeast(0)
    val boundary = tabTop?.takeIf { it in 1 until safe } ?: (safe - (52 * dp).toInt())
    return boundary.coerceIn(0, height)
}

internal class StoryClockFilter(type: Class<*>) {
    private val flag = type.getMethod("getIsTikTokStory")
    private val preview = type.getMethod("getUserStory")
    private val story = type.getMethod("getStory")
    private val converted = type.getMethod("getIsStoryToNormal")

    fun matches(post: Any): Boolean = converted.invoke(post) != true &&
        (flag.invoke(post) == true || preview.invoke(post) != null || story.invoke(post) != null)
}

internal fun photoClockLabel(position: Long?, duration: Int?): String? {
    if (position == null && duration == null) return null
    val elapsed = position?.let { clockTime(it / 1000) } ?: "--:--"
    val total = duration?.let { clockTime(it / 1000L) } ?: "--:--"
    return "$elapsed / $total"
}
