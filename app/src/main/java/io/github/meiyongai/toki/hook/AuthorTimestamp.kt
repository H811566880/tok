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
    // INLINE_CONTROLLER_BODY
}
