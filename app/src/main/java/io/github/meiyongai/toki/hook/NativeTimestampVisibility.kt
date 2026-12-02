package io.github.meiyongai.toki.hook

import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver

/**
 * Main-thread-only visibility ownership for one verified native timestamp view.
 * No hierarchy/text inspection. Host GONE writes while already GONE cannot be
 * observed without intercepting setters. Predicates must not capture view/owner.
 * The view owns this controller through its attach listener until close();
 * external weak-key registries must also keep controller values weak.
 * The predicate runs synchronously on requests, attach and pre-draw; keep it cheap.
 * Detached views have no frames: request again or reattach to reevaluate it.
 */
internal class NativeTimestampVisibility(
    private val view: View,
    private val shouldSuppress: () -> Boolean = { true }
) : AutoCloseable {
    private var requested = false
    private var suppressed = false
    private var closed = false
    private var desiredVisibility = View.GONE
    private var ownsGone = false
    private var observer: ViewTreeObserver? = null
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        checkMainThread()
        if (!closed && requested) applyRequestedSuppression()
        true
    }
    private val attachmentListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            checkMainThread()
            if (closed || !requested) return
            registerPreDraw()
            applyRequestedSuppression()
        }
        override fun onViewDetachedFromWindow(v: View) {
            checkMainThread()
            unregisterPreDraw()
        }
    }
    init {
        checkMainThread()
        view.addOnAttachStateChangeListener(attachmentListener)
    }

    /** Requests suppression; the predicate must also confirm replacement rendering. */
    fun setSuppressed(suppress: Boolean) {
        checkMainThread()
        if (closed) return
        requested = suppress
        applyRequestedSuppression()
        if (requested) registerPreDraw() else unregisterPreDraw()
    }

    private fun applyRequestedSuppression() {
        if (!requested || !shouldSuppress()) {
            restoreIfOwned()
            return
        }
        val current = view.visibility
        if (!suppressed || current != View.GONE) desiredVisibility = current
        suppressed = true
        if (current != View.GONE) {
            view.visibility = View.GONE
            ownsGone = true
        }
    }

    private fun restoreIfOwned() {
        // A native rewrite not yet observed by pre-draw wins over saved state.
        if (ownsGone && view.visibility == View.GONE) view.visibility = desiredVisibility
        ownsGone = false
        suppressed = false
    }

    private fun registerPreDraw() {
        if (!view.isAttachedToWindow) return
        val current = view.viewTreeObserver
        if (observer === current && current.isAlive) return
        unregisterPreDraw()
        if (current.isAlive) {
            current.addOnPreDrawListener(preDrawListener)
            observer = current
        }
    }

    private fun unregisterPreDraw() {
        val previous = observer
        observer = null
        if (previous?.isAlive == true) previous.removeOnPreDrawListener(preDrawListener)
    }

    override fun close() {
        checkMainThread()
        if (closed) return
        closed = true
        requested = false
        unregisterPreDraw()
        view.removeOnAttachStateChangeListener(attachmentListener)
        restoreIfOwned()
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "NativeTimestampVisibility must be used on the main thread"
        }
    }
}
