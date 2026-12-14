package io.github.meiyongai.toki.hook

/** TikTok 48.2.3 only. Resolve an existing private conversation without creating one. */
internal class StreakConversation(val loader: ClassLoader) {
    private fun type(name: String) = loader.loadClass("X.$name")
    private fun Any.read(name: String): Any = checkNotNull(javaClass.getMethod(name).invoke(this))
    private fun Any.member(owner: String, name: String): Any = checkNotNull(
        type(owner).getDeclaredField(name).apply { isAccessible = true }.get(this)
    )

    fun client(account: String): Any? = runCatching {
        val uid = account.toLongOrNull() ?: return null
        if (uid <= 0 || uid.toString() != account) return null
        val biz = type("0BpA")
        val social = biz.getField("TIKTOK_SOCIAL_IM").get(null)
        val provider = checkNotNull(type("0BqM").getMethod("LIZ", biz).invoke(null, social))
        val sdk = provider.read("LJ").read("LJIIIZ")
        val proxy = sdk.member("0C4x", "LIZ")
        val manager = proxy.member("0uRV", "LJFF")
        synchronized(manager.member("0uRa", "LJI")) {
            val bound = manager.member("0uRa", "LJII")
            check(bound.javaClass == type("0uPw"))
            check(bound.read("getUid") == uid && bound.read("isLogin") == true)
            bound
        }
    }.getOrNull()

    fun find(account: String, peer: String): Any? = runCatching {
        val uid = account.toLongOrNull() ?: return null
        val target = peer.toLongOrNull() ?: return null
        if (target <= 0 || target == uid || target.toString() != peer) return null
        val bound = client(account) ?: return null
        val conversations = bound.read("LJIJ").read("LIZLLL")
        val local = conversations.read("LJJJJZI") as Map<*, *>
        val model = loader.loadClass("com.bytedance.im.core.conversation.core.model.Conversation")
        val match = local.values.toList().singleOrNull { item ->
            if (item == null || !model.isInstance(item)) return@singleOrNull false
            if (item.read("isSingleChat") != true || item.read("isGroupChat") != false ||
                item.read("isThread") != false || item.read("isTemp") != false) return@singleOrNull false
            val members = item.javaClass.getMethod("getMemberIds").invoke(item) as? List<*>
                ?: return@singleOrNull false
            members.size == 2 && uid in members && target in members
        } ?: return null
        val id = match.read("getConversationId") as String
        if (id.isBlank() || local[id] !== match || client(account) !== bound) return null
        match
    }.getOrNull()
}
