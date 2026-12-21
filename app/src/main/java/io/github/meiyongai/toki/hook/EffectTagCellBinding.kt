package io.github.meiyongai.toki.hook

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference

/** Watches one feed cell for tags inserted after its bind callback. */
internal class EffectTagCellBinding(
    root: View,
    private val gate: CleanViewGate,
    private val onScan: (source: String, enabled: Boolean, scan: EffectTagMatcher.ScanResult) -> Unit,
    private val targetScanner: (View) -> EffectTagMatcher.ScanResult = { EffectTagMatcher.scan4823Cell(it) },
) : AutoCloseable {
    private val root = WeakReference(root)
    private val owner = CleanViewGate.Owner(hiddenVisibility = View.GONE)
    private var observer: ViewTreeObserver? = null
    private var closed = false
    private var pending = false
    private var diagnostic: String? = null
    private val frame = Runnable {
        pending = false
        scan("cell-layout")
    }
    private val layout = ViewTreeObserver.OnGlobalLayoutListener {
        val view = this.root.get()
        if (!closed && owner.clean && !pending && view?.isAttachedToWindow == true) {
            pending = true
            view.postOnAnimation(frame)
        }
    }
    private val attachment = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            observe(v)
            scan("cell-attach")
        }
        override fun onViewDetachedFromWindow(v: View) {
            stopObserving(v)
            gate.detach(owner)
            diagnostic = null
        }
    }

    init { root.addOnAttachStateChangeListener(attachment) }

    fun ownsRoot(view: View): Boolean = root.get() === view

    fun update(enabled: Boolean, source: String) {
        if (closed) return
        owner.clean = enabled
        root.get()?.let { if (it.isAttachedToWindow) observe(it) }
        scan(source)
    }

    private fun observe(view: View) {
        if (observer === view.viewTreeObserver && observer?.isAlive == true) return
        observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layout)
        observer = view.viewTreeObserver.also { it.addOnGlobalLayoutListener(layout) }
    }

    private fun stopObserving(view: View?) {
        observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layout)
        observer = null
        view?.removeCallbacks(frame)
        pending = false
    }

    private fun scan(source: String) {
        if (closed) return
        val view = root.get() ?: return
        val result = if (owner.clean && view.isAttachedToWindow) targetScanner(view)
            else EffectTagMatcher.ScanResult(emptyList(), 0, false)
        gate.replace(owner, result.targets.toSet())
        result.targets.forEach(gate::refresh)
        val state = "${owner.clean}:${view.isAttachedToWindow}:${result.visitedViews}:${result.truncated}:" +
            result.targets.joinToString("|") {
                "${System.identityHashCode(it)}:${it.visibility}:${it.isShown}:${it.isAttachedToWindow}:${(it as? ViewGroup)?.childCount}"
            }
        if (diagnostic != state) {
            diagnostic = state
            onScan(source, owner.clean, result)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        root.get()?.let { it.removeOnAttachStateChangeListener(attachment) }
        stopObserving(root.get())
        gate.detach(owner)
        root.clear()
    }
}
