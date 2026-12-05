package io.github.meiyongai.toki.hook

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.ref.WeakReference

/** Per-bind, late-read region witness. It never owns or mutates host models. */
internal class ProfilePageRegion private constructor(
    private val params: Class<*>,
    private val aweme: Class<*>,
) {
    private val getAweme: Method = params.getMethod("getAweme").apply { isAccessible = true }
    private val getAid: Method = aweme.getMethod("getAid").apply { isAccessible = true }
    private val getAuthor: Method = aweme.getMethod("getAuthor").apply { isAccessible = true }
    private val getUid: Method = getAuthor.returnType.getMethod("getUid").apply { isAccessible = true }
    private val getRegion: Method = getAuthor.returnType.getMethod("getRegion").apply { isAccessible = true }
    private val workRegion = CurrentWorkRegion.create(aweme)
    internal inner class Binding internal constructor(
        item: Any?, value: Any, creator: Any, private val aid: String, private val uid: String,
    ) {
        private val itemRef = item?.let(::WeakReference)
        private val valueRef = WeakReference(value)
        private val creatorRef = WeakReference(creator)
        private var revoked = false

        /** Identity changes revoke permanently; region absence/format errors are transient. */
        @Synchronized
        fun read(supplement: ((Any, String) -> String?)? = null): String? {
            if (revoked) return null
            val value = valueRef.get() ?: return revoke()
            val creator = creatorRef.get() ?: return revoke()
            val item = if (itemRef == null) null else itemRef.get() ?: return revoke()
            val before = identity(item, value, creator) ?: return revoke()
            if (before.first != aid || before.second != uid) return revoke()
            val direct = try { getRegion.invoke(creator) as? String } catch (_: Throwable) { return null }
            val afterDirect = identity(item, value, creator) ?: return revoke()
            if (afterDirect != before || afterDirect.first != aid || afterDirect.second != uid) return revoke()
            val candidate = if (direct.isNullOrBlank()) runCatching { supplement?.invoke(value, uid) }.getOrNull() else direct
            val after = identity(item, value, creator) ?: return revoke()
            if (after != before || after.first != aid || after.second != uid) return revoke()
            return candidate?.takeIf { ISO2.matches(it.trim()) }
        }

        /** Source-aware publication read; the legacy author-only read() contract stays unchanged. */
        @Synchronized
        fun readPublication(supplement: ((Any, String) -> String?)? = null): CurrentWorkRegion.Selection? {
            if (revoked) return null
            val value = valueRef.get() ?: return revokePublication()
            val creator = creatorRef.get() ?: return revokePublication()
            val item = if (itemRef == null) null else itemRef.get() ?: return revokePublication()
            val before = identity(item, value, creator) ?: return revokePublication()
            if (before.first != aid || before.second != uid) return revokePublication()
            val direct = try { getRegion.invoke(creator) as? String } catch (_: Throwable) { return null }
            val afterDirect = identity(item, value, creator) ?: return revokePublication()
            if (afterDirect != before) return revokePublication()
            // A nonblank existing author value always owns this path, even if malformed.
            val candidate = if (!direct.isNullOrBlank()) CurrentWorkRegion.author(direct) else {
                val supplemental = runCatching { supplement?.invoke(value, uid) }.getOrNull()
                val afterSupplement = identity(item, value, creator) ?: return revokePublication()
                if (afterSupplement != before) return revokePublication()
                CurrentWorkRegion.author(supplemental) ?: workRegion?.read(value)
            }
            val after = identity(item, value, creator) ?: return revokePublication()
            if (after != before || after.first != aid || after.second != uid) return revokePublication()
            return candidate
        }

        private fun revokePublication(): CurrentWorkRegion.Selection? { revoked = true; return null }

        private fun revoke(): String? { revoked = true; return null }
    }

    private fun identity(item: Any?, value: Any, creator: Any): Pair<String, String>? = runCatching {
        if (!aweme.isInstance(value)) return null
        if (item != null && (!params.isInstance(item) || getAweme.invoke(item) !== value)) return null
        val currentAid = getAid.invoke(value) as? String ?: return null
        val currentAuthor = getAuthor.invoke(value) ?: return null
        if (currentAuthor !== creator) return null
        val currentUid = getUid.invoke(creator) as? String ?: return null
        if (currentAid.isBlank() || currentUid.isBlank()) return null
        currentAid to currentUid
    }.getOrNull()

    fun capture(item: Any?, value: Any?): Binding? {
        if (value == null || !aweme.isInstance(value)) return null
        if (item != null && (!params.isInstance(item) || runCatching { getAweme.invoke(item) !== value }.getOrDefault(true))) return null
        return runCatching {
            val aid = getAid.invoke(value) as? String ?: return null
            val creator = getAuthor.invoke(value) ?: return null
            val uid = getUid.invoke(creator) as? String ?: return null
            if (aid.isBlank() || uid.isBlank()) return null
            Binding(item, value, creator, aid, uid)
        }.getOrNull()
    }

    companion object {
        private val ISO2 = Regex("^[A-Za-z]{2}$")

        private fun exact(owner: Class<*>, name: String, result: Class<*>): Method? = runCatching {
            owner.getMethod(name).also {
                check(it.returnType == result)
                check(!Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && !Modifier.isNative(it.modifiers))
            }
        }.getOrNull()

        fun create(params: Class<*>, aweme: Class<*>): ProfilePageRegion? = runCatching {
            val model = exact(params, "getAweme", aweme) ?: return null
            val aid = exact(aweme, "getAid", String::class.java) ?: return null
            val author = runCatching { aweme.getMethod("getAuthor") }.getOrNull()
                ?.takeIf { !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && !Modifier.isNative(it.modifiers) }
                ?: return null
            val creatorType = author.returnType
            if (creatorType == Void.TYPE || creatorType.isPrimitive) return null
            val uid = exact(creatorType, "getUid", String::class.java) ?: return null
            val region = exact(creatorType, "getRegion", String::class.java) ?: return null
            listOf(model, aid, author, uid, region).forEach { it.isAccessible = true }
            ProfilePageRegion(params, aweme)
        }.getOrNull()
    }
}
