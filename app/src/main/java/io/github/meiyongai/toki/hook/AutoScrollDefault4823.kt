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

/** Native lazy assembly, IAutoAScrollAbility and BaseListFragmentPanel names for each pinned APK. */
internal data class AutoScrollAbi(
    val keyFactory: String, val assembler: String, val keyType: String,
    val status: String, val start: String, val stop: String,
    val pager: String, val current: String,
) {
    companion object {
        fun forIdentity(identity: String?): AutoScrollAbi? = when (identity) {
            HostSymbols.HOST_4802_IDENTITY -> AutoScrollAbi("X.02qV", "X.06BT", "X.02qa", "Om2", "JP", "DS1", "LLILIL", "LJI")
            HostSymbols.HOST_4804_IDENTITY -> AutoScrollAbi("X.02qc", "X.06Bu", "X.02qh", "bn2", "MP", "US1", "LLILIL", "LJI")
            HostSymbols.HOST_4813_IDENTITY -> AutoScrollAbi("X.030m", "X.059U", "X.0DWS", "Mn2", "WP", "iT1", "LLIIZ", "LIZLLL")
            HostSymbols.HOST_4821_IDENTITY -> AutoScrollAbi("X.02zn", "X.04FJ", "X.039n", "Em2", "iP", "fS1", "LLIILZL", "LIZLLL")
            HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY ->
                AutoScrollAbi("X.02zz", "X.06xE", "X.039i", "Tm2", "oP", "wS1", "LLIILZL", "LIZLLL")
            HostSymbols.HOST_4833_IDENTITY ->
                AutoScrollAbi("X.02nb", "X.06qs", "X.02pr", "co2", "gP", "iT1", "LLIILII", "getCurrentAweme")
            else -> null
        }
    }
}

internal class AutoScrollDefault(
    abi: AutoScrollAbi,
    loader: ClassLoader,
    root: Class<*>,
    fragment: Class<*>,
    private val controller: Class<*>,
    private val pages: AutoScrollPageState,
    private val pageOf: (Any) -> Any?,
    private val foreground: (Any) -> Boolean,
) {
    private val key = loader.loadClass(abi.keyFactory).getDeclaredMethod("LIZ", Class::class.java)
    private val mountComponent = loader.loadClass(abi.assembler).getDeclaredMethod(
        "LJIIJJI", fragment, loader.loadClass(abi.keyType))
    private val status = controller.getDeclaredMethod(abi.status)
    private val start = controller.getDeclaredMethod(abi.start, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
    private val stop = controller.getDeclaredMethod(abi.stop, String::class.java, Boolean::class.javaPrimitiveType)
    private val resume = listOf(root.getDeclaredMethod("onResume"), root.getDeclaredMethod("onPageResume", Int::class.javaPrimitiveType))
    private val destroy = root.getDeclaredMethod("onDestroy")
    private val main = Handler(Looper.getMainLooper())
    private val defaults = AutoScrollDefaults()
    private val social = SocialScroll(loader, abi) { owner ->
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
