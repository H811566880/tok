package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.LinearLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.util.WeakHashMap

/** Direct named contract; all required members are resolved before installing any hook. */
object PublishMetadataHook {
    fun init(module: XposedModule, loader: ClassLoader) {
        val desc = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val create = desc.getDeclaredMethod("onViewCreated", View::class.java)
        val bind = desc.getDeclaredMethod("U1", Any::class.java)
        val rebind = desc.getDeclaredMethod("Rr", params)
        val destroy = desc.getDeclaredMethod("onDestroyView")
        val hostDestroy = desc.getDeclaredMethod("onHostDestroy")
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = runCatching { desc.getDeclaredMethod("bo") }.getOrNull()?.takeIf { View::class.java.isAssignableFrom(it.returnType) }
        listOfNotNull(create, bind, rebind, destroy, hostDestroy, ownerRoot).forEach { it.isAccessible = true }
        val main = Handler(Looper.getMainLooper())
        val rows = WeakHashMap<Any, PublishMetadataRow>()
        val times = WeakHashMap<Any, Long?>()
        val regions = WeakHashMap<Any, String?>()
        val generations = WeakHashMap<Any, Long>()
        val tokenLock = Any()
        val issued = WeakHashMap<Any, Long>()
        fun issue(owner: Any): Long = synchronized(tokenLock) {
            val next = (issued[owner] ?: 0L) + 1L
            issued[owner] = next
            next
        }
        val feature = "PublishMetadataHook"
        var config: ConfigSnapshot? = null
        fun report(operation: String, error: Throwable) {
            HookRuntime.failure(feature, error, "主线程视图操作失败: $operation")
            Log.e(feature, "主线程视图操作失败: $operation", error)
        }
        fun post(operation: String, action: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                try { action() } catch (error: Throwable) { report(operation, error); throw error }
            } else main.post {
                try { action() } catch (error: Throwable) { report(operation, error) }
            }
        }
        fun enqueue(owner: Any, operation: String, action: (Long) -> Unit) {
            val generation = issue(owner)
            post(operation) {
                if ((issued[owner] ?: 0L) == generation) {
                    generations[owner] = generation
                    action(generation)
                }
            }
        }
        HookRuntime.onDispose(feature) { post("dispose") {
            rows.values.toList().forEach { it.close() }
            rows.clear(); times.clear(); regions.clear(); generations.clear()
        } }
        HookRuntime.subscribe(feature) { c -> post("config") {
            config = c
            rows.values.toList().forEach { it.configure(c) }
        } }
        fun ensureRow(owner: Any, view: View? = null) {
            val root = view?.findViewById<View>(2131368691)
                ?: ownerRoot?.let { runCatching { it.invoke(owner) as? View }.getOrNull() }?.findViewById(2131368691)
            val valid = root as? LinearLayout
            if (valid == null || valid.id != 2131368691 || valid.orientation != LinearLayout.VERTICAL || valid.findViewById<View>(2131370170) == null) {
                rows.remove(owner)?.close()
                HookRuntime.event(feature, "row root mismatch")
                return
            }
            val current = rows[owner]
            if (current != null && current.owns(valid)) {
                current.bind(times[owner], regions[owner]); current.configure(config)
                return
            }
            rows.remove(owner)?.close()
            rows[owner] = PublishMetadataRow(valid).also { it.configure(config); it.bind(times[owner], regions[owner]) }
        }
        module.trackHook(feature, create).intercept { chain ->
            val owner = chain.thisObject!!
            val view = chain.args[0] as? View
            val result = chain.proceed()
            enqueue(owner, "onViewCreated") { ensureRow(owner, view) }
            result
        }
        for (method in listOf(bind, rebind)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            // Reserve sequence on main before proceeding; prior queued bind cannot overwrite this bind.
            val token = issue(owner)
            post("bind-start") {
                if ((issued[owner] ?: 0L) == token) {
                    generations[owner] = token
                    times.remove(owner); regions.remove(owner); rows[owner]?.bind(null)
                }
            }
            val result = chain.proceed()
            // Reflective model reads stay on the callback thread and produce immutable values only.
            val item = chain.args[0]
            val value = if (item != null && params.isInstance(item)) model.invoke(item) else null
            val seconds = if (value != null) timestamp.invoke(value) as Long else null
            val creator = if (value != null) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            post("bind-render") {
                if ((issued[owner] ?: 0L) == token && generations[owner] == token) {
                    times[owner] = seconds; regions[owner] = creatorRegion
                    ensureRow(owner)
                    rows[owner]?.bind(seconds, creatorRegion)
                }
            }
            result
        }
        for (method in listOf(destroy, hostDestroy)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            enqueue(owner, "destroy") {
                rows.remove(owner)?.close(); times.remove(owner); regions.remove(owner)
                generations[owner] = (generations[owner] ?: 0L) + 1L
            }
            chain.proceed()
        }
    }
}
