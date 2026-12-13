package io.github.meiyongai.toki.hook

import android.view.View
import java.lang.ref.WeakReference

/** Owns the DEX-confirmed complete effect-tag container, including icon, background and text. */
internal class EffectTagLabelBinding(private val gate: CleanViewGate) : AutoCloseable {
    private val owner = CleanViewGate.Owner(hiddenVisibility = View.GONE)
    private var target = WeakReference<View>(null)
    private var isEffect = false

    fun update(view: View?, effect: Boolean, enabled: Boolean) {
        target = WeakReference(view)
        isEffect = effect
        owner.clean = enabled && effect
        apply()
    }

    fun setEnabled(enabled: Boolean) {
        owner.clean = enabled && isEffect
        apply()
    }

    private fun apply() {
        val view = target.get()
        gate.replace(owner, if (isEffect && view != null) setOf(view) else emptySet())
        view?.let(gate::refresh)
    }

    override fun close() {
        gate.detach(owner)
        target.clear()
        isEffect = false
    }
}
