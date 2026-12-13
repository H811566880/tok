package io.github.meiyongai.toki.hook

import android.content.res.Resources
import android.view.View
import android.view.ViewGroup

/** Identifies effect containers; exact 48.2.3 scans are strictly structural. */
internal object EffectTagMatcher {
    private val resourceNames = setOf("feed_multi_tag_layout")
    private val textHints = listOf("为你量身定制的滤镜", "CapCut ·", "特效 ·")
    internal const val MAX_COMPONENT_NODES = 512
    internal const val MAX_CELL_NODES = 4096
    internal const val TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID = 0x7f0a2c97

    // VideoFeedMultiTagAssem.contentLayoutId() = 0x7f0d13be. The two renderers
    // share one anonymous FrameLayout. Never claim an isolated child or shared cell.
    internal const val FEED_ROW_PRIMARY = 0x7f0a2c79
    internal const val FEED_ROW_SECONDARY = 0x7f0a2c7a

    private val currentRow = RowIds(FEED_ROW_PRIMARY, FEED_ROW_SECONDARY)
    data class RowIds(val primary: Int, val secondary: Int)
    fun feedRowIds(identity: String?): RowIds? = when (identity) {
        HostSymbols.HOST_4802_IDENTITY, HostSymbols.HOST_4804_IDENTITY -> RowIds(0x7f0a2cf3, 0x7f0a2cf4)
        HostSymbols.HOST_4813_IDENTITY -> RowIds(0x7f0a2ca2, 0x7f0a2ca3)
        HostSymbols.HOST_4821_IDENTITY -> RowIds(0x7f0a2c7b, 0x7f0a2c7c)
        HostSymbols.HOST_4823_IDENTITY -> RowIds(FEED_ROW_PRIMARY, FEED_ROW_SECONDARY)
        else -> null
    }

    fun isFeedRow(view: View, ids: RowIds = currentRow): Boolean = view is android.widget.FrameLayout &&
        view.id == View.NO_ID && view.childCount >= 2 &&
        view.getChildAt(0).id == ids.primary &&
        view.getChildAt(1).id == ids.secondary && view.getChildAt(1) is android.widget.FrameLayout

    internal data class ScanResult(val targets: List<View>, val visitedViews: Int, val truncated: Boolean)

    /** Legacy hosts may use narrow copy hints; exact 48.2.3 code never calls this matcher. */
    fun matches(resourceName: String?, text: CharSequence?, contentDescription: CharSequence?): Boolean =
        (resourceName != null && resourceName in resourceNames) || listOfNotNull(text, contentDescription).any { value ->
            val candidate = value.toString()
            textHints.any { hint -> candidate.contains(hint, ignoreCase = true) }
        }

    /** Structural matcher for pinned container IDs; exact host paths never inspect resource names or copy. */
    fun matches(viewId: Int, exactIds: Set<Int>): Boolean = viewId in exactIds

    fun matches(viewId: Int, resourceName: String?, text: CharSequence?, contentDescription: CharSequence?, exactIds: Set<Int>): Boolean =
        if (exactIds.isNotEmpty()) matches(viewId, exactIds)
        else matches(resourceName, text, contentDescription)

    /** 48.2.3 cell scan is pinned to the verified TagLayout ID; labels and text are irrelevant. */
    fun scan4823Cell(root: View): ScanResult {
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        return scan(root, nodeLimit = MAX_CELL_NODES,
            excludedIds = setOf(layout.caption, layout.description, layout.nickname, layout.nativeTime, layout.author, layout.strip),
            stopAtNestedFeedContainers = true, includeFeedRow = true,
            exactIds = setOf(TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID))
    }

    /** Collect structurally identified containers in a bounded owner subtree. */
    fun scan(
        root: View,
        nodeLimit: Int = MAX_COMPONENT_NODES,
        excludedIds: Set<Int> = emptySet(),
        stopAtNestedFeedContainers: Boolean = false,
        exactIds: Set<Int> = emptySet(),
        includeFeedRow: Boolean = false,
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
            if (includeFeedRow && view !== root && isFeedRow(view)) {
                targets += view
                continue
            }
            val resourceName = if (view.id == View.NO_ID) null else try {
                view.resources.getResourceEntryName(view.id)
            } catch (_: Resources.NotFoundException) {
                null
            }
            val matched = matches(
                view.id, resourceName, (view as? android.widget.TextView)?.text, view.contentDescription, exactIds
            )
            if (matched) {
                targets += view
                continue // Own the complete container; never separately target its children.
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
