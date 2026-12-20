package io.github.meiyongai.toki.hook

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.reflect.Modifier

/** Exact 48.2.3 VideoTag.EFFECT renderer and its label view, from the pinned host DEX. */
internal class EffectVideoTagContract private constructor(
    val ownerType: Class<*>,
    val renderMethod: java.lang.reflect.Method,
    private val labelField: java.lang.reflect.Field,
    private val containerField: java.lang.reflect.Field?,
    private val awemeType: Class<*>,
    private val detailPageVideoTag: java.lang.reflect.Method,
    private val effectTag: Any,
    val feedRenderMethod: java.lang.reflect.Method?,
) {
    fun label(owner: Any): TextView? {
        if (!ownerType.isInstance(owner)) return null
        return runCatching { labelField.get(owner) as? TextView }.getOrNull()
    }

    /** DEX: the detail renderer's LLJLLL field is its enclosing effect-label FrameLayout. */
    fun container(owner: Any): ViewGroup? {
        if (!ownerType.isInstance(owner)) return null
        return runCatching { containerField?.get(owner) as? ViewGroup }.getOrNull()
            ?: label(owner)?.parent as? ViewGroup
    }

    fun isEffect(aweme: Any): Boolean {
        if (!awemeType.isInstance(aweme)) return false
        return runCatching { detailPageVideoTag.invoke(aweme) === effectTag }.getOrDefault(false)
    }

    companion object {
        const val OWNER = "LX.0NDD"
        const val BASE_OWNER = "LX.0NCY"
        const val LABEL_FIELD = "LLJLLIL"
        const val CONTAINER_FIELD = "LLJLLL"
        const val RENDER_METHOD = "v6"
        const val OWNER_4833 = "LX.1D2r"
        const val BASE_OWNER_4833 = "LX.1D2y"
        const val LABEL_FIELD_4833 = "LLL"
        const val RENDER_METHOD_4833 = "K6"
        const val FEED_OWNER_4833 = "LX.0UFq"
        const val FEED_RENDER_METHOD_4833 = "LJFF"

        /** Resolve only the complete pinned renderer ABI; callers isolate failures to this feature. */
        fun resolve(loader: ClassLoader, identity: String): EffectVideoTagContract {
            val exact4833 = HostSymbols.is4833(identity)
            require(exact4833 || HostSymbols.is482x(identity))
            val owner = loader.loadClass(if (exact4833) OWNER_4833 else OWNER)
            val base = loader.loadClass(if (exact4833) BASE_OWNER_4833 else BASE_OWNER)
            check(base.isAssignableFrom(owner))
            val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
            val renderName = if (exact4833) RENDER_METHOD_4833 else RENDER_METHOD
            val render = owner.declaredMethods.single { method ->
                method.name == renderName && method.parameterTypes.contentEquals(
                    arrayOf(
                        aweme,
                        Int::class.javaPrimitiveType!!,
                        Boolean::class.javaPrimitiveType!!,
                        Bundle::class.java,
                    )
                )
            }.apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                isAccessible = true
            }
            val labelName = if (exact4833) LABEL_FIELD_4833 else LABEL_FIELD
            val label = base.declaredFields.single { it.name == labelName }.apply {
                check(!Modifier.isStatic(modifiers))
                check(type.name == "com.bytedance.tux.input.TuxTextView" && TextView::class.java.isAssignableFrom(type))
                isAccessible = true
            }
            val container = if (exact4833) null else base.declaredFields.single { it.name == CONTAINER_FIELD }.apply {
                check(!Modifier.isStatic(modifiers) && View::class.java.isAssignableFrom(type))
                isAccessible = true
            }
            val videoTag = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoTag")
            val effect = videoTag.getDeclaredField("EFFECT").apply {
                check(Modifier.isStatic(modifiers) && type == videoTag)
                isAccessible = true
            }.get(null) ?: error("VideoTag.EFFECT is null")
            val tagGetter = aweme.getMethod("getDetailPageVideoTag").apply {
                check(parameterCount == 0 && returnType == videoTag && !Modifier.isStatic(modifiers))
            }
            val feedOwner = if (exact4833) loader.loadClass(FEED_OWNER_4833) else null
            val feed = if (feedOwner != null) feedOwner.getDeclaredMethod(
                FEED_RENDER_METHOD_4833, aweme, View::class.java, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ).apply {
                check(returnType == Void.TYPE && Modifier.isStatic(modifiers))
                isAccessible = true
            } else null
            return EffectVideoTagContract(owner, render, label, container, aweme, tagGetter, effect, feed)
        }
    }
}
