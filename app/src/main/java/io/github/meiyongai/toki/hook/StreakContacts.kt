package io.github.meiyongai.toki.hook

/** 48.2.3 only. Resolve methods on public API types, never on private proxy implementations. */
internal class StreakContacts(val loader: ClassLoader) {
    private fun api(name: String) = loader.loadClass("com.ss.android.ugc.aweme.$name")

    private val userService by lazy { loader.loadClass("X.03j7").getMethod("LJFF") }
    private val loggedIn by lazy { api("IAccountUserService").getMethod("isLogin") }
    private val currentId by lazy { api("IAccountUserService").getMethod("getCurUserId") }

    fun account(): String? = runCatching {
        val service = userService.invoke(null) ?: return null
        if (loggedIn.invoke(service) != true) return null
        validId(currentId.invoke(service))
    }.getOrNull()

    private fun validId(value: Any?): String? = (value as? String)?.takeIf {
        it.isNotEmpty() && it.first() != '0' && it.all { digit -> digit in '0'..'9' } && it.toLongOrNull() != null
    }

    /** Same local IM service chain used by LiveHostUser.getAllFriends in classes6.dex. */
    fun friends(account: String): Map<String, String> = runCatching {
        if (this.account() != account) return emptyMap()
        val im = loader.loadClass("X.0BOC").getMethod("LIZ").invoke(null) ?: return emptyMap()
        val contacts = api("im.service.IIMService").getMethod("getImUserService").invoke(im) ?: return emptyMap()
        val users = loader.loadClass("X.0GN0").getMethod("getAllFriends").invoke(contacts) as? List<*>
            ?: return emptyMap()
        val type = api("im.contacts.api.model.IMUser")
        val uid = type.getMethod("getUid")
        val invalid = type.getMethod("isInvalidUser", String::class.java)
        val follow = type.getMethod("getFollowStatus")
        val blocked = listOf("isBlock", "isBlocked", "isDeleted").map { type.getMethod(it) }
        val nickname = type.getMethod("getNickName")
        val handle = type.getMethod("getUniqueId")
        val result = linkedMapOf<String, String>()
        val seen = hashSetOf<String>()
        for (user in users.toList()) {
            if (!type.isInstance(user)) continue
            val peer = validId(uid.invoke(user)) ?: continue
            if (peer == account || invalid.invoke(null, peer) != false) continue
            if (!seen.add(peer)) {
                result.remove(peer)
                continue
            }
            if (follow.invoke(user) != 2 || blocked.any { it.invoke(user) != false }) continue
            val label = sequenceOf(nickname.invoke(user), handle.invoke(user)).filterIsInstance<String>()
                .map { it.filterNot(Char::isISOControl).trim().take(100) }.firstOrNull { it.isNotBlank() }
            result[peer] = label ?: peer
        }
        if (this.account() == account) result.toMap() else emptyMap()
    }.getOrDefault(emptyMap())
}
