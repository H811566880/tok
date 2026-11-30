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
class StoryTopSafeAreaTest {
    class Owner(var root: View?) { fun getContainerView(): View? = root }
    private val controller = Robolectric.buildActivity(Activity::class.java)
    private val windowVisibilityProperty = "robolectric.areWindowsMarkedVisible"
    private var previousWindowVisibility: String? = null
    private lateinit var activity: Activity
    private lateinit var stage: FrameLayout
    private lateinit var root: FrameLayout
    private lateinit var owner: Owner
    private lateinit var repair: StoryTopSafeArea
    private var enabled = true
    private fun story() = FrameLayout(activity).apply {
        id = 0x7f0a3d87
        addView(View(activity).apply { id = 0x7f0a2f35 }, FrameLayout.LayoutParams(100, 4))
        addView(View(activity).apply { id = 0x7f0a1553 }, FrameLayout.LayoutParams(100, 30))
    }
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
        val progressPresent = root.findViewById<View>(0x7f0a2f35) != null
        val authorPresent = root.findViewById<View>(0x7f0a1553) != null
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
    @Test @Config(sdk = [35]) fun hiddenBarsStillRespectVisibleCutoutType() {
        val top = y() + 60; dispatch(200, visible = false, cutout = top)
        assertFalse(frame()); assertEquals(92, margin()); layout(); assertEquals(top + 12, y())
    }
    @Test @Config(sdk = [28]) fun legacyCutoutWithHiddenStatusBarUsesActualSafeTop() {
        val top = y() + 60
        val cutout = android.view.DisplayCutout(Rect(0, top, 0, 0), listOf(Rect(0, 0, 80, top)))
        val constructor = WindowInsets::class.java.getDeclaredConstructor(Rect::class.java, Rect::class.java,
            Rect::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, android.view.DisplayCutout::class.java)
        constructor.isAccessible = true
        val insets = constructor.newInstance(Rect(), null, Rect(), false, false, cutout)
        val vr = ReflectionHelpers.callInstanceMethod<Any>(activity.window.decorView, "getViewRootImpl")
        ReflectionHelpers.setField(vr, "mLastWindowInsets", insets)
        stage.dispatchApplyWindowInsets(insets)
        assertFalse(frame()); assertEquals(92, margin()); layout(); assertEquals(top + 12, y())
    }
    @Test @Config(qualifiers = "xhdpi") fun nativeGapScalesWithDensityNotHardcodedPixels() {
        val top = overlap(); val original = y(); val density = root.resources.displayMetrics.density
        assertEquals(2f, density, 0f); assertFalse(frame())
        assertEquals(20 + top + 24 - original, margin()); layout(); assertEquals(top + 24, y())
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
        root.removeView(root.findViewById<View>(0x7f0a1553)); repair.bind(owner, root)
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
            val hiddenRoot = FrameLayout(hiddenActivity).apply {
                id = 0x7f0a3d87
                addView(View(hiddenActivity).apply { id = 0x7f0a2f35 }, FrameLayout.LayoutParams(100, 4))
                addView(View(hiddenActivity).apply { id = 0x7f0a1553 }, FrameLayout.LayoutParams(100, 30))
            }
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
}
