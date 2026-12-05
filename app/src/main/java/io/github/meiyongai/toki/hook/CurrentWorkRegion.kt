package io.github.meiyongai.toki.hook

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Locale

/** Optional current-work field reader. It stores ABI only, never a model or a region value. */
internal class CurrentWorkRegion private constructor(private val aweme: Class<*>, private val getter: Method) {
    internal data class Selection(val code: String, val workRegion: Boolean = false)

    fun read(value: Any): Selection? {
        if (!aweme.isInstance(value)) return null
        val raw = runCatching { getter.invoke(value) as? String }.getOrNull() ?: return null
        val trimmed = raw.trim()
        if (!ISO2.matches(trimmed)) return null
        val code = trimmed.uppercase(Locale.ROOT)
        return code.takeIf { it in COUNTRIES }?.let { Selection(it, true) }
    }

    companion object {
        private val ISO2 = Regex("^[A-Za-z]{2}$")
        private val COUNTRIES = Locale.getISOCountries().toSet()
        fun author(raw: String?): Selection? = raw?.takeIf { ISO2.matches(it.trim()) }?.let { Selection(it) }

        /** Missing/new host ABI disables only this optional source, not the established author path. */
        fun create(aweme: Class<*>): CurrentWorkRegion? = runCatching {
            val getter = aweme.getDeclaredMethod("getRegion")
            check(getter.returnType == String::class.java && Modifier.isPublic(getter.modifiers))
            check(!Modifier.isStatic(getter.modifiers) && !Modifier.isAbstract(getter.modifiers) && !Modifier.isNative(getter.modifiers))
            getter.isAccessible = true
            CurrentWorkRegion(aweme, getter)
        }.getOrNull()
    }
}
