package io.github.meiyongai.toki.hook

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference

/** Main-thread only; delayed work must carry a Token, never call the fresh-bind overload. */
internal class VideoLabelAreaController(private val gate: CleanViewGate) : AutoCloseable {
    data class Binding(
        val owner: Any, val callback: View, val container: View,
        val manager: Any, val managerRoot: View, val vm: Any,
        val currentItem: Any, val request: Any, val requestItem: Any,
        val managerItem: Any, val legacy: View, val server: View, val maker: View,
        val ordinary: Boolean, val valid: Boolean = true,
        val boundaryIds: Set<Int> = emptySet()
    )
    class Token internal constructor(
        internal val scope: Any, internal val generation: Long, internal val epoch: Long
    )
    private class State(owner: Any, queue: ReferenceQueue<Any>) {
        val scope = Any()
        val ownerRef = OwnerRef(owner, queue, this)
        val gateOwner = CleanViewGate.Owner(clean = true, hiddenVisibility = View.GONE)
        var generation = 0L
        var root = WeakReference<View>(null)
        var listener: View.OnAttachStateChangeListener? = null
    }
    private class OwnerRef(owner: Any, queue: ReferenceQueue<Any>, val state: State) :
        WeakReference<Any>(owner, queue)
    /** Weak keys compare only by referent identity, never host equality or mutable hashes. */
    private class IdentityRef(key: Any, queue: ReferenceQueue<Any>? = null) :
        WeakReference<Any>(key, queue) {
        private val hash = System.identityHashCode(key)
        override fun hashCode(): Int = hash
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is IdentityRef) return false
            val key = get() ?: return false
            return key === other.get()
        }
    }
    private class WeakIdentityIndex<K : Any, V> {
        private val queue = ReferenceQueue<Any>()
        private val entries = HashMap<IdentityRef, V>()
        private fun reap() {
            repeat(LIMIT) {
                val ref = queue.poll() as? IdentityRef ?: return
                entries.remove(ref)
            }
        }
        val size: Int get() { reap(); return entries.size }
        val values: List<V> get() { reap(); return entries.values.toList() }
        operator fun get(key: K): V? { reap(); return entries[IdentityRef(key)] }
        operator fun set(key: K, value: V) {
            reap()
            entries[IdentityRef(key, queue)] = value
        }
        fun containsKey(key: K): Boolean { reap(); return entries.containsKey(IdentityRef(key)) }
        fun remove(key: K): V? { reap(); return entries.remove(IdentityRef(key)) }
        fun clear() { entries.clear(); reap() }
    }
    private val queue = ReferenceQueue<Any>()
    private val states = WeakIdentityIndex<Any, State>()
    private val roots = WeakIdentityIndex<View, OwnerRef>()
    private var enabled = false
    private var closed = false
    private var epoch = 0L

    /** Off releases synchronously. On requires a fresh explicit binding, never resurrects one. */
    fun configure(enabled: Boolean) {
        reap()
        if (closed || this.enabled == enabled) return
        this.enabled = enabled
        epoch++
        if (!enabled) {
            val liveStates = (states.values + roots.values.map { it.state }).distinct()
            liveStates.forEach { unclaim(it) }
            states.clear()
        }
    }
    fun token(owner: Any): Token? {
        reap()
        val state = state(owner) ?: return null
        if (!enabled || closed || state.root.get() == null) return null
        return Token(state.scope, state.generation, epoch)
    }
    fun isCurrent(owner: Any, token: Token): Boolean {
        reap()
        val state = state(owner) ?: return false
        return enabled && !closed && token.scope === state.scope &&
            token.generation == state.generation && token.epoch == epoch &&
            state.root.get()?.isAttachedToWindow == true
    }
    /** Fresh synchronous host bind only. Queued callbacks must use the Token overload. */
    fun update(owner: Any, binding: Binding?): Boolean {
        reap()
        if (binding == null) { release(owner); return false }
        if (closed || !enabled) return false
        if (binding.owner !== owner || !eligible(binding)) {
            release(owner)
            return false
        }
        val previous = state(owner)
        val occupied = roots[binding.container]
        if (occupied != null && occupied.get() !== owner) {
            release(owner)
            return false
        }
        if (previous == null && (states.size >= LIMIT || states.containsKey(owner))) return false
        if (occupied == null && roots.size >= LIMIT) { release(owner); return false }
        val state = previous ?: State(owner, queue).also { states[owner] = it }
        unclaim(state)
        state.root = WeakReference(binding.container)
        roots[binding.container] = state.ownerRef
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                if (state.root.get() === v) {
                    state.ownerRef.get()?.let { release(it) } ?: unclaim(state)
                }
            }
        }
        state.listener = listener
        binding.container.addOnAttachStateChangeListener(listener)
        gate.bind(state.gateOwner, binding.container)
        gate.refresh(binding.container)
        return true
    }
    fun update(owner: Any, token: Token, binding: Binding?): Boolean {
        if (!isCurrent(owner, token)) return false
        return update(owner, binding)
    }
    fun beforeReuse(owner: Any) = release(owner)
    fun detach(owner: Any) = release(owner)
    fun release(owner: Any) {
        reap()
        val state = state(owner) ?: return
        states.remove(owner)
        unclaim(state)
    }
    fun ownerForRoot(root: View): Any? {
        reap()
        val ref = roots[root] ?: return null
        val owner = ref.get()
        if (!enabled || closed || owner == null || !root.isAttachedToWindow) {
            unclaim(ref.state)
            return null
        }
        return owner
    }
    override fun close() {
        if (closed) return
        configure(false)
        closed = true
        epoch++
    }
    private fun state(owner: Any): State? = states[owner]?.takeIf { it.ownerRef.get() === owner }
    private fun reap() {
        repeat(LIMIT) {
            val ref = queue.poll() as? OwnerRef ?: return
            unclaim(ref.state)
        }
    }
    private fun unclaim(state: State) {
        state.generation++
        val root = state.root.get()
        state.root.clear()
        if (root != null) {
            state.listener?.let { root.removeOnAttachStateChangeListener(it) }
            if (roots[root] === state.ownerRef) roots.remove(root)
            gate.unbind(state.gateOwner, root)
        }
        state.listener = null
    }
    /** Host-class identity belongs to the adapter; this guard only trusts a closed view area. */
    private fun eligible(b: Binding): Boolean {
        val root = b.container
        if (!b.ordinary || !b.valid || b.callback !== root || b.managerRoot !== root ||
            root.javaClass != FrameLayout::class.java || root.parent == null ||
            root === root.rootView || root.id == android.R.id.content || !root.isAttachedToWindow ||
            b.currentItem !== b.requestItem || b.currentItem !== b.managerItem) return false
        if (b.legacy === b.server || b.legacy === b.maker || b.server === b.maker ||
            b.legacy.parent !== root || b.server.parent !== root || b.maker.parent !== root ||
            b.legacy.id != LEGACY_ID || b.server.id != SERVER_ID || b.maker.id != View.NO_ID) return false
        root as FrameLayout
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child !== b.legacy && child !== b.server && child !== b.maker) return false
        }
        var remaining = 64
        fun safe(view: View, depth: Int): Boolean {
            if (--remaining < 0 || depth > 8 || view.id in b.boundaryIds ||
                view.id in BOUNDARY_IDS ||
                (view.id == LEGACY_ID && view !== b.legacy) ||
                (view.id == SERVER_ID && view !== b.server)) return false
            if (view is ViewGroup) for (i in 0 until view.childCount) {
                if (!safe(view.getChildAt(i), depth + 1)) return false
            }
            return true
        }
        return safe(root, 0)
    }
    companion object {
        private const val LIMIT = 128
        internal const val LEGACY_ID = 0x7f0a2ca2
        internal const val SERVER_ID = 0x7f0a2ca3
        private val BOUNDARY_IDS = setOf(android.R.id.content, 2131397052, 2131400082, 2131368691)
    }
}
