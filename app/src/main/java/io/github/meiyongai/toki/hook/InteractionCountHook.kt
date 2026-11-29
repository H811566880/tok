package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Exact counter strings replace native count text only; host icon/listeners remain untouched. */
internal object InteractionCountHook {
    private data class Binding(val name: String, val bind: java.lang.reflect.Method,
        val counter: java.lang.reflect.Method, val contract: InteractionCountContract.Resolved)
    private val main = Handler(Looper.getMainLooper())
    private val labels = WeakHashMap<Any, WeakReference<TextView>>()

    fun init(module: XposedModule, loader: ClassLoader) {
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val stats = loader.loadClass("com.ss.android.ugc.aweme.feed.model.AwemeStatistics")
        val getAweme = params.getMethod("getAweme").apply { isAccessible = true }
        val getStats = aweme.getMethod("getStatistics").apply { isAccessible = true }
        val bindings = mutableListOf<Binding>()
        val failures = mutableListOf<String>()
        for (spec in InteractionCountContract.specs) {
            try {
                val type = loader.loadClass(spec.className)
                val contract = InteractionCountContract.resolve(type, params, spec)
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
        HookRuntime.onDispose("InteractionCountHook") {
            val clean = Runnable { labels.keys.toList().forEach(InteractionCountLabels::dispose); labels.clear() }
            if (Looper.myLooper() == Looper.getMainLooper()) clean.run() else main.post(clean)
        }
        HookRuntime.subscribe("InteractionCountHook") { snapshot ->
            val enabled = snapshot?.boolean("interaction_counts_enabled") == true
            val task = Runnable {
                labels.entries.toList().forEach { (owner, weak) ->
                    val label = weak.get()
                    if (!enabled) { InteractionCountLabels.dispose(owner); labels.remove(owner) }
                    else if (label == null) labels.remove(owner)
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) task.run() else main.post(task)
        }
        var installed = 0
        InteractionCountContract.independently(bindings, { binding ->
            module.trackHook("InteractionCountHook", binding.bind, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject ?: return@intercept result
                val model = chain.args.firstOrNull()?.let { runCatching { getAweme.invoke(it) }.getOrNull() }
                val statistics = model?.let { runCatching { getStats.invoke(it) }.getOrNull() }
                val value = statistics?.let { runCatching { binding.counter.invoke(it) as Long }.getOrNull() }
                // The DEX-verified component owns the exact native counter TextView.
                val target = runCatching { binding.contract.label(owner) }.getOrNull()
                val current = ConfigClient.snapshot()?.boolean("interaction_counts_enabled") == true
                val update = Runnable {
                    try {
                        InteractionCountLabels.render(owner, target, value, current)
                        if (current && target != null) labels[owner] = WeakReference(target) else labels.remove(owner)
                    } catch (error: Throwable) {
                        HookRuntime.failure("InteractionCountHook", error, "interaction count ${binding.name} bind")
                        Log.e("InteractionCountHook", "count label bind ${binding.name} failed", error)
                    }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) update.run() else main.post(update)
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
