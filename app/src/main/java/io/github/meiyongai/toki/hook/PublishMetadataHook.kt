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
    // Main-thread only. Values MUST NOT strongly retain their weak container keys.
    // The generated child owns its controller; the registry only observes it weakly.
    private class RowEntry(val row: java.lang.ref.WeakReference<PublishMetadataRow>, val detach: View.OnAttachStateChangeListener)
    private val containerRows = WeakHashMap<View, RowEntry>()
    private val ownerContainers = WeakHashMap<Any, java.lang.ref.WeakReference<LinearLayout>>()

    internal fun ensureForOwner(owner: Any, container: LinearLayout, config: ConfigSnapshot?,
                                seconds: Long?, region: String?, update: Boolean = true): PublishMetadataRow {
        check(Looper.myLooper() == Looper.getMainLooper())
        require(container.id == 2131368691 && container.orientation == LinearLayout.VERTICAL)
        ownerContainers[owner] = java.lang.ref.WeakReference(container)
        // Recover even if a registry entry was lost, without touching a host view tag.
        val children = (0 until container.childCount).mapNotNull {
            (container.getChildAt(it).tag as? PublishMetadataRow)?.takeIf { row -> row.owns(container) }
        }
        val entry = containerRows[container]
        val current = entry?.row?.get()?.takeIf { it.owns(container) }
        val row = current ?: children.firstOrNull() ?: PublishMetadataRow(container)
        children.filter { it !== row }.forEach { it.close() }
        if (current !== row) {
            entry?.let { container.removeOnAttachStateChangeListener(it.detach) }
            val detach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) { disposeContainer(v) }
            }
            containerRows[container] = RowEntry(java.lang.ref.WeakReference(row), detach)
            container.addOnAttachStateChangeListener(detach)
        }
        if (update) row.bind(seconds, region)
        row.configure(config)
        return row
    }
    internal fun releaseOwner(owner: Any) {
        // A desc destroy / cell unselect is NOT a content-container destruction.
        // Keep the in-flow row for the partner and for the next recycled bind.
        ownerContainers.remove(owner)
    }
    private fun disposeContainer(container: View) {
        val entry = containerRows.remove(container) ?: return
        container.removeOnAttachStateChangeListener(entry.detach)
        entry.row.get()?.close()
        ownerContainers.entries.removeAll { it.value.get() == null || it.value.get() === container }
    }
    internal fun disposeRows() {
        containerRows.keys.toList().forEach(::disposeContainer)
        ownerContainers.clear()
    }

    internal fun init(module: XposedModule, loader: ClassLoader, symbols: HostSymbols = HostSymbols) {
        val desc = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
        val videoCell = symbols.resolve(loader, HostSymbol.VIDEO_CELL)
        val authorAssem = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem")
        val authorCreated = authorAssem.getDeclaredMethod("onViewCreated", View::class.java)
        val authorBind = authorAssem.getDeclaredMethod("Rr", loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val authorRoot = authorAssem.getDeclaredMethod("bo").apply { check(View::class.java.isAssignableFrom(returnType)); isAccessible = true }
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
        listOfNotNull(create, bind, rebind, destroy, hostDestroy, ownerRoot, cellBind, cellUnselect, authorCreated, authorBind).forEach { it.isAccessible = true }
        val main = Handler(Looper.getMainLooper())
        HookRuntime.event("PublishMetadataHook", "build=metadata-shared-container-v4 mainThread=true retryBoundMs=8000")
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
        val lastTimeDiagnostic = AtomicLong(-5000L)
        fun report(operation: String, error: Throwable) {
            HookRuntime.failure(feature, error, "主线程视图操作失败: $operation")
            Log.e(feature, "主线程视图操作失败: $operation", error)
        }
        fun post(operation: String, action: () -> Unit) {
            val task = Runnable { try { action() } catch (error: Throwable) { report(operation, error) } }
            if (Looper.myLooper() == Looper.getMainLooper()) task.run() else main.post(task)
        }
        val fallbackRows = WeakHashMap<Any, PublishMetadataRow>()
        fun authorContainer(root: View?, owner: Any? = null): LinearLayout? {
            // LLJLL is the verified author TextView field on VideoAuthorInfoRelationAssem.
            // Prefer that exact component anchor; ID lookup is only a safe fallback.
            val text = (owner?.let { runCatching {
                it.javaClass.getDeclaredField("LLJLL").apply { isAccessible = true }.get(it) as? View
            }.getOrNull() } ?: root?.findViewById<View>(2131400082)) as? android.widget.TextView ?: return null
            val parent = text.parent as? android.view.ViewGroup ?: return null
            val existing = (0 until parent.childCount).mapNotNull { parent.getChildAt(it) as? LinearLayout }
                .firstOrNull { it.getTag(0x7f0f7a11) != null }
            if (existing != null) return existing
            val index = parent.indexOfChild(text)
            val rowHost = LinearLayout(text.context).apply {
                orientation = LinearLayout.VERTICAL
                id = View.generateViewId()
                layoutParams = text.layoutParams?.let { android.view.ViewGroup.LayoutParams(it) }
            }
            PublishMetadataRow.markAuthorFallback(rowHost)
            parent.addView(rowHost, index + 1)
            return rowHost
        }
        fun ensureAuthorRow(owner: Any, view: View?, source: String): Boolean {
            val root = view ?: runCatching { authorRoot.invoke(owner) as? View }.getOrNull()
            val host = authorContainer(root, owner) ?: return false
            val row = fallbackRows[owner]?.takeIf { it.owns(host) } ?: PublishMetadataRow.createAuthorFallback(host).also { fallbackRows[owner] = it }
            row.configure(config); row.bind(times[owner], regions[owner])
            HookRuntime.event(feature, "author fallback active source=$source textId=2131400082 noDescRequired=true")
            return true
        }
        fun ensureRow(owner: Any, view: View?, source: String): Boolean {
            if (view != null) views[owner] = java.lang.ref.WeakReference(view)
            val boView = runCatching { ownerRoot?.invoke(owner) as? View }.getOrNull()
            val valid = PublishMetadataRow.resolveContainer(view ?: views[owner]?.get()) ?: PublishMetadataRow.resolveContainer(boView)
            if (valid == null) {
                val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
                if (seen.add(source)) HookRuntime.event(feature, "row root pending source=$source build=metadata-shared-container-v4 retryBoundMs=8000")
                return false
            }
            fallbackRows.remove(owner)?.close()
            ensureForOwner(owner, valid, config, times[owner], regions[owner], times.containsKey(owner))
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
                        else { retries.remove(target); HookRuntime.event(feature, "row root unavailable after bounded retry build=metadata-shared-container-v4") }
                    } catch (error: Throwable) { retries.remove(target); report("retry", error) }
                }
            }
            retries[owner] = task
            main.postDelayed(task, 200L)
        }
        HookRuntime.onDispose(feature) {
            post("dispose") {
                fallbackRows.values.toList().forEach { it.close() }; fallbackRows.clear()
                disposeRows()
                retries.values.toList().forEach(main::removeCallbacks); retries.clear()
                diagnosticSeen.clear(); times.clear(); regions.clear(); views.clear()
                synchronized(issueLock) { issued.clear() }
            }
        }
        HookRuntime.subscribe(feature) { snapshot ->
            val ticket = configVersions.incrementAndGet()
            post("config") {
                if (configVersions.get() != ticket) return@post
                config = snapshot
                containerRows.values.toList().forEach { it.row.get()?.configure(snapshot) }
            }
        }
        module.trackHook(feature, create).intercept { chain ->
            val owner = chain.thisObject!!
            val view = chain.args[0] as? View
            val result = chain.proceed()
            post("onViewCreated") {
                if (!ensureRow(owner, view, "onViewCreated")) ensureAuthorRow(owner, view, "onViewCreated")
            }
            result
        }
        module.trackHook(feature, authorCreated).intercept { chain ->
            val owner = chain.thisObject!!; val view = chain.args[0] as? View
            val result = chain.proceed()
            post("author-onViewCreated") { ensureAuthorRow(owner, view, "author-onViewCreated") }
            result
        }
        module.trackHook(feature, authorBind).intercept { chain ->
            val owner = chain.thisObject!!; val result = chain.proceed()
            val item = chain.args[0]; val value = if (item != null && params.isInstance(item)) model.invoke(item) else null
            val seconds = if (value != null) timestamp.invoke(value) as Long else null
            val creator = if (value != null) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            val ticket = issue(owner)
            post("author-bind") { if (isCurrent(owner, ticket)) { times[owner]=seconds; regions[owner]=creatorRegion
                if (!ensureRow(owner, null, "author-bind") && !ensureAuthorRow(owner, null, "author-bind")) HookRuntime.event(feature, "author fallback anchor absent textId=2131400082; skipped")
            } }
            result
        }
        module.trackHook(feature, cellBind).intercept { chain ->
            val owner = chain.thisObject!!
            val result = chain.proceed()
            val value = chain.args[0]
            val seconds = if (value != null && aweme.isInstance(value)) timestamp.invoke(value) as Long else null
            val creator = if (value != null && aweme.isInstance(value)) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            val ticket = issue(owner)
            post("cell-bind") {
                if (!isCurrent(owner, ticket)) return@post
                times[owner] = seconds; regions[owner] = creatorRegion
                val root = (runCatching { owner.javaClass.getMethod("getRootView").invoke(owner) as? View }.getOrNull()
                    ?: runCatching { owner.javaClass.getMethod("getItemView").invoke(owner) as? View }.getOrNull())
                // Same verified f4q resolution and bounded retry as the description path;
                // no caption or VideoDescAssem callback is required.
                renderWithRetry(owner, root, "cell-bind")
            }
            result
        }
        module.trackHook(feature, cellUnselect).intercept { chain ->
            val owner = chain.thisObject!!
            val ticket = issue(owner)
            post("cell-unselect") {
                if (!isCurrent(owner, ticket)) return@post
                cancelRetry(owner); releaseOwner(owner)
                views.remove(owner); times.remove(owner); regions.remove(owner); diagnosticSeen.remove(owner)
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
            val now = android.os.SystemClock.uptimeMillis()
            val previous = lastTimeDiagnostic.get()
            if (now - previous >= 5000L && lastTimeDiagnostic.compareAndSet(previous, now)) HookRuntime.event("PublishMetadataTimeDiag", "source=${method.name} createTime=$timeStatus timezone=${java.util.TimeZone.getDefault().id} localeCategory=$localeCategory localeTag=$localeTag rainbow=$rainbow regionPresent=${!creatorRegion.isNullOrBlank()} regionIso2Valid=${creatorRegion?.trim()?.matches(Regex("(?i)^[a-z]{2}$")) == true}")
            post("bind-render") {
                if (!isCurrent(owner, ticket)) return@post
                times[owner] = seconds; regions[owner] = creatorRegion
                renderWithRetry(owner, null, method.name)
            }
            result
        }
        for (method in listOf(destroy, hostDestroy)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            val ticket = issue(owner)
            post("destroy") {
                if (!isCurrent(owner, ticket)) return@post
                cancelRetry(owner); views.remove(owner); diagnosticSeen.remove(owner)
                fallbackRows.remove(owner)?.close()
                releaseOwner(owner); times.remove(owner); regions.remove(owner)
            }
            chain.proceed()
        }
    }
}
