package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Adds raw counts after each existing right-rail icon; original host listeners remain untouched. */
internal object InteractionCountHook {
    private data class Binding(val root: WeakReference<View>, val bind: java.lang.reflect.Method,
        val count: java.lang.reflect.Method, val container: java.lang.reflect.Method)
    private val main = Handler(Looper.getMainLooper())
    private val labels = WeakHashMap<Any, WeakReference<View>>()

    fun init(module: XposedModule, loader: ClassLoader) {
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val stats = loader.loadClass("com.ss.android.ugc.aweme.feed.model.AwemeStatistics")
        val getAweme = params.getMethod("getAweme").apply { isAccessible = true }
        val getStats = aweme.getMethod("getStatistics").apply { isAccessible = true }
        val classes = listOf(
            Triple("com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", "like"),
            Triple("com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", "comment"),
            Triple("com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", "favorite"),
            Triple("com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", "share")
        )
        HookRuntime.event("InteractionCountHook", "bind=Rr(VideoItemParams) stats=AwemeStatistics counts=exactInteger")
        val bindings = classes.map { (className, counterName, name) ->
            val type = loader.loadClass(className)
            val bind = type.getDeclaredMethod("Rr", params).apply { isAccessible = true }
            val counter = stats.getMethod(counterName).apply { isAccessible = true }
            val root = type.getMethod("bo").apply { isAccessible = true }
            Triple(name, bind, Pair(counter, root))
        }
        val feature = "InteractionCountHook"
        HookRuntime.onDispose(feature) {
            val clean = Runnable { labels.keys.toList().forEach(InteractionCountLabels::dispose); labels.clear() }
            if (Looper.myLooper() == Looper.getMainLooper()) clean.run() else main.post(clean)
        }
        HookRuntime.subscribe(feature) { snapshot ->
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
        for ((name, bind, pair) in bindings) {
            val counter = pair.first
            val rootMethod = pair.second
            module.trackHook(feature, bind, requiresConfiguration = false).intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject!!
                val model = chain.args.firstOrNull()?.let { runCatching { getAweme.invoke(it) }.getOrNull() }
                val statistics = model?.let { runCatching { getStats.invoke(it) }.getOrNull() }
                val value = statistics?.let { runCatching { counter.invoke(it) as Long }.getOrNull() }
                val root = runCatching { rootMethod.invoke(owner) as? View }.getOrNull()
                val current = ConfigClient.snapshot()?.boolean("interaction_counts_enabled") == true
                val update = Runnable {
                    try {
                        val icon = root?.let { v -> if (v is android.view.ViewGroup) v.getChildAt(0) else null }
                        InteractionCountLabels.render(owner, icon, value, current)
                        if (current && icon != null) labels[owner] = WeakReference(icon)
                        else labels.remove(owner)
                    } catch (error: Throwable) {
                        HookRuntime.failure(feature, error, "interaction count $name bind")
                        Log.e(feature, "count label bind $name failed", error)
                    }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) update.run() else main.post(update)
                result
            }
        }
    }
}
