package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.text.style.ForegroundColorSpan
import kotlin.math.ceil
import kotlin.math.min

/** Real offline Twemoji pixels; foreground/rainbow RGB never tints the artwork. */
internal class RegionIconSpan(internal val countryCode: String, internal val bitmap: Bitmap) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return ceil(paint.textSize * 1.05f).toInt().coerceAtLeast(1)
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val fm = paint.fontMetrics
        val height = (fm.descent - fm.ascent).coerceAtLeast(1f)
        val width = getSize(paint, text, start, end, null).toFloat()
        val scale = min(width / bitmap.width, height / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val left = x + (width - w) / 2f
        val upper = y + fm.ascent + (height - h) / 2f
        // TextLine applies metric spans, not foreground spans, before ReplacementSpan.draw.
        // Use the final covering foreground alpha as an override, never multiply opacity twice.
        val effectiveAlpha = if (text is Spanned) {
            text.getSpans(start, end, ForegroundColorSpan::class.java)
                .lastOrNull { text.getSpanStart(it) <= start && text.getSpanEnd(it) >= end }
                ?.foregroundColor?.ushr(24) ?: paint.alpha
        } else paint.alpha
        // A fresh paint cannot inherit the host shader/filter/shadow/mask/xfermode.
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = effectiveAlpha; shader = null; colorFilter = null
        }
        canvas.drawBitmap(bitmap, null, RectF(left, upper, left + w, upper + h), ink)
    }

    internal fun sameArtwork(other: RegionIconSpan) = countryCode == other.countryCode && bitmap === other.bitmap

    companion object {
        const val PLACEHOLDER = "\uFFFC"
        private val prefix = Regex("^(?:\\(([A-Z]{2})\\)|（([A-Z]{2})）)")
        fun decorate(context: Context, region: String, assets: RegionFlagAssets? = null): CharSequence {
            // Only the just-formatted region prefix is parsed; never inspect a nickname.
            val match = prefix.find(region) ?: return region
            val code = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val bitmap = if (assets == null) RegionFlagAssets.load(context, code) else assets.bitmap(context, code)
            if (bitmap == null) return region // No fake marker, letters or naked FFFC on failure.
            return SpannableStringBuilder(region).apply {
                append(" ")
                val start = length
                append(PLACEHOLDER)
                setSpan(RegionIconSpan(code, bitmap), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }
}
