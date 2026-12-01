package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.Bundle
import android.os.Handler
import io.github.meiyongai.toki.hook.streak.StreakRuntime
import io.github.meiyongai.toki.hook.streak.StreakFloatingButton
import io.github.meiyongai.toki.hook.streak.StreakHostPorts
import io.github.meiyongai.toki.hook.streak.StreakHostPortsTest
import io.github.meiyongai.toki.hook.streak.StreakPresetRepository
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import io.github.meiyongai.toki.provider.HookDiagnostics
import io.github.meiyongai.toki.provider.StreakSettingsBridge
import kotlinx.coroutines.*
import io.github.meiyongai.toki.model.streak.StreakBatchCoordinator
import org.robolectric.Shadows.shadowOf
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.lang.ref.WeakReference
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Production init + captured real registration callbacks, never private helper calls. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class StreakFeatureTest {
    class InboxFixture88481 {
        var actual: View? = null
        var resumed = false
        var hidden = false
        var added = true
        fun getView(): View? = actual
        fun isResumed() = resumed
        fun isHidden() = hidden
        fun isAdded() = added
        fun onViewCreated(view: View, state: Bundle?) { actual = view }
        fun onResume() { resumed = true }
        fun onPause() { resumed = false }
        fun onHiddenChanged(value: Boolean) { hidden = value }
        fun onDestroyView() { actual = null }
    }
    class OverrideRoot88481(context: Context) : FrameLayout(context) {
        override fun dispatchTouchEvent(event: MotionEvent) = super.dispatchTouchEvent(event)
    }
    private class Recorder : StreakFeature.Delegate {
        val calls = mutableListOf<String>()
        var refreshCount = 0
        var buttonVisibleForTest = true
        override fun setButtonVisible(visible: Boolean) { ui(); buttonVisibleForTest = visible }
        var stateListenerForTest: ((StreakRuntime.Readiness) -> Unit)? = null
        override fun refresh() { ui(); refreshCount++ }
        override fun setStateListener(listener: ((StreakRuntime.Readiness) -> Unit)?) { ui(); stateListenerForTest = listener }
        private fun ui() = assertSame(Looper.getMainLooper(), Looper.myLooper())
        override fun changeAccount(session: StreakRuntime.Session?) {
            ui(); calls += if (session == null) "logout" else "account:" + session.account
        }
        override fun presetSelection(id: String, payload: String) { ui(); calls += "select:" + id }
        override fun clearSelection() { ui(); calls += "clear" }

        var root = WeakReference<FrameLayout>(null)
        var event: MotionEvent? = null
        var pointers = 0
        var failObserve = false
        var failDeactivate = false
        override fun attach(root: FrameLayout) { calls += "attach"; this.root = WeakReference(root) }
        override fun activate() { calls += "activate" }
        override fun deactivate() {
            calls += "deactivate"
            if (failDeactivate) throw IllegalStateException("fixture fence")
        }
        override fun beforeRootDispatch(root: FrameLayout, event: MotionEvent) {
            assertSame(this.root.get(), root)
            calls += "observe"; this.event = event; pointers = event.pointerCount
            if (failObserve) throw IllegalStateException("fixture observation")
        }
        override fun close() { calls += "close"; root.clear() }
    }
    private lateinit var activity: Activity
    private lateinit var stage: FrameLayout
    private val hooks = linkedMapOf<Method, XposedInterface.Hooker>()
    private val unhooked = mutableListOf<Method>()
    private val records = mutableListOf<Recorder>()
    private lateinit var module: TokiModule
    private var failRegistration: String? = null
    private val loader get() = javaClass.classLoader!!
    private val windowVisible = "robolectric.areWindowsMarkedVisible"
    private var previousWindowVisible: String? = null
    @Before fun setup() {
        previousWindowVisible = System.getProperty(windowVisible)
        System.setProperty(windowVisible, "true")
        resetRuntime()
        HookRuntime.start("inbox-88481-fixture") { _, _ -> }
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = FrameLayout(activity)
        activity.setContentView(stage)
        val framework = proxy(XposedInterface::class.java) { method, args ->
            when (method.name) {
                "log" -> null
                "hook" -> {
                    val executable = args!![0] as Executable
                    check(executable is Method)
                    if (executable.name == failRegistration) throw IllegalStateException("fixture register")
                    proxy(method.returnType) { option, options ->
                        when (option.name) {
                            "intercept" -> {
                                check(hooks.put(executable, options!![0] as XposedInterface.Hooker) == null)
                                proxy(option.returnType) { handle, _ -> when (handle.name) {
                                    "unhook" -> { unhooked += executable; null }
                                    "getExecutable" -> executable
                                    else -> error(handle.name)
                                } }
                            }
                            else -> error(option.name)
                        }
                    }
                }
                else -> error(method.name)
            }
        } as XposedInterface
        module = TokiModule().apply { attachFramework(framework) {} }
    }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    private fun call(owner: Any, method: Method, args: List<Any?> = emptyList(),
        original: () -> Any?): Any? {
        var proceeds = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, parameters ->
            when (access.name) {
                "getThisObject" -> owner
                "getArgs" -> args
                "proceed" -> {
                    assertTrue("must use untouched no-argument proceed", parameters.isNullOrEmpty())
                    proceeds++; original()
                }
                else -> error(access.name)
            }
        } as XposedInterface.Chain
        return hooks.getValue(method).intercept(chain).also {
            assertEquals("exactly one original invocation", 1, proceeds)
        }
    }
    private fun life(owner: InboxFixture88481, name: String, vararg args: Any?,
        during: (() -> Unit)? = null) {
        val method = InboxFixture88481::class.java.declaredMethods.single { it.name == name }
        call(owner, method, args.toList()) {
            during?.invoke(); method.invoke(owner, *args)
        }
    }
    private fun layout() {
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 400, 800)
        decor.viewTreeObserver.dispatchOnPreDraw()
    }
    private fun root(custom: Boolean = false): FrameLayout =
        (if (custom) OverrideRoot88481(activity) else FrameLayout(activity)).also {
            stage.addView(it, FrameLayout.LayoutParams(300, 500)); layout()
        }
    private fun enter(owner: InboxFixture88481, root: View) {
        life(owner, "onViewCreated", root, null)
        life(owner, "onResume")
    }
    private fun dispatch(root: FrameLayout, event: MotionEvent, original: () -> Any? = { true }): Any? =
        call(root, root.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java), listOf(event), original)
    private fun event(count: Int = 1, action: Int = MotionEvent.ACTION_DOWN): MotionEvent {
        val properties = Array(count) { n -> MotionEvent.PointerProperties().apply {
            id = n; toolType = MotionEvent.TOOL_TYPE_FINGER
        } }
        val coords = Array(count) { n -> MotionEvent.PointerCoords().apply {
            x = 10f + n * 50; y = 20f; pressure = 1f; size = 1f
        } }
        return MotionEvent.obtain(1L, 2L, action, count, properties, coords,
            0, 0, 1f, 1f, 0, 0, 0, 0)
    }
    private class Host : StreakFeature.Binding {
        override val session = StreakRuntime.Session("account-A", 7, "login-A")
        @Volatile var current = true
        var listener: (() -> Unit)? = null
        var closeCount = 0
        var favoritesRead = 0
        var recipientsRead = 0
        var senderRead = 0
        var verified = 0
        override val ports = object : StreakRuntime.HostPorts {
            override fun isCurrent(expected: StreakRuntime.Session): Boolean {
                assertNotSame(Looper.getMainLooper(), Looper.myLooper()); return current
            }
            override fun eligibleRecipients(expected: StreakRuntime.Session): List<StreakBatchCoordinator.Recipient> {
                recipientsRead++; return emptyList()
            }
            override fun verifiedSticker(expected: StreakRuntime.Session, id: String, payload: String): Boolean {
                verified++; return false
            }
            override fun sender(expected: StreakRuntime.Session): StreakRuntime.BoundSender? { senderRead++; return null }
        }
        override fun favorites(): List<StreakSelectionDialog.Item> {
            assertNotSame(Looper.getMainLooper(), Looper.myLooper()); favoritesRead++
            return listOf(StreakSelectionDialog.Item("sticker", "opaque", "收藏一"))
        }
        override fun onInvalidated(listener: () -> Unit): AutoCloseable {
            this.listener = listener
            if (!current) listener()
            return AutoCloseable { this.listener = null }
        }
        fun invalidate() { current = false; listener?.invoke() }
        override fun close() { current = false; closeCount++ }
    }
    private val hosts = mutableListOf<Host>()
    private var openHost: () -> StreakFeature.Binding? = { Host().also { hosts += it } }
    private val configuration = StreakFeature.ConfigurationGate(true)
    private var adoptedPorts: StreakRuntime.HostPorts? = null
    private fun install() {
        StreakFeature.install(module, loader, { context ->
            assertSame(activity.applicationContext, context)
            assertNotSame(Looper.getMainLooper(), Looper.myLooper())
            openHost()
        }, { context, ports ->
            adoptedPorts = ports
            assertSame(activity.applicationContext, context)
            assertSame(Looper.getMainLooper(), Looper.myLooper())
            Recorder().also { records += it }
        }, InboxFixture88481::class.java, configuration)
    }
    private fun eventually(check: () -> Boolean) {
        val until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.yield()
        }
        assertTrue("asynchronous assembly did not settle", check())
    }
    private fun assertNoHostPicker(root: FrameLayout) {
        assertTrue((0 until root.childCount).none { root.getChildAt(it) is android.widget.Button })
        assertTrue(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()?.isShowing != true)
    }
    private fun hand(root: FrameLayout) = (0 until root.childCount).map { root.getChildAt(it) }
        .filterIsInstance<StreakFloatingButton>().single()
    private fun handEvent(root: FrameLayout, down: Long, action: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, y, 0)
        try { assertTrue(dispatch(root, e) { root.dispatchTouchEvent(e) } as Boolean) }
        finally { e.recycle() }
    }
    private fun dragHand(root: FrameLayout) {
        val button = hand(root); val down = android.os.SystemClock.uptimeMillis()
        handEvent(root, down, MotionEvent.ACTION_DOWN, button.x + button.width / 2f, button.y + button.height / 2f)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 1L))
        handEvent(root, down, MotionEvent.ACTION_MOVE, 30f, root.height - 30f)
        handEvent(root, down, MotionEvent.ACTION_UP, 30f, root.height - 30f)
    }
    private fun resetSettingsConfig() {
        fun f(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
        (f(ConfigClient::class.java, "main").get(null) as Handler).removeCallbacksAndMessages(null)
        for (name in listOf("listeners", "stateListeners"))
            (f(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) f(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            f(ConfigClient::class.java, name).set(null, null)
        val store = f(ConfigClient::class.java, "store").get(null)
        for (name in listOf("current", "syncError", "local", "remote")) f(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) f(ConfigStore::class.java, name).set(store, false)
    }
    /** Real selection-only bridge/repository, with existing external-host fixtures.
     * No Adapter sending binding is needed to query/select/clear a preset. */
    private inner class ModuleSettings : AutoCloseable {
        private val fixture = StreakHostPortsTest().also { it.setup() }
        private val host = fixture.app
        private val preferences = activity.getSharedPreferences("entry-drag-88508", Context.MODE_PRIVATE)
        private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        private fun <T> work(block: () -> T): T = worker.submit<T> { block() }.get()
        private val tracker = work { StreakHostPorts.Tracker(host, StreakHostPorts.Reflect(fixture.types())).also { it.install() } }
        private val repository = StreakPresetRepository(host, loader) { tracker.openAccount() }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        private val registration: AutoCloseable
        private var bridgeWorker: java.util.concurrent.ThreadPoolExecutor? = null
        init {
            resetSettingsConfig()
            assertTrue(preferences.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, 1L)
                .putBoolean("streak_enabled", true).commit())
            assertTrue(ConfigClient.initHost({ preferences }) {})
            val app = activity.application
            val info = checkNotNull(shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName))
            val names = info.requestedPermissions.orEmpty().toMutableList()
            val flags = names.indices.map { info.requestedPermissionsFlags?.getOrNull(it)
                ?: android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED }.toMutableList()
            if (HookDiagnostics.PERMISSION !in names) {
                names.add(HookDiagnostics.PERMISSION); flags.add(android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED)
            }
            info.requestedPermissions = names.toTypedArray(); info.requestedPermissionsFlags = flags.toIntArray()
            shadowOf(app).grantPermissions(HookDiagnostics.PERMISSION)
            registration = StreakSettingsBridge.register(host, object : StreakSettingsBridge.Backend {
                override fun query() = repository.query()
                override fun select(id: String, owner: String, active: () -> Boolean) = repository.select(id, owner, active)
                override fun clear(owner: String, active: () -> Boolean) = repository.clear(owner, active)
                override fun close() = repository.close()
            }) { configuration.selectionChanged() }
            bridgeWorker = registration.javaClass.declaredFields.firstNotNullOfOrNull {
                it.isAccessible = true; it.get(registration) as? java.util.concurrent.ThreadPoolExecutor
            }
            assertNotNull(bridgeWorker)
        }
        private fun request(block: suspend () -> StreakSettingsBridge.Result): StreakSettingsBridge.Result {
            val pending = scope.async(start = CoroutineStart.UNDISPATCHED) { block() }
            eventually { pending.isCompleted }
            val value = runBlocking { pending.await() }
            eventually { bridgeWorker?.activeCount == 0 }
            shadowOf(Looper.getMainLooper()).idle()
            return value
        }
        fun query() = request { StreakSettingsBridge.query(activity) }
        fun select(token: String) = request { StreakSettingsBridge.select(activity, token, "1:77") }
        fun clear(token: String) = request { StreakSettingsBridge.clear(activity, token) }
        fun changeAccount() = work { StreakHostPortsTest.Account.uid = "33"; StreakHostPortsTest.Account.event() }
        fun disable() {
            preferences.edit().putLong(ConfigStore.REVISION, 2L).putBoolean("streak_enabled", false).commit()
            shadowOf(Looper.getMainLooper()).idle()
        }
        override fun close() {
            registration.close(); scope.cancel(); worker.shutdownNow(); resetSettingsConfig()
            assertEquals(0, StreakHostPortsTest.SendService.calls)
            val claims = java.io.File(fixture.home, "toki-streak-v1/claims")
            assertTrue(!claims.exists() || claims.listFiles()!!.isEmpty())
        }
    }
    private fun withModuleSettings(block: (ModuleSettings) -> Unit) {
        val settings = ModuleSettings()
        try { block(settings) } finally { settings.close() }
    }
    @Test fun realRegistrationIsLazyAndMainResumeAdoptsBackgroundBindingInOrder() {
        install(); assertEquals(5, hooks.size); assertTrue(hosts.isEmpty())
        val owner = InboxFixture88481(); val root = root()
        life(owner, "onViewCreated", root, null)
        assertTrue(hosts.isEmpty()); life(owner, "onResume")
        eventually { records.size == 1 }
        assertEquals(listOf("account:account-A", "attach", "activate"), records.single().calls)
        assertNoHostPicker(root); assertEquals(0, root.childCount)
    }
    @Test fun pauseFencesBeforeHostAndReentryUsesFreshRuntime() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val first = records.single()
        life(owner, "onPause") { assertEquals(listOf("deactivate", "close"), first.calls.takeLast(2)) }
        assertEquals(0, root.childCount)
        life(owner, "onResume"); eventually { records.size == 2 }
        assertNotSame(first, records.last()); assertEquals(2, hosts.size)
        life(owner, "onDestroyView"); assertEquals("close", records.last().calls.last())
    }
    @Test fun invalidationOnBackgroundImmediatelyFencesDispatchBeforeMainCleanup() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single()
        Thread { hosts.single().invalidate() }.apply { start(); join() }
        val event = event()
        try { assertEquals(false, dispatch(root, event) { false }) } finally { event.recycle() }
        assertFalse(record.calls.contains("observe"))
        life(owner, "onPause")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("close", record.calls.last()); assertEquals(1, records.size)
    }
    @Test fun lateBackgroundBindingAfterPauseIsClosedWithoutCreatingRuntime() {
        val started = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val returned = java.util.concurrent.CountDownLatch(1)
        val host = Host()
        openHost = { started.countDown(); check(release.await(10, java.util.concurrent.TimeUnit.SECONDS)); returned.countDown(); host }
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        assertTrue(started.await(10, java.util.concurrent.TimeUnit.SECONDS))
        life(owner, "onPause"); release.countDown()
        assertTrue(returned.await(10, java.util.concurrent.TimeUnit.SECONDS))
        eventually { host.closeCount > 0 }
        assertTrue(records.isEmpty()); assertEquals(0, root.childCount)
    }
    @Test fun unknownHostNeverCreatesNullPortsRuntimeAndEntryIsExplicitRetry() {
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        openHost = { attempts.incrementAndGet(); null }; install()
        val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { (field("features").get(null) as Bundle).getBundle(StreakInboxHook.FEATURE)?.getString("detail") == "HOST_UNAVAILABLE" }
        assertEquals(1, root.childCount); assertNoHostPicker(root)
        val before = attempts.get()
        configuration.selectionChanged() // Existing module settings notification is the retry seam.
        eventually { attempts.get() > before }
        assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty()); assertFalse(hand(root).performClick())
        life(owner, "onPause"); assertEquals(0, root.childCount)
    }
    @Test fun actualEntryLoadsReadOnlyFavoritesAndSelectionNeverTouchesSendPorts() {
        withModuleSettings { settings ->
            openHost = { null }; install()
            val owner = InboxFixture88481(); val root = root(); enter(owner, root); layout()
            assertEquals(1, root.childCount); assertNoHostPicker(root)
            val first = settings.query()
            assertEquals("ok", first.code); assertEquals("1:77", first.favorites.single().id)
            assertEquals("ok", settings.select(first.token!!).code)
            val saved = settings.query(); assertEquals("1:77", saved.selectedId)
            assertEquals("ok", settings.clear(saved.token!!).code)
            assertNull(settings.query().selectedId)
            assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty()); assertNoHostPicker(root)
            assertFalse(hand(root).performClick()); assertEquals(0, StreakHostPortsTest.Facade.captures)
            life(owner, "onPause")
        }
    }
    @Test fun accountChangeWhileSelectionDialogOpenDiscardsLateGridClick() {
        withModuleSettings { settings ->
            install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
            eventually { records.size == 1 }; val record = records.single()
            val stale = settings.query(); assertEquals("ok", stale.code)
            Thread { hosts.single().invalidate() }.apply { start(); join() }
            settings.changeAccount()
            assertEquals("account_changed", settings.select(stale.token!!).code)
            assertFalse(record.calls.any { it.startsWith("select:") }); assertEquals(0, record.refreshCount)
            assertEquals(0, hosts.sumOf { it.senderRead + it.recipientsRead + it.verified + it.favoritesRead })
            assertNoHostPicker(root); life(owner, "onPause")
        }
    }
    @Test fun disablingConfigurationImmediatelyClosesRuntimeAndRemovesOnlyModuleEntry() {
        install(); val owner = InboxFixture88481(); val root = root()
        val sibling = View(activity); root.addView(sibling)
        enter(owner, root); eventually { records.size == 1 }
        val original = records.single()
        configuration.set(false)
        assertEquals(listOf("deactivate", "close"), original.calls.takeLast(2))
        assertEquals(1, root.childCount); assertSame(sibling, root.getChildAt(0))
        val e = event(); try { dispatch(root, e) { true } } finally { e.recycle() }
        assertFalse(original.calls.contains("observe"))
        val result = java.util.concurrent.FutureTask { adoptedPorts!!.isCurrent(hosts.single().session) }
        Thread(result).start(); assertFalse(result.get())
        configuration.set(true); eventually { records.size == 2 }
        assertNotSame(original, records.last())
    }
    @Test fun disabledConfigurationNeverOpensBindingOrAddsEntryUntilEnabled() {
        configuration.set(false); install()
        val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hosts.isEmpty()); assertTrue(records.isEmpty()); assertEquals(0, root.childCount)
        configuration.set(true); eventually { records.size == 1 }
        assertNoHostPicker(root); assertEquals(0, root.childCount)
    }
    @Test fun configurationCloseMakesOpenSelectionInertWithoutSending() {
        withModuleSettings { settings ->
            install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
            eventually { records.size == 1 }; val record = records.single()
            val old = settings.query(); assertEquals("ok", old.code)
            configuration.set(false); settings.disable()
            assertEquals("invalid_request", settings.select(old.token!!).code)
            val disabled = settings.query()
            assertEquals("feature_off", settings.clear(disabled.token!!).code)
            assertFalse(record.calls.any { it.startsWith("select:") }); assertEquals(0, record.refreshCount)
            assertEquals(listOf("deactivate", "close"), record.calls.takeLast(2))
            assertEquals(0, root.childCount); assertNoHostPicker(root)
            assertEquals(0, hosts.single().senderRead)
        }
    }
    @Test fun settingsSelectionChangeRefreshesOnlyCurrentActiveRuntimeWithoutSending() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single()
        configuration.selectionChanged(); assertEquals(1, record.refreshCount)
        val host = hosts.single(); assertEquals(0, host.senderRead); assertEquals(0, host.recipientsRead)
        assertEquals(0, host.verified); life(owner, "onPause")
        configuration.selectionChanged(); assertEquals(1, record.refreshCount)
        configuration.set(false); configuration.selectionChanged(); assertEquals(1, record.refreshCount)
    }
    @Test fun runtimeDiagnosticsReachLiveReportAndOldRuntimeCannotOverwritePausedPhase() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single()
        fun detail() = (field("features").get(null) as Bundle).getBundle(StreakInboxHook.FEATURE)?.getString("detail")
        val listener = record.stateListenerForTest!!
        listener(StreakRuntime.Readiness.NO_SELECTION); assertEquals("NO_SELECTION", detail())
        listener(StreakRuntime.Readiness.READY); assertEquals("READY", detail())
        listener(StreakRuntime.Readiness.USED); assertEquals("USED", detail())
        life(owner, "onPause"); val paused = detail()
        assertTrue(paused in listOf("PAUSED", "CLOSED"))
        listener(StreakRuntime.Readiness.READY); assertEquals(paused, detail())
        assertEquals(0, hosts.single().senderRead)
    }
    @Test fun buttonOptionForwardsToCurrentRuntimeWithoutRetiringPresetOrSending() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single(); val calls = record.calls.toList()
        configuration.setButtonVisible(false); assertFalse(record.buttonVisibleForTest)
        assertEquals(calls, record.calls); assertEquals(1, hosts.size)
        val e = event(); try { dispatch(root, e) { true } } finally { e.recycle() }
        assertFalse(record.calls.contains("observe")); assertNoHostPicker(root)
        configuration.setButtonVisible(true); assertTrue(record.buttonVisibleForTest)
        val host = hosts.single(); assertEquals(0, host.senderRead); assertEquals(0, host.recipientsRead)
        assertEquals(0, record.refreshCount)
    }
    @Test fun newRuntimeInheritsHiddenButtonOptionButMasterStillControlsInstallation() {
        configuration.setButtonVisible(false); configuration.set(false); install()
        val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        shadowOf(Looper.getMainLooper()).idle(); assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty())
        configuration.set(true); eventually { records.size == 1 }
        assertFalse(records.single().buttonVisibleForTest); assertNoHostPicker(root)
        val old = records.single(); life(owner, "onPause"); configuration.setButtonVisible(true)
        assertFalse(old.buttonVisibleForTest); life(owner, "onResume"); eventually { records.size == 2 }
        assertTrue(records.last().buttonVisibleForTest); assertEquals(0, hosts.sumOf { it.senderRead })
    }
    @Config(sdk = [28, 35])
    @Test fun unavailableHostStillShowsInertHandAndButtonOptionNeverCreatesRuntime88494() {
        openHost = { null }; install()
        val owner = InboxFixture88481(); val root = root(); enter(owner, root); layout()
        val hand = (0 until root.childCount).map { root.getChildAt(it) }
            .filterIsInstance<io.github.meiyongai.toki.hook.streak.StreakFloatingButton>().single()
        assertTrue(hand.isShown); assertTrue(hand.isAttachedToWindow)
        assertTrue(hand.width > 0); assertFalse(hand.isUsed)
        assertEquals("火花未就绪，请在模块设置中选择贴纸", hand.contentDescription.toString())
        assertFalse(hand.performClick()); assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty())
        val now = android.os.SystemClock.uptimeMillis()
        val x = hand.x + hand.width / 2f; val y = hand.y + hand.height / 2f
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(now, now, action, x, y, 0)
            try { assertTrue(root.dispatchTouchEvent(e)) } finally { e.recycle() }
        }
        assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty())
        configuration.setButtonVisible(false); assertNull(hand.parent)
        assertEquals(0, root.childCount); assertNoHostPicker(root)
        configuration.setButtonVisible(true); layout()
        assertEquals(1, (0 until root.childCount).count {
            root.getChildAt(it) is io.github.meiyongai.toki.hook.streak.StreakFloatingButton })
        life(owner, "onPause"); assertEquals(0, root.childCount)
        life(owner, "onResume"); layout()
        assertEquals(1, root.childCount); assertTrue(records.isEmpty())
        life(owner, "onDestroyView"); assertEquals(0, root.childCount)
    }
    @Config(sdk = [28, 35])
    @Test fun stickerEntryUsesBottomSafeCornerAndTracksWindowResizeWithoutMovingHost88494() {
        openHost = { null }; install()
        val owner = InboxFixture88481(); val root = root()
        val nativeTitle = View(activity); val params = FrameLayout.LayoutParams(300, 56)
        root.addView(nativeTitle, params)
        val nativeToolbar = View(activity); root.addView(nativeToolbar, FrameLayout.LayoutParams(300, 64, android.view.Gravity.BOTTOM))
        enter(owner, root); layout(); layout()
        val button = hand(root)
        assertNoHostPicker(root); assertEquals(3, root.childCount)
        root.layoutParams = (root.layoutParams as FrameLayout.LayoutParams).apply { height = 380; width = 220 }
        layout(); layout(); assertNoHostPicker(root)
        assertTrue(button.x >= 0); assertTrue(button.x + button.width <= root.width)
        assertTrue(button.y >= 0); assertTrue(button.y + button.height <= root.height)
        assertSame(params, nativeTitle.layoutParams); assertEquals(0, nativeTitle.left); assertEquals(0, nativeTitle.top)
        assertSame(root, nativeToolbar.parent); assertEquals(3, root.childCount); assertTrue(records.isEmpty())
        life(owner, "onPause"); assertEquals(2, root.childCount)
        assertSame(nativeTitle, root.getChildAt(0)); assertSame(nativeToolbar, root.getChildAt(1))
    }

    @Config(sdk = [28, 35])
    @Test fun pageAndGraphRetirementFenceWithoutForgingLogoutOrChangingVerifiedAccount88494() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val first = records.single()
        life(owner, "onPause") {
            assertEquals(listOf("account:account-A", "attach", "activate", "deactivate", "close"), first.calls)
            assertFalse(first.calls.contains("logout")); assertNull(first.root.get())
        }
        life(owner, "onResume"); eventually { records.size == 2 }
        assertEquals(listOf("account:account-A", "attach", "activate"), records.last().calls)
        val second = records.last()
        Thread { hosts.last().invalidate() }.apply { start(); join() }
        eventually { records.size == 3 }
        assertEquals(listOf("deactivate", "close"), second.calls.takeLast(2))
        assertFalse(second.calls.contains("logout")); assertNull(second.root.get())
        assertEquals(listOf("account:account-A", "attach", "activate"), records.last().calls)
        assertTrue(hosts.all { it.senderRead == 0 && it.recipientsRead == 0 })
        life(owner, "onDestroyView"); assertTrue(records.none { it.calls.contains("logout") })
    }

    @Config(sdk = [28, 35])
    @Test fun coldClockGetsExactlyOneDeferredReadOnlyRefreshPerAdoption88508() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single(); val listener = record.stateListenerForTest!!
        listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE); listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE)
        assertEquals(0, record.refreshCount) // No synchronous listener reentry.
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(1, record.refreshCount)
        listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE); listener(StreakRuntime.Readiness.READY)
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(1, record.refreshCount)
        assertEquals(listOf("account:account-A", "attach", "activate"), record.calls)
        assertEquals(0, hosts.sumOf { it.senderRead + it.recipientsRead + it.verified + it.favoritesRead })
        life(owner, "onPause"); life(owner, "onResume"); eventually { records.size == 2 }
        val next = records.last(); next.stateListenerForTest!!(StreakRuntime.Readiness.CLOCK_UNAVAILABLE)
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(1, next.refreshCount)
    }
    @Config(sdk = [28, 35])
    @Test fun pauseBeforeQueuedColdClockRefreshDropsReadOnlyWork88508() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single(); val listener = record.stateListenerForTest!!
        listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE); life(owner, "onPause")
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(0, record.refreshCount)
        listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, record.refreshCount); assertEquals(listOf("deactivate", "close"), record.calls.takeLast(2))
        assertEquals(0, hosts.sumOf { it.senderRead + it.recipientsRead + it.verified + it.favoritesRead })
    }
    @Config(sdk = [28, 35])
    @Test fun masterOffBeforeQueuedColdClockRefreshDropsReadOnlyWork88508() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single(); val listener = record.stateListenerForTest!!
        listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE); configuration.set(false)
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(0, record.refreshCount)
        listener(StreakRuntime.Readiness.CLOCK_UNAVAILABLE); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, record.refreshCount); assertEquals(listOf("deactivate", "close"), record.calls.takeLast(2))
        assertEquals(0, hosts.sumOf { it.senderRead + it.recipientsRead + it.verified + it.favoritesRead })
    }
    @Config(sdk = [28, 35])
    @Test fun invalidationBeforeQueuedColdClockRefreshRejectsOldGeneration88508() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        eventually { records.size == 1 }; val record = records.single()
        record.stateListenerForTest!!(StreakRuntime.Readiness.CLOCK_UNAVAILABLE)
        Thread { hosts.single().invalidate() }.apply { start(); join() }
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(0, record.refreshCount)
        assertEquals(0, hosts.sumOf { it.senderRead + it.recipientsRead + it.verified + it.favoritesRead })
    }
    @Config(sdk = [28, 35])
    @Test fun waitingHandDragIsPageLocalWithoutSessionOrSend88508() {
        openHost = { null }; install()
        val owner = InboxFixture88481(); val root = root(); enter(owner, root); layout()
        val button = hand(root); val oldY = button.y
        dragHand(root)
        assertSame(button, hand(root)); assertEquals(8f, button.x, .01f); assertTrue(button.y > oldY)
        layout(); assertEquals(8f, button.x, .01f); assertFalse(button.isUsed)
        assertEquals("火花未就绪，请在模块设置中选择贴纸", button.contentDescription.toString())
        assertFalse(button.performClick()); assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty())
        assertEquals(1, root.childCount); assertNoHostPicker(root)
        life(owner, "onPause"); assertNull(button.parent)
    }
    @Config(sdk = [28, 35])
    @Test fun waitingHandSwitchAndPauseCancelOldDrag88508() {
        openHost = { null }; install()
        val owner = InboxFixture88481(); val root = root(); enter(owner, root); layout()
        val old = hand(root); val down = android.os.SystemClock.uptimeMillis()
        handEvent(root, down, MotionEvent.ACTION_DOWN, old.x + 24, old.y + 24)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 1L))
        handEvent(root, down, MotionEvent.ACTION_MOVE, 30f, root.height - 30f)
        configuration.setButtonVisible(false); assertNull(old.parent); assertEquals(0, root.childCount)
        configuration.setButtonVisible(true); layout()
        val fresh = hand(root); assertNotSame(old, fresh)
        val oldUp = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 24f, 24f, 0)
        try { old.dispatchTouchEvent(oldUp) } finally { oldUp.recycle() }
        assertEquals(root.width - 56f, fresh.x, .01f)
        dragHand(root); assertEquals(8f, fresh.x, .01f)
        life(owner, "onPause"); assertNull(fresh.parent)
        configuration.selectionChanged(); configuration.setButtonVisible(false); configuration.setButtonVisible(true)
        assertEquals(0, root.childCount)
        life(owner, "onResume"); layout(); val resumed = hand(root); assertNotSame(fresh, resumed)
        assertEquals(root.width - 56f, resumed.x, .01f)
        configuration.set(false); assertNull(resumed.parent); assertEquals(0, root.childCount)
        configuration.selectionChanged(); assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty())
    }
    @Config(sdk = [28, 35], shadows = [io.github.meiyongai.toki.hook.streak.StreakFloatingButtonTest.MillisecondSplitMotionEvent::class])
    @Test fun waitingHandRootObserverCancelsSplitDragAndPreservesSibling88508() {
        openHost = { null }; install()
        val owner = InboxFixture88481(); val root = root(); val sibling = View(activity); var taps = 0
        sibling.setOnClickListener { taps++ }; root.addView(sibling, FrameLayout.LayoutParams(120, 120))
        enter(owner, root); layout(); val button = hand(root)
        val down = android.os.SystemClock.uptimeMillis()
        handEvent(root, down, MotionEvent.ACTION_DOWN, button.x + 24, button.y + 24)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout() + 1L))
        handEvent(root, down, MotionEvent.ACTION_MOVE, 30f, root.height - 30f)
        fun multi(action: Int) {
            val pp = Array(2) { MotionEvent.PointerProperties().apply { id = if (it == 0) 0 else 9 } }
            val pc = Array(2) { n -> MotionEvent.PointerCoords().apply {
                x = if (n == 0) button.x + 24 else 40f; y = if (n == 0) button.y + 24 else 50f
            } }
            val e = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(),
                action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, pp, pc, 0, 0, 1f, 1f, 0, 0, 0, 0)
            try { assertTrue(dispatch(root, e) { root.dispatchTouchEvent(e) } as Boolean); assertEquals(2, e.pointerCount) }
            finally { e.recycle() }
        }
        multi(MotionEvent.ACTION_POINTER_DOWN); multi(MotionEvent.ACTION_POINTER_UP)
        handEvent(root, down, MotionEvent.ACTION_UP, button.x + 24, button.y + 24)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, taps); assertTrue(root.isMotionEventSplittingEnabled)
        assertEquals(root.width - 56f, button.x, .01f); assertFalse(button.performClick())
        dragHand(root); assertEquals(8f, button.x, .01f)
        assertTrue(records.isEmpty()); assertTrue(hosts.isEmpty()); assertNoHostPicker(root)
    }

    @After fun cleanup() {
        try { resetRuntime(); if (::activity.isInitialized) activity.finish() }
        finally {
            if (previousWindowVisible == null) System.clearProperty(windowVisible)
            else System.setProperty(windowVisible, previousWindowVisible!!)
        }
    }
    private fun field(name: String) = HookRuntime::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun resetRuntime() {
        val resources = field("resources").get(null) as MutableMap<*, *>
        resources.values.toList().forEach { owned ->
            (owned as List<*>).toList().asReversed().forEach { (it as AutoCloseable).close() }
        }
        for (name in listOf("resources", "handles", "scopes"))
            (field(name).get(null) as MutableMap<*, *>).clear()
        (field("features").get(null) as Bundle).remove(StreakInboxHook.FEATURE)
        hooks.clear(); unhooked.clear(); records.clear()
    }
}
