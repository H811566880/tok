package io.github.meiyongai.toki.hook

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import kotlin.math.ceil

/** A generic marker, NOT a national flag; never asks a typeface for a flag glyph. */
internal class RegionIconSpan : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return ceil(paint.textSize * 1.05f).toInt().coerceAtLeast(1)
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val metrics = paint.fontMetrics
        val height = (metrics.descent - metrics.ascent).coerceAtLeast(1f)
        val upper = y + metrics.ascent + height * 0.12f
        val lower = y + metrics.descent - height * 0.12f
        val width = getSize(paint, text, start, end, null).toFloat()
        val left = x + width * 0.12f
        val pole = width * 0.09f
        val path = Path().apply {
            addRect(left, upper, left + pole, lower, Path.Direction.CW)
            moveTo(left + pole, upper)
            lineTo(x + width * 0.90f, upper)
            lineTo(x + width * 0.72f, upper + (lower - upper) * 0.28f)
            lineTo(x + width * 0.90f, upper + (lower - upper) * 0.56f)
            lineTo(left + pole, upper + (lower - upper) * 0.56f)
            close()
        }
        // Copy the styled paint: respect color/alpha, but never leak state to host text.
        val ink = Paint(paint).apply { isAntiAlias = true; style = Paint.Style.FILL; shader = null }
        val save = canvas.save()
        try { canvas.drawPath(path, ink) } finally { canvas.restoreToCount(save) }
    }

    companion object {
        const val PLACEHOLDER = "\uFFFC"
        fun decorate(region: String): CharSequence = SpannableStringBuilder(region).apply {
            append(" ")
            val start = length
            append(PLACEHOLDER)
            setSpan(RegionIconSpan(), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
