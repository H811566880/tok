package io.github.meiyongai.toki.hook.streak

import android.content.Context
import android.os.Looper
import android.util.AtomicFile
import android.util.Base64
import android.util.SparseArray
import io.github.meiyongai.toki.model.streak.StreakBatchCoordinator
import java.io.*
import java.lang.reflect.*
import java.nio.channels.FileChannel
import java.nio.file.*
import java.security.MessageDigest
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean

/** Exact 48.0.2 reflection adapter. No host bytecode or global send resolver is queued. */
class StreakHostPorts private constructor() {
    data class Favorite(val id: String, val payload: String, val label: String)
    class Binding internal constructor(private val tracker: Tracker, val session: StreakRuntime.Session,
        private val graph: Graph) : AutoCloseable {
        private val invalid = AtomicBoolean()
        private val listeners = LinkedHashSet<() -> Unit>()
        val ports: StreakRuntime.HostPorts = Ports(this)
        internal fun live() = !invalid.get()
        internal fun current(): Boolean = tracker.current(this)
        internal fun r() = tracker.r
        internal fun app() = tracker.app
        internal fun gate() = tracker.gate
        internal fun graph() = graph
        fun onInvalidated(listener: () -> Unit): AutoCloseable {
            val now = synchronized(listeners) { if (live()) { listeners.add(listener); false } else true }
            if (now) listener()
            return AutoCloseable { synchronized(listeners) { listeners.remove(listener) } }
        }
        internal fun invalidate() {
            if (!invalid.compareAndSet(false, true)) return
            val copy = synchronized(listeners) { listeners.toList().also { listeners.clear() } }
            copy.forEach { try { it() } catch (_: Exception) { } }
        }
        override fun close() { synchronized(tracker.gate) { invalidate(); tracker.bindings.remove(this) } }
        fun favorites(): List<Favorite> {
            worker()
            if (!current()) return emptyList()
            return records(true).map { it.favorite }.takeIf { current() } ?: emptyList()
        }
        internal fun records(load: Boolean): List<Sticker> {
            if (!current()) return emptyList()
            val r = r()
            val repo = r.static("X.0HfW", "LJI") ?: return emptyList()
            if (load) r.invoke(repo, "refreshFavouriteStickers", arrayOf(Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!, String::class.java), false, false, "toki_streak")
            val flow = r.zero(repo, "getFavouriteStickersFlow") ?: return emptyList()
            val state = r.zero(flow, "getValue") ?: return emptyList()
            r.requireType(state, "X.0Hib")
            val items = r.zero(state, "LIZ") as? List<*> ?: return emptyList()
            val service = r.type("X.1SiX").getDeclaredConstructor().newInstance()
            val result = LinkedHashMap<String, Sticker>()
            for (item in items.toList()) {
                if (item == null || !current()) continue
                try {
                    r.requireType(item, "com.ss.android.ugc.aweme.im.common.model.StickerItem")
                    val base = r.field(item, "stickerBase") ?: continue
                    val id = (r.field(base, "id") as? Number)?.toLong()?.takeIf { it > 0 } ?: continue
                    val kind = (r.field(base, "stickerType") as? Number)?.toInt() ?: continue
                    val template = r.invoke(service, "LJIILIIL", arrayOf(r.type("com.ss.android.ugc.aweme.im.common.model.StickerItem"),
                        Context::class.java, r.type("com.ss.android.ugc.aweme.im.message.template.component.AttachmentComponent"),
                        String::class.java, r.type("com.ss.android.ugc.aweme.im.message.template.component.BaseHeaderComponent")),
                        item, app(), null, "", null) ?: continue
                    val bytes = r.zero(template, "encode") ?: continue
                    r.requireType(bytes, "okio.ByteString")
                    val raw = r.zero(bytes, "toByteArray") as? ByteArray ?: continue
                    if (raw.isEmpty() || raw.size > 1048576) continue
                    val messageType = r.zero(template, "getMessageType") as? Int ?: continue
                    val key = "$kind:$id"
                    val payload = "toki-template-v1:$messageType:" + digest(raw)
                    if (result.containsKey(key)) { result.remove(key); continue }
                    val title = try { r.field(base, "title") as? String } catch (_: Exception) { null }
                    val description = try { r.field(item, "description") as? String } catch (_: Exception) { null }
                    val label = sequenceOf(title, description).mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.firstOrNull()?.filter { !it.isISOControl() }?.take(120)?.takeIf(String::isNotBlank) ?: key
                    result[key] = Sticker(Favorite(key, payload, label), template, bytes, messageType)
                } catch (_: ReflectiveOperationException) { }
            }
            return if (current()) Collections.unmodifiableList(result.values.toList()) else emptyList()
        }
    }
    internal data class Sticker(val favorite: Favorite, val template: Any, val bytes: Any, val type: Int)
    internal class Ports(private val b: Binding) : StreakRuntime.HostPorts {
        override fun continueRemainingRecipients() = true
        override fun isCurrent(expected: StreakRuntime.Session): Boolean {
            worker(); return same(expected, b.session) && b.current()
        }
        override fun eligibleRecipients(expected: StreakRuntime.Session): List<StreakBatchCoordinator.Recipient> {
            worker(); if (!isCurrent(expected)) return emptyList()
            return candidates(b).takeIf { isCurrent(expected) } ?: emptyList()
        }
        override fun verifiedSticker(expected: StreakRuntime.Session, id: String, payload: String): Boolean {
            worker(); return isCurrent(expected) && b.records(false).any { it.favorite.id == id && it.favorite.payload == payload } && isCurrent(expected)
        }
        override fun sender(expected: StreakRuntime.Session): StreakRuntime.BoundSender? {
            worker(); return if (isCurrent(expected)) Sender(b) else null
        }
    }
    internal class Sender(private val b: Binding) : StreakRuntime.BoundSender {
        private val cancelled = AtomicBoolean()
        private val attempted = HashSet<String>()
        override fun owner() = b.session
        override fun cancelUnsubmitted() { cancelled.set(true) }
        override fun submitIfCurrent(request: StreakBatchCoordinator.Request, payload: String,
            permit: StreakRuntime.Submission): StreakBatchCoordinator.Outcome {
            worker()
            val unknown = StreakBatchCoordinator.Outcome.UNKNOWN
            if (cancelled.get() || request.account != b.session.account || request.epoch != b.session.epoch || !b.current()) return unknown
            val sticker = b.records(false).singleOrNull { it.favorite.id == request.sticker && it.favorite.payload == payload } ?: return unknown
            if (candidates(b).none { it.peer == request.peer && it.conversation == request.conversation }) return unknown
            val r = b.r()
            val locator = r.type("X.0mTq").getDeclaredConstructor(String::class.java).newInstance(request.conversation)
            if (r.zero(locator, "isValid") != true) return unknown
            val content = r.type("X.0pLp").getDeclaredConstructor(r.type("okio.ByteString")).newInstance(sticker.bytes)
            val cache = SparseArray<Any>().also { it.put(2004, sticker.template) }
            val types = arrayOf(r.type("X.0mTr"), Int::class.javaPrimitiveType!!, r.type("X.0pLd"), String::class.java,
                String::class.java, Map::class.java, Map::class.java, r.type("okio.ByteString"), r.type("okio.ByteString"),
                SparseArray::class.java, List::class.java, r.type("com.bytedance.im.core.proto.ReferenceInfo"), Int::class.javaPrimitiveType!!)
            val hostRequest = r.type("X.0pKu").getDeclaredConstructor(*types).newInstance(locator, sticker.type,
                content, "", "", null, null, null, null, cache, null, null, 0)
            val options = r.type("X.0pTg").getDeclaredConstructor().newInstance()
            val listenerType = r.type("X.0pLl")
            val listener = Proxy.newProxyInstance(listenerType.classLoader, arrayOf(listenerType)) { proxy, m, args ->
                objectMethod(proxy, m, args)
            }
            val g = b.graph()
            val send = r.method(g.sender.javaClass, "LIZ", arrayOf(r.type("X.0pKu"), r.type("X.0pTg"), listenerType))
            synchronized(b.gate()) { synchronized(g.hostLock) {
                if (cancelled.get() || !b.current()) return unknown
                val key = request.day + "\u0000" + request.conversation
                if (!attempted.add(key)) return unknown
                if (!permit.acquire()) return unknown
                // This is still before invoking the host: reentrant owner changes must not submit.
                if (cancelled.get() || !b.current()) return unknown
                // Only this immutable C5T is invoked. Events are NOT promoted to server ACK.
                val result = try { send.invoke(g.sender, hostRequest, options, listener) } catch (_: Exception) { return unknown }
                return if (result != null && r.zero(result, "LIZJ") == true) StreakBatchCoordinator.Outcome.FAILED else unknown
            } }
        }
    }
    internal class Graph(val r: Reflect, val provider: Any, val manager: Any, val hostLock: Any,
        val client: Any, val sender: Any, val components: Any, val domain: Any, val terminal: Any) {
        fun live(uid: String): Boolean = try {
            r.field(manager, "LJII") === client && r.zero(client, "getUid").toString() == uid &&
                r.zero(client, "isLogin") == true && r.zero(client, "LIZLLL") === sender &&
                r.field(sender, "LIZ") === client && r.zero(client, "LJIIZILJ") === components &&
                r.field(components, "LIZ") === client && r.zero(components, "getDomain") === domain &&
                r.zero(domain, "LJ") === terminal && r.field(terminal, "LL") === client
        } catch (_: Exception) { false }
        companion object {
            fun capture(r: Reflect, uid: String): Graph? {
                val scene = r.type("X.0BPd").getField("TIKTOK_SOCIAL_IM").get(null)
                val facade = r.static("X.0Bke", "LIZ", arrayOf(r.type("X.0BPd")), scene) ?: return null
                val provider = r.zero(facade, "LJ") ?: return null
                val wrapper = r.zero(provider, "LJIIIZ") ?: return null
                r.requireType(wrapper, "X.0Blq")
                val parent = r.field(wrapper, "LIZ") ?: return null
                r.requireExact(parent, "X.0pOJ") // Legacy dynamically-owned BqI is never used.
                val manager = r.field(parent, "LJFF") ?: return null
                r.requireExact(manager, "X.0pOM")
                val lock = r.field(manager, "LJI") ?: return null
                synchronized(lock) {
                    val client = r.field(manager, "LJII") ?: return null
                    r.requireExact(client, "X.0pNs")
                    if (r.field(client, "LIZIZ") !== parent) return null
                    val sender = r.zero(client, "LIZLLL") ?: return null
                    val components = r.zero(client, "LJIIZILJ") ?: return null
                    r.requireExact(sender, "X.0C5T"); r.requireExact(components, "X.0BqQ")
                    val domain = r.zero(components, "getDomain") ?: return null
                    r.requireExact(domain, "X.0C24")
                    val terminal = r.zero(domain, "LJ") ?: return null
                    r.requireExact(terminal, "X.0EHQ")
                    return Graph(r, provider, manager, lock, client, sender, components, domain, terminal).takeIf { it.live(uid) }
                }
            }
        }
    }
    internal fun interface Types { fun load(name: String): Class<*> }
    internal class Reflect(private val types: Types) {
        fun type(name: String) = types.load(name)
        fun requireType(value: Any, name: String) { require(type(name).isInstance(value)) }
        fun requireExact(value: Any, name: String) { require(value.javaClass == type(name)) }
        fun method(c: Class<*>, name: String, params: Array<Class<*>>): Method =
            c.getMethod(name, *params).also { it.isAccessible = true }
        fun zero(value: Any, name: String): Any? = method(value.javaClass, name, emptyArray()).invoke(value)
        fun invoke(value: Any, name: String, params: Array<Class<*>>, vararg args: Any?): Any? =
            method(value.javaClass, name, params).invoke(value, *args)
        fun static(owner: String, name: String, params: Array<Class<*>> = emptyArray(), vararg args: Any?): Any? {
            val m = method(type(owner), name, params); require(Modifier.isStatic(m.modifiers)); return m.invoke(null, *args)
        }
        fun field(value: Any, name: String): Any? {
            val f = value.javaClass.getDeclaredField(name); f.isAccessible = true; return f.get(value)
        }
    }
    internal class Tracker(val app: Context, val r: Reflect) {
        val gate = Any()
        val bindings = LinkedHashSet<Binding>()
        private var session: StreakRuntime.Session? = null
        private var client: Any? = null
        private var service: Any? = null
        private var observer: Any? = null
        private var generation = 0L
        private fun uid(): String? {
            val s = service ?: return null
            if (r.zero(s, "isLogin") != true) return null
            val u = r.zero(s, "getCurUserId") as? String ?: return null
            return u.takeIf { it.toLongOrNull()?.let { n -> n > 0 && n.toString() == it } == true }
        }
        fun transition() { synchronized(gate) {
            generation++; session = null; client = null
            val old = bindings.toList(); bindings.clear(); old.forEach { it.invalidate() }
        } }
        fun install() {
            service = r.static("X.04Do", "LJFF") ?: throw IllegalStateException("account service unavailable")
            val listener = r.type("X.03Eo")
            r.method(listener, "C0", arrayOf(Int::class.javaPrimitiveType!!,
                r.type("com.ss.android.ugc.aweme.profile.model.User"), r.type("com.ss.android.ugc.aweme.profile.model.User")))
            val callback = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { proxy, m, args ->
                if (m.name == "C0") { transition(); null } else objectMethod(proxy, m, args)
            }
            r.invoke(service!!, "LJIIZILJ", arrayOf(listener), callback)
            observer = callback // Process-lifetime observer: closing a page must not miss A-B-A.
        }
        fun current(b: Binding): Boolean = synchronized(gate) {
            if (!b.live() || !same(session, b.session)) return false
            val ok = try { uid() == b.session.account && b.graph().live(b.session.account) } catch (_: Exception) { false }
            if (!ok) transition()
            ok && b.live()
        }
        fun open(): Binding? = synchronized(gate) {
            val account = uid() ?: run { transition(); return null }
            val version = generation
            val graph = Graph.capture(r, account) ?: return null
            if (uid() != account || version != generation) return null
            if (session == null || session!!.account != account || client !== graph.client) {
                transition()
                val stamp = Journal(app).next()
                session = StreakRuntime.Session(account, stamp.first, stamp.second)
                client = graph.client
            }
            val binding = Binding(this, session!!, graph)
            bindings.add(binding)
            if (!current(binding) || !graph.live(account)) { binding.close(); return null }
            binding
        }
    }
    companion object {
        private val trackers = IdentityHashMap<ClassLoader, MutableMap<String, Tracker>>()
        @JvmStatic fun open(app: Context, loader: ClassLoader): Binding? {
            worker()
            val context = app.applicationContext ?: app
            if (context.packageName !in setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill") || context.isDeviceProtectedStorage) return null
            return try { synchronized(trackers) {
                val perLoader = trackers.getOrPut(loader) { HashMap() }
                val key = context.noBackupFilesDir.canonicalPath
                val tracker = perLoader[key] ?: Tracker(context, Reflect(Types { name ->
                    Class.forName(name, false, loader).also { require(it.name == name) }
                })).also { it.install(); perLoader[key] = it }
                tracker.open()
            } } catch (_: Exception) { null }
        }
        internal fun openForTest(app: Context, types: Types): Pair<Tracker, Binding?> {
            worker(); val tracker = Tracker(app, Reflect(types)); tracker.install(); return tracker to tracker.open()
        }
        private fun worker() { check(Looper.myLooper() != Looper.getMainLooper()) { "Host ports require worker" } }
        private fun same(a: StreakRuntime.Session?, b: StreakRuntime.Session?) = a != null && b != null &&
            a.account == b.account && a.epoch == b.epoch && a.loginSession == b.loginSession
        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        private fun objectMethod(proxy: Any, m: Method, args: Array<out Any?>?): Any? = when (m.name) {
            "equals" -> proxy === args?.get(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "TokiStreakObserver"
            else -> null
        }
        private fun candidates(b: Binding): List<StreakBatchCoordinator.Recipient> {
            if (!b.current()) return emptyList()
            val r = b.r()
            val api = r.static("X.052v", "LIZ") ?: return emptyList()
            val contacts = r.zero(api, "LIZIZ") ?: return emptyList()
            val users = r.zero(contacts, "getAllFriends") as? List<*> ?: return emptyList()
            val friends = HashSet<String>()
            for (user in users.toList()) {
                if (user == null) continue
                r.requireType(user, "com.ss.android.ugc.aweme.im.contacts.api.model.IMUser")
                val peer = r.zero(user, "getUid") as? String ?: continue
                if (r.zero(user, "getFollowStatus") == 2 && r.zero(user, "isBlock") == false &&
                    r.zero(user, "isBlocked") == false && r.zero(user, "isDeleted") == false) friends.add(peer)
            }
            val fixed = r.zero(b.graph().client, "LJIJI") ?: return emptyList()
            val conversations = r.zero(fixed, "LIZLLL") ?: return emptyList()
            val local = r.zero(conversations, "LJJJLZIJ") as? Map<*, *> ?: return emptyList()
            val output = LinkedHashMap<String, StreakBatchCoordinator.Recipient>()
            for (conv in local.values.toList()) {
                if (conv == null || !b.current()) continue
                r.requireType(conv, "com.bytedance.im.core.conversation.core.model.Conversation")
                if (r.zero(conv, "isGroupChat") != false || r.zero(conv, "isThread") != false || r.zero(conv, "isTemp") != false) continue
                val id = r.zero(conv, "getConversationId") as? String ?: continue
                if (id.isBlank()) continue
                val members = r.zero(conv, "getMemberIds") as? List<*> ?: continue
                val ids = members.mapNotNull { (it as? Number)?.toLong()?.takeIf { n -> n > 0 }?.toString() }.toSet()
                if (ids.size != 2 || b.session.account !in ids || members.size != 2) continue
                val peer = (ids - b.session.account).singleOrNull() ?: continue
                if (peer == b.session.account || peer !in friends) continue
                val data = r.static("X.0F87", "LJ", arrayOf(String::class.java), id) ?: continue
                val state = r.static("X.0JC5", "LJIIIIZZ", arrayOf(r.type("com.ss.android.ugc.aweme.im.streak.api.StreakData"),
                    Boolean::class.javaPrimitiveType!!), data, false) as? Enum<*> ?: continue
                if (state.name != "ACTIVE" && state.name != "SECONDARY_ACTIVE") continue
                val old = output[id]
                if (old != null && old.peer != peer) return emptyList()
                output[id] = StreakBatchCoordinator.Recipient(b.session.account, id, peer, true, true, true)
            }
            return if (b.current()) Collections.unmodifiableList(output.values.distinctBy { it.peer }) else emptyList()
        }
    }
    /** Module-owned token. A new process rotates rather than inventing host session stability. */
    internal class Journal(private val app: Context) {
        fun next(): Pair<Long, String> {
            worker()
            val root = File(app.noBackupFilesDir, "toki-streak-host-v1")
            if (!root.exists() && !root.mkdir()) throw IOException("session directory")
            if (Files.isSymbolicLink(root.toPath()) || !root.isDirectory) throw IOException("unsafe session directory")
            for (name in listOf("session", "session.bak", "session.new", "session.lock", "session.seen", "session.pending"))
                if (Files.isSymbolicLink(File(root, name).toPath())) throw IOException("unsafe session entry")
            FileChannel.open(File(root, "session.lock").toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS).use { channel -> channel.tryLock().use { lock ->
                if (lock == null) throw IOException("session lock")
                val base = File(root, "session"); val seen = File(root, "session.seen"); val pending = File(root, "session.pending")
                if (pending.exists()) throw IOException("incomplete session write")
                val file = AtomicFile(base)
                var epoch = 0L
                if (base.exists() || File(root, "session.bak").exists()) {
                    if (!seen.isFile || base.length() > 256) throw IOException("session marker")
                    val bytes = file.readFully()
                    if (bytes.size !in 50..256) throw IOException("session size")
                    val body = bytes.copyOf(bytes.size - 32)
                    if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(body), bytes.copyOfRange(body.size, bytes.size))) throw IOException("session checksum")
                    DataInputStream(ByteArrayInputStream(body)).use { input ->
                        if (input.readInt() != 0x54485301) throw IOException("session version")
                        epoch = input.readLong()
                        val token = input.readUTF()
                        if (epoch < 1 || token.length != 36 || input.available() != 0) throw IOException("session format")
                    }
                } else if (seen.exists() || File(root, "session.new").exists()) throw IOException("missing session")
                if (epoch == Long.MAX_VALUE) throw IOException("session epoch exhausted")
                fun mark(f: File) { if (!f.createNewFile()) throw IOException("session marker collision"); FileOutputStream(f).use { it.fd.sync() }; sync(root) }
                if (!seen.exists()) mark(seen)
                mark(pending)
                val token = UUID.randomUUID().toString(); epoch++
                val output = ByteArrayOutputStream()
                DataOutputStream(output).use { it.writeInt(0x54485301); it.writeLong(epoch); it.writeUTF(token) }
                val body = output.toByteArray(); val bytes = body + MessageDigest.getInstance("SHA-256").digest(body)
                var stream: FileOutputStream? = null
                try {
                    val opened = file.startWrite(); stream = opened
                    opened.write(bytes); opened.fd.sync(); file.finishWrite(opened); stream = null
                    sync(root)
                    if (!file.readFully().contentEquals(bytes)) throw IOException("session readback")
                    if (!pending.delete()) throw IOException("session pending")
                    sync(root)
                } finally { stream?.let { file.failWrite(it) } }
                return epoch to token
            } }
        }
        private fun sync(dir: File) {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { it.force(true) }
        }
    }
}
