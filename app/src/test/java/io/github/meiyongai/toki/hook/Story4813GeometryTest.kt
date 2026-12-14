package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

/** Attached Android views, actual layout/window coordinates and dispatched WindowInsets. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35], qualifiers = "mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class Story4813GeometryTest {
    open class Owner(var root: View?) { fun getContainerView(): View? = root }
    private val controller = Robolectric.buildActivity(Activity::class.java)
    private val windowVisibilityProperty = "robolectric.areWindowsMarkedVisible"
    private var previousWindowVisibility: String? = null
    private lateinit var activity: Activity
    private lateinit var stage: FrameLayout
    private lateinit var root: FrameLayout
    private lateinit var owner: Owner
    private lateinit var repair: StoryTopSafeArea
    private var enabled = true
    private lateinit var fixture: HostViews
    private fun story() = fixture.story()
    private fun mount(view: View, parent: FrameLayout = stage, margin: Int = 20) {
        parent.addView(view, FrameLayout.LayoutParams(300, 80).apply { topMargin = margin })
    }
    private fun margin(view: View = root) = (view.layoutParams as ViewGroup.MarginLayoutParams).topMargin
    private fun y(view: View = root) = IntArray(2).also(view::getLocationInWindow)[1]
    private fun layout() {
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 800, 1200)
    }
    @Before fun setUp() {
        previousWindowVisibility = System.getProperty(windowVisibilityProperty)
        System.setProperty(windowVisibilityProperty, "true")
        activity = controller.setup().visible().get()
        activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        stage = FrameLayout(activity)
        activity.setContentView(stage)
        fixture = HostViews(activity)
        root = story(); mount(root); owner = Owner(root)
        repair = StoryTopSafeArea(Owner::class.java) { enabled }
        repair.bind(owner, root)
        layout()
        assertTrue(root.isAttachedToWindow); assertTrue(root.isShown)
        assertEquals(View.VISIBLE, root.windowVisibility)
    }
    @After fun tearDown() {
        try { repair.close() } finally {
            try { controller.pause().stop().destroy() } finally {
                if (previousWindowVisibility == null) System.clearProperty(windowVisibilityProperty)
                else System.setProperty(windowVisibilityProperty, previousWindowVisibility!!)
            }
        }
    }
    private fun frame(): Boolean = !root.viewTreeObserver.dispatchOnPreDraw()
    @Suppress("DEPRECATION")
    private fun dispatch(top: Int, visible: Boolean = true, cutout: Int = 0): WindowInsets {
        val insets = if (Build.VERSION.SDK_INT >= 30) WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, if (visible) top else 0, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, top, 0, 0))
            .setVisible(WindowInsets.Type.statusBars(), visible)
            .setInsets(WindowInsets.Type.displayCutout(), Insets.of(0, cutout, 0, 0)).build()
        else WindowInsets(root.rootWindowInsets!!).replaceSystemWindowInsets(0, if (visible) top else 0, 0, 0)
        // WindowManager delivery seam only: actual WindowInsets, normal View dispatch and location APIs.
        val vr = ReflectionHelpers.callInstanceMethod<Any>(activity.window.decorView, "getViewRootImpl")
        ReflectionHelpers.setField(vr, "mLastWindowInsets", insets)
        stage.dispatchApplyWindowInsets(insets)
        layout()
        assertEquals(top.takeIf { visible } ?: 0, if (Build.VERSION.SDK_INT >= 30)
            root.rootWindowInsets!!.getInsets(WindowInsets.Type.statusBars()).top else root.rootWindowInsets!!.systemWindowInsetTop)
        return insets
    }
    private fun assertFirstFramePrerequisites() {
        val insets = root.rootWindowInsets
        val location = IntArray(2)
        root.getLocationInWindow(location)
        val currentY = location[1]
        @Suppress("DEPRECATION")
        val actualTop = insets?.let {
            if (Build.VERSION.SDK_INT >= 30) it.getInsets(WindowInsets.Type.statusBars()).top
            else maxOf(it.systemWindowInsetTop, it.displayCutout?.safeInsetTop ?: 0)
        } ?: -1
        val progressPresent = root.findViewById<View>(0x7f0a2ed3) != null
        val authorPresent = root.findViewById<View>(0x7f0a1636) != null
        assertTrue(
            "attached=${root.isAttachedToWindow}, isShown=${root.isShown}, visibility=${root.visibility}, " +
                "windowVisibility=${root.windowVisibility}, " +
                "laidOut=${root.isLaidOut}, layoutRequested=${root.isLayoutRequested}, " +
                "insets present=${insets != null}, actual top=$actualTop, current Y=$currentY, " +
                "root.id=${root.id}, progress/author descendant presence=$progressPresent/$authorPresent, " +
                "margin=${margin()}",
            root.isAttachedToWindow && root.isLaidOut && !root.isLayoutRequested &&
                root.windowVisibility == View.VISIBLE && insets != null && actualTop > currentY
        )
    }
    private fun overlap(): Int {
        val top = y() + 40
        dispatch(top)
        assertFirstFramePrerequisites()
        return top
    }

    @Test fun directListenerInvocationCancelsWithProvenOverlap() {
        val top = overlap()
        val bindings = repair.javaClass.getDeclaredField("bindings").apply { isAccessible = true }
        val binding = (bindings.get(repair) as List<*>).single()!!
        val observer = binding.javaClass.getDeclaredField("observer").apply { isAccessible = true }
        val listenerObserver = (observer.get(binding) as java.lang.ref.WeakReference<*>?)?.get()
        val rootObserver = root.viewTreeObserver
        val observerIdentityMatch = listenerObserver === rootObserver
        val listenerObserverAlive = (listenerObserver as? android.view.ViewTreeObserver)?.isAlive
        // API 28 and 35 both use CopyOnWriteArray.mData; inspect without dispatching or mutating it.
        val listenerArray = android.view.ViewTreeObserver::class.java
            .getDeclaredField("mOnPreDrawListeners").apply { isAccessible = true }.get(rootObserver)
        val listeners = listenerArray?.let {
            it.javaClass.getDeclaredField("mData").apply { isAccessible = true }.get(it) as List<*>
        }
        val bindingRegistered = listeners?.any { it === binding } == true
        val beforeY = y()
        val beforeMargin = margin()
        val directResult = binding.javaClass.getDeclaredMethod("onPreDraw").apply {
            isAccessible = true
        }.invoke(binding) as Boolean
        val currentMargin = margin()
        val details = "sdk=${Build.VERSION.SDK_INT}, observer identity match=$observerIdentityMatch, " +
            "listener observer alive=$listenerObserverAlive, listener storage=${listenerArray?.javaClass?.name}, " +
            "listener count=${listeners?.size}, exact binding registered=$bindingRegistered, " +
            "direct callback return=$directResult (expected false), margin before=$beforeMargin, " +
            "current margin=$currentMargin (expected 72), inset top=$top, " +
            "root Y before=$beforeY, root Y after=${y()}, attached=${root.isAttachedToWindow}, " +
            "isShown=${root.isShown}, windowVisibility=${root.windowVisibility}, " +
            "laidOut=${root.isLaidOut}, layoutRequested after callback=${root.isLayoutRequested}"
        assertSame(details, rootObserver, listenerObserver)
        assertTrue(details, bindingRegistered)
        assertTrue(details, !directResult && currentMargin == 72)
    }

    @Test fun provenOverlapCancelsOnlyChangingFrameThenStaysIdempotent() {
        val top = overlap(); val beforeY = y()
        assertFalse(frame()); assertEquals(72, margin())
        // No layout yet: a second pre-draw must neither accumulate nor cancel again.
        assertEquals(beforeY, y()); assertTrue(frame()); assertEquals(72, margin())
        layout(); assertEquals(top + 12, y()); assertTrue(frame()); assertEquals(72, margin())
        repeat(3) { assertTrue(frame()) }; assertFalse(root.isLayoutRequested)
        activity.window.decorView.draw(Canvas(Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)))
    }
    @Test fun noInsetsDoesNotAddDesignGap() {
        dispatch(0); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun alreadyClearRootKeepsNativeMarginWithoutExtraGap() {
        dispatch(y() - 1); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun parentAlreadyInsetPreservesExactlyTwentyDp() {
        stage.setPadding(0, 100, 0, 0); layout(); dispatch(80)
        assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun parentBecomesInsetWhileOwnedRemovesOnlyOurExtra() {
        overlap(); assertFalse(frame()); layout()
        stage.setPadding(0, 160, 0, 0); layout()
        assertFalse(frame()); assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun disableBeforePendingLayoutRestoresNativeImmediately() {
        overlap(); assertFalse(frame()); enabled = false; repair.refresh()
        assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun hotDisableAfterLayoutRestoresAndReenableRecomputes() {
        overlap(); assertFalse(frame()); layout(); enabled = false; repair.refresh()
        assertEquals(20, margin()); layout(); assertTrue(frame())
        enabled = true; repair.refresh(); layout(); assertFalse(frame()); assertEquals(72, margin())
    }
    @Test fun hostMarginRewriteWinsAndBecomesLatestNativeBase() {
        overlap(); assertFalse(frame()); layout()
        (root.layoutParams as ViewGroup.MarginLayoutParams).topMargin = 10
        root.requestLayout(); layout(); assertFalse(frame()); assertEquals(72, margin())
        enabled = false; repair.refresh(); assertEquals(10, margin())
    }
    @Test fun hostMarginRewriteIsNeverClobberedByDisable() {
        overlap(); assertFalse(frame())
        (root.layoutParams as ViewGroup.MarginLayoutParams).topMargin = 99
        enabled = false; repair.refresh(); assertEquals(99, margin())
    }
    @Test fun equalValuedReplacementParamsAreHostOwned() {
        overlap(); assertFalse(frame()); layout()
        val replacement = FrameLayout.LayoutParams(root.layoutParams as FrameLayout.LayoutParams)
        root.layoutParams = replacement
        enabled = false; repair.refresh(); assertSame(replacement, root.layoutParams); assertEquals(72, margin())
    }
    @Test fun insetHeightChangesRecomputeWithoutAccumulation() {
        val top = overlap(); assertFalse(frame()); layout()
        dispatch(top + 20); assertFalse(frame()); assertEquals(92, margin()); layout(); assertTrue(frame())
        dispatch(top); assertFalse(frame()); assertEquals(72, margin()); layout(); assertTrue(frame())
        dispatch(0); assertFalse(frame()); assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun hiddenStatusBarsWithoutCutoutNeverMoveRoot() {
        dispatch(200, visible = false); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun initiallyDetachedBindingWaitsForAttachAndRealInsets() {
        repair.unbind(owner); stage.removeView(root); repair.bind(owner, root)
        assertNull(root.rootWindowInsets); assertEquals(20, margin())
        stage.addView(root); layout(); dispatch(0); assertTrue(frame()); assertEquals(20, margin())
        overlap(); assertFalse(frame()); assertEquals(72, margin())
    }
    @Test fun detachRestoresAndReattachRecomputesForSameOwner() {
        val top = overlap(); assertFalse(frame()); layout()
        stage.removeView(root); assertEquals(20, margin())
        stage.addView(root); layout(); dispatch(top); assertFalse(frame()); assertEquals(72, margin())
    }
    @Test fun reparentRestoresOldOffsetAndAccountsForNewParentOrigin() {
        overlap(); assertFalse(frame()); layout()
        val other = FrameLayout(activity).apply { setPadding(0, 150, 0, 0) }
        stage.addView(other, FrameLayout.LayoutParams(600, 800))
        stage.removeView(root); assertEquals(20, margin()); other.addView(root)
        layout(); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun ownerContainerChangeCleansOldRootAndNeverBindsReplacementImplicitly() {
        overlap(); assertFalse(frame()); layout()
        val replacement = story(); mount(replacement); owner.root = replacement; layout()
        assertFalse(frame()); assertEquals(20, margin()); assertEquals(20, margin(replacement))
        layout(); assertTrue(frame())
    }
    @Test fun twoOwnersAreIndependentAndUnrelatedFeedIsUntouched() {
        val two = story(); mount(two); val second = Owner(two); repair.bind(second, two)
        val feed = FrameLayout(activity); mount(feed, margin = 7); layout(); overlap()
        assertFalse(frame()); assertEquals(72, margin()); assertEquals(72, margin(two)); assertEquals(7, margin(feed))
        repair.unbind(owner); assertEquals(20, margin()); assertEquals(72, margin(two))
        repair.close(); assertEquals(20, margin(two)); assertEquals(7, margin(feed))
    }
    @Test fun wrongIdentitySharedRootOrMissingDescendantFailsClosed() {
        repair.unbind(owner); val shared = Owner(stage); repair.bind(shared, stage)
        val stranger = Owner(root); repair.bind(stranger, stage)
        root.removeView(root.findViewById<View>(0x7f0a1636)); repair.bind(owner, root)
        layout(); overlap(); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun hiddenWindowWithAttachedShownRootFailsClosed() {
        val visibleWindowProperty = System.getProperty(windowVisibilityProperty)
        assertEquals("true", visibleWindowProperty)
        val hiddenController = Robolectric.buildActivity(Activity::class.java)
        var hiddenRepair: StoryTopSafeArea? = null
        try {
            System.setProperty(windowVisibilityProperty, "false")
            val hiddenActivity = hiddenController.setup().visible().get()
            val hiddenStage = FrameLayout(hiddenActivity)
            hiddenActivity.setContentView(hiddenStage)
            val hiddenRoot = HostViews(hiddenActivity).story()
            hiddenStage.addView(hiddenRoot, FrameLayout.LayoutParams(300, 80).apply { topMargin = 20 })
            val hiddenDecor = hiddenActivity.window.decorView
            hiddenDecor.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY))
            hiddenDecor.layout(0, 0, 800, 1200)
            assertTrue(hiddenRoot.isAttachedToWindow)
            assertTrue(hiddenRoot.isShown)
            assertEquals(View.GONE, hiddenRoot.windowVisibility)

            val hiddenOwner = Owner(hiddenRoot)
            hiddenRepair = StoryTopSafeArea(Owner::class.java) { enabled }
            hiddenRepair.bind(hiddenOwner, hiddenRoot)
            val location = IntArray(2)
            hiddenRoot.getLocationInWindow(location)
            val top = location[1] + 40
            @Suppress("DEPRECATION")
            val insets = if (Build.VERSION.SDK_INT >= 30) WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, top, 0, 0))
                .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, top, 0, 0))
                .setVisible(WindowInsets.Type.statusBars(), true).build()
            else WindowInsets(hiddenRoot.rootWindowInsets!!).replaceSystemWindowInsets(0, top, 0, 0)
            val viewRoot = ReflectionHelpers.callInstanceMethod<Any>(hiddenDecor, "getViewRootImpl")
            ReflectionHelpers.setField(viewRoot, "mLastWindowInsets", insets)
            hiddenStage.dispatchApplyWindowInsets(insets)
            hiddenDecor.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY))
            hiddenDecor.layout(0, 0, 800, 1200)
            @Suppress("DEPRECATION")
            val deliveredTop = if (Build.VERSION.SDK_INT >= 30)
                hiddenRoot.rootWindowInsets!!.getInsets(WindowInsets.Type.statusBars()).top
            else hiddenRoot.rootWindowInsets!!.systemWindowInsetTop
            assertEquals(top, deliveredTop)
            hiddenRoot.getLocationInWindow(location)
            assertTrue("actual inset top=$deliveredTop, root Y=${location[1]}", deliveredTop > location[1])
            assertEquals(View.GONE, hiddenRoot.windowVisibility)
            assertTrue(hiddenRoot.isAttachedToWindow)
            assertTrue(hiddenRoot.isShown)
            assertTrue(hiddenRoot.isLaidOut)
            assertFalse(hiddenRoot.isLayoutRequested)
            assertSame(hiddenRoot, hiddenOwner.root)
            assertEquals(20, (hiddenRoot.layoutParams as ViewGroup.MarginLayoutParams).topMargin)
            val beforeY = location[1]
            assertFalse(hiddenRoot.viewTreeObserver.dispatchOnPreDraw())
            assertEquals(20, (hiddenRoot.layoutParams as ViewGroup.MarginLayoutParams).topMargin)
            assertEquals(beforeY, IntArray(2).also(hiddenRoot::getLocationInWindow)[1])
            assertFalse(hiddenRoot.viewTreeObserver.dispatchOnPreDraw())
            assertEquals(20, (hiddenRoot.layoutParams as ViewGroup.MarginLayoutParams).topMargin)
            assertSame(hiddenRoot, hiddenOwner.root)
        } finally {
            try { hiddenRepair?.close() } finally {
                try { hiddenController.pause().stop().destroy() } finally {
                    System.setProperty(windowVisibilityProperty, visibleWindowProperty!!)
                }
            }
        }
    }
    @Test fun hiddenViewAndNonMarginParamsFailClosed() {
        root.visibility = View.INVISIBLE; overlap(); assertTrue(frame()); assertEquals(20, margin())
        root.visibility = View.VISIBLE; root.layoutParams = ViewGroup.LayoutParams(300, 80)
        // Do not ask FrameLayout to cast this unknown host LP during layout.
        assertTrue(frame()); assertEquals(ViewGroup.LayoutParams::class.java, root.layoutParams.javaClass)
    }
    @Test fun lostInsetsRestoreOnlyOwnedMargin() {
        overlap(); assertFalse(frame()); layout()
        val vr = ReflectionHelpers.callInstanceMethod<Any>(activity.window.decorView, "getViewRootImpl")
        val consumed = dispatch(0).consumeSystemWindowInsets()
        ReflectionHelpers.setField(vr, "mLastWindowInsets", consumed)
        activity.window.decorView.dispatchApplyWindowInsets(consumed)
        assertFalse(frame()); assertEquals(20, margin()); layout(); assertTrue(frame())
    }
    @Test fun transformedHierarchyFailsClosedWithoutGeometryGuess() {
        stage.scaleY = 0.5f; overlap(); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun unbindAndDisposeRemoveListenersAndRestoreOnce() {
        overlap(); assertFalse(frame()); repair.unbind(owner); assertEquals(20, margin())
        layout(); assertTrue(frame()); repair.bind(owner, root); assertFalse(frame())
        repair.close(); assertEquals(20, margin()); layout(); assertTrue(frame())
        repair.close(); repair.bind(owner, root); layout(); assertTrue(frame()); assertEquals(20, margin())
    }

    @Test fun exact4821StoryUsesItsOwnResourceNamesAndRejectsOtherFfbTrees() {
        val tree = fixture.story4823()
        assertNull(Story4813Contract.select(tree, allow4821 = true))
        // The 48.2.1 ffb tree has the same topology, with all fourteen IDs two higher.
        val names = listOf("mxv", "k_2", "fo6", "omc", "ffn", "kc8", "wh6", "wh7",
            "wb6", "w_i", "w_j", "w_3", "k_7", "jjz")
        var index = 0
        fun remap(view: View) {
            view.id += 2
            fixture.resources.names[view.id] = names[index++]
            if (view is ViewGroup) for (i in 0 until view.childCount) remap(view.getChildAt(i))
        }
        remap(tree)
        assertEquals(names.size, index)
        assertNull(Story4813Contract.select(tree, allow4823 = true))
        val selection = checkNotNull(Story4813Contract.select(tree, allow4821 = true))
        assertTrue(selection.matches(tree))
        fixture.resources.names[tree.id] = "mxt"
        assertFalse(selection.matches(tree))
    }

    @Test fun exact4823StoryLayoutUsesItsOwnPinnedNamesAndParentTree() {
        repair.close(); stage.removeView(root)
        fixture = HostViews(activity)
        root = fixture.story4823()
        mount(root); owner = Owner(root)
        enabled = true
        repair = StoryTopSafeArea(Owner::class.java, allow4823 = true) { enabled }
        repair.bind(owner, root)
        layout()
        dispatch(24)
        assertFalse("48.2.3 ffb.xml contract should repair the story top safe area", frame())
        assertTrue(margin() > 20)
        repair.unbind(owner)
        assertEquals(20, margin())
    }

    @Test fun exact4823StoryLayoutIsNotAcceptedForOtherHostIdentities() {
        repair.close(); stage.removeView(root)
        fixture = HostViews(activity)
        root = fixture.story4823()
        mount(root); owner = Owner(root)
        repair = StoryTopSafeArea(Owner::class.java) { enabled }
        repair.bind(owner, root)
        layout()
        dispatch(24)
        assertEquals("unverified host identities must leave the story tree untouched", 20, margin())
    }

    /** Host ids/names and the XML tree below are an independent f21.xml fixture, not spec-derived. */
    class HostViews(base: android.content.Context) {
        class HostResources(private val original: android.content.res.Resources) : android.content.res.Resources(
            original.assets, original.displayMetrics, original.configuration) {
            val names = mutableMapOf(
                0x7f0a3d23 to "lln", 0x7f0a2ed3 to "ixm", 0x7f0a1636 to "ebb",
                0x7f0a4638 to "nah", 0x7f0a14f3 to "e3l", 0x7f0a2f4b to "j0v",
                0x7f0a7039 to "v66", 0x7f0a703a to "v67", 0x7f0a6f57 to "v02",
                0x7f0a6f1a to "uye", 0x7f0a6f1b to "uyf", 0x7f0a6f0a to "uxz",
                0x7f0a2ed8 to "ixr", 0x7f0a2b0e to "i8j",
                0x7f0a3cf1 to "mxt", 0x7f0a2ea9 to "k_0", 0x7f0a161b to "fo4",
                0x7f0a45f8 to "oma", 0x7f0a14e0 to "ffl", 0x7f0a2f1e to "kc6",
                0x7f0a6fff to "wh4", 0x7f0a7000 to "wh5", 0x7f0a6f21 to "wb4",
                0x7f0a6ee4 to "w_g", 0x7f0a6ee5 to "w_h", 0x7f0a6ed4 to "w_1",
                0x7f0a2eae to "k_5", 0x7f0a2ae4 to "jjx")
            var packageName = "com.zhiliaoapp.musically"
            var typeName = "id"
            var fullNameOverride: String? = null
            var missing: Int? = null
            private fun entry(id: Int): String? {
                if (missing == id) throw NotFoundException("host id missing")
                return names[id]
            }
            override fun getResourcePackageName(id: Int) = if (entry(id) != null) packageName else original.getResourcePackageName(id)
            override fun getResourceTypeName(id: Int) = if (entry(id) != null) typeName else original.getResourceTypeName(id)
            override fun getResourceEntryName(id: Int) = entry(id) ?: original.getResourceEntryName(id)
            override fun getResourceName(id: Int) = entry(id)?.let { fullNameOverride ?: "$packageName:$typeName/$it" }
                ?: original.getResourceName(id)
        }
        val resources = HostResources(base.resources)
        val context = object : android.content.ContextWrapper(base) {
            override fun getResources(): android.content.res.Resources = this@HostViews.resources
        }
        /** No build dependency, test artifact or production seam: define one named JVM subtype in memory.
         * It intentionally provides FrameLayout geometry, not ConstraintLayout's solver. Root margin
         * semantics are provided by its real FrameLayout parent, just as the pre-existing fixture.
         * Production still rejects generic FrameLayout and reflects the host's actual named class.
         */
        private class ConstraintLoader(parent: ClassLoader) : ClassLoader(parent) {
            fun define(bytes: ByteArray): Class<*> = defineClass(
                "androidx.constraintlayout.widget.ConstraintLayout", bytes, 0, bytes.size)
        }
        private val constraintClass: Class<*> = ConstraintLoader(HostViews::class.java.classLoader!!).define(
            java.io.ByteArrayOutputStream().also { bytes ->
                java.io.DataOutputStream(bytes).use { out ->
                    out.writeInt(0xcafebabe.toInt()); out.writeShort(0); out.writeShort(52); out.writeShort(10)
                    fun utf(text: String) { out.writeByte(1); out.writeUTF(text) }
                    utf("androidx/constraintlayout/widget/ConstraintLayout")
                    out.writeByte(7); out.writeShort(1)
                    utf("android/widget/FrameLayout"); out.writeByte(7); out.writeShort(3)
                    utf("<init>"); utf("(Landroid/content/Context;)V"); utf("Code")
                    out.writeByte(12); out.writeShort(5); out.writeShort(6)
                    out.writeByte(10); out.writeShort(4); out.writeShort(8)
                    out.writeShort(0x21); out.writeShort(2); out.writeShort(4)
                    out.writeShort(0); out.writeShort(0); out.writeShort(1)
                    out.writeShort(1); out.writeShort(5); out.writeShort(6); out.writeShort(1)
                    out.writeShort(7); out.writeInt(18); out.writeShort(2); out.writeShort(2)
                    out.writeInt(6); out.write(byteArrayOf(0x2a, 0x2b, 0xb7.toByte(), 0, 9, 0xb1.toByte()))
                    out.writeShort(0); out.writeShort(0); out.writeShort(0)
                }
            }.toByteArray())
        fun constraint(id: Int): FrameLayout = (constraintClass.getConstructor(android.content.Context::class.java)
            .newInstance(context) as FrameLayout).apply { this.id = id }
        fun frame(id: Int) = FrameLayout(context).apply { this.id = id }
        fun linear(id: Int, direction: Int) = android.widget.LinearLayout(context).apply { this.id = id; orientation = direction }
        private fun put(parent: ViewGroup, child: View, width: Int = 100, height: Int = 10) {
            val params = if (parent is android.widget.LinearLayout) android.widget.LinearLayout.LayoutParams(width, height)
                else FrameLayout.LayoutParams(width, height)
            parent.addView(child, params)
        }
        fun story(): FrameLayout = constraint(0x7f0a3d23).apply {
            put(this, frame(0x7f0a2ed3), 300, 4)
            val author = constraint(0x7f0a1636)
            put(this, author, 300, 60)
            put(author, frame(0x7f0a4638), 32, 32)
            val center = linear(0x7f0a14f3, android.widget.LinearLayout.VERTICAL)
            put(author, center, 160, 50)
            put(center, frame(0x7f0a2f4b))
            put(center, linear(0x7f0a7039, android.widget.LinearLayout.HORIZONTAL))
            put(center, frame(0x7f0a703a))
            for (id in intArrayOf(0x7f0a6f57, 0x7f0a6f1a, 0x7f0a6f1b, 0x7f0a6f0a, 0x7f0a2ed8)) put(author, frame(id))
            put(this, frame(0x7f0a2b0e))
        }
        fun story4823(): FrameLayout = constraint(0x7f0a3cf1).apply {
            put(this, frame(0x7f0a2ea9), 300, 4)
            val section = constraint(0x7f0a161b)
            put(this, section, 300, 60)
            put(section, frame(0x7f0a45f8), 32, 32)
            val center = linear(0x7f0a14e0, android.widget.LinearLayout.VERTICAL)
            put(section, center, 160, 50)
            put(center, frame(0x7f0a2f1e))
            put(center, linear(0x7f0a6fff, android.widget.LinearLayout.HORIZONTAL))
            put(center, frame(0x7f0a7000))
            for (id in intArrayOf(0x7f0a6f21, 0x7f0a6ee4, 0x7f0a6ee5)) put(section, frame(id))
            val rightCenter = frame(0x7f0a6ed4)
            put(section, rightCenter)
            put(section, frame(0x7f0a2eae))
            put(this, frame(0x7f0a2ae4))
        }
        fun guide(): FrameLayout = constraint(0x7f0a3d23).apply {
            put(this, frame(0x7f0a2ed3)); val author = constraint(0x7f0a1636)
            put(this, author); put(author, frame(0x7f0a2ed8))
        }
        fun legacy(): FrameLayout = FrameLayout(context).apply {
            id = 0x7f0a3d87
            addView(View(context).apply { id = 0x7f0a2f35 }, FrameLayout.LayoutParams(100, 4))
            addView(View(context).apply { id = 0x7f0a1553 }, FrameLayout.LayoutParams(100, 30))
        }
    }

    private fun replaceRequired(id: Int, replacement: View) {
        val old = root.findViewById<View>(id)
        val parent = old.parent as ViewGroup
        val params = old.layoutParams
        parent.removeView(old)
        replacement.id = id
        parent.addView(replacement, params)
    }
    private fun assertNoLiveObserver() {
        val bindings = repair.javaClass.getDeclaredField("bindings").apply { isAccessible = true }.get(repair) as List<*>
        for (binding in bindings) {
            val observer = binding!!.javaClass.getDeclaredField("observer").apply { isAccessible = true }.get(binding)
                as java.lang.ref.WeakReference<*>?
            assertNull("closed/rejected binding must stop observing", observer?.get())
        }
    }
    private fun reject(change: () -> Unit) {
        repair.unbind(owner)
        change()
        repair.bind(owner, root)
        layout(); overlap()
        val nativeY = y(); val nativeParams = root.layoutParams
        assertEquals(20, margin()); assertFalse(root.isLayoutRequested)
        assertTrue(frame()); assertTrue(frame())
        assertEquals(20, margin()); assertEquals(nativeY, y())
        assertSame(nativeParams, root.layoutParams); assertSame(root, owner.root)
        assertFalse(root.isLayoutRequested); assertNoLiveObserver()
    }
    @Test fun missingResourceIdentityFailsClosed() {
        reject { fixture.resources.missing = 0x7f0a2ed3 }
    }
    @Test fun wrongResourcePackageFailsClosed() {
        reject { fixture.resources.packageName = "io.github.meiyongai.toki" }
    }
    @Test fun wrongResourceTypeFailsClosed() {
        reject { fixture.resources.typeName = "layout" }
    }
    @Test fun wrongResourceEntryFailsClosed() {
        reject { fixture.resources.names[0x7f0a1636] = "not_ebb" }
    }
    @Test fun inconsistentFullResourceNameFailsClosed() {
        reject { fixture.resources.fullNameOverride = "com.zhiliaoapp.musically:id/not_lln" }
    }
    @Test fun wrongRootIdFailsClosed() {
        reject { root.id = 0x7f0a3d24 }
    }
    @Test fun genericRootEvenWithAllIdsAndNamesFailsClosed() {
        reject {
            val generic = FrameLayout(fixture.context).apply { id = 0x7f0a3d23 }
            while (root.childCount != 0) {
                val child = root.getChildAt(0); root.removeView(child); generic.addView(child)
            }
            stage.removeView(root); root = generic; mount(root); owner.root = root
        }
    }
    @Test fun wrongProgressNodeTypeFailsClosed() {
        reject { replaceRequired(0x7f0a2ed3, View(fixture.context)) }
    }
    @Test fun wrongAuthorConstraintTypeFailsClosed() {
        reject {
            val old = root.findViewById<ViewGroup>(0x7f0a1636)
            val generic = FrameLayout(fixture.context)
            while (old.childCount != 0) {
                val child = old.getChildAt(0); old.removeView(child); generic.addView(child)
            }
            replaceRequired(0x7f0a1636, generic)
        }
    }
    @Test fun wrongCenterLinearTypeFailsClosed() {
        reject {
            val old = root.findViewById<ViewGroup>(0x7f0a14f3)
            val generic = FrameLayout(fixture.context)
            while (old.childCount != 0) {
                val child = old.getChildAt(0); old.removeView(child)
                generic.addView(child, FrameLayout.LayoutParams(100, 10))
            }
            replaceRequired(0x7f0a14f3, generic)
        }
    }
    @Test fun mixedLegacyProgressIdFailsClosed() {
        reject { root.findViewById<View>(0x7f0a2ed3).id = 0x7f0a2f35 }
    }
    @Test fun mixedLegacyAuthorIdFailsClosed() {
        reject { root.findViewById<View>(0x7f0a1636).id = 0x7f0a1553 }
    }
    @Test fun duplicateRequiredIdAnywhereBelowSlotsFailsClosed() {
        reject { root.findViewById<FrameLayout>(0x7f0a2ed8).addView(fixture.frame(0x7f0a2ed3)) }
    }
    @Test fun correctIdOnlyInsideDecoyBranchFailsClosed() {
        reject {
            val progress = root.findViewById<View>(0x7f0a2ed3); root.removeView(progress)
            val decoy = FrameLayout(fixture.context); root.addView(decoy); decoy.addView(progress)
        }
    }
    @Test fun centerChildUnderWrongDirectParentFailsClosed() {
        reject {
            val title = root.findViewById<View>(0x7f0a2f4b)
            (title.parent as ViewGroup).removeView(title)
            root.findViewById<FrameLayout>(0x7f0a1636).addView(title)
        }
    }
    @Test fun guideFgmTreeWithSameTupleFailsClosed() {
        reject { stage.removeView(root); root = fixture.guide(); mount(root); owner.root = root }
    }
    @Test fun missingNormalOnlyAvatarRejectsSameTuple() {
        reject {
            val avatar = root.findViewById<View>(0x7f0a4638)
            (avatar.parent as ViewGroup).removeView(avatar)
        }
    }
    @Test fun exactOwnerClassRejectsUnknownOwnerAndSubclass() {
        repair.unbind(owner)
        repair.bind(Any(), root)
        val subclass = object : Owner(root) {}
        repair.bind(subclass, root)
        layout(); overlap(); assertTrue(frame()); assertEquals(20, margin())
        assertFalse(root.isLayoutRequested); assertNoLiveObserver()
    }
    @Test fun anotherOwnersContainerCannotBindThisRoot() {
        repair.unbind(owner)
        val other = story(); mount(other)
        val stranger = Owner(other); repair.bind(stranger, root)
        layout(); overlap(); assertTrue(frame()); assertEquals(20, margin())
        assertSame(other, stranger.root); assertFalse(root.isLayoutRequested); assertNoLiveObserver()
    }
    @Test fun sameIdChildReplacementRestoresAndDoesNotReselect() {
        overlap(); assertFalse(frame()); layout(); assertEquals(72, margin())
        replaceRequired(0x7f0a2ed3, fixture.frame(0x7f0a2ed3)); layout()
        assertFalse(frame()); assertEquals(20, margin()); assertNoLiveObserver()
        layout(); repeat(3) { assertTrue(frame()) }; assertEquals(20, margin())
        repair.bind(owner, root); layout(); assertFalse(frame()); assertEquals(72, margin())
    }
    @Test fun requiredChildRemovalRestoresAndStopsListener() {
        overlap(); assertFalse(frame()); layout()
        val progress = root.findViewById<View>(0x7f0a2ed3); root.removeView(progress); layout()
        assertFalse(frame()); assertEquals(20, margin()); assertNoLiveObserver()
        root.addView(progress); layout(); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun rootIdMutationRestoresAndNeverFallsBack() {
        overlap(); assertFalse(frame()); layout(); root.id = 0x7f0a3d87
        assertFalse(frame()); assertEquals(20, margin()); assertNoLiveObserver()
        root.id = 0x7f0a3d23; layout(); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun resourceMutationAfterBindRestoresAndStopsListener() {
        overlap(); assertFalse(frame()); layout(); fixture.resources.names[0x7f0a3d23] = "wrong"
        assertFalse(frame()); assertEquals(20, margin()); assertNoLiveObserver()
        fixture.resources.names[0x7f0a3d23] = "lln"; layout(); assertTrue(frame()); assertEquals(20, margin())
    }
    @Test fun replacingModernTreeByLegacyTupleNeverChangesLockedSpec() {
        overlap(); assertFalse(frame()); layout()
        root.removeAllViews(); root.id = 0x7f0a3d87
        root.addView(View(activity).apply { id = 0x7f0a2f35 })
        root.addView(View(activity).apply { id = 0x7f0a1553 }); layout()
        assertFalse(frame()); assertEquals(20, margin()); assertNoLiveObserver()
        layout(); assertTrue(frame()); assertEquals(20, margin())
        repair.bind(owner, root); layout(); assertFalse(frame()); assertEquals(72, margin())
    }
    @Test fun legacyAndModernBindingsRemainIndependentAndLegacyKeepsItsTuple() {
        val old = fixture.legacy(); mount(old); val oldOwner = Owner(old); repair.bind(oldOwner, old)
        layout(); overlap(); assertFalse(frame()); assertEquals(72, margin()); assertEquals(72, margin(old))
        repair.unbind(owner); assertEquals(20, margin()); assertEquals(72, margin(old))
        repair.unbind(oldOwner); assertEquals(20, margin(old)); layout(); assertTrue(frame())
    }
    @Test fun wrongNonMarginParamsNeverWriteOrRequestLayout() {
        repair.unbind(owner); repair.bind(owner, root); layout(); overlap()
        root.layoutParams = ViewGroup.LayoutParams(300, 80)
        // Setting host LP requests layout; do not run FrameLayout's unsupported LP cast.
        val params = root.layoutParams; assertTrue(frame()); assertSame(params, root.layoutParams)
        assertEquals(ViewGroup.LayoutParams::class.java, params.javaClass)
    }

    @Test fun hiddenBarsRespectActualCutoutOnBothSdks() {
        val top = y() + 60
        if (Build.VERSION.SDK_INT >= 30) dispatch(200, visible = false, cutout = top)
        else {
            val cutout = android.view.DisplayCutout(Rect(0, top, 0, 0), listOf(Rect(0, 0, 80, top)))
            val constructor = WindowInsets::class.java.getDeclaredConstructor(Rect::class.java, Rect::class.java,
                Rect::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
                android.view.DisplayCutout::class.java)
            constructor.isAccessible = true
            val insets = constructor.newInstance(Rect(), null, Rect(), false, false, cutout)
            val vr = ReflectionHelpers.callInstanceMethod<Any>(activity.window.decorView, "getViewRootImpl")
            ReflectionHelpers.setField(vr, "mLastWindowInsets", insets)
            stage.dispatchApplyWindowInsets(insets); layout()
            assertEquals(top, root.rootWindowInsets!!.displayCutout!!.safeInsetTop)
        }
        assertFalse(frame()); assertEquals(92, margin()); layout(); assertEquals(top + 12, y())
        assertTrue(frame()); assertEquals(92, margin())
    }
    @Test fun modernGapUsesActualDensityOnBothSdks() {
        val metrics = fixture.resources.displayMetrics
        val oldDensity = metrics.density
        try {
            metrics.density = 2f
            val top = overlap(); val nativeY = y()
            assertEquals(2f, root.resources.displayMetrics.density, 0f)
            assertFalse(frame()); assertEquals(20 + top + 24 - nativeY, margin())
            layout(); assertEquals(top + 24, y()); assertTrue(frame())
            enabled = false; repair.refresh(); assertEquals(20, margin())
        } finally { metrics.density = oldDensity }
    }
    @Test fun selectedAnchorsAreImmutableAndUsedByActualBind() {
        assertEquals(14, Story4813Contract.anchors.size)
        assertThrows(UnsupportedOperationException::class.java) {
            @Suppress("UNCHECKED_CAST")
            (Story4813Contract.anchors as MutableList<Story4813Contract.Anchor>).clear()
        }
        overlap(); assertFalse(frame()); assertEquals(72, margin())
    }
    @Test fun sameNumericRootIdFromModuleResourcesCannotPass() {
        reject {
            val wrong = FrameLayout(activity).apply { id = 0x7f0a3d23 }
            // Even a proper named ConstraintLayout must resolve host resource identities.
            val named = fixture.constraint(0x7f0a3d23)
            while (root.childCount != 0) {
                val child = root.getChildAt(0); root.removeView(child); named.addView(child)
            }
            stage.removeView(root); root = named; mount(root); owner.root = root
            fixture.resources.missing = 0x7f0a3d23
            assertEquals(wrong.id, root.id)
        }
    }
    @Test fun ownerReplacementStopsObservingAndDoesNotRebindWithoutLifecycle() {
        overlap(); assertFalse(frame()); layout()
        val replacement = story(); mount(replacement); owner.root = replacement; layout()
        assertFalse(frame()); assertEquals(20, margin()); assertEquals(20, margin(replacement))
        assertNoLiveObserver(); layout(); assertTrue(frame())
        assertSame(replacement, owner.root); assertEquals(20, margin(replacement))
    }

    @Test fun wrongCenterOrientationRejectsCompleteTree() {
        reject { root.findViewById<android.widget.LinearLayout>(0x7f0a14f3).orientation = android.widget.LinearLayout.HORIZONTAL }
    }
    @Test fun wrongSubtitleRowOrientationRejectsCompleteTree() {
        reject { root.findViewById<android.widget.LinearLayout>(0x7f0a7039).orientation = android.widget.LinearLayout.VERTICAL }
    }
}
