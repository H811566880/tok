package io.github.meiyongai.toki.hook.streak

import android.content.Context
import android.os.Looper
import android.util.AtomicFile
import android.util.Base64
import android.util.SparseArray
import io.github.meiyongai.toki.model.streak.StreakBatchCoordinator
import io.github.meiyongai.toki.provider.ConfigClient
import java.io.*
import java.lang.reflect.*
import java.nio.channels.FileChannel
import java.nio.file.*
import java.security.MessageDigest
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Exact 48.0.2 reflection adapter. No host bytecode or global send resolver is queued. */
class StreakHostPorts private constructor() {
    /** Fixed stages only; no account, token, payload or exception text is retained. */
    enum class Failure { NONE, HOST_CONTEXT, ACCOUNT_SERVICE, ACCOUNT_OBSERVER, ACCOUNT_NOT_READY,
        UID_INVALID, ACCOUNT_CHANGED, GRAPH_UNAVAILABLE, WRAPPER_UNAVAILABLE, OWNER_NOT_SESSION_SCOPED,
        MANAGER_UNAVAILABLE, CLIENT_UNAVAILABLE, CLIENT_OWNER_MISMATCH, SENDER_COMPONENT_MISMATCH,
        DOMAIN_MISMATCH, GRAPH_NOT_LIVE, SESSION_JOURNAL }
    private class PortFailure(val failure: Failure) : Exception()
    data class Favorite(val id: String, val payload: String, val label: String)
    internal class FavoriteReadChanged : Exception()
    internal class FavoriteReadUnavailable : IllegalStateException()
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
            return readRecords(r(), app(), session.account, load) { current() }
        }
    }
    /** Account capability only: no ports, sender, candidates or Graph capture. */
    class AccountBinding internal constructor(private val tracker: Tracker,
        val session: StreakRuntime.Session) : AutoCloseable {
        private val closed = AtomicBoolean()
        internal fun current() = !closed.get() && tracker.accountCurrent(session) && !closed.get()
        internal fun gate() = tracker.gate
        fun favorites(): List<Favorite> {
            worker()
            return readRecords(tracker.r, tracker.app, session.account, true, await = true) { current() }.map { it.favorite }
                .takeIf { current() } ?: emptyList()
        }
        override fun close() { closed.set(true) }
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
        fun sameOwner(other: Graph) = provider === other.provider && manager === other.manager &&
            hostLock === other.hostLock && client === other.client && sender === other.sender &&
            components === other.components && domain === other.domain && terminal === other.terminal
        fun live(uid: String): Boolean = try {
            r.field(manager, "LJII") === client && r.zero(client, "getUid").toString() == uid &&
                r.zero(client, "isLogin") == true && r.zero(client, "LIZLLL") === sender &&
                r.field(sender, "LIZ") === client && r.zero(client, "LJIIZILJ") === components &&
                r.field(components, "LIZ") === client && r.zero(components, "getDomain") === domain &&
                r.zero(domain, "LJ") === terminal && r.field(terminal, "LL") === client
        } catch (_: Exception) { false }
        companion object {
            fun capture(r: Reflect, uid: String): Graph? {
                val provider = phase(Failure.GRAPH_UNAVAILABLE) {
                    val scene = r.type("X.0BPd").getField("TIKTOK_SOCIAL_IM").get(null)
                    val facade = r.static("X.0Bke", "LIZ", arrayOf(r.type("X.0BPd")), scene)
                        ?: reject(Failure.GRAPH_UNAVAILABLE)
                    r.zero(facade, "LJ") ?: reject(Failure.GRAPH_UNAVAILABLE)
                }
                val wrapper = phase(Failure.WRAPPER_UNAVAILABLE) {
                    (r.zero(provider, "LJIIIZ") ?: reject(Failure.WRAPPER_UNAVAILABLE)).also { r.requireType(it, "X.0Blq") }
                }
                val parent = phase(Failure.OWNER_NOT_SESSION_SCOPED) {
                    (r.field(wrapper, "LIZ") ?: reject(Failure.OWNER_NOT_SESSION_SCOPED)).also {
                        r.requireExact(it, "X.0pOJ") // Legacy dynamically-owned BqI is never used.
                    }
                }
                val manager = phase(Failure.MANAGER_UNAVAILABLE) {
                    (r.field(parent, "LJFF") ?: reject(Failure.MANAGER_UNAVAILABLE)).also { r.requireExact(it, "X.0pOM") }
                }
                val lock = phase(Failure.MANAGER_UNAVAILABLE) { r.field(manager, "LJI") ?: reject(Failure.MANAGER_UNAVAILABLE) }
                synchronized(lock) {
                    val client = phase(Failure.CLIENT_UNAVAILABLE) {
                        (r.field(manager, "LJII") ?: reject(Failure.CLIENT_UNAVAILABLE)).also { r.requireExact(it, "X.0pNs") }
                    }
                    phase(Failure.CLIENT_OWNER_MISMATCH) { if (r.field(client, "LIZIZ") !== parent) reject(Failure.CLIENT_OWNER_MISMATCH) }
                    val sender = phase(Failure.SENDER_COMPONENT_MISMATCH) {
                        (r.zero(client, "LIZLLL") ?: reject(Failure.SENDER_COMPONENT_MISMATCH)).also { r.requireExact(it, "X.0C5T") }
                    }
                    val components = phase(Failure.SENDER_COMPONENT_MISMATCH) {
                        (r.zero(client, "LJIIZILJ") ?: reject(Failure.SENDER_COMPONENT_MISMATCH)).also { r.requireExact(it, "X.0BqQ") }
                    }
                    val domain = phase(Failure.DOMAIN_MISMATCH) {
                        (r.zero(components, "getDomain") ?: reject(Failure.DOMAIN_MISMATCH)).also { r.requireExact(it, "X.0C24") }
                    }
                    val terminal = phase(Failure.DOMAIN_MISMATCH) {
                        (r.zero(domain, "LJ") ?: reject(Failure.DOMAIN_MISMATCH)).also { r.requireExact(it, "X.0EHQ") }
                    }
                    return Graph(r, provider, manager, lock, client, sender, components, domain, terminal)
                        .takeIf { it.live(uid) } ?: reject(Failure.GRAPH_NOT_LIVE)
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
        fun field(owner: Class<*>, value: Any, name: String): Any? {
            val f = owner.getDeclaredField(name); f.isAccessible = true; return f.get(value)
        }
        fun field(value: Any, name: String): Any? {
            val f = value.javaClass.getDeclaredField(name); f.isAccessible = true; return f.get(value)
        }
    }
    internal class Tracker(val app: Context, val r: Reflect) {
        val gate = Any()
        val bindings = LinkedHashSet<Binding>()
        private var session: StreakRuntime.Session? = null
        private var service: Any? = null
        private var observer: Any? = null
        private val generation = AtomicLong()
        private var sessionGeneration = -1L
        private var accountFailure = Failure.ACCOUNT_NOT_READY
        private fun uid(): String? = phase(Failure.ACCOUNT_SERVICE) {
            accountFailure = Failure.ACCOUNT_NOT_READY
            val s = service ?: return@phase null
            if (r.zero(s, "isLogin") != true) return@phase null
            accountFailure = Failure.UID_INVALID
            val u = r.zero(s, "getCurUserId") as? String ?: return@phase null
            u.takeIf { it.toLongOrNull()?.let { n -> n > 0 && n.toString() == it } == true }
        }
        fun transition() {
            generation.incrementAndGet()
            synchronized(gate) {
            session = null
            val old = bindings.toList(); bindings.clear(); old.forEach { it.invalidate() }
        } }
        fun install() {
            service = phase(Failure.ACCOUNT_SERVICE) { r.static("X.04Do", "LJFF") ?: reject(Failure.ACCOUNT_SERVICE) }
            phase(Failure.ACCOUNT_OBSERVER) {
            val listener = r.type("X.03Eo")
            r.method(listener, "C0", arrayOf(Int::class.javaPrimitiveType!!,
                r.type("com.ss.android.ugc.aweme.profile.model.User"), r.type("com.ss.android.ugc.aweme.profile.model.User")))
            val callback = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { proxy, m, args ->
                if (m.name == "C0") { transition(); null } else objectMethod(proxy, m, args)
            }
            r.invoke(service!!, "LJIIZILJ", arrayOf(listener), callback)
            observer = callback // Process-lifetime observer: closing a page must not miss A-B-A.
            }
        }
        // UID reads may reenter the 03Eo callback, including A-B-A. Compare both
        // the logical session and callback generation after the complete read.
        fun accountCurrent(expected: StreakRuntime.Session): Boolean = synchronized(gate) {
            val version = generation.get()
            if (version != sessionGeneration || !same(session, expected)) return false
            val ok = try { uid() == expected.account } catch (_: Exception) { false }
            if (version != generation.get() || !same(session, expected)) return false
            if (!ok) transition()
            ok && version == generation.get() && sessionGeneration == version && same(session, expected)
        }
        private fun invalidateSending(b: Binding) { bindings.remove(b); b.invalidate() }
        fun current(b: Binding): Boolean = synchronized(gate) {
            if (!b.live() || !accountCurrent(b.session)) return false
            val version = generation.get()
            val ok = b.graph().live(b.session.account)
            if (!ok || version != generation.get() || version != sessionGeneration || !same(session, b.session)) {
                invalidateSending(b); return false
            }
            b.live() && version == generation.get() && version == sessionGeneration
        }
        fun openAccount(): AccountBinding? = synchronized(gate) {
            val before = generation.get()
            val account = try { uid() } catch (failure: Exception) { transition(); throw failure }
            if (before != generation.get()) reject(Failure.ACCOUNT_CHANGED)
            if (account == null) { transition(); reject(accountFailure) }
            if (session != null && (session!!.account != account || sessionGeneration != generation.get())) transition()
            val version = generation.get()
            if (session == null) {
                // The only allocator for BOTH capabilities. A graph change must
                // never rotate this journal or erase a same-account preset.
                val stamp = phase(Failure.SESSION_JOURNAL) { Journal(app).next() }
                if (version != generation.get() || uid() != account || version != generation.get()) reject(Failure.ACCOUNT_CHANGED)
                session = StreakRuntime.Session(account, stamp.first, stamp.second)
                sessionGeneration = version
            }
            val binding = AccountBinding(this, session!!)
            if (!binding.current()) { binding.close(); reject(Failure.ACCOUNT_CHANGED) }
            binding
        }
        fun open(): Binding? = try { synchronized(gate) {
            val account = openAccount() ?: return null
            try {
                val graph = try { Graph.capture(r, account.session.account) } catch (failure: Exception) {
                    bindings.toList().forEach { invalidateSending(it) }; throw failure
                }
                if (graph == null) {
                    bindings.toList().forEach { invalidateSending(it) }
                    reject(Failure.GRAPH_UNAVAILABLE)
                }
                if (!account.current()) reject(Failure.ACCOUNT_CHANGED)
                if (!graph.live(account.session.account)) reject(Failure.GRAPH_NOT_LIVE)
                // Observed graph replacement retires only sending bindings. The
                // account lease/token and Runtime.Generation keep the SAME owner.
                bindings.toList().forEach {
                    if (!it.graph().sameOwner(graph)) invalidateSending(it) else current(it)
                }
                if (!account.current()) reject(Failure.ACCOUNT_CHANGED)
                val binding = Binding(this, account.session, graph)
                bindings.add(binding)
                if (!current(binding)) { binding.close(); reject(Failure.GRAPH_NOT_LIVE) }
                lastOpenFailure = Failure.NONE
                binding
            } finally { account.close() }
        } } catch (failure: PortFailure) { lastOpenFailure = failure.failure; null }
          catch (_: Exception) { lastOpenFailure = Failure.GRAPH_UNAVAILABLE; null }
    }
    companion object {
        @Volatile private var lastOpenFailure = Failure.NONE
        /** Last strict sending-open result, deliberately unaffected by selection-only queries. */
        @JvmStatic fun lastFailure(): Failure = lastOpenFailure
        private fun reject(failure: Failure): Nothing = throw PortFailure(failure)
        private fun <T> phase(failure: Failure, action: () -> T): T = try { action() }
            catch (known: PortFailure) { throw known }
            catch (_: Exception) { reject(failure) }
        private val trackers = IdentityHashMap<ClassLoader, MutableMap<String, Tracker>>()
        @JvmStatic fun open(app: Context, loader: ClassLoader): Binding? = withTracker(app, loader, true) { it.open() }
        @JvmStatic fun openAccount(app: Context, loader: ClassLoader): AccountBinding? =
            withTracker(app, loader, false) { it.openAccount() }
        private fun <T> withTracker(app: Context, loader: ClassLoader, sending: Boolean, open: (Tracker) -> T?): T? {
            worker()
            return try { phase(Failure.HOST_CONTEXT) {
            val context = app.applicationContext ?: app
            if (context.packageName !in setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill") || context.isDeviceProtectedStorage) reject(Failure.HOST_CONTEXT)
            synchronized(trackers) {
                val perLoader = trackers.getOrPut(loader) { HashMap() }
                val key = context.noBackupFilesDir.canonicalPath
                val tracker = perLoader[key] ?: Tracker(context, Reflect(Types { name ->
                    Class.forName(name, false, loader).also { require(it.name == name) }
                })).also { it.install(); perLoader[key] = it }
                open(tracker)
            } } } catch (failure: PortFailure) {
                if (sending) lastOpenFailure = failure.failure
                null
            } catch (_: Exception) { if (sending) lastOpenFailure = Failure.HOST_CONTEXT; null }
        }
        internal fun openForTest(app: Context, types: Types): Pair<Tracker, Binding?> {
            worker()
            val tracker = Tracker(app, Reflect(types))
            return try { tracker.install(); tracker to tracker.open() }
            catch (failure: PortFailure) { lastOpenFailure = failure.failure; tracker to null }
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
        private const val FAVORITE_READ_SAMPLES = 21
        private const val FAVORITE_READ_PAUSE_MS = 100L
        /** Host 04wK is obfuscated: use only its proven getValue contract, not a guessed collect/cancel ABI. */
        private fun favoriteItems(r: Reflect, repo: Any, ownerLock: Any, account: String,
            initiallyOwned: Boolean, current: () -> Boolean, configCurrent: () -> Boolean): List<*> {
            var owned = initiallyOwned
            fun contextFence() {
                if (!current() || !configCurrent()) throw FavoriteReadChanged()
                if (r.static("X.0HfW", "LJI") !== repo) throw FavoriteReadChanged()
            }
            fun ownerFence(): Boolean {
                val owner = r.zero(repo, "LIZJ") as? String
                if (owner != account) {
                    if (owned) throw FavoriteReadChanged()
                    // A new host repository initializes its owner asynchronously. Never read
                    // its cache until the host has assigned this account under its own lock.
                    if (owner.isNullOrBlank()) return false
                    throw IllegalStateException()
                }
                owned = true
                return true
            }
            repeat(FAVORITE_READ_SAMPLES) { sample ->
                contextFence()
                val items = synchronized(ownerLock) {
                    if (!ownerFence()) return@synchronized null
                    val flow = r.zero(repo, "getFavouriteStickersFlow")
                    val state = flow?.let { r.zero(it, "getValue") }
                    val value = state?.let { r.requireType(it, "X.0Hib"); r.zero(it, "LIZ") }
                    val copy = (value as? List<*>)?.toList()
                    ownerFence() // A getter can reenter a host owner callback.
                    copy
                }
                contextFence()
                synchronized(ownerLock) { ownerFence() }
                if (items != null) return items // An explicit empty list is ready, not loading.
                if (sample + 1 < FAVORITE_READ_SAMPLES) {
                    // Worker only; neither the host owner monitor nor the account gate is held here.
                    try { Thread.sleep(FAVORITE_READ_PAUSE_MS) } catch (interrupted: InterruptedException) {
                        Thread.currentThread().interrupt(); throw interrupted
                    }
                }
            }
            // Exhaustion is unavailable, never an invented account/selection change.
            throw FavoriteReadUnavailable()
        }
        private fun readRecords(r: Reflect, app: Context, account: String, load: Boolean, await: Boolean = false, current: () -> Boolean): List<Sticker> {
            if (!current()) return emptyList()
            val repo = r.static("X.0HfW", "LJI") ?: throw IllegalStateException()
            // F 12347-12428: the real sticker base owns a monitor and UID.
            // Never label a global provider's cached list with an unverified owner.
            val ownerType = r.type("X.0a37")
            r.requireType(repo, "X.0a37")
            val ownerLock = r.field(ownerType, repo, "LIZJ") ?: throw IllegalStateException()
            val configReady = await && ConfigClient.isReady
            val configSnapshot = if (configReady) ConfigClient.snapshot() else null
            fun configCurrent(): Boolean {
                if (!await) return true
                if (ConfigClient.isReady != configReady) return false
                if (!configReady) return true
                val expected = configSnapshot ?: return false
                val now = try { ConfigClient.snapshot() } catch (_: Exception) { return false }
                return now.revision == expected.revision && now.importRevision == expected.importRevision &&
                    now.configuration() == expected.configuration()
            }
            val initiallyOwned = if (await) synchronized(ownerLock) { r.zero(repo, "LIZJ") == account } else false
            if (load) r.invoke(repo, "refreshFavouriteStickers", arrayOf(Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!, String::class.java), false, false, "toki_streak")
            if (!current()) return emptyList()
            val items = if (await) favoriteItems(r, repo, ownerLock, account, initiallyOwned, current, ::configCurrent) else synchronized(ownerLock) {
                check(r.zero(repo, "LIZJ") == account)
                val flow = r.zero(repo, "getFavouriteStickersFlow") ?: throw IllegalStateException()
                val state = r.zero(flow, "getValue") ?: throw IllegalStateException()
                r.requireType(state, "X.0Hib")
                // Refresh is asynchronous: loading/unknown is not a known empty list.
                (r.zero(state, "LIZ") as? List<*>)?.toList() ?: throw IllegalStateException()
            }
            if (!current()) return emptyList()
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
                        item, app, null, "", null) ?: continue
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
            val owned = synchronized(ownerLock) { r.zero(repo, "LIZJ") == account }
            if (await && (!owned || !current() || !configCurrent() || r.static("X.0HfW", "LJI") !== repo)) throw FavoriteReadChanged()
            check(owned && current())
            return Collections.unmodifiableList(result.values.toList())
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
