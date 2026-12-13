package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Each controller gets one default. A native pause or a later manual stop belongs to TikTok. */
internal class AutoScrollDefaults {
    private val handled = WeakHashMap<Any, Boolean>()

    fun applyOnce(target: Any, stopped: () -> Boolean, start: () -> Unit) {
        if (handled.containsKey(target)) return
        handled[target] = false
        if (stopped()) {
            start()
            handled[target] = !stopped()
            if (handled[target] == false) rejected[target] = true
        }
    }

    private val rejected = WeakHashMap<Any, Boolean>()

    fun allowFallback(target: Any, state: String): Boolean = when (state) {
        "AUTO_SCROLL_STATE_START" -> { rejected.remove(target); true }
        "AUTO_SCROLL_STATE_STOP" -> target !in handled || target in rejected
        else -> false
    }

    fun forget(target: Any) { handled.remove(target); rejected.remove(target) }

    fun release(stop: (Any) -> Unit) {
        val owned = handled.filterValues { it }.keys.toList()
        handled.clear()
        rejected.clear()
        owned.forEach(stop)
    }
}

/** Exact 48.2.3 only. Follow the native For You action (0mWS.LJIJI), including lazy assembly. */
internal class AutoScrollDefault4823(
    loader: ClassLoader,
    root: Class<*>,
    fragment: Class<*>,
    private val controller: Class<*>,
    private val pages: AutoScrollPageState,
    private val pageOf: (Any) -> Any?,
    private val foreground: (Any) -> Boolean,
) {
    // DEX allows a leading digit in the simple name. Keep these host types out of Java source-name parsing.
    private fun ClassLoader.hostType(binaryName: String): Class<*> = loadClass(binaryName)

    private val key = loader.hostType("X.02zz").getDeclaredMethod("LIZ", Class::class.java)
    private val mountComponent = loader.hostType("X.06xE").getDeclaredMethod(
        "LJIIJJI", fragment, loader.hostType("X.039i"))
    private val status = controller.getDeclaredMethod("Tm2")
    private val start = controller.getDeclaredMethod("oP", Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
    private val stop = controller.getDeclaredMethod("wS1", String::class.java, Boolean::class.javaPrimitiveType)
    private val resume = listOf(root.getDeclaredMethod("onResume"), root.getDeclaredMethod("onPageResume", Int::class.javaPrimitiveType))
    private val destroy = root.getDeclaredMethod("onDestroy")
    private val main = Handler(Looper.getMainLooper())
    private val defaults = AutoScrollDefaults()
    private val social = SocialScroll4823(loader) { owner ->
        val target = pages.current { pageOf(it) === owner }
        foreground(owner) && (target == null || defaults.allowFallback(target, (status.invoke(target) as Enum<*>).name))
    }
    private val roots = WeakHashMap<Any, Boolean>()
    private var disposed = false
    private var enabled = false

    init {
        check(Modifier.isStatic(key.modifiers) && Modifier.isStatic(mountComponent.modifiers))
        check(mountComponent.parameterTypes[1].isAssignableFrom(key.returnType) && mountComponent.returnType == Void.TYPE)
        check(status.returnType.isEnum && status.returnType.getField("AUTO_SCROLL_STATE_STOP").isEnumConstant)
        check(start.returnType == Void.TYPE && stop.returnType == Void.TYPE)
        listOf(key, mountComponent, status, start, stop).forEach { it.isAccessible = true }
    }

    private fun stopped(target: Any) = (status.invoke(target) as Enum<*>).name == "AUTO_SCROLL_STATE_STOP"

    private fun guarded(block: () -> Unit) {
        try { block() } catch (error: Exception) {
            HookRuntime.failure("AutoScrollHook", error, "原生自动连播状态切换失败")
        }
    }

    private fun release() = defaults.release { target ->
        guarded { if (!stopped(target)) stop.invoke(target, "auto_scroll", false) }
    }

    fun forget(target: Any) = defaults.forget(target)

    // Let the host finish dispatching page lifecycle events before assembling children.
    fun schedule(source: Any, mount: Boolean) {
        main.post {
            if (disposed || !enabled || !ConfigClient.isReady || !ConfigClient.getBoolean(AutoScrollHook.KEY_AUTO_SCROLL_UNLOCK)) return@post
            guarded {
                if (mount && source !in roots) return@guarded
                val owner = pageOf(source) ?: return@guarded
                if (!foreground(owner)) return@guarded
                fun current() = pages.current { pageOf(it) === owner }
                if (mount && !pages.attached { pageOf(it) === owner }) {
                    mountComponent.invoke(null, owner, key.invoke(null, controller))
                }
                val target = current() ?: return@guarded
                if (!mount && target !== source) return@guarded
                defaults.applyOnce(target, { stopped(target) }) {
                    start.invoke(target, true, false)
                    HookRuntime.count("AutoScrollHook", "已请求原生连播")
                }
            }
        }
    }

    fun install(module: XposedModule) {
        social.install(module)
        HookRuntime.onDispose("AutoScrollHook") {
            disposed = true
            main.removeCallbacksAndMessages(null)
            main.post { roots.clear(); release() }
        }
        HookRuntime.subscribe("AutoScrollHook") { config ->
            val active = config?.boolean(AutoScrollHook.KEY_AUTO_SCROLL_UNLOCK) == true
            if (active != enabled) {
                enabled = active
                if (active) roots.keys.toList().forEach { schedule(it, mount = true) } else release()
            }
        }
        for (method in resume) {
            module.trackHook("AutoScrollHook", method).intercept { chain ->
                val result = chain.proceed()
                val root = checkNotNull(chain.thisObject)
                roots[root] = true
                schedule(root, mount = true)
                result
            }
        }
        module.trackHook("AutoScrollHook", destroy).intercept { chain ->
            roots.remove(checkNotNull(chain.thisObject))
            chain.proceed()
        }
    }
}
