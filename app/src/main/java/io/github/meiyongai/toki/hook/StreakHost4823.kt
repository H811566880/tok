package io.github.meiyongai.toki.hook

import android.content.Context
import android.util.SparseArray
import java.lang.reflect.Proxy

/** Only used on the exact 48.2.3 build. Keep each batch bound to its original account. */
internal class StreakHost4823(private val context: Context, private val loader: ClassLoader) {
    private val contacts = StreakContacts(loader)
    private val chats = StreakConversation(loader)
    private val repository = StreakFavorites(loader)
    private val fallback = StreakDefault(loader)
    private fun type(name: String) = loader.loadClass(name)
    private fun Any.call(name: String) = javaClass.getMethod(name).invoke(this)
    fun account() = contacts.account()
    fun friends(uid: String) = contacts.friends(uid)
    fun favorites(uid: String) = repository.read(uid)
    fun defaultSticker(uid: String) = if (account() == uid) fallback.sticker() else null

    private fun template(item: Any): Any? {
        val converter = type("X.0vc7")
        val components = "com.ss.android.ugc.aweme.im.message.template.component."
        return converter.getMethod("LJIILIIL", type("com.ss.android.ugc.aweme.im.common.model.StickerItem"),
            Context::class.java, type(components + "AttachmentComponent"), String::class.java,
            type(components + "BaseHeaderComponent")).invoke(converter.getConstructor().newInstance(), item, context, null, "", null)
    }

    fun send(uid: String, peer: String, sticker: Any, claim: () -> Boolean) {
        if (uid == peer || account() != uid) return
        val client = chats.client(uid) ?: return
        val chat = chats.find(uid, peer) ?: return
        val id = (chat.call("getConversationId") as? String)?.takeIf { it.isNotBlank() } ?: return
        val locator = type("X.0n60").getConstructor(String::class.java).newInstance(id)
        if (locator.call("isValid") != true) return
        val card = template(sticker) ?: return
        val bytes = card.call("encode") ?: return
        val messageType = card.call("getMessageType") as? Int ?: return
        val buffer = type("okio.ByteString")
        val content = type("X.0uPZ").getConstructor(buffer).newInstance(bytes)
        val cache = SparseArray<Any>().apply { put(2004, card) }
        val requestType = type("X.0uOl")
        val request = requestType.getConstructor(type("X.0n61"), Integer.TYPE, type("X.0uPQ"),
            String::class.java, String::class.java, Map::class.java, Map::class.java, buffer, buffer,
            SparseArray::class.java, List::class.java, type("com.bytedance.im.core.proto.ReferenceInfo"), Integer.TYPE)
            .newInstance(locator, messageType, content, "", "", null, null, null, null, cache, null, null, 0)
        val options = type("X.0uR6").getConstructor().newInstance()
        val callback = type("X.0uPT")
        val listener = Proxy.newProxyInstance(loader, arrayOf(callback)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                "toString" -> "StreakListener"
                else -> null
            }
        }
        val sender = client.call("LJFF") ?: return
        val senderType = type("X.0CNh")
        if (!senderType.isInstance(sender) || senderType.getDeclaredField("LIZ").apply { isAccessible = true }.get(sender) !== client) return
        val submit = senderType.getMethod("LJIIJ", requestType, options.javaClass, callback)
        if (chats.client(uid) !== client || account() != uid || !claim()) return
        // Persisted before invocation. A timeout is not proof that the server rejected a message.
        if (chats.client(uid) === client && account() == uid) submit.invoke(sender, request, options, listener)
    }
}
