package io.github.meiyongai.toki.hook

import android.view.View
import android.view.ViewGroup
import java.util.WeakHashMap

/**
 * 底部控件上移后可能超出宿主原来的父容器边界，进而被裁成一条细线。
 * 只为实际被越界的祖先临时关闭裁剪，并按控件引用计数恢复原值。
 */
internal object BottomOverflow {
    private class Entry(var refs: Int, val clipChildren: Boolean, val clipToPadding: Boolean)

    private val ancestors = WeakHashMap<ViewGroup, Entry>()
    private val applied = WeakHashMap<View, Set<ViewGroup>>()

    fun update(owner: View, offset: Int) {
        val next = if (offset == 0) emptySet() else overflowingAncestors(owner)
        val previous = applied[owner].orEmpty()
        (previous - next).forEach(::release)
        (next - previous).forEach(::acquire)
        if (next.isEmpty()) applied.remove(owner) else applied[owner] = next
    }

    fun release(owner: View) {
        val previous = applied.remove(owner) ?: return
        previous.forEach(::release)
    }

    fun clear() {
        applied.clear()
        ancestors.entries.toList().forEach { (view, entry) ->
            view.clipChildren = entry.clipChildren
            view.clipToPadding = entry.clipToPadding
        }
        ancestors.clear()
    }

    private fun acquire(view: ViewGroup) {
        val entry = ancestors[view]
        if (entry != null) {
            entry.refs++
            return
        }
        val originalChildren = view.clipChildren
        val originalPadding = view.clipToPadding
        ancestors[view] = Entry(1, originalChildren, originalPadding)
        view.clipChildren = false
        view.clipToPadding = false
    }

    private fun release(view: ViewGroup) {
        val entry = ancestors[view] ?: return
        entry.refs--
        if (entry.refs > 0) return
        view.clipChildren = entry.clipChildren
        view.clipToPadding = entry.clipToPadding
        ancestors.remove(view)
    }

    private fun overflowingAncestors(view: View): Set<ViewGroup> {
        if (!view.isAttachedToWindow || view.height <= 0) return emptySet()
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val top = location[1]
        val bottom = top + view.height
        val result = linkedSetOf<ViewGroup>()
        var parent = view.parent as? View
        while (parent != null) {
            if (parent is ViewGroup) {
                parent.getLocationOnScreen(location)
                val innerTop = location[1] + parent.paddingTop
                val innerBottom = location[1] + parent.height - parent.paddingBottom
                if (top < innerTop || bottom > innerBottom) result += parent
            }
            parent = parent.parent as? View
        }
        return result
    }
}
