package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.view.View
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Drives install -> trackHook -> ObservedChain; not device or APK scene evidence. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
@LooperMode(LooperMode.Mode.PAUSED)
class LayoutLiveDiagnosticsIntegrationTest {
    class DiagModuleA : XposedModule()
    class DiagModuleB : XposedModule()
    class Generator {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ: Int = LayoutLiveEntry4813.START_CENTER_VERTICAL
        var businessTag: String? = "live"
        var tagReads = 0
        var tagFailure: Throwable? = null
        fun getTag(): String? { tagReads++; tagFailure?.let { throw it }; return businessTag }
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() {}
    }
    private class NativeImage : ImageView(RuntimeEnvironment.getApplication()) {
        var visibilityReads = 0
        var failOnRead = -1
        var readFailure: Throwable? = null
        override fun getVisibility(): Int {
            visibilityReads++
            if (visibilityReads == failOnRead) readFailure?.let { throw it }
            return super.getVisibility()
        }
        val listeners = mutableListOf<View.OnAttachStateChangeListener>()
        override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.addOnAttachStateChangeListener(listener); listeners += listener
        }
        override fun removeOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.removeOnAttachStateChangeListener(listener); listeners -= listener
        }
        fun rawVisibility(): Int = super.getVisibility()
        fun attach() = listeners.toList().forEach { it.onViewAttachedToWindow(this) }
        fun detach() = listeners.toList().forEach { it.onViewDetachedFromWindow(this) }
    }
    private class OriginalBindings(private val gate: CleanViewGate, private val active: () -> Boolean = { true }) : AutoCloseable {
        internal class Call(val owner: Any, var valid: Boolean = true)
        private inner class Entry(owner: Any, view: View) : View.OnAttachStateChangeListener {
            val owner = WeakReference(owner)
            val view = WeakReference(view)
            val claim = CleanViewGate.Owner(enabled, View.GONE)
            var released = false
            var suspended = false
            override fun onViewAttachedToWindow(v: View) {
                if (!usable(this)) { removeEntry(this); return }
                suspended = false
                gate.bind(claim, v)
                if (usable(this)) gate.refresh(v) else gate.detach(claim)
            }
            override fun onViewDetachedFromWindow(v: View) {
                suspended = true
                gate.detach(claim)
            }
        }
        private val entries = mutableListOf<Entry>()
        private val calls = mutableListOf<Call>()
        private val destroying = mutableListOf<Any>()
        private var enabled = false
        private var closed = false
        private fun usable(entry: Entry) = !closed && active() && !entry.released &&
            entry.owner.get()?.let { owner -> destroying.none { it === owner } } == true
        fun begin(owner: Any): Call {
            calls.filter { it.owner === owner }.forEach { it.valid = false }
            return Call(owner, !closed && active() && destroying.none { it === owner }).also { calls += it }
        }
        fun end(call: Call) { calls.remove(call) }
        private fun valid(call: Call) = call.valid && !closed && active() && destroying.none { it === call.owner }
        fun complete(call: Call, view: View?) {
            if (!valid(call)) return
            remove(call.owner)
            if (!valid(call) || view == null) return
            val entry = Entry(call.owner, view)
            entries += entry
            view.addOnAttachStateChangeListener(entry)
            if (!usable(entry)) { view.removeOnAttachStateChangeListener(entry); removeEntry(entry); return }
            gate.bind(entry.claim, view)
            if (usable(entry)) gate.refresh(view) else gate.detach(entry.claim)
        }
        fun bind(owner: Any, view: View?) {
            val call = begin(owner)
            try { complete(call, view) } finally { end(call) }
        }
        fun configure(value: Boolean) {
            enabled = value
            entries.toList().forEach { entry ->
                if (!usable(entry)) removeEntry(entry) else {
                    entry.claim.clean = value
                    if (!entry.suspended) entry.view.get()?.let { gate.refresh(it) }
                }
            }
        }
        fun startDestroy(owner: Any): Boolean {
            calls.filter { it.owner === owner }.forEach { it.valid = false }
            if (destroying.any { it === owner }) return false
            destroying += owner
            return true
        }
        fun finishDestroy(owner: Any) {
            try { remove(owner) } finally { destroying.removeAll { it === owner } }
        }
        private fun removeEntry(entry: Entry) {
            entries.remove(entry)
            if (entry.released) return
            entry.released = true
            try { entry.view.get()?.removeOnAttachStateChangeListener(entry) }
            finally { gate.detach(entry.claim) }
        }
        fun remove(owner: Any) {
            entries.filter { it.owner.get() === owner || it.owner.get() == null }.forEach(::removeEntry)
        }
        override fun close() {
            if (closed) return
            closed = true
            calls.forEach { it.valid = false }
            var failure: Throwable? = null
            for (entry in entries.toList()) try { removeEntry(entry) } catch (error: Throwable) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
            failure?.let { throw it }
        }
    }
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private val hooks = linkedMapOf<Executable, XposedInterface.Hooker>()
    private val features = mutableListOf<String>()
    private val points = mutableListOf<Executable>()
    private val diagnostics = mutableListOf<String>()
    private lateinit var prefs: SharedPreferences
    private var oldIdentity: Any? = null
    private var revision = 1L
    private var failAt: Executable? = null
    private var serial = 0
    private val create = Generator::class.java.getMethod("q2", Context::class.java)
    private val destroy = Generator::class.java.getMethod("onDestroyView")
    private val visibility = View::class.java.getMethod("setVisibility", Int::class.javaPrimitiveType)
    private val loader = object : ClassLoader(Generator::class.java.classLoader) {
        override fun loadClass(name: String): Class<*> =
            if (name == LayoutLiveEntry4813.TYPE) Generator::class.java else super.loadClass(name)
    }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    private fun module(second: Boolean = false): XposedModule {
        val framework = proxy(XposedInterface::class.java) { method, args -> when (method.name) {
            "log" -> null
            "hook" -> {
                val point = args!![0] as Executable
                points += point
                check(point != failAt) { "injected registration failure" }
                proxy(method.returnType) { option, values -> when (option.name) {
                    "intercept" -> {
                        check(hooks.put(point, values!![0] as XposedInterface.Hooker) == null)
                        proxy(option.returnType) { handle, _ -> when (handle.name) {
                            "unhook" -> { hooks.remove(point); null }
                            "getExecutable" -> point
                            else -> throw AssertionError(handle.name)
                        } }
                    }
                    else -> throw AssertionError(option.name)
                } }
            }
            else -> throw AssertionError(method.name)
        } } as XposedInterface
        return (if (second) DiagModuleB() else DiagModuleA()).apply { attachFramework(framework) {} }
    }
    @Before fun setup() {
        resetDiagnosticProcessForFixtureOnly()
        HookRuntime.start("live-diagnostic-integration") { tag, message -> diagnostics += "$tag $message" }
        oldIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4813_IDENTITY)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("live-diagnostic-integration", Context.MODE_PRIVATE)
        // Robolectric may reuse the sandbox: isolate this new host fixture before initHost.
        shadowOf(Looper.getMainLooper()).idle()
        val client = ConfigClient::class.java
        val listener = field(client, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(client, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)
            ?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners"))
            (field(client, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(client, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(client, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        assertFalse("fresh new-test host fixture", field(client, "initialized").getBoolean(null))
        assertFalse(ConfigClient.isReady)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean(LayoutElement.TOP_LIVE.key, true).commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
    }
    private fun install(second: Boolean = false): String {
        val feature = "live-diagnostic-integration-${++serial}"
        features += feature
        HookRuntime.install(feature) {
            val module = module(second)
            HostViewVisibility.acquire(module, feature)
            LayoutLiveEntry4813.install(module, loader, feature)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return feature
    }
    private fun dispose(feature: String) {
        HookRuntime.configure(feature) { throw IllegalStateException("end test transaction") }
        assertFalse(HookRuntime.scope(feature).active)
    }
    private fun invoke(point: Method, owner: Any?, vararg values: Any?, original: () -> Any?): Any? {
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, args -> when (access.name) {
            "getThisObject" -> owner
            "getExecutable" -> point
            "getArgs" -> values.toList()
            "getArg" -> values[args!![0] as Int]
            "proceed" -> {
                proceeded++
                if (point == visibility) {
                    val actual = if (args.isNullOrEmpty()) values else args[0] as Array<*>
                    (owner as View).visibility = actual[0] as Int
                    null
                } else original()
            }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        try { return hooks.getValue(point).intercept(chain) }
        finally { assertEquals("original exactly once: ${point.name}", 1, proceeded) }
    }
    private fun create(owner: Generator, original: () -> Any? = { owner.LLJJJIL }): Any? =
        invoke(create, owner, RuntimeEnvironment.getApplication(), original = original)
    private fun destroy(owner: Generator, original: () -> Any? = { null }): Any? =
        invoke(destroy, owner, original = original)
    private fun native(view: View, value: Int) = invoke(visibility, view, value) { error("setter handled") }
    private fun configure(enabled: Boolean) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
            .putBoolean(LayoutElement.TOP_LIVE.key, enabled).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun subscriptions(): Int = (field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).size
    @After fun teardown() {
        features.filter { HookRuntime.scope(it).active }.forEach(::dispose)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, oldIdentity)
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        val store = field(ConfigClient::class.java, "store").get(null)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hooks.isEmpty())
        for (name in listOf("resources", "handles", "scopes")) {
            val map = field(HookRuntime::class.java, name).get(null) as MutableMap<*, *>
            features.forEach { map.remove(it) }
        }
        val state = field(HookRuntime::class.java, "features").get(null) as android.os.Bundle
        features.forEach { state.remove(it) }
    }
    private fun resetDiagnosticProcessForFixtureOnly() {
        val budget = field(LayoutLiveDiagnostics::class.java, "process").get(null)
        val type = LayoutLiveDiagnostics.Budget::class.java
        synchronized(field(type, "lock").get(budget)) {
            (field(type, "counts").get(budget) as IntArray).fill(0)
            for (name in listOf("slots", "samples")) field(type, name).setInt(budget, 0)
            for (name in listOf("full", "markerPending", "configSeen", "lastReady")) field(type, name).setBoolean(budget, false)
            field(type, "lastTop").set(budget, null)
        }
    }
    private fun liveRows() = diagnostics.filter { it.startsWith("TokiLiveDiagnostic ") }
    private fun row(event: String) = liveRows().last { "event=$event " in it }
    private fun assertLivePrivacy() {
        assertTrue(liveRows().all { "live-diag-v1" in it })
        assertTrue(liveRows().none { "secret-host" in it || "账号" in it || "https://" in it })
    }
    @Test fun ld11ActualInstallReportsIdentityContractRegistrationAndEffectiveSnapshot() {
        install()
        val installed = row("INSTALL")
        assertTrue(installed.contains("identity=true scope=true contract=true q2=true destroy=true reason=READY"))
        assertTrue(row("CONFIG").contains("ready=true revision=1 top=true"))
        val image = NativeImage().apply { visibility = View.INVISIBLE; alpha = .63f }
        val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner)); assertEquals(1, owner.tagReads)
        assertEquals(View.GONE, image.visibility)
        assertTrue(row("CREATE").contains("type=IMAGE main=true scope=true call=true image=true same=true tag=true gravity=true threw=false"))
        assertTrue(row("CLAIM").contains("enabled=true established=true before=unknown after=unknown"))
        configure(false); assertEquals(View.INVISIBLE, image.visibility)
        assertTrue(row("CONFIG").contains("top=false"))
        create(owner)
        assertTrue(row("CLAIM").contains("enabled=false established=true"))
        assertEquals(.63f, image.alpha, 0f)
        assertLivePrivacy()
    }
    @Test fun ld11DisconnectNullAndReconnectDoNotInventFalseReadyOrChangeEnableRule() {
        install(); val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        create(owner); assertEquals(View.GONE, image.visibility)
        configure(false); create(owner); assertEquals(View.VISIBLE, image.visibility)
        assertTrue(prefs.edit().remove(ConfigStore.PROTOCOL).commit())
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(ConfigClient.isReady); create(owner)
        assertTrue(row("CONFIG").contains("ready=false revision=null top=null"))
        assertTrue(row("CLAIM").contains("enabled=false established=true"))
        assertEquals(View.VISIBLE, image.visibility)
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, ++revision)
            .putBoolean(LayoutElement.TOP_LIVE.key, true).commit())
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(row("CONFIG").contains("ready=true")); assertEquals(View.GONE, image.visibility)
    }
    @Test fun ld11ActualCreateReportsNullOtherTypeAndAllFourIndependentRejections() {
        install(); val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        assertNull(create(owner) { null }); assertTrue(row("CREATE").contains("type=NULL"))
        val nonView = Any(); assertSame(nonView, create(owner) { nonView })
        assertTrue(row("CREATE").contains("type=OTHER"))
        val nonImage = View(RuntimeEnvironment.getApplication()); create(owner) { nonImage }
        assertTrue(row("CREATE").contains("image=false same=null tag=null gravity=null"))
        val different = NativeImage(); create(owner) { different }
        assertTrue(row("CREATE").contains("image=true same=false tag=null gravity=null"))
        owner.businessTag = "secret-host-账号"; create(owner)
        assertTrue(row("CREATE").contains("same=true tag=false gravity=null")); assertEquals(1, owner.tagReads)
        owner.businessTag = "live"; owner.LLJJJ = 19; create(owner)
        assertTrue(row("CREATE").contains("tag=true gravity=false")); assertEquals(2, owner.tagReads)
        assertEquals(View.VISIBLE, image.visibility); assertTrue(image.listeners.isEmpty())
        assertLivePrivacy()
    }
    @Test fun ld11ClaimLifecycleReportsDetachAttachRebindDestroyAndDisposeWithNativeVisibility() {
        val feature = install(); val first = NativeImage().apply { visibility = View.INVISIBLE }
        val owner = Generator().apply { LLJJJIL = first }
        create(owner); first.detach(); assertEquals(View.INVISIBLE, first.visibility)
        assertTrue(row("RELEASE").contains("reason=DETACH"))
        first.attach(); assertEquals(View.GONE, first.visibility)
        assertTrue(row("CLAIM_ATTACH").contains("enabled=true established=true before=unknown after=unknown"))
        val next = NativeImage(); owner.LLJJJIL = next; create(owner)
        assertTrue(row("RELEASE").contains("reason=REBIND")); assertTrue(first.listeners.isEmpty())
        destroy(owner); assertEquals(View.VISIBLE, next.visibility)
        assertTrue(row("RELEASE").contains("reason=DESTROY")); assertTrue(next.listeners.isEmpty())
        create(owner); dispose(feature)
        assertTrue(row("RELEASE").contains("reason=DISPOSE"))
        assertEquals(View.VISIBLE, next.visibility); assertTrue(next.listeners.isEmpty())
    }
    @Test fun ld11ActualUnknownIdentityRejectsBeforeLoadAndInactiveScopeDoesNotReadIdentity() {
        field(HostSymbols::class.java, "verifiedIdentity").set(null, "secret-host-unknown")
        var loads = 0
        val rejecting = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> { loads++; throw AssertionError("secret-host-load") }
        }
        val feature = "diag-identity-${++serial}"; features += feature
        HookRuntime.install(feature) { LayoutLiveEntry4813.install(module(), rejecting, feature) }
        assertEquals(0, loads); assertTrue(points.isEmpty()); assertEquals(0, subscriptions())
        assertTrue(row("INSTALL").contains("identity=false scope=true contract=false q2=false destroy=false reason=IDENTITY_REJECTED"))
        HookRuntime.install(feature) { throw IllegalStateException("close identity") }
        LayoutLiveEntry4813.install(module(), rejecting, feature)
        assertTrue(row("INSTALL").contains("identity=null scope=false contract=false q2=false destroy=false reason=SCOPE_REJECTED"))
        assertEquals(0, loads); assertLivePrivacy()
    }
    @Test fun ld11ContractAndRegistrationThrowHaveDistinctFlagsAndOriginalThrowable() {
        val feature = "diag-contract-${++serial}"; features += feature
        val original = IllegalArgumentException("secret-host-contract")
        val throwing = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> = throw original
        }
        assertSame(original, assertThrows(IllegalArgumentException::class.java) {
            LayoutLiveEntry4813.install(module(), throwing, feature)
        })
        assertTrue(row("INSTALL").contains("identity=true scope=true contract=false q2=false destroy=false reason=CONTRACT_THROW"))
        HookRuntime.install(feature) { throw IllegalStateException("close contract") }
        failAt = destroy
        val rejected = install()
        assertFalse(HookRuntime.scope(rejected).active)
        assertTrue(row("INSTALL").contains("contract=true q2=true destroy=false reason=REGISTRATION_THROW"))
        assertTrue(hooks.isEmpty()); assertEquals(0, subscriptions()); assertLivePrivacy()
    }
    @Test fun ld11NativeQ2AndTagThrowableNeverBecomeSuccessfulOrLeakTheirMessages() {
        install(); val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        val original = IllegalStateException("secret-host-native-账号")
        assertSame(original, assertThrows(IllegalStateException::class.java) { create(owner) { throw original } })
        assertTrue(row("CREATE").contains("type=UNKNOWN")); assertTrue(row("CREATE").contains("threw=true"))
        assertTrue(image.listeners.isEmpty()); assertEquals(0, owner.tagReads)
        owner.tagFailure = original
        val reflected = assertThrows(java.lang.reflect.InvocationTargetException::class.java) { create(owner) }
        assertSame(original, reflected.cause); assertEquals(1, owner.tagReads)
        assertTrue(row("CREATE").contains("same=true tag=null gravity=null threw=true"))
        assertTrue(image.listeners.isEmpty()); assertLivePrivacy()
    }
    @Test fun ld11ThrowingDiagnosticLoggerDoesNotChangeReturnHideOrOriginalCleanupThrowable() {
        val feature = install()
        HookRuntime.start("diag-logger") { tag, message ->
            if (tag == "TokiLiveDiagnostic") throw AssertionError("secret-host-logger")
            diagnostics += "$tag $message"
        }
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner)); assertEquals(View.GONE, image.visibility)
        val original = IllegalArgumentException("secret-host-destroy")
        assertSame(original, assertThrows(IllegalArgumentException::class.java) { destroy(owner) { throw original } })
        assertEquals(View.VISIBLE, image.visibility); assertTrue(image.listeners.isEmpty())
        create(owner); dispose(feature)
        assertEquals(View.VISIBLE, image.visibility); assertTrue(image.listeners.isEmpty())
    }
    @Test fun ld11EffectiveSessionProjectionNotRequestedTopIsReportedAndApplied() {
        ConfigClient.configureHostSession { snapshot ->
            io.github.meiyongai.toki.provider.ConfigSnapshot(snapshot.configuration() + (LayoutElement.TOP_LIVE.key to false), snapshot.revision)
        }
        install()
        assertTrue(ConfigClient.requestedSnapshot().boolean(LayoutElement.TOP_LIVE.key))
        assertTrue(row("CONFIG").contains("top=false"))
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        create(owner); assertEquals(View.VISIBLE, image.visibility)
        assertTrue(row("CLAIM").contains("enabled=false established=true"))
    }
    @Test fun ld11InFlightDestroyReentryAndDisposeKeepOriginalScopeCallEligibility() {
        val feature = install(); val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner) { destroy(owner); image })
        assertTrue(row("CREATE").contains("scope=true call=false"))
        assertTrue(image.listeners.isEmpty()); assertEquals(View.VISIBLE, image.visibility)
        create(owner)
        val original = IllegalStateException("secret-host-destroy-reentry")
        assertSame(original, assertThrows(IllegalStateException::class.java) {
            destroy(owner) { create(owner); throw original }
        })
        assertTrue(image.listeners.isEmpty()); assertEquals(View.VISIBLE, image.visibility)
        assertSame(image, create(owner) { dispose(feature); image })
        assertTrue(row("CREATE").contains("scope=false call=null"))
        assertTrue(image.listeners.isEmpty()); assertEquals(View.VISIBLE, image.visibility)
    }
    @Test fun ld11ActualBudgetIsGlobalAcrossNewOwnersAndSecondFeatureInstallation() {
        val first = install()
        repeat(12) {
            val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
            create(owner); destroy(owner)
        }
        val sampled = liveRows().count { "event=CREATE" in it }
        assertEquals(8, sampled)
        dispose(first); install(true)
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        create(owner); assertEquals(View.GONE, image.visibility)
        assertEquals(sampled, liveRows().count { "event=CREATE" in it })
        assertTrue(liveRows().size <= 32)
        assertTrue(liveRows().sumOf { it.toByteArray(Charsets.UTF_8).size + 1 } <= 16384)
        assertEquals(1, owner.tagReads)
    }
    @Test fun ld11ReservedCompleteLogsWithoutReplacingOriginalGateGetterFailure() {
        install(); val original = IllegalStateException("secret-host-gate")
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        image.visibilityReads = 0; image.failOnRead = 2; image.readFailure = original
        assertSame(original, assertThrows(IllegalStateException::class.java) { create(owner) })
        assertTrue(row("CLAIM").contains("established=false"))
        image.failOnRead = -1; destroy(owner); assertLivePrivacy()
    }
    @Test fun ld11ReservedAttachFinallyKeepsOriginalGetterFailureAndRelease() {
        install(); val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        create(owner); image.detach()
        val original = IllegalArgumentException("secret-host-attach")
        image.visibilityReads = 0; image.failOnRead = 2; image.readFailure = original
        assertSame(original, assertThrows(IllegalArgumentException::class.java) { image.attach() })
        assertTrue(row("CLAIM_ATTACH").contains("established=false"))
        image.failOnRead = -1; destroy(owner)
        assertTrue(image.listeners.isEmpty()); assertLivePrivacy()
    }
    private fun compareOriginalAndObservedGetterFailure(failAt: Int, attached: Boolean) {
        val original = IllegalStateException("secret-host-one-shot")
        val gate = CleanViewGate()
        val old = OriginalBindings(gate); val observed = LayoutLiveEntry4813.Bindings(gate)
        val oldView = NativeImage(); val newView = NativeImage(); val a = Any(); val b = Any()
        old.configure(true); observed.configure(true)
        fun complete() {
            val call = observed.begin(b)
            val sample = LayoutLiveDiagnostics.begin()!!
            LayoutLiveDiagnostics.created(sample)
            try { observed.complete(call, newView, sample) } finally { observed.end(call) }
        }
        fun owners(view: View): Int {
            val entries = field(CleanViewGate::class.java, "entries").get(gate) as Map<*, *>
            val entry = entries[view] ?: return 0
            return (field(entry.javaClass, "owners").get(entry) as Set<*>).size
        }
        try {
            if (attached) { old.bind(a, oldView); complete(); oldView.detach(); newView.detach() }
            for (view in listOf(oldView, newView)) {
                view.visibilityReads = 0; view.failOnRead = failAt; view.readFailure = original
            }
            val left = assertThrows(IllegalStateException::class.java) { if (attached) oldView.attach() else old.bind(a, oldView) }
            val right = assertThrows(IllegalStateException::class.java) { if (attached) newView.attach() else complete() }
            assertSame(original, left); assertSame(original, right)
            assertEquals(failAt, oldView.visibilityReads); assertEquals(failAt, newView.visibilityReads)
            assertEquals(if (failAt == 1) 0 else 1, owners(oldView))
            assertEquals(owners(oldView), owners(newView))
            assertEquals(oldView.rawVisibility(), newView.rawVisibility())
            assertEquals(View.VISIBLE, newView.rawVisibility())
            assertEquals(oldView.listeners.size, newView.listeners.size)
        } finally {
            oldView.failOnRead = -1; newView.failOnRead = -1; old.close(); observed.close()
        }
        assertEquals(0, owners(oldView)); assertEquals(0, owners(newView))
        assertTrue(oldView.listeners.isEmpty()); assertTrue(newView.listeners.isEmpty())
        assertEquals(oldView.rawVisibility(), newView.rawVisibility())
    }
    @Test fun ld11OriginalAndObservedFirstGetterFailureInCompleteAreEquivalent() = compareOriginalAndObservedGetterFailure(1, false)
    @Test fun ld11OriginalAndObservedSecondGetterFailureInCompleteAreEquivalent() = compareOriginalAndObservedGetterFailure(2, false)
    @Test fun ld11OriginalAndObservedFirstGetterFailureInAttachAreEquivalent() = compareOriginalAndObservedGetterFailure(1, true)
    @Test fun ld11OriginalAndObservedSecondGetterFailureInAttachAreEquivalent() = compareOriginalAndObservedGetterFailure(2, true)
}
