package io.github.meiyongai.toki.hook

import android.view.View
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutGroup
import java.util.WeakHashMap

/** 使用 Android 的独立过渡透明度乘数，保留宿主 alpha 动画与可见性。 */
internal class LayoutOpacityGate {
    private class Entry(val group: LayoutGroup, val element: LayoutElement?, var nativeAlpha: Float)
    private val entries = WeakHashMap<View, Entry>()
    private var groupFactors = LayoutGroup.entries.associateWith { 1f }
    private var elementFactors = emptyMap<LayoutElement, Float>()
    private val getter = View::class.java.getMethod("getTransitionAlpha")
    val setter = View::class.java.getMethod("setTransitionAlpha", Float::class.javaPrimitiveType)
    private var applying = false

    /** 登记控件的布局分区和语义，分区为空时恢复宿主透明度。Callers: LayoutCleanupHook.bind。 */
    @Synchronized fun bind(view: View, group: LayoutGroup?, element: LayoutElement? = null) {
        val previous = entries[view]
        if (group == null) {
            entries.remove(view)?.let { write(view, it.nativeAlpha) }
        } else if (previous?.group != group || previous.element != element) {
            val nativeAlpha = previous?.nativeAlpha ?: (getter.invoke(view) as Float)
            entries[view] = Entry(group, element, nativeAlpha)
        }
        refresh()
    }

    /** 提交分区和控件的乘数，缺省的控件乘数为 1。Callers: LayoutCleanupHook 配置订阅。 */
    @Synchronized fun configure(groups: Map<LayoutGroup, Float>, elements: Map<LayoutElement, Float> = emptyMap()) {
        require(groups.keys == groupFactors.keys && groups.values.all { it in 0f..1f })
        require(elements.values.all { it in 0f..1f })
        groupFactors = groups.toMap()
        elementFactors = elements.toMap()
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

    /** 同分区或同语义的嵌套视图只应用一次对应乘数。Callers: alpha、refresh。 */
    private fun factor(view: View, entry: Entry): Float {
        var groupFactor = groupFactors.getValue(entry.group)
        var elementFactor = entry.element?.let { elementFactors[it] } ?: 1f
        var parent = view.parent
        while (parent is View && (groupFactor != 1f || elementFactor != 1f)) {
            val ancestor = entries[parent]
            if (ancestor?.group == entry.group) groupFactor = 1f
            if (ancestor?.element == entry.element) elementFactor = 1f
            parent = parent.parent
        }
        return groupFactor * elementFactor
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
