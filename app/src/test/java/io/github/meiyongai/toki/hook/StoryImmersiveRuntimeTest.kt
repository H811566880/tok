package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

/** Drives the actual registration entry, not a simulated bI1 policy. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35], qualifiers = "mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class StoryImmersiveRuntimeTest {
    class Component {
        var root: View? = null
        var throwBind = false
        var throwUnbind = false
        fun getContainerView(): View? = root
        fun onViewCreated(view: View) { if (throwBind) throw IllegalStateException("native bind"); root = view }
        fun unBind() { if (throwUnbind) throw IllegalStateException("native unbind"); root = null }
        fun onHostDestroy() { root = null }
    }
    private val feature = "ImmersiveFullScreenHook"
    private val hooks = linkedMapOf<Executable, XposedInterface.Hooker>()
    private val controller = Robolectric.buildActivity(Activity::class.java)
    private val windowVisibilityProperty = "robolectric.areWindowsMarkedVisible"
    private var previousWindowVisibility: String? = null
    private lateinit var activity: Activity
    private lateinit var root: FrameLayout
    private lateinit var prefs: SharedPreferences
    private var revision = 1L
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = if (name ==
            "com.ss.android.ugc.aweme.story.feed.immersive.component.toparea.StoryImmersiveTopAreaComponent")
            Component::class.java else super.loadClass(name)
    }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    private fun layout() {
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 800, 1200)
    }
    @Before fun setUp() {
        previousWindowVisibility = System.getProperty(windowVisibilityProperty)
        System.setProperty(windowVisibilityProperty, "true")
        HookRuntime.start("story-runtime") { _, _ -> }
        resetRuntime()
        activity = controller.setup().visible().get()
        activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        val stage = FrameLayout(activity); activity.setContentView(stage)
        root = FrameLayout(activity).apply {
            id = 0x7f0a3d87
            addView(View(activity).apply { id = 0x7f0a2f35 }, FrameLayout.LayoutParams(100, 4))
            addView(View(activity).apply { id = 0x7f0a1553 }, FrameLayout.LayoutParams(100, 30))
        }
        stage.addView(root, FrameLayout.LayoutParams(300, 80).apply { topMargin = 20 })
        layout()
        assertEquals(View.VISIBLE, root.windowVisibility)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("story-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean("immersive_full_screen", true).commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = proxy(XposedInterface::class.java) { method, args -> when (method.name) {
            "log" -> null
            "hook" -> {
                val executable = args!![0] as Executable
                proxy(method.returnType) { option, options -> when (option.name) {
                    "intercept" -> {
                        check(hooks.put(executable, options!![0] as XposedInterface.Hooker) == null)
                        proxy(option.returnType) { handle, _ -> when (handle.name) {
                            "unhook" -> { hooks.remove(executable); null }
                            "getExecutable" -> executable
                            else -> throw AssertionError(handle.name)
                        } }
                    }
                    else -> throw AssertionError(option.name)
                } }
            }
            else -> throw AssertionError(method.name)
        } } as XposedInterface
        val module = object : XposedModule() {}.apply { attachFramework(framework) {} }
        var failed: Throwable? = null
        HookRuntime.install(feature) {
            try { ImmersiveFullScreenHook.installStorySafeArea(module, loader) }
            catch (error: Throwable) { failed = error; throw error }
        }
        failed?.let { throw it }
        assertEquals(setOf("onViewCreated", "unBind", "onHostDestroy"), hooks.keys.map { it.name }.toSet())
        assertEquals(3, hooks.size)
    }
    private fun invoke(owner: Component, name: String, vararg values: Any?) {
        val point = Component::class.java.methods.single { it.name == name }
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { method, _ -> when (method.name) {
            "getThisObject" -> owner
            "getExecutable" -> point
            "getArgs" -> values.toList()
            "proceed" -> { proceeded++; point.invoke(owner, *values) }
            else -> throw AssertionError(method.name)
        } } as XposedInterface.Chain
        try { hooks.getValue(point).intercept(chain) } finally { assertEquals(1, proceeded) }
    }
    private fun assertFirstFramePrerequisites() {
        val insets = root.rootWindowInsets
        val location = IntArray(2)
        root.getLocationInWindow(location)
        val currentY = location[1]
        @Suppress("DEPRECATION")
        val actualTop = insets?.let {
            if (android.os.Build.VERSION.SDK_INT >= 30) it.getInsets(WindowInsets.Type.statusBars()).top
            else maxOf(it.systemWindowInsetTop, it.displayCutout?.safeInsetTop ?: 0)
        } ?: -1
        val progressPresent = root.findViewById<View>(0x7f0a2f35) != null
        val authorPresent = root.findViewById<View>(0x7f0a1553) != null
        assertTrue(
            "attached=${root.isAttachedToWindow}, isShown=${root.isShown}, visibility=${root.visibility}, " +
                "windowVisibility=${root.windowVisibility}, " +
                "laidOut=${root.isLaidOut}, layoutRequested=${root.isLayoutRequested}, " +
                "insets present=${insets != null}, actual top=$actualTop, current Y=$currentY, " +
                "root.id=${root.id}, progress/author descendant presence=$progressPresent/$authorPresent, " +
                "margin=${margin()}",
            root.isAttachedToWindow && root.isShown && root.isLaidOut && !root.isLayoutRequested &&
                root.windowVisibility == View.VISIBLE && insets != null && actualTop > currentY
        )
    }
    private fun overlap() {
        val location = IntArray(2); root.getLocationInWindow(location)
        val insets = WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(),
            android.graphics.Insets.of(0, location[1] + 40, 0, 0)).setVisible(WindowInsets.Type.statusBars(), true).build()
        val vr = ReflectionHelpers.callInstanceMethod<Any>(activity.window.decorView, "getViewRootImpl")
        ReflectionHelpers.setField(vr, "mLastWindowInsets", insets)
        activity.window.decorView.dispatchApplyWindowInsets(insets)
        layout()
        assertFirstFramePrerequisites()
    }
    private fun frame() = !root.viewTreeObserver.dispatchOnPreDraw()
    private fun margin() = (root.layoutParams as ViewGroup.MarginLayoutParams).topMargin
    @Test fun registeredAfterOriginalBindingAndHotConfigRestoresWithoutNewLifecycle() {
        val owner = Component(); invoke(owner, "onViewCreated", root)
        assertSame(root, owner.root); layout(); overlap(); assertFalse(frame()); assertEquals(72, margin())
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision).putBoolean("immersive_full_screen", false).commit())
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun registeredUnbindFinallyRestoresEvenWhenNativeThrows() {
        val owner = Component(); invoke(owner, "onViewCreated", root)
        layout(); overlap(); assertFalse(frame()); owner.throwUnbind = true
        assertThrows(Throwable::class.java) { invoke(owner, "unBind") }
        assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun registeredHostDestroyAndFeatureDisposeRestorePendingOffsets() {
        val owner = Component(); invoke(owner, "onViewCreated", root)
        layout(); overlap(); assertFalse(frame()); invoke(owner, "onHostDestroy"); assertEquals(20, margin())
        invoke(owner, "onViewCreated", root); layout(); overlap(); assertFalse(frame())
        HookRuntime.install(feature) { throw IllegalStateException("test feature disposal") }
        assertTrue(hooks.isEmpty()); assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun nativeBindFailureNeverLeavesGeometryListener() {
        val owner = Component().apply { throwBind = true }
        assertThrows(Throwable::class.java) { invoke(owner, "onViewCreated", root) }
        layout(); overlap(); assertTrue(frame()); assertEquals(20, margin())
    }
    @After fun tearDown() {
        try { resetRuntime() } finally {
            try { controller.pause().stop().destroy() } finally {
                if (previousWindowVisibility == null) System.clearProperty(windowVisibilityProperty)
                else System.setProperty(windowVisibilityProperty, previousWindowVisibility!!)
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
