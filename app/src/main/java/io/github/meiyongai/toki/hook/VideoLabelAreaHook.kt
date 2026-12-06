package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.lang.reflect.Method

/** Optional exact-build adapter. Its local rollback never revokes the existing cleanup feature. */
internal object VideoLabelAreaHook {
    private const val FEATURE = "LayoutCleanupHook"
    private const val KEY = "layout_hide_video_label_area"
    private const val LIMIT = 128
    private const val TREE_NODES = 64
    private const val TREE_DEPTH = 8
    private const val GROUP_LIMIT = LIMIT * TREE_NODES

    fun init(module: XposedModule, loader: ClassLoader) {
        if (HostSymbols.currentIdentity() != HostSymbols.HOST_4813_IDENTITY) {
            diagnostic("identity-unavailable")
            return
        }
        var optional: Session? = null
        try {
            val scope = HookRuntime.scope(FEATURE)
            if (!scope.active) return
            val session = Session(module, VideoLabelAreaContract(loader), scope)
            optional = session
            session.install()
            HookRuntime.onDispose(FEATURE) { session.close() }
            // subscribe() owns the listener in the SAME feature transaction. A rolled-back
            // session is inert; this listener neither retains host owners nor resurrects it.
            val weakSession = WeakReference(session)
            HookRuntime.subscribe(FEATURE) { snapshot ->
                weakSession.get()?.onConfiguration { snapshot?.boolean(KEY) == true }
            }
        } catch (_: Exception) {
            rollback(optional)
            diagnostic("optional-install-failed")
        } catch (_: LinkageError) {
            rollback(optional)
            diagnostic("optional-linkage-failed")
        }
    }

    private fun rollback(session: Session?) {
        try { session?.close() }
        catch (_: Exception) { diagnostic("rollback-failed") }
        catch (_: LinkageError) { diagnostic("rollback-failed") }
    }

    /** Fixed keys only: no exception messages, host object strings or user content. */
    private fun diagnostic(kind: String) {
        try { HookRuntime.count(FEATURE, "video-label-area:$kind") }
        catch (_: Exception) { /* Diagnostics must not break existing cleanup. */ }
        catch (_: LinkageError) { /* No optional dependency may break existing cleanup. */ }
    }

    /** Weak keys compare referent IDENTITY, never host equals/hashCode implementations. */
    private class IdentityRef<T : Any>(value: T, queue: ReferenceQueue<T>? = null) : WeakReference<T>(value, queue) {
        private val hash = System.identityHashCode(value)
        override fun hashCode(): Int = hash
        override fun equals(other: Any?): Boolean = this === other ||
            other is IdentityRef<*> && get()?.let { it === other.get() } == true
    }
    private class WeakIndex<K : Any, V>(private val limit: Int = LIMIT) {
        private val queue = ReferenceQueue<K>()
        private val values = HashMap<IdentityRef<K>, V>()
        private fun drain() {
            repeat(limit) {
                @Suppress("UNCHECKED_CAST")
                val dead = queue.poll() as? IdentityRef<K> ?: return
                values.remove(dead)
            }
        }
        @Synchronized operator fun get(key: K): V? { drain(); return values[IdentityRef(key)] }
        @Synchronized fun put(key: K, value: V) { drain(); values[IdentityRef(key, queue)] = value }
        @Synchronized fun remove(key: K): V? { drain(); return values.remove(IdentityRef(key)) }
        @Synchronized fun putReference(key: K, value: V): IdentityRef<K> {
            drain()
            val ref = IdentityRef(key, queue)
            values[ref] = value
            return ref
        }
        @Synchronized fun removeReference(ref: IdentityRef<K>, expected: V) {
            drain()
            if (values[ref] === expected) values.remove(ref)
            ref.clear()
        }
        @Synchronized fun snapshot(): List<V> { drain(); return values.values.toList() }
        @Synchronized fun size(): Int { drain(); return values.size }
        @Synchronized fun clear() { values.clear(); drain() }
        // Cross-thread emergency eligibility check ONLY: no value/view/host state read,
        // no reference-queue drain or mutation. All actual state work stays on main.
        @Synchronized fun containsIdentity(key: K): Boolean = values.containsKey(IdentityRef(key))
    }
    private class Watch(owner: Any, callback: View) {
        val owner = WeakReference(owner)
        val callback = WeakReference(callback)
        var manager = WeakReference<Any>(null)
        var listener: View.OnAttachStateChangeListener? = null
        var generation = 0L
        var bindingDepth = 0
        var mutationDepth = 0
        var mutationFailed = false
        var revision = 0L
        var refreshing = false
        val groups = ArrayList<IdentityRef<ViewGroup>>()
        var reusable = true
    }
    private data class BindTicket(val watch: Watch, val generation: Long, val epoch: Long, val request: Any)

    private data class MutationTicket(val watch: Watch, val generation: Long, val epoch: Long)

    private class Session(
        private val module: XposedModule,
        private val contract: VideoLabelAreaContract,
        private val scope: HookRuntime.RegistrationScope
    ) : AutoCloseable {
        private val controller = VideoLabelAreaController(HostViewVisibility.gate)
        private val owners = WeakIndex<Any, Watch>()
        private val roots = WeakIndex<View, Watch>()
        private val managers = WeakIndex<Any, Watch>()
        private val descendants = WeakIndex<ViewGroup, Watch>(GROUP_LIMIT)
        private val handles = ArrayList<XposedInterface.HookHandle>()
        private val main = Handler(Looper.getMainLooper())
        private val configurationLock = Any()
        private var transitionDepth = 0
        private var nativeEventDepth = 0
        private fun <T> nativeEvent(action: () -> T): T {
            if (!isMain()) return action()
            nativeEventDepth++
            try { return action() } finally { nativeEventDepth-- }
        }
        private fun releaseTransition(action: () -> Unit) {
            transitionDepth++
            try { action() } finally { transitionDepth-- }
        }
        @Volatile private var epoch = 0L
        @Volatile private var enabled = false
        @Volatile private var appliedEpoch = -1L
        @Volatile private var closed = false
        @Volatile private var faulted = false

        private fun isMain(): Boolean = Looper.myLooper() == Looper.getMainLooper()
        private fun live(): Boolean = !closed && !faulted && scope.active
        private fun ready(ticket: Long): Boolean = live() && enabled && ticket == epoch && appliedEpoch == ticket

        /** Safety covers MODULE work only. proceed() is never inside this catch boundary. */
        private fun safe(action: () -> Unit) {
            try { action() }
            catch (_: Exception) { failed() }
            catch (_: LinkageError) { failed() }
        }
        private fun failed() {
            diagnostic("callback-failed")
            synchronized(configurationLock) { faulted = true; enabled = false; appliedEpoch = -1; epoch++ }
            try {
                if (isMain()) releaseTrees() else scheduleRelease()
            } catch (_: Exception) { diagnostic("release-failed") }
            catch (_: LinkageError) { diagnostic("release-failed") }
        }
        private fun releaseTrees() {
            try { controller.configure(false) } finally { clearTrees() }
        }
        private fun scheduleRelease() {
            // This is release-only work; never replay an off-main host event.
            synchronized(configurationLock) {
                val ticket = epoch
                if (!closed && !enabled) main.post {
                    safe { if (!closed && !enabled && ticket == epoch) releaseTrees() }
                }
            }
        }
        private fun hostThread(): Boolean {
            if (!live()) return false
            if (isMain()) return true
            synchronized(configurationLock) { faulted = true; enabled = false; appliedEpoch = -1; epoch++ }
            diagnostic("host-off-main")
            scheduleRelease()
            return false
        }

        fun onConfiguration(read: () -> Boolean) = safe { configure(read()) }

        /** Background config invalidates eligibility BEFORE posting; no queued owner/binding. */
        private fun configure(value: Boolean) {
            val ticket: Long
            synchronized(configurationLock) {
                if (closed || faulted) return
                enabled = value
                appliedEpoch = -1
                ticket = ++epoch
                main.removeCallbacksAndMessages(null)
                if (!isMain()) {
                    if (!main.post { applyConfiguration(ticket, value) }) diagnostic("config-post-failed")
                    return
                }
            }
            applyConfiguration(ticket, value)
        }
        private fun applyConfiguration(ticket: Long, value: Boolean) = safe {
            if (!isMain() || !live() || ticket != epoch || value != enabled) return@safe
            releaseTrees()
            if (!value) { appliedEpoch = ticket; return@safe }
            controller.configure(true)
            appliedEpoch = ticket
            prune()
            // A bounded fresh resolution of CURRENT registrations, not a delayed host event.
            for (watch in owners.snapshot()) {
                if (!ready(ticket)) break
                refresh(watch, ticket)
            }
        }

        private fun hook(method: Method, hooker: XposedInterface.Hooker) {
            check(live())
            val handle = module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH).intercept(hooker)
            // Retain every successful native registration immediately for local rollback.
            handles.add(handle)
        }

        fun install() {
            hook(contract.created, XposedInterface.Hooker { chain ->
                if (!contract.isOwner(chain.thisObject)) return@Hooker chain.proceed()
                // Off-main ineligibility is published before any downstream reentry.
                safe { if (!isMain()) hostThread() }
                val ticket = epoch
                val result = nativeEvent { chain.proceed() }
                safe {
                    if (hostThread() && live()) {
                        val owner = chain.thisObject
                        val callback = chain.args[0] as? View
                        if (contract.isOwner(owner) && callback != null && ticket == epoch)
                            register(checkNotNull(owner), callback, ticket)
                    }
                }
                result
            })
            hook(contract.bind, XposedInterface.Hooker { chain ->
                if (!contract.isManager(chain.thisObject)) return@Hooker chain.proceed()
                var ticket: BindTicket? = null
                safe {
                    if (hostThread() && live()) {
                        val manager = chain.thisObject
                        val request = chain.args[0]
                        if (contract.isManager(manager) && request != null)
                            ticket = beforeBind(checkNotNull(manager), request)
                    }
                }
                // No catch/finally retries, no second proceed, no fabricated result.
                val result = nativeEvent {
                    try { chain.proceed() } finally {
                        // Release-only finally; all nested authorization remains fenced.
                        safe { ticket?.let { if (isMain()) endBind(it) } }
                    }
                }
                safe {
                    val event = ticket
                    if (event != null && hostThread() && live() && transitionDepth == 0 && nativeEventDepth == 0 &&
                        event.epoch == epoch &&
                        event.watch.generation == event.generation && event.watch.bindingDepth == 0) {
                        // Even while OFF, remember a successful current bind for a future
                        // explicit config refresh. This does not grant hiding eligibility.
                        event.watch.reusable = true
                        event.watch.mutationFailed = false
                        if (ready(event.epoch)) refresh(event.watch, event.epoch, event.request)
                    }
                }
                result
            })
            hook(contract.reuse, XposedInterface.Hooker { chain ->
                safe { if (contract.isOwner(chain.thisObject) && hostThread())
                    chain.thisObject?.let { beforeReuse(it, false) } }
                nativeEvent { chain.proceed() }
            })
            hook(contract.unbind, XposedInterface.Hooker { chain ->
                safe { if (contract.isOwner(chain.thisObject) && hostThread())
                    chain.thisObject?.let { beforeReuse(it, false) } }
                nativeEvent { chain.proceed() }
            })
            for (method in listOf(contract.destroyView, contract.destroyHost)) {
                hook(method, XposedInterface.Hooker { chain ->
                    safe { if (contract.isOwner(chain.thisObject) && hostThread())
                        chain.thisObject?.let { beforeReuse(it, true) } }
                    nativeEvent { chain.proceed() }
                })
            }
            installChildHooks()
        }

        // Only registered receivers enter module work, by weak identity (not runtime class).
        // Platform dispatch encloses subclass callbacks AND the existing hierarchy listener.
        private fun installChildHooks() {
            for (name in listOf("dispatchViewAdded", "dispatchViewRemoved")) {
                val method = VideoLabelAreaContract.exactMethod(ViewGroup::class.java, name,
                    Void.TYPE, View::class.java)
                hook(method, XposedInterface.Hooker { chain ->
                    val receiver = chain.thisObject as? ViewGroup ?: return@Hooker chain.proceed()
                    if (!live() || !descendants.containsIdentity(receiver)) return@Hooker chain.proceed()
                    if (!isMain()) {
                        safe { hostThread() }
                        return@Hooker chain.proceed()
                    }
                    var event: MutationTicket? = null
                    safe { event = beforeMutation(receiver) }
                    var success = false
                    val result = nativeEvent {
                        try {
                            chain.proceed().also { success = true }
                        } finally {
                            // No catch/retry: downstream Throwable escapes by identity.
                            try { safe { event?.let { endMutation(it, success) } } }
                            catch (moduleFailure: Throwable) {
                                if (success) throw moduleFailure // Never mask a downstream Throwable.
                            }
                        }
                    }
                    safe { event?.let { afterMutation(it, success) } }
                    result
                })
            }
        }

        private fun watches(): List<Watch> =
            (owners.snapshot() + roots.snapshot() + managers.snapshot() + descendants.snapshot()).distinct()

        private fun clearGroups(watch: Watch) {
            for (ref in watch.groups) descendants.removeReference(ref, watch)
            watch.groups.clear()
        }
        private fun invalidate(watch: Watch) {
            watch.generation++
            watch.revision++
            clearGroups(watch)
        }
        private fun clearTrees() {
            for (watch in watches()) invalidate(watch)
            descendants.clear()
        }

        /** Recovery hints only: even a complete frontier grants no hiding authority. */
        private fun rebuildGroups(watch: Watch, root: View): Boolean {
            clearGroups(watch)
            var remaining = TREE_NODES
            var ambiguous = false
            fun visit(view: View, depth: Int) {
                if (remaining == 0 || depth > TREE_DEPTH) return
                remaining--
                if (view !is ViewGroup) return
                val occupied = descendants[view]
                if (occupied != null && occupied !== watch) {
                    occupied.owner.get()?.let { controller.release(it) }
                    ambiguous = true
                    return
                }
                if (descendants.size() >= GROUP_LIMIT) { ambiguous = true; return }
                watch.groups.add(descendants.putReference(view, watch))
                if (depth == TREE_DEPTH) return
                val count = minOf(view.childCount, remaining)
                for (i in 0 until count) {
                    if (remaining == 0) break
                    view.getChildAt(i)?.let { visit(it, depth + 1) }
                }
            }
            visit(root, 0)
            if (ambiguous) clearGroups(watch)
            return !ambiguous
        }

        private fun beforeMutation(receiver: ViewGroup): MutationTicket? {
            val watch = descendants[receiver] ?: return null
            val owner = watch.owner.get() ?: run { unregister(watch); return null }
            val callback = watch.callback.get() ?: run { unregister(watch); return null }
            if (owners[owner] !== watch || roots[callback] !== watch) {
                unregister(watch)
                return null
            }
            if (!ready(epoch)) {
                invalidate(watch)
                releaseTransition { controller.release(owner) }
                return null
            }
            // Publish busy state BEFORE restoring visibility: its callbacks may mutate.
            if (watch.mutationDepth == 0 && nativeEventDepth == 0 && transitionDepth == 0)
                watch.mutationFailed = false
            watch.mutationDepth++
            watch.revision++
            val event = MutationTicket(watch, watch.generation, epoch)
            try { releaseTransition { controller.release(owner) } }
            catch (failure: Throwable) {
                watch.mutationDepth--
                watch.mutationFailed = true
                throw failure
            }
            if (!ready(event.epoch) || event.generation != watch.generation ||
                owners[owner] !== watch || roots[callback] !== watch) {
                watch.mutationDepth--
                watch.mutationFailed = true
                clearGroups(watch)
                return null
            }
            return event
        }

        private fun endMutation(event: MutationTicket, success: Boolean) {
            val watch = event.watch
            if (watch.mutationDepth > 0) watch.mutationDepth--
            if (!success) {
                watch.mutationFailed = true
                watch.revision++
                watch.owner.get()?.let { controller.release(it) }
            }
        }

        private fun afterMutation(event: MutationTicket, success: Boolean) {
            val watch = event.watch
            if (!success || watch.mutationDepth != 0 || !isMain()) return
            // A nested throw, generation change, or lifecycle callback forbids post-claim.
            if (watch.mutationFailed || event.generation != watch.generation || !ready(event.epoch)) return
            refresh(watch, event.epoch)
        }

        private fun register(owner: Any, callback: View, ticket: Long) {
            if (transitionDepth != 0 || nativeEventDepth != 0) return
            if (!contract.isOwner(owner)) return
            owners[owner]?.let(::unregister)
            if (callback.javaClass != FrameLayout::class.java) return
            prune()
            val occupied = roots[callback]
            if (occupied != null) {
                unregister(occupied)
                diagnostic("root-ambiguous")
                return
            }
            if (owners.size() >= LIMIT || roots.size() >= LIMIT) {
                diagnostic("watch-limit")
                return
            }
            val watch = Watch(owner, callback)
            owners.put(owner, watch)
            roots.put(callback, watch)
            val weakSession = WeakReference(this)
            val listener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    val session = weakSession.get() ?: return
                    session.safe {
                        if (!session.hostThread() || !session.live()) return@safe
                        val freshEpoch = session.epoch
                        if (watch.callback.get() === v && session.roots[v] === watch && session.ready(freshEpoch))
                            session.refresh(watch, freshEpoch)
                    }
                }
                override fun onViewDetachedFromWindow(v: View) {
                    val session = weakSession.get() ?: return
                    session.safe {
                        if (!session.hostThread() || !session.live()) return@safe
                        if (watch.callback.get() === v && session.roots[v] === watch) {
                            session.invalidate(watch)
                            watch.owner.get()?.let { session.controller.detach(it) }
                        }
                    }
                }
            }
            watch.listener = listener
            callback.addOnAttachStateChangeListener(listener)
            reindexManager(watch, owner)
            if (ready(ticket)) refresh(watch, ticket)
        }

        private fun reindexManager(watch: Watch, owner: Any): Boolean {
            val next = contract.manager(owner)
            val previous = watch.manager.get()
            if (next === previous) return next != null
            invalidate(watch)
            if (previous != null && managers[previous] === watch) managers.remove(previous)
            watch.manager.clear()
            if (next == null) return false
            val occupied = managers[next]
            if (occupied != null && occupied !== watch) {
                occupied.owner.get()?.let { controller.release(it) }
                controller.release(owner)
                diagnostic("manager-ambiguous")
                return false
            }
            if (managers.size() >= LIMIT) return false
            managers.put(next, watch)
            watch.manager = WeakReference(next)
            return true
        }

        private fun refresh(watch: Watch, ticket: Long, expectedRequest: Any? = null) {
            if (!isMain() || !ready(ticket) || transitionDepth != 0 || nativeEventDepth != 0) return
            val owner = watch.owner.get() ?: return unregister(watch)
            val callback = watch.callback.get() ?: return unregister(watch)
            if (owners[owner] !== watch || roots[callback] !== watch) return
            if (!watch.reusable || watch.bindingDepth != 0 || watch.mutationDepth != 0 ||
                !callback.isAttachedToWindow) {
                clearGroups(watch)
                controller.release(owner)
                return
            }
            if (watch.mutationFailed) {
                // A failed native dispatch cannot gain authority from a config toggle.
                // Keep bounded recovery hints so a genuinely fresh event can recover.
                controller.release(owner)
                rebuildGroups(watch, callback)
                return
            }
            if (watch.refreshing) return
            watch.refreshing = true
            try {
                // No old proof or hidden claim may survive a fresh getter/tree evaluation.
                controller.release(owner)
                val indexedManager = reindexManager(watch, owner)
                val generation = watch.generation
                val revision = watch.revision
                val binding = if (indexedManager) contract.resolve(owner, callback, expectedRequest) else null
                if (!ready(ticket) || generation != watch.generation || revision != watch.revision ||
                    watch.bindingDepth != 0 || watch.mutationDepth != 0 || watch.mutationFailed || !watch.reusable ||
                    owners[owner] !== watch || roots[callback] !== watch) {
                    clearGroups(watch)
                    controller.release(owner)
                    return
                }
                // Index recovery hints even when exact resolve/eligible returns no claim.
                val indexedTree = rebuildGroups(watch, callback)
                synchronized(configurationLock) {
                    if (!ready(ticket) || generation != watch.generation || revision != watch.revision ||
                        watch.mutationFailed || !indexedTree || binding == null || binding.manager !== watch.manager.get()) {
                        controller.release(owner)
                        return
                    }
                    // update() performs its existing fresh 64-node/depth-8 eligible guard.
                    controller.update(owner, binding)
                    if (!ready(ticket) || generation != watch.generation || revision != watch.revision ||
                        !watch.reusable || watch.bindingDepth != 0 || watch.mutationDepth != 0 || watch.mutationFailed ||
                        owners[owner] !== watch || roots[callback] !== watch || !callback.isAttachedToWindow) {
                        clearGroups(watch)
                        controller.release(owner)
                    }
                }
            } finally { watch.refreshing = false }
        }

        private fun beforeBind(manager: Any, request: Any): BindTicket? {
            if (transitionDepth != 0) return null
            val watch = managers[manager] ?: return null
            val owner = watch.owner.get() ?: run { unregister(watch); return null }
            val callback = watch.callback.get() ?: run { unregister(watch); return null }
            if (owners[owner] !== watch || roots[callback] !== watch ||
                contract.manager(owner) !== manager) {
                invalidate(watch)
                watch.reusable = false
                controller.release(owner)
                return null
            }
            invalidate(watch)
            watch.bindingDepth++
            watch.reusable = false
            val event = BindTicket(watch, watch.generation, epoch, request)
            try { releaseTransition { controller.beforeReuse(owner) } }
            catch (failure: Throwable) {
                watch.bindingDepth--
                throw failure
            }
            if (!live() || event.epoch != epoch || event.generation != watch.generation ||
                owners[owner] !== watch || roots[callback] !== watch ||
                managers[manager] !== watch || contract.manager(owner) !== manager) {
                watch.bindingDepth--
                return null
            }
            return event
        }
        private fun endBind(ticket: BindTicket) {
            val watch = ticket.watch
            if (watch.bindingDepth > 0) watch.bindingDepth--
            // Still false if the host chain failed: only successful post-processing restores it.
        }
        private fun beforeReuse(owner: Any, destroy: Boolean) {
            if (!contract.isOwner(owner)) return
            val watch = owners[owner]
            if (watch != null) {
                invalidate(watch)
                watch.reusable = false
            }
            releaseTransition {
                controller.beforeReuse(owner)
                if (destroy && watch != null) unregister(watch)
            }
        }

        private fun unregister(watch: Watch) {
            invalidate(watch)
            watch.reusable = false
            val owner = watch.owner.get()
            if (owner != null) {
                controller.release(owner)
                if (owners[owner] === watch) owners.remove(owner)
            }
            val callback = watch.callback.get()
            if (callback != null) {
                if (roots[callback] === watch) {
                    // Also reaps a controller claim whose weak owner has already died.
                    controller.ownerForRoot(callback)?.let { controller.release(it) }
                    roots.remove(callback)
                }
                watch.listener?.let { callback.removeOnAttachStateChangeListener(it) }
            }
            val manager = watch.manager.get()
            if (manager != null && managers[manager] === watch) managers.remove(manager)
            watch.listener = null
            watch.callback.clear(); watch.owner.clear(); watch.manager.clear()
        }
        private fun prune() {
            // Bounded registration housekeeping only; this never scans any view tree.
            for (watch in watches()) {
                if (watch.owner.get() == null || watch.callback.get() == null) unregister(watch)
            }
        }

        override fun close() {
            synchronized(configurationLock) {
                if (closed) return
                closed = true; enabled = false; appliedEpoch = -1; epoch++
                try { main.removeCallbacksAndMessages(null) }
                catch (_: Exception) { diagnostic("close-cancel-failed") }
                catch (_: LinkageError) { diagnostic("close-cancel-failed") }
            }
            // Unhook every handle even if a previous unhook fails; never feature-wide dispose.
            for (handle in handles.asReversed()) {
                try { handle.unhook() } catch (_: Exception) { diagnostic("unhook-failed") }
                catch (_: LinkageError) { diagnostic("unhook-failed") }
            }
            handles.clear()
            val release = Runnable {
                try {
                    for (watch in watches()) {
                        try { unregister(watch) } catch (_: Exception) { diagnostic("release-failed") }
                        catch (_: LinkageError) { diagnostic("release-failed") }
                    }
                } finally {
                    descendants.clear(); owners.clear(); roots.clear(); managers.clear()
                    try { controller.close() } catch (_: Exception) { diagnostic("release-failed") }
                    catch (_: LinkageError) { diagnostic("release-failed") }
                }
            }
            if (isMain()) release.run() else if (!main.post(release)) diagnostic("close-post-failed")
        }
    }
}
