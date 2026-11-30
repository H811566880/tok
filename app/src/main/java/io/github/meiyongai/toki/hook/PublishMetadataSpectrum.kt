package io.github.meiyongai.toki.hook

import android.graphics.*
import android.os.SystemClock
import android.text.*
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView

/** Draw-only ink: every run shares one pixel-coordinate shader, never a letter palette.
 * No TextView paint, metrics, host span, text, alpha or layout is mutated by a frame. */
internal class PublishMetadataSpectrum(
    private val label: TextView,
    private val clock: () -> Long = SystemClock::uptimeMillis
) : AutoCloseable {
    private var enabled = false
    private var closed = false
    private var observer: ViewTreeObserver? = null
    private var gradient: LinearGradient? = null
    private var preparing = false
    private var lastLayout: Layout? = null
    private var lastText: CharSequence? = null
    private var period = 1f
    private var origin = 0f
    private val matrix = Matrix()
    private val visibleRect = Rect()
    internal var framePosted = false
        private set
    private val frame = Runnable {
        framePosted = false
        if (visible()) { prepare(); label.invalidate(); schedule() } else stop()
    }
    private val draw = ViewTreeObserver.OnPreDrawListener { sync(); true }
    private val layout = ViewTreeObserver.OnGlobalLayoutListener { sync() }
    private val scroll = ViewTreeObserver.OnScrollChangedListener { sync() }
    private val attach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { if (enabled) watch(); sync() }
        override fun onViewDetachedFromWindow(v: View) { unwatch(); stop() }
    }
    init { label.addOnAttachStateChangeListener(attach) }

    /** Preserve all existing spans; owned foreground carriers retain replacement alpha. */
    internal fun decorate(source: CharSequence, rainbow: Boolean, start: Int = 0): CharSequence {
        setEnabled(rainbow)
        if (!rainbow || start !in 0 until source.length) return source
        val result = SpannableStringBuilder(source)
        var index = start
        while (index < result.length) {
            val cp = Character.codePointAt(result, index)
            var end = index + Character.charCount(cp)
            if (cp in 0x1F1E6..0x1F1FF && end < result.length && Character.codePointAt(result, end) in 0x1F1E6..0x1F1FF)
                end += Character.charCount(Character.codePointAt(result, end))
            if (end < result.length && Character.codePointAt(result, end) == 0xFE0F) end++
            val color = sample((index - start).toFloat() / (result.length - start))
            val replacement = result.getSpans(index, end, ReplacementSpan::class.java).isNotEmpty()
            result.setSpan(Ink(color, this, !replacement), index, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            index = end
        }
        return result
    }

    /** One shader over the complete owned range, even though host runs may split it. */
    internal fun createSpan(color: Int, replacement: Boolean = false): ForegroundColorSpan = Ink(color, this, !replacement)

    private class Ink(color: Int, val owner: PublishMetadataSpectrum, val textInk: Boolean) : ForegroundColorSpan(color) {
        override fun updateDrawState(paint: TextPaint) {
            super.updateDrawState(paint)
            if (textInk) owner.shader()?.let { paint.shader = it }
        }
    }
    private fun owned(): List<Ink> {
        val text = label.text as? Spanned ?: return emptyList()
        return text.getSpans(0, text.length, Ink::class.java).filter { it.owner === this }
    }

    internal fun setEnabled(value: Boolean) {
        if (closed) return
        enabled = value
        if (enabled && label.isAttachedToWindow) watch() else { unwatch(); stop() }
        sync()
    }
    private fun watch() {
        val current = label.viewTreeObserver
        if (observer === current) return
        unwatch()
        observer = current
        current.addOnPreDrawListener(draw); current.addOnGlobalLayoutListener(layout); current.addOnScrollChangedListener(scroll)
    }
    private fun unwatch() {
        observer?.takeIf { it.isAlive }?.let {
            it.removeOnPreDrawListener(draw); it.removeOnGlobalLayoutListener(layout); it.removeOnScrollChangedListener(scroll)
        }
        observer = null
    }
    private fun sync() {
        if (visible()) { prepare(); schedule() } else stop()
    }
    private fun visible(): Boolean {
        if (closed || !enabled || !label.isAttachedToWindow || !label.isShown ||
            label.windowVisibility != View.VISIBLE || label.width <= 0 || label.height <= 0 || owned().none { it.textInk && Color.alpha(it.foregroundColor) > 0 }) return false
        for (view in generateSequence<View>(label) { it.parent as? View }) {
            if (!view.alpha.isFinite() || view.alpha <= 0f) return false
            val transition = runCatching { (transitionAlpha?.invoke(view) as? Number)?.toFloat() }.getOrNull()
            if (transition != null && (!transition.isFinite() || transition <= 0f)) return false
        }
        return label.getGlobalVisibleRect(visibleRect) && !visibleRect.isEmpty
    }
    // A positive delay also prevents zero-time frame dispatch from monopolizing a looper.
    // The shader still follows wall-clock phase; no text/layout mutation occurs per frame.
    private fun schedule() { if (!framePosted) { framePosted = true; label.postOnAnimationDelayed(frame, 16L) } }
    private fun stop() {
        label.removeCallbacks(frame); framePosted = false
        gradient = null; lastLayout = null; lastText = null
    }

    private fun prepare() {
        // TextLine measurement can re-enter updateDrawState on this very Ink.
        if (preparing) return
        preparing = true
        try {
            val text = label.text as? Spanned ?: return
            val current = label.layout
            if (gradient == null || lastLayout !== current || lastText !== text) {
                val spans = owned().filter { it.textInk }
                if (spans.isEmpty()) return
                val start = spans.minOf { text.getSpanStart(it) }.coerceAtLeast(0)
                val end = spans.maxOf { text.getSpanEnd(it) }.coerceAtMost(text.length)
                origin = current?.takeIf { it.text.toString() == text.toString() }?.getPrimaryHorizontal(start) ?: 0f
                period = Layout.getDesiredWidth(text, start, end, label.paint).coerceAtLeast(label.textSize * 6f).coerceAtLeast(1f)
                gradient = LinearGradient(origin, 0f, origin + period, 0f, COLORS, null, Shader.TileMode.REPEAT)
                lastLayout = current; lastText = text
            }
            matrix.setTranslate(-phase(clock()) * period, 0f)
            gradient?.setLocalMatrix(matrix)
        } finally { preparing = false }
    }
    private fun shader(): Shader? {
        if (closed || !enabled || !label.isAttachedToWindow) return null
        if (!preparing) prepare()
        return gradient
    }
    override fun close() {
        if (closed) return
        closed = true; enabled = false; unwatch(); stop()
        label.removeOnAttachStateChangeListener(attach)
    }
    companion object {
        internal const val LOOP_MILLIS = 6000L
        private val COLORS = intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED)
        private val transitionAlpha = runCatching { View::class.java.getMethod("getTransitionAlpha") }.getOrNull()
        internal fun phase(millis: Long): Float = Math.floorMod(millis, LOOP_MILLIS).toFloat() / LOOP_MILLIS
        /** Fully saturated interpolation, also used by foreground alpha carriers. */
        internal fun sample(position: Float): Int {
            val value = (position - kotlin.math.floor(position)) * 6f
            val index = value.toInt().coerceIn(0, 5)
            val blend = value - index
            val a = COLORS[index]; val b = COLORS[index + 1]
            fun channel(one: Int, two: Int) = (one + (two - one) * blend).toInt()
            return Color.rgb(channel(Color.red(a), Color.red(b)), channel(Color.green(a), Color.green(b)), channel(Color.blue(a), Color.blue(b)))
        }
    }
}
