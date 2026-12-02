package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.text.*
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot

/** Owns only a marked time/region suffix; never rewrites the host nickname or its spans. */
internal class AuthorTimestamp(private val label: TextView, observeAttachment: Boolean = false) : AutoCloseable {
    private val spectrum = PublishMetadataSpectrum(label)
    private class Suffix { val styles = mutableListOf<Any>() }
    private var host: CharSequence = clean(label.text)
    private var seconds: Long? = null
    private var creatorRegion: String? = null
    private var config: ConfigSnapshot? = null
    private var writing = false
    private var closed = false
    private var suspended = observeAttachment && !label.isAttachedToWindow
    private var rendered: String? = null
    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (writing || closed || suspended) return
            // A marked copy may have identical characters but newly supplied host spans.
            // An unmarked toString() reset must still not adopt our timestamp as a name.
            if (s.toString() != rendered || (s?.getSpans(0, s.length, Suffix::class.java)?.isNotEmpty() == true))
                host = clean(s ?: "")
            render()
        }
    }
    // The view, not the weak registry, owns this listener and keeps a paused controller alive.
    private val attachmentListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { resumeAfterAttach() }
        override fun onViewDetachedFromWindow(v: View) { pauseForDetach() }
    }
    init {
        if (observeAttachment) label.addOnAttachStateChangeListener(attachmentListener)
        if (!suspended) label.addTextChangedListener(watcher)
    }
    private fun pauseForDetach() {
        if (closed || suspended) return
        host = clean(label.text)
        suspended = true
        spectrum.setEnabled(false)
        label.removeTextChangedListener(watcher)
        label.text = host
    }
    private fun resumeAfterAttach() {
        if (closed || !suspended) return
        host = clean(label.text)
        suspended = false
        label.addTextChangedListener(watcher)
        render()
    }
    fun bind(value: Long?, authorRegion: String? = null) {
        seconds = value
        creatorRegion = authorRegion?.trim()?.takeIf { PublishMetadataRow.formatRegion(it, null) != null }
        render()
    }
    fun configure(value: ConfigSnapshot?) { config = value; render() }
    internal fun hasVisibleTime(): Boolean =
        !closed && !suspended && label.isAttachedToWindow && label.isShown &&
            config?.boolean("publish_metadata_enabled") == true && PublishMetadataRow.format(seconds) != null &&
            (label.text as? Spanned)?.let { it.getSpans(0, it.length, Suffix::class.java).isNotEmpty() } == true
    private fun render() {
        if (closed || suspended) return
        val c = config
        val time = if (c?.boolean("publish_metadata_enabled") == true) PublishMetadataRow.format(seconds) else null
        spectrum.setEnabled(time != null && c?.boolean("publish_metadata_rainbow") == true)
        val output = SpannableStringBuilder(host)
        if (time != null && c != null) {
            val start = output.length
            output.append(" · ").append(time)
            val regionStart = output.length
            creatorRegion?.let { PublishMetadataRow.formatRegion(it, c.string("publish_metadata_locale", "system")) }
                ?.let { output.append("  ·  ").append(RegionIconSpan.decorate(label.context, it)) }
            if (host is Spanned) {
                val base = host as Spanned
                for (span in base.getSpans(0, base.length, Any::class.java))
                    output.setSpan(span, base.getSpanStart(span), base.getSpanEnd(span), base.getSpanFlags(span))
            }
            val suffix = Suffix()
            suffix.styles.addAll(output.getSpans(regionStart, output.length, RegionIconSpan::class.java).filter {
                output.getSpanStart(it) >= regionStart && output.getSpanEnd(it) == output.length
            })
            output.setSpan(suffix, start, output.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val size = RelativeSizeSpan(0.8f)
            suffix.styles += size
            output.setSpan(size, start, output.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            style(output, start, c, suffix)
        }
        writing = true
        try { rendered = output.toString(); label.text = output } finally { writing = false }
    }
    private fun style(text: SpannableStringBuilder, start: Int, c: ConfigSnapshot, suffix: Suffix) {
        val alpha = ((c.string("publish_metadata_opacity", "100")?.toIntOrNull() ?: 100).coerceIn(0,100) * 255 / 100)
        val base = Color.parseColor(c.string("publish_time_color", "#80DEEA"))
        var index = start
        while (index < text.length) {
            val cp = Character.codePointAt(text,index)
            val end = index + Character.charCount(cp)
            var spanEnd = if (cp in 0x1F1E6..0x1F1FF && end < text.length && Character.codePointAt(text,end) in 0x1F1E6..0x1F1FF)
                end + Character.charCount(Character.codePointAt(text,end)) else end
            if (spanEnd > end && spanEnd < text.length && Character.codePointAt(text,spanEnd) == 0xFE0F)
                spanEnd += Character.charCount(0xFE0F)
            val rainbow = c.boolean("publish_metadata_rainbow")
            val rgb = if (rainbow) PublishMetadataSpectrum.sample((index - start).toFloat() / (text.length - start)) else base
            val color = (rgb and 0xFFFFFF) or (alpha shl 24)
            val span = if (rainbow) spectrum.createSpan(color, text.getSpans(index, spanEnd, android.text.style.ReplacementSpan::class.java).isNotEmpty())
                else ForegroundColorSpan(color)
            suffix.styles += span
            text.setSpan(span, index, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            index = spanEnd
        }
    }
    override fun close() {
        if (closed) return
        closed = true
        spectrum.close()
        label.removeOnAttachStateChangeListener(attachmentListener)
        label.removeTextChangedListener(watcher)
        // The host can rename or restyle while our watcher is suspended.
        host = clean(label.text)
        label.text = host
        seconds = null; creatorRegion = null; config = null
    }
    private fun clean(value: CharSequence): CharSequence {
        val result = SpannableStringBuilder(value)
        val spans = result.getSpans(0, result.length, Suffix::class.java)
        for (span in spans.sortedByDescending { result.getSpanStart(it) }) {
            val start = result.getSpanStart(span); val end = result.getSpanEnd(span)
            // Remove only our styles, even if the host expanded their span bounds.
            span.styles.forEach { result.removeSpan(it) }
            result.removeSpan(span)
            if (start >= 0 && end >= start) result.delete(start,end)
        }
        return SpannedString(result)
    }
}
