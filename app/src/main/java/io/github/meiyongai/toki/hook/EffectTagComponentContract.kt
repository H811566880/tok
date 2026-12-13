package io.github.meiyongai.toki.hook

import android.view.View
import java.lang.reflect.Modifier

/** Exact 48.2.3 DEX owner for the whole effect/filter TagLayout container. */
internal class EffectTagComponentContract internal constructor(
    val ownerType: Class<*>,
    val onViewCreated: java.lang.reflect.Method,
    private val containerField: java.lang.reflect.Field,
) {
    /** Return only the DEX-owned container for this component instance, never a text match. */
    fun target(owner: Any, callbackRoot: View): View? {
        if (!ownerType.isInstance(owner)) return null
        val container = runCatching { containerField.get(owner) as? View }.getOrNull() ?: return null
        if (container.id != EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID) return null
        var current: View? = container
        while (current != null) {
            if (current === callbackRoot) return container
            current = current.parent as? View
        }
        return null
    }

    companion object {
        const val OWNER = "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.tag.FeedSocialTextViewTagAssem"
        const val FIELD = "LLJZIJLIL"
        const val CONTAINER_TYPE = "com.ss.android.ugc.aweme.base.ui.TagLayout"

        /** Resolve only the pinned owner/field/lifecycle ABI; any drift disables this narrow hook. */
        fun resolve(loader: ClassLoader): EffectTagComponentContract {
            val owner = loader.loadClass(OWNER)
            val created = owner.getDeclaredMethod("onViewCreated", View::class.java).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            val field = owner.getDeclaredField(FIELD).apply {
                check(!Modifier.isStatic(modifiers))
                check(View::class.java.isAssignableFrom(type) && type.name == CONTAINER_TYPE)
                isAccessible = true
            }
            return EffectTagComponentContract(owner, created, field)
        }
    }
}
