package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.ImageView
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.model.LayoutElement
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

/** Exact generator return only; owns hiding independently of toolbar/opacity. */
internal object LayoutLiveEntry4813 {
    internal const val TYPE = "com.bytedance.tiktok.homepage.mainfragment.toolbar.LiveIconGenerator"
    internal const val START_CENTER_VERTICAL = 8388627 // Gravity.START or Gravity.CENTER_VERTICAL, proved in pinned constructor/click body.
    internal data class Contract(val create: java.lang.reflect.Method, val destroy: java.lang.reflect.Method,
        val image: java.lang.reflect.Field, val tag: java.lang.reflect.Method, val gravity: java.lang.reflect.Field) {
        fun matches(owner: Any, view: View): Boolean = view is ImageView && image.get(owner) === view &&
            tag.invoke(owner) == "live" && gravity.getInt(owner) == START_CENTER_VERTICAL
    }
    internal fun contract(identity: String?, load: (String) -> Class<*>): Contract? {
        if (identity != HostSymbols.HOST_4813_IDENTITY) return null
        val type = load(TYPE)
        check(!type.isInterface && !Modifier.isAbstract(type.modifiers))
        val create = type.getDeclaredMethod("q2", android.content.Context::class.java)
        val destroy = type.getDeclaredMethod("onDestroyView")
        val image = type.getDeclaredField("LLJJJIL")
        val tag = type.getDeclaredMethod("getTag")
        val gravity = type.getDeclaredField("LLJJJ")
        check(create.returnType == View::class.java && destroy.returnType == Void.TYPE && tag.returnType == String::class.java)
        check(listOf(create, destroy, tag).all {
            !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && !Modifier.isNative(it.modifiers)
        })
        check(image.type == ImageView::class.java && !Modifier.isStatic(image.modifiers))
        check(gravity.type == Int::class.javaPrimitiveType && !Modifier.isStatic(gravity.modifiers))
        return Contract(create.apply { isAccessible = true }, destroy.apply { isAccessible = true },
            image.apply { isAccessible = true }, tag.apply { isAccessible = true }, gravity.apply { isAccessible = true })
    }

    internal class Bindings(private val gate: CleanViewGate, private val active: () -> Boolean = { true }) : AutoCloseable {
        internal class Call(val owner: Any, var valid: Boolean = true)
        private inner class Entry(owner: Any, view: View) : View.OnAttachStateChangeListener {
            val owner = WeakReference(owner)
            val view = WeakReference(view)
            val claim = CleanViewGate.Owner(enabled, View.GONE)
            var released = false
            var suspended = false
            override fun onViewAttachedToWindow(v: View) {
                if (!usable(this)) { removeEntry(this); return }
                suspended = false
                gate.bind(claim, v)
                if (usable(this)) gate.refresh(v) else gate.detach(claim)
            }
            override fun onViewDetachedFromWindow(v: View) {
                suspended = true
                gate.detach(claim)
            }
        }
        private val entries = mutableListOf<Entry>()
        private val calls = mutableListOf<Call>()
        private val destroying = mutableListOf<Any>()
        private var enabled = false
        private var closed = false
        private fun usable(entry: Entry) = !closed && active() && !entry.released &&
            entry.owner.get()?.let { owner -> destroying.none { it === owner } } == true
        fun begin(owner: Any): Call {
            calls.filter { it.owner === owner }.forEach { it.valid = false }
            return Call(owner, !closed && active() && destroying.none { it === owner }).also { calls += it }
        }
        fun end(call: Call) { calls.remove(call) }
        private fun valid(call: Call) = call.valid && !closed && active() && destroying.none { it === call.owner }
        fun complete(call: Call, view: View?) {
            if (!valid(call)) return
            remove(call.owner)
            if (!valid(call) || view == null) return
            val entry = Entry(call.owner, view)
            entries += entry
            view.addOnAttachStateChangeListener(entry)
            if (!usable(entry)) { view.removeOnAttachStateChangeListener(entry); removeEntry(entry); return }
            gate.bind(entry.claim, view)
            if (usable(entry)) gate.refresh(view) else gate.detach(entry.claim)
        }
        fun bind(owner: Any, view: View?) {
            val call = begin(owner)
            try { complete(call, view) } finally { end(call) }
        }
        fun configure(value: Boolean) {
            enabled = value
            entries.toList().forEach { entry ->
                if (!usable(entry)) removeEntry(entry) else {
                    entry.claim.clean = value
                    if (!entry.suspended) entry.view.get()?.let { gate.refresh(it) }
                }
            }
        }
        fun startDestroy(owner: Any): Boolean {
            calls.filter { it.owner === owner }.forEach { it.valid = false }
            if (destroying.any { it === owner }) return false
            destroying += owner
            return true
        }
        fun finishDestroy(owner: Any) {
            try { remove(owner) } finally { destroying.removeAll { it === owner } }
        }
        private fun removeEntry(entry: Entry) {
            entries.remove(entry)
            if (entry.released) return
            entry.released = true
            try { entry.view.get()?.removeOnAttachStateChangeListener(entry) }
            finally { gate.detach(entry.claim) }
        }
        fun remove(owner: Any) {
            entries.filter { it.owner.get() === owner || it.owner.get() == null }.forEach(::removeEntry)
        }
        override fun close() {
            if (closed) return
            closed = true
            calls.forEach { it.valid = false }
            var failure: Throwable? = null
            for (entry in entries.toList()) try { removeEntry(entry) } catch (error: Throwable) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
            failure?.let { throw it }
        }
    }
    fun install(module: XposedModule, loader: ClassLoader, feature: String) {
        val scope = HookRuntime.scope(feature)
        if (!scope.active) return
        val contract = contract(HostSymbols.currentIdentity()) { loader.loadClass(it) } ?: return
        val bindings = Bindings(HostViewVisibility.gate) { scope.active }
        HookRuntime.onDispose(feature) { bindings.close() }
        HookRuntime.subscribe(feature) { snapshot ->
            bindings.configure(snapshot?.boolean(LayoutElement.TOP_LIVE.key) == true)
        }
        module.trackHook(feature, contract.create, requiresConfiguration = false).intercept { chain ->
            val call = bindings.begin(checkNotNull(chain.thisObject))
            try {
                val result = chain.proceed()
                if (scope.active && call.valid) {
                    bindings.complete(call, (result as? View)?.takeIf { contract.matches(call.owner, it) })
                }
                result
            } finally { bindings.end(call) }
        }
        module.trackHook(feature, contract.destroy, requiresConfiguration = false).intercept { chain ->
            val owner = checkNotNull(chain.thisObject)
            val outer = bindings.startDestroy(owner)
            var original: Throwable? = null
            try { chain.proceed() } catch (error: Throwable) { original = error; throw error }
            finally {
                if (outer) try { bindings.finishDestroy(owner) } catch (cleanup: Throwable) {
                    if (original != null) { if (cleanup !== original) original.addSuppressed(cleanup) } else throw cleanup
                }
            }
        }
    }
}
