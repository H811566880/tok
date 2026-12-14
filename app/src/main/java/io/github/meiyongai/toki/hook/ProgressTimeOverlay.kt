package io.github.meiyongai.toki.hook

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import android.view.ViewTreeObserver
import android.widget.AbsSeekBar
import java.lang.ref.WeakReference

internal fun clockPaint(style: ProgressTimeStyle, metrics: android.util.DisplayMetrics) =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor(style.color)
        alpha = style.alpha * 255 / 100
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, style.size.toFloat(), metrics)
        setShadowLayer(2f, 0f, 1f, Color.BLACK)
    }

// Keep only unadjusted coordinates. Applying the current style twice would shift photos.
internal object VideoTrack {
    private val tracks = java.util.WeakHashMap<View, TrackAnchor>()
    fun record(window: View, left: Int, bottom: Int) {
        val old = tracks[window]
        if (old != null && old.matches(window.width, window.height) && old.left == left && old.bottom == bottom) return
        tracks[window] = TrackAnchor(window.width, window.height, left, bottom)
    }
    fun get(window: View) = tracks[window]?.takeIf { it.matches(window.width, window.height) }
}

/** The native bar supplies progress/max. A drawable leaves touch dispatch and layout untouched. */
internal class ProgressTimeOverlay(anchor: View, private val source: Source, private val style: ProgressTimeStyle) :
    Drawable(), View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    class Source(type: Class<*>, controller: Class<*>, aweme: Class<*>, private val panel: java.lang.reflect.Field,
        val abi: ProgressClockAbi) {
        private data class PhotoClock(val current: java.lang.reflect.Method, val position: java.lang.reflect.Method,
            val duration: java.lang.reflect.Method, val images: java.lang.reflect.Method)
        private data class PlayerAccess(val field: java.lang.reflect.Field, val position: java.lang.reflect.Method,
            val photo: PhotoClock?)
        private val player = runCatching {
            val base = controller.classLoader.loadClass("com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel")
            val field = base.getDeclaredField("LLLLLLZ").apply { isAccessible = true }
            PlayerAccess(field, field.type.getMethod("getCurrentPosition"),
                runCatching {
                    PhotoClock(field.type.getMethod(abi.current).also { require(it.returnType == aweme) },
                        field.type.getMethod(abi.position).also { require(it.returnType == Long::class.javaPrimitiveType) },
                        field.type.getMethod(abi.duration).also { require(it.returnType == Long::class.javaPrimitiveType) },
                        aweme.getMethod("getPhotoModeImageInfo"))
                }.getOrNull())
        }.getOrNull()

        val samples = PlaybackSamples()
        private val aid = aweme.getMethod("getAid")
        private val stories = runCatching { StoryClockFilter(aweme) }.getOrNull()
        fun isStory(owner: Any) = current.get(owner)?.let { stories?.matches(it) } == true
        fun position(owner: Any, durationMs: Int, cursor: PlaybackCursor, bar: AbsSeekBar, dragging: Boolean): Long? {
            val post = current.get(owner) ?: return null
            val id = aid.invoke(post) as? String
            val photo = photoValue(owner, post, false)
            return cursor.read(id ?: post, durationMs, if (photo == null) samples.position(id, durationMs) else null,
                photo ?: poll(owner), bar.progress, bar.max, dragging)
        }
        private fun photoValue(owner: Any, post: Any, total: Boolean): Long? {
            val clock = player?.photo ?: return null
            return runCatching {
                if (clock.images.invoke(post) == null) return null
                val active = activePlayer(owner)
                val playing = clock.current.invoke(active) ?: return null
                if (playing !== post) {
                    val id = aid.invoke(post) as? String
                    if (id.isNullOrBlank() || id != aid.invoke(playing)) return null
                }
                val method = if (total) clock.duration else clock.position
                (method.invoke(active) as? Long)?.takeIf { it >= 0 }
            }.getOrNull()
        }
        private fun poll(owner: Any): Long? {
            val access = player ?: return null
            return runCatching { access.position.invoke(activePlayer(owner)) as? Long }.getOrNull()
        }
        private fun activePlayer(owner: Any): Any {
            val access = checkNotNull(player)
            val page = checkNotNull(panel.get(owner))
            check(access.field.declaringClass.isInstance(page))
            return checkNotNull(access.field.get(page))
        }
        private val seek = type.getMethod("getMutableSeekBar").apply {
            require(AbsSeekBar::class.java.isAssignableFrom(returnType))
        }
        private val current = controller.getDeclaredField("LLJLL").apply {
            require(this.type == aweme)
            isAccessible = true
        }
        private val video = aweme.getMethod("getVideo")
        private val duration = video.returnType.getMethod("getDuration")
        fun bar(view: View) = seek.invoke(view) as? AbsSeekBar
        fun duration(owner: Any): Int {
            val post = current.get(owner) ?: return 0
            validDurationMs(photoValue(owner, post, true))?.let { return it }
            val mediaDuration = (video.invoke(post)?.let { duration.invoke(it) } as? Int) ?: 0
            if (mediaDuration > 0) return mediaDuration
            return samples.duration(aid.invoke(post) as? String) ?: 0
        }
    }

    private val track = TrackOpacity()
    private val cursor = PlaybackCursor()
    private val view = WeakReference(anchor)
    private var root = WeakReference<View>(null)
    private val xy = IntArray(2)
    private val origin = IntArray(2)
    private val visible = Rect()
    private val metrics = anchor.resources.displayMetrics
    private val paint = clockPaint(style, metrics)
    private val inkBounds = Rect()
    private var showing = false
    internal fun visibleIn(window: View) = showing && root.get() === window
    private var scheduled = false
    private val tick = Runnable {
        scheduled = false
        if (showing && root.get()?.windowVisibility == View.VISIBLE) onPreDraw()
    }
    private var elapsed = -1L
    private var total = -1L
    private var label = ""
    private var width = 0
    private var owner = WeakReference<Any>(null)

    fun start(controller: Any) {
        owner = WeakReference(controller)
        val anchor = view.get() ?: return
        anchor.addOnAttachStateChangeListener(this)
        if (anchor.isAttachedToWindow) onViewAttachedToWindow(anchor)
    }

    override fun onViewAttachedToWindow(v: View) {
        val host = v.rootView
        root = WeakReference(host)
        host.viewTreeObserver.addOnPreDrawListener(this)
        host.postInvalidateOnAnimation()
    }

    override fun onViewDetachedFromWindow(v: View) {
        root.get()?.let { host ->
            host.removeCallbacks(tick)
            scheduled = false
            if (host.viewTreeObserver.isAlive) host.viewTreeObserver.removeOnPreDrawListener(this)
            host.overlay.remove(this)
        }
        track.restore()
        root.clear()
        showing = false
        elapsed = -1L
    }

    fun close() {
        track.restore()
        view.get()?.let { it.removeOnAttachStateChangeListener(this); onViewDetachedFromWindow(it) }
    }

    override fun onPreDraw(): Boolean {
        val host = root.get() ?: return true
        val anchor = view.get()
        val controller = owner.get()
        if (anchor == null || controller == null) {
            host.viewTreeObserver.removeOnPreDrawListener(this)
            host.overlay.remove(this)
            close()
            return true
        }
        try {
            if (!update(host, anchor, controller) && showing) {
                host.overlay.remove(this)
                showing = false
            }
        } catch (error: Exception) {
            close()
            HookRuntime.count("ProgressBarHook", "时间读取失败")
        }
        return true
    }

    private fun update(host: View, anchor: View, controller: Any): Boolean {
        val bar = source.bar(anchor)
        if (bar == null || !anchor.isShown || !bar.isShown || !bar.getGlobalVisibleRect(visible)) {
            track.restore()
            return false
        }
        val nativeAlpha = track.apply(bar, style.barAlpha, bar.isPressed || anchor.isPressed)
        if (style.alpha == 0 || nativeAlpha <= 0f || (anchor !== bar && anchor.alpha <= 0f)) return false
        // The window overlay does not inherit the current panel's clean-mode visibility.
        if (!ProgressBarHook.allowsClock(anchor)) return false
        if (source.isStory(controller)) return false
        val ms = source.duration(controller)
        val position = source.position(controller, ms, cursor, bar, bar.isPressed || anchor.isPressed)
        val now = playbackSeconds(ms, position, bar.progress, bar.max) ?: return false
        val changed = now != elapsed || total != ms / 1000L
        if (changed) {
            elapsed = now
            total = ms / 1000L
            label = "${clockTime(now)} / ${clockTime(total)}"
            paint.getTextBounds(label, 0, label.length, inkBounds)
            width = inkBounds.width().coerceAtLeast(1)
        }
        host.getLocationInWindow(origin)
        bar.getLocationInWindow(xy)
        val trackLeft = xy[0] - origin[0] + bar.paddingLeft
        val trackBottom = xy[1] - origin[1] + bar.paddingTop +
            (bar.height - bar.paddingTop - bar.paddingBottom + 1) / 2 + kotlin.math.ceil(metrics.density).toInt()
        val height = inkBounds.height().coerceAtLeast(1)
        val fit = placeClock(trackLeft, trackBottom, (style.left * metrics.density).toInt(),
            (style.bottom * metrics.density).toInt(), width, height, host.width, host.height) ?: return false
        if (trackLeft in 0 until host.width && trackBottom in 1..host.height) {
            VideoTrack.record(host, trackLeft, trackBottom)
        }
        val right = fit.left + width
        val bottom = fit.top + height
        if (bounds.left != fit.left - 2 || bounds.top != fit.top - 2 || bounds.right != right + 2 ||
            bounds.bottom != bottom + 3) {
            invalidateSelf()
            setBounds(fit.left - 2, fit.top - 2, right + 2, bottom + 3)
            invalidateSelf()
        }
        if (!showing) {
            host.overlay.add(this)
            showing = true
        } else if (changed) invalidateSelf()
        if (!scheduled && host.windowVisibility == View.VISIBLE) scheduled = host.postDelayed(tick, 250L)
        return true
    }

    override fun draw(canvas: Canvas) {
        val saved = canvas.save()
        canvas.translate(bounds.left + 2f, bounds.top + 2f)
        canvas.drawText(label, -inkBounds.left.toFloat(), -inkBounds.top.toFloat(), paint)
        canvas.restoreToCount(saved)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Only change the seek view's paint opacity. Preserve touch dispatch and the host fade. */
internal class TrackOpacity {
    private var target = WeakReference<View>(null)
    private var original = 1f
    private var written = Float.NaN

    fun apply(bar: View, percent: Int, dragging: Boolean): Float {
        if (target.get() !== bar) {
            restore()
            target = WeakReference(bar)
        }
        if (bar.alpha != written) original = bar.alpha
        val desired = if (dragging) original else original * (percent / 100f)
        if (bar.alpha != desired) bar.alpha = desired
        written = desired
        return original
    }

    fun restore() {
        target.get()?.let { if (it.alpha == written && it.alpha != original) it.alpha = original }
        target.clear()
        written = Float.NaN
    }
}
