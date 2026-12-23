package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import android.graphics.Insets
import android.graphics.Color
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

/** Runs actual installWindowPolicy registrations and supplies real native root inputs. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 30, 35], qualifiers = "mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@Suppress("DEPRECATION")
class ImmersiveWindowRuntimeTest {
    class Main : Activity() {
        var events = 0
        var failure: RuntimeException? = null
        public override fun onPostResume() { super.onPostResume(); events++; failure?.let { throw it } }
        // Deliberately no super: the exact host override is the registration target.
        override fun onWindowFocusChanged(hasFocus: Boolean) { events++; failure?.let { throw it } }
        override fun onConfigurationChanged(config: Configuration) { super.onConfigurationChanged(config); events++; failure?.let { throw it } }
        public override fun onDestroy() { super.onDestroy(); events++; failure?.let { throw it } }
    }
    class Detail : Activity() {
        public override fun onPostResume() { super.onPostResume() }
        override fun onWindowFocusChanged(hasFocus: Boolean) { }
        override fun onConfigurationChanged(config: Configuration) { super.onConfigurationChanged(config) }
        public override fun onDestroy() { super.onDestroy() }
    }
    private val feature = "ImmersiveFullScreenHook"
    private val hooks = linkedMapOf<Executable, MutableList<XposedInterface.Hooker>>()
    private lateinit var module: XposedModule
    private lateinit var host: ActivityController<Main>
    private var previousTargetSdk: Int? = null
    private val visibleProperty = "robolectric.areWindowsMarkedVisible"
    private var previousVisible: String? = null
    private lateinit var activity: Main
    private lateinit var prefs: SharedPreferences
    private var revision = 1L
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private val d get() = activity.window.decorView
    @Before fun setup() {
        previousVisible = System.getProperty(visibleProperty)
        System.setProperty(visibleProperty, "true")
        HookRuntime.start("window-runtime") { _, _ -> }; resetRuntime()
        // Host ownership tests need setters that can actually store nontransparent colors.
        // API 35 target-35 PhoneWindow enforces edge-to-edge; target 34 opts out naturally.
        // Apply this BEFORE buildActivity attaches and constructs the PhoneWindow.
        val info = RuntimeEnvironment.getApplication().applicationInfo
        previousTargetSdk = info.targetSdkVersion
        info.targetSdkVersion = 34
        host = Robolectric.buildActivity(Main::class.java)
        activity = host.setup().visible().get()
        assertEquals(34, activity.applicationInfo.targetSdkVersion)
        activity.window.navigationBarColor = Color.BLACK
        activity.window.statusBarColor = Color.BLACK
        assertEquals("mutable host navigation color fixture", Color.BLACK, activity.window.navigationBarColor)
        assertEquals("mutable host status color fixture", Color.BLACK, activity.window.statusBarColor)
        layout(d)
        d.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("window-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean("immersive_full_screen", false).putBoolean("hide_immersive_navigation_bar", false).commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = proxy(XposedInterface::class.java) { method, args -> when (method.name) {
            "log" -> null
            "hook" -> {
                val executable = args!![0] as Executable
                proxy(method.returnType) { option, options -> when (option.name) {
                    "intercept" -> {
                        val callback = options!![0] as XposedInterface.Hooker
                        hooks.getOrPut(executable) { mutableListOf() }.add(callback)
                        proxy(option.returnType) { handle, _ -> when (handle.name) {
                            "unhook" -> {
                                hooks[executable]?.let { callbacks ->
                                    check(callbacks.remove(callback))
                                    if (callbacks.isEmpty()) hooks.remove(executable)
                                }; null
                            }
                            "getExecutable" -> executable
                            else -> throw AssertionError(handle.name)
                        } }
                    }
                    else -> throw AssertionError(option.name)
                } }
            }
            else -> throw AssertionError(method.name)
        } } as XposedInterface
        module = object : XposedModule() {}.apply { attachFramework(framework) {} }
        var failed: Throwable? = null
        HookRuntime.install(feature) {
            try { ImmersiveFullScreenHook.installWindowPolicy(module, Main::class.java, setOf(Detail::class.java)) }
            catch (error: Throwable) { failed = error; throw error }
        }
        failed?.let { throw it }
        for (name in listOf("onPostResume", "onWindowFocusChanged", "onConfigurationChanged", "onDestroy"))
            assertEquals(setOf(Main::class.java, Detail::class.java),
                hooks.keys.filter { it.name == name }.map { it.declaringClass }.toSet())
        assertTrue(hooks.values.all { it.size == 1 })
    }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    private fun invoke(point: Executable, owner: Any, values: Array<out Any?> = emptyArray(),
        native: (Array<out Any?>) -> Any?): Any? {
        val callbacks = hooks.getValue(point).toList()
        var nativeCalls = 0
        val proceeds = IntArray(callbacks.size)
        fun step(index: Int, receiver: Any, input: Array<out Any?>): Any? {
            if (index == callbacks.size) { nativeCalls++; return native(input) }
            val chain = proxy(XposedInterface.Chain::class.java) { method, args -> when (method.name) {
                "getThisObject" -> receiver
                "getExecutable" -> point
                "getArgs" -> input.toList()
                "proceed", "proceedWith" -> {
                    proceeds[index]++
                    val nextReceiver = if (method.name == "proceedWith") args!![0]!! else receiver
                    val offset = if (method.name == "proceedWith") 1 else 0
                    @Suppress("UNCHECKED_CAST")
                    val next = if (args == null || args.size == offset) input else args[offset] as Array<out Any?>
                    step(index + 1, nextReceiver, next)
                }
                else -> throw AssertionError(method.name)
            } } as XposedInterface.Chain
            return callbacks[index].intercept(chain)
        }
        try { return step(0, owner, values) } finally {
            assertEquals("native chain must proceed once", 1, nativeCalls)
            proceeds.forEach { assertEquals("each registered callback must proceed once", 1, it) }
        }
    }
    private fun lifecycle(name: String, owner: Activity = activity, vararg values: Any?) {
        val point = hooks.keys.single { it.name == name && it.declaringClass == owner.javaClass } as Method
        invoke(point, owner, values) { args ->
            try { point.invoke(owner, *args) }
            catch (error: java.lang.reflect.InvocationTargetException) { throw error.targetException }
        }
    }
    private fun hostWrite(owner: Any, name: String, vararg values: Any?): Any? {
        val candidates = hooks.keys.filter { it.name == name && it.declaringClass.isInstance(owner) &&
            it.parameterCount == values.size }
        assertEquals("actual production registration for $name", 1, candidates.size)
        val point = candidates.single() as Method
        return invoke(point, owner, values) { args ->
            try { point.invoke(owner, *args) }
            catch (error: java.lang.reflect.InvocationTargetException) { throw error.targetException }
        }
    }
    private fun change(immersive: Boolean, hide: Boolean = false) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
            .putBoolean("immersive_full_screen", immersive).putBoolean("hide_immersive_navigation_bar", hide).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun layout(view: View) {
        view.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 800, 1200)
    }
    private fun requested(publicType: Int, owner: Activity = activity): Boolean {
        val native = checkNotNull(owner.window.insetsController) { "real platform controller required" }
        return if (Build.VERSION.SDK_INT >= 34) {
            val method = native.javaClass.getMethod("getRequestedVisibleTypes").apply { isAccessible = true }
            (method.invoke(native) as Int) and publicType != 0
        } else {
            // R-S-T getter takes an INTERNAL source type, NOT public WindowInsets.Type bits.
            val internal = when (publicType) {
                WindowInsets.Type.statusBars() -> 0
                WindowInsets.Type.navigationBars() -> 1
                WindowInsets.Type.captionBar() -> 2
                else -> error("unsupported internal inset type")
            }
            native.javaClass.getMethod("isRequestedVisible", Int::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(native, internal) as Boolean
        }
    }
    private fun rootInput(input: WindowInsets, owner: View = d) {
        val root = ReflectionHelpers.callInstanceMethod<Any>(owner, "getViewRootImpl")
        ReflectionHelpers.setField(root, "mLastWindowInsets", input)
    }
    private fun raw(bottom: Int = 48): WindowInsets {
        if (Build.VERSION.SDK_INT < 29) return org.robolectric.util.ReflectionHelpers.callConstructor(WindowInsets::class.java, org.robolectric.util.ReflectionHelpers.ClassParameter.from(Rect::class.java, Rect(0, 24, 0, bottom))).also {
            ReflectionHelpers.setField(it, "mStableInsets", Rect(0, 24, 0, 48))
            ReflectionHelpers.setField(it, "mStableInsetsConsumed", false)
        }
        return WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
            .setVisible(WindowInsets.Type.statusBars(), true)
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
            .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
            .setVisible(WindowInsets.Type.navigationBars(), true)
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, if (bottom > 48) bottom else 0))
            .setVisible(WindowInsets.Type.ime(), bottom > 48).build()
    }
    private fun dispatch(input: WindowInsets, owner: View = d,
        native: (WindowInsets) -> WindowInsets = { it }): WindowInsets {
        val point = hooks.keys.single { it.name == "dispatchApplyWindowInsets" }
        return invoke(point, owner, arrayOf(input)) { native(it[0] as WindowInsets) } as WindowInsets
    }
    @Test fun hideOnlyDisabledAndUnrelatedRootsPassOriginalInput() {
        lifecycle("onPostResume"); change(false, true)
        val input = raw(); assertSame(input, dispatch(input)); assertEquals(Color.BLACK, activity.window.navigationBarColor)
        val other = Robolectric.buildActivity(Activity::class.java).setup()
        try { change(true); assertSame(input, dispatch(input, other.get().window.decorView)) }
        finally { other.pause().stop().destroy() }
        val dialog = android.app.Dialog(activity); assertSame(input, dispatch(input, dialog.window!!.decorView))
    }
    @Test fun nativeRootSeesZeroBottomBeforeProceedAndStatusStillVisible() {
        lifecycle("onPostResume"); change(true)
        val input = raw(); var seen = false
        val output = dispatch(input) {
            seen = true; assertEquals(0, it.systemWindowInsetBottom)
            assertEquals(24, it.systemWindowInsetTop)
            if (Build.VERSION.SDK_INT >= 30) assertTrue(it.isVisible(WindowInsets.Type.statusBars()))
            it
        }
        assertTrue(seen); assertNotSame(input, output)
        assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0)
        change(false); assertEquals(Color.BLACK, activity.window.navigationBarColor)
        assertSame(input, dispatch(input))
    }
    @Test fun hiddenGestureBarDoesNotShortenTheWholeVideoWindowForGlass() {
        assertTrue(prefs.edit().putBoolean(GlassBottomBarHook.KEY_GLASS_BAR_ENABLED, true).commit())
        GlassBottomBarHook.clear()
        val bar = FrameLayout(activity)
        activity.findViewById<ViewGroup>(android.R.id.content).addView(bar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100).apply { bottomMargin = 7 })
        GlassBottomBarHook.bind(bar)
        change(true, false)
        lifecycle("onPostResume")
        val visible = raw()
        assertSame(visible, dispatch(visible))
        assertEquals(7, (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)

        change(true, true)
        val reserved = dispatch(raw())
        assertEquals("the transition frame removes the existing current reservation", 0,
            reserved.systemWindowInsetBottom)
        val expectedHiddenMargin = 55 - (8 * activity.resources.displayMetrics.density).toInt()
        assertEquals(expectedHiddenMargin, (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)

        val hidden = if (Build.VERSION.SDK_INT < 30) raw().replaceSystemWindowInsets(0, 24, 0, 0)
        else WindowInsets.Builder(raw()).setSystemWindowInsets(Insets.of(0, 24, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 0))
            .setVisible(WindowInsets.Type.navigationBars(), false).build()
        val output = dispatch(hidden) { adjusted ->
            assertEquals("sync itself applies the reduced hidden-bar clearance before native dispatch", expectedHiddenMargin,
                (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
            assertSame(adjusted, dispatch(adjusted))
            assertEquals("reentrant dispatch cannot clear the bar clearance", expectedHiddenMargin,
                (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
            adjusted
        }

        assertEquals("the video window must reach the physical bottom", 0, output.systemWindowInsetBottom)
        // API 28 exposes stableInsetBottom as read-only metadata; only >=29 can rewrite it.
        if (Build.VERSION.SDK_INT >= 29) assertEquals(0, output.stableInsetBottom)
        if (Build.VERSION.SDK_INT >= 30) {
            assertEquals(0, output.getInsets(WindowInsets.Type.navigationBars()).bottom)
            assertEquals(0, output.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom)
            assertFalse(output.isVisible(WindowInsets.Type.navigationBars()))
        }
        repeat(3) { GlassBottomBarHook.applyGlass(bar) }
        bar.layout(0, 0, 400, 100)
        assertEquals("the video window stays released while the glass bar keeps reduced gesture clearance", expectedHiddenMargin,
            (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)

        change(true, false)
        GlassBottomBarHook.refreshConfig(activity)
        assertEquals("showing the gesture bar restores the host margin", 7,
            (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
        dispatch(raw())
        assertEquals(7, (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
        GlassBottomBarHook.clear()
    }
    @Test fun exactFocusOverrideWithoutSuperReappliesAfterNativeAndRotation() {
        change(true)
        val before = activity.events
        lifecycle("onWindowFocusChanged", activity, true)
        assertEquals(before + 1, activity.events); assertEquals(Color.TRANSPARENT, activity.window.navigationBarColor)
        activity.window.navigationBarColor = Color.GREEN
        lifecycle("onConfigurationChanged", activity, Configuration())
        assertEquals(before + 2, activity.events); assertEquals(Color.TRANSPARENT, activity.window.navigationBarColor)
        change(false); assertEquals(Color.GREEN, activity.window.navigationBarColor)
    }
    @Test fun imeAndLateInsetsArePassedWithoutConsumption() {
        change(true, true); lifecycle("onPostResume")
        val keyboard = raw(300); assertSame(keyboard, dispatch(keyboard))
        assertEquals(0, dispatch(raw()).systemWindowInsetBottom)
        change(false); val input = raw(); assertSame(input, dispatch(input))
    }
    @Test fun hotHideToggleAndLegacyStatusOwnerDoNotConflict() {
        change(true); lifecycle("onPostResume"); dispatch(raw())
        change(true, true)
        if (Build.VERSION.SDK_INT < 30) {
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            val statusShown = d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN.inv() and
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv()
            hostWrite(d, "setSystemUiVisibility", statusShown)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
        }
        change(true, false)
        if (Build.VERSION.SDK_INT < 30) assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
        assertEquals(Color.TRANSPARENT, activity.window.navigationBarColor)
    }
    @Test fun hostFailurePropagatesExactlyAndDestroyFinallyRestores() {
        change(true); lifecycle("onPostResume"); val error = IllegalStateException("native lifecycle")
        activity.failure = error
        assertSame(error, assertThrows(IllegalStateException::class.java) { lifecycle("onWindowFocusChanged", activity, true) })
        assertEquals(Color.TRANSPARENT, activity.window.navigationBarColor)
        assertSame(error, assertThrows(IllegalStateException::class.java) { lifecycle("onDestroy") })
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
        activity.failure = null; lifecycle("onPostResume")
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
    }
    @Test fun nativeDispatchFailureClosesLeaseAndNeverRetriesNative() {
        change(true); lifecycle("onPostResume")
        val error = IllegalStateException("native insets")
        val thrown = assertThrows(IllegalStateException::class.java) { dispatch(raw()) { throw error } }
        assertSame(error, thrown)
        assertEquals(0, dispatch(raw()).systemWindowInsetBottom)
    }
    @Test fun nestedDispatchReceivesSameAdjustedInputWithoutSecondTransformation() {
        change(true); lifecycle("onPostResume")
        val input = raw()
        dispatch(input) { adjusted ->
            assertSame(adjusted, dispatch(adjusted)); adjusted
        }
    }
    @Test fun invalidHostConfigurationRestoresDespiteRequiresConfigurationGuard() {
        change(true); lifecycle("onPostResume")
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, -1).commit())
        shadowOf(Looper.getMainLooper()).idle(); assertFalse(ConfigClient.isReady)
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
        val input = raw(); assertSame(input, dispatch(input))
        lifecycle("onWindowFocusChanged", activity, true); assertEquals(Color.BLACK, activity.window.navigationBarColor)
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, 1).commit())
        shadowOf(Looper.getMainLooper()).idle(); assertTrue(ConfigClient.isReady)
        assertEquals(Color.TRANSPARENT, activity.window.navigationBarColor)
    }
    @Test fun featureDisposeUnhooksAndRestoresThenIgnoresPendingConfig() {
        change(true, true); lifecycle("onPostResume")
        HookRuntime.install(feature) { throw IllegalStateException("test dispose") }
        assertTrue(hooks.isEmpty()); assertEquals(Color.BLACK, activity.window.navigationBarColor)
        change(true, true); assertEquals(Color.BLACK, activity.window.navigationBarColor)
    }
    @Test fun recreationDoesNotShareDestroyedWindowSnapshotOrDuplicateRootHooks() {
        change(true); lifecycle("onPostResume"); val registered = hooks.size
        lifecycle("onDestroy")
        val next = Robolectric.buildActivity(Main::class.java).setup()
        try {
            next.get().window.navigationBarColor = Color.BLUE
            lifecycle("onPostResume", next.get()); assertEquals(registered, hooks.size)
            assertEquals(Color.TRANSPARENT, next.get().window.navigationBarColor)
            val input = raw()
            assertSame(input, dispatch(input, activity.window.decorView))
            assertEquals(0, dispatch(input, next.get().window.decorView).systemWindowInsetBottom)
            change(false); assertEquals(Color.BLUE, next.get().window.navigationBarColor)
            assertEquals(Color.BLACK, activity.window.navigationBarColor)
        } finally { next.pause().stop().destroy() }
    }
    @Test fun actualAnimationRegistrationsTrackOverlapAndPropagateEndFailure() {
        change(true, true); lifecycle("onPostResume")
        if (Build.VERSION.SDK_INT >= 30) {
            val first = android.view.WindowInsetsAnimation(WindowInsets.Type.ime(), null, 100)
            val second = android.view.WindowInsetsAnimation(WindowInsets.Type.ime(), null, 200)
            val prepare = hooks.keys.single { it.name == "dispatchWindowInsetsAnimationPrepare" }
            val end = hooks.keys.single { it.name == "dispatchWindowInsetsAnimationEnd" }
            invoke(prepare, d, arrayOf(first)) { null }
            invoke(prepare, d, arrayOf(second)) { null }
            val input = raw(); assertSame(input, dispatch(input))
            invoke(end, d, arrayOf(first)) { null }
            assertSame(input, dispatch(input))
            invoke(end, d, arrayOf(first)) { null }
            assertSame(input, dispatch(input))
            val error = IllegalStateException("native animation end")
            assertSame(error, assertThrows(IllegalStateException::class.java) {
                invoke(end, d, arrayOf(second)) { throw error }
            })
            assertEquals(0, dispatch(input).systemWindowInsetBottom)
        } else {
            assertFalse(hooks.keys.any { it.name.startsWith("dispatchWindowInsetsAnimation") })
            val keyboard = raw(300); assertSame(keyboard, dispatch(keyboard))
            assertEquals(300, keyboard.systemWindowInsetBottom)
            assertEquals(0, dispatch(raw()).systemWindowInsetBottom)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        }
    }
    @Test fun exactMainAndDetailRegistrationsShareChainsNotWindowOwnership() {
        val detail = Robolectric.buildActivity(Detail::class.java).setup()
        val unrelated = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            detail.get().window.navigationBarColor = Color.BLUE
            unrelated.get().window.navigationBarColor = Color.MAGENTA
            val dialog = android.app.Dialog(detail.get())
            change(true)
            lifecycle("onPostResume"); lifecycle("onPostResume", detail.get())
            assertEquals(Color.TRANSPARENT, activity.window.navigationBarColor)
            assertEquals(Color.TRANSPARENT, detail.get().window.navigationBarColor)
            val input = raw()
            assertEquals(0, dispatch(input, d).systemWindowInsetBottom)
            assertEquals(0, dispatch(input, detail.get().window.decorView).systemWindowInsetBottom)
            assertSame(input, dispatch(input, unrelated.get().window.decorView))
            assertSame(input, dispatch(input, dialog.window!!.decorView))
            assertEquals(Color.MAGENTA, unrelated.get().window.navigationBarColor)
            val rootPoint = hooks.keys.single { it.name == "dispatchApplyWindowInsets" }
            assertEquals(1, hooks.getValue(rootPoint).size)
            val registered = hooks.values.sumOf { it.size }
            lifecycle("onDestroy", detail.get())
            assertEquals(Color.BLUE, detail.get().window.navigationBarColor)
            assertSame(input, dispatch(input, detail.get().window.decorView))
            assertEquals(0, dispatch(input, d).systemWindowInsetBottom)
            val next = Robolectric.buildActivity(Detail::class.java).setup()
            try {
                next.get().window.navigationBarColor = Color.GREEN
                lifecycle("onPostResume", next.get())
                assertEquals(registered, hooks.values.sumOf { it.size })
                assertEquals(0, dispatch(input, next.get().window.decorView).systemWindowInsetBottom)
                HookRuntime.install(feature) { throw IllegalStateException("dispose both exact windows") }
                assertTrue(hooks.isEmpty())
                assertEquals(Color.GREEN, next.get().window.navigationBarColor)
                assertEquals(Color.BLACK, activity.window.navigationBarColor)
                assertEquals(Color.BLUE, detail.get().window.navigationBarColor)
                change(false); change(true, true)
                assertEquals(Color.GREEN, next.get().window.navigationBarColor)
            } finally { next.pause().stop().destroy() }
        } finally { detail.pause().stop().destroy(); unrelated.pause().stop().destroy() }
    }
    @Test fun realPlatformRequestedNavigationRestoresWithoutOwningStatusOrCaption() {
        if (Build.VERSION.SDK_INT >= 30) {
            val native = checkNotNull(activity.window.insetsController)
            native.show(WindowInsets.Type.navigationBars())
            native.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar())
            assertTrue(requested(WindowInsets.Type.navigationBars()))
            assertFalse(requested(WindowInsets.Type.statusBars()))
            assertFalse(requested(WindowInsets.Type.captionBar()))
            change(true, true); lifecycle("onPostResume")
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            assertFalse(requested(WindowInsets.Type.statusBars()))
            change(true, false)
            // Platform show/hide is request-based; flush its paused-looper completion before asserting.
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(requested(WindowInsets.Type.navigationBars()))
            assertFalse(requested(WindowInsets.Type.statusBars()))
            assertFalse(requested(WindowInsets.Type.captionBar()))
        } else {
            d.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_FULLSCREEN
            change(true, true); lifecycle("onPostResume")
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            change(true, false)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
        }
    }
    @Test fun hostRequestedHiddenWithTransientVisibleRawInsetsNeverBecomesShowOnRelease() {
        lifecycle("onPostResume"); change(true)
        if (Build.VERSION.SDK_INT >= 30) {
            val native = checkNotNull(activity.window.insetsController)
            native.hide(WindowInsets.Type.navigationBars())
            native.show(WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar())
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            val actual = raw(); rootInput(actual)
            assertTrue(d.rootWindowInsets.isVisible(WindowInsets.Type.navigationBars()))
            change(true, true)
            repeat(3) { dispatch(actual); d.viewTreeObserver.dispatchOnPreDraw() }
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            change(false)
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            assertTrue(requested(WindowInsets.Type.statusBars()))
            assertTrue(requested(WindowInsets.Type.captionBar()))
        } else {
            d.systemUiVisibility = d.systemUiVisibility or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            val actual = raw(); change(true, true)
            repeat(3) { dispatch(actual); d.viewTreeObserver.dispatchOnPreDraw() }
            change(false)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            assertEquals(24, actual.systemWindowInsetTop)
        }
    }
    @Test fun requestedHiddenImeSuspensionAndFeatureDisposeNeverIssuesShow() {
        if (Build.VERSION.SDK_INT >= 30) {
            checkNotNull(activity.window.insetsController).hide(WindowInsets.Type.navigationBars())
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            change(true, true); lifecycle("onPostResume")
            val keyboard = raw(360)
            repeat(3) { assertSame(keyboard, dispatch(keyboard)) }
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            HookRuntime.install(feature) { throw IllegalStateException("dispose while IME suspended") }
            assertFalse(requested(WindowInsets.Type.navigationBars()))
            assertTrue(hooks.isEmpty())
        } else {
            d.systemUiVisibility = d.systemUiVisibility or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            change(true, true); lifecycle("onPostResume")
            val keyboard = raw(360); assertSame(keyboard, dispatch(keyboard))
            HookRuntime.install(feature) { throw IllegalStateException("dispose while IME suspended") }
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            assertTrue(hooks.isEmpty())
        }
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
    }
    @Test fun hostBehaviorWithoutNavigationHideSurvivesOwnWindowAttributesAndDisable() {
        lifecycle("onPostResume") // Register actual root/window hooks while the policy is disabled.
        val input = raw()
        if (Build.VERSION.SDK_INT >= 30) {
            val native = checkNotNull(activity.window.insetsController)
            val nativeNavigation = requested(WindowInsets.Type.navigationBars())
            val nativeStatus = requested(WindowInsets.Type.statusBars())
            hostWrite(native, "setSystemBarsBehavior", 1)
            assertEquals(1, native.systemBarsBehavior)
            change(true, false) // No hide lease: own cutout/flags setters must still preserve HOST behavior.
            assertEquals(1, native.systemBarsBehavior)
            assertEquals(0, dispatch(input).systemWindowInsetBottom)
            assertEquals(1, native.systemBarsBehavior)
            assertEquals(nativeNavigation, requested(WindowInsets.Type.navigationBars()))
            assertEquals(nativeStatus, requested(WindowInsets.Type.statusBars()))
            hostWrite(native, "setSystemBarsBehavior", 2)
            lifecycle("onWindowFocusChanged", activity, true)
            assertEquals(2, native.systemBarsBehavior)
            change(false)
            assertEquals(2, native.systemBarsBehavior)
            assertEquals(nativeNavigation, requested(WindowInsets.Type.navigationBars()))
            assertEquals(nativeStatus, requested(WindowInsets.Type.statusBars()))
        } else {
            val hostUi = d.systemUiVisibility or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            hostWrite(d, "setSystemUiVisibility", hostUi)
            change(true, false)
            assertEquals(0, dispatch(input).systemWindowInsetBottom)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
            change(false)
            assertEquals(hostUi, d.systemUiVisibility)
        }
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
        assertSame(input, dispatch(input))
    }
    @Test fun hostSameValueBehaviorWriteAfterNavigationOwnerSurvivesDisable() {
        change(true, true); lifecycle("onPostResume")
        if (Build.VERSION.SDK_INT >= 30) {
            val native = checkNotNull(activity.window.insetsController)
            assertEquals(2, native.systemBarsBehavior)
            hostWrite(native, "setSystemBarsBehavior", 2)
            change(false)
            assertEquals("same numeric value is a new host owner", 2, native.systemBarsBehavior)
        } else {
            val wanted = d.systemUiVisibility or View.SYSTEM_UI_FLAG_FULLSCREEN
            hostWrite(d, "setSystemUiVisibility", wanted)
            change(false)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
        }
    }
    @Test fun hostNewBehaviorIsRebasedAcrossReassertThenRestoredOnDisable() {
        change(true, true); lifecycle("onPostResume")
        if (Build.VERSION.SDK_INT >= 30) {
            val native = checkNotNull(activity.window.insetsController)
            hostWrite(native, "setSystemBarsBehavior", 1)
            assertEquals(1, native.systemBarsBehavior)
            lifecycle("onWindowFocusChanged", activity, true)
            assertEquals(2, native.systemBarsBehavior)
            change(false)
            assertEquals(1, native.systemBarsBehavior)
        } else {
            val host = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_FULLSCREEN
            hostWrite(d, "setSystemUiVisibility", host)
            lifecycle("onWindowFocusChanged", activity, true)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            change(false)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0)
        }
    }
    @Test fun hostTopAreaColorsCutoutAndLayoutBitsSurviveReassertAndDisable() {
        change(true); lifecycle("onPostResume")
        val window = activity.window
        hostWrite(window, "setStatusBarColor", Color.CYAN)
        hostWrite(window, "setNavigationBarColor", Color.GREEN)
        hostWrite(window, "setNavigationBarDividerColor", Color.YELLOW)
        if (Build.VERSION.SDK_INT >= 29) {
            hostWrite(window, "setStatusBarContrastEnforced", true)
            hostWrite(window, "setNavigationBarContrastEnforced", true)
        }
        val cutoutNever = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
        hostWrite(window, "setAttributes", window.attributes.apply { layoutInDisplayCutoutMode = cutoutNever })
        val hostUi = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        hostWrite(d, "setSystemUiVisibility", hostUi)
        lifecycle("onWindowFocusChanged", activity, true)
        assertEquals(Color.TRANSPARENT, window.statusBarColor)
        assertEquals(Color.TRANSPARENT, window.navigationBarColor)
        assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
            window.attributes.layoutInDisplayCutoutMode)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN != 0)
        if (Build.VERSION.SDK_INT >= 29) assertFalse(window.isStatusBarContrastEnforced)
        change(false)
        assertEquals(Color.CYAN, window.statusBarColor)
        assertEquals(Color.GREEN, window.navigationBarColor)
        assertEquals(Color.YELLOW, window.navigationBarDividerColor)
        assertEquals(cutoutNever, window.attributes.layoutInDisplayCutoutMode)
        if (Build.VERSION.SDK_INT >= 29) {
            assertTrue(window.isStatusBarContrastEnforced)
            assertTrue(window.isNavigationBarContrastEnforced)
        }
        val layoutMask = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        assertEquals(hostUi and layoutMask, d.systemUiVisibility and layoutMask)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR != 0)
    }
    @Test fun realDecorDetachRestoresBeforeLateSettingsAndOtherRootStayNative() {
        change(true, true); lifecycle("onPostResume")
        val input = raw()
        assertEquals(0, dispatch(input).systemWindowInsetBottom)
        assertTrue(d.isAttachedToWindow)
        activity.windowManager.removeViewImmediate(d)
        assertFalse(d.isAttachedToWindow)
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
        change(true, false); change(true, true)
        assertEquals(Color.BLACK, activity.window.navigationBarColor)
        assertSame(input, dispatch(input))
        change(false)
        assertSame(input, dispatch(input))
        val unrelated = FrameLayout(activity)
        assertSame(input, dispatch(input, unrelated))
    }
    @After fun teardown() {
        try { resetRuntime() } finally {
            try {
                if (::activity.isInitialized) activity.failure = null
                if (::host.isInitialized) {
                    host.pause().stop()
                    // removeViewImmediate exercises REAL detach in one test. ActivityController
                    // 4.17 otherwise removes it again solely because Activity.mWindowAdded is stale.
                    // Mirror the framework bookkeeping only after observing the actual detached root;
                    // still run destroy, do not swallow its exceptions or skip lifecycle coverage.
                    if (::activity.isInitialized && !d.isAttachedToWindow)
                        ReflectionHelpers.setField(activity, "mWindowAdded", false)
                    host.destroy()
                }
            } finally {
                previousTargetSdk?.let { RuntimeEnvironment.getApplication().applicationInfo.targetSdkVersion = it }
                if (previousVisible == null) System.clearProperty(visibleProperty)
                else System.setProperty(visibleProperty, previousVisible!!)
            }
        }
    }
    private fun resetRuntime() {
        shadowOf(Looper.getMainLooper()).idle()
        val resources = field(HookRuntime::class.java, "resources").get(null) as MutableMap<*, *>
        resources.values.toList().forEach { owned -> (owned as List<*>).toList().asReversed().forEach { (it as AutoCloseable).close() } }
        for (name in listOf("resources", "handles", "scopes")) (field(HookRuntime::class.java, name).get(null) as MutableMap<*, *>).clear()
        (field(HookRuntime::class.java, "features").get(null) as Bundle).remove(feature)
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(ConfigClient::class.java, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners")) (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache")) field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        hooks.clear()
    }
}
