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
class LayoutLiveMountInstallTest {
    private class ExactLoader(private val flags: Int = 17, private val methodFlags: Int = 9,
        private val descriptor: String = "(Landroid/view/View;Ljava/lang/String;)V") : ClassLoader(LayoutLiveMountInstallTest::class.java.classLoader) {
        override fun findClass(name: String): Class<*> {
            if (name != "X.05Bv") return super.findClass(name)
            val buffer = java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(buffer).use { d ->
                d.writeInt(0xCAFEBABE.toInt()); d.writeShort(0); d.writeShort(52); d.writeShort(8)
                fun utf(s: String) { d.writeByte(1); d.writeUTF(s) }
                utf("X/05Bv"); d.writeByte(7); d.writeShort(1)
                utf("java/lang/Object"); d.writeByte(7); d.writeShort(3)
                utf("LJJIII"); utf(descriptor); utf("Code")
                d.writeShort(flags); d.writeShort(2); d.writeShort(4)
                d.writeShort(0); d.writeShort(0); d.writeShort(1)
                d.writeShort(methodFlags); d.writeShort(5); d.writeShort(6)
                val hasCode = methodFlags and (256 or 1024) == 0
                d.writeShort(if (hasCode) 1 else 0)
                if (hasCode) {
                    d.writeShort(7); d.writeInt(13); d.writeShort(0); d.writeShort(3)
                    d.writeInt(1); d.writeByte(177); d.writeShort(0); d.writeShort(0)
                }
                d.writeShort(0)
            }
            val bytes = buffer.toByteArray(); return defineClass(name, bytes, 0, bytes.size)
        }
    }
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
    private var rejectMount = false
    private val exactLoader = ExactLoader()
    private val setter get() = exactLoader.loadClass(LayoutLiveMountDiagnostics.TYPE).getDeclaredMethod("LJJIII", View::class.java, String::class.java)
    private val loader = object : ClassLoader(Generator::class.java.classLoader) {
        override fun loadClass(name: String): Class<*> =
            if (name == LayoutLiveEntry4813.TYPE) Generator::class.java else if (name == LayoutLiveMountDiagnostics.TYPE) (if (rejectMount) throw ClassNotFoundException() else exactLoader.loadClass(name)) else super.loadClass(name)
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
        resetMountProcess()
        HookRuntime.start("live-mount-install") { tag, message -> diagnostics += "$tag $message" }
        oldIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4813_IDENTITY)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("live-mount-install", Context.MODE_PRIVATE)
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
        val feature = "live-mount-install-${++serial}"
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
    private fun invoke(point: Method, owner: Any?, vararg values: Any?, expected: Int = 1, original: () -> Any?): Any? {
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
        finally { assertEquals("original exactly once: ${point.name}", expected, proceeded) }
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
    @Test fun ld13ExactFixedSetterAcceptsOnlyPinnedStaticDescriptorAndFlags() {
        val loader = ExactLoader()
        val m = LayoutLiveMountDiagnostics.contract(HostSymbols.HOST_4813_IDENTITY) { loader.loadClass(it) }!!
        assertEquals("X.05Bv", m.declaringClass.name); assertEquals(9, m.modifiers)
        assertEquals(Void.TYPE, m.returnType)
        assertArrayEquals(arrayOf(View::class.java, String::class.java), m.parameterTypes)
    }
    @Test fun ld13UnknownAndLegacyIdentityRejectBeforeAnyLoad() {
        var loads = 0
        for (identity in listOf(null, "", "unknown", HostSymbols.HOST_4804_IDENTITY))
            assertNull(LayoutLiveMountDiagnostics.contract(identity) { loads++; error("must not load") })
        assertEquals(0, loads)
    }
    @Test fun ld13RejectsWrongClassFlagsAndInstanceNativeAbstractOrWrongSignature() {
        for (loader in listOf(ExactLoader(flags = 1), ExactLoader(methodFlags = 1),
            ExactLoader(methodFlags = 265), ExactLoader(flags = 1025, methodFlags = 1025),
            ExactLoader(descriptor = "(Landroid/view/View;)V"))) {
            assertThrows(Exception::class.java) {
                LayoutLiveMountDiagnostics.contract(HostSymbols.HOST_4813_IDENTITY) { loader.loadClass(it) }
            }
        }
    }
    private fun resetMountProcess() {
        val p = LayoutLiveMountDiagnostics.process
        val type = p.javaClass
        synchronized(field(type, "lock").get(p)) {
            (field(type, "records").get(p) as Array<Any?>).fill(null)
            for (name in listOf("cursor", "slots", "failures", "q2Calls", "liveCalls", "work", "ignored", "readFailures"))
                field(type, name).setInt(p, 0)
            for (name in listOf("busy", "installation", "terminal")) field(type, name).setBoolean(p, false)
        }
    }
    private fun mountRows() = diagnostics.filter { it.startsWith("TokiLiveMountDiagnostic ") }
    private fun mountEvent(event: String) = mountRows().last { "event=$event " in it }
    @Test fun ld13ActualDispatchedQ2EntryPrecedesNullOwnerCheckAndAlwaysHasExit() {
        install()
        assertThrows(IllegalStateException::class.java) {
            invoke(create, null, RuntimeEnvironment.getApplication(), expected = 0) { error("not reached") }
        }
        assertTrue(mountEvent("Q2_ENTER").contains("type=UNKNOWN"))
        assertTrue(mountEvent("Q2_EXIT").contains("threw=true"))
    }
    @Test fun ld13ActualSetterAndQ2ShareHistoricalReturnIdentityWithoutGetterReads() {
        install(); val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner))
        invoke(setter, null, image, "live") { null }
        assertTrue(mountEvent("SETTER_ENTER").contains("relation=HISTORICAL_MATCH"))
        assertTrue(mountEvent("SETTER_EXIT").contains("threw=false"))
    }
    @Test fun ld13OptionalSetterRegistrationFailureCannotRollbackQ2OrDestroy() {
        failAt = setter; val feature = install()
        assertTrue(HookRuntime.scope(feature).active)
        assertTrue(hooks.containsKey(create)); assertTrue(hooks.containsKey(destroy)); assertFalse(hooks.containsKey(setter))
        assertTrue(mountEvent("INSTALL_EXIT").contains("install=THREW"))
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        create(owner); assertEquals(View.GONE, image.visibility)
        destroy(owner); assertEquals(View.VISIBLE, image.visibility)
    }
    @Test fun ld13NativeQ2AndSetterErrorsKeepExactThrowableAndProceedOnce() {
        install(); val owner = Generator(); val original = IllegalArgumentException("native")
        assertSame(original, assertThrows(IllegalArgumentException::class.java) { create(owner) { throw original } })
        assertTrue(mountEvent("Q2_EXIT").contains("threw=true"))
        assertSame(original, assertThrows(IllegalArgumentException::class.java) {
            invoke(setter, null, ImageView(RuntimeEnvironment.getApplication()), "live") { throw original }
        })
        assertTrue(mountEvent("SETTER_EXIT").contains("threw=true"))
    }
    @Test fun ld13ThrowingNewSinkNeverChangesQ2ClaimsOrSetterReturn() {
        install()
        HookRuntime.start("mount-sink-failure") { tag, message ->
            if (tag == "TokiLiveMountDiagnostic") throw AssertionError("sink")
            diagnostics += "$tag $message"
        }
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner)); assertEquals(View.GONE, image.visibility)
        assertNull(invoke(setter, null, image, "live") { null })
        destroy(owner); assertEquals(View.VISIBLE, image.visibility)
    }
    @Test fun ld13InactiveTrackWrapperDoesNotPretendBusinessEntryWasDispatched() {
        val feature = install(); val late = hooks.getValue(create)
        dispose(feature); hooks[create] = late
        val before = mountRows().size
        val image = NativeImage(); val owner = Generator().apply { LLJJJIL = image }
        assertSame(image, create(owner)); assertEquals(before, mountRows().size)
        hooks.remove(create); assertEquals(View.VISIBLE, image.visibility)
    }
    @Test fun ld13OptionalContractFailureCannotBreakExistingHideInstall() {
        rejectMount = true; val feature = install()
        assertTrue(HookRuntime.scope(feature).active)
        assertTrue(mountEvent("INSTALL_EXIT").contains("install=CONTRACT_REJECTED"))
        val owner = Generator().apply { LLJJJIL = NativeImage() }
        create(owner); assertEquals(View.GONE, owner.LLJJJIL!!.visibility)
    }
}
