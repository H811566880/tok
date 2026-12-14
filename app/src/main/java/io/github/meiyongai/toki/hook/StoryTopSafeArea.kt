package io.github.meiyongai.toki.hook

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.view.ViewTreeObserver
import android.view.WindowInsets
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/** Reversible, owner-local repair; never changes bI1 or shared windows. */
internal class StoryTopSafeArea(private val ownerType: Class<*>,
                                private val allow4823: Boolean = false,
                                private val allow4821: Boolean = false,
                                private val enabled: () -> Boolean) : AutoCloseable {
    private val container = ownerType.getMethod("getContainerView").apply {
        check(View::class.java.isAssignableFrom(returnType) && !java.lang.reflect.Modifier.isStatic(modifiers))
    }
    private val bindings = mutableListOf<Binding>()
    private var closed = false
    private fun owned(owner: Any, root: View) = owner.javaClass == ownerType &&
        runCatching { container.invoke(owner) === root }.getOrDefault(false)

    fun bind(owner: Any, view: View) {
        unbind(owner)
        if (closed || !owned(owner, view)) return
        val selection = Story4813Contract.select(view, allow4823, allow4821) ?: return
        bindings.removeAll { if (it.isRoot(view)) { it.close(); true } else it.expired() }
        bindings.add(Binding(owner, view, selection).also { it.start() })
    }
    fun unbind(owner: Any) { bindings.removeAll { if (it.isOwner(owner)) { it.close(); true } else it.expired() } }
    fun refresh() { bindings.toList().forEach { it.refresh() }; bindings.removeAll { it.expired() } }
    override fun close() { closed = true; bindings.toList().forEach { it.close() }; bindings.clear() }

    private inner class Binding(owner: Any, root: View, private val selection: Story4813Contract.Selection) : View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener, AutoCloseable {
        private val owner = WeakReference(owner)
        private val root = WeakReference(root)
        private var observer: WeakReference<ViewTreeObserver>? = null
        private var parent: WeakReference<ViewParent>? = null
        private var params: WeakReference<ViewGroup.MarginLayoutParams>? = null
        private var nativeBaseMargin = 0
        private var lastApplied = 0
        private var delta = 0
        private var expectedTop: Int? = null
        private var paddingAtWrite = 0
        private var closed = false

        fun isRoot(value: View) = root.get() === value
        fun isOwner(value: Any) = owner.get() === value
        fun expired(): Boolean = (closed || owner.get() == null || root.get() == null).also { if (it) close() }
        fun start() {
            val view = root.get() ?: return
            view.addOnAttachStateChangeListener(this)
            if (view.isAttachedToWindow) onViewAttachedToWindow(view)
        }
        override fun onViewAttachedToWindow(view: View) {
            if (closed) return
            parent = WeakReference(view.parent)
            observer = WeakReference(view.viewTreeObserver.also { it.addOnPreDrawListener(this) })
        }
        override fun onViewDetachedFromWindow(view: View) {
            restore(view)
            stopObserving()
            parent = null
        }
        private fun stopObserving() {
            observer?.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
            observer = null
        }
        fun refresh() {
            val view = root.get() ?: return
            if (owner.get() == null) close() else if (!enabled()) restore(view) else view.requestLayout()
        }
        override fun close() {
            if (closed) return
            closed = true
            root.get()?.let { restore(it); it.removeOnAttachStateChangeListener(this) }
            stopObserving()
        }
        private fun forget() { params = null; delta = 0; expectedTop = null }
        private fun restore(view: View): Boolean {
            val lp = params?.get()
            val changed = delta != 0 && lp != null && view.layoutParams === lp && lp.topMargin == lastApplied
            if (changed) { lp!!.topMargin = nativeBaseMargin; view.requestLayout() }
            forget()
            return changed
        }
        override fun onPreDraw(): Boolean {
            val view = root.get() ?: return true.also { close() }
            val host = owner.get()
            if (host == null || !owned(host, view) || !selection.matches(view)) {
                val changed = restore(view); close(); return !changed
            }
            if (parent?.get() !== view.parent) {
                val changed = restore(view)
                parent = WeakReference(view.parent)
                if (changed) return false
            }
            var ancestor: View? = view
            while (ancestor != null) {
                if (!ancestor.matrix.isIdentity) return !restore(view)
                ancestor = ancestor.parent as? View
            }
            if (!enabled() || !view.isAttachedToWindow || !view.isShown ||
                view.windowVisibility != View.VISIBLE || !view.isLaidOut || view.height <= 0) return !restore(view)
            val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return !restore(view)
            // A replacement LP, including an equal-valued copy, belongs to the host.
            if (params?.get() !== lp || lp.topMargin != lastApplied) forget()
            val insets = view.rootWindowInsets ?: return !restore(view)
            @Suppress("DEPRECATION")
            val top = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
            else maxOf(insets.systemWindowInsetTop, insets.displayCutout?.safeInsetTop ?: 0)
            if (top <= 0) return !restore(view)
            // Margin writes request layout; until that layout completes Y still reflects the old LP.
            // Never add another deficit (or cancel another frame) against those stale coordinates.
            if (view.isLayoutRequested) return true
            val expected = expectedTop
            if (expected != null && view.top != expected + ((view.parent as? View)?.paddingTop ?: 0) - paddingAtWrite) {
                val changed = restore(view); close(); return !changed // unsupported parent margin semantics
            }
            expectedTop = null
            val location = IntArray(2)
            view.getLocationInWindow(location)
            val nativeY = location[1] - delta
            val base = if (delta == 0) lp.topMargin else nativeBaseMargin
            val needed = if (nativeY < top) top + (12 * view.resources.displayMetrics.density).roundToInt() - nativeY else 0
            val target = base.toLong() + needed
            if (target !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) return !restore(view)
            if (lp.topMargin == target.toInt()) return true
            nativeBaseMargin = base; lastApplied = target.toInt(); delta = needed
            params = WeakReference(lp)
            expectedTop = view.top + lastApplied - lp.topMargin
            paddingAtWrite = (view.parent as? View)?.paddingTop ?: 0
            lp.topMargin = lastApplied
            view.requestLayout()
            return false
        }
    }
}
