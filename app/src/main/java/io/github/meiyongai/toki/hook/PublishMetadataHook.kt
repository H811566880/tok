package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.LinearLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong

/** Direct named contract; host callbacks never inspect or mutate the view hierarchy. */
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
        HookRuntime.event("PublishMetadataHook", "build=metadata-wrap-v2 mainThread=true retryBoundMs=8000")
        val diagnosticSeen = WeakHashMap<Any, MutableSet<String>>()
        val times = WeakHashMap<Any, Long?>()
        val regions = WeakHashMap<Any, String?>()
        val configVersions = AtomicLong()
        val views = WeakHashMap<Any, java.lang.ref.WeakReference<View>>()
        val retries = WeakHashMap<Any, Runnable>()
        fun cancelRetry(owner: Any) { retries.remove(owner)?.let(main::removeCallbacks) }
        val issued = WeakHashMap<Any, Long>() // synchronized generation tickets, no view state
        val issueLock = Any()
        fun issue(owner: Any): Long = synchronized(issueLock) {
            val next = (issued[owner] ?: 0L) + 1
            issued[owner] = next
            next
        }
        fun isCurrent(owner: Any, ticket: Long): Boolean = synchronized(issueLock) { issued[owner] == ticket }
        var config: ConfigSnapshot? = null
        val feature = "PublishMetadataHook"
        fun report(operation: String, error: Throwable) {
            HookRuntime.failure(feature, error, "主线程视图操作失败: $operation")
            Log.e(feature, "主线程视图操作失败: $operation", error)
        }
        fun post(operation: String, action: () -> Unit) {
            val task = Runnable { try { action() } catch (error: Throwable) { report(operation, error) } }
            if (Looper.myLooper() == Looper.getMainLooper()) task.run() else main.post(task)
        }
        fun resolveContainer(view: View?): LinearLayout? {
            // Search only the assem-local subtree and its nearby ancestors, never Activity.rootView.
            for (candidate in generateSequence(view) { it.parent as? View }.take(5)) {
                val exact = candidate.findViewById<View>(2131368691) as? LinearLayout
                if (exact?.orientation == LinearLayout.VERTICAL && exact.findViewById<View>(2131370170) != null) return exact
                val description = candidate.findViewById<View>(2131370170) ?: continue
                val parent = generateSequence(description.parent as? View) { it.parent as? View }
                    .takeWhile { it !== candidate.parent }.filterIsInstance<LinearLayout>()
                    .firstOrNull { it.orientation == LinearLayout.VERTICAL }
                if (parent != null) return parent
            }
            return null
        }
        fun ensureRow(owner: Any, view: View?, source: String): Boolean {
            if (view != null) views[owner] = java.lang.ref.WeakReference(view)
            val boView = runCatching { ownerRoot?.invoke(owner) as? View }.getOrNull()
            val valid = resolveContainer(view ?: views[owner]?.get()) ?: resolveContainer(boView)
            if (valid == null) {
                val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
                if (seen.add(source)) HookRuntime.event(feature, "row root pending source=$source build=metadata-wrap-v2 retryBoundMs=8000")
                return false
            }
            val current = rows[owner]
            if (current != null && current.owns(valid)) {
                current.bind(times[owner], regions[owner]); current.configure(config)
            } else {
                rows.remove(owner)?.close()
                rows[owner] = PublishMetadataRow(valid).also { it.configure(config); it.bind(times[owner], regions[owner]) }
            }
            return true
        }
        fun renderWithRetry(owner: Any, view: View?, source: String) {
            cancelRetry(owner)
            if (ensureRow(owner, view, source)) return
            val started = android.os.SystemClock.uptimeMillis()
            val ticket = synchronized(issueLock) { issued[owner] }
            val weak = java.lang.ref.WeakReference(owner)
            val task = object : Runnable {
                override fun run() {
                    val target = weak.get() ?: return
                    if (synchronized(issueLock) { issued[target] } != ticket) { retries.remove(target); return }
                    try {
                        if (ensureRow(target, null, source)) { retries.remove(target); return }
                        if (android.os.SystemClock.uptimeMillis() - started < 8000L) main.postDelayed(this, 200L)
                        else { retries.remove(target); HookRuntime.event(feature, "row root unavailable after bounded retry build=metadata-wrap-v2") }
                    } catch (error: Throwable) { retries.remove(target); report("retry", error) }
                }
            }
            retries[owner] = task
            main.postDelayed(task, 200L)
        }
        fun invalidate(owner: Any, ticket: Long) {
            post("bind-start") {
                if (!isCurrent(owner, ticket)) return@post
                times.remove(owner); regions.remove(owner); rows[owner]?.bind(null)
            }
        }
        HookRuntime.onDispose(feature) {
            post("dispose") {
                rows.values.toList().forEach { it.close() }
                retries.values.toList().forEach(main::removeCallbacks); retries.clear()
                rows.clear(); diagnosticSeen.clear(); times.clear(); regions.clear(); views.clear()
                synchronized(issueLock) { issued.clear() }
            }
        }
        HookRuntime.subscribe(feature) { snapshot ->
            val ticket = configVersions.incrementAndGet()
            post("config") {
                if (configVersions.get() != ticket) return@post
                config = snapshot
                rows.values.toList().forEach { it.configure(snapshot) }
            }
        }
        module.trackHook(feature, create).intercept { chain ->
            val owner = chain.thisObject!!
            val view = chain.args[0] as? View
            val result = chain.proceed()
            post("onViewCreated") {
                renderWithRetry(owner, view, "onViewCreated")
            }
            result
        }
        for (method in listOf(bind, rebind)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            val ticket = issue(owner)
            invalidate(owner, ticket)
            val result = chain.proceed()
            // Reflection only reads model data; no views or UI-owned maps are touched here.
            val item = chain.args[0]
            val value = if (item != null && params.isInstance(item)) model.invoke(item) else null
            val seconds = if (value != null) timestamp.invoke(value) as Long else null
            val creator = if (value != null) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            val timeStatus = when { seconds == null -> "null"; seconds <= 0 || seconds > 253402300799L -> "invalid"; else -> "valid" }
            val locale = java.util.Locale.getDefault()
            val localeTag = locale.toLanguageTag()
            val localeCategory = if (localeTag == "und" || localeTag.isBlank()) "system" else "explicit-or-system"
            val rainbow = runCatching { config?.boolean("publish_metadata_rainbow") == true }.getOrDefault(false)
            HookRuntime.event("PublishMetadataTimeDiag", "source=${method.name} createTime=$timeStatus timezone=${java.util.TimeZone.getDefault().id} localeCategory=$localeCategory localeTag=$localeTag rainbow=$rainbow regionPresent=${!creatorRegion.isNullOrBlank()} regionIso2Valid=${creatorRegion?.trim()?.matches(Regex("(?i)^[a-z]{2}$")) == true}")
            post("bind-render") {
                if (!isCurrent(owner, ticket)) return@post
                times[owner] = seconds; regions[owner] = creatorRegion
                renderWithRetry(owner, null, method.name)
                rows[owner]?.bind(seconds, creatorRegion)
            }
            result
        }
        for (method in listOf(destroy, hostDestroy)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            val ticket = issue(owner)
            post("destroy") {
                if (!isCurrent(owner, ticket)) return@post
                cancelRetry(owner); views.remove(owner); diagnosticSeen.remove(owner)
                rows.remove(owner)?.close(); times.remove(owner); regions.remove(owner)
            }
            chain.proceed()
        }
    }
}
