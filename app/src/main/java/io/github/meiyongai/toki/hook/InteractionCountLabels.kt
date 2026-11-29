package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Writes exact counts to verified native TextViews; generic icon views get a non-clickable sibling. */
internal object InteractionCountLabels {
    private const val TAG = 0x7f0f0a42
    private data class Entry(val view: WeakReference<View>, val original: CharSequence?, val overlay: Boolean)
    private val labels = WeakHashMap<Any, Entry>()
    internal fun format(count: Long): String = count.coerceAtLeast(0).toString()

    internal fun render(owner: Any, anchor: View?, count: Long?, enabled: Boolean) {
        val old = labels[owner]
        if (!enabled || count == null || count < 0 || anchor == null) { dispose(owner); return }
        if (old?.view?.get() === anchor) {
            if (anchor is TextView) anchor.text = format(count)
            else if (old.overlay) (anchor.parent as? ViewGroup)?.findViewWithTag<TextView>(owner)?.text = format(count)
            return
        }
        dispose(owner)
        if (anchor is TextView) {
            labels[owner] = Entry(WeakReference(anchor), anchor.text.toString(), false)
            anchor.text = format(count)
            return
        }
        val parent = anchor.parent as? ViewGroup ?: return
        val label = TextView(anchor.context).apply {
            tag = owner
            id = TAG
            text = format(count)
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(0, 0, 0, 0)
        }
        parent.addView(label, parent.indexOfChild(anchor) + 1)
        labels[owner] = Entry(WeakReference(anchor), null, true)
    }

    internal fun dispose(owner: Any) {
        labels.remove(owner)?.let { entry ->
            val view = entry.view.get() ?: return
            if (entry.overlay) (view.parent as? ViewGroup)?.findViewWithTag<TextView>(owner)?.let { (it.parent as? ViewGroup)?.removeView(it) }
            else (view as? TextView)?.text = entry.original ?: ""
        }
    }
    internal fun clear() { labels.keys.toList().forEach(::dispose) }
}
