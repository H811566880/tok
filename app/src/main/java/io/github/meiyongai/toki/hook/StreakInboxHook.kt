package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.hook.streak.StreakDiagnostics
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Global 48.0.2 exact Inbox owner. No HostSymbols.prepare dependency or sender. */
object StreakInboxHook {
    const val FEATURE = "StreakInboxHook"
    private const val EXACT = "com.ss.android.ugc.aweme.inbox.v2.InboxFragmentV2"

    /** Parent adapter delegates to frozen StreakRuntime; verified sessions stay outside.
     * Factory receives applicationContext, returns a NEW runtime per visible activation.
     * Hidden/pause/detach closes it; never return a previously closed singleton.
     * Factory/adapter must not capture Fragment/Activity/root or invent an account session.
     * All six callbacks and factory execution are main-thread only.
     */
    interface Runtime : AutoCloseable {
        fun attach(root: FrameLayout)
        fun activate()
        fun deactivate()
        fun beforeRootDispatch(root: FrameLayout, event: MotionEvent)
        override fun close()
    }

    @JvmStatic fun init(module: XposedModule, loader: ClassLoader,
        runtimeFactory: (Context) -> Runtime?) = install(module, runtimeFactory, { notify ->
            ConfigClient.addStateListener { notify(it?.boolean("streak_enabled") == true) }
        }) {
        loader.loadClass(EXACT).also { require(it.name == EXACT) }
    }

    /** Reflection fixture only; production never scans or accepts another target. */
    internal fun init(module: XposedModule, loader: ClassLoader,
        runtimeFactory: (Context) -> Runtime?, exactClass: Class<*>,
        configuration: (((Boolean) -> Unit) -> AutoCloseable)? = null) =
        install(module, runtimeFactory, configuration) { exactClass.also { require(it.classLoader != null) } }

    private fun install(module: XposedModule, factory: (Context) -> Runtime?,
        configuration: (((Boolean) -> Unit) -> AutoCloseable)?, target: () -> Class<*>) {
        HookRuntime.install(FEATURE) {
            val type = target()
            fun exact(name: String, vararg args: Class<*>) = type.getDeclaredMethod(name, *args).also {
                require(it.returnType == Void.TYPE)
            }
            val create = exact("onViewCreated", View::class.java, Bundle::class.java)
            val resume = exact("onResume")
            val pause = exact("onPause")
            val hidden = exact("onHiddenChanged", Boolean::class.javaPrimitiveType!!)
            val destroy = exact("onDestroyView")
            val controller = Controller(module, type, factory, configuration == null)
            HookRuntime.own(FEATURE, controller)
            StreakDiagnostics.set(StreakDiagnostics.Phase.WAITING_INBOX)
            configuration?.let { subscribe ->
                HookRuntime.own(FEATURE, subscribe { enabled -> controller.safe { controller.configure(enabled) } })
            }
            for (method in listOf(create, resume, pause, hidden, destroy)) {
                module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                    val owner = chain.thisObject
                    val main = Looper.myLooper() == Looper.getMainLooper()
                    if (main && owner != null && owner.javaClass == type) controller.safe {
                        when (method) {
                            pause -> controller.pause(owner)
                            destroy -> controller.destroy(owner)
                            hidden -> if (chain.args[0] == true) controller.hide(owner)
                            else -> Unit
                        }
                    }
                    val result = chain.proceed()
                    if (main && owner != null && owner.javaClass == type) controller.safe {
                        when (method) {
                            create -> (chain.args[0] as? View)?.let { controller.created(owner, it) }
                            resume -> controller.resumed(owner)
                            hidden -> if (chain.args[0] == false) controller.shown(owner)
                            else -> Unit
                        }
                    }
                    result
                }
            }
        }
    }

    /** Ordinary child, NOT ViewGroupOverlay (which never receives input).
     * Only the module child is measured/laid out. addView obtains LayoutParams from
     * the actual host ViewGroup, so no module AndroidX class/loader is assumed.
     */
    private class Surface(root: ViewGroup, changed: () -> Unit) : AutoCloseable {
        private val root = WeakReference(root)
        val view = FrameLayout(root.context).apply {
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
        }
        private val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> changed() }
        init {
            try {
                root.addView(view)
                root.addOnLayoutChangeListener(layout)
                check(sync()) { "inbox surface has no content area" }
            } catch (error: Throwable) { close(); throw error }
        }
        fun sync(): Boolean {
            val host = root.get() ?: return false
            if (view.parent !== host) return false
            val l = host.paddingLeft
            val t = host.paddingTop
            val w = host.width - l - host.paddingRight
            val h = host.height - t - host.paddingBottom
            if (w <= 0 || h <= 0) return false
            // No requestLayout, host mutation, or preDraw cancellation loop.
            if (view.measuredWidth != w || view.measuredHeight != h || view.isLayoutRequested)
                view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            if (view.left != l || view.top != t || view.right != l + w || view.bottom != t + h || view.isLayoutRequested)
                view.layout(l, t, l + w, t + h)
            return true
        }
        override fun close() {
            root.get()?.let { host ->
                host.removeOnLayoutChangeListener(layout)
                if (view.parent === host) host.removeView(view)
            }
            root.clear()
        }
    }

    private class Page(owner: Any, root: ViewGroup) {
        val owner = WeakReference(owner)
        val root = WeakReference(root)
        var surface: Surface? = null
        var resumed = false
        var hidden = false
        var attached = false
        var active = false
        var runtime: Runtime? = null
        var dispatch: Method? = null
        var observer = WeakReference<ViewTreeObserver>(null)
        lateinit var draw: ViewTreeObserver.OnPreDrawListener
        lateinit var attach: View.OnAttachStateChangeListener
    }

    private class Controller(val module: XposedModule, type: Class<*>,
        val factory: (Context) -> Runtime?, var configured: Boolean) : AutoCloseable {
        // Registry values are weak too: Runtime may retain its own root/child tree.
        val pages = WeakHashMap<Any, WeakReference<Page>>()
        var current = WeakReference<Page>(null)
        val closed = AtomicBoolean(false)
        val dispatches = mutableSetOf<Method>()
        val getView = type.getMethod("getView")
        val isResumed = type.getMethod("isResumed")
        val isHidden = type.getMethod("isHidden")
        val isAdded = type.getMethod("isAdded")
        fun safe(action: () -> Unit) {
            if (closed.get()) return
            try { action() } catch (error: Exception) {
                HookRuntime.configure(FEATURE) { throw error }
            } catch (error: LinkageError) {
                HookRuntime.configure(FEATURE) { throw IllegalStateException("inbox linkage", error) }
            }
        }
        fun created(owner: Any, view: View) {
            destroy(owner)
            // The two non-Frame names and their direct ViewGroup ancestry are frozen 48.0.2 evidence.
            // Never broaden this to arbitrary ViewGroups or the internal 44dp title Frame.
            val root = (view as? ViewGroup)?.takeIf {
                it is FrameLayout || it.javaClass.name in setOf(
                    "androidx.constraintlayout.widget.ConstraintLayout", "X.02JC")
            } ?: run {
                if (current.get()?.active != true) StreakDiagnostics.set(StreakDiagnostics.Phase.PAGE_ROOT_UNSUPPORTED)
                return
            }
            val page = Page(owner, root)
            pages[owner] = WeakReference(page)
            page.draw = ViewTreeObserver.OnPreDrawListener { safe { reconcile(page) }; true }
            page.attach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { safe { watch(page); reconcile(page) } }
                override fun onViewDetachedFromWindow(v: View) {
                    safe { retire(page); unwatch(page) }
                }
            }
            root.addOnAttachStateChangeListener(page.attach)
            if (root.isAttachedToWindow) watch(page)
        }
        fun watch(p: Page) {
            unwatch(p)
            val observer = p.root.get()?.viewTreeObserver ?: return
            p.observer = WeakReference(observer)
            observer.addOnPreDrawListener(p.draw)
        }
        fun unwatch(p: Page) {
            p.observer.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(p.draw)
            p.observer.clear()
        }
        fun configure(enabled: Boolean) {
            configured = enabled
            if (enabled) current.get()?.let(::reconcile)
            else {
                // Main-thread config notification fences before Adapter subscriptions run.
                pages.values.mapNotNull { it.get() }.forEach { retire(it) }
            }
        }
        fun resumed(owner: Any) { pages[owner]?.get()?.let { it.resumed = true; select(it) } }
        fun pause(owner: Any) { pages[owner]?.get()?.let { it.resumed = false; retire(it) } }
        fun hide(owner: Any) { pages[owner]?.get()?.let { it.hidden = true; retire(it) } }
        fun shown(owner: Any) { pages[owner]?.get()?.let { it.hidden = false; if (it.resumed) select(it) } }
        fun destroy(owner: Any) { pages.remove(owner)?.get()?.let(::release) }
        fun select(p: Page) {
            current.get()?.takeIf { it !== p }?.let(::retire)
            current = WeakReference(p)
            reconcile(p)
        }
        fun visible(p: Page, root: ViewGroup): Boolean {
            val owner = p.owner.get() ?: return false
            if (!configured || !p.resumed || p.hidden || getView.invoke(owner) !== root ||
                isResumed.invoke(owner) != true || isHidden.invoke(owner) != false ||
                isAdded.invoke(owner) != true || root.parent !is View ||
                !root.isAttachedToWindow || !root.isShown || root.windowVisibility != View.VISIBLE) return false
            var view: View? = root
            while (view != null) {
                if (view.visibility != View.VISIBLE || view.alpha <= 0f) return false
                view = view.parent as? View
            }
            return root.getGlobalVisibleRect(Rect())
        }
        fun reconcile(p: Page) {
            if (closed.get()) return
            if (p.owner.get() == null) { release(p); return }
            val root = p.root.get() ?: return
            if (current.get() !== p || !visible(p, root)) { retire(p); return }
            p.dispatch = ensureDispatch(root)
            val surface = if (root is FrameLayout) root else {
                val owned = p.surface ?: Surface(root) { safe { reconcile(p) } }.also { p.surface = it }
                if (!owned.sync()) { retire(p); return }
                owned.view
            }
            val runtime = p.runtime ?: factory(root.context.applicationContext)?.also { p.runtime = it }
                ?: run { retire(p); return }
            if (!p.attached) { runtime.attach(surface); p.attached = true }
            if (!p.active) { runtime.activate(); p.active = true }
        }
        fun retire(p: Page, phase: StreakDiagnostics.Phase = StreakDiagnostics.Phase.PAUSED) {
            val live = p.active || p.attached || p.runtime != null || p.surface != null
            p.active = false
            p.attached = false
            // Fence before any user/Adapter callback; late dispatch cannot reach this runtime.
            val runtime = p.runtime
            val surface = p.surface
            p.runtime = null
            p.surface = null
            try {
                if (live && current.get() === p) StreakDiagnostics.set(phase)
                if (runtime != null) try { runtime.deactivate() } finally { runtime.close() }
            } finally {
                try { surface?.close() } finally {
                    // Lifecycle owns the terminal phase after Adapter.close reports CLOSED.
                    // A reentrant activation must keep its newer runtime/phase.
                    if ((live || phase == StreakDiagnostics.Phase.CLOSED) && current.get() === p &&
                        p.runtime == null && p.surface == null)
                        StreakDiagnostics.set(phase)
                }
            }
        }
        fun release(p: Page) {
            try { retire(p, StreakDiagnostics.Phase.CLOSED) } finally {
                unwatch(p)
                p.root.get()?.removeOnAttachStateChangeListener(p.attach)
                if (current.get() === p) current.clear()
                p.owner.clear(); p.root.clear()
            }
        }
        fun ensureDispatch(root: ViewGroup): Method {
            // getMethod resolves inherited ViewGroup.dispatchTouchEvent too.
            val method = root.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
            require(method.returnType == Boolean::class.javaPrimitiveType)
            if (!dispatches.add(method)) return method
            module.trackHook(FEATURE, method, requiresConfiguration = false).intercept { chain ->
                if (Looper.myLooper() == Looper.getMainLooper()) safe {
                    val p = current.get()
                    val actual = p?.root?.get()
                    if (p != null && actual != null && chain.thisObject === actual && p.dispatch == method) {
                        val event = chain.args[0] as? MotionEvent
                        val surface = if (actual is FrameLayout) actual else p.surface?.view
                        if (event != null && visible(p, actual) && p.active && surface != null)
                            p.runtime?.beforeRootDispatch(surface, event)
                        else retire(p)
                    }
                }
                // Never replace args/event/result, listeners, LayoutParams or split flags.
                chain.proceed()
            }
            return method
        }
        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            val cleanup = {
                val all = pages.values.mapNotNull { it.get() }.toMutableSet()
                current.get()?.let { all.add(it) }
                for (p in all) try { release(p) } catch (_: Exception) { }
                pages.clear(); current.clear(); dispatches.clear()
                StreakDiagnostics.set(StreakDiagnostics.Phase.CLOSED)
            }
            if (Looper.myLooper() == Looper.getMainLooper()) cleanup()
            else Handler(Looper.getMainLooper()).post { cleanup() }
        }
    }
}
