package io.github.meiyongai.toki.provider

import android.app.Application
import android.content.*
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.*
import androidx.core.content.ContextCompat
import io.github.meiyongai.toki.hook.streak.StreakHostPorts
import io.github.meiyongai.toki.hook.streak.StreakPresetRepository
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.*

/** Production receiver/client only; bombs forbid send/claim storage and invalid mutations. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
@LooperMode(LooperMode.Mode.PAUSED)
class StreakSettingsBridgeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val main get() = shadowOf(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val handles = mutableListOf<AutoCloseable>()
    private val changes = AtomicInteger()
    private lateinit var preferences: SharedPreferences
    private lateinit var backend: BombBackend
    private lateinit var sender: ClientContext
    private lateinit var host: Context
    private var executor: java.util.concurrent.ThreadPoolExecutor? = null

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun resetConfig() {
        (field(ConfigClient::class.java, "main").get(null) as Handler).removeCallbacksAndMessages(null)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        val store = field(ConfigClient::class.java, "store").get(null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
    }
    @Before fun setup() {
        resetConfig()
        preferences = app.getSharedPreferences("settings-bridge-config", Context.MODE_PRIVATE)
        preferences.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, 1L)
            .putBoolean("streak_enabled", true).commit()
        assertTrue(ConfigClient.initHost({ preferences }) {})
        backend = BombBackend()
        sender = ClientContext(app)
        host = object : ContextWrapper(app) {
            override fun getPackageName() = StreakSettingsBridge.HOST
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): java.io.File = error("settings bridge must not open claim or send storage")
        }
        senderPermission(true)
    }

    // Robolectric 4.17 checks manifest requests before dynamic grants, and grants
    // the test app any requested permission regardless of its requested flags.
    // Revoke only this request as well as its dynamic grant; preserve other permissions.
    private fun senderPermission(granted: Boolean) {
        val info = checkNotNull(shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName))
        val permission = HookDiagnostics.PERMISSION
        val permissions = info.requestedPermissions.orEmpty()
        val oldFlags = info.requestedPermissionsFlags
        val keep = permissions.indices.filter { permissions[it] != permission }
        val names = keep.map { permissions[it] }.toMutableList()
        val flags = keep.map { oldFlags?.getOrNull(it) ?: PackageInfo.REQUESTED_PERMISSION_GRANTED }.toMutableList()
        if (granted) {
            names.add(permission)
            flags.add(PackageInfo.REQUESTED_PERMISSION_GRANTED)
        }
        info.requestedPermissions = names.toTypedArray()
        info.requestedPermissionsFlags = flags.toIntArray()
        if (granted) shadowOf(app).grantPermissions(HookDiagnostics.PERMISSION)
        else shadowOf(app).denyPermissions(HookDiagnostics.PERMISSION)
        val expected = if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        assertEquals(expected, app.packageManager.checkPermission(HookDiagnostics.PERMISSION, app.packageName))
        assertEquals(expected, app.checkPermission(HookDiagnostics.PERMISSION, Process.myPid(), Process.myUid()))
    }

    private fun register(): AutoCloseable {
        val handle = StreakSettingsBridge.register(host, backend) { changes.incrementAndGet() }
        handles.add(handle)
        executor = handle.javaClass.declaredFields.firstNotNullOfOrNull {
            it.isAccessible = true
            it.get(handle) as? java.util.concurrent.ThreadPoolExecutor
        }
        assertNotNull("capture the real bridge worker, never replace it", executor)
        return handle
    }
    private fun drainUntil(message: String, ready: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (!ready() && System.nanoTime() < deadline) { main.idle(); Thread.yield() }
        main.idle()
        assertTrue(message, ready())
    }
    private fun idleWorker() = drainUntil("bridge worker did not settle") {
        val thread = backend.worker.get()
        executor?.activeCount != 1 && (thread == null || thread.state in setOf(
            Thread.State.WAITING, Thread.State.TIMED_WAITING, Thread.State.TERMINATED))
    }
    private fun client(block: suspend () -> StreakSettingsBridge.Result): StreakSettingsBridge.Result {
        val result = scope.async(start = CoroutineStart.UNDISPATCHED) { block() }
        drainUntil("ordered client reply missing") { result.isCompleted }
        val value = runBlocking { result.await() }
        idleWorker()
        return value
    }
    private fun packet(command: String, token: String? = null, id: String? = null) = Bundle().apply {
        putString("command", command); token?.let { putString("token", it) }; id?.let { putString("id", it) }
    }
    private fun raw(extras: Bundle): Bundle {
        val reply = AtomicReference<Bundle?>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { reply.set(getResultExtras(false) ?: Bundle()) }
        }
        sender.sendOrderedBroadcast(Intent(StreakSettingsBridge.ACTION).setPackage(StreakSettingsBridge.HOST)
            .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY).putExtras(extras), null, receiver,
            Handler(Looper.getMainLooper()), 0, null, null)
        drainUntil("raw ordered reply missing") { reply.get() != null }
        idleWorker()
        return reply.get()!!
    }
    @After fun cleanup() {
        backend.release.countDown()
        handles.asReversed().forEach { it.close() }
        scope.cancel()
        executor?.awaitTermination(2, TimeUnit.SECONDS)
        main.idle()
        resetConfig()
        assertNull("no Activity launch", shadowOf(app).nextStartedActivity)
        assertNull("no Service launch", shadowOf(app).nextStartedService)
    }

    private class ClientContext(base: Context) : ContextWrapper(base) {
        val permissions = mutableListOf<String?>()
        val intents = mutableListOf<Intent>()
        override fun sendOrderedBroadcast(intent: Intent, receiverPermission: String?, resultReceiver: BroadcastReceiver?,
            scheduler: Handler?, initialCode: Int, initialData: String?, initialExtras: Bundle?) {
            permissions.add(receiverPermission); intents.add(Intent(intent))
            super.sendOrderedBroadcast(intent, receiverPermission, resultReceiver, scheduler, initialCode, initialData, initialExtras)
        }
    }
    private class BombBackend : StreakSettingsBridge.Backend {
        val queries = AtomicInteger(); val selects = AtomicInteger(); val clears = AtomicInteger(); val closes = AtomicInteger()
        val selected = AtomicReference<String?>()
        val worker = AtomicReference<Thread?>()
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        @Volatile var hold = false
        @Volatile var failQuery = false
        @Volatile var allowMutations = false
        override fun query(): StreakPresetRepository.View {
            check(Looper.myLooper() != Looper.getMainLooper())
            worker.set(Thread.currentThread()); queries.incrementAndGet(); entered.countDown()
            if (hold) check(release.await(2, TimeUnit.SECONDS))
            if (failQuery) throw IllegalStateException("host unavailable")
            return StreakPresetRepository.View("ok", "owner-A", selected.get(), selected.get()?.let { "Favorite label" },
                listOf(StreakHostPorts.Favorite("1:77", "trusted-host-template", "Favorite label")))
        }
        override fun select(id: String, owner: String, active: () -> Boolean): String {
            check(allowMutations) { "unexpected select: no sender or claim may be reached" }
            assertEquals("owner-A", owner); assertEquals("1:77", id); assertTrue(active())
            check(Looper.myLooper() != Looper.getMainLooper())
            selects.incrementAndGet(); selected.set(id); return "ok"
        }
        override fun clear(owner: String, active: () -> Boolean): String {
            check(allowMutations) { "unexpected clear: no sender or claim may be reached" }
            assertEquals("owner-A", owner); assertTrue(active())
            check(Looper.myLooper() != Looper.getMainLooper())
            clears.incrementAndGet(); selected.set(null); return "ok"
        }
        override fun close() { closes.incrementAndGet() }
        fun sender(): Nothing = error("settings cannot construct a sender")
        fun claim(): Nothing = error("settings cannot acquire a send claim")
    }

    @Test fun registrationRequiresSignedSenderAndClientUsesNoReceiverPermission() {
        register()
        val entry = shadowOf(app).registeredReceivers.single { it.intentFilter.hasAction(StreakSettingsBridge.ACTION) }
        assertEquals(HookDiagnostics.PERMISSION, entry.broadcastPermission)
        if (Build.VERSION.SDK_INT >= 33)
            assertEquals(ContextCompat.RECEIVER_EXPORTED, entry.flags and ContextCompat.RECEIVER_EXPORTED)
        else assertEquals(0, entry.flags and ContextCompat.RECEIVER_NOT_EXPORTED)
        assertEquals(0, backend.queries.get())
        entry.broadcastReceiver.onReceive(host, Intent("unrelated"))
        entry.broadcastReceiver.onReceive(host, Intent(StreakSettingsBridge.ACTION))
        assertEquals(0, backend.queries.get())
        senderPermission(false)
        assertEquals("host_not_running", client { StreakSettingsBridge.query(sender) }.code)
        assertEquals(0, backend.queries.get())
        senderPermission(true)
        assertEquals("ok", client { StreakSettingsBridge.query(sender) }.code)
        assertEquals(1, backend.queries.get())
        assertTrue(sender.permissions.isNotEmpty()); assertTrue(sender.permissions.all { it == null })
        sender.intents.forEach {
            assertEquals(StreakSettingsBridge.ACTION, it.action)
            assertEquals(StreakSettingsBridge.HOST, it.`package`)
            assertTrue(it.flags and Intent.FLAG_RECEIVER_REGISTERED_ONLY != 0)
        }
    }
    @Test fun interactiveQuerySelectionAndClearUseForegroundPriorityWithoutRetriesOrLaunches() {
        register(); backend.allowMutations = true
        val first = client { StreakSettingsBridge.query(sender) }
        assertEquals("ok", first.code)
        assertEquals("ok", client { StreakSettingsBridge.select(sender, first.token!!, "1:77") }.code)
        val current = client { StreakSettingsBridge.query(sender) }
        assertEquals("1:77", current.selectedId)
        assertEquals("ok", client { StreakSettingsBridge.clear(sender, current.token!!) }.code)
        assertEquals(4, sender.intents.size)
        sender.intents.forEach { intent ->
            assertTrue("visible settings must not use the deferred background queue",
                intent.flags and Intent.FLAG_RECEIVER_FOREGROUND != 0)
            assertTrue(intent.flags and Intent.FLAG_RECEIVER_REGISTERED_ONLY != 0)
            assertEquals(StreakSettingsBridge.HOST, intent.`package`)
            assertEquals(StreakSettingsBridge.ACTION, intent.action)
        }
        assertEquals(listOf("query", "select", "query", "clear"), sender.intents.map { it.getStringExtra("command") })
        assertEquals(2, backend.queries.get()); assertEquals(1, backend.selects.get()); assertEquals(1, backend.clears.get())
        assertEquals(2, changes.get()); assertNull(backend.selected.get())
        assertTrue(sender.permissions.all { it == null })
        assertNull(shadowOf(app).nextStartedActivity); assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun absentHostRegistrationCannotReturnSuccessOrReachBackend() {
        assertTrue(shadowOf(app).registeredReceivers.none { it.intentFilter.hasAction(StreakSettingsBridge.ACTION) })
        assertEquals("host_not_running", client { StreakSettingsBridge.query(sender) }.code)
        val token = "00000000-0000-0000-0000-000000000001"
        assertEquals("host_not_running", client { StreakSettingsBridge.select(sender, token, "1:77") }.code)
        assertEquals("host_not_running", client { StreakSettingsBridge.clear(sender, token) }.code)
        assertEquals(0, backend.queries.get()); assertEquals(0, backend.selects.get()); assertEquals(0, backend.clears.get())
        assertEquals(0, changes.get()); assertTrue(sender.permissions.all { it == null })
    }

    @Test fun unsignedQuerySelectAndClearCannotReadOrMutateEvenWithPreviouslyValidToken() {
        register(); backend.allowMutations = true
        val valid = client { StreakSettingsBridge.query(sender) }
        assertEquals("ok", valid.code); assertNotNull(valid.token); assertEquals(1, backend.queries.get())
        senderPermission(false)
        assertEquals("host_not_running", client { StreakSettingsBridge.query(sender) }.code)
        assertEquals("host_not_running", client { StreakSettingsBridge.select(sender, valid.token!!, "1:77") }.code)
        assertEquals("host_not_running", client { StreakSettingsBridge.clear(sender, valid.token!!) }.code)
        assertEquals(1, backend.queries.get()); assertEquals(0, backend.selects.get()); assertEquals(0, backend.clears.get())
        assertEquals(0, changes.get()); assertNull(backend.selected.get())
        senderPermission(true)
        val recovered = client { StreakSettingsBridge.query(sender) }
        assertEquals("ok", recovered.code); assertNotEquals(valid.token, recovered.token)
        assertEquals("ok", client { StreakSettingsBridge.select(sender, recovered.token!!, "1:77") }.code)
        assertEquals(1, backend.selects.get()); assertEquals(0, backend.clears.get()); assertEquals(1, changes.get())
        assertTrue(sender.permissions.all { it == null })
    }

    @Test fun realClientQuerySelectClearConsumesTokensAndOnlyExportsLabelsAndIds() {
        register(); backend.allowMutations = true
        val first = client { StreakSettingsBridge.query(sender) }
        assertEquals("ok", first.code); assertEquals(36, first.token!!.length)
        assertEquals(listOf(StreakSettingsBridge.Favorite("1:77", "Favorite label")), first.favorites)
        assertNull(first.selectedId)
        assertEquals("ok", client { StreakSettingsBridge.select(sender, first.token!!, "1:77") }.code)
        assertEquals("invalid_request", client { StreakSettingsBridge.select(sender, first.token!!, "1:77") }.code)
        val current = client { StreakSettingsBridge.query(sender) }
        assertNotEquals(first.token, current.token); assertEquals("1:77", current.selectedId)
        assertEquals("Favorite label", current.selectedLabel)
        assertEquals("ok", client { StreakSettingsBridge.clear(sender, current.token!!) }.code)
        assertEquals("invalid_request", client { StreakSettingsBridge.clear(sender, current.token!!) }.code)
        assertNull(client { StreakSettingsBridge.query(sender) }.selectedId)
        assertEquals(1, backend.selects.get()); assertEquals(1, backend.clears.get()); assertEquals(2, changes.get())
        val wire = raw(packet("query"))
        assertTrue(wire.keySet().all { it in setOf("code", "token", "selected_id", "selected_label", "favorite_ids", "favorite_labels") })
        assertFalse(wire.toString().contains("trusted-host-template"))
        assertEquals(listOf("1:77"), wire.getStringArrayList("favorite_ids"))
    }
    @Test fun unknownCommandsPayloadAndWrongRequestTypesAreRejectedWithoutMutations() {
        register()
        val token = client { StreakSettingsBridge.query(sender) }.token!!
        val requests = listOf(packet("query").apply { putString("payload", "forged") },
            packet("select", token, "1:77").apply { putString("payload", "forged") }, packet("send"),
            Bundle().apply { putInt("command", 7) }, packet("select", token, "1:77").apply { putInt("token", 9) },
            packet("select", token, "1:77").apply { putInt("id", 9) },
            packet("clear", token).apply { putParcelable("token", Intent("bad")) },
            packet("clear", "not-a-token"))
        requests.forEach { assertEquals("invalid_request", raw(it).getString("code")) }
        assertEquals(0, backend.selects.get()); assertEquals(0, backend.clears.get())
        assertEquals(0, changes.get())
        assertEquals("ok", client { StreakSettingsBridge.query(sender) }.code)
    }

    @Test fun disabledOrUnavailableConfigurationCannotReachMutationBackend() {
        register()
        val old = client { StreakSettingsBridge.query(sender) }.token!!
        preferences.edit().putLong(ConfigStore.REVISION, 2L).putBoolean("streak_enabled", false).commit()
        main.idle()
        assertEquals("invalid_request", client { StreakSettingsBridge.select(sender, old, "1:77") }.code)
        val disabled = client { StreakSettingsBridge.query(sender) }.token!!
        assertEquals("feature_off", client { StreakSettingsBridge.clear(sender, disabled) }.code)
        preferences.edit().putInt(ConfigStore.PROTOCOL, 0).commit(); main.idle()
        val token = client { StreakSettingsBridge.query(sender) }.token!!
        assertEquals("config_unavailable", client { StreakSettingsBridge.clear(sender, token) }.code)
        assertEquals(0, backend.selects.get()); assertEquals(0, backend.clears.get()); assertEquals(0, changes.get())
    }
    @Test fun closingRegistrationCompletesPendingQueryAndLateWorkerCannotPublishOrMutate() {
        val handle = register(); backend.hold = true
        val pending = scope.async(start = CoroutineStart.UNDISPATCHED) { StreakSettingsBridge.query(sender) }
        main.idle()
        assertTrue(backend.entered.await(2, TimeUnit.SECONDS))
        handle.close()
        drainUntil("close must finish the ordered reply") { pending.isCompleted }
        assertEquals("selection_unknown", runBlocking { pending.await() }.code)
        backend.release.countDown(); idleWorker()
        assertEquals("host_not_running", client { StreakSettingsBridge.query(sender) }.code)
        assertEquals(1, backend.queries.get()); assertEquals(0, backend.selects.get()); assertEquals(0, backend.clears.get())
        assertEquals(0, changes.get()); assertTrue(backend.closes.get() >= 1)
        assertTrue(shadowOf(app).registeredReceivers.none { it.intentFilter.hasAction(StreakSettingsBridge.ACTION) })
    }
    @Test fun backendExceptionReturnsUnavailableAndFollowingQueryStillWorks() {
        register(); backend.failQuery = true
        assertEquals("unavailable", client { StreakSettingsBridge.query(sender) }.code)
        backend.failQuery = false
        assertEquals("ok", client { StreakSettingsBridge.query(sender) }.code)
        assertEquals(0, backend.selects.get()); assertEquals(0, backend.clears.get()); assertEquals(0, changes.get())
    }

    @Test fun malformedResultTypesCompleteClientSafelyAndNextReplyStillWorks() {
        var reply = Bundle()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { setResultExtras(Bundle(reply)) }
        }
        ContextCompat.registerReceiver(host, receiver, IntentFilter(StreakSettingsBridge.ACTION),
            HookDiagnostics.PERMISSION, null, ContextCompat.RECEIVER_EXPORTED)
        handles.add(AutoCloseable { host.unregisterReceiver(receiver) })
        val malformed = listOf(Bundle().apply { putInt("code", 9) },
            Bundle().apply { putString("code", "ok"); putParcelable("token", Intent("bad")) },
            Bundle().apply { putString("code", "ok"); putInt("selected_id", 5) },
            Bundle().apply { putString("code", "ok"); putString("favorite_ids", "not-a-list") },
            Bundle().apply { putString("code", "ok"); putIntegerArrayList("favorite_ids", arrayListOf(1));
                putStringArrayList("favorite_labels", arrayListOf("bad element")) })
        malformed.forEach {
            reply = it
            val rejected = client { StreakSettingsBridge.query(sender) }
            assertEquals("unavailable", rejected.code); assertNull(rejected.token); assertTrue(rejected.favorites.isEmpty())
        }
        reply = Bundle().apply { putString("code", "ok") }
        assertEquals("ok", client { StreakSettingsBridge.query(sender) }.code)
        assertTrue(sender.permissions.all { it == null })
    }
}
