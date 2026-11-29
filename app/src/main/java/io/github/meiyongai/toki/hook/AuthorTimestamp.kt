package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.text.*
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot

/** Owns only a marked timestamp suffix; never rewrites the host nickname or its spans. */
internal class AuthorTimestamp(private val label: TextView) : AutoCloseable {
    private class Suffix
    private var host: CharSequence = clean(label.text)
    private var seconds: Long? = null
    private var config: ConfigSnapshot? = null
    private var writing = false
    private var closed = false
    private var rendered: String? = null
    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (writing || closed) return
            if (s.toString() != rendered) host = clean(s ?: "")
            render()
        }
    }
    init { label.addTextChangedListener(watcher) }
    fun bind(value: Long?) { seconds = value; render() }
    fun configure(value: ConfigSnapshot?) { config = value; render() }
    private fun render() {
        if (closed) return
        val c = config
        val time = if (c?.boolean("publish_metadata_enabled") == true) PublishMetadataRow.format(seconds) else null
        val output = SpannableStringBuilder(host)
        if (time != null && c != null) {
            val start = output.length
            output.append(" · ").append(time)
            if (host is Spanned) {
                val base = host as Spanned
                for (span in base.getSpans(0, base.length, Any::class.java))
                    output.setSpan(span, base.getSpanStart(span), base.getSpanEnd(span), base.getSpanFlags(span))
            }
            output.setSpan(Suffix(), start, output.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            output.setSpan(RelativeSizeSpan(0.8f), start, output.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            style(output, start, c)
        }
        if (label.text.toString() == output.toString() && label.text is Spanned &&
            (label.text as Spanned).getSpans(0,label.length(),Suffix::class.java).isNotEmpty()) return
        writing = true
        try { rendered = output.toString(); label.text = output } finally { writing = false }
    }
    private fun style(text: SpannableStringBuilder, start: Int, c: ConfigSnapshot) {
        val alpha = ((c.string("publish_metadata_opacity", "100")?.toIntOrNull() ?: 100).coerceIn(0,100) * 255 / 100)
        val base = Color.parseColor(c.string("publish_time_color", "#80DEEA"))
        val colors = intArrayOf(Color.RED, 0xFFFF9800.toInt(), Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, 0xFFE040FB.toInt())
        var index = start; var i = 0
        while (index < text.length) {
            val end = index + Character.charCount(Character.codePointAt(text,index))
            val color = if (c.boolean("publish_metadata_rainbow")) colors[i++ % colors.size] else base
            text.setSpan(ForegroundColorSpan((color and 0xFFFFFF) or (alpha shl 24)), index, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            index = end
        }
    }
    override fun close() {
        if (closed) return
        closed = true
        label.removeTextChangedListener(watcher)
        label.text = host
        seconds = null; config = null
    }
    private fun clean(value: CharSequence): CharSequence {
        val result = SpannableStringBuilder(value)
        val spans = result.getSpans(0, result.length, Suffix::class.java)
        for (span in spans.sortedByDescending { result.getSpanStart(it) }) {
            val start = result.getSpanStart(span); val end = result.getSpanEnd(span)
            if (start >= 0 && end >= start) result.delete(start,end)
        }
        return SpannedString(result)
    }
}
