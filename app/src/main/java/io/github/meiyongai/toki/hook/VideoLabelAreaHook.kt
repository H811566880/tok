package io.github.meiyongai.toki.hook

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.View
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Hides only the dedicated multi-tag holder; it never changes captions, counters or opacity. */
internal object VideoLabelAreaHook {
    const val KEY = "video_label_area_hidden"
    private const val FEATURE = "VideoLabelAreaHook"
    private val main = Handler(Looper.getMainLooper())
    private val gate get() = HostViewVisibility.gate
    private class Binding(val lease: CleanViewGate.Owner, val target: WeakReference<View>,
        val listener: View.OnAttachStateChangeListener)
    // Values refer to owner/target only weakly; recycled assemblers and roots are not retained.
    private val bindings = WeakHashMap<Any, Binding>()

    fun init(module: XposedModule, loader: ClassLoader) {
        val contract = VideoLabelAreaContract.resolve(loader)
        val scope = HookRuntime.scope(FEATURE)
        HostViewVisibility.acquire(module, FEATURE)
        fun dispatch(action: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post(action)
        }
        fun enabled(): Boolean = scope.active && ConfigClient.isReady && ConfigClient.snapshot().boolean(KEY)
        fun release(owner: Any) {
            val binding = bindings.remove(owner) ?: return
            binding.target.get()?.let { view ->
                view.removeOnAttachStateChangeListener(binding.listener)
                binding.lease.clean = false
                gate.unbind(binding.lease, view)
            }
        }
        fun update(owner: Any, callbackRoot: View? = null) {
            if (!scope.active) return
            val target = contract.labelTarget(owner, callbackRoot)
            if (target == null) { release(owner); return }
            val previous = bindings[owner]
            if (previous?.target?.get() === target) {
                previous.lease.clean = enabled()
                gate.refresh(target)
                return
            }
            if (previous != null) release(owner)
            val lease = CleanViewGate.Owner(clean = enabled(), hiddenVisibility = View.GONE)
            val ownerRef = WeakReference(owner)
            val targetRef = WeakReference(target)
            val listener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    ownerRef.get()?.let { instance -> dispatch { ownerRef.get()?.let { update(it) } } }
                }
                override fun onViewDetachedFromWindow(view: View) {
                    // A stale detach is scoped to this owner's lease; a newer owner remains intact.
                    ownerRef.get()?.let { instance -> dispatch { ownerRef.get()?.let { update(it) } } }
                }
            }
            bindings[owner] = Binding(lease, targetRef, listener)
            target.addOnAttachStateChangeListener(listener)
            gate.bind(lease, target)
            gate.refresh(target)
        }
        fun enqueue(owner: Any, root: View? = null) {
            val ownerRef = WeakReference(owner)
            val rootRef = root?.let(::WeakReference)
            dispatch { ownerRef.get()?.let { update(it, rootRef?.get()) } }
        }
        HookRuntime.subscribe(FEATURE) { _ ->
            dispatch { bindings.keys.toList().forEach { update(it) } }
        }
        HookRuntime.onDispose(FEATURE) {
            dispatch { bindings.keys.toList().forEach(::release) }
        }
        for (method in listOf(contract.viewCreated, contract.bindObject, contract.bindParams)) {
            module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject
                if (owner != null) enqueue(owner, if (method == contract.viewCreated) chain.args.firstOrNull() as? View else null)
                result
            }
        }
        for (method in listOf(contract.unbind, contract.destroyView, contract.hostDestroy)) {
            module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                chain.thisObject?.let { owner ->
                    val ownerRef = WeakReference(owner)
                    dispatch { ownerRef.get()?.let(::release) }
                }
                result
            }
        }
        HookRuntime.event(FEATURE, "视频标签区域生命周期契约已注册")
    }

    /** Apply the current effective switch after a host configuration refresh. */
    fun refreshConfig(@Suppress("UNUSED_PARAMETER") app: Application) {
        val update = {
            bindings.keys.toList().forEach { owner ->
                val binding = bindings[owner] ?: return@forEach
                binding.lease.clean = ConfigClient.isReady && ConfigClient.snapshot().boolean(KEY)
                binding.target.get()?.let(gate::refresh)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) update() else main.post(update)
    }
}
