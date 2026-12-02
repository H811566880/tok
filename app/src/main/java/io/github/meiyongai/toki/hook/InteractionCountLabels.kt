package io.github.meiyongai.toki.hook

import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Local observers on DEX-verified count views only; no global text hooks or icon overlays. */
internal object InteractionCountLabels {
    private val labels = WeakHashMap<Any, Entry>()
    internal fun format(count: Long): String = count.coerceAtLeast(0).toString()
    private class Entry(view: TextView, var count: () -> Long?, val alive: () -> Boolean) : TextWatcher {
        val view = WeakReference(view)
        var host: CharSequence = android.text.SpannedString(view.text)
        var writing = false
        var active = true
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            if (!writing && active) host = android.text.SpannedString(s ?: "")
        }
        override fun afterTextChanged(s: Editable?) {
            if (!writing && active) apply()
        }
        fun apply() {
            val target = view.get() ?: return
            val value = if (alive()) count() else null
            val text = if (value != null && value >= 0) format(value) else host
            if (target.text.toString() == text.toString()) return
            writing = true
            try { target.text = text } finally { writing = false }
        }
        fun close() {
            active = false
            val target = view.get() ?: return
            target.removeTextChangedListener(this)
            target.text = host
        }
    }
    internal fun observe(owner: Any, anchor: View?, enabled: Boolean, alive: () -> Boolean, count: () -> Long?) {
        if (!enabled || anchor !is TextView) { dispose(owner); return }
        val old = labels[owner]
        if (old?.view?.get() === anchor) { old.count = count; old.apply(); return }
        dispose(owner)
        // Recycled controls may change component owner; there must only be one writer per view.
        labels.keys.toList().filter { labels[it]?.view?.get() === anchor }.forEach(::dispose)
        val entry = Entry(anchor, count, alive)
        labels[owner] = entry
        anchor.addTextChangedListener(entry)
        entry.apply()
    }
    internal fun render(owner: Any, anchor: View?, count: Long?, enabled: Boolean) {
        observe(owner, anchor, enabled && count != null && count >= 0, { true }) { count }
    }
    internal fun dispose(owner: Any) { labels.remove(owner)?.close() }
    internal fun clear() { labels.keys.toList().forEach(::dispose) }
}
