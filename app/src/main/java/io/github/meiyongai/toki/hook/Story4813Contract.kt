package io.github.meiyongai.toki.hook

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.lang.ref.WeakReference
import java.util.ArrayDeque

/** Normal immersive fgy -> res/b/f21.xml only; the fgm guide is not this layout. */
internal object Story4813Contract {
    enum class Layout { LEGACY, NORMAL_4813 }

    /** Both the selected layout and its required modern node identities stay fixed until unbind. */
    class Selection internal constructor(val layout: Layout, nodes: List<View> = emptyList()) {
        private val nodes = nodes.map { WeakReference(it) }
        fun matches(root: View): Boolean = when (layout) {
            Layout.LEGACY -> legacy(root)
            Layout.NORMAL_4813 -> normalNodes(root)?.let { current ->
                current.size == nodes.size && current.indices.all { current[it] === nodes[it].get() }
            } == true
        }
    }

    fun select(root: View): Selection? {
        if (legacy(root)) return Selection(Layout.LEGACY)
        val nodes = normalNodes(root) ?: return null
        return Selection(Layout.NORMAL_4813, nodes)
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
}
