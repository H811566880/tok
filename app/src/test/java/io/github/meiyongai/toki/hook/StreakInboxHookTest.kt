package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.app.Fragment
import android.os.SystemClock
import android.widget.Button
import io.github.meiyongai.toki.hook.streak.StreakFloatingButton
import org.robolectric.Shadows.shadowOf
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
    private open class Recorder : StreakInboxHook.Runtime {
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
    private fun install(configuration: (((Boolean) -> Unit) -> AutoCloseable)? = null,
        factory: () -> Recorder = { Recorder() }) {
        StreakInboxHook.init(module, loader, { context ->
            assertSame(activity.applicationContext, context)
            factory().also { records += it }
        }, InboxFixture88481::class.java, configuration)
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
    private fun dispatch(root: ViewGroup, event: MotionEvent, original: () -> Any? = { true }): Any? =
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
    private class TouchRecorder88487 : Recorder() {
        var button: StreakFloatingButton? = null
        var intents = 0
        override fun attach(root: FrameLayout) {
            super.attach(root)
            button = StreakFloatingButton.attach(root, null) { _, _ -> intents++ }
        }
        override fun activate() { super.activate(); button!!.setContext(1, 1, true) }
        override fun beforeRootDispatch(root: FrameLayout, event: MotionEvent) {
            super.beforeRootDispatch(root, event); button!!.observeRootTouchEvent(event)
        }
        override fun deactivate() { button?.setContext(2, 1, false); super.deactivate() }
        override fun close() { button?.detach(); super.close() }
    }
    class ProvenRoot88487(context: Context) : ViewGroup(context) {
        override fun generateDefaultLayoutParams(): ViewGroup.LayoutParams =
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            setMeasuredDimension(View.MeasureSpec.getSize(widthSpec), View.MeasureSpec.getSize(heightSpec))
            for (i in 0 until childCount) measureChild(getChildAt(i), widthSpec, heightSpec)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                child.layout(paddingLeft, paddingTop, paddingLeft + child.measuredWidth,
                    paddingTop + child.measuredHeight)
            }
        }
    }
    /** Host-loader shape fixture; no new AndroidX dependency and no source file alias. */
    private fun hostRoots88487(): List<ViewGroup> {
        val shape = ProvenRoot88487::class.java
        val old = shape.name.replace('.', '/')
        val original = shape.getResourceAsStream("/" + old + ".class")!!.use { it.readBytes() }
        return listOf("androidx.constraintlayout.widget.ConstraintLayout", "X.02JC").map { name ->
            val input = java.io.DataInputStream(java.io.ByteArrayInputStream(original))
            val bytes = java.io.ByteArrayOutputStream()
            val output = java.io.DataOutputStream(bytes)
            output.writeInt(input.readInt()); output.writeShort(input.readUnsignedShort())
            output.writeShort(input.readUnsignedShort())
            val count = input.readUnsignedShort(); output.writeShort(count)
            var index = 1
            while (index < count) {
                val tag = input.readUnsignedByte(); output.writeByte(tag)
                if (tag == 1) output.writeUTF(input.readUTF().replace(old, name.replace('.', '/')))
                else {
                    val size = when (tag) {
                        3, 4, 9, 10, 11, 12, 17, 18 -> 4
                        5, 6 -> 8
                        7, 8, 16, 19, 20 -> 2
                        15 -> 3
                        else -> error("class constant tag")
                    }
                    val constant = ByteArray(size); input.readFully(constant); output.write(constant)
                    if (tag == 5 || tag == 6) index++
                }
                index++
            }
            output.write(input.readBytes())
            val fixtureLoader = object : ClassLoader(loader) {
                fun define(): Class<*> {
                    val code = bytes.toByteArray()
                    return defineClass(name, code, 0, code.size)
                }
            }
            val type = fixtureLoader.define()
            assertEquals(ViewGroup::class.java, type.superclass)
            (type.getConstructor(Context::class.java).newInstance(activity) as ViewGroup).also {
                assertNotSame(shape.classLoader, it.javaClass.classLoader)
            }
        }
    }
    private fun mount88487(root: ViewGroup) {
        stage.addView(root, FrameLayout.LayoutParams(300, 500)); layout()
    }
    private fun touch88487(root: ViewGroup, action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        try { assertEquals(true, dispatch(root, event) { root.dispatchTouchEvent(event) }) }
        finally { event.recycle() }
    }
    @Config(sdk = [28, 35])
    @Test fun provenNonFrameRootsMountOrdinaryChildWithoutChangingHostTree88487() {
        install()
        for (root in hostRoots88487()) {
            val owner = InboxFixture88481()
            val hostList = View(activity)
            val hostParams = ViewGroup.LayoutParams(241, 333)
            root.addView(hostList, hostParams)
            val title = FrameLayout(activity)
            val titleParams = ViewGroup.LayoutParams(300, 44)
            root.addView(title, titleParams)
            mount88487(root)
            val params = root.layoutParams
            val split = root.isMotionEventSplittingEnabled
            var hostLayouts = 0
            root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> hostLayouts++ }
            life(owner, "onViewCreated", root, null); layout()
            assertEquals(2, root.childCount)
            life(owner, "onHiddenChanged", false); assertEquals(2, root.childCount)
            life(owner, "onResume"); layout()
            val surface = records.last().root.get()!!
            assertNotSame(root, surface); assertSame(root, surface.parent)
            assertSame(surface, root.getChildAt(2)); assertEquals(3, root.childCount)
            assertFalse(surface.isClickable); assertFalse(surface.isFocusable)
            assertEquals(ViewGroup.LayoutParams::class.java, surface.layoutParams.javaClass)
            assertEquals(root.width, surface.width); assertEquals(root.height, surface.height)
            assertSame(stage, root.parent); assertSame(params, root.layoutParams)
            assertSame(hostList, root.getChildAt(0)); assertSame(hostParams, hostList.layoutParams)
            assertSame(title, root.getChildAt(1)); assertSame(titleParams, title.layoutParams)
            assertEquals(44, title.height); assertEquals(split, root.isMotionEventSplittingEnabled)
            root.setPadding(11, 13, 17, 19)
            root.layoutParams.width = 250; root.layoutParams.height = 400; root.requestLayout(); layout()
            assertTrue(hostLayouts > 0)
            assertEquals(11, surface.left); assertEquals(13, surface.top)
            assertEquals(root.width - 17, surface.right); assertEquals(root.height - 19, surface.bottom)
            repeat(4) { layout() }; assertEquals(3, root.childCount)
            life(owner, "onPause") { assertNull(surface.parent) }
            assertEquals(2, root.childCount); assertSame(hostParams, hostList.layoutParams)
            assertSame(titleParams, title.layoutParams); assertEquals(split, root.isMotionEventSplittingEnabled)
            life(owner, "onDestroyView"); stage.removeView(root)
        }
    }
    @Config(sdk = [28, 35])
    @Test fun actualRootObserverUsesSurfaceIdentityAndRealFingerWhileBlankHitsHost88487() {
        install(factory = { TouchRecorder88487() })
        for (root in hostRoots88487()) {
            var hostTaps = 0
            val host = View(activity).apply { setOnClickListener { hostTaps++ } }
            root.addView(host, ViewGroup.LayoutParams(300, 500)); mount88487(root)
            val owner = InboxFixture88481(); life(owner, "onViewCreated", root, null); life(owner, "onResume"); layout()
            val runtime = records.last() as TouchRecorder88487
            val surface = runtime.root.get()!!
            val method = root.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
            assertEquals(ViewGroup::class.java, method.declaringClass)
            assertNotSame(root, surface)
            touch88487(root, MotionEvent.ACTION_DOWN, 20f, 20f)
            touch88487(root, MotionEvent.ACTION_UP, 20f, 20f)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(1, hostTaps); assertEquals(0, runtime.intents)
            val button = runtime.button!!
            val x = surface.left + button.x + button.width / 2f
            val y = surface.top + button.y + button.height / 2f
            touch88487(root, MotionEvent.ACTION_DOWN, x, y)
            touch88487(root, MotionEvent.ACTION_UP, x, y)
            assertEquals(1, runtime.intents); assertEquals(1, hostTaps)
            val multi = event(2, MotionEvent.ACTION_POINTER_DOWN or (1 shl 8))
            try {
                assertEquals(false, dispatch(root, multi) {
                    assertSame(multi, runtime.event); assertEquals(2, runtime.pointers)
                    assertEquals(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), multi.action); false
                })
            } finally { multi.recycle() }
            touch88487(root, MotionEvent.ACTION_DOWN, x, y)
            val down = event(2, MotionEvent.ACTION_POINTER_DOWN or (1 shl 8))
            try { dispatch(root, down) { true } } finally { down.recycle() }
            touch88487(root, MotionEvent.ACTION_UP, x, y); assertEquals(1, runtime.intents)
            life(owner, "onPause"); assertNull(surface.parent)
            val observed = runtime.calls.count { it == "observe" }
            val stale = event()
            try { dispatch(root, stale) { false } } finally { stale.recycle() }
            assertEquals(observed, runtime.calls.count { it == "observe" })
            assertFalse(button.performClick()); assertEquals(1, runtime.intents)
            life(owner, "onDestroyView"); stage.removeView(root)
        }
    }
    @Config(sdk = [28, 35])
    @Test fun actualAdapterPresetEntryMountsWithoutHostBindingAndAcceptsNormalTap88487() {
        StreakInboxHook.init(module, loader, { context ->
            StreakFeature.Adapter(context, { null }, { _, _ -> error("no binding means no delegate") })
        }, InboxFixture88481::class.java)
        val root = hostRoots88487().first(); mount88487(root)
        val owner = InboxFixture88481(); life(owner, "onViewCreated", root, null); life(owner, "onResume"); layout()
        assertEquals(1, root.childCount)
        val surface = root.getChildAt(0) as FrameLayout
        // The real non-Frame Inbox surface now owns only the gray hand.
        // Preset choice is exclusively the module settings bridge, never a host Button.
        assertTrue((0 until surface.childCount).none { surface.getChildAt(it) is Button })
        val button = (0 until surface.childCount).map { surface.getChildAt(it) }.filterIsInstance<StreakFloatingButton>().single()
        assertFalse(button.isUsed)
        assertFalse(button.performClick())
        val x = surface.left + button.x + button.width / 2f
        val y = surface.top + button.y + button.height / 2f
        touch88487(root, MotionEvent.ACTION_DOWN, x, y)
        touch88487(root, MotionEvent.ACTION_UP, x, y)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(button.isUsed)
        assertFalse(button.performClick())
        assertEquals(1, surface.childCount)
        assertTrue(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()?.isShowing != true)
        life(owner, "onPause"); assertNull(surface.parent); assertEquals(0, root.childCount)
        val phases = field("features").get(null) as Bundle
        assertEquals("PAUSED", phases.getBundle(StreakInboxHook.FEATURE)!!.getString("detail"))
        life(owner, "onDestroyView")
        assertEquals("CLOSED", phases.getBundle(StreakInboxHook.FEATURE)!!.getString("detail"))
    }
    @Config(sdk = [28, 35])
    @Test fun nonFrameCleanupReentryAndConfigurationFenceBeforeHost88487() {
        var notify: ((Boolean) -> Unit)? = null
        var subscriptions = 0
        install(configuration = { listener ->
            notify = listener; subscriptions++; listener(true)
            AutoCloseable { subscriptions-- }
        })
        val root = hostRoots88487().last(); mount88487(root)
        val owner = InboxFixture88481(); life(owner, "onViewCreated", root, null); life(owner, "onResume"); layout()
        var old = records.last(); var surface = old.root.get()!!
        notify!!(false)
        assertEquals("close", old.calls.last()); assertNull(surface.parent); assertEquals(0, root.childCount)
        layout(); assertEquals(1, records.size)
        notify!!(true); layout(); assertEquals(2, records.size)
        old = records.last(); surface = old.root.get()!!
        life(owner, "onHiddenChanged", true) { assertNull(surface.parent); assertEquals("close", old.calls.last()) }
        layout(); assertEquals(2, records.size)
        life(owner, "onHiddenChanged", false); layout(); assertEquals(3, records.size)
        old = records.last(); surface = old.root.get()!!
        stage.removeView(root); assertNull(surface.parent); assertEquals("close", old.calls.last())
        stage.addView(root); layout(); assertEquals(4, records.size); assertEquals(1, root.childCount)
        old = records.last(); surface = old.root.get()!!
        life(owner, "onPause") { assertNull(surface.parent); assertEquals("close", old.calls.last()) }
        repeat(3) { layout() }; assertEquals(4, records.size)
        life(owner, "onResume"); layout(); assertEquals(5, records.size)
        surface = records.last().root.get()!!
        life(owner, "onDestroyView") { assertNull(surface.parent) }
        stage.removeView(root); stage.addView(root); layout(); assertEquals(0, root.childCount)
        notify!!(false); notify!!(true); assertEquals(5, records.size)
        resetRuntime(); assertEquals(0, subscriptions)
        notify!!(true); layout(); assertEquals(0, root.childCount)
    }
    @Config(sdk = [28, 35])
    @Test fun unknownViewGroupRemainsRejectedAndFrameRootKeepsIdentity88487() {
        install()
        val owner = InboxFixture88481(); val unknown = ProvenRoot88487(activity); mount88487(unknown)
        life(owner, "onViewCreated", unknown, null); life(owner, "onResume"); layout()
        assertEquals(0, unknown.childCount); assertTrue(records.isEmpty()); assertEquals(5, hooks.size)
        val frameOwner = InboxFixture88481(); val frame = root(); enter(frameOwner, frame)
        assertSame(frame, records.single().root.get()); assertEquals(0, frame.childCount)
    }
    @Config(sdk = [28, 35])
    @Test fun nonFrameFailureRollsBackOwnedSurfaceAndOriginalExceptionPropagates88487() {
        install(factory = { Recorder().apply { failObserve = true; failDeactivate = true } })
        val root = hostRoots88487().first(); mount88487(root)
        val owner = InboxFixture88481(); life(owner, "onViewCreated", root, null); life(owner, "onResume"); layout()
        val runtime = records.single(); val surface = runtime.root.get()!!
        val event = event(2); val sentinel = IllegalStateException("host sentinel")
        try {
            try {
                dispatch(root, event) {
                    assertNull(surface.parent); assertEquals("close", runtime.calls.last()); throw sentinel
                }
                fail("host failure must escape")
            } catch (actual: IllegalStateException) { assertSame(sentinel, actual) }
            assertEquals(0, root.childCount); assertFalse(HookRuntime.scope(StreakInboxHook.FEATURE).active)
        } finally { event.recycle() }
    }
    @Config(sdk = [28, 35])
    @Test fun nonFrameDrawNeverInventsResumeOrStealsCurrentAndOldExitKeepsPhase88487() {
        install()
        val roots = hostRoots88487(); val a = InboxFixture88481(); val b = InboxFixture88481()
        mount88487(roots[0]); mount88487(roots[1])
        life(a, "onViewCreated", roots[0], null); layout(); assertTrue(records.isEmpty())
        roots[0].alpha = 0f; life(a, "onResume"); assertTrue(records.isEmpty())
        roots[0].alpha = 1f; layout(); assertEquals(1, records.size)
        life(b, "onViewCreated", roots[1], null); life(b, "onResume"); layout()
        assertEquals(2, records.size); assertEquals(0, roots[0].childCount)
        io.github.meiyongai.toki.hook.streak.StreakDiagnostics.set(
            io.github.meiyongai.toki.hook.streak.StreakDiagnostics.Phase.READY)
        repeat(3) { layout() }
        life(a, "onPause"); life(a, "onDestroyView"); stage.removeView(roots[0]); layout()
        val features = field("features").get(null) as Bundle
        assertEquals("READY", features.getBundle(StreakInboxHook.FEATURE)!!.getString("detail"))
        assertEquals(2, records.size); assertEquals(1, roots[1].childCount)
    }
    class FrameworkFragment88487 : Fragment() {
        var callback: ((String, List<Any?>, () -> Unit) -> Unit)? = null
        var rootFactory: ((Context) -> View)? = null
        override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, state: Bundle?): View =
            rootFactory!!.invoke(inflater.context)
        private fun lifecycle(name: String, args: List<Any?> = emptyList(), original: () -> Unit) {
            val invoke = callback
            if (invoke == null) original() else invoke(name, args, original)
        }
        override fun onViewCreated(view: View, state: Bundle?) = lifecycle("onViewCreated", listOf(view, state)) {
            super.onViewCreated(view, state)
        }
        override fun onResume() = lifecycle("onResume") { super.onResume() }
        override fun onPause() = lifecycle("onPause") { super.onPause() }
        override fun onHiddenChanged(hidden: Boolean) = lifecycle("onHiddenChanged", listOf(hidden)) {
            super.onHiddenChanged(hidden)
        }
        override fun onDestroyView() = lifecycle("onDestroyView") { super.onDestroyView() }
    }
    @Config(sdk = [28, 35])
    @Test fun actualFrameworkFragmentManagerCallbacksUseInheritedStateAndFencePause88487() {
        StreakInboxHook.init(module, loader, { Recorder().also { records += it } }, FrameworkFragment88487::class.java)
        for (name in listOf("getView", "isResumed", "isHidden", "isAdded"))
            assertEquals(Fragment::class.java, FrameworkFragment88487::class.java.getMethod(name).declaringClass)
        val fragment = FrameworkFragment88487()
        val proven = hostRoots88487().first()
        fragment.rootFactory = { proven }
        fragment.callback = { name, args, original ->
            val method = FrameworkFragment88487::class.java.declaredMethods.single { it.name == name }
            call(fragment, method, args) { original(); null }
        }
        val container = FrameLayout(activity).apply { id = View.generateViewId() }
        stage.addView(container, FrameLayout.LayoutParams(300, 500)); layout()
        val manager = activity.fragmentManager
        manager.beginTransaction().add(container.id, fragment).commit()
        manager.executePendingTransactions(); layout()
        assertTrue(fragment.isAdded); assertTrue(fragment.isResumed)
        assertSame(proven, fragment.view); assertEquals(1, records.size)
        val one = records.last(); val surface = one.root.get()!!
        assertNotSame(proven, surface); assertSame(proven, surface.parent)
        manager.beginTransaction().hide(fragment).commit(); manager.executePendingTransactions(); layout()
        assertTrue(fragment.isHidden); assertEquals("close", one.calls.last()); assertNull(surface.parent)
        manager.beginTransaction().show(fragment).commit(); manager.executePendingTransactions(); layout()
        assertFalse(fragment.isHidden); assertEquals(2, records.size)
        val two = records.last(); assertNotSame(one, two)
        manager.beginTransaction().remove(fragment).commit(); manager.executePendingTransactions()
        assertNull(fragment.view); assertEquals("close", two.calls.last()); assertEquals(0, proven.childCount)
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
