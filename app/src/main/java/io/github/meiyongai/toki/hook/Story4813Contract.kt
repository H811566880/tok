package io.github.meiyongai.toki.hook

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.lang.ref.WeakReference
import java.util.ArrayDeque

/** Exact, pinned Story top-area contracts for legacy, TikTok 48.1.3, and 48.2.3 layouts. */
internal object Story4813Contract {
    enum class Layout { LEGACY, NORMAL_4813, NORMAL_4823 }

    /** Both the selected layout and its required modern node identities stay fixed until unbind. */
    class Selection internal constructor(val layout: Layout, nodes: List<View> = emptyList()) {
        private val nodes = nodes.map { WeakReference(it) }
        fun matches(root: View): Boolean = when (layout) {
            Layout.LEGACY -> legacy(root)
            Layout.NORMAL_4813 -> normalNodes(root)?.let { current ->
                current.size == nodes.size && current.indices.all { current[it] === nodes[it].get() }
            } == true
            Layout.NORMAL_4823 -> normal4823Nodes(root)?.let { current ->
                current.size == nodes.size && current.indices.all { current[it] === nodes[it].get() }
            } == true
        }
    }

    /** Exact 48.2.3 DEX/XML identity; enabled only for the pinned 48.2.3 host. */
    data class StoryNode(val id: Int, val entry: String, val parent: Int, val kind: Kind,
                         val orientation: Int? = null)
    val anchors4823: List<StoryNode> = java.util.Collections.unmodifiableList(listOf(
        StoryNode(0x7f0a3cf1, "mxt", -1, Kind.CONSTRAINT),
        StoryNode(0x7f0a2ea9, "k_0", 0, Kind.FRAME),
        StoryNode(0x7f0a161b, "fo4", 0, Kind.CONSTRAINT),
        StoryNode(0x7f0a45f8, "oma", 2, Kind.FRAME),
        StoryNode(0x7f0a14e0, "ffl", 2, Kind.LINEAR, LinearLayout.VERTICAL),
        StoryNode(0x7f0a2f1e, "kc6", 4, Kind.FRAME),
        StoryNode(0x7f0a6fff, "wh4", 4, Kind.LINEAR, LinearLayout.HORIZONTAL),
        StoryNode(0x7f0a7000, "wh5", 4, Kind.FRAME),
        StoryNode(0x7f0a6f21, "wb4", 2, Kind.FRAME),
        StoryNode(0x7f0a6ee4, "w_g", 2, Kind.FRAME),
        StoryNode(0x7f0a6ee5, "w_h", 2, Kind.FRAME),
        StoryNode(0x7f0a6ed4, "w_1", 2, Kind.FRAME),
        StoryNode(0x7f0a2eae, "k_5", 11, Kind.FRAME),
        StoryNode(0x7f0a2ae4, "jjx", 0, Kind.FRAME)
    ))

    fun select(root: View, allow4823: Boolean = false): Selection? {
        if (legacy(root)) return Selection(Layout.LEGACY)
        val nodes4813 = normalNodes(root)
        if (nodes4813 != null) return Selection(Layout.NORMAL_4813, nodes4813)
        if (!allow4823) return null
        val nodes4823 = normal4823Nodes(root) ?: return null
        return Selection(Layout.NORMAL_4823, nodes4823)
    }

    // Keep the accepted legacy tuple and descendant semantics unchanged.
    private fun legacy(root: View) = root.id == 0x7f0a3d87 &&
        root.findViewById<View>(0x7f0a2f35)?.let { it !== root } == true &&
        root.findViewById<View>(0x7f0a1553)?.let { it !== root } == true

    enum class Kind { CONSTRAINT, FRAME, LINEAR }
    data class Anchor(val id: Int, val entry: String, val parent: Int, val kind: Kind, val orientation: Int? = null)
    const val ROOT_ID = 0x7f0a3d23
    const val HOST_PACKAGE = "com.zhiliaoapp.musically"
    const val CONSTRAINT_TYPE = "androidx.constraintlayout.widget.ConstraintLayout"
    // Read-only production descriptor consumed by selection and independently checked against the APK.
    // parent is the direct-parent index in this list; root alone has -1.
    val anchors: List<Anchor> = java.util.Collections.unmodifiableList(listOf(
        Anchor(0x7f0a3d23, "lln", -1, Kind.CONSTRAINT),
        Anchor(0x7f0a2ed3, "ixm", 0, Kind.FRAME),
        Anchor(0x7f0a1636, "ebb", 0, Kind.CONSTRAINT),
        Anchor(0x7f0a4638, "nah", 2, Kind.FRAME),
        Anchor(0x7f0a14f3, "e3l", 2, Kind.LINEAR, LinearLayout.VERTICAL),
        Anchor(0x7f0a2f4b, "j0v", 4, Kind.FRAME),
        Anchor(0x7f0a7039, "v66", 4, Kind.LINEAR, LinearLayout.HORIZONTAL),
        Anchor(0x7f0a703a, "v67", 4, Kind.FRAME),
        Anchor(0x7f0a6f57, "v02", 2, Kind.FRAME),
        Anchor(0x7f0a6f1a, "uye", 2, Kind.FRAME),
        Anchor(0x7f0a6f1b, "uyf", 2, Kind.FRAME),
        Anchor(0x7f0a6f0a, "uxz", 2, Kind.FRAME),
        Anchor(0x7f0a2ed8, "ixr", 2, Kind.FRAME),
        Anchor(0x7f0a2b0e, "i8j", 0, Kind.FRAME)
    ))
    private val indices = anchors.mapIndexed { index, node -> node.id to index }.toMap()

    private fun resource(view: View, node: Anchor): Boolean {
        val resources = view.resources
        return resources.getResourcePackageName(node.id) == HOST_PACKAGE &&
            resources.getResourceTypeName(node.id) == "id" &&
            resources.getResourceEntryName(node.id) == node.entry &&
            resources.getResourceName(node.id) == "$HOST_PACKAGE:id/${node.entry}"
    }
    private fun type(view: View, kind: Kind): Boolean = when (kind) {
        Kind.FRAME -> view.javaClass == FrameLayout::class.java
        Kind.LINEAR -> view.javaClass == LinearLayout::class.java
        // Host-only AndroidX dependency: validate the real runtime class, never substitute ViewGroup.
        Kind.CONSTRAINT -> view is ViewGroup && Class.forName(
            CONSTRAINT_TYPE, false, view.javaClass.classLoader).isInstance(view)
    }
    private fun normalNodes(root: View): List<View>? = runCatching {
        if (root.id != ROOT_ID) return@runCatching null
        val found = arrayOfNulls<View>(anchors.size)
        val queue = ArrayDeque<View>()
        queue.add(root)
        while (!queue.isEmpty()) {
            val view = queue.removeFirst()
            val index = indices[view.id]
            if (index != null) {
                if (found[index] != null) return@runCatching null // includes decoys anywhere below a slot
                val node = anchors[index]
                if (!resource(view, node) || !type(view, node.kind)) return@runCatching null
                if (node.orientation != null && (view as LinearLayout).orientation != node.orientation) return@runCatching null
                found[index] = view
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
        }
        val nodes = found.map { it ?: return@runCatching null }
        if (nodes[0] !== root) return@runCatching null
        if (anchors.indices.drop(1).any { nodes[it].parent !== nodes[anchors[it].parent] }) return@runCatching null
        nodes
    }.getOrNull()

    private fun normal4823Nodes(root: View): List<View>? = runCatching {
        if (root.id != anchors4823.first().id) return@runCatching null
        val ids = anchors4823.mapIndexed { index, node -> node.id to index }.toMap()
        val found = arrayOfNulls<View>(anchors4823.size)
        val queue = ArrayDeque<View>()
        queue.add(root)
        while (!queue.isEmpty()) {
            val view = queue.removeFirst()
            val index = ids[view.id]
            if (index != null) {
                if (found[index] != null) return@runCatching null
                val node = anchors4823[index]
                if (!resource(view, node) || !type(view, node.kind)) return@runCatching null
                if (node.orientation != null && (view as LinearLayout).orientation != node.orientation) return@runCatching null
                found[index] = view
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
        }
        val nodes = found.map { it ?: return@runCatching null }
        if (nodes[0] !== root) return@runCatching null
        if (anchors4823.indices.drop(1).any { nodes[it].parent !== nodes[anchors4823[it].parent] }) return@runCatching null
        nodes
    }.getOrNull()

    private fun resource(view: View, node: StoryNode): Boolean {
        val resources = view.resources
        return resources.getResourcePackageName(node.id) == HOST_PACKAGE &&
            resources.getResourceTypeName(node.id) == "id" &&
            resources.getResourceEntryName(node.id) == node.entry &&
            resources.getResourceName(node.id) == "$HOST_PACKAGE:id/${node.entry}"
    }
}
