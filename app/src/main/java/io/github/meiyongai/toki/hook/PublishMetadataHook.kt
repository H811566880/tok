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

/** Host callbacks read models only; main-thread rendering stays in the verified local video tree. */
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

    // Kept as an entry point for callback fixtures. Caption emptiness never selects a nickname suffix.
    internal fun renderPlacement(owner: Any, caption: LinearLayout?, author: android.widget.TextView?, aid: String?, hasCaption: Boolean?, config: ConfigSnapshot?, seconds: Long?, region: String?): Boolean {
        if (aid.isNullOrBlank() || hasCaption == null) return true
        if (caption == null) return false
        ensureForOwner(owner, caption, config, seconds, region, videoAid = aid)
        return true
    }

    private class NativeEntry(val controller: java.lang.ref.WeakReference<NativeTimestampVisibility>, val aid: String)
    private val nativeTimes = WeakHashMap<android.widget.TextView, NativeEntry>()
    private val ownerNativeTimes = WeakHashMap<Any, java.lang.ref.WeakReference<android.widget.TextView>>()
    private val videoNativeTimes = mutableMapOf<String, java.lang.ref.WeakReference<android.widget.TextView>>()
    private fun removeNative(view: android.widget.TextView) {
        val entry = nativeTimes.remove(view) ?: return
        entry.controller.get()?.close()
        if (videoNativeTimes[entry.aid]?.get() === view) videoNativeTimes.remove(entry.aid)
        ownerNativeTimes.entries.removeAll { it.value.get() == null || it.value.get() === view }
    }
    internal fun hasVisibleTime(aid: String): Boolean = videoContainer(aid)?.let {
        containerRows[it]?.row?.get()?.hasVisibleTime()
    } == true
    private fun suppressNative(aid: String): Boolean {
        val native = videoNativeTimes[aid]?.get() ?: return false
        if (nativeTimes[native]?.aid != aid) return false
        val container = videoContainer(aid) ?: return false
        // Identity AND actual placement must match. Never borrow another mounted video's row.
        val placement = if (PublishMetadataRow.isAuthorFallback(container)) container.parent as? View else container
        return placement != null && PublishMetadataRow.sharesLocalTree(native, placement) && hasVisibleTime(aid)
    }
    private fun refreshNative(aid: String?) {
        if (aid != null) videoNativeTimes[aid]?.get()?.let { nativeTimes[it]?.controller?.get()?.setSuppressed(true) }
    }
    private fun bindNative(owner: Any, view: android.widget.TextView, aid: String) {
        videoNativeTimes[aid]?.get()?.takeIf { it !== view }?.let(::removeNative)
        if (nativeTimes[view]?.aid != aid) removeNative(view)
        var controller = nativeTimes[view]?.controller?.get()
        if (controller == null) {
            // Captures ONLY a stable aid, never owner/view/controller or a weak-key cycle.
            controller = NativeTimestampVisibility(view) { suppressNative(aid) }
            nativeTimes[view] = NativeEntry(java.lang.ref.WeakReference(controller), aid)
        }
        videoNativeTimes[aid] = java.lang.ref.WeakReference(view)
        ownerNativeTimes[owner] = java.lang.ref.WeakReference(view)
        controller.setSuppressed(true)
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
        val description = videoContainer(videoAid)?.takeIf { containerRows[it]?.authorFallback == false }
        if (description != null && PublishMetadataRow.canHostDescription(description)) {
            releaseAuthorFallback(owner)
            (container.parent as? android.view.ViewGroup)?.removeView(container)
            return null
        }
        description?.let(::disposeContainer)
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
                override fun onViewDetachedFromWindow(v: View) { disposeContainer(v, deferRemoval = true) }
            }
            containerRows[container] = RowEntry(java.lang.ref.WeakReference(row), detach, aid, authorFallback)
            container.addOnAttachStateChangeListener(detach)
        } else entry?.videoAid = aid
        if (aid != null) videoContainers[aid] = java.lang.ref.WeakReference(container)
        if (update) row.bind(seconds, region) else previous?.let { row.bind(it.first, it.second) }
        row.configure(config)
        refreshNative(aid)
        return row
    }
    internal fun releaseAuthorFallback(owner: Any) {
        ownerContainers[owner]?.get()?.takeIf { containerRows[it]?.authorFallback == true }?.let(::disposeContainer)
    }
    internal fun releaseOwner(owner: Any) {
        // An owner disappearing must not destroy the row shared by its partner.
        ownerContainers.remove(owner); ownerAuthors.remove(owner); ownerNativeTimes.remove(owner)
    }
    private fun disposeContainer(container: View) = disposeContainer(container, false)
    private fun disposeContainer(container: View, deferRemoval: Boolean) {
        val entry = containerRows.remove(container) ?: return
        val aid = entry.videoAid
        if (aid != null && videoContainers[aid]?.get() === container) videoContainers.remove(aid)
        container.removeOnAttachStateChangeListener(entry.detach)
        entry.row.get()?.let { if (deferRemoval) it.closeAfterDetach() else it.close() }
        refreshNative(aid)
        ownerContainers.entries.removeAll { it.value.get() == null || it.value.get() === container }
    }
    private var runtimeCleanup: (() -> Unit)? = null
    internal fun disposeRows() {
        runtimeCleanup?.invoke()
        containerRows.keys.toList().forEach(::disposeContainer)
        ownerContainers.clear(); videoContainers.clear()
        inlineAuthors.keys.toList().forEach(::removeInline); videoAuthors.clear(); ownerAuthors.clear()
        nativeTimes.keys.toList().forEach(::removeNative); videoNativeTimes.clear(); ownerNativeTimes.clear()
    }

    internal fun init(module: XposedModule, loader: ClassLoader, symbols: HostSymbols = HostSymbols) {
        val desc = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
        val videoCell = symbols.resolve(loader, HostSymbol.VIDEO_CELL)
        val authorAssem = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem")
        // LLJLL/2131400082 is the native postTimeView, not the nickname title.
        val nativeTimeField = authorAssem.getDeclaredField("LLJLL").apply {
            check(android.widget.TextView::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val nicknameField = authorAssem.getDeclaredField("LLJLILLLLZIIL").apply {
            check(android.widget.TextView::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val authorStripField = authorAssem.getDeclaredField("LLJZIJLIL").apply {
            check(View::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val authorBind = authorAssem.getDeclaredMethod("Rr", loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val authorUpdate = authorAssem.getDeclaredMethod("U1", Any::class.java)
        val authorCreate = authorAssem.getDeclaredMethod("onViewCreated", View::class.java)
        val authorRoot = authorAssem.getDeclaredMethod("bo").apply { check(View::class.java.isAssignableFrom(returnType)); isAccessible = true }
        // bo() is getContainerView(), not the slot content (48.0.2 DEX).
        val descContent = runCatching { desc.getMethod("getContentView") }.getOrNull()?.apply {
            check(View::class.java.isAssignableFrom(returnType)); isAccessible = true
        }
        val authorContent = runCatching { authorAssem.getMethod("getContentView") }.getOrNull()?.apply {
            check(View::class.java.isAssignableFrom(returnType)); isAccessible = true
        }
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
        HookRuntime.event("PublishMetadataHook", "build=metadata-row-native-v12 mainThread=true retryBoundMs=8000")
        val diagnosticSeen = WeakHashMap<Any, MutableSet<String>>()
        val videoIds = WeakHashMap<Any, String?>()
        val captions = WeakHashMap<Any, Boolean>()
        val times = WeakHashMap<Any, Long?>()
        val regions = WeakHashMap<Any, String?>()
        val profileReader = ProfilePageRegion.create(loader)
        val profileSources = WeakHashMap<Any, ProfilePageRegion.Binding>()
        fun resolvedRegion(owner: Any, root: View?): String? =
            regions[owner]?.takeIf { it.isNotBlank() } ?: profileSources[owner]?.read(root)
        val regionDiagnostics = WeakHashMap<Any, MutableMap<String, String>>()
        fun diagnoseRegion(owner: Any, source: String, aid: String?, authorPresent: Boolean, raw: String?) {
            val oldRowRegion = aid?.let(::videoContainer)?.let { containerRows[it]?.row?.get()?.snapshot()?.second }
            val state = "source=$source authorPresent=$authorPresent regionPresent=${!raw.isNullOrBlank()} " +
                "regionIso2Valid=${raw?.trim()?.matches(Regex("(?i)^[a-z]{2}$")) == true} " +
                "sameOwnerAid=${!aid.isNullOrBlank() && videoIds[owner] == aid} " +
                "previousOwnerRegionPresent=${!regions[owner].isNullOrBlank()} previousRowRegionPresent=${!oldRowRegion.isNullOrBlank()}"
            // Only state transitions, never IDs, captions, account names or country values.
            val seen = regionDiagnostics.getOrPut(owner) { mutableMapOf() }
            if (seen[source] != state) {
                seen[source] = state
                HookRuntime.event("PublishMetadataRegionDiag", "$state build=metadata-row-native-v12 sourceField=Aweme.author.region")
            }
        }
        val configVersions = AtomicLong()
        val views = WeakHashMap<Any, java.lang.ref.WeakReference<View>>()
        val retries = WeakHashMap<Any, Runnable>()
        fun cancelRetry(owner: Any) { retries.remove(owner)?.let(main::removeCallbacks) }
        val bindingGenerations = WeakHashMap<Any, Long>()
        var generation = 0L
        val issued = WeakHashMap<Any, Long>() // synchronized generation tickets, no view state
        val issueLock = Any()
        fun issue(owner: Any): Long = synchronized(issueLock) {
            val next = ++generation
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
        fun nativeTime(root: View?, owner: Any): android.widget.TextView? {
            val exact = if (authorAssem.isInstance(owner)) runCatching { nativeTimeField.get(owner) as? android.widget.TextView }.getOrNull() else null
            if (exact != null && root != null && PublishMetadataRow.sharesLocalTree(exact, root)) return exact
            return PublishMetadataRow.resolveNativeTime(root)
        }
        val mountStates = WeakHashMap<Any, String>()
        val mountDiagnostics = WeakHashMap<Any, MutableSet<String>>()
        fun viewShape(view: View?): String {
            if (view == null) return "none"
            val lp = view.layoutParams
            val orientation = (view as? LinearLayout)?.orientation ?: -1
            return "${view.javaClass.simpleName}#${view.id}:v${view.visibility}:${view.width}x${view.height}:lp${lp?.width}x${lp?.height}:o$orientation"
        }
        var lastMountDiagnostic = -1000L
        fun diagnoseMount(owner: Any, root: View?, source: String, placement: String) {
            // Bounded structural state only: no IDs of videos/accounts, text, or region values.
            val chain = generateSequence(root) { it.parent as? View }.take(5).joinToString(">", transform = ::viewShape)
            val state = "${mountStates[owner]} placement=$placement chain=$chain scan=${PublishMetadataRow.rejectionSummary(root)}"
            val seen = mountDiagnostics.getOrPut(owner) { mutableSetOf() }
            val now = android.os.SystemClock.uptimeMillis()
            if (state in seen || seen.size >= 8 || now - lastMountDiagnostic < 1000L) return
            seen += state; lastMountDiagnostic = now
            HookRuntime.event("PublishMetadataMountDiag", "source=$source $state build=metadata-row-native-v12 nativePreservedUntilVisible=true")
        }
        fun contentGetter(owner: Any): java.lang.reflect.Method? = when {
            authorAssem.isInstance(owner) -> authorContent
            desc.isInstance(owner) -> descContent
            else -> null
        }
        fun exactContent(owner: Any, view: View?): Boolean = when {
            authorAssem.isInstance(owner) -> view is android.view.ViewGroup && view.id == 0x7f0a2d20
            desc.isInstance(owner) -> view is LinearLayout && view.id == 2131368691 && view.orientation == LinearLayout.VERTICAL
            else -> false
        }
        fun insideOwner(content: View, anchor: View?): Boolean {
            if (anchor == null) return false
            for (candidate in generateSequence(content) { it.parent as? View }.take(5)) {
                val name = candidate.javaClass.name
                if (candidate.id == android.R.id.content || name.contains("RecyclerView") || name.contains("ViewPager") || name.contains("DecorView")) return false
                if (candidate === anchor) return true
            }
            return false
        }
        fun ownerView(owner: Any, view: View?): View? {
            val container = runCatching {
                (if (authorAssem.isInstance(owner)) authorRoot else ownerRoot)?.invoke(owner) as? View
            }.getOrNull()
            val cached = views[owner]?.get()
            val anchor = view ?: container ?: cached
            val getter = contentGetter(owner)
            if (getter != null) {
                val resolved = runCatching { getter.invoke(owner) as? View }
                val content = resolved.getOrNull()
                val native = if (authorAssem.isInstance(owner)) runCatching { nativeTimeField.get(owner) as? View }.getOrNull() else null
                // 48.0.2 posts 0EDq to move this exact owner's native time from
                // LLJZIJLIL into bo().parent=f4o. Do not relax foreign-field checks.
                val migrated = if (authorAssem.isInstance(owner) && content != null)
                    PublishMetadataRow.reparentedAuthorSlot(content, container,
                        runCatching { nicknameField.get(owner) as? android.widget.TextView }.getOrNull(),
                        native as? android.widget.TextView,
                        runCatching { authorStripField.get(owner) as? View }.getOrNull()) != null else false
                val fieldMatches = content != null && (native == null || insideOwner(native, content) || migrated)
                val ownerMatches = content != null && (if (anchor != null) insideOwner(content, anchor) else native != null && (insideOwner(native, content) || migrated))
                val exact = exactContent(owner, content) && ownerMatches && fieldMatches
                val safeRoot = if (content == null && resolved.isSuccess)
                    listOfNotNull(view, container, cached).firstOrNull { candidate ->
                        exactContent(owner, candidate) && (anchor == null || insideOwner(candidate, anchor)) &&
                            (native == null || insideOwner(native, candidate))
                    } else null
                mountStates[owner] = "getter=present invoke=${if (resolved.isFailure) "failed" else if (content == null) "null" else "view"} selected=${if (exact) "content" else if (safeRoot != null) "safe-root" else "rejected"} ownerMatch=$ownerMatches fieldMatch=$fieldMatches content=${viewShape(content)} anchor=${viewShape(anchor)}"
                if (content != null) return content.takeIf { exact }
                // An empty getter may precede slot publication; only exact owner roots
                // can bridge it, never a shared ancestor or a stale foreign cache.
                return safeRoot
            }
            // Compatibility for hosts without the inherited getter. Existing row resolvers
            // still reject ambiguous/list/window trees and unknown author parents.
            mountStates[owner] = "getter=absent selected=${if (view != null) "callback" else if (container != null) "container" else "cache"} container=${viewShape(container)}"
            return anchor
        }
        fun ensureAuthorRow(owner: Any, view: View?, source: String): Boolean {
            val aid = videoIds[owner]?.takeIf { it.isNotBlank() } ?: return true
            if (captions[owner] != false) return true
            val root = ownerView(owner, view)
            // Prefer the measured runtime slot; keep the verified direct-parent compatibility path.
            val host = PublishMetadataRow.resolveAuthorHost(root)
            if (host == null) {
                val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
                if (seen.add("author-host:$source")) HookRuntime.event(feature, "author metadata pending: no safe exact-root/runtime-slot-or-direct-parent source=$source rootPresent=${root != null} build=metadata-row-native-v12 nativePreserved=true")
                diagnoseMount(owner, root, source, "no-safe-author-host")
                return false
            }
            diagnoseMount(owner, root, source, "author-verified-host")
            releaseInline(aid)
            ensureAuthorForOwner(owner, host, config, times[owner], resolvedRegion(owner, root), aid)
            return true
        }
        class SlotBinding(val aid: String, val generation: Long, val seconds: Long?, val region: String?, val caption: Boolean,
                          root: View?, val profile: ProfilePageRegion.Binding?) {
            val root = java.lang.ref.WeakReference(root)
        }
        class SlotState(slot: LinearLayout) {
            val view = java.lang.ref.WeakReference(slot)
            val owners = WeakHashMap<Any, SlotBinding>()
            var closed = false
            var busy = false
            var rendered = -1L
            var renderedRegion: String? = null
            var placement = java.lang.ref.WeakReference<LinearLayout>(null)
            var observer = java.lang.ref.WeakReference<android.view.ViewTreeObserver>(null)
            lateinit var draw: android.view.ViewTreeObserver.OnPreDrawListener
            lateinit var layout: View.OnLayoutChangeListener
            lateinit var attach: View.OnAttachStateChangeListener
        }
        val slots = WeakHashMap<LinearLayout, SlotState>()
        val ownerSlots = WeakHashMap<Any, java.lang.ref.WeakReference<SlotState>>()
        fun renderSlot(state: SlotState) {
            if (state.closed || state.busy || !scope.active) return
            val slot = state.view.get() ?: return
            state.busy = true
            try {
                val winner = state.owners.entries.maxByOrNull { it.value.generation }
                if (winner == null || PublishMetadataRow.runtimeSlot(slot) !== slot) {
                    state.placement.get()?.let(::disposeContainer); state.placement.clear(); state.rendered = -1L
                    return
                }
                val data = winner.value
                val currentRegion = data.region?.takeIf { it.isNotBlank() } ?: data.profile?.read(data.root.get())
                // One placement per aid across all live runtime slots. Layout/draw never
                // issues a binding generation, so an older slot cannot reclaim the row.
                val elected = slots.values.asSequence().filter { candidate ->
                    !candidate.closed && candidate.view.get()?.let {
                        it.isAttachedToWindow && PublishMetadataRow.runtimeSlot(it) === it
                    } == true
                }.mapNotNull { candidate ->
                    candidate.owners.values.maxByOrNull { it.generation }?.let { candidate to it }
                }.filter { it.second.aid == data.aid }.maxByOrNull { it.second.generation }?.first
                if (elected !== state) {
                    state.placement.get()?.let(::disposeContainer)
                    state.placement.clear(); state.rendered = -1L
                    return
                }
                val caption = PublishMetadataRow.resolveContainer(slot)?.takeIf(PublishMetadataRow::canHostDescription)
                val target = caption ?: if (!data.caption) PublishMetadataRow.resolveAuthorHost(slot) else null
                if (target == null) {
                    state.placement.get()?.let(::disposeContainer); state.placement.clear(); state.rendered = -1L
                    refreshNative(data.aid); return
                }
                if (state.placement.get() !== target || state.rendered != data.generation || state.renderedRegion != currentRegion || videoContainer(data.aid) !== target) {
                    state.placement.get()?.takeIf { it !== target }?.let(::disposeContainer)
                    if (PublishMetadataRow.isAuthorFallback(target))
                        ensureAuthorForOwner(winner.key, target, config, data.seconds, currentRegion, data.aid)
                    else ensureForOwner(winner.key, target, config, data.seconds, currentRegion, videoAid = data.aid)
                    state.placement = java.lang.ref.WeakReference(target); state.rendered = data.generation; state.renderedRegion = currentRegion
                }
                PublishMetadataRow.resolveNativeTime(slot)?.let {
                    if (videoNativeTimes[data.aid]?.get() !== it || nativeTimes[it]?.controller?.get() == null)
                        bindNative(winner.key, it, data.aid)
                    else ownerNativeTimes[winner.key] = java.lang.ref.WeakReference(it)
                }
                refreshNative(data.aid)
            } finally { state.busy = false }
        }
        fun closeSlot(state: SlotState) {
            if (state.closed) return
            state.closed = true
            state.observer.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(state.draw)
            state.observer.clear()
            state.view.get()?.let { it.removeOnLayoutChangeListener(state.layout); it.removeOnAttachStateChangeListener(state.attach) }
            state.placement.get()?.let(::disposeContainer); state.placement.clear(); state.owners.clear()
        }
        fun forgetSlotOwner(owner: Any) {
            val state = ownerSlots.remove(owner)?.get() ?: return
            state.owners.remove(owner)
            if (state.owners.isEmpty()) { closeSlot(state); state.view.get()?.let { slots.remove(it) } }
            // Re-elect from surviving weak bindings immediately, including another slot.
            slots.values.toList().forEach(::renderSlot)
        }
        runtimeCleanup = {
            slots.values.toList().forEach(::closeSlot); slots.clear(); ownerSlots.clear()
            bindingGenerations.clear(); profileSources.clear()
            retries.values.toList().forEach(main::removeCallbacks); retries.clear()
            synchronized(issueLock) { issued.clear() }
        }
        fun observeSlot(owner: Any, root: View?): Boolean {
            val ticket = bindingGenerations[owner] ?: return true
            val aid = videoIds[owner] ?: return true
            val previous = ownerSlots[owner]?.get()
            val binding = previous?.owners?.get(owner)
            val slot = PublishMetadataRow.runtimeSlot(root) ?: previous?.takeIf {
                !it.closed && binding != null && binding.aid == aid && root != null && binding.root.get() === root
            }?.view?.get()
            if (slot == null) {
                // A pending/rejected new video root must leave partners on the old aid
                // intact, but this owner's stale binding must no longer compete for it.
                if (binding != null && binding.aid != aid) {
                    forgetSlotOwner(owner)
                    releaseOwner(owner)
                }
                return false
            }
            var state = slots[slot]
            if (state == null || state.closed) {
                state = SlotState(slot)
                val owned = state
                owned.draw = android.view.ViewTreeObserver.OnPreDrawListener { renderSlot(owned); true }
                // View.layout clears its layout-request flag after these callbacks.
                // Mutating children here can strand a new host at 0x0. Let preDraw
                // migrate after layout, so its requestLayout survives to the next pass.
                owned.layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    owned.view.get()?.invalidate()
                }
                fun attachObserver() {
                    owned.observer.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(owned.draw)
                    owned.observer = java.lang.ref.WeakReference(owned.view.get()?.viewTreeObserver)
                    owned.observer.get()?.addOnPreDrawListener(owned.draw)
                }
                owned.attach = object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) { attachObserver(); renderSlot(owned) }
                    override fun onViewDetachedFromWindow(v: View) {
                        owned.observer.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(owned.draw); owned.observer.clear()
                    }
                }
                slots[slot] = owned
                slot.addOnLayoutChangeListener(owned.layout); slot.addOnAttachStateChangeListener(owned.attach)
                if (slot.isAttachedToWindow) attachObserver()
            }
            val latest = state.owners.values.maxByOrNull { it.generation }
            if (latest != null && latest.aid != aid && latest.generation > ticket) return true
            if (latest != null && latest.aid != aid) {
                state.owners.keys.toList().filter { it !== owner }.forEach { bindingGenerations.remove(it); ownerSlots.remove(it) }
                state.owners.clear()
            }
            ownerSlots[owner]?.get()?.takeIf { it !== state }?.let { forgetSlotOwner(owner) }
            ownerSlots[owner] = java.lang.ref.WeakReference(state)
            state.owners[owner] = SlotBinding(aid, ticket, times[owner], regions[owner], captions[owner] == true, root, profileSources[owner])
            renderSlot(state)
            return true
        }
        fun ensureRow(owner: Any, view: View?, source: String): Boolean {
            if (view != null) views[owner] = java.lang.ref.WeakReference(view)
            if (bindingGenerations[owner] == null) return true
            // Explicit null binding and unbound onViewCreated must not repopulate a row.
            val aid = videoIds[owner]?.takeIf { it.isNotBlank() } ?: return true
            val root = ownerView(owner, view)
            if (observeSlot(owner, root)) return true
            nativeTime(root, owner)?.let { bindNative(owner, it, aid) }
            val valid = PublishMetadataRow.resolveContainer(root)
            if (valid != null && (captions[owner] != false || PublishMetadataRow.canHostDescription(valid))) {
                diagnoseMount(owner, root, source, "description-exact")
                return renderPlacement(owner, valid, null, aid, captions[owner], config, times[owner], resolvedRegion(owner, root))
            }
            if (captions[owner] == false) return ensureAuthorRow(owner, root, source)
            diagnoseMount(owner, root, source, "no-safe-description")
            val seen = diagnosticSeen.getOrPut(owner) { mutableSetOf() }
            if (seen.add(source)) HookRuntime.event(feature, "row root pending source=$source build=metadata-row-native-v12 retryBoundMs=8000 nativePreserved=true")
            return false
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
                        else { retries.remove(target); HookRuntime.event(feature, "row root unavailable after bounded retry build=metadata-row-native-v12") }
                    } catch (error: Throwable) { retries.remove(target); report("retry", error) }
                }
            }
            retries[owner] = task
            main.postDelayed(task, 200L)
        }
        fun clearBinding(owner: Any) {
            cancelRetry(owner)
            bindingGenerations.remove(owner)
            forgetSlotOwner(owner)
            val aid = videoIds.remove(owner)
            val container = ownerContainers.remove(owner)?.get()
            val label = ownerAuthors.remove(owner)?.get()
            val native = ownerNativeTimes.remove(owner)?.get()
            times.remove(owner); regions.remove(owner); profileSources.remove(owner); regionDiagnostics.remove(owner); captions.remove(owner)
            mountStates.remove(owner); mountDiagnostics.remove(owner)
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
                if (native != null && nativeTimes[native]?.aid == aid &&
                    ownerNativeTimes.none { (other, ref) -> ref.get() === native && videoIds[other] == aid })
                    removeNative(native)
            }
            // Keep the cached view for reuse and the generation ticket to reject stale posts.
        }
        HookRuntime.onDispose(feature) {
            post("dispose") {
                disposeRows()
                retries.values.toList().forEach(main::removeCallbacks); retries.clear()
                diagnosticSeen.clear(); times.clear(); regions.clear(); regionDiagnostics.clear(); views.clear(); videoIds.clear(); captions.clear()
                mountStates.clear(); mountDiagnostics.clear()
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
                slots.values.toList().forEach(::renderSlot)
                nativeTimes.values.toList().forEach { it.controller.get()?.setSuppressed(true) }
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
            val profileSource = profileReader?.capture(item, value, creator)
            post("author-bind") {
                if (!isCurrent(owner, ticket)) return@post
                if (value == null || aid.isNullOrBlank()) { clearBinding(owner); return@post }
                bindingGenerations[owner] = ticket
                profileSources.remove(owner); profileSource?.let { profileSources[owner] = it }
                diagnoseRegion(owner, "author-${method.name}", aid, creator != null, creatorRegion)
                videoIds[owner]=aid; captions[owner]=hasCaption; times[owner]=seconds; regions[owner]=creatorRegion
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
                if (value == null || aid.isNullOrBlank()) { clearBinding(owner); return@post }
                bindingGenerations[owner] = ticket
                profileSources.remove(owner)
                diagnoseRegion(owner, "cell-bind", aid, creator != null, creatorRegion)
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
                clearBinding(owner); releaseOwner(owner)
                views.remove(owner); times.remove(owner); regions.remove(owner); regionDiagnostics.remove(owner); diagnosticSeen.remove(owner)
                mountStates.remove(owner); mountDiagnostics.remove(owner)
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
            val profileSource = profileReader?.capture(item, value, creator)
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
                if (value == null || aid.isNullOrBlank()) { clearBinding(owner); return@post }
                bindingGenerations[owner] = ticket
                profileSources.remove(owner); profileSource?.let { profileSources[owner] = it }
                diagnoseRegion(owner, "desc-${method.name}", aid, creator != null, creatorRegion)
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
                clearBinding(owner); views.remove(owner); diagnosticSeen.remove(owner)
                mountStates.remove(owner); mountDiagnostics.remove(owner)
                releaseOwner(owner); times.remove(owner); regions.remove(owner); regionDiagnostics.remove(owner)
                videoIds.remove(owner); captions.remove(owner)
            }
            chain.proceed()
        }
    }
}
