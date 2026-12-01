package io.github.meiyongai.toki.hook.streak

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.util.SparseArray
import io.github.meiyongai.toki.model.streak.StreakBatchCoordinator
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** All assertions invoke production open/ports/reflection; fixtures only replace external host types. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = Application::class)
class StreakHostPortsTest {
    internal lateinit var app: Context
    internal lateinit var home: File
    private fun <T> work(block: () -> T): T {
        val executor = Executors.newSingleThreadExecutor()
        return try { executor.submit<T> { block() }.get() } finally { executor.shutdownNow() }
    }
    @Before fun setup() {
        home = File(System.getProperty("java.io.tmpdir"), "streak-host-" + UUID.randomUUID()).also { it.mkdirs() }
        app = object : ContextWrapper(org.robolectric.RuntimeEnvironment.getApplication()) {
            override fun getPackageName() = "com.zhiliaoapp.musically"
            override fun getNoBackupFilesDir() = home
            override fun getApplicationContext(): Context = this
        }
        Account.uid = "11"; Account.logged = true; Account.listeners.clear()
        Account.readUid = null; Account.denyObserver = false
        Facade.captures = 0; Facade.wrappedOwner = null
        Favorites.owner = "11"; Favorites.loading = false; Favorites.afterRefresh = null
        Favorites.flowReads = 0; Favorites.beforeValue = null; Favorites.beforeOwner = null; Favorites.nullFlow = false; Favorites.nullState = false
        TemplateService.afterEncode = null
        Facade.provider = Provider(); Favorites.items = mutableListOf(Item())
        Contacts.users = mutableListOf(User("22", 2), User("33", 2), User("44", 1))
        Streaks.states = mutableMapOf("dm:22" to Data(State.ACTIVE), "dm:33" to Data(State.EXPIRED), "dm:44" to Data(State.ACTIVE))
        Facade.provider.LJFF.LJII!!.store.list["dm:22"] = Conv("dm:22")
        Facade.provider.LJFF.LJII!!.store.list["dm:33"] = Conv("dm:33")
        Facade.provider.LJFF.LJII!!.store.list["dm:44"] = Conv("dm:44")
        TemplateService.calls = 0; Favorites.loads = 0; SendService.calls = 0
    }
    private fun binding(): StreakHostPorts.Binding = StreakHostPorts.openForTest(app, types()).second!!
    @Test fun capturesImmutableClientAndReadsFavoritesWithoutSending() = work {
        val b = binding(); val favorite = b.favorites().single()
        assertEquals("1:77", favorite.id); assertTrue(favorite.payload.startsWith("toki-template-v1:700:"))
        assertTrue(b.ports.verifiedSticker(b.session, favorite.id, favorite.payload))
        assertFalse(b.ports.verifiedSticker(b.session, favorite.id, favorite.payload + "x"))
        assertEquals(0, SendService.calls); assertEquals(1, Favorites.loads)
        assertNotNull(b.ports.sender(b.session))
    }
    @Test fun unknownHostAcknowledgementStillOptsIntoEachRemainingRecipientOnce() = work {
        val b = binding()
        assertTrue(b.ports.continueRemainingRecipients())
        val favorite = b.favorites().single()
        val sender = b.ports.sender(b.session)!!
        assertEquals(StreakBatchCoordinator.Outcome.UNKNOWN,
            sender.submitIfCurrent(request(b, favorite), favorite.payload) { true })
        assertEquals(1, SendService.calls)
        assertTrue(b.ports.continueRemainingRecipients())
    }
    @Test fun filtersOnlyExistingMutualActiveStreakConversations() = work {
        val b = binding(); val rs = b.ports.eligibleRecipients(b.session)
        assertEquals(listOf("22"), rs.map { it.peer }); assertEquals("dm:22", rs.single().conversation)
        assertTrue(rs.single().oneToOne && rs.single().friend && rs.single().active)
    }
    @Test fun accountCallbackInvalidatesSynchronouslyAndAbaNeverRevives() = work {
        val b = binding(); var n = 0; b.onInvalidated { n++ }
        Account.uid = "33"; Account.event()
        assertEquals(1, n); assertFalse(b.ports.isCurrent(b.session))
        Account.uid = "11"; Account.event()
        val next = binding(); assertTrue(next.session.epoch > b.session.epoch)
        assertNotEquals(next.session.loginSession, b.session.loginSession)
        var late = 0; b.onInvalidated { late++ }; assertEquals(1, late)
    }
    @Test fun processReconstructionRotatesDurableTokenAndKeepsClaimsSeparate() = work {
        val first = binding(); val next = binding()
        assertTrue(next.session.epoch > first.session.epoch)
        assertNotEquals(first.session.loginSession, next.session.loginSession)
    }
    @Test fun deniedPermitCannotReachHostAndSuccessIsHonestUnknown() = work {
        val b = binding(); val f = b.favorites().single(); val sender = b.ports.sender(b.session)!!
        val request = request(b, f); var acquired = 0
        assertEquals(StreakBatchCoordinator.Outcome.UNKNOWN, sender.submitIfCurrent(request, f.payload) { acquired++; false })
        assertEquals(0, SendService.calls); assertEquals(1, acquired)
        val second = b.ports.sender(b.session)!!
        assertEquals(StreakBatchCoordinator.Outcome.UNKNOWN, second.submitIfCurrent(request, f.payload) { true })
        assertEquals(1, SendService.calls)
        assertEquals(StreakBatchCoordinator.Outcome.UNKNOWN, second.submitIfCurrent(request, f.payload) { fail("reused"); true })
        assertEquals(1, SendService.calls)
    }
    @Test fun accountSwitchInsidePermitCannotSubmitOldOwner() = work {
        val b = binding(); val f = b.favorites().single(); val sender = b.ports.sender(b.session)!!
        val outcome = sender.submitIfCurrent(request(b, f), f.payload) {
            Account.uid = "33"; Account.event(); true
        }
        assertEquals(StreakBatchCoordinator.Outcome.UNKNOWN, outcome); assertEquals(0, SendService.calls)
    }
    @Test fun reboundDomainAndLegacyClientFailClosed() = work {
        val b = binding(); val f = b.favorites().single(); val sender = b.ports.sender(b.session)!!
        Facade.provider.LJFF.LJII!!.LJIIIIZZ.LIZ = Client()
        assertFalse(b.ports.isCurrent(b.session)); assertNull(b.ports.sender(b.session))
        assertEquals(StreakBatchCoordinator.Outcome.UNKNOWN, sender.submitIfCurrent(request(b, f), f.payload) { true })
    }
    @Test fun cancelAndMissingFavoriteNeverAcquirePermit() = work {
        val b = binding(); val f = b.favorites().single(); val sender = b.ports.sender(b.session)!!
        sender.cancelUnsubmitted()
        sender.submitIfCurrent(request(b, f), f.payload) { fail("cancelled"); true }
        val fresh = b.ports.sender(b.session)!!; Favorites.items.clear()
        fresh.submitIfCurrent(request(b, f), f.payload) { fail("missing favorite"); true }
        assertEquals(0, SendService.calls)
    }
    @Test fun corruptedJournalDoesNotBecomeNewUsableSession() = work {
        binding(); val file = File(home, "toki-streak-host-v1/session")
        val bytes = file.readBytes(); bytes[15] = (bytes[15].toInt() xor 1).toByte(); file.writeBytes(bytes)
        try { binding(); fail("corrupt journal"); } catch (_: Exception) { }
    }
    @Test fun productionEntryRejectsLoaderAliasAndMainThread() {
        try { StreakHostPorts.open(app, javaClass.classLoader!!); fail("main thread") } catch (_: IllegalStateException) { }
        val alias = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> = if (name == "X.04Do") Accounts::class.java else super.loadClass(name)
        }
        assertNull(work { StreakHostPorts.open(app, alias) })
    }
    @Test fun accountFavoriteReadWaitsForNextSampleWithoutRefreshingAgain88520() = work {
        val tracker = StreakHostPorts.Tracker(app, StreakHostPorts.Reflect(types())).also { it.install() }
        val account = tracker.openAccount()!!
        Favorites.afterRefresh = { Favorites.loading = true }
        Favorites.beforeValue = { sample ->
            assertEquals("11", Favorites.owner); assertTrue(account.current())
            assertTrue(Thread.holdsLock(Favorites.LIZJ))
            if (sample == 2) Favorites.loading = false
        }
        assertEquals("1:77", account.favorites().single().id)
        assertEquals(2, Favorites.flowReads); assertEquals(1, Favorites.loads)
        assertEquals(1, TemplateService.calls); assertEquals(0, Facade.captures); assertEquals(0, SendService.calls)
    }

    @Test fun sendingFavoriteVerificationRemainsSingleSample88520() = work {
        val b = binding(); val favorite = b.favorites().single()
        Favorites.loading = true; Favorites.flowReads = 0
        try {
            b.ports.verifiedSticker(b.session, favorite.id, favorite.payload)
            fail("sending verification must not wait or manufacture an empty list")
        } catch (_: IllegalStateException) { }
        assertEquals(1, Favorites.flowReads); assertEquals(1, Favorites.loads); assertEquals(0, SendService.calls)
    }

    private fun request(b: StreakHostPorts.Binding, f: StreakHostPorts.Favorite): StreakBatchCoordinator.Request {
        val ctor = StreakBatchCoordinator.Request::class.java.declaredConstructors.single().also { it.isAccessible = true }
        return ctor.newInstance(b.session.account, b.session.epoch, "2026-12-01", f.id,
            StreakBatchCoordinator.Recipient(b.session.account, "dm:22", "22", true, true, true)) as StreakBatchCoordinator.Request
    }
    interface Listener { fun C0(code: Int, old: Profile?, new: Profile?) }
    class Profile
    object Account {
        var uid = "11"; var logged = true; val listeners = mutableListOf<Listener>()
        fun isLogin() = logged
        var readUid: (() -> Unit)? = null; var denyObserver = false
        fun getCurUserId(): String { readUid?.also { readUid = null; it() }; return uid }
        fun LJIIZILJ(listener: Listener) { check(!denyObserver); listeners.add(listener) }
        fun event() { listeners.toList().forEach { it.C0(1, null, null) } }
    }
    object Accounts { @JvmStatic fun LJFF(): Any = Account }
    enum class Scene { TIKTOK_SOCIAL_IM }
    object Facade {
        lateinit var provider: Provider
        var captures = 0; var wrappedOwner: Any? = null
        @JvmStatic fun LIZ(scene: Scene): Facade { captures++; return this }
        fun LJ() = provider
    }
    class Provider { @JvmField val LJFF = Manager(); init { LJFF.LJII!!.LIZIZ = this }; fun LJIIIZ() = Wrapper(Facade.wrappedOwner ?: this) }
    class Wrapper(provider: Any) { @JvmField val LIZ = provider }
    class Manager { @JvmField val LJI = Any(); @JvmField var LJII: Client? = Client() }
    class Client {
        @JvmField var LIZIZ: Provider? = null
        @JvmField val LJIIIIZZ = Components(this)
        @JvmField val store = Store()
        @JvmField val sender = SendService(this)
        fun getUid() = 11L
        fun isLogin() = true
        fun LIZLLL() = sender
        fun LJIIZILJ() = LJIIIIZZ
        fun LJIJI() = store
    }
    class Components(@JvmField var LIZ: Client) { private val domain = Domain(LIZ); fun getDomain() = domain }
    class Domain(client: Client) { private val terminal = Terminal(client); fun LJ() = terminal }
    class Terminal(@JvmField val LL: Client)
    class Store { val list = linkedMapOf<String, Conv>(); fun LIZLLL() = this; fun LJJJLZIJ(): Map<String, Conv> = list }
    class Conv(private val id: String, private val group: Boolean = false) {
        fun getConversationId() = id
        fun getMemberIds(): List<Long> = listOf(11L, id.substringAfter(":").toLong())
        fun isGroupChat() = group
        fun isThread() = false
        fun isTemp() = false
    }
    class User(private val uid: String, private val follow: Int) {
        fun getUid() = uid; fun getFollowStatus() = follow
        fun isBlock() = false; fun isBlocked() = false; fun isDeleted() = false
    }
    object Contacts {
        var users = mutableListOf<User>()
        @JvmStatic fun LIZ() = Contacts
        fun LIZIZ() = Contacts
        fun getAllFriends(): List<User> = users
    }
    enum class State { ACTIVE, SECONDARY_ACTIVE, EXPIRED, INVALID }
    class Data(val state: State)
    object Streaks {
        var states = mutableMapOf<String, Data>()
        @JvmStatic fun LJ(id: String) = states[id]
        @JvmStatic fun LJIIIIZZ(data: Data, flag: Boolean) = data.state
    }
    object Peer {
        @JvmStatic fun LJI(id: String) = id.substringAfter(":").toLong()
    }
    class Base { @JvmField val id: Long = 77; @JvmField val stickerType: Int = 1 }
    class Item { @JvmField val stickerBase = Base() }
    class Flow {
        fun getValue(): Value? {
            Favorites.flowReads++
            Favorites.beforeValue?.invoke(Favorites.flowReads)
            return if (Favorites.nullState) null else Value(if (Favorites.loading) null else Favorites.items.toList())
        }
    }
    class Value(private val value: Any?) { fun LIZ(): Any? = value }
    open class FavoriteOwner {
        @JvmField val LIZJ = Any()
        fun LIZJ(): String { Favorites.beforeOwner?.invoke(); return Favorites.owner }
    }
    object Favorites : FavoriteOwner() {
        var items = mutableListOf<Item>(); var loads = 0
        var owner = "11"; var loading = false; var afterRefresh: (() -> Unit)? = null
        var flowReads = 0; var beforeValue: ((Int) -> Unit)? = null; var beforeOwner: (() -> Unit)? = null
        var nullFlow = false; var nullState = false
        @JvmStatic fun LJI() = Favorites
        fun getFavouriteStickersFlow(): Flow? = if (nullFlow) null else Flow()
        fun refreshFavouriteStickers(first: Boolean, second: Boolean, source: String) { loads++; afterRefresh?.invoke() }
    }
    class Bytes(private val raw: ByteArray) { fun toByteArray() = raw.clone() }
    class Template { fun encode() = Bytes(byteArrayOf(1, 2, 3)); fun getMessageType() = 700 }
    class Attachment
    class Header
    class TemplateService {
        companion object { var calls = 0; var afterEncode: (() -> Unit)? = null }
        fun LJIILIIL(item: Item, app: Context, a: Attachment?, source: String, h: Header?): Template { calls++; afterEncode?.invoke(); return Template() }
    }
    class Ref
    interface Locator { fun isValid(): Boolean }
    class ConvLocator(@JvmField val LIZ: String) : Locator { override fun isValid() = LIZ.isNotEmpty() }
    interface Content
    class BinaryContent(@JvmField val LIZ: Bytes) : Content
    class HostRequest(val locator: Locator, val kind: Int, val content: Content, val scene: String, val source: String,
        val ext: Map<*, *>?, val local: Map<*, *>?, val persistent: Bytes?, val transient: Bytes?,
        val cache: SparseArray<*>?, val attachments: List<*>?, val ref: Ref?, val mask: Int)
    class Options
    interface Events { fun onEvent(event: Any) }
    class Result { fun LIZJ() = false }
    class SendService(@JvmField val LIZ: Client) {
        companion object { var calls = 0 }
        fun LIZ(request: HostRequest, options: Options, events: Events): Result {
            calls++; assertEquals("dm:22", (request.locator as ConvLocator).LIZ)
            assertEquals(700, request.kind); assertNotNull(request.cache!!.get(2004))
            events.onEvent(Any()) // A pipeline event must never become an ACK.
            return Result()
        }
    }
    internal fun types(): StreakHostPorts.Types {
        val names = mapOf(
            "X.04Do" to Accounts::class.java, "X.03Eo" to Listener::class.java,
            "com.ss.android.ugc.aweme.profile.model.User" to Profile::class.java,
            "X.0BPd" to Scene::class.java, "X.0Bke" to Facade::class.java,
            "X.0Blq" to Wrapper::class.java, "X.0pOJ" to Provider::class.java,
            "X.0pOM" to Manager::class.java, "X.0pNs" to Client::class.java,
            "X.0C5T" to SendService::class.java, "X.0BqQ" to Components::class.java,
            "X.0C24" to Domain::class.java, "X.0EHQ" to Terminal::class.java,
            "X.052v" to Contacts::class.java,
            "com.ss.android.ugc.aweme.im.contacts.api.model.IMUser" to User::class.java,
            "com.bytedance.im.core.conversation.core.model.Conversation" to Conv::class.java,
            "X.0Esm" to Peer::class.java, "X.0F87" to Streaks::class.java, "X.0JC5" to Streaks::class.java,
            "com.ss.android.ugc.aweme.im.streak.api.StreakData" to Data::class.java,
            "X.0HfW" to Favorites::class.java, "X.0Hib" to Value::class.java, "X.0a37" to FavoriteOwner::class.java,
            "com.ss.android.ugc.aweme.im.common.model.StickerItem" to Item::class.java,
            "X.1SiX" to TemplateService::class.java,
            "com.ss.android.ugc.aweme.im.message.template.component.AttachmentComponent" to Attachment::class.java,
            "com.ss.android.ugc.aweme.im.message.template.component.BaseHeaderComponent" to Header::class.java,
            "okio.ByteString" to Bytes::class.java,
            "X.0mTq" to ConvLocator::class.java, "X.0mTr" to Locator::class.java,
            "X.0pLp" to BinaryContent::class.java, "X.0pLd" to Content::class.java,
            "X.0pKu" to HostRequest::class.java, "X.0pTg" to Options::class.java,
            "X.0pLl" to Events::class.java,
            "com.bytedance.im.core.proto.ReferenceInfo" to Ref::class.java)
        return StreakHostPorts.Types { names[it] ?: throw ClassNotFoundException(it) }
    }
    @Test fun realPresetRepositoryPersistsOnlyTrustedFavoriteAndRejectsAbaWithoutSending88488() {
        val client = io.github.meiyongai.toki.provider.ConfigClient
        val storeType = io.github.meiyongai.toki.provider.ConfigStore::class.java
        fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
        fun reset() {
            (field(client.javaClass, "main").get(null) as android.os.Handler).removeCallbacksAndMessages(null)
            for (name in listOf("listeners", "stateListeners"))
                (field(client.javaClass, name).get(null) as MutableCollection<*>).clear()
            for (name in listOf("initialized", "host")) field(client.javaClass, name).set(null, false)
            for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache")) field(client.javaClass, name).set(null, null)
            val store = field(client.javaClass, "store").get(null)
            for (name in listOf("current", "syncError", "local", "remote")) field(storeType, name).set(store, null)
            for (name in listOf("isReady", "host")) field(storeType, name).set(store, false)
        }
        reset()
        try {
            val preferences = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("preset-88488", Context.MODE_PRIVATE)
            preferences.edit().clear().putInt(io.github.meiyongai.toki.provider.ConfigStore.PROTOCOL, 1)
                .putLong(io.github.meiyongai.toki.provider.ConfigStore.REVISION, 1L).putBoolean("streak_enabled", true).commit()
            assertTrue(client.initHost({ preferences }) {})
            work {
                val tracker = StreakHostPorts.Tracker(app, StreakHostPorts.Reflect(types())).also { it.install() }
                val repository = StreakPresetRepository(app, javaClass.classLoader!!) { tracker.openAccount() }
                try {
                    val first = repository.query()
                    assertEquals("ok", first.code); assertNull(first.selectedId)
                    val favorite = first.favorites.single()
                    assertEquals("1:77", favorite.id)
                    val firstOwner = requireNotNull(first.owner)
                    assertEquals("favorite_unavailable", repository.select("untrusted-payload", firstOwner))
                    assertEquals("ok", repository.select(favorite.id, firstOwner))
                    val saved = repository.query()
                    assertEquals(favorite.id, saved.selectedId)
                    assertEquals(favorite.id, repository.query().selectedId)
                    val savedOwner = requireNotNull(saved.owner)
                    assertEquals("account_changed", repository.clear(savedOwner) { false })
                    assertEquals(favorite.id, repository.query().selectedId)
                    assertEquals("ok", repository.clear(savedOwner))
                    assertNull(repository.query().selectedId)
                    val old = repository.query()
                    Account.uid = "33"; Account.event()
                    // Account B is logged in, but this deliberately stale provider
                    // still declares owner A. Do not relabel its cached favorites.
                    val stale = repository.query()
                    assertEquals("favorites_unavailable", stale.code); assertNull(stale.owner)
                    Account.uid = "11"; Account.event()
                    val fresh = repository.query()
                    assertEquals("ok", fresh.code); assertNotEquals(old.owner, fresh.owner)
                    assertEquals("account_changed", repository.select(favorite.id, old.owner!!))
                    assertNull(repository.query().selectedId)
                    assertEquals(0, SendService.calls)
                    val claims = File(home, "toki-streak-v1/claims")
                    assertTrue(claims.isDirectory); assertTrue(claims.listFiles()!!.isEmpty())
                } finally { repository.close() }
            }
        } finally { reset() }
    }

    @Test fun accountLeaseDoesNotCaptureGraphAndReentrantUidAbaCannotOpen88494() = work {
        val tracker = StreakHostPorts.Tracker(app, StreakHostPorts.Reflect(types())).also { it.install() }
        val account = tracker.openAccount()!!
        assertEquals(0, Facade.captures)
        assertEquals("1:77", account.favorites().single().id)
        Account.readUid = { Account.uid = "33"; Account.event(); Account.uid = "11"; Account.event() }
        assertFalse(account.current())
        val fresh = tracker.openAccount()!!
        assertTrue(fresh.session.epoch > account.session.epoch)
        assertNotEquals(fresh.session.loginSession, account.session.loginSession)
        Account.readUid = { Account.uid = "33"; Account.event(); Account.uid = "11"; Account.event() }
        try { tracker.openAccount(); fail("UID read reentered A-B-A") } catch (_: Exception) { }
        assertEquals(0, Facade.captures); assertEquals(0, SendService.calls)
    }
    @Test fun graphReplacementInvalidatesOnlySendingLeaseAndKeepsAccountJournal88494() = work {
        val tracker = StreakHostPorts.Tracker(app, StreakHostPorts.Reflect(types())).also { it.install() }
        val account = tracker.openAccount()!!
        val first = tracker.open()!!
        val journal = File(home, "toki-streak-host-v1/session").readBytes()
        var invalidated = 0; first.onInvalidated { invalidated++ }
        Facade.provider = Provider()
        val next = tracker.open()!!
        assertEquals(1, invalidated); assertFalse(first.ports.isCurrent(first.session))
        assertNull(first.ports.sender(first.session)); assertTrue(account.current())
        assertSame(account.session, next.session); assertSame(first.session, next.session)
        assertArrayEquals(journal, File(home, "toki-streak-host-v1/session").readBytes())
        assertEquals(0, SendService.calls)
    }
    @Test fun strictOpenReportsFixedFailureStagesWithoutAcceptingLegacy88494() = work {
        fun tracker(mapping: StreakHostPorts.Types = types()) = StreakHostPorts.Tracker(app, StreakHostPorts.Reflect(mapping)).also { it.install() }
        val t = tracker()
        Facade.wrappedOwner = Any()
        assertNull(t.open()); assertEquals(StreakHostPorts.Failure.OWNER_NOT_SESSION_SCOPED, StreakHostPorts.lastFailure())
        assertEquals("1:77", t.openAccount()!!.favorites().single().id)
        assertEquals(StreakHostPorts.Failure.OWNER_NOT_SESSION_SCOPED, StreakHostPorts.lastFailure())
        Facade.wrappedOwner = null; Facade.provider.LJFF.LJII = null
        assertNull(t.open()); assertEquals(StreakHostPorts.Failure.CLIENT_UNAVAILABLE, StreakHostPorts.lastFailure())
        Facade.provider = Provider()
        val base = types()
        val domain = tracker(StreakHostPorts.Types { if (it == "X.0C24") Any::class.java else base.load(it) })
        assertNull(domain.open()); assertEquals(StreakHostPorts.Failure.DOMAIN_MISMATCH, StreakHostPorts.lastFailure())
        val missing = tracker(StreakHostPorts.Types { if (it == "X.0BPd") throw ClassNotFoundException() else base.load(it) })
        assertNull(missing.open()); assertEquals(StreakHostPorts.Failure.GRAPH_UNAVAILABLE, StreakHostPorts.lastFailure())
        Account.logged = false
        assertNull(t.open()); assertEquals(StreakHostPorts.Failure.ACCOUNT_NOT_READY, StreakHostPorts.lastFailure())
        Account.logged = true; Account.uid = "011"
        assertNull(t.open()); assertEquals(StreakHostPorts.Failure.UID_INVALID, StreakHostPorts.lastFailure())
        Account.uid = "11"
        File(home, "toki-streak-host-v1/session.pending").writeBytes(byteArrayOf(1))
        assertNull(tracker().open()); assertEquals(StreakHostPorts.Failure.SESSION_JOURNAL, StreakHostPorts.lastFailure())
        assertEquals(0, SendService.calls)
    }
    @Test fun productionAccountEntryRequiresObserverAndRejectsAlias88494() {
        try { StreakHostPorts.openAccount(app, javaClass.classLoader!!); fail("main thread") } catch (_: IllegalStateException) { }
        val alias = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> = if (name == "X.04Do") Accounts::class.java else super.loadClass(name)
        }
        assertNull(work { StreakHostPorts.openAccount(app, alias) })
        assertNull(work { StreakHostPorts.open(app, alias) })
        assertEquals(StreakHostPorts.Failure.ACCOUNT_SERVICE, StreakHostPorts.lastFailure())
        val base = types()
        assertNull(work { StreakHostPorts.openForTest(app, StreakHostPorts.Types {
            if (it == "X.03Eo") throw ClassNotFoundException() else base.load(it)
        }).second })
        assertEquals(StreakHostPorts.Failure.ACCOUNT_OBSERVER, StreakHostPorts.lastFailure())
        Account.denyObserver = true
        work {
            assertNull(StreakHostPorts.openForTest(app, types()).second)
            assertEquals(StreakHostPorts.Failure.ACCOUNT_OBSERVER, StreakHostPorts.lastFailure())
        }
        assertFalse(File(home, "toki-streak-host-v1").exists()); assertEquals(0, SendService.calls)
    }

    @Test fun deliveredCallbackCannotHideBehindAccountCommitGate88494() = work {
        val tracker = StreakHostPorts.Tracker(app, StreakHostPorts.Reflect(types())).also { it.install() }
        val account = tracker.openAccount()!!
        val entered = java.util.concurrent.CountDownLatch(1)
        val finished = java.util.concurrent.CountDownLatch(1)
        Account.listeners.add(0, object : Listener {
            override fun C0(code: Int, old: Profile?, new: Profile?) { entered.countDown() }
        })
        val callback = Thread({ try { Account.event() } finally { finished.countDown() } }, "account-callback-test")
        try {
            synchronized(tracker.gate) {
                callback.start()
                assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS))
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2)
                while (callback.state != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.yield()
                assertEquals(Thread.State.BLOCKED, callback.state)
                assertFalse("the callback sequence must advance before waiting for disk/commit", account.current())
            }
        } finally { assertTrue(finished.await(2, java.util.concurrent.TimeUnit.SECONDS)); callback.join(2000) }
        assertFalse(callback.isAlive); assertFalse(account.current())
        assertNotEquals(account.session.loginSession, tracker.openAccount()!!.session.loginSession)
        assertEquals(0, Facade.captures); assertEquals(0, SendService.calls)
    }

}
