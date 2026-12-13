package io.github.meiyongai.toki.hook

import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Narrowly identifies the filter/effect promotion chip without matching author or publish metadata. */
internal object EffectTagMatcher {
    private val resourceNames = setOf("feed_multi_tag_layout")
    private val textHints = listOf("为你量身定制的滤镜", "CapCut ·", "特效 ·")
    private val templatePrompt4823 = Regex("发[\\s\\u00a0]*TikTok[\\s\\u00a0]*同款模板", RegexOption.IGNORE_CASE)
    internal const val MAX_COMPONENT_NODES = 512
    internal const val MAX_CELL_NODES = 4096
    internal const val TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID = 0x7f0a2c97

    internal data class ScanResult(val targets: List<View>, val visitedViews: Int, val truncated: Boolean)

    /** Exact reference-module signatures; date, author, and ordinary tag text remain unmatched. */
    fun matches(resourceName: String?, text: CharSequence?, contentDescription: CharSequence?): Boolean =
        (resourceName != null && resourceName in resourceNames) || listOfNotNull(text, contentDescription).any { value ->
            val candidate = value.toString()
            textHints.any { hint -> candidate.contains(hint, ignoreCase = true) }
        }

    fun matches(viewId: Int, resourceName: String?, text: CharSequence?, contentDescription: CharSequence?, exactIds: Set<Int>): Boolean =
        viewId in exactIds || matches(resourceName, text, contentDescription)

    /** Shared slot/wrapper/outer containers also hold promotion chips. Exclude only
     * semantic metadata content, including module-owned rows with no resource ID. */
    fun scan4823Cell(root: View): ScanResult {
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        return scan(root, nodeLimit = MAX_CELL_NODES,
            excludedIds = setOf(layout.caption, layout.description, layout.nickname, layout.nativeTime, layout.author, layout.strip),
            stopAtNestedFeedContainers = true,
            exactIds = setOf(TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID),
            exactLabel = templatePrompt4823)
    }

    /** Collect matching nodes in a bounded owner subtree; optional boundaries keep a cell scan local. */
    fun scan(
        root: View,
        nodeLimit: Int = MAX_COMPONENT_NODES,
        excludedIds: Set<Int> = emptySet(),
        stopAtNestedFeedContainers: Boolean = false,
        exactIds: Set<Int> = emptySet(),
        exactLabel: Regex? = null,
    ): ScanResult {
        require(nodeLimit > 0)
        val pending = java.util.ArrayDeque<View>()
        val targets = mutableListOf<View>()
        pending.add(root)
        var visited = 0
        while (pending.isNotEmpty() && visited < nodeLimit) {
            val view = pending.removeFirst()
            if (PublishMetadataRow.isMetadataRow(view) ||
                view is android.widget.LinearLayout && PublishMetadataRow.isAuthorFallback(view)) continue
            if (view !== root && (view.id in excludedIds || stopAtNestedFeedContainers && isFeedBoundary(view))) continue
            visited++
            val resourceName = if (view.id == View.NO_ID) null else try {
                view.resources.getResourceEntryName(view.id)
            } catch (_: Resources.NotFoundException) {
                null
            }
            val text = (view as? TextView)?.text
            val templatePrompt = exactLabel != null && (
                text?.trim()?.matches(exactLabel) == true || view.contentDescription?.trim()?.matches(exactLabel) == true)
            if (templatePrompt || matches(view.id, resourceName, text, view.contentDescription, exactIds)) {
                targets += view
                continue // One complete chip owner; do not separately hide its text children.
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) pending.add(view.getChildAt(index))
            }
        }
        return ScanResult(targets, visited, pending.isNotEmpty())
    }

    /** Compatibility helper for small component-owned subtrees. */
    fun findTargets(root: View, nodeLimit: Int = MAX_COMPONENT_NODES, exactIds: Set<Int> = emptySet()): List<View> =
        scan(root, nodeLimit = nodeLimit, exactIds = exactIds).targets

    private fun isFeedBoundary(view: View): Boolean {
        val name = view.javaClass.name
        return view.id == android.R.id.content || name.contains("RecyclerView") || name.contains("ViewPager") ||
            name.contains("DecorView") || name.contains("SurfaceView") || name.contains("TextureView")
    }
}
