package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Exact counter strings replace native count text only; host icon/listeners remain untouched. */
internal object InteractionCountHook {
    private data class Binding(val name: String, val bind: java.lang.reflect.Method,
        val counter: java.lang.reflect.Method, val contract: InteractionCountContract.Resolved)
    private val main = Handler(Looper.getMainLooper())
    private data class State(val binding: Binding, val model: WeakReference<Any>)
    private val bound = WeakHashMap<Any, State>()

    fun init(module: XposedModule, loader: ClassLoader) {
        val scope = HookRuntime.scope("InteractionCountHook")
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val stats = loader.loadClass("com.ss.android.ugc.aweme.feed.model.AwemeStatistics")
        val getAweme = params.getMethod("getAweme").apply { isAccessible = true }
        val getStats = aweme.getMethod("getStatistics").apply { isAccessible = true }
        val bindings = mutableListOf<Binding>()
        val failures = mutableListOf<String>()
        val identity = HostDexIndex.identity(listOf(moduleApplicationInfo.sourceDir) + moduleApplicationInfo.splitSourceDirs.orEmpty())
        val contracts = InteractionCountContract.resolveCompatible(loader, params, identity)
        for ((spec, contract) in contracts) {
            try {
                val counter = stats.getMethod(spec.counter).apply {
                    require(returnType == java.lang.Long.TYPE && parameterCount == 0) { "Counter must return long" }
                    isAccessible = true
                }
                bindings += Binding(spec.name, contract.bind, counter, contract)
            } catch (error: Exception) {
                failures += "${spec.name}: ${error.javaClass.simpleName}"
                HookRuntime.event("InteractionCountHook", "${spec.name} 不可用：${error.javaClass.simpleName}")
            } catch (error: LinkageError) {
                failures += "${spec.name}: ${error.javaClass.simpleName}"
                HookRuntime.event("InteractionCountHook", "${spec.name} 不可用：${error.javaClass.simpleName}")
            }
        }
        check(bindings.isNotEmpty()) { "No interaction count component contract resolved" }
        HookRuntime.event("InteractionCountHook", "计数契约已解析：${bindings.joinToString { it.name }}; skipped=${failures.joinToString()}")
        fun enabled() = scope.active && ConfigClient.isReady && ConfigClient.snapshot().boolean("interaction_counts_enabled")
        fun update(owner: Any) {
            val state = bound[owner] ?: return
            val target = try { state.binding.contract.label(owner) } catch (error: Exception) {
                HookRuntime.count("InteractionCountHook", "label-error:${state.binding.name}"); null
            }
            HookRuntime.count("InteractionCountHook", (if (target == null) "label-missing:" else "label-resolved:") + state.binding.name)
            InteractionCountLabels.observe(owner, target, enabled(), ::enabled) {
                val model = state.model.get()
                try {
                    model?.let { getStats.invoke(it) }?.let { state.binding.counter.invoke(it) as? Long }
                } catch (_: Exception) {
                    HookRuntime.count("InteractionCountHook", "counter-error:${state.binding.name}"); null
                }
            }
        }
        fun dispatch(action: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post { action() }
        }
        HookRuntime.onDispose("InteractionCountHook") {
            dispatch { bound.keys.toList().forEach(InteractionCountLabels::dispose); bound.clear() }
        }
        HookRuntime.subscribe("InteractionCountHook") { _ ->
            // Read effective configuration when executed, never a stale queued boolean.
            dispatch { bound.keys.toList().forEach { owner -> update(owner) } }
        }
        var installed = 0
        InteractionCountContract.independently(bindings, { binding ->
            module.trackHook("InteractionCountHook", binding.contract.viewCreated, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject
                if (owner != null) dispatch { if (scope.active) update(owner) }
                result
            }
            module.trackHook("InteractionCountHook", binding.bind, requiresConfiguration = false).intercept { chain ->
                val owner = chain.thisObject
                // Detach before the host rebind so old counts cannot contaminate the new host text.
                if (owner != null && Looper.myLooper() == Looper.getMainLooper()) InteractionCountLabels.dispose(owner)
                val result = chain.proceed()
                if (owner == null) return@intercept result
                val model = chain.args.firstOrNull()?.let { runCatching { getAweme.invoke(it) }.getOrNull() }
                dispatch {
                    if (scope.active) {
                        InteractionCountLabels.dispose(owner)
                        if (model == null) bound.remove(owner)
                        else bound[owner] = State(binding, WeakReference(model))
                        update(owner)
                    }
                }
                result
            }
            installed++
            HookRuntime.event("InteractionCountHook", "${binding.name} 计数已注册")
        }, { binding, error ->
            failures += "${binding.name}: ${error.javaClass.simpleName}"
            HookRuntime.event("InteractionCountHook", "${binding.name} 注册失败：${error.javaClass.simpleName}")
        })
        check(installed > 0) { "No interaction count hook registered" }
        if (failures.isNotEmpty()) HookRuntime.state("InteractionCountHook", "部分控件不可用：${failures.joinToString()}")
        HookRuntime.detail("InteractionCountHook", "已注册=$installed/${bindings.size}; 不可用=${failures.joinToString()}")
    }
}
