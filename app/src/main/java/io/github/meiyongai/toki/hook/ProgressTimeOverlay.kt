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
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AbsSeekBar
import java.lang.ref.WeakReference

/** The native bar supplies progress/max. A drawable leaves touch dispatch and layout untouched. */
internal class ProgressTimeOverlay(anchor: View, private val source: Source, private val style: ProgressTimeStyle) :
    Drawable(), View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    class Source(type: Class<*>, controller: Class<*>, aweme: Class<*>) {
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
            val media = video.invoke(post) ?: return 0
            return duration.invoke(media) as Int
        }
    }

    private val view = WeakReference(anchor)
    private var root = WeakReference<View>(null)
    private val xy = IntArray(2)
    private val origin = IntArray(2)
    private val visible = Rect()
    private val metrics = anchor.resources.displayMetrics
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { ink ->
        ink.color = Color.parseColor(style.color)
        ink.alpha = style.alpha * 255 / 100
        ink.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, style.size.toFloat(), metrics)
        ink.setShadowLayer(2f, 0f, 1f, Color.BLACK)
    }
    private val inkBounds = Rect()
    private var showing = false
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
            if (host.viewTreeObserver.isAlive) host.viewTreeObserver.removeOnPreDrawListener(this)
            host.overlay.remove(this)
        }
        releaseRow()
        candidate = null
        nextScan = 0L
        root.clear()
        showing = false
        elapsed = -1L
    }

    fun close() {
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
            if (!update(host, anchor, controller)) {
                if (!reserved && boundRow != null) releaseRow()
                if (!showing) return true
                host.overlay.remove(this)
                showing = false
            }
        } catch (error: Exception) {
            close()
            HookRuntime.count("ProgressBarHook", "时间读取失败")
        }
        return true
    }

    private val occupied = ArrayList<TimeObstacle>()
    private val location = IntArray(2)
    private val clearance = kotlin.math.ceil(metrics.density).toInt().coerceAtLeast(3)
    private var nextScan = 0L
    private val token = Any()
    private var boundRow: PublishMetadataRow? = null
    private var candidate: PublishMetadataRow? = null
    private var reserved = false
    private var lastTrack = -1
    private var lastWidth = -1
    private fun releaseRow() {
        boundRow?.releaseClock(token)
        boundRow = null
    }

    private fun collectControls(v: View, bar: View, top: Int, bottom: Int) {
        if (v === bar || v.visibility != View.VISIBLE || v.alpha <= 0f || v.width == 0 || v.height == 0) return
        v.getLocationInWindow(location)
        val y = location[1] - origin[1]
        if (y >= bottom + clearance || y + v.height <= top - clearance) return
        val metadata = v.tag as? PublishMetadataRow
        if (metadata != null && y + v.height <= bottom + clearance && v.getGlobalVisibleRect(visible)) {
            candidate = metadata
            return
        }
        if (v is ViewGroup && v.childCount > 0) {
            for (i in 0 until v.childCount) collectControls(v.getChildAt(i), bar, top, bottom)
        } else if (v.height <= 96 * metrics.density &&
            (v is android.widget.ImageView || v is android.widget.TextView || v.isClickable ||
                v.contentDescription != null || v.background != null && v.width <= 64 * metrics.density)) {
            val x = location[0] - origin[0]
            occupied.add(TimeObstacle(x - clearance, y - clearance, x + v.width + clearance, y + v.height + clearance))
        }
    }

    private fun update(host: View, anchor: View, controller: Any): Boolean {
        reserved = false
        if (style.alpha == 0 || !anchor.isShown || anchor.alpha <= 0f || !anchor.getGlobalVisibleRect(visible)) return false
        val bar = source.bar(anchor) ?: return false
        if (!bar.isShown || bar.alpha <= 0f || !bar.getGlobalVisibleRect(visible)) return false
        val ms = source.duration(controller)
        val now = progressSeconds(ms, bar.progress, bar.max) ?: return false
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
        val track = xy[1] - origin[1] + bar.paddingTop +
            (bar.height - bar.paddingTop - bar.paddingBottom) / 2 - clearance
        val height = inkBounds.height().coerceAtLeast(1)
        val tick = android.os.SystemClock.uptimeMillis()
        if (changed || track != lastTrack || tick >= nextScan || lastWidth != host.width ||
            candidate?.clockAnchor?.isShown == false) {
            occupied.clear()
            candidate = null
            collectControls(host, bar, track - (120 * metrics.density).toInt() - height, track)
            nextScan = tick + 250L
            lastTrack = track
            lastWidth = host.width
        }
        val row = candidate
        if (boundRow !== row) {
            boundRow?.releaseClock(token)
            boundRow = row
        }
        val gap = kotlin.math.ceil(8 * metrics.density).toInt()
        val offset = (style.bottom * metrics.density).toInt()
        val text = row?.clockAnchor
        text?.getLocationInWindow(location)
        val top = if (text != null) location[1] - origin[1] + (text.baseline + inkBounds.top - offset).coerceAtLeast(0)
            else track - height - gap - offset
        val edge = clockRight(host.width, top, height, occupied)
        val left = edge - width - (style.left * metrics.density).toInt()
        if (!clockFits(left, top, width, height, track, occupied)) return false
        if (row != null && text != null) {
            val start = location[0] - origin[0] + text.compoundPaddingLeft
            if (left <= start + gap) return false
            reserved = true
            row.reserveClock(token, left - gap - start)
            if (!row.clockReady()) return false
        }
        val fit = TimePlacement(left, top)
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
