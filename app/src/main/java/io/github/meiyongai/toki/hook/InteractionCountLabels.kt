package io.github.meiyongai.toki.hook

import android.text.Editable
import android.text.TextWatcher
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Reuse the DEX-proven native count slot beside its icon; never guess child order. */
internal object InteractionCountLabels {
    private class Entry(view: TextView, var count: () -> Long?) : TextWatcher {
        val view = WeakReference(view)
        var hostText: CharSequence = view.text.toString()
        private var changing = false
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (changing) return
            hostText = s?.toString().orEmpty()
            refresh()
        }
        fun refresh() {
            val target = view.get() ?: return
            val raw = count()
            val value = if (raw != null && raw >= 0) format(raw) else hostText
            if (target.text.toString() == value.toString()) return
            changing = true
            try { target.text = value } finally { changing = false }
        }
        fun close() {
            view.get()?.let { target ->
                target.removeTextChangedListener(this)
                target.text = hostText
            }
        }
    }
    private val labels = WeakHashMap<Any, Entry>()
    internal fun format(count: Long): String = count.coerceAtLeast(0).toString()
    internal fun render(owner: Any, text: TextView?, count: Long?, enabled: Boolean) =
        renderLive(owner, text, { count }, enabled)

    internal fun renderLive(owner: Any, text: TextView?, count: () -> Long?, enabled: Boolean) {
        val old = labels[owner]
        if (!enabled || text == null) { dispose(owner); return }
        if (old?.view?.get() === text) { old.count = count; old.refresh(); return }
        dispose(owner)
        val entry = Entry(text, count)
        labels[owner] = entry
        text.addTextChangedListener(entry)
        entry.refresh()
    }
    internal fun dispose(owner: Any) { labels.remove(owner)?.close() }
    internal fun clear() { labels.values.toList().forEach { it.close() }; labels.clear() }
}
