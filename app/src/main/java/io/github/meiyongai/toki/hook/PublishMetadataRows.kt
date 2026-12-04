package io.github.meiyongai.toki.hook

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** One registry for desc, cell AND author. Never key rows by individual Assem owners. */
internal object PublishMetadataRows {
    private class Entry(val container: WeakReference<LinearLayout>, val row: WeakReference<PublishMetadataRow>,
                        val fallback: Boolean, val detach: View.OnAttachStateChangeListener)
    private val rows = WeakHashMap<View, Entry>()
    private val owners = WeakHashMap<Any, WeakReference<View>>()

    // Stop before list/window boundaries: two simultaneously mounted videos must not share a row.
    private fun ancestors(view: View) = generateSequence(view) { it.parent as? View }.take(6).takeWhile {
        it.id != android.R.id.content && !it.javaClass.name.let { n ->
            n.contains("RecyclerView") || n.contains("ViewPager") || n.contains("DecorView")
        }
    }
    private fun uniqueAuthor(view: View, layout: PublishMetadataLayoutSpec): View? {
        var result: View? = null; var count = 0
        fun walk(v: View) {
            if (v.id == layout.nativeTime) { result = v; count++ }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(view); return result?.takeIf { count == 1 }
    }
    private fun scope(container: LinearLayout, layout: PublishMetadataLayoutSpec): View {
        // The verified author label is common to the fallback and caption paths, unlike Assem.
        for (candidate in ancestors(container)) uniqueAuthor(candidate, layout)?.let { return it }
        return container
    }
    internal fun caption(view: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): LinearLayout? {
        if (view == null) return null
        for (candidate in ancestors(view)) {
            val author = uniqueAuthor(candidate, layout)
            val exact = candidate.findViewById<View>(layout.caption) as? LinearLayout
            if (exact?.orientation == LinearLayout.VERTICAL &&
                (candidate === view || author != null || candidate === exact)) return exact
        }
        return null
    }
    private fun remove(key: View) {
        val entry = rows.remove(key) ?: return
        val container = entry.container.get()
        container?.removeOnAttachStateChangeListener(entry.detach)
        entry.row.get()?.close()
        if (entry.fallback && container != null) (container.parent as? ViewGroup)?.removeView(container)
        owners.entries.removeAll { it.value.get() == null || it.value.get() === key }
    }
    fun ensure(owner: Any, requested: LinearLayout, config: ConfigSnapshot?, seconds: Long?, region: String?,
               update: Boolean, fallback: Boolean, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): PublishMetadataRow {
        check(Looper.myLooper() == Looper.getMainLooper())
        // Even an author callback must prefer a caption container already mounted nearby.
        val preferred = if (fallback) caption(requested, layout) else requested
        val container = preferred ?: requested
        val isFallback = fallback && preferred == null
        require(container.orientation == LinearLayout.VERTICAL)
        require(if (isFallback) PublishMetadataRow.isAuthorFallback(container) else container.id == layout.caption)
        val key = scope(container, layout)
        var previous: Pair<Long?, String?>? = null
        // A caption or author subtree can remount without the partner Assem being destroyed.
        // Reconcile keys against the CURRENT hierarchy rather than keeping a second registry.
        for ((oldKey, entry) in rows.entries.toList()) {
            val oldContainer = entry.container.get()
            if (oldKey === key || oldContainer === container || oldContainer?.let { scope(it, layout) === key } == true) {
                val oldRow = entry.row.get()
                if (oldContainer === container && oldRow?.owns(container) == true && oldRow.layout == layout) {
                    if (oldKey !== key) { rows.remove(oldKey); rows[key] = entry }
                } else {
                    if (isFallback && !entry.fallback && oldContainer != null && oldRow?.owns(oldContainer) == true && oldRow.layout == layout) {
                        owners[owner] = WeakReference(oldKey)
                        if (update) oldRow.bind(seconds, region)
                        oldRow.configure(config)
                        // This generated host was created before finding the canonical row.
                        if (PublishMetadataRow.isAuthorFallback(requested) && requested.childCount == 0)
                            (requested.parent as? ViewGroup)?.removeView(requested)
                        return oldRow
                    }
                    // Capture values before close clears model state. Never retain the old view.
                    if (oldRow != null && !update) previous = oldRow.snapshot()
                    remove(oldKey)
                }
            }
        }
        val entry = rows[key]
        val children = (0 until container.childCount).mapNotNull {
            (container.getChildAt(it).tag as? PublishMetadataRow)?.takeIf { row -> row.owns(container) && row.layout == layout }
        }
        val current = entry?.row?.get()?.takeIf { it.owns(container) && it.layout == layout }
        val row = current ?: children.firstOrNull() ?: if (isFallback) PublishMetadataRow.createAuthorFallback(container, layout) else PublishMetadataRow(container, layout = layout)
        children.filter { it !== row }.forEach { it.close() }
        if (current !== row) {
            entry?.let { container.removeOnAttachStateChangeListener(it.detach) }
            val detach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    rows.entries.firstOrNull { it.value.container.get() === v }?.key?.let(::remove)
                }
            }
            rows[key] = Entry(WeakReference(container), WeakReference(row), isFallback, detach)
            container.addOnAttachStateChangeListener(detach)
        }
        owners[owner] = WeakReference(key)
        if (update) row.bind(seconds, region) else previous?.let { row.bind(it.first, it.second) }
        row.configure(config)
        // Promotion may have been requested via an already-created empty fallback host.
        if (container !== requested && PublishMetadataRow.isAuthorFallback(requested) && requested.childCount == 0)
            (requested.parent as? ViewGroup)?.removeView(requested)
        return row
    }
    fun configure(config: ConfigSnapshot?) { rows.values.toList().forEach { it.row.get()?.configure(config) } }
    fun release(owner: Any) { owners.remove(owner) }
    fun dispose() { rows.keys.toList().forEach(::remove); owners.clear() }
}
