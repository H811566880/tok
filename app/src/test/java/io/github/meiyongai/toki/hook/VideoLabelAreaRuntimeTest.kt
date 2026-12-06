package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Properties
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowView
import org.robolectric.util.ReflectionHelpers.ClassParameter
import io.github.meiyongai.toki.hook.VideoLabelAreaBindingTest.Host

/** Actual init, captured native Hookers, real platform methods; no private Session seam. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35],
    // A class-free fixture-specific package makes the 4.17 sandbox cache key unique;
    // no production/test class is instrumented differently. This avoids stale inherited
    // constructor-shadow call sites for ViewStub, FrameLayout and DecorView.
    instrumentedPackages = ["io.github.meiyongai.toki.fixture.labelarea.runtime."],
    shadows = [VideoLabelAreaRuntimeTest.VisibilityShadow::class, VideoLabelAreaRuntimeTest.MutationShadow::class, VideoLabelAreaRuntimeTest.LinearShadow::class])
@LooperMode(LooperMode.Mode.PAUSED)
class VideoLabelAreaRuntimeTest {
    companion object {
        private const val FEATURE = "LayoutCleanupHook"
        private const val KEY = "layout_hide_video_label_area"
        private var runtime: VideoLabelAreaRuntimeTest? = null
    }
    @org.robolectric.util.reflector.ForType(View::class)
    interface ViewDirect { @org.robolectric.util.reflector.Direct fun setVisibility(value:Int) }
    @org.robolectric.util.reflector.ForType(ViewGroup::class)
    interface GroupDirect {
        @org.robolectric.util.reflector.Direct fun dispatchViewAdded(child:View)
        @org.robolectric.util.reflector.Direct fun dispatchViewRemoved(child:View)
    }
    class OldCleanup { fun marker(): Int = 17 }
    @Implements(View::class)
    open class VisibilityShadow : ShadowView() {
        @RealObject lateinit var nativeView: View
        @Implementation protected fun setVisibility(value: Int) {
            val point = View::class.java.getMethod("setVisibility", Int::class.javaPrimitiveType)
            val original: (Array<out Any?>) -> Any? = { args ->
                org.robolectric.util.reflector.Reflector.reflector(ViewDirect::class.java,nativeView).setVisibility(args[0] as Int)
                null
            }
            val active = runtime
            if (active == null) original(arrayOf(value))
            else active.platform(point, nativeView, arrayOf(value), original)
        }
    }
    // Same shadow inheritance as real ViewGroup -> View; all other methods call through.
    @Implements(ViewGroup::class)
    open class MutationShadow : VisibilityShadow() {
        @RealObject lateinit var group: ViewGroup
        @Implementation protected fun dispatchViewAdded(child: View) = dispatch("dispatchViewAdded", child)
        @Implementation protected fun dispatchViewRemoved(child: View) = dispatch("dispatchViewRemoved", child)
        private fun dispatch(name: String, child: View) {
            val point = ViewGroup::class.java.getDeclaredMethod(name, View::class.java)
            val original: (Array<out Any?>) -> Any? = { args ->
                val direct=org.robolectric.util.reflector.Reflector.reflector(GroupDirect::class.java,group)
                if(name=="dispatchViewAdded") direct.dispatchViewAdded(args[0] as View)
                else direct.dispatchViewRemoved(args[0] as View)
                null
            }
            val active = runtime
            if (active == null) original(arrayOf(child))
            else active.platform(point, group, arrayOf(child), original)
        }
    }
    @Implements(android.widget.LinearLayout::class)
    class LinearShadow : MutationShadow()
    private class Registration(val point: Executable, val hook: XposedInterface.Hooker, val local: Int) { var unhooks = 0 }
    private val hooks = linkedMapOf<Executable, MutableList<Registration>>()
    private val registrations = mutableListOf<Registration>()
    private val platformCalls = mutableMapOf<String, Int>()
    private var installingOptional = false
    private var attempts = 0
    private var failAt = 0
    private var throwUnhook = false
    private var oldCalls = 0
    private var oldClosed = 0
    private lateinit var module: XposedModule
    private lateinit var host: Host
    private val activityController = Robolectric.buildActivity(Activity::class.java)
    private lateinit var activity: Activity
    private lateinit var stage: FrameLayout
    private lateinit var prefs: SharedPreferences
    private lateinit var store: ConfigStore
    private var savedIdentity: Properties? = null
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            when (method.name) {
                "setExceptionMode", "setPriority" -> self
                "equals" -> self === args!![0]
                "hashCode" -> System.identityHashCode(self)
                "toString" -> type.simpleName
                else -> action(method, args)
            }
        }
    private fun framework(): XposedInterface = proxy(XposedInterface::class.java) { method, args ->
        when (method.name) {
            "log" -> null
            "hook" -> {
                val point = args!![0] as Executable
                proxy(method.returnType) { option, options ->
                    check(option.name == "intercept")
                    val ordinal = if (installingOptional) ++attempts else 0
                    if (ordinal != 0 && ordinal == failAt) error("injected native install")
                    val row = Registration(point, options!![0] as XposedInterface.Hooker, ordinal)
                    registrations.add(row)
                    hooks.getOrPut(point) { mutableListOf() }.add(row)
                    proxy(option.returnType) { handle, _ ->
                        when (handle.name) {
                            "getExecutable" -> point
                            "unhook" -> {
                                row.unhooks++
                                hooks[point]?.let { list ->
                                    list.remove(row); if (list.isEmpty()) hooks.remove(point)
                                }
                                if (throwUnhook && row.local != 0) error("injected unhook failure")
                                null
                            }
                            else -> throw AssertionError(handle.name)
                        }
                    }
                }
            }
            else -> throw AssertionError(method.name)
        }
    } as XposedInterface
    @Before fun setup() {
        HookRuntime.start("label-area-runtime") { _, _ -> }
        resetRuntime()
        savedIdentity = field(HostSymbols::class.java, "resolved").get(null) as Properties
        identity(HostSymbols.HOST_4813_IDENTITY)
        runtime = this
        activityController.get().requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        activity = activityController.setup().visible().get()
        assertTrue(activity.window.hasFeature(android.view.Window.FEATURE_NO_TITLE))
        stage = FrameLayout(activity); activity.setContentView(stage)
        host = Host(RuntimeEnvironment.getApplication())
        stage.addView(host.root)
        assertTrue(host.root.isAttachedToWindow)
        assertTrue(Shadow.extract<Any>(host.root) is MutationShadow)
        assertTrue(Shadow.extract<Any>(host.legacy) is MutationShadow)
        assertTrue(Shadow.extract<Any>(stage) is MutationShadow)
        assertTrue(Shadow.extract<Any>(android.widget.LinearLayout(activity)) is LinearShadow)
        assertTrue(Shadow.extract<Any>(View(activity)) is VisibilityShadow)
        assertTrue(Shadow.extract<Any>(android.view.ViewStub(activity)) is VisibilityShadow)
        assertTrue(Shadow.extract<Any>(activity.window.decorView) is MutationShadow)
        assertTrue(Shadow.extract<Any>(activity.findViewById<View>(android.R.id.content)) is MutationShadow)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("label-area-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().commit())
        store = field(ConfigClient::class.java, "store").get(null) as ConfigStore
        store.attachLocal(prefs)
        assertTrue(ConfigClient.isReady)
        module = object : XposedModule() {}.apply { attachFramework(framework()) {} }
        HookRuntime.install(FEATURE) {
            HostViewVisibility.acquire(module, FEATURE)
            module.trackHook(FEATURE, OldCleanup::class.java.getDeclaredMethod("marker"), false)
                .intercept { chain -> oldCalls++; chain.proceed() }
            HookRuntime.onDispose(FEATURE) { oldClosed++ }
        }
    }
    private fun identity(value: String?) {
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            if (value != null) setProperty("cache.identity", value)
        })
    }
    private fun install(failure: Int = 0, unhookThrows: Boolean = false) {
        attempts = 0; failAt = failure; throwUnhook = unhookThrows
        HookRuntime.install(FEATURE) {
            installingOptional = true
            try { VideoLabelAreaHook.init(module, host.loader()) }
            finally { installingOptional = false }
        }
    }
    private fun optional() = hooks.values.flatten().filter { it.local != 0 }
    private fun change(enabled: Boolean) { store.update(mapOf(KEY to enabled)) }
    private fun owner(name: String, vararg args: Any?): Any? = native(host.owner, name, *args)
    private fun created() = owner("onViewCreated", host.root)
    private fun bind(request: Any = host.manager.LJIIJJI!!): Any? =
        native(host.manager, "LJIIIZ", request, VideoLabelAreaBindingTest.Callback())
    private fun native(receiver: Any, name: String, vararg args: Any?): Any? {
        val point = hooks.keys.single { it.name == name && it.declaringClass.isInstance(receiver) } as Method
        return invoke(point, receiver, args) { input ->
            try { point.invoke(receiver, *input) }
            catch (error: InvocationTargetException) { throw error.targetException }
        }
    }
    private fun platform(point: Method, receiver: View, input: Array<out Any?>,
        original: (Array<out Any?>) -> Any?): Any? {
        if (hooks[point].isNullOrEmpty()) return original(input)
        platformCalls[point.name] = (platformCalls[point.name] ?: 0) + 1
        return invoke(point, receiver, input, original)
    }
    private fun invoke(point: Executable, receiver: Any, input: Array<out Any?>,
        original: (Array<out Any?>) -> Any?): Any? {
        val callbacks = hooks.getValue(point).toList()
        val proceeds = IntArray(callbacks.size)
        var nativeCalls = 0
        fun step(index: Int, target: Any, values: Array<out Any?>): Any? {
            if (index == callbacks.size) { nativeCalls++; return original(values) }
            val chain = proxy(XposedInterface.Chain::class.java) { method, args ->
                when (method.name) {
                    "getThisObject" -> target
                    "getExecutable" -> point
                    "getArgs" -> values.toList()
                    "proceed", "proceedWith" -> {
                        proceeds[index]++
                        val offset = if (method.name == "proceedWith") 1 else 0
                        val nextTarget = if (offset == 1) args!![0]!! else target
                        @Suppress("UNCHECKED_CAST")
                        val next = if (args == null || args.size == offset) values
                            else args[offset] as Array<out Any?>
                        step(index + 1, nextTarget, next)
                    }
                    else -> throw AssertionError(method.name)
                }
            } as XposedInterface.Chain
            return callbacks[index].hook.intercept(chain)
        }
        try { return step(0, receiver, input) } finally {
            assertEquals("native exactly once: ${point.name}", 1, nativeCalls)
            proceeds.forEach { assertEquals("each Hooker proceeds once: ${point.name}", 1, it) }
        }
    }
    private fun expectFailure(error: Throwable, action: () -> Unit) {
        var caught: Throwable? = null
        try { action() } catch (thrown: Throwable) { caught = thrown }
        assertSame("must preserve the same downstream Throwable", error, caught)
    }
    private fun visible(value: Int = View.VISIBLE) = assertEquals(value, host.root.visibility)
    @Test fun realInitRegistersEightExactPointsAndDefaultOffHotOnOff() {
        install()
        assertEquals(8, attempts); assertEquals(8, optional().size)
        assertEquals(setOf("onViewCreated", "LJIIIZ", "t4", "unBind", "onDestroyView",
            "onHostDestroy", "dispatchViewAdded", "dispatchViewRemoved"), optional().map { it.point.name }.toSet())
        assertFalse(ConfigClient.snapshot().boolean(KEY))
        created(); visible()
        change(true); visible(View.GONE)
        change(false); visible()
        change(true); visible(View.GONE)
    }
    @After fun teardown() {
        try { resetRuntime() } finally {
            runtime = null
            savedIdentity?.let { field(HostSymbols::class.java, "resolved").set(null, it) }
            if (::activity.isInitialized) activityController.pause().stop().destroy()
        }
    }
    private fun resetRuntime() {
        val resources = field(HookRuntime::class.java, "resources").get(null) as MutableMap<*, *>
        resources.values.toList().forEach { row ->
            (row as List<*>).toList().asReversed().forEach { (it as AutoCloseable).close() }
        }
        for (name in listOf("resources", "handles", "scopes"))
            (field(HookRuntime::class.java, name).get(null) as MutableMap<*, *>).clear()
        (field(HookRuntime::class.java, "features").get(null) as Bundle).clear()
        (field(ConfigClient::class.java, "main").get(null) as Handler).removeCallbacksAndMessages(null)
        val storage = field(ConfigClient::class.java, "store").get(null)
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        (field(ConfigStore::class.java, "remote").get(storage) as? SharedPreferences)
            ?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote"))
            field(ConfigStore::class.java, name).set(storage, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(storage, false)
        (field(HostViewVisibility::class.java, "users").get(null) as MutableSet<*>).clear()
        field(HostViewVisibility::class.java, "handle").set(null, null)
        (field(CleanViewGate::class.java, "entries").get(HostViewVisibility.gate) as MutableMap<*, *>).clear()
        hooks.clear(); registrations.clear(); platformCalls.clear()
    }
    private fun rollbackAt(point: Int) {
        val subscribers = (field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).size
        install(point, true)
        assertEquals(point, attempts)
        val made = registrations.filter { it.local != 0 }
        assertEquals(point - 1, made.size)
        made.forEach { assertEquals("unhook all even when prior unhook throws", 1, it.unhooks) }
        assertTrue(optional().isEmpty())
        assertEquals(subscribers, (field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).size)
        assertTrue(HookRuntime.scope(FEATURE).active); assertEquals(0, oldClosed)
        assertEquals(setOf("setVisibility", "marker"), hooks.keys.map { it.name }.toSet())
        assertEquals(17, native(OldCleanup(), "marker")); assertEquals(1, oldCalls)
        change(true); visible()
    }
    @Test fun rollbackNativePoint1() = rollbackAt(1)
    @Test fun rollbackNativePoint2() = rollbackAt(2)
    @Test fun rollbackNativePoint3() = rollbackAt(3)
    @Test fun rollbackNativePoint4() = rollbackAt(4)
    @Test fun rollbackNativePoint5() = rollbackAt(5)
    @Test fun rollbackNativePoint6() = rollbackAt(6)
    @Test fun rollbackNativePoint7() = rollbackAt(7)
    @Test fun rollbackNativePoint8() = rollbackAt(8)
    @Test fun identityMismatchAndMissingIdentityInstallNoOptionalHooks() {
        for (value in listOf<String?>(null, "not-the-exact-build")) {
            identity(value); install()
            assertEquals(0, attempts); assertTrue(optional().isEmpty())
            assertEquals(2, hooks.size); assertTrue(HookRuntime.scope(FEATURE).active)
        }
    }
    @Test fun unavailableRealStoreStateReleasesAndRecoveryRequiresFreshSnapshot() {
        install(); created(); change(true); visible(View.GONE)
        // Real host-store protocol failure publishes the null ConfigClient state.
        field(ConfigStore::class.java, "host").set(store, true)
        field(ConfigStore::class.java, "remote").set(store, prefs)
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, -1).commit())
        store.reloadHost(); assertFalse(ConfigClient.isReady); visible()
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, 1).commit())
        store.reloadHost(); assertTrue(ConfigClient.isReady); visible(View.GONE)
    }
    @Test fun realSetterTracksLatestNativeVisibleInvisibleGoneAndCoowners() {
        install(); created(); change(true)
        val coowner = CleanViewGate.Owner(clean = true)
        for (intent in listOf(View.VISIBLE, View.INVISIBLE, View.GONE)) {
            host.root.visibility = intent; visible(View.GONE)
            change(false); visible(intent)
            change(true); visible(View.GONE)
        }
        host.root.visibility = View.VISIBLE
        HostViewVisibility.gate.bind(coowner, host.root)
        HostViewVisibility.gate.refresh(host.root)
        try {
            change(false); visible(View.INVISIBLE)
            host.root.visibility = View.GONE; visible(View.GONE)
            host.root.visibility = View.INVISIBLE; visible(View.INVISIBLE)
            host.root.visibility = View.VISIBLE; visible(View.INVISIBLE)
        } finally { HostViewVisibility.gate.unbind(coowner, host.root) }
        visible(); assertTrue((platformCalls["setVisibility"] ?: 0) >= 12)
    }
    @Test fun ownerReuseUnbindAndBothDestroyCallbacksReleaseBeforeNative() {
        install(); created(); change(true); visible(View.GONE)
        host.owner.lifecycleAction = { visible() }
        owner("t4", 1, host.item); visible()
        host.owner.lifecycleAction = null
        change(false); change(true); visible()
        assertEquals(1, bind()); visible(View.GONE)
        host.owner.lifecycleAction = { visible() }
        owner("unBind"); visible()
        host.owner.lifecycleAction = null
        assertEquals(1, bind()); visible(View.GONE)
        for (name in listOf("onDestroyView", "onHostDestroy")) {
            host.owner.lifecycleAction = { visible() }
            owner(name); visible()
            host.owner.lifecycleAction = null
            bind(); change(false); change(true); visible()
            created(); visible(View.GONE)
        }
    }
    @Test fun actualDetachReleasesAndLateConfigDoesNotHideDetachedRoot() {
        install(); created(); change(true); visible(View.GONE)
        stage.removeView(host.root)
        assertFalse(host.root.isAttachedToWindow); visible()
        change(false); change(true); shadowOf(Looper.getMainLooper()).idle(); visible()
        stage.addView(host.root); assertTrue(host.root.isAttachedToWindow); visible(View.GONE)
        HookRuntime.install(FEATURE) { error("dispose all actual registrations") }
        visible(); assertTrue(hooks.isEmpty()); assertEquals(1, oldClosed)
        change(false); change(true); visible()
        registrations.filter { it.local != 0 }.forEach { assertEquals(1, it.unhooks) }
    }
    @Test fun nativeOwnerAndManagerFailuresPreserveIdentityAndNeverPostClaim() {
        install(); created(); change(true)
        val error = IllegalStateException("downstream sentinel")
        for (name in listOf("onViewCreated", "t4", "unBind", "onDestroyView", "onHostDestroy")) {
            host.owner.lifecycleAction = null; created(); visible(View.GONE)
            host.owner.lifecycleAction = { throw error }
            expectFailure(error) {
                when (name) {
                    "onViewCreated" -> owner(name, host.root)
                    "t4" -> owner(name, 2, host.item)
                    else -> owner(name)
                }
            }
            if (name == "onViewCreated") visible(View.GONE) else visible()
            host.owner.lifecycleAction = null
        }
        created(); visible(View.GONE)
        host.manager.bindAction = { visible(); throw error }
        expectFailure(error) { bind() }; visible()
        change(false); change(true); visible()
        host.manager.bindAction = null; bind(); visible(View.GONE)
    }
    @Test fun freshCurrentManagerRequestItemAndHolderAreResolvedNotCached() {
        install(); created(); change(true)
        val stale = host.manager
        val fresh = VideoLabelAreaBindingTest.Manager().apply {
            LIZ = host.root; LIZIZ = host.legacy; LIZJ = host.legacy
            LIZLLL = host.server; LJ = host.maker; LJIIIIZZ = host.item; LJIIJJI = host.request
        }
        host.owner.LLJLILLLLZIIL = fresh
        change(false); change(true); visible(View.GONE)

        stale.bindAction = { visible(View.GONE) }; assertEquals(1, native(stale, "LJIIIZ", host.request, VideoLabelAreaBindingTest.Callback())); visible(View.GONE)
        assertEquals(1, native(fresh, "LJIIIZ", host.request, VideoLabelAreaBindingTest.Callback())); visible(View.GONE)
        host.request.LIZ = VideoLabelAreaBindingTest.Item()
        change(false); change(true); visible()
        host.request.LIZ = host.item; change(false); change(true); visible(View.GONE)
    }
    class NoSuper(context: Context) : FrameLayout(context) {
        var added: (() -> Unit)? = null; var removed: (() -> Unit)? = null
        var adds=0; var removes=0
        override fun onViewAdded(child: View) { adds++; added?.invoke() }
        override fun onViewRemoved(child: View) { removes++; removed?.invoke() }
    }
    private fun listener(add: (View) -> Unit = {}, remove: (View) -> Unit = {}) = object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View, child: View) { add(child) }
        override fun onChildViewRemoved(parent: View, child: View) { remove(child) }
    }
    @Test fun dispatchEnclosesNoSuperSubclassAndExistingListener() {
        install(); created(); change(true)
        val g=NoSuper(activity); host.legacy.addView(g); visible(View.GONE)
        var notices=0; g.added={ visible() }; g.removed={ visible() }
        g.setOnHierarchyChangeListener(listener({ visible(); notices++ }, { visible(); notices++ }))
        val child=View(activity); g.addView(child); visible(View.GONE); g.removeView(child); visible(View.GONE)
        assertEquals(1,g.adds); assertEquals(1,g.removes); assertEquals(2,notices)
        assertTrue(platformCalls.getValue("dispatchViewAdded")>=2)
        assertTrue(platformCalls.getValue("dispatchViewRemoved")>=1)
    }
    @Test fun invalidDescendantIdsAndBoundaryRecoverOnlyAfterRemoval() {
        install(); created(); change(true)
        for(id in listOf(android.R.id.content,2131397052,2131400082,2131368691,0x7f0a2d20, VideoLabelAreaController.LEGACY_ID,VideoLabelAreaController.SERVER_ID)) {
            val child=View(activity).apply { this.id=id }; host.legacy.addView(child); visible()
            host.legacy.removeView(child); visible(View.GONE)
        }
        val extra=View(activity); host.root.addView(extra); visible()
        host.root.removeView(extra); visible(View.GONE)
    }
    @Test fun exactNode64To65AndDepth8To9RecoverThroughDispatch() {
        install(); created(); change(true)
        val leaves=List(60) { View(activity) }; leaves.forEach { host.legacy.addView(it) }; visible(View.GONE)
        val excess=View(activity); host.legacy.addView(excess); visible()
        host.legacy.removeView(excess); visible(View.GONE)
        leaves.forEach { host.legacy.removeView(it) }; visible(View.GONE)
        var bottom:FrameLayout=host.legacy
        repeat(7) { val next=FrameLayout(activity); bottom.addView(next); bottom=next }
        visible(View.GONE); val deep=View(activity); bottom.addView(deep); visible()
        bottom.removeView(deep); visible(View.GONE)
    }
    @Test fun nestedMutationAndCaughtInnerFailureNeverReclaimOuter() {
        install(); created(); change(true)
        val inner=NoSuper(activity); host.legacy.addView(inner); visible(View.GONE)
        val error=IllegalStateException("nested downstream"); var nested=0
        inner.added={ visible(); throw error }
        host.legacy.setOnHierarchyChangeListener(listener({ visible(); nested++; expectFailure(error) { inner.addView(View(activity)) }; visible() }))
        host.legacy.addView(View(activity)); assertEquals(1,nested); visible()
        host.legacy.setOnHierarchyChangeListener(null); inner.added=null
        val fresh=View(activity); host.legacy.addView(fresh); visible(View.GONE)
        host.legacy.removeView(fresh); visible(View.GONE)
    }
    @Test fun bothDispatchDownstreamFailuresPreserveSameThrowable() {
        install(); created(); change(true)
        val g=NoSuper(activity); host.legacy.addView(g); val child=View(activity)
        val error=IllegalArgumentException("platform downstream")
        g.added={ visible(); throw error }; expectFailure(error) { g.addView(child) }; visible()
        g.added=null; val recovery=View(activity); g.addView(recovery); visible(View.GONE)
        g.removed={ visible(); throw error }; expectFailure(error) { g.removeView(recovery) }; visible()
        g.removed=null; g.addView(View(activity)); visible(View.GONE)
    }
    @Test fun ownerGenerationChangeInsideDispatchForbidsStaleClaim() {
        install(); created(); change(true); var fired=0
        host.legacy.setOnHierarchyChangeListener(listener({ visible(); owner("unBind"); fired++ }))
        host.legacy.addView(View(activity)); assertEquals(1,fired); visible()
        host.legacy.setOnHierarchyChangeListener(null); change(false); change(true); visible()
        assertEquals(1,bind()); visible(View.GONE)
    }
    @Test fun nestedManagerBindGenerationHasNoOuterPostClaim() {
        install(); created(); change(true); var once=false; var calls=0
        host.manager.bindAction={ visible(); calls++; if(!once) { once=true; assertEquals(1,bind()); visible() } }
        assertEquals(1,bind()); assertEquals(2,calls); visible()
        host.manager.bindAction=null; assertEquals(1,bind()); visible(View.GONE)
    }
    @Test fun itemGetterMutationAndReentrantLifecycleDoNotLeaveStaleClaim() {
        install(); created(); change(true)
        var fired=false; val invalid=View(activity).apply { id=android.R.id.content }
        host.item.onGetter={ name -> if(name=="video" && !fired) { fired=true; host.legacy.addView(invalid) } }
        change(false); change(true); assertTrue(fired); visible()
        host.item.onGetter=null; host.legacy.removeView(invalid); change(false); change(true); visible(View.GONE)
        fired=false; host.item.onGetter={ name -> if(name=="video" && !fired) { fired=true; owner("unBind") } }
        change(false); change(true); assertTrue(fired); visible()
        host.item.onGetter=null; change(false); change(true); visible()
        assertEquals(1,bind()); visible(View.GONE)
    }
    class RestoreObserver(context: Context) : View(context) {
        var watched:View?=null; var fired=false; var action:(() -> Unit)?=null
        override fun onVisibilityChanged(changedView: View, visibility: Int) {
            super.onVisibilityChanged(changedView,visibility)
            if(changedView===watched && visibility==View.VISIBLE && !fired) { fired=true; action?.invoke() }
        }
    }
    private fun restoreObserver() = RestoreObserver(activity).also { observer ->
        host.legacy.addView(observer); observer.watched=host.root
        observer.action={ visible(); host.legacy.addView(View(activity)); visible() }
    }
    @Test fun visibilityRestoreReentryCannotReclaimDuringOuterMutation_INT003() {
        install(); created(); change(true); val observer=restoreObserver(); visible(View.GONE)
        var calls=0; host.legacy.setOnHierarchyChangeListener(listener({ visible(); calls++ },{ visible(); calls++ }))
        val child=View(activity); host.legacy.addView(child)
        assertTrue(observer.fired); assertEquals(2,calls); visible(View.GONE)
        host.legacy.removeView(child); assertEquals(3,calls); visible(View.GONE)
        host.legacy.setOnHierarchyChangeListener(null)
    }
    @Test fun visibilityRestoreReentryCannotReclaimDuringReuseUnbindAndBind_INT003() {
        install(); created(); change(true); val observer=restoreObserver()
        for(name in listOf("t4","unBind")) {
            observer.fired=false; host.owner.lifecycleAction={ visible() }
            if(name=="t4") owner(name,3,host.item) else owner(name)
            assertTrue(observer.fired); visible(); host.owner.lifecycleAction=null
            assertEquals(1,bind()); visible(View.GONE)
        }
        observer.fired=false; host.manager.bindAction={ visible() }
        assertEquals(1,bind()); assertTrue(observer.fired); visible(View.GONE)
        val error=IllegalStateException("restore reentry bind failure")
        observer.fired=false; host.manager.bindAction={ visible(); throw error }
        expectFailure(error) { bind() }; assertTrue(observer.fired); visible()
        change(false); change(true); visible()
        host.manager.bindAction=null; assertEquals(1,bind()); visible(View.GONE)
    }

    private fun lifecycleRestoreCallbackCannotResurrect(bindReentry: Boolean) {
        install(); created(); change(true)
        val observer = restoreObserver()
        for (name in listOf("t4", "unBind", "onDestroyView", "onHostDestroy")) {
            for (outerFails in listOf(false, true)) for (innerFails in listOf(false, true)) {
                observer.action = null; observer.fired = true
                host.owner.lifecycleAction = null; host.manager.bindAction = null
                created(); visible(View.GONE)
                val innerError = IllegalStateException("restore inner sentinel")
                val outerError = IllegalArgumentException("restore outer sentinel")
                var observing = false; var observations = 0
                var innerNative = 0; var outerNative = 0
                host.owner.lifecycleAction = {
                    visible()
                    if (observing) {
                        assertFalse(bindReentry); innerNative++
                        if (innerFails) throw innerError
                    } else {
                        assertTrue(observer.fired); assertEquals(1, observations)
                        assertEquals(1, innerNative); outerNative++
                        if (outerFails) throw outerError
                    }
                }
                host.manager.bindAction = {
                    visible(); assertTrue(bindReentry); assertTrue(observing)
                    innerNative++
                    if (innerFails) throw innerError
                }
                observer.action = {
                    visible(); observations++; observing = true
                    try {
                        if (innerFails) expectFailure(innerError) {
                            if (bindReentry) bind() else created()
                        } else if (bindReentry) assertEquals(1, bind())
                        else assertNull(created())
                        visible()
                    } finally { observing = false }
                }
                observer.fired = false; visible(View.GONE)
                val release: () -> Unit = {
                    if (name == "t4") owner(name, 4, host.item) else owner(name)
                }
                if (outerFails) expectFailure(outerError, release) else release()
                assertTrue(observer.fired); assertEquals(1, observations)
                assertEquals(1, innerNative); assertEquals(1, outerNative); visible()
                observer.action = null; observer.fired = true
                host.owner.lifecycleAction = null; host.manager.bindAction = null
                change(false); visible(); change(true); visible()
                var failedFreshBind = 0
                host.manager.bindAction = { visible(); failedFreshBind++; throw innerError }
                expectFailure(innerError) { bind() }
                assertEquals(1, failedFreshBind); visible()
                change(false); visible(); change(true); visible()
                host.manager.bindAction = null
                if (name == "t4" || name == "unBind") {
                    var freshBind = 0
                    host.manager.bindAction = { visible(); freshBind++ }
                    assertEquals(1, bind()); assertEquals(1, freshBind)
                    host.manager.bindAction = null; visible(View.GONE)
                } else {
                    var bindWithoutCreated = 0
                    host.manager.bindAction = { visible(); bindWithoutCreated++ }
                    assertEquals(1, bind()); assertEquals(1, bindWithoutCreated); visible()
                    host.manager.bindAction = null
                    change(false); visible(); change(true); visible()
                    var failedCreated = 0
                    host.owner.lifecycleAction = { visible(); failedCreated++; throw outerError }
                    expectFailure(outerError) { created() }
                    assertEquals(1, failedCreated); visible()
                    change(false); visible(); change(true); visible()
                    var freshCreated = 0
                    host.owner.lifecycleAction = { visible(); freshCreated++ }
                    created(); assertEquals(1, freshCreated)
                    host.owner.lifecycleAction = null; visible(View.GONE)
                }
            }
        }
    }
    @Test fun visibilityRestoreCapturedCreatedCannotResurrectAfterLifecycle_FINAL001() =
        lifecycleRestoreCallbackCannotResurrect(bindReentry = false)
    @Test fun visibilityRestoreCapturedBindCannotResurrectAfterLifecycle_FINAL001B() =
        lifecycleRestoreCallbackCannotResurrect(bindReentry = true)

    private fun dispatchCreatedReplacementIsFenced(removing: Boolean) {
        install(); created(); change(true)
        for (failurePoint in listOf("none", "callback", "listener")) {
            val group = NoSuper(activity); host.legacy.addView(group); visible(View.GONE)
            val child = View(activity)
            if (removing) { group.addView(child); visible(View.GONE) }
            var callbacks = 0; var lifecycleCalls = 0; var notices = 0
            val error = IllegalStateException("dispatch replacement sentinel")
            host.owner.lifecycleAction = { visible(); lifecycleCalls++ }
            val callback: () -> Unit = {
                visible(); callbacks++; created()
                assertEquals(1, lifecycleCalls); visible()
                if (failurePoint == "callback") throw error
            }
            val notice: (View) -> Unit = {
                visible(); notices++; assertEquals(1, callbacks)
                assertEquals(1, lifecycleCalls)
                if (failurePoint == "listener") throw error
            }
            if (removing) group.removed = callback else group.added = callback
            group.setOnHierarchyChangeListener(listener(notice, notice))
            val point = if (removing) "dispatchViewRemoved" else "dispatchViewAdded"
            val before = platformCalls[point] ?: 0
            val mutate: () -> Unit = {
                if (removing) group.removeView(child) else group.addView(child)
            }
            if (failurePoint == "none") mutate() else expectFailure(error, mutate)
            assertEquals(1, callbacks); assertEquals(1, lifecycleCalls)
            assertEquals(if (failurePoint == "callback") 0 else 1, notices)
            assertEquals(before + 1, platformCalls.getValue(point))
            assertEquals(1, if (removing) group.removes else group.adds)
            host.owner.lifecycleAction = null
            group.added = null; group.removed = null
            group.setOnHierarchyChangeListener(null)
            if (failurePoint == "none") visible(View.GONE) else {
                visible(); change(false); visible(); change(true); visible()
                shadowOf(Looper.getMainLooper()).idle(); visible()
                created(); visible(View.GONE)
            }
            host.legacy.removeView(group); visible(View.GONE)
        }
    }
    @Test fun dispatchAddedCreatedReplacementCannotClaimInsideNative_FINAL002() =
        dispatchCreatedReplacementIsFenced(removing = false)
    @Test fun dispatchRemovedCreatedReplacementCannotClaimInsideNative_FINAL002() =
        dispatchCreatedReplacementIsFenced(removing = true)

    @Test fun nativeLifecycleBodiesCannotAuthorizeNestedCreated_FINAL002() {
        install(); created(); change(true)
        for (name in listOf("onViewCreated", "bind", "t4", "unBind", "onDestroyView", "onHostDestroy")) {
            for (fails in listOf(false, true)) {
                host.owner.lifecycleAction = null; host.manager.bindAction = null
                created(); visible(View.GONE)
                if (name == "onViewCreated") { owner("unBind"); visible() }
                var inner = false; var innerCalls = 0; var outerCalls = 0
                val error = IllegalStateException("native body sentinel")
                val body: () -> Unit = {
                    visible(); outerCalls++; inner = true
                    try { created(); visible() } finally { inner = false }
                    assertEquals(1, innerCalls)
                    if (fails) throw error
                }
                host.owner.lifecycleAction = {
                    if (inner) { visible(); innerCalls++ } else body()
                }
                if (name == "bind") host.manager.bindAction = body
                val invokeOuter: () -> Unit = {
                    when (name) {
                        "onViewCreated" -> created()
                        "bind" -> assertEquals(1, bind())
                        "t4" -> owner(name, 9, host.item)
                        else -> owner(name)
                    }
                }
                if (fails) expectFailure(error, invokeOuter) else invokeOuter()
                assertEquals(1, innerCalls); assertEquals(1, outerCalls)
                host.owner.lifecycleAction = null; host.manager.bindAction = null
                val mayClaim = !fails && (name == "bind" || name == "onViewCreated")
                visible(if (mayClaim) View.GONE else View.VISIBLE)
                change(false); visible(); change(true)
                visible(if (mayClaim) View.GONE else View.VISIBLE)
                shadowOf(Looper.getMainLooper()).idle()
                visible(if (mayClaim) View.GONE else View.VISIBLE)
                created(); visible(View.GONE)
            }
        }
    }
    @Test fun failedDispatchThenConfigRecoversOnlyThroughFreshMutationOrBind_FINAL002() {
        install(); created(); change(true)
        for (recovery in listOf("mutation", "bind")) for (removing in listOf(false, true)) {
            val group = NoSuper(activity); host.legacy.addView(group); visible(View.GONE)
            val child = View(activity)
            if (removing) { group.addView(child); visible(View.GONE) }
            val error = IllegalStateException("failed dispatch config sentinel")
            var calls = 0
            val fail: () -> Unit = { visible(); calls++; throw error }
            if (removing) group.removed = fail else group.added = fail
            expectFailure(error) { if (removing) group.removeView(child) else group.addView(child) }
            assertEquals(1, calls); visible()
            group.added = null; group.removed = null
            change(false); visible(); change(true); visible()
            shadowOf(Looper.getMainLooper()).idle(); visible()
            if (recovery == "bind") { assertEquals(1, bind()); visible(View.GONE) }
            else {
                var freshCalls = 0
                group.added = { visible(); freshCalls++ }
                group.addView(View(activity)); assertEquals(1, freshCalls); visible(View.GONE)
                group.added = null
            }
            host.legacy.removeView(group); visible(View.GONE)
        }
    }

    @Test fun nestedSuccessfulMutationInsideFailingCreatedCannotClearFailure_NATIVE003() {
        install(); created(); change(true)
        for (recovery in listOf("mutation", "bind")) {
            val group = NoSuper(activity); host.legacy.addView(group); visible(View.GONE)
            val first = IllegalStateException("initial mutation sentinel")
            var failedCalls = 0
            group.added = { visible(); failedCalls++; throw first }
            expectFailure(first) { group.addView(View(activity)) }
            assertEquals(1, failedCalls); visible(); group.added = null
            change(false); visible(); change(true); visible()
            val outer = IllegalArgumentException("outer created sentinel")
            var outerCalls = 0; var nestedCalls = 0
            group.added = { visible(); nestedCalls++ }
            host.owner.lifecycleAction = {
                visible(); outerCalls++; group.addView(View(activity))
                assertEquals(1, nestedCalls); visible(); throw outer
            }
            expectFailure(outer) { created() }
            assertEquals(1, outerCalls); assertEquals(1, nestedCalls); visible()
            host.owner.lifecycleAction = null; group.added = null
            change(false); visible(); change(true); visible()
            shadowOf(Looper.getMainLooper()).idle(); visible()
            if (recovery == "bind") { assertEquals(1, bind()); visible(View.GONE) }
            else {
                var freshCalls = 0; group.added = { visible(); freshCalls++ }
                group.addView(View(activity)); assertEquals(1, freshCalls); visible(View.GONE)
                group.added = null
            }
            host.legacy.removeView(group); visible(View.GONE)
        }
    }
}
