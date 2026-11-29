package io.github.meiyongai.toki.hook

import android.text.Editable
import android.view.View
import android.text.TextWatcher
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Reuse the DEX-proven native count slot beside its icon; never guess child order. */
internal object InteractionCountLabels {
    private class Entry(view: View, var count: () -> Long?) : TextWatcher {
        val view = WeakReference(view)
        private val textView get() = view.get() as? TextView
        var hostText: CharSequence = textView?.text?.toString().orEmpty()
        private var changing = false
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (changing) return
            hostText = s?.toString().orEmpty()
            refresh()
        }
        fun refresh() {
            val target = textView ?: return
            val raw = count()
            val value = if (raw != null && raw >= 0) format(raw) else hostText
            if (target.text.toString() == value.toString()) return
            changing = true
            try { target.text = value } finally { changing = false }
        }
        fun close() {
            textView?.let { target ->
                target.removeTextChangedListener(this)
                target.text = hostText
            }
        }
    }
    private val labels = WeakHashMap<Any, Entry>()
    internal fun format(count: Long): String = count.coerceAtLeast(0).toString()
    /** Accept any icon/view anchor; only a verified native TextView receives count text. */
    internal fun render(owner: Any, view: View?, count: Long?, enabled: Boolean) =
        renderLive(owner, view as? TextView, { count }, enabled)

    internal fun renderLive(owner: Any, text: TextView?, count: () -> Long?, enabled: Boolean) {
        val old = labels[owner]
        if (!enabled || text == null) { dispose(owner); return }
        if (old?.view?.get() === text) { old.count = count; old.refresh(); return }
        dispose(owner)
        val entry = Entry(text, count)
        labels[owner] = entry
        (text as? TextView)?.addTextChangedListener(entry)
        entry.refresh()
    }
    internal fun dispose(owner: Any) { labels.remove(owner)?.close() }
    internal fun clear() { labels.values.toList().forEach { it.close() }; labels.clear() }
}
