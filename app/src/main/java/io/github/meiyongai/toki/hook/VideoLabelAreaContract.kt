package io.github.meiyongai.toki.hook

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap

/** Exact host contract for the isolated video multi-tag content slot. */
internal object VideoLabelAreaContract {
    const val OWNER = "com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagAssem"
    const val SLOT_BASE = "com.bytedance.assem.arch.reused.ReusedUISlotAssem"
    const val HOLDER = "X.0DTE"
    const val LAYOUT_ID = 0x7f0d143b
    const val LABEL_HOLDER_ID = 0x7f0a2cf3
    const val ROUTE_HOLDER_ID = 0x7f0a2cf4
    private const val MAX_NODES = 256
    private val protectedIds = setOf(0x7f0a1af5, 0x7f0a2d20, 0x7f0a89bc, 0x7f0a9592,
        0x7f0a3d7f, 0x7f0a0a09, 0x7f0a1aee)

    internal data class Resolved(
        val owner: Class<*>, val holder: Class<*>, val contentLayoutId: Method,
        val contentView: Method, val viewCreated: Method, val bindObject: Method,
        val bindParams: Method, val unbind: Method, val destroyView: Method, val hostDestroy: Method
    ) {
        /** Return only the dedicated tag holder, never the full slot or common ancestor. */
        fun labelTarget(instance: Any): View? = try {
            if (!owner.isInstance(instance)) return null
            if ((contentLayoutId.invoke(instance) as? Int) != LAYOUT_ID) return null
            val root = contentView.invoke(instance) as? ViewGroup ?: return null
            if (root !is FrameLayout || root is RecyclerView || root is TextView || root.id in protectedIds ||
                root.javaClass.name.endsWith("DecorView")) return null
            // The decoded d_c layout has exactly two direct children: the tag holder and
            // a separate dynamic-route FrameLayout. Requiring both prevents ancestor guesses.
            if (root.childCount != 2) return null
            val labels = root.getChildAt(0)
            val route = root.getChildAt(1)
            if (labels.id != LABEL_HOLDER_ID || !holder.isInstance(labels)) return null
            if (route.id != ROUTE_HOLDER_ID || route !is FrameLayout) return null
            if (root.findViewById<View>(LABEL_HOLDER_ID) !== labels ||
                root.findViewById<View>(ROUTE_HOLDER_ID) !== route) return null
            if (labels.parent !== root || labels === root || labels is RecyclerView || labels is TextView) return null
            if (containsProtectedId(labels)) return null
            labels
        } catch (_: ReflectiveOperationException) { null }
          catch (_: RuntimeException) { null }
          catch (_: LinkageError) { null }

        private fun containsProtectedId(start: View): Boolean {
            val pending = ArrayDeque<View>()
            val visited = Collections.newSetFromMap(IdentityHashMap<View, Boolean>())
            pending.add(start)
            while (pending.isNotEmpty()) {
                if (visited.size >= MAX_NODES) return true
                val view = pending.removeFirst()
                if (!visited.add(view)) continue
                if (view.id in protectedIds) return true
                if (view is ViewGroup) for (i in 0 until view.childCount) pending.add(view.getChildAt(i))
            }
            return false
        }
    }

    fun resolve(loader: ClassLoader): Resolved {
        val owner = loader.loadClass(OWNER)
        val holder = loader.loadClass(HOLDER)
        val base = loader.loadClass(SLOT_BASE)
        fun declared(name: String, vararg args: Class<*>): Method = owner.getDeclaredMethod(name, *args).apply {
            require(Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers)) { "Unexpected host callback visibility" }
            isAccessible = true
        }
        fun void(method: Method) = require(method.returnType == Void.TYPE) { "Unexpected host callback return type" }
        val layout = declared("contentLayoutId")
            require(layout.returnType == Int::class.javaPrimitiveType) {
            "Unexpected video label content layout"
        }
        val content = owner.getMethod("getContentView")
        require(content.declaringClass == base && content.parameterCount == 0 && content.returnType == View::class.java &&
            Modifier.isPublic(content.modifiers) && !Modifier.isStatic(content.modifiers)) { "Unexpected content slot getter" }
        val viewCreated = declared("onViewCreated", View::class.java).also(::void)
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val bindObject = declared("U1", Any::class.java).also(::void)
        val bindParams = declared("Vr", params).also(::void)
        val unbind = declared("unBind").also(::void)
        val destroy = declared("onDestroyView").also(::void)
        val hostDestroy = declared("onHostDestroy").also(::void)
        return Resolved(owner, holder, layout, content, viewCreated, bindObject, bindParams, unbind, destroy, hostDestroy)
    }
}
