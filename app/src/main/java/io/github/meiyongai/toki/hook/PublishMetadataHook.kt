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
    internal fun init(module: XposedModule, loader: ClassLoader, symbols: HostSymbols = HostSymbols) {
        val desc = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
        val videoCell = symbols.resolve(loader, HostSymbol.VIDEO_CELL)
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val create = desc.getDeclaredMethod("onViewCreated", View::class.java)
        val bind = desc.getDeclaredMethod("U1", Any::class.java)
        val rebind = desc.getDeclaredMethod("Rr", params)
        val destroy = desc.getDeclaredMethod("onDestroyView")
        val hostDestroy = desc.getDeclaredMethod("onHostDestroy")
        val cellBind = videoCell.getDeclaredMethod(symbols.member(HostSymbol.VIDEO_CELL, "bind"), aweme)
        val cellUnselect = videoCell.getDeclaredMethod(symbols.member(HostSymbol.VIDEO_CELL, "unselect"), Boolean::class.javaPrimitiveType)
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = runCatching { desc.getDeclaredMethod("bo") }.getOrNull()?.takeIf { View::class.java.isAssignableFrom(it.returnType) }
        listOfNotNull(create, bind, rebind, destroy, hostDestroy, ownerRoot, cellBind, cellUnselect).forEach { it.isAccessible = true }
        val main = Handler(Looper.getMainLooper())
        val rows = WeakHashMap<Any, PublishMetadataRow>()
        val cellRows = WeakHashMap<View, PublishMetadataRow>()
        val cellViews = WeakHashMap<Any, java.lang.ref.WeakReference<View>>()
        val cellTimes = WeakHashMap<Any, Long?>()
        val cellRegions = WeakHashMap<Any, String?>()
        HookRuntime.event("PublishMetadataHook", "build=metadata-root-v3 mainThread=true retryBoundMs=8000")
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
        fun ensureRow(owner: Any, view: View?, source: String): Boolean {
            if (view != null) views[owner] = java.lang.ref.WeakReference(view)
            val boView = runCatching { ownerRoot?.invoke(owner) as? View }.getOrNull()
            val valid = PublishMetadataRow.resolveContainer(view ?: views[owner]?.get()) ?: PublishMetadataRow.resolveContainer(boView)
            if (valid == null) {
                val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
                if (seen.add(source)) HookRuntime.event(feature, "row root pending source=$source build=metadata-root-v3 retryBoundMs=8000")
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
                        else { retries.remove(target); HookRuntime.event(feature, "row root unavailable after bounded retry build=metadata-root-v3") }
                    } catch (error: Throwable) { retries.remove(target); report("retry", error) }
                }
            }
            retries[owner] = task
            main.postDelayed(task, 200L)
        }
        HookRuntime.onDispose(feature) {
            post("dispose") {
                rows.values.toList().forEach { it.close() }
                cellRows.values.toList().forEach { it.close() }; cellRows.clear(); cellViews.clear(); cellTimes.clear(); cellRegions.clear()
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
                rows.values.toList().forEach { it.configure(snapshot) }; cellRows.values.toList().forEach { it.configure(snapshot) }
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
        module.trackHook(feature, cellBind).intercept { chain ->
            val owner = chain.thisObject!!
            val result = chain.proceed()
            val value = chain.args[0]
            val seconds = if (value != null && aweme.isInstance(value)) timestamp.invoke(value) as Long else null
            val creator = if (value != null && aweme.isInstance(value)) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            post("cell-bind") {
                val root = (runCatching { owner.javaClass.getMethod("getRootView").invoke(owner) as? View }.getOrNull()
                    ?: runCatching { owner.javaClass.getMethod("getItemView").invoke(owner) as? View }.getOrNull())
                if (root == null) { HookRuntime.event(feature, "VideoViewCell root unavailable; no fallback injected"); return@post }
                cellViews[owner] = java.lang.ref.WeakReference(root); cellTimes[owner] = seconds; cellRegions[owner] = creatorRegion
                val container = root.findViewById<View>(2131368691) as? LinearLayout
                if (container == null || container.orientation != LinearLayout.VERTICAL) {
                    HookRuntime.event(feature, "VideoViewCell verified content root id=2131368691 missing; no fallback injected"); return@post
                }
                // A VideoDescAssem row already attached to this exact container owns it.
                val existing = cellRows[container]
                if (existing == null) cellRows[container] = PublishMetadataRow(container).also { it.configure(config); it.bind(seconds, creatorRegion) }
                else { existing.configure(config); existing.bind(seconds, creatorRegion) }
            }
            result
        }
        module.trackHook(feature, cellUnselect).intercept { chain ->
            val owner = chain.thisObject!!
            post("cell-unselect") {
                val root = cellViews.remove(owner)?.get() ?: return@post
                val container = root.findViewById<View>(2131368691) as? LinearLayout ?: return@post
                cellRows.remove(container)?.close(); cellTimes.remove(owner); cellRegions.remove(owner)
            }
            chain.proceed()
        }
        for (method in listOf(bind, rebind)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            val ticket = issue(owner)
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
            val localeCategory = "system-default"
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
