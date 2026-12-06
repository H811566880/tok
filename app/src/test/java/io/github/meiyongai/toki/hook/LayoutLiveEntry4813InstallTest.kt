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
class LayoutLiveEntry4813InstallTest {
    class ModuleA : XposedModule()
    class ModuleB : XposedModule()
    class Generator {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ: Int = LayoutLiveEntry4813.START_CENTER_VERTICAL
        var businessTag: String? = "live"
        fun getTag(): String? = businessTag
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() {}
    }
    private class NativeImage : ImageView(RuntimeEnvironment.getApplication()) {
        val listeners = mutableListOf<View.OnAttachStateChangeListener>()
        override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.addOnAttachStateChangeListener(listener); listeners += listener
        }
        override fun removeOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.removeOnAttachStateChangeListener(listener); listeners -= listener
        }
        fun attach() = listeners.toList().forEach { it.onViewAttachedToWindow(this) }
        fun detach() = listeners.toList().forEach { it.onViewDetachedFromWindow(this) }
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
        return (if (second) ModuleB() else ModuleA()).apply { attachFramework(framework) {} }
    }
    @Before fun setup() {
        HookRuntime.start("live-install") { tag, message -> diagnostics += "$tag $message" }
        oldIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4813_IDENTITY)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("live-install", Context.MODE_PRIVATE)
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
        val feature = "live-install-${++serial}"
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
    @Test fun installUsesExactResultBeforeAttachAndPreservesNativeIntentAcrossEffectiveConfig() {
        val before = subscriptions()
        install()
        assertEquals(before + 1, subscriptions())
        val image = NativeImage().apply { alpha = .63f; visibility = View.INVISIBLE }
        val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner))
        assertEquals("hidden before first attachment", View.GONE, image.visibility)
        repeat(3) { native(image, View.VISIBLE); assertEquals(View.GONE, image.visibility); create(owner) }
        assertEquals(1, image.listeners.size)
        configure(false)
        assertEquals(View.VISIBLE, image.visibility)
        native(image, View.INVISIBLE); configure(true)
        assertEquals(View.GONE, image.visibility)
        assertTrue(prefs.edit().remove(ConfigStore.PROTOCOL).commit())
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(ConfigClient.isReady)
        assertEquals(View.INVISIBLE, image.visibility)
        native(image, View.VISIBLE)
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, ++revision).commit())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, image.visibility)
        assertEquals(.63f, image.alpha, 0f)
        destroy(owner)
        assertEquals(View.VISIBLE, image.visibility)
        assertTrue(image.listeners.isEmpty())
    }
    @Test fun exactLiveTagAndStartCenterVerticalRejectAliasesOtherSlotsAndClearPriorClaim() {
        install()
        val image = NativeImage().apply { alpha = .67f }
        val owner = Generator().apply { LLJJJIL = image }
        for (tag in listOf(null, "", "LIVE", "Live", "liveicon", "search", "story")) {
            owner.businessTag = tag
            assertSame(image, create(owner)); assertEquals(View.VISIBLE, image.visibility)
            assertTrue(image.listeners.isEmpty())
        }
        owner.businessTag = "live"
        for (gravity in listOf(0, 3, 19, 8388629, 8388611)) {
            owner.LLJJJ = gravity
            assertSame(image, create(owner)); assertEquals(View.VISIBLE, image.visibility)
            assertTrue(image.listeners.isEmpty())
        }
        owner.LLJJJ = 8388627
        create(owner); assertEquals(View.GONE, image.visibility)
        owner.businessTag = "search"; create(owner)
        assertEquals(View.VISIBLE, image.visibility); assertTrue(image.listeners.isEmpty())
        assertEquals(.67f, image.alpha, 0f)
    }
    @Test fun nullWrongFieldWrongTypeAndOriginalThrowNeverFabricateResultsOrClaims() {
        install()
        val image = NativeImage()
        val owner = Generator().apply { LLJJJIL = image }
        create(owner)
        assertNull(create(owner) { null })
        assertEquals(View.VISIBLE, image.visibility)
        assertTrue(image.listeners.isEmpty())
        val wrong = NativeImage()
        assertSame(wrong, create(owner) { wrong })
        val nonImage = View(RuntimeEnvironment.getApplication())
        assertSame(nonImage, create(owner) { nonImage })
        assertTrue(wrong.listeners.isEmpty())
        val original = IllegalArgumentException("native q2")
        assertSame(original, assertThrows(IllegalArgumentException::class.java) { create(owner) { throw original } })
        assertTrue(image.listeners.isEmpty())
        assertTrue(diagnostics.none { it.contains("模块回调异常") })
    }
    @Test fun detachReattachRebindDestroyAndDisposeDoNotReviveOldRecords() {
        val feature = install()
        val image = NativeImage()
        val owner = Generator().apply { LLJJJIL = image }
        create(owner); image.detach()
        assertEquals(View.VISIBLE, image.visibility)
        configure(false); image.attach()
        assertEquals(View.VISIBLE, image.visibility)
        configure(true); assertEquals(View.GONE, image.visibility)
        val next = NativeImage().apply { visibility = View.INVISIBLE }
        owner.LLJJJIL = next; create(owner)
        assertEquals(View.VISIBLE, image.visibility); assertTrue(image.listeners.isEmpty())
        assertEquals(View.GONE, next.visibility)
        destroy(owner); assertEquals(View.INVISIBLE, next.visibility)
        assertTrue(next.listeners.isEmpty()); next.attach()
        assertEquals(View.INVISIBLE, next.visibility)
        create(owner); val late = hooks.getValue(create)
        dispose(feature)
        assertEquals(View.INVISIBLE, next.visibility); assertTrue(next.listeners.isEmpty())
        assertEquals(0, subscriptions())
        configure(true); next.attach(); assertEquals(View.INVISIBLE, next.visibility)
        hooks[create] = late
        assertSame(next, create(owner))
        hooks.remove(create)
        assertTrue(next.listeners.isEmpty())
        val second = install(true)
        assertTrue(HookRuntime.scope(second).active)
        create(owner); assertEquals(View.GONE, next.visibility)
    }
    @Test fun twoGeneratorsSharingOneViewCannotReleaseEachOthersHideClaim() {
        install()
        val image = NativeImage()
        val a = Generator().apply { LLJJJIL = image }
        val b = Generator().apply { LLJJJIL = image }
        create(a); create(b)
        assertEquals(2, image.listeners.size)
        destroy(a)
        assertEquals(View.GONE, image.visibility); assertEquals(1, image.listeners.size)
        native(image, View.VISIBLE); assertEquals(View.GONE, image.visibility)
        destroy(b)
        assertEquals(View.VISIBLE, image.visibility); assertTrue(image.listeners.isEmpty())
    }
    @Test fun oldToolbarHideAndTopOpacityOwnershipAreUntouchedBySupplementalLifecycle() {
        val feature = install()
        val image = NativeImage().apply { alpha = .71f }
        val toolbar = CleanViewGate.Owner(true, View.GONE)
        val opacityOwner = Any()
        val opacity = LayoutOpacityGate()
        opacity.configureRegions(LayoutOpacityRegion.entries.associateWith { if (it == LayoutOpacityRegion.TOP) .21f else 1f })
        HostViewVisibility.gate.bind(toolbar, image); HostViewVisibility.gate.refresh(image)
        opacity.bindRegion(image, LayoutOpacityRegion.TOP, opacityOwner)
        val claimsBefore = field(LayoutOpacityGate::class.java, "entries").get(opacity) as Map<*, *>
        val entry = claimsBefore[image]
        val owner = Generator().apply { LLJJJIL = image }
        create(owner); image.detach(); image.attach(); destroy(owner)
        assertEquals(View.GONE, image.visibility)
        create(owner); dispose(feature)
        assertEquals(View.GONE, image.visibility)
        assertSame(entry, (field(LayoutOpacityGate::class.java, "entries").get(opacity) as Map<*, *>)[image])
        assertEquals(.21f, View::class.java.getMethod("getTransitionAlpha").invoke(image) as Float, .001f)
        assertEquals(.71f, image.alpha, 0f)
        HostViewVisibility.gate.detach(toolbar)
        assertEquals(View.VISIBLE, image.visibility)
        opacity.close()
    }
    @Test fun failedSecondRegistrationRollsBackFirstHookAndSubscription() {
        val before = subscriptions()
        failAt = destroy
        val feature = install()
        assertFalse(HookRuntime.scope(feature).active)
        assertEquals(before, subscriptions())
        assertTrue(hooks.isEmpty())
        assertTrue(points.contains(create)); assertTrue(points.contains(destroy))
    }
    @Test fun destroyReentryAndOriginalThrowableNeverLeaveAReplacementRecord() {
        install()
        val first = NativeImage()
        val next = NativeImage()
        val owner = Generator().apply { LLJJJIL = first }
        create(owner)
        val original = IllegalStateException("native destroy")
        assertSame(original, assertThrows(IllegalStateException::class.java) {
            destroy(owner) { owner.LLJJJIL = next; assertSame(next, create(owner)); throw original }
        })
        assertTrue(first.listeners.isEmpty()); assertTrue(next.listeners.isEmpty())
        assertEquals(View.VISIBLE, first.visibility); assertEquals(View.VISIBLE, next.visibility)
        create(owner); assertEquals(View.GONE, next.visibility)
    }
    @Test fun destroyDuringQ2AndDisposeDuringQ2InvalidateInFlightBinding() {
        val feature = install()
        val image = NativeImage()
        val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner) { destroy(owner); image })
        assertTrue(image.listeners.isEmpty())
        assertSame(image, create(owner) { dispose(feature); image })
        assertTrue(image.listeners.isEmpty()); assertEquals(View.VISIBLE, image.visibility)
    }
    @Test fun nestedQ2KeepsNewestBindingInsteadOfOverwritingItWithOuterResult() {
        install()
        val first = NativeImage(); val newest = NativeImage()
        val owner = Generator().apply { LLJJJIL = first }
        assertSame(first, create(owner) {
            owner.LLJJJIL = newest; create(owner); first
        })
        assertTrue(first.listeners.isEmpty()); assertEquals(View.VISIBLE, first.visibility)
        assertEquals(View.GONE, newest.visibility); assertEquals(1, newest.listeners.size)
    }
    @Test fun collectedOwnerRecordRemainsEnumerableAndDisposeClosesEveryListener() {
        val feature = install()
        val one = NativeImage(); val two = NativeImage()
        val a = Generator().apply { LLJJJIL = one }; val b = Generator().apply { LLJJJIL = two }
        create(a); create(b)
        val listener = one.listeners.single()
        (field(listener.javaClass, "owner").get(listener) as WeakReference<*>).clear()
        dispose(feature)
        assertTrue(one.listeners.isEmpty()); assertTrue(two.listeners.isEmpty())
        assertEquals(View.VISIBLE, one.visibility); assertEquals(View.VISIBLE, two.visibility)
        listener.onViewAttachedToWindow(one)
        assertEquals(View.VISIBLE, one.visibility); assertEquals(0, subscriptions())
    }
    @Test fun unknownAnd4804IdentityNeverLoadSupplementalClassOrRegisterHooks() {
        for (identity in listOf(null, "", "unknown", HostSymbols.HOST_4804_IDENTITY)) {
            field(HostSymbols::class.java, "verifiedIdentity").set(null, identity)
            val feature = "identity-${++serial}"; features += feature
            val rejecting = object : ClassLoader(javaClass.classLoader) {
                override fun loadClass(name: String): Class<*> = throw AssertionError("unexpected load: $name")
            }
            HookRuntime.install(feature) { LayoutLiveEntry4813.install(module(), rejecting, feature) }
            assertTrue(points.isEmpty()); assertEquals(0, subscriptions())
            HookRuntime.install(feature) { throw IllegalStateException("close identity test") }
        }
    }
    @Test fun effectiveSessionProjectionNotRawRequestedSwitchControlsSupplementalHiding() {
        ConfigClient.configureHostSession { snapshot ->
            io.github.meiyongai.toki.provider.ConfigSnapshot(snapshot.configuration() + (LayoutElement.TOP_LIVE.key to false), snapshot.revision)
        }
        install()
        assertTrue(ConfigClient.requestedSnapshot().boolean(LayoutElement.TOP_LIVE.key))
        val image = NativeImage()
        val owner = Generator().apply { LLJJJIL = image }
        create(owner)
        assertEquals(View.VISIBLE, image.visibility)
        assertEquals(1, image.listeners.size)
        configure(true)
        assertEquals(View.VISIBLE, image.visibility)
    }
    @Test fun rollbackAfterRealCallbackClosesLiveRecordAndQueuedConfigurationCannotRevive() {
        val image = NativeImage()
        val owner = Generator().apply { LLJJJIL = image }
        val feature = "live-rollback-${++serial}"; features += feature
        HookRuntime.install(feature) {
            val module = module(true)
            HostViewVisibility.acquire(module, feature)
            LayoutLiveEntry4813.install(module, loader, feature)
            create(owner)
            assertEquals(View.GONE, image.visibility)
            throw IllegalStateException("failure after a real callback")
        }
        assertFalse(HookRuntime.scope(feature).active)
        assertTrue(image.listeners.isEmpty()); assertEquals(View.VISIBLE, image.visibility)
        assertEquals(0, subscriptions()); assertTrue(hooks.isEmpty())
        configure(true); image.attach()
        assertEquals(View.VISIBLE, image.visibility)
    }
}
