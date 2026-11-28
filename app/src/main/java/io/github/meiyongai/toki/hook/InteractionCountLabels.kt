package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Adds exact raw integer labels beside each existing interaction icon without touching its click target. */
internal object InteractionCountLabels {
    private const val TAG = 0x7f0f0a42
    private data class Entry(val parent: WeakReference<ViewGroup>, val view: TextView)
    private val labels = WeakHashMap<Any, Entry>()

    internal fun format(count: Long): String = count.coerceAtLeast(0).toString()
    internal fun render(owner: Any, iconContainer: View?, count: Long?, enabled: Boolean) {
        val old = labels[owner]
        val existing = old?.view
        if (!enabled || count == null || count < 0 || iconContainer == null) {
            existing?.let { (it.parent as? ViewGroup)?.removeView(it) }
            labels.remove(owner)
            return
        }
        val parent = iconContainer.parent as? ViewGroup ?: run {
            existing?.let { (it.parent as? ViewGroup)?.removeView(it) }; labels.remove(owner); return
        }
        if (existing != null && existing.parent === parent && existing.tag == owner) {
            existing.text = format(count)
            return
        }
        existing?.let { (it.parent as? ViewGroup)?.removeView(it) }
        // Attach after the existing clickable icon node. The TextView is explicitly non-clickable
        // and has no listener; original icon and its listener remain intact.
        val label = TextView(iconContainer.context).apply {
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
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        parent.addView(label, parent.indexOfChild(iconContainer) + 1)
        labels[owner] = Entry(WeakReference(parent), label)
    }
    internal fun dispose(owner: Any) {
        labels.remove(owner)?.view?.let { (it.parent as? ViewGroup)?.removeView(it) }
    }
    internal fun clear() {
        labels.values.toList().forEach { it.view.parent?.let { p -> (p as? ViewGroup)?.removeView(it.view) } }
        labels.clear()
    }
}
