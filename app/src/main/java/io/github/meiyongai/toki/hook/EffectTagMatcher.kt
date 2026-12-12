package io.github.meiyongai.toki.hook

import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Narrowly identifies the filter/effect promotion chip without matching author or publish metadata. */
internal object EffectTagMatcher {
    private val resourceNames = setOf("feed_multi_tag_layout", "b62", "b5y")
    private val textHints = listOf("为你量身定制的滤镜", "CapCut ·")
    private const val MAX_VISITED_VIEWS = 512

    /** Exact reference-module signatures; date, author, and ordinary tag text remain unmatched. */
    fun matches(resourceName: String?, text: CharSequence?, contentDescription: CharSequence?): Boolean =
        (resourceName != null && resourceName in resourceNames) || listOfNotNull(text, contentDescription).any { value ->
            val candidate = value.toString()
            textHints.any { hint -> candidate.contains(hint, ignoreCase = true) }
        }

    /** Collect only matching views from a bounded, component-owned feed subtree. */
    fun findTargets(root: View): List<View> {
        val pending = java.util.ArrayDeque<View>()
        val targets = mutableListOf<View>()
        pending.add(root)
        var visited = 0
        while (pending.isNotEmpty() && visited < MAX_VISITED_VIEWS) {
            val view = pending.removeFirst()
            visited++
            val resourceName = if (view.id == View.NO_ID) null else try {
                view.resources.getResourceEntryName(view.id)
            } catch (_: Resources.NotFoundException) {
                null
            }
            val text = (view as? TextView)?.text
            if (matches(resourceName, text, view.contentDescription)) targets += view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) pending.add(view.getChildAt(index))
            }
        }
        return targets
    }
}
