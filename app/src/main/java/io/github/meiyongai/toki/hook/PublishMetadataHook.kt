package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.LinearLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.util.WeakHashMap

/** Direct named contract; all required members are resolved before installing any hook. */
object PublishMetadataHook {
    fun init(module: XposedModule, loader: ClassLoader) {
        val desc = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val create = desc.getDeclaredMethod("onViewCreated", View::class.java)
        val bind = desc.getDeclaredMethod("U1", Any::class.java)
        val rebind = desc.getDeclaredMethod("Rr", params)
        val destroy = desc.getDeclaredMethod("onDestroyView")
        val hostDestroy = desc.getDeclaredMethod("onHostDestroy")
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = runCatching { desc.getDeclaredMethod("bo") }.getOrNull()?.takeIf { View::class.java.isAssignableFrom(it.returnType) }
        listOfNotNull(create, bind, rebind, destroy, hostDestroy, ownerRoot).forEach { it.isAccessible = true }
        val rows = WeakHashMap<Any, PublishMetadataRow>()
        val times = WeakHashMap<Any, Long?>()
        val regions = WeakHashMap<Any, String?>()
        var config: ConfigSnapshot? = null
        val feature = "PublishMetadataHook"
        HookRuntime.onDispose(feature) { rows.values.toList().forEach { it.close() }; rows.clear(); times.clear(); regions.clear() }
        HookRuntime.subscribe(feature) { c -> config = c; rows.values.toList().forEach { it.configure(c) } }
        fun ensureRow(owner: Any, view: View? = null) {
            val root = view?.findViewById<View>(2131368691)
                ?: ownerRoot?.let { runCatching { it.invoke(owner) as? View }.getOrNull() }?.findViewById(2131368691)
            val valid = root as? LinearLayout
            if (valid == null || valid.id != 2131368691 || valid.orientation != LinearLayout.VERTICAL || valid.findViewById<View>(2131370170) == null) {
                rows.remove(owner)?.close()
                HookRuntime.event(feature, "row root mismatch")
                return
            }
            val current = rows[owner]
            if (current != null && current.container === valid) {
                current.bind(times[owner], regions[owner]); current.configure(config)
                return
            }
            rows.remove(owner)?.close()
            rows[owner] = PublishMetadataRow(valid).also { it.configure(config); it.bind(times[owner], regions[owner]) }
        }
        module.trackHook(feature, create).intercept { chain ->
            val result = chain.proceed()
            ensureRow(chain.thisObject!!, chain.args[0] as? View)
            result
        }
        for (method in listOf(bind, rebind)) module.trackHook(feature, method).intercept { chain ->
            val owner = chain.thisObject!!
            times.remove(owner); regions.remove(owner); rows[owner]?.bind(null)
            val result = chain.proceed()
            val item = chain.args[0]
            val value = if (item != null && params.isInstance(item)) model.invoke(item) else null
            val seconds = if (value != null) timestamp.invoke(value) as Long else null
            val creator = if (value != null) author.invoke(value) else null
            val creatorRegion = if (creator != null) region.invoke(creator) as String? else null
            times[owner] = seconds; regions[owner] = creatorRegion
            ensureRow(owner)
            result
        }
        for (method in listOf(destroy, hostDestroy)) module.trackHook(feature, method).intercept { chain ->
            rows.remove(chain.thisObject)?.close(); times.remove(chain.thisObject); regions.remove(chain.thisObject)
            chain.proceed()
        }
    }
}
