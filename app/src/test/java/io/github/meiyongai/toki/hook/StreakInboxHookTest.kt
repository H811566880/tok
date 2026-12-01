package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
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
class StreakInboxHookTest {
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
    private class Recorder : StreakInboxHook.Runtime {
        val calls = mutableListOf<String>()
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
    private fun install() {
        StreakInboxHook.init(module, loader, { context ->
            assertSame(activity.applicationContext, context)
            Recorder().also { records += it }
        }, InboxFixture88481::class.java)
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
            assertTrue(it.isAttachedToWindow); assertTrue(it.isShown)
            assertEquals(View.VISIBLE, it.windowVisibility)
        }
    private fun enter(owner: InboxFixture88481, root: View) {
        life(owner, "onViewCreated", root, null)
        assertTrue(records.isEmpty() || records.last().calls.last() == "close")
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
    @Test fun registersOnlyFiveExactLifecycleDescriptorsWithoutHostSymbolsOrFactoryWork() {
        install()
        assertEquals(setOf("onViewCreated", "onResume", "onPause", "onHiddenChanged", "onDestroyView"),
            hooks.keys.map { it.name }.toSet())
        assertEquals(listOf(View::class.java, Bundle::class.java),
            hooks.keys.single { it.name == "onViewCreated" }.parameterTypes.toList())
        assertEquals(listOf(Boolean::class.javaPrimitiveType),
            hooks.keys.single { it.name == "onHiddenChanged" }.parameterTypes.toList())
        assertTrue(records.isEmpty())
    }
    @Test fun realResumeOnlyHiddenPauseReentryAndDestroyFenceBeforeHost() {
        install(); val owner = InboxFixture88481(); val root = root()
        life(owner, "onViewCreated", root, null); layout()
        assertTrue(records.isEmpty())
        life(owner, "onHiddenChanged", false); assertTrue(records.isEmpty())
        life(owner, "onResume") { assertTrue(records.isEmpty()) }
        val one = records.single(); assertEquals(listOf("attach", "activate"), one.calls)
        life(owner, "onHiddenChanged", true) {
            assertEquals(listOf("deactivate", "close"), one.calls.takeLast(2))
        }
        layout(); assertEquals(1, records.size)
        life(owner, "onHiddenChanged", false)
        val two = records.last(); assertNotSame(one, two)
        life(owner, "onPause") { assertEquals("close", two.calls.last()) }
        life(owner, "onHiddenChanged", false); layout(); assertEquals(2, records.size)
        life(owner, "onResume"); val three = records.last()
        life(owner, "onDestroyView") { assertEquals("close", three.calls.last()); assertNull(three.root.get()) }
        val count = records.size
        stage.removeView(root); stage.addView(root); layout()
        life(owner, "onResume"); assertEquals(count, records.size)
    }
    @Test fun visibilityAddedAndActualRootIdentityAllFailClosed() {
        install(); val owner = InboxFixture88481(); val root = root()
        owner.added = false; enter(owner, root); assertTrue(records.isEmpty())
        owner.added = true; owner.hidden = true; layout(); assertTrue(records.isEmpty())
        owner.hidden = false; owner.actual = FrameLayout(activity); layout(); assertTrue(records.isEmpty())
        owner.actual = root; stage.visibility = View.INVISIBLE; layout(); assertTrue(records.isEmpty())
        stage.visibility = View.VISIBLE; root.alpha = 0f; layout(); assertTrue(records.isEmpty())
        root.alpha = 1f; layout(); assertEquals(1, records.size)
        val runtime = records.single(); owner.resumed = false; layout()
        assertEquals("close", runtime.calls.last())
        owner.resumed = true; layout(); assertEquals(2, records.size)
    }
    @Test fun nonFrameRootNeverWrappedAndHostLayoutParamsNeverChanged() {
        install(); val owner = InboxFixture88481()
        val root = LinearLayout(activity)
        val params = FrameLayout.LayoutParams(231, 143)
        stage.addView(root, params); layout(); enter(owner, root); layout()
        assertTrue(records.isEmpty()); assertSame(stage, root.parent)
        assertSame(params, root.layoutParams); assertEquals(0, root.childCount)
        assertEquals(5, hooks.size)
    }
    @Test fun inheritedRootSeesOriginalTwoPointersBeforeUnmodifiedSiblingDispatch() {
        install(); val owner = InboxFixture88481(); val root = root()
        val params = root.layoutParams
        val siblingEvents = mutableListOf<Int>()
        val sibling = object : View(activity) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                siblingEvents += event.actionMasked; return true
            }
        }
        root.addView(sibling, FrameLayout.LayoutParams(300, 500)); layout()
        enter(owner, root); val runtime = records.single()
        val dispatchMethod = root.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
        assertEquals(ViewGroup::class.java, dispatchMethod.declaringClass)
        val split = root.isMotionEventSplittingEnabled
        val down = event(); val multi = event(2, MotionEvent.ACTION_POINTER_DOWN or (1 shl 8))
        try {
            assertEquals(true, dispatch(root, down) { root.dispatchTouchEvent(down) })
            assertEquals(true, dispatch(root, multi) {
                assertSame(multi, runtime.event); assertEquals(2, runtime.pointers)
                assertEquals(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), multi.action)
                root.dispatchTouchEvent(multi)
            })
            assertTrue(siblingEvents.contains(MotionEvent.ACTION_DOWN))
            assertTrue(siblingEvents.contains(MotionEvent.ACTION_POINTER_DOWN))
            assertEquals(split, root.isMotionEventSplittingEnabled)
            assertSame(params, root.layoutParams); assertSame(sibling, root.getChildAt(0))
            val before = runtime.calls.size; val other = FrameLayout(activity)
            assertEquals(false, dispatch(other, multi) { false })
            assertEquals(before, runtime.calls.size)
        } finally { down.recycle(); multi.recycle() }
    }
    @Test fun pageTransferDoesNotLetOldOwnerReclaimOrNestedAncestorDoubleObserve() {
        install(); val a = InboxFixture88481(); val one = root()
        enter(a, one); val old = records.single()
        val b = InboxFixture88481(); val two = root(true)
        life(b, "onViewCreated", two, null); life(b, "onResume")
        assertEquals("close", old.calls.last()); val active = records.last()
        repeat(3) { layout() }; assertEquals(2, records.size)
        val event = event(2)
        try {
            val inherited = one.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
            val customMethod = two.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
            assertEquals(true, call(two, customMethod, listOf(event)) {
                call(two, inherited, listOf(event)) { true }
            })
            assertEquals(1, active.calls.count { it == "observe" })
            dispatch(one, event) { true }; assertEquals("close", old.calls.last())
            life(a, "onPause"); life(a, "onDestroyView")
            assertEquals("observe", active.calls.last())
        } finally { event.recycle() }
    }
    @Test fun detachClosesAndReattachMustAttachAgainWhileDestroyRemovesListener() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        val original = records.single(); stage.removeView(root)
        assertEquals(listOf("deactivate", "close"), original.calls.takeLast(2))
        stage.addView(root); layout()
        val fresh = records.last(); assertNotSame(original, fresh)
        assertEquals(listOf("attach", "activate"), fresh.calls)
        life(owner, "onDestroyView"); val count = records.size
        stage.removeView(root); stage.addView(root); layout(); assertEquals(count, records.size)
    }
    @Test fun registrationFailureRevokesEveryEarlierRealHandleAndLateCallbacks() {
        failRegistration = "onPause"; install()
        assertEquals(setOf("onViewCreated", "onResume"), unhooked.map { it.name }.toSet())
        val owner = InboxFixture88481(); val root = root()
        life(owner, "onViewCreated", root, null); life(owner, "onResume"); layout()
        assertTrue(records.isEmpty()); assertFalse(HookRuntime.scope(StreakInboxHook.FEATURE).active)
    }
    @Test fun dynamicDispatchRegistrationFailureClosesAndRevokesLifecycleHooks() {
        install(); val owner = InboxFixture88481(); val root = root()
        failRegistration = "dispatchTouchEvent"; enter(owner, root)
        assertTrue(records.isEmpty()); assertEquals(5, unhooked.size)
        assertFalse(HookRuntime.scope(StreakInboxHook.FEATURE).active)
        layout(); life(owner, "onResume"); assertTrue(records.isEmpty())
    }
    @Test fun observerFailureStillProceedsSameEventAndRollsBackAllOwnedHooks() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        val runtime = records.single(); runtime.failObserve = true
        val event = event(2)
        try {
            assertEquals(false, dispatch(root, event) {
                assertSame(event, runtime.event); assertEquals("close", runtime.calls.last()); false
            })
            assertEquals(6, unhooked.size)
            assertFalse(HookRuntime.scope(StreakInboxHook.FEATURE).active)
            dispatch(root, event) { true }
            assertEquals(1, runtime.calls.count { it == "observe" })
        } finally { event.recycle() }
    }
    @Test fun failedDeactivateStillClosesAndHostPauseAlwaysRuns() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        val runtime = records.single(); runtime.failDeactivate = true
        life(owner, "onPause") { assertEquals("close", runtime.calls.last()) }
        assertFalse(owner.resumed); assertFalse(HookRuntime.scope(StreakInboxHook.FEATURE).active)
    }
    @Test fun originalFailureIsNeverSwallowedOrReplaced() {
        install(); val owner = InboxFixture88481(); val root = root(); enter(owner, root)
        val failure = IllegalArgumentException("host sentinel")
        val event = event()
        try {
            try { dispatch(root, event) { throw failure }; fail("must propagate host") }
            catch (actual: IllegalArgumentException) { assertSame(failure, actual) }
            assertTrue(HookRuntime.scope(StreakInboxHook.FEATURE).active)
        } finally { event.recycle() }
    }
    @Test fun productionTargetCannotBeReplacedByFixtureClassLoaderAlias() {
        val alias = object : ClassLoader(loader) {
            override fun loadClass(name: String): Class<*> =
                if (name == "com.ss.android.ugc.aweme.inbox.v2.InboxFragmentV2")
                    InboxFixture88481::class.java else super.loadClass(name)
        }
        StreakInboxHook.init(module, alias) { Recorder().also { records += it } }
        assertTrue(hooks.isEmpty()); assertTrue(records.isEmpty())
        assertFalse(HookRuntime.scope(StreakInboxHook.FEATURE).active)
    }
    @Test fun attachedShownButHiddenWindowNeverCreatesRuntimeOrDispatchHook() {
        System.setProperty(windowVisible, "false")
        val controller = Robolectric.buildActivity(Activity::class.java)
        try {
            val hidden = controller.setup().visible().get()
            val root = FrameLayout(hidden)
            hidden.setContentView(root)
            val decor = hidden.window.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 400, 800)
            assertTrue(root.isAttachedToWindow); assertTrue(root.isShown)
            assertEquals(View.GONE, root.windowVisibility)
            install(); val owner = InboxFixture88481()
            enter(owner, root)
            decor.viewTreeObserver.dispatchOnPreDraw()
            assertTrue(records.isEmpty())
            assertEquals(5, hooks.size)
            assertTrue(HookRuntime.scope(StreakInboxHook.FEATURE).active)
        } finally {
            try { controller.pause().stop().destroy() }
            finally { System.setProperty(windowVisible, "true") }
        }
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
