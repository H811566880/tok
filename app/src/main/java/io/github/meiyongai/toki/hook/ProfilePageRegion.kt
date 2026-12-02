package io.github.meiyongai.toki.hook

import android.view.View
import java.lang.ref.WeakReference

/** Read-only 48.0.2 same-page fallback. No UID cache or account/network lookup. */
internal class ProfilePageRegion private constructor(private val params: Class<*>, private val user: Class<*>, private val other: Class<*>, private val mine: Class<*>) {
    // Diagnostic run 46821867214: newBuilder transfers fragment and the exact base;
    // other.getUser reads I18nAbsProfileFragmentV2.LLJJL, also written by mine.o7.
    private val fragment = params.getField("fragment")
    private val base = params.getField("baseFeedPageParams")
    private val event = params.getMethod("getEventType")
    private val model = params.getMethod("getAweme")
    private val pageEvent = base.type.getField("eventType")
    private val pageParam = base.type.getMethod("getParam")
    private val pageUid = pageParam.returnType.getMethod("getUid")
    private val uid = user.getMethod("getUid")
    private val region = user.getMethod("getRegion")
    private val parent = fragment.type.getMethod("getParentFragment")
    private val view = fragment.type.getMethod("getView")
    private val lifecycle = fragment.type.getMethod("getViewLifecycleOwner")
    private val added = fragment.type.getMethod("isAdded")
    private val hidden = fragment.type.getMethod("isHidden")
    private val removing = fragment.type.getMethod("isRemoving")
    private val getUser = other.getMethod("getUser")
    private val ownUser = mine.superclass.getDeclaredField("LLJJL").apply { check(type == user); isAccessible = true }
    private val author = model.returnType.getMethod("getAuthor")
    private val aid = model.returnType.getMethod("getAid")
    inner class Binding(item: Any, value: Any, creator: Any, page: Any, pageBase: Any, pageArgs: Any, pageView: View, owner: Any, val videoId: String, val authorUid: String) {
        val item = WeakReference(item); val value = WeakReference(value); val creator = WeakReference(creator)
        val page = WeakReference(page); val base = WeakReference(pageBase); val args = WeakReference(pageArgs)
        val pageView = WeakReference(pageView); val owner = WeakReference(owner)
        fun read(root: View?): String? = runCatching { readBinding(this, root) }.getOrNull()
    }
    private fun page(item: Any): Any? {
        var current = fragment.get(item)
        repeat(8) {
            val candidate = current ?: return null
            if (other.isInstance(candidate) || mine.isInstance(candidate)) return candidate
            current = parent.invoke(candidate)
        }
        return null
    }
    private fun loaded(page: Any): Any? = if (other.isInstance(page)) getUser.invoke(page) else ownUser.get(page)
    private fun supported(item: Any, b: Any): Boolean = (event.invoke(item) as? String) in EVENTS && pageEvent.get(b) == event.invoke(item)
    fun capture(item: Any?, value: Any?, creator: Any?): Binding? = runCatching {
        if (item == null || !params.isInstance(item) || value == null || creator == null || !user.isInstance(creator)) return@runCatching null
        if (!(region.invoke(creator) as? String).isNullOrBlank() || model.invoke(item) !== value || author.invoke(value) !== creator) return@runCatching null
        val b = base.get(item) ?: return@runCatching null
        if (!supported(item, b)) return@runCatching null
        val args = pageParam.invoke(b) ?: return@runCatching null
        val p = page(item) ?: return@runCatching null
        val v = view.invoke(p) as? View ?: return@runCatching null
        val life = lifecycle.invoke(p) ?: return@runCatching null
        val id = aid.invoke(value) as? String ?: return@runCatching null
        val authorId = uid.invoke(creator) as? String ?: return@runCatching null
        if (id.isBlank() || authorId.isBlank()) return@runCatching null
        Binding(item, value, creator, p, b, args, v, life, id, authorId)
    }.getOrNull()
    private fun readBinding(binding: Binding, root: View?): String? {
        val item = binding.item.get() ?: return null
        val value = binding.value.get() ?: return null
        val creator = binding.creator.get() ?: return null
        val p = binding.page.get() ?: return null
        val b = binding.base.get() ?: return null
        val args = binding.args.get() ?: return null
        val v = binding.pageView.get() ?: return null
        if (root == null || !v.isAttachedToWindow || !v.isShown || generateSequence(root) { it.parent as? View }.none { it === v }) return null
        if (view.invoke(p) !== v || lifecycle.invoke(p) !== binding.owner.get() || added.invoke(p) != true || hidden.invoke(p) != false || removing.invoke(p) != false) return null
        if (page(item) !== p || base.get(item) !== b || pageParam.invoke(b) !== args || !supported(item, b)) return null
        if (model.invoke(item) !== value || author.invoke(value) !== creator || aid.invoke(value) != binding.videoId || uid.invoke(creator) != binding.authorUid) return null
        if (!(region.invoke(creator) as? String).isNullOrBlank()) return null
        val loaded = loaded(p)?.takeIf(user::isInstance) ?: return null
        if (uid.invoke(loaded) != binding.authorUid || pageUid.invoke(args) != binding.authorUid) return null
        return (region.invoke(loaded) as? String)?.trim()?.takeIf { it.matches(Regex("^[A-Za-z]{2}$")) }
    }
    companion object {
        private val EVENTS = setOf("personal_homepage", "others_homepage")
        fun create(loader: ClassLoader): ProfilePageRegion? = runCatching {
            ProfilePageRegion(loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"),
                loader.loadClass("com.ss.android.ugc.aweme.profile.model.User"),
                loader.loadClass("com.ss.android.ugc.profile.business.profile.ui.v2.I18nUserProfileFragment"),
                loader.loadClass("com.ss.android.ugc.profile.business.profile.ui.v2.I18nMyProfileFragment"))
        }.getOrNull()
    }
}
