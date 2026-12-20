package io.github.meiyongai.toki.hook

import android.view.View
import java.lang.reflect.Modifier

/** DEX-pinned TagLayout owner and field for each supported feed build. */
internal class EffectTagComponentContract internal constructor(
    val ownerType: Class<*>,
    val onViewCreated: java.lang.reflect.Method,
    private val containerField: java.lang.reflect.Field,
    val expectedId: Int,
) {
    internal constructor(ownerType: Class<*>, onViewCreated: java.lang.reflect.Method, containerField: java.lang.reflect.Field) :
        this(ownerType, onViewCreated, containerField, ID_4823)

    /** Return only the DEX-owned TagLayout parent in this exact component callback root. */
    fun target(owner: Any, callbackRoot: View): View? {
        if (!ownerType.isInstance(owner)) return null
        val container = runCatching { containerField.get(owner) as? View }.getOrNull() ?: return null
        if (!ownerType.isInstance(owner)) return null
        val container = runCatching { containerField.get(owner) as? View }.getOrNull() ?: return null
        if (container.javaClass.name != CONTAINER_TYPE || container.id != expectedId) return null
        var current: View? = container
        while (current != null) {
            if (current === callbackRoot) return container
            current = current.parent as? View
        }
        return null
    }

    companion object {
        const val OWNER = "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.tag.FeedSocialTextViewTagAssem"
        const val FIELD_4823 = "LLJZIJLIL"
        const val FIELD_4833 = "LLLFFI"
        const val CONTAINER_TYPE = "com.ss.android.ugc.aweme.base.ui.TagLayout"
        const val ID_4823 = 0x7f0a2c97
        const val ID_4833 = 0x7f0a2c40

        fun fieldFor(identity: String?): String? = when (identity) {
            HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY -> FIELD_4823
            HostSymbols.HOST_4833_IDENTITY -> FIELD_4833
            else -> null
        }
        fun idFor(identity: String?): Int? = when (identity) {
            HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY -> ID_4823
            HostSymbols.HOST_4833_IDENTITY -> ID_4833
            else -> null
        }
        fun resolve(loader: ClassLoader, identity: String): EffectTagComponentContract {
            val fieldName = checkNotNull(fieldFor(identity)) { "Unsupported effect-label build: $identity" }
            val expectedId = checkNotNull(idFor(identity))
            val owner = loader.loadClass(OWNER)
            val created = owner.getDeclaredMethod("onViewCreated", View::class.java).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            val field = owner.getDeclaredField(fieldName).apply {
                check(!Modifier.isStatic(modifiers))
                check(View::class.java.isAssignableFrom(type) && type.name == CONTAINER_TYPE)
                isAccessible = true
            }
            return EffectTagComponentContract(owner, created, field, expectedId)
        }
    }
}
