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
    private class RowEntry(val row: java.lang.ref.WeakReference<PublishMetadataRow>,
                           val detach: View.OnAttachStateChangeListener,
                           var videoAid: String?, val authorFallback: Boolean)
    private val containerRows = WeakHashMap<View, RowEntry>()
    private val ownerContainers = WeakHashMap<Any, java.lang.ref.WeakReference<LinearLayout>>()
    // Aweme.getAid(), never author text, timestamps, or diagnostic IDs. All access is on main.
    private val videoContainers = mutableMapOf<String, java.lang.ref.WeakReference<LinearLayout>>()

    // The label owns its attachment listener/controller, including during temporary detach.
    // Registry values must never retain that listener (and, through it, their weak view key).
    private class InlineEntry(val controller: java.lang.ref.WeakReference<AuthorTimestamp>, val aid: String)
    private val inlineAuthors = WeakHashMap<android.widget.TextView, InlineEntry>()
    private val ownerAuthors = WeakHashMap<Any, java.lang.ref.WeakReference<android.widget.TextView>>()
    private val videoAuthors = mutableMapOf<String, java.lang.ref.WeakReference<android.widget.TextView>>()
    private fun removeInline(label: android.widget.TextView) {
        val entry = inlineAuthors.remove(label) ?: return
        entry.controller.get()?.close()
        if (videoAuthors[entry.aid]?.get() === label) videoAuthors.remove(entry.aid)
        ownerAuthors.entries.removeAll { it.value.get() == null || it.value.get() === label }
    }
    internal fun releaseInline(aid: String) { videoAuthors[aid]?.get()?.let(::removeInline) }

    internal fun ensureInlineAuthor(label: android.widget.TextView, aid: String, config: ConfigSnapshot?, seconds: Long?, region: String? = null): AuthorTimestamp {
        check(Looper.myLooper() == Looper.getMainLooper())
        videoContainer(aid)?.let(::disposeContainer)
        videoAuthors[aid]?.get()?.takeIf { it !== label }?.let(::removeInline)
        val entry = inlineAuthors[label]
        if (entry != null && entry.aid != aid) removeInline(label)
        var controller = inlineAuthors[label]?.controller?.get()
        if (controller == null) {
            controller = AuthorTimestamp(label, observeAttachment = true)
            inlineAuthors[label] = InlineEntry(java.lang.ref.WeakReference(controller), aid)
        }
        videoAuthors[aid] = java.lang.ref.WeakReference(label)
        controller.bind(seconds, region); controller.configure(config)
        return controller
    }

    internal fun renderPlacement(owner: Any, caption: LinearLayout?, author: android.widget.TextView?, aid: String?, hasCaption: Boolean?, config: ConfigSnapshot?, seconds: Long?, region: String?): Boolean {
        if (aid.isNullOrBlank() || hasCaption == null) return true
        if (!hasCaption) {
            ownerContainers[owner]?.get()?.let(::disposeContainer)
            videoContainer(aid)?.let(::disposeContainer)
            if (author == null) return false
            ensureInlineAuthor(author, aid, config, seconds, region)
            ownerAuthors[owner] = java.lang.ref.WeakReference(author)
        } else {
            author?.let(::removeInline); releaseInline(aid)
            if (caption == null) return false
            ensureForOwner(owner, caption, config, seconds, region, videoAid = aid)
        }
        return true
    }

    private fun videoContainer(aid: String): LinearLayout? {
        val container = videoContainers[aid]?.get()
        val entry = container?.let { containerRows[it] }
        if (container != null && entry?.videoAid == aid && entry.row.get()?.owns(container) == true) return container
        videoContainers.remove(aid)
        return null
    }
    internal fun hasDescriptionRow(aid: String): Boolean =
        videoContainer(aid)?.let { containerRows[it]?.authorFallback == false } == true
    internal fun shouldUseAuthorFallback(aid: String?, hasCaption: Boolean): Boolean =
        !aid.isNullOrBlank() && !hasCaption && !hasDescriptionRow(aid)

    internal fun ensureForOwner(owner: Any, container: LinearLayout, config: ConfigSnapshot?,
                                seconds: Long?, region: String?, update: Boolean = true,
                                videoAid: String? = null): PublishMetadataRow {
        require(container.id == 2131368691 && container.orientation == LinearLayout.VERTICAL)
        return ensureInContainer(owner, container, config, seconds, region, update, videoAid, false)
    }
    internal fun ensureAuthorForOwner(owner: Any, container: LinearLayout, config: ConfigSnapshot?,
                                      seconds: Long?, region: String?, videoAid: String): PublishMetadataRow? {
        check(Looper.myLooper() == Looper.getMainLooper())
        require(PublishMetadataRow.isAuthorFallback(container))
        if (hasDescriptionRow(videoAid)) {
            releaseAuthorFallback(owner)
            (container.parent as? android.view.ViewGroup)?.removeView(container)
            return null
        }
        return ensureInContainer(owner, container, config, seconds, region, true, videoAid, true)
    }
    private fun ensureInContainer(owner: Any, container: LinearLayout, config: ConfigSnapshot?,
                                  seconds: Long?, region: String?, update: Boolean,
                                  videoAid: String?, authorFallback: Boolean): PublishMetadataRow {
        check(Looper.myLooper() == Looper.getMainLooper())
        val aid = videoAid?.takeIf { it.isNotBlank() } ?: containerRows[container]?.videoAid.takeUnless { update }
        var previous: Pair<Long?, String?>? = null
        if (aid != null) {
            // Placement is exclusive even when a direct/late description callback bypasses renderPlacement.
            if (!authorFallback) releaseInline(aid)
            // A description arriving after author bind retires that fallback, even though
            // the callbacks have different owners and use different parent containers.
            videoContainer(aid)?.takeIf { it !== container }?.let { old ->
                if (!update) previous = containerRows[old]?.row?.get()?.snapshot()
                disposeContainer(old)
            }
        }
        val entry = containerRows[container]
        val previousAid = entry?.videoAid
        if (previousAid != null && previousAid != aid && videoContainers[previousAid]?.get() === container)
            videoContainers.remove(previousAid)
        ownerContainers[owner] = java.lang.ref.WeakReference(container)
        val children = (0 until container.childCount).mapNotNull {
            (container.getChildAt(it).tag as? PublishMetadataRow)?.takeIf { row -> row.owns(container) }
        }
        val current = entry?.row?.get()?.takeIf { it.owns(container) }
        val row = current ?: children.firstOrNull() ?: if (authorFallback)
            PublishMetadataRow.createAuthorFallback(container) else PublishMetadataRow(container)
        children.filter { it !== row }.forEach { it.close() }
        if (current !== row) {
            entry?.let { container.removeOnAttachStateChangeListener(it.detach) }
            val detach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) { disposeContainer(v) }
            }
            containerRows[container] = RowEntry(java.lang.ref.WeakReference(row), detach, aid, authorFallback)
            container.addOnAttachStateChangeListener(detach)
        } else entry?.videoAid = aid
        if (aid != null) videoContainers[aid] = java.lang.ref.WeakReference(container)
        if (update) row.bind(seconds, region) else previous?.let { row.bind(it.first, it.second) }
        row.configure(config)
        return row
    }
    internal fun releaseAuthorFallback(owner: Any) {
        ownerContainers[owner]?.get()?.takeIf { containerRows[it]?.authorFallback == true }?.let(::disposeContainer)
    }
    internal fun releaseOwner(owner: Any) {
        // An owner disappearing must not destroy the row shared by its partner.
        ownerContainers.remove(owner); ownerAuthors.remove(owner)
    }
    private fun disposeContainer(container: View) {
        val entry = containerRows.remove(container) ?: return
        val aid = entry.videoAid
        if (aid != null && videoContainers[aid]?.get() === container) videoContainers.remove(aid)
        container.removeOnAttachStateChangeListener(entry.detach)
        entry.row.get()?.close()
        ownerContainers.entries.removeAll { it.value.get() == null || it.value.get() === container }
    }
    internal fun disposeRows() {
        containerRows.keys.toList().forEach(::disposeContainer)
        ownerContainers.clear(); videoContainers.clear()
        inlineAuthors.keys.toList().forEach(::removeInline); videoAuthors.clear(); ownerAuthors.clear()
    }

    internal fun init(module: XposedModule, loader: ClassLoader, symbols: HostSymbols = HostSymbols) {
        val desc = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
        val videoCell = symbols.resolve(loader, HostSymbol.VIDEO_CELL)
        val authorAssem = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem")
        // LLJLL/2131400082 is the native postTimeView, not the nickname title.
        val authorLabelField = authorAssem.getDeclaredField("LLJLILLLLZIIL").apply {
            check(android.widget.TextView::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val authorBind = authorAssem.getDeclaredMethod("Rr", loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val authorUpdate = authorAssem.getDeclaredMethod("U1", Any::class.java)
        val authorCreate = authorAssem.getDeclaredMethod("onViewCreated", View::class.java)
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
        val videoId = aweme.getMethod("getAid").apply { check(returnType == String::class.java) }
        val caption = aweme.getMethod("getDesc").apply { check(returnType == String::class.java) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = runCatching { desc.getDeclaredMethod("bo") }.getOrNull()?.takeIf { View::class.java.isAssignableFrom(it.returnType) }
        listOfNotNull(create, bind, rebind, destroy, hostDestroy, ownerRoot, cellBind, cellUnselect, authorBind, authorUpdate, authorCreate).forEach { it.isAccessible = true }
        val main = Handler(Looper.getMainLooper())
        HookRuntime.event("PublishMetadataHook", "build=metadata-author-region-v9 mainThread=true retryBoundMs=8000")
        val diagnosticSeen = WeakHashMap<Any, MutableSet<String>>()
        val videoIds = WeakHashMap<Any, String?>()
        val captions = WeakHashMap<Any, Boolean>()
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
        val scope = HookRuntime.scope(feature)
        val lastTimeDiagnostic = AtomicLong(-5000L)
        fun report(operation: String, error: Throwable) {
            HookRuntime.failure(feature, error, "主线程视图操作失败: $operation")
            Log.e(feature, "主线程视图操作失败: $operation", error)
        }
        fun post(operation: String, action: () -> Unit) {
            val task = Runnable { if (operation == "dispose" || scope.active) {
                try { action() } catch (error: Throwable) { report(operation, error) }
            } }
            if (Looper.myLooper() == Looper.getMainLooper()) task.run() else main.post(task)
        }
        fun authorLabel(root: View?, owner: Any): android.widget.TextView? {
            val exact = runCatching { authorLabelField.get(owner) as? android.widget.TextView }.getOrNull()
            if (exact != null) return exact
            var result: android.widget.TextView? = null; var count = 0
            fun walk(v: View) {
                if (v.id == 2131397052 && v is android.widget.TextView) { result = v; count++ }
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            if (root != null) walk(root)
            return result?.takeIf { count == 1 }
        }
        fun ensureAuthorRow(owner: Any, view: View?, source: String): Boolean {
            val aid = videoIds[owner]?.takeIf { it.isNotBlank() } ?: return false
            if (captions[owner] != false) return true
            ownerContainers[owner]?.get()?.let(::disposeContainer)
            videoContainer(aid)?.let(::disposeContainer)
            val root = view ?: views[owner]?.get() ?: runCatching {
                (if (authorAssem.isInstance(owner)) authorRoot else ownerRoot)?.invoke(owner) as? View
            }.getOrNull()
            val label = authorLabel(root, owner)
            if (label == null) {
                val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
                if (seen.add("author-label:$source")) HookRuntime.event(feature, "author nickname unresolved source=$source rootPresent=${root != null} build=metadata-author-region-v9 retryBoundMs=8000")
                return false
            }
            return renderPlacement(owner, null, label, aid, false, config, times[owner], regions[owner])
        }
        fun ensureRow(owner: Any, view: View?, source: String): Boolean {
            if (view != null) views[owner] = java.lang.ref.WeakReference(view)
            if (captions[owner] == false) return ensureAuthorRow(owner, view, source)
            if (captions[owner] == true) videoIds[owner]?.let(::releaseInline)
            val boView = runCatching { ownerRoot?.invoke(owner) as? View }.getOrNull()
            val valid = PublishMetadataRow.resolveContainer(view ?: views[owner]?.get()) ?: PublishMetadataRow.resolveContainer(boView)
            if (valid == null) {
                val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
                if (seen.add(source)) HookRuntime.event(feature, "row root pending source=$source build=metadata-author-region-v9 retryBoundMs=8000")
                return false
            }
            // An unbound description owner has no verified video identity yet.
            // Keep the populated author fallback until a real model bind can promote it.
            if (!times.containsKey(owner) && videoIds[owner].isNullOrBlank()) return true
            return renderPlacement(owner, valid, null, videoIds[owner], captions[owner], config, times[owner], regions[owner])
        }
        fun renderWithRetry(owner: Any, view: View?, source: String) {
            cancelRetry(owner)
            if (ensureRow(owner, view, source)) return
            val started = android.os.SystemClock.uptimeMillis()
            val ticket = synchronized(issueLock) { issued[owner] }
            val weak = java.lang.ref.WeakReference(owner)
            val task = object : Runnable {
                override fun run() {
                    if (!scope.active) return
                    val target = weak.get() ?: return
                    if (synchronized(issueLock) { issued[target] } != ticket) { retries.remove(target); return }
                    try {
                        if (ensureRow(target, null, source)) { retries.remove(target); return }
                        if (android.os.SystemClock.uptimeMillis() - started < 8000L) main.postDelayed(this, 200L)
                        else { retries.remove(target); HookRuntime.event(feature, "row root unavailable after bounded retry build=metadata-author-region-v9") }
                    } catch (error: Throwable) { retries.remove(target); report("retry", error) }
                }
            }
            retries[owner] = task
            main.postDelayed(task, 200L)
        }
        fun clearBinding(owner: Any) {
            cancelRetry(owner)
            val aid = videoIds.remove(owner)
            val container = ownerContainers.remove(owner)?.get()
            val label = ownerAuthors.remove(owner)?.get()
            times.remove(owner); regions.remove(owner); captions.remove(owner)
            // Explicit absence is not an unbound onViewCreated: retire only this
            // owner's placement, still on its old aid, unless a bound partner shares it.
            // Never clear by aid alone: a different owner may have recycled the view.
            if (!aid.isNullOrBlank()) {
                if (container != null && containerRows[container]?.videoAid == aid &&
                    ownerContainers.none { (other, ref) -> ref.get() === container && videoIds[other] == aid })
                    disposeContainer(container)
                if (label != null && inlineAuthors[label]?.aid == aid &&
                    ownerAuthors.none { (other, ref) -> ref.get() === label && videoIds[other] == aid })
                    removeInline(label)
            }
            // Keep the cached view for reuse and the generation ticket to reject stale posts.
        }
        HookRuntime.onDispose(feature) {
            post("dispose") {
                disposeRows()
                retries.values.toList().forEach(main::removeCallbacks); retries.clear()
                diagnosticSeen.clear(); times.clear(); regions.clear(); views.clear(); videoIds.clear(); captions.clear()
                synchronized(issueLock) { issued.clear() }
            }
        }
        HookRuntime.subscribe(feature) { snapshot ->
            val ticket = configVersions.incrementAndGet()
            post("config") {
                if (configVersions.get() != ticket) return@post
                config = snapshot
                containerRows.values.toList().forEach { it.row.get()?.configure(snapshot) }
                inlineAuthors.values.toList().forEach { it.controller.get()?.configure(snapshot) }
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
        module.trackHook(feature, authorCreate).intercept { chain ->
            val owner = chain.thisObject!!
            val view = chain.args[0] as? View
            val result = chain.proceed()
            post("author-onViewCreated") { renderWithRetry(owner, view, "author-onViewCreated") }
            result
        }
        for (method in listOf(authorBind, authorUpdate)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!; val ticket = issue(owner); val result = chain.proceed()
            val item = chain.args[0]; val value = if (item != null && params.isInstance(item)) model.invoke(item) else null
            val aid = value?.let { videoId.invoke(it) as String? }
            val hasCaption = value?.let { !(caption.invoke(it) as String?).isNullOrBlank() } == true
            val seconds = if (value != null) timestamp.invoke(value) as Long else null
            val creator = if (value != null) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            post("author-bind") {
                if (!isCurrent(owner, ticket)) return@post
                if (value == null) { clearBinding(owner); return@post }
                videoIds[owner]=aid; captions[owner]=hasCaption; times[owner]=seconds; regions[owner]=creatorRegion
                if (hasCaption) authorLabel(null, owner)?.let(::removeInline)
                renderWithRetry(owner, null, "author-bind")
            }
            result
        }
        module.trackHook(feature, cellBind).intercept { chain ->
            val owner = chain.thisObject!!
            val ticket = issue(owner)
            val result = chain.proceed()
            val value = chain.args[0]
            val aid = if (value != null && aweme.isInstance(value)) videoId.invoke(value) as String? else null
            val seconds = if (value != null && aweme.isInstance(value)) timestamp.invoke(value) as Long else null
            val creator = if (value != null && aweme.isInstance(value)) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            post("cell-bind") {
                if (!isCurrent(owner, ticket)) return@post
                if (value == null) { clearBinding(owner); return@post }
                videoIds[owner] = aid; times[owner] = seconds; regions[owner] = creatorRegion
                captions[owner] = if (value != null) !(caption.invoke(value) as String?).isNullOrBlank() else true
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
                videoIds.remove(owner); captions.remove(owner)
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
            val aid = value?.let { videoId.invoke(it) as String? }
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
                if (value == null) { clearBinding(owner); return@post }
                videoIds[owner] = aid; times[owner] = seconds; regions[owner] = creatorRegion
                captions[owner] = if (value != null) !(caption.invoke(value) as String?).isNullOrBlank() else true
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
                releaseAuthorFallback(owner)
                releaseOwner(owner); times.remove(owner); regions.remove(owner)
                videoIds.remove(owner); captions.remove(owner)
            }
            chain.proceed()
        }
    }
}
