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
    // INLINE_CONTROLLER_BODY
}
