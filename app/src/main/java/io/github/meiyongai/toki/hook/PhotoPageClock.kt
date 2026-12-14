package io.github.meiyongai.toki.hook

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.View
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Photo pages can play audio without ever showing the video seek view. */
internal class PhotoPageClock(player: Class<*>, fragment: Class<*>, aweme: Class<*>,
    private val samples: PlaybackSamples, abi: ProgressClockAbi, private val style: () -> ProgressTimeStyle?) : Runnable {
    private val page = fragment.getMethod("getView")
    private val resumed = fragment.getMethod("isResumed")
    private val visible = fragment.getMethod("isVisible")
    private val current = player.getMethod(abi.current).also { require(it.returnType == aweme) }
    private val panel = player.getMethod(abi.panel)
    private val duration = player.getMethod(abi.postDuration, aweme).also { require(it.returnType == Long::class.javaPrimitiveType) }
    private val position = player.getMethod(abi.position).also { require(it.returnType == Long::class.javaPrimitiveType) }
    private val images = aweme.getMethod("getPhotoModeImageInfo")
    private val stories = StoryClockFilter(aweme)
    private val aid = aweme.getMethod("getAid")
    private val pages = WeakHashMap<Any, WeakReference<Any>>()
    private val handler = Handler(Looper.getMainLooper())
    private var host = WeakReference<View>(null)
    private var label: PhotoLabel? = null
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
        label?.let { host.get()?.overlay?.remove(it) }
        label = null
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
        val window = root.rootView
        if (host.get() !== window || config != applied) hide()
        val view = label ?: PhotoLabel(config, window.resources.displayMetrics).also {
            window.overlay.add(it)
            host = WeakReference(window)
            label = it
            applied = config
        }
        val dp = root.resources.displayMetrics.density
        val tabs = (window as? ViewGroup)?.let { ImmersiveFullScreenHook.tabTop(it) }
        @Suppress("DEPRECATION")
        val inset = window.rootWindowInsets?.systemWindowInsetBottom ?: 0
        val track = photoTrack(VideoTrack.get(window), window.width, window.height, tabs, inset, dp)
        return view.update(text, track)
    }
}

private class PhotoLabel(private val style: ProgressTimeStyle, metrics: android.util.DisplayMetrics) : Drawable() {
    private val paint = clockPaint(style, metrics)
    private val dp = metrics.density
    private val ink = Rect()
    private var text = ""
    fun update(value: String, track: TrackAnchor): Boolean {
        val changed = text != value
        text = value
        if (changed) paint.getTextBounds(value, 0, value.length, ink)
        val fit = placeClock(track.left, track.bottom, (style.left * dp).toInt(), (style.bottom * dp).toInt(),
            ink.width(), ink.height(), track.width, track.height) ?: return false
        if (changed || bounds.left != fit.left - 2 || bounds.top != fit.top - 2) {
            setBounds(fit.left - 2, fit.top - 2, fit.left + ink.width() + 2, fit.top + ink.height() + 3)
            invalidateSelf()
        }
        return true
    }
    override fun draw(canvas: Canvas) {
        canvas.drawText(text, bounds.left + 2f - ink.left, bounds.top + 2f - ink.top, paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal data class TrackAnchor(val width: Int, val height: Int, val left: Int, val bottom: Int) {
    fun matches(w: Int, h: Int) = width == w && height == h
}

internal fun photoTrack(video: TrackAnchor?, width: Int, height: Int, tabs: Int?, inset: Int, dp: Float): TrackAnchor {
    if (video != null && video.matches(width, height)) return video
    val line = photoContentBottom(height, tabs, height, inset, dp)
    return TrackAnchor(width, height, (12 * dp).toInt(), line + kotlin.math.ceil(dp).toInt())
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
