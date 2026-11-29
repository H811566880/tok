package io.github.meiyongai.toki.hook

import android.view.View
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import java.util.WeakHashMap

/** 使用 Android 的独立过渡透明度乘数，保留宿主 alpha 动画与可见性。 */
internal class LayoutOpacityGate {
    private class Entry(var nativeAlpha: Float) {
        val claims = mutableMapOf<Any, LayoutOpacityRegion>()
        val region get() = claims.values.distinct().singleOrNull()
    }
    private val defaultOwner = Any()
    private val entries = WeakHashMap<View, Entry>()
    private val factors = LayoutOpacityRegion.entries.associateWith { 1f }.toMutableMap()
    private val getter = View::class.java.getMethod("getTransitionAlpha")
    val setter = View::class.java.getMethod("setTransitionAlpha", Float::class.javaPrimitiveType)
    private var applying = false

    /** 登记或重新分配控件，嵌套控件不重复衰减。@param view 控件。@param group 分区或解除登记。@return Unit。Callers: LayoutCleanupHook.bind。 */
    @Synchronized fun bind(view: View, group: LayoutGroup?) =
        bindRegion(view, group?.let(LayoutOpacityRegion::forGroup))

    /** Owner-scoped claims let metadata unbind its row without touching native LEFT controls. */
    @Synchronized fun bindRegion(view: View, region: LayoutOpacityRegion?, owner: Any = defaultOwner) {
        var entry = entries[view]
        if (region == null) {
            entry?.claims?.remove(owner)
            if (entry != null && entry.claims.isEmpty()) {
                entries.remove(view)
                write(view, entry.nativeAlpha)
            }
        } else {
            if (entry == null) {
                entry = Entry(getter.invoke(view) as Float)
                entries[view] = entry
            }
            entry.claims[owner] = region
        }
        refresh()
    }

    /** 提交完整分区配置。@param values 分区乘数。@return Unit。Callers: LayoutCleanupHook 配置订阅。 */
    @Synchronized fun configure(values: Map<LayoutGroup, Float>) {
        require(values.keys == LayoutGroup.entries.toSet())
        configureRegions(LayoutOpacityRegion.entries.associateWith { values.getValue(when (it) {
            LayoutOpacityRegion.TOP -> LayoutGroup.TOP
            LayoutOpacityRegion.BOTTOM -> LayoutGroup.BOTTOM
            LayoutOpacityRegion.LEFT, LayoutOpacityRegion.RIGHT -> LayoutGroup.SIDE
        }) })
    }

    /** Values are final semantic factors: metadata alone for LEFT, video global for RIGHT. Never multiply a shared root. */
    @Synchronized fun configureRegions(values: Map<LayoutOpacityRegion, Float>) {
        require(values.keys == factors.keys && values.values.all { it.isFinite() && it in 0f..1f })
        factors.putAll(values)
        refresh()
    }

    /** 记录宿主过渡动画值并施加乘数。@param view 控件。@param requested 原生值。@return 生效值。Callers: LayoutCleanupHook 平台拦截、测试。 */
    @Synchronized fun alpha(view: View, requested: Float): Float {
        if (applying) return requested
        val entry = entries[view] ?: return requested
        entry.nativeAlpha = requested
        return requested * factor(view, entry)
    }

    /** 恢复宿主属性并释放引用。无参数。@return Unit。Callers: LayoutCleanupHook 撤销回调。 */
    @Synchronized fun close() {
        entries.forEach { (view, entry) -> write(view, entry.nativeAlpha) }
        entries.clear()
    }

    /** 判断是否已有同分区祖先承担乘数。@param view 控件。@param group 分区。@return 本层乘数。Callers: alpha、refresh。 */
    private fun mixed(view: View, region: LayoutOpacityRegion): Boolean = entries.any { (child, entry) ->
        if (entry.claims.values.none { it != region }) false else {
            var parent = child.parent
            while (parent is View && parent !== view) parent = parent.parent
            parent === view
        }
    }

    private fun factor(view: View, entry: Entry): Float {
        val region = entry.region ?: return 1f // Same shared node claimed by different regions: refuse.
        if (mixed(view, region)) return 1f // Mixed parent cannot own any regional multiplier.
        var parent = view.parent
        while (parent is View) {
            if (entries[parent]?.region == region && !mixed(parent, region)) return 1f
            parent = parent.parent
        }
        return factors.getValue(region)
    }

    /** 更新配置和控件层级的乘数，不改宿主 alpha。无参数。@return Unit。Callers: bind、configure。 */
    private fun refresh() {
        entries.forEach { (view, entry) -> write(view, entry.nativeAlpha * factor(view, entry)) }
    }

    /** 提交属性且避免自身写入成为宿主意图。@param view 控件。@param alpha 生效值。@return Unit。Callers: bind、close、refresh。 */
    private fun write(view: View, alpha: Float) {
        if (getter.invoke(view) as Float == alpha) return
        val previous = applying
        applying = true
        try { setter.invoke(view, alpha) } finally { applying = previous }
    }
}

/** Main-thread, weak pending/active metadata registration, independent from native LEFT claims. */
internal class LayoutMetadataOpacityBindings {
    private val rows = WeakHashMap<View, Unit>()
    private val owner = Any()
    private var gate: LayoutOpacityGate? = null

    fun bind(view: View, enabled: Boolean) {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
        if (enabled) rows[view] = Unit else rows.remove(view)
        gate?.bindRegion(view, if (enabled) LayoutOpacityRegion.LEFT else null, owner)
    }

    fun attach(value: LayoutOpacityGate) {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
        check(gate == null || gate === value)
        gate = value
        rows.keys.toList().forEach { value.bindRegion(it, LayoutOpacityRegion.LEFT, owner) }
    }

    fun close() {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
        rows.keys.toList().forEach { gate?.bindRegion(it, null, owner) }
        rows.clear()
        gate = null
    }
}
