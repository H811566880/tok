package io.github.meiyongai.toki.hook

import android.content.Context
import android.view.View
import android.widget.ImageView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.model.LayoutElement
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

/** Exact 48.1.3 LiveIconGenerator result binding; never guesses on other identities. */
internal object LayoutLiveEntry4813 {
    internal const val TYPE = "com.bytedance.tiktok.homepage.mainfragment.toolbar.LiveIconGenerator"
    internal const val START_CENTER_VERTICAL = 8388627

    internal data class Contract(val create: java.lang.reflect.Method, val destroy: java.lang.reflect.Method,
        val image: java.lang.reflect.Field, val tag: java.lang.reflect.Method, val gravity: java.lang.reflect.Field) {
        fun matches(owner: Any, view: View): Boolean = view is ImageView && image.get(owner) === view &&
            tag.invoke(owner) == "live" && gravity.getInt(owner) == START_CENTER_VERTICAL
    }

    private data class HostShape(val identity: String, val creator: String, val image: String, val tag: String, val gravity: String)
    private val supportedShapes = listOf(
        HostShape(HostSymbols.HOST_4802_IDENTITY, "l2", "LLJJJIL", "LLJZ", "LLJJJ"),
        HostShape(HostSymbols.HOST_4804_IDENTITY, "p2", "LLJJJJJIL", "LLL", "LLJJJJ"),
        HostShape(HostSymbols.HOST_4813_IDENTITY, "q2", "LLJJJIL", "LLJZ", "LLJJJ"),
    )

    internal fun contract(identity: String?, load: (String) -> Class<*>): Contract? {
        val shape = supportedShapes.singleOrNull { it.identity == identity } ?: return null
        val type = load(TYPE)
        check(!type.isInterface && !Modifier.isAbstract(type.modifiers))
        val create = type.getDeclaredMethod(shape.creator, Context::class.java)
        val destroy = type.getDeclaredMethod("onDestroyView")
        val image = type.getDeclaredField(shape.image)
        val tag = type.getDeclaredMethod("getTag")
        val tagField = type.getDeclaredField(shape.tag)
        val gravity = type.getDeclaredField(shape.gravity)
        check(create.returnType == View::class.java && destroy.returnType == Void.TYPE && tag.returnType == String::class.java)
        check(listOf(create, destroy, tag).all { !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && !Modifier.isNative(it.modifiers) })
        check(image.type == ImageView::class.java && !Modifier.isStatic(image.modifiers))
        check(tagField.type == String::class.java && !Modifier.isStatic(tagField.modifiers))
        check(gravity.type == Int::class.javaPrimitiveType && !Modifier.isStatic(gravity.modifiers))
        return Contract(create.apply { isAccessible = true }, destroy.apply { isAccessible = true }, image.apply { isAccessible = true }, tag.apply { isAccessible = true }, gravity.apply { isAccessible = true })
    }

    internal class Bindings(private val gate: CleanViewGate, private val active: () -> Boolean = { true }) : AutoCloseable {
        private inner class Entry(owner: Any, view: View) : View.OnAttachStateChangeListener {
            val owner = WeakReference(owner)
            val view = WeakReference(view)
            val claim = CleanViewGate.Owner(false, View.GONE)
            var released = false
            var suspended = false
            override fun onViewAttachedToWindow(v: View) {
                if (!usable(this)) { removeEntry(this); return }
                suspended = false; gate.bind(claim, v)
                if (usable(this)) gate.refresh(v) else gate.detach(claim)
            }
            override fun onViewDetachedFromWindow(v: View) { suspended = true; gate.detach(claim) }
        }
        private val entries = mutableListOf<Entry>()
        private val destroying = mutableListOf<Any>()
        private var enabled = false
        private var closed = false
        private fun usable(e: Entry) = !closed && active() && !e.released && e.owner.get()?.let { o -> destroying.none { it === o } } == true
        fun bind(owner: Any, view: View?) {
            remove(owner)
            if (closed || !active() || view == null) return
            val e = Entry(owner, view).apply { claim.clean = enabled }
            entries += e; view.addOnAttachStateChangeListener(e)
            if (!usable(e)) { removeEntry(e); return }
            gate.bind(e.claim, view)
            if (usable(e)) gate.refresh(view) else gate.detach(e.claim)
        }
        fun configure(value: Boolean) {
            enabled = value
            entries.toList().forEach { e ->
                if (!usable(e)) removeEntry(e) else { e.claim.clean = value; if (!e.suspended) e.view.get()?.let(gate::refresh) }
            }
        }
        fun startDestroy(owner: Any): Boolean {
            if (destroying.any { it === owner }) return false
            destroying += owner; return true
        }
        fun finishDestroy(owner: Any) { try { remove(owner) } finally { destroying.removeAll { it === owner } } }
        fun remove(owner: Any) { entries.filter { it.owner.get() === owner || it.owner.get() == null }.forEach(::removeEntry) }
        private fun removeEntry(e: Entry) {
            entries.remove(e); if (e.released) return; e.released = true
            try { e.view.get()?.removeOnAttachStateChangeListener(e) } finally { gate.detach(e.claim) }
        }
        override fun close() {
            if (closed) return
            closed = true
            var failure: Throwable? = null
            entries.toList().forEach { e -> try { removeEntry(e) } catch (t: Throwable) { if (failure == null) failure = t else failure!!.addSuppressed(t) } }
            failure?.let { throw it }
        }
    }

    /** Call from LayoutCleanupHook.init after its existing hooks are installed. */
    fun install(module: XposedModule, loader: ClassLoader, feature: String) {
        val scope = HookRuntime.scope(feature)
        if (!scope.active) return
        val identity = HostSymbols.currentIdentity()
        val c = contract(identity) { loader.loadClass(it) }
        if (c == null) {
            HookRuntime.event("LayoutLiveEntry", "contract=unsupported code=$identity")
            return
        }
        HookRuntime.event("LayoutLiveEntry", "contract=installed code=$identity create=${c.create.name} image=${c.image.name} tag=${c.tag.name} gravity=${c.gravity.name}")
        var reportedCreate = false
        val bindings = Bindings(HostViewVisibility.gate) { scope.active }
        HookRuntime.onDispose(feature) { bindings.close() }
        HookRuntime.subscribe(feature) { snapshot ->
            val enabled = snapshot?.boolean(LayoutElement.TOP_LIVE.key) == true
            bindings.configure(enabled)
            HookRuntime.event("LayoutLiveEntry", "config code=$identity ready=${snapshot != null} revision=${snapshot?.revision} enabled=$enabled")
        }
        module.trackHook(feature, c.create, requiresConfiguration = false).intercept { chain ->
            val owner = checkNotNull(chain.thisObject)
            val result = chain.proceed()
            val returned = result as? View
            val fieldMatches = returned != null && c.image.get(owner) === returned
            val tag = c.tag.invoke(owner)
            val gravity = c.gravity.getInt(owner)
            val tagMatches = tag == "live"
            val gravityMatches = gravity == START_CENTER_VERTICAL
            val matched = returned is ImageView && fieldMatches && tagMatches && gravityMatches
            if (!reportedCreate || !matched) {
                HookRuntime.event("LayoutLiveEntry", "create code=$identity owner=${owner.javaClass.name} view=${returned?.javaClass?.name} field=$fieldMatches tag=$tag gravity=$gravity matches=$matched attached=${returned?.isAttachedToWindow}")
                reportedCreate = true
            }
            val view = returned?.takeIf { matched }
            bindings.bind(owner, view)
            result
        }
        module.trackHook(feature, c.destroy, requiresConfiguration = false).intercept { chain ->
            val owner = checkNotNull(chain.thisObject)
            val outer = bindings.startDestroy(owner)
            var failure: Throwable? = null
            try { chain.proceed() } catch (t: Throwable) { failure = t; throw t }
            finally { if (outer) try { bindings.finishDestroy(owner) } catch (cleanup: Throwable) { if (failure != null) failure!!.addSuppressed(cleanup) else throw cleanup } }
        }
    }
}
