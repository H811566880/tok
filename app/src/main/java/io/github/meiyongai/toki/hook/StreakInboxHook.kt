package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import io.github.libxposed.api.XposedModule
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
        runtimeFactory: (Context) -> Runtime?) = install(module, runtimeFactory) {
        loader.loadClass(EXACT).also { require(it.name == EXACT) }
    }

    /** Reflection fixture only; production never scans or accepts another target. */
    internal fun init(module: XposedModule, loader: ClassLoader,
        runtimeFactory: (Context) -> Runtime?, exactClass: Class<*>) =
        install(module, runtimeFactory) { exactClass.also { require(it.classLoader != null) } }

    private fun install(module: XposedModule, factory: (Context) -> Runtime?, target: () -> Class<*>) {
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
            val controller = Controller(module, type, factory)
            HookRuntime.own(FEATURE, controller)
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

    private class Page(owner: Any, root: FrameLayout) {
        val owner = WeakReference(owner)
        val root = WeakReference(root)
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
        val factory: (Context) -> Runtime?) : AutoCloseable {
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
            // 0NVA inflates either 2131559426 or 2131559421, NOT a proven container type.
            // Only the actual onViewCreated root can prove FrameLayout at runtime.
            val root = view as? FrameLayout ?: return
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
        fun visible(p: Page, root: FrameLayout): Boolean {
            val owner = p.owner.get() ?: return false
            if (!p.resumed || p.hidden || getView.invoke(owner) !== root ||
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
            val runtime = p.runtime ?: factory(root.context.applicationContext)?.also { p.runtime = it } ?: return
            if (!p.attached) { runtime.attach(root); p.attached = true }
            if (!p.active) { runtime.activate(); p.active = true }
        }
        fun retire(p: Page) {
            p.active = false
            p.attached = false
            // Fence first; retain no root through a dormant runtime on hidden pages.
            val runtime = p.runtime
            p.runtime = null
            if (runtime != null) try { runtime.deactivate() } finally { runtime.close() }
        }
        fun release(p: Page) {
            try { retire(p) } finally {
                unwatch(p)
                p.root.get()?.removeOnAttachStateChangeListener(p.attach)
                if (current.get() === p) current.clear()
                p.owner.clear(); p.root.clear()
            }
        }
        fun ensureDispatch(root: FrameLayout): Method {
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
                        if (event != null && visible(p, actual) && p.active)
                            p.runtime?.beforeRootDispatch(actual, event)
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
            }
            if (Looper.myLooper() == Looper.getMainLooper()) cleanup()
            else Handler(Looper.getMainLooper()).post { cleanup() }
        }
    }
}
