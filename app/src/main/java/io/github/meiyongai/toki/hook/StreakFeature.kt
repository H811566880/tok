package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.graphics.Rect
import android.text.TextUtils
import io.github.meiyongai.toki.hook.streak.StreakFloatingButton
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.hook.streak.StreakRuntime
import io.github.meiyongai.toki.hook.streak.StreakDiagnostics
import io.github.meiyongai.toki.provider.StreakSettingsBridge
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** Final wiring; no host chat VM or alternate send route. */
object StreakFeature {
    @JvmStatic fun init(module: XposedModule, loader: ClassLoader) = init(module, loader, null)
    @JvmStatic fun init(module: XposedModule, loader: ClassLoader, host: Context?) {
        val gate = ConfigurationGate(false)
        install(module, loader, { app ->
            StreakHostBinding.open(app, loader)
        }, { app, ports -> Engine(StreakRuntime.create(app, ports)) }, configuration = gate)
        HookRuntime.own(StreakInboxHook.FEATURE, gate)
        HookRuntime.subscribe(StreakInboxHook.FEATURE) { snapshot ->
            gate.set(snapshot?.boolean("streak_enabled") == true)
            gate.setButtonVisible(snapshot?.boolean("streak_button_enabled") ?: true)
        }
        if (host != null && HookRuntime.scope(StreakInboxHook.FEATURE).active) {
            val main = Handler(Looper.getMainLooper())
            HookRuntime.configure(StreakInboxHook.FEATURE) {
                HookRuntime.own(StreakInboxHook.FEATURE, StreakSettingsBridge.registerHost(host, loader) {
                    main.post { if (gate.enabled && HookRuntime.scope(StreakInboxHook.FEATURE).active) gate.selectionChanged() }
                })
            }
        }
    }

    internal interface Binding : AutoCloseable {
        val session: StreakRuntime.Session
        val ports: StreakRuntime.HostPorts
        fun favorites(): List<StreakSelectionDialog.Item>
        fun onInvalidated(listener: () -> Unit): AutoCloseable
    }
    internal interface Delegate : StreakInboxHook.Runtime {
        fun changeAccount(session: StreakRuntime.Session?)
        fun presetSelection(id: String, payload: String)
        fun clearSelection()
        fun refresh() { }
        fun setButtonVisible(visible: Boolean) { }
        fun setStateListener(listener: ((StreakRuntime.Readiness) -> Unit)?) { }
    }
    internal fun install(module: XposedModule, loader: ClassLoader,
        open: (Context) -> Binding?, create: (Context, StreakRuntime.HostPorts) -> Delegate,
        fixture: Class<*>? = null, configuration: ConfigurationGate = ConfigurationGate(true)) {
        val factory: (Context) -> StreakInboxHook.Runtime = { app -> Adapter(app, open, create, configuration) }
        if (fixture == null) StreakInboxHook.init(module, loader, factory)
        else StreakInboxHook.init(module, loader, factory, fixture)
    }
    private class Engine(private val runtime: StreakRuntime) : Delegate {
        override fun changeAccount(session: StreakRuntime.Session?) = runtime.changeAccount(session)
        override fun attach(root: FrameLayout) = runtime.attach(root)
        override fun activate() = runtime.activate()
        override fun deactivate() = runtime.deactivate()
        override fun beforeRootDispatch(root: FrameLayout, event: MotionEvent) = runtime.beforeRootDispatch(root, event)
        override fun presetSelection(id: String, payload: String) = runtime.presetSelection(id, payload)
        override fun clearSelection() = runtime.clearSelection()
        override fun refresh() = runtime.refresh()
        override fun setButtonVisible(visible: Boolean) = runtime.setButtonVisible(visible)
        override fun setStateListener(listener: ((StreakRuntime.Readiness) -> Unit)?) {
            if (listener == null) runtime.setStateListener(null)
            else runtime.setStateListener { _, reason -> listener(reason) }
        }
        override fun close() = runtime.close()
    }
    private class StreakHostBinding(private val host: io.github.meiyongai.toki.hook.streak.StreakHostPorts.Binding) : Binding {
        override val session get() = host.session
        override val ports get() = host.ports
        override fun favorites() = host.favorites().map { StreakSelectionDialog.Item(it.id, it.payload, it.label) }
        override fun onInvalidated(listener: () -> Unit) = host.onInvalidated(listener)
        override fun close() = host.close()
        companion object {
            fun open(app: Context, loader: ClassLoader): Binding? =
                io.github.meiyongai.toki.hook.streak.StreakHostPorts.open(app, loader)?.let { StreakHostBinding(it) }
        }
    }
    internal class ConfigurationGate(initial: Boolean) : AutoCloseable {
        @Volatile var enabled = initial
            private set
        private val listeners = java.util.concurrent.CopyOnWriteArrayList<(Boolean) -> Unit>()
        private val selections = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
        private var showButton = true
        val buttonVisible get() = showButton
        private val buttons = java.util.concurrent.CopyOnWriteArrayList<(Boolean) -> Unit>()
        fun setButtonVisible(value: Boolean) {
            check(Looper.myLooper() == Looper.getMainLooper())
            if (showButton == value) return
            showButton = value
            buttons.toList().forEach { it(value) }
        }
        fun onButtonVisibility(listener: (Boolean) -> Unit): AutoCloseable {
            buttons.add(listener)
            return AutoCloseable { buttons.remove(listener) }
        }
        fun selectionChanged() {
            check(Looper.myLooper() == Looper.getMainLooper())
            if (enabled) selections.toList().forEach { it() }
        }
        fun onSelectionChanged(listener: () -> Unit): AutoCloseable {
            selections.add(listener)
            return AutoCloseable { selections.remove(listener) }
        }
        fun set(value: Boolean) {
            check(Looper.myLooper() == Looper.getMainLooper())
            if (enabled == value) return
            enabled = value
            listeners.toList().forEach { it(value) }
        }
        fun subscribe(listener: (Boolean) -> Unit): AutoCloseable {
            listeners.add(listener)
            return AutoCloseable { listeners.remove(listener) }
        }
        override fun close() {
            if (Looper.myLooper() == Looper.getMainLooper()) { set(false); listeners.clear(); selections.clear(); buttons.clear() }
            else {
                enabled = false
                Handler(Looper.getMainLooper()).post { listeners.toList().forEach { it(false) }; listeners.clear(); selections.clear(); buttons.clear() }
            }
        }
    }
    internal class Adapter(context: Context, private val open: (Context) -> Binding?,
        private val create: (Context, StreakRuntime.HostPorts) -> Delegate,
        private val configuration: ConfigurationGate = ConfigurationGate(true)) : StreakInboxHook.Runtime {
        private val app = requireNotNull(context.applicationContext)
        private val main = Handler(Looper.getMainLooper())
        private val worker = Executors.newSingleThreadExecutor { task ->
            Thread(task, "toki-streak-assembly").apply { isDaemon = true }
        }
        private val generation = AtomicLong()
        private var root = WeakReference<FrameLayout>(null)
        private var entry = WeakReference<Button>(null)
        private var waitingHand: StreakFloatingButton? = null
        private var entryObserver = WeakReference<ViewTreeObserver>(null)
        private val entryLayout = ViewTreeObserver.OnPreDrawListener { positionEntry(); true }
        private var dialog = WeakReference<AlertDialog>(null)
        private var binding: Binding? = null
        private var subscription: AutoCloseable? = null
        private var delegate: Delegate? = null
        private var active = false
        private var closed = false
        private var loading = false
        private val selectionWatch = configuration.onSelectionChanged {
            ui()
            if (configuration.enabled && active && !closed) delegate?.refresh() ?: load()
        }
        private val buttonWatch = configuration.onButtonVisibility { visible ->
            ui()
            if (!closed) {
                delegate?.setButtonVisible(visible)
                syncWaitingHand()
            }
        }
        private val configurationWatch = configuration.subscribe { enabled ->
            ui()
            if (!closed) {
                if (!enabled) { retire(); removeEntry(); StreakDiagnostics.set(StreakDiagnostics.Phase.PAUSED) }
                else if (active) { root.get()?.let(::addEntry); load() }
            }
        }
        private fun ui() = check(Looper.myLooper() == Looper.getMainLooper())
        override fun attach(root: FrameLayout) {
            ui(); if (closed) return
            if (this.root.get() !== root) { retire(); removeEntry(); this.root = WeakReference(root) }
            addEntry(root)
            if (active) load()
        }
        override fun activate() { ui(); if (!closed) { active = true; root.get()?.let(::addEntry); syncWaitingHand(); load() } }
        override fun deactivate() { ui(); active = false; retire(); removeEntry(); StreakDiagnostics.set(StreakDiagnostics.Phase.PAUSED) }
        override fun beforeRootDispatch(root: FrameLayout, event: MotionEvent) {
            ui(); if (configuration.enabled && configuration.buttonVisible && active && !closed && root === this.root.get() && adopted == generation.get())
                delegate?.beforeRootDispatch(root, event)
        }
        override fun close() {
            ui(); if (closed) return
            closed = true; active = false
            configurationWatch.close(); selectionWatch.close(); buttonWatch.close(); retire(); removeEntry(); root.clear(); worker.shutdown()
            StreakDiagnostics.set(StreakDiagnostics.Phase.CLOSED)
        }
        private var adopted = -1L
        private fun retire() {
            removeWaitingHand()
            generation.incrementAndGet(); loading = false; adopted = -1
            dialog.get()?.dismiss(); dialog.clear()
            val watch = subscription; subscription = null
            val owner = binding; binding = null
            val old = delegate; delegate = null
            try { watch?.close() } finally {
                try { owner?.close() } finally {
                    // Page/graph retirement is not logout: both calls fence/cancel sending.
                    // Do not rotate the shared account journal and erase its preset.
                    if (old != null) try { old.deactivate() } finally { old.close() }
                }
            }
        }
        private fun load() {
            ui(); syncWaitingHand(); if (!configuration.enabled || closed || !active || root.get() == null || loading || binding != null) return
            loading = true
            StreakDiagnostics.set(StreakDiagnostics.Phase.PAGE_MOUNTED_READING_FAVORITES)
            val ticket = generation.get()
            worker.execute {
                var candidate: Binding? = null
                var listener: AutoCloseable? = null
                try {
                    candidate = open(app)
                    val found = candidate
                    if (found != null) listener = found.onInvalidated {
                        // Fence synchronously on the host callback thread, before posting UI.
                        if (generation.compareAndSet(ticket, ticket + 1)) main.post {
                            if (!closed) {
                                val wasAdopted = binding === found
                                retire(); if (active && wasAdopted) load()
                            }
                        }
                    }
                    if (found != null && !found.ports.isCurrent(found.session)) {
                        listener?.close(); found.close(); candidate = null; listener = null
                    }
                } catch (_: Exception) { listener?.close(); candidate?.close(); candidate = null; listener = null }
                val found = candidate
                val watch = listener
                main.post {
                    if (!configuration.enabled || closed || !active || generation.get() != ticket || root.get() == null) {
                        watch?.close(); found?.close()
                    } else {
                        loading = false
                        if (found != null) adopt(found, watch, ticket)
                        else StreakDiagnostics.set(StreakDiagnostics.Phase.HOST_UNAVAILABLE)
                    }
                }
            }
        }
        private fun adopt(found: Binding, watch: AutoCloseable?, ticket: Long) {
            ui(); removeWaitingHand(); binding = found; subscription = watch; adopted = ticket
            try {
                val guarded = object : StreakRuntime.HostPorts {
                    override fun isCurrent(expected: StreakRuntime.Session) =
                        configuration.enabled && found.ports.isCurrent(expected)
                    override fun eligibleRecipients(expected: StreakRuntime.Session) =
                        if (configuration.enabled) found.ports.eligibleRecipients(expected) else emptyList()
                    override fun verifiedSticker(expected: StreakRuntime.Session, id: String, payload: String) =
                        configuration.enabled && found.ports.verifiedSticker(expected, id, payload)
                    override fun sender(expected: StreakRuntime.Session) =
                        if (configuration.enabled) found.ports.sender(expected) else null
                    override fun continueRemainingRecipients() = found.ports.continueRemainingRecipients()
                }
                val next = create(app, guarded)
                delegate = next
                next.setStateListener { reason ->
                    if (usable(found, ticket) && delegate === next) StreakDiagnostics.set(when (reason) {
                        StreakRuntime.Readiness.HOST_UNAVAILABLE -> StreakDiagnostics.Phase.HOST_UNAVAILABLE
                        StreakRuntime.Readiness.LOADING -> StreakDiagnostics.Phase.PAGE_MOUNTED_READING_FAVORITES
                        StreakRuntime.Readiness.NO_SELECTION -> StreakDiagnostics.Phase.NO_SELECTION
                        StreakRuntime.Readiness.STICKER_UNAVAILABLE -> StreakDiagnostics.Phase.FAVORITES_NOT_READY
                        StreakRuntime.Readiness.NO_RECIPIENTS -> StreakDiagnostics.Phase.NO_RECIPIENTS
                        StreakRuntime.Readiness.CLOCK_UNAVAILABLE -> StreakDiagnostics.Phase.CLOCK_UNAVAILABLE
                        StreakRuntime.Readiness.STORAGE_UNAVAILABLE -> StreakDiagnostics.Phase.STORAGE_UNAVAILABLE
                        StreakRuntime.Readiness.READY -> StreakDiagnostics.Phase.READY
                        StreakRuntime.Readiness.USED -> StreakDiagnostics.Phase.USED
                        StreakRuntime.Readiness.INACTIVE -> StreakDiagnostics.Phase.PAUSED
                        StreakRuntime.Readiness.CLOSED -> StreakDiagnostics.Phase.CLOSED
                    })
                }
                next.setButtonVisible(configuration.buttonVisible)
                next.changeAccount(found.session)
                val actual = root.get() ?: return retire()
                next.attach(actual)
                if (generation.get() == ticket && active) next.activate() else retire()
            } catch (_: Exception) {
                retire(); syncWaitingHand(); StreakDiagnostics.set(StreakDiagnostics.Phase.HOST_UNAVAILABLE)
            }
        }
        private fun addEntry(root: FrameLayout) {
            if (!configuration.enabled || entry.get() != null) return
            val button = Button(root.context).apply {
                text = "贴纸"
                contentDescription = "选择火花收藏，仅保存预设，不发送"
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setOnClickListener { showSelection() }
            }
            root.addView(button, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
            entry = WeakReference(button)
            root.viewTreeObserver.let { entryObserver = WeakReference(it); it.addOnPreDrawListener(entryLayout) }
            syncWaitingHand()
        }
        // Own child only: stay in the live window and above the inbox bottom toolbar.
        // A bottom corner avoids both the status bar and the host search/overflow title row.
        private fun positionEntry() {
            val parent = root.get() ?: return
            val button = entry.get() ?: return
            if (button.parent !== parent || parent.width <= 0 || parent.height <= 0) return
            val density = parent.resources.displayMetrics.density
            val margin = (8 * density).toInt()
            val toolbar = (64 * density).toInt()
            val xy = IntArray(2); parent.getLocationOnScreen(xy)
            val frame = Rect(); parent.getWindowVisibleDisplayFrame(frame)
            val valid = frame.width() > 0 && frame.height() > 0
            val left = maxOf(parent.paddingLeft, if (valid) frame.left - xy[0] else 0)
            val top = maxOf(parent.paddingTop, if (valid) frame.top - xy[1] else 0)
            val right = minOf(parent.width - parent.paddingRight, if (valid) frame.right - xy[0] else parent.width)
            val bottom = minOf(parent.height - parent.paddingBottom, if (valid) frame.bottom - xy[1] else parent.height)
            val width = (right - left - 2 * margin).coerceAtLeast(1)
            val cap = minOf((120 * density).toInt(), width)
            if (button.maxWidth != cap) button.maxWidth = cap
            button.translationX = (right - margin - button.width).coerceAtLeast(left + margin).toFloat() - button.left
            button.translationY = (bottom - toolbar - margin - button.height).coerceAtLeast(top + margin).toFloat() - button.top
        }
        private fun syncWaitingHand() {
            val parent = root.get()
            if (!configuration.enabled || !configuration.buttonVisible || !active || closed || delegate != null || parent == null) {
                removeWaitingHand(); return
            }
            if (waitingHand == null) waitingHand = StreakFloatingButton.attach(parent, null, null).also {
                // Presentation only. No verified session, store, sender or claim is fabricated.
                it.setContext(0, 0, false)
                it.contentDescription = "火花未就绪，请选择贴纸"
            }
        }
        private fun removeWaitingHand() { waitingHand?.detach(); waitingHand = null }
        private fun removeEntry() {
            removeWaitingHand()
            entryObserver.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(entryLayout)
            entryObserver.clear()
            entry.get()?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            entry.clear()
        }
        private var selectionRequest = 0L
        private fun showSelection() {
            ui(); if (!configuration.enabled || !active || closed) return
            val owner = binding
            if (owner == null) { entry.get()?.text = "重试"; load(); return }
            val ticket = generation.get()
            if (adopted != ticket) return
            val request = ++selectionRequest
            worker.execute {
                val items = try {
                    if (owner.ports.isCurrent(owner.session)) owner.favorites().toList() else emptyList()
                } catch (_: Exception) { emptyList() }
                main.post {
                    if (!usable(owner, ticket) || request != selectionRequest) return@post
                    val activity = activity(root.get()?.context) ?: return@post
                    dialog.get()?.dismiss()
                    dialog = WeakReference(StreakSelectionDialog.show(activity, items, { item ->
                        if (usable(owner, ticket)) delegate?.presetSelection(item.stickerId, item.payload)
                    }, { if (usable(owner, ticket)) delegate?.clearSelection() }))
                }
            }
        }
        private fun usable(owner: Binding, ticket: Long) =
            configuration.enabled && !closed && active && binding === owner && adopted == ticket && generation.get() == ticket
        private fun activity(context: Context?): Activity? {
            var current = context
            val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Context, Boolean>())
            while (current != null && seen.add(current)) {
                if (current is Activity) return current
                current = (current as? ContextWrapper)?.baseContext
            }
            return null
        }
    }
}
