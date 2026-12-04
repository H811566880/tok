package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.WindowManager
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

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 29, 30, 35])
@LooperMode(LooperMode.Mode.PAUSED)
@Suppress("DEPRECATION")
class ImmersiveWindowControllerTest {
    open class Main : Activity()
    class Child : Main()
    class Other : Activity()
    private val host = Robolectric.buildActivity(Main::class.java)
    private lateinit var activity: Main
    private lateinit var policy: ImmersiveWindowController.Policy
    private lateinit var controller: ImmersiveWindowController
    private class Nav : ImmersiveWindowController.Navigation {
        // Verified host-requested visibility, never the transient raw Insets visibility.
        override var visible: Boolean? = true
        override var behavior = 0
        val calls = mutableListOf<Boolean>()
        override fun visibility(visible: Boolean) { calls.add(visible); this.visible = visible }
    }
    private val nav = Nav()
    private val d get() = activity.window.decorView
    private val w get() = activity.window
    @Before fun setup() {
        activity = host.setup().get()
        policy = ImmersiveWindowController.Policy(true, false, false)
        controller = ImmersiveWindowController(Main::class.java, { policy }, { nav })
        w.navigationBarColor = Color.BLACK; w.navigationBarDividerColor = Color.RED
        w.setFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = true
        d.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }
    @After fun teardown() { controller.close(); host.pause().stop().destroy() }
    private fun enable(hide: Boolean = false) {
        policy = ImmersiveWindowController.Policy(true, true, hide); controller.lifecycle(activity)
    }
    private fun disable() { policy = policy.copy(immersive = false); controller.refresh() }
    private fun raw(bottom: Int = 48, stable: Int = 48): WindowInsets {
        if (Build.VERSION.SDK_INT < 29) return org.robolectric.util.ReflectionHelpers.callConstructor(WindowInsets::class.java, org.robolectric.util.ReflectionHelpers.ClassParameter.from(Rect::class.java, Rect(3, 24, 5, bottom))).also {
            ReflectionHelpers.setField(it, "mStableInsets", Rect(3, 24, 5, stable))
            ReflectionHelpers.setField(it, "mStableInsetsConsumed", false)
        }
        val builder = WindowInsets.Builder().setSystemWindowInsets(Insets.of(3, 24, 5, bottom))
            .setStableInsets(Insets.of(3, 24, 5, stable))
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
                .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
                .setVisible(WindowInsets.Type.statusBars(), true)
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(3, 0, 5, stable))
                .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(), Insets.of(3, 0, 5, stable))
                .setVisible(WindowInsets.Type.navigationBars(), true)
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, if (bottom > stable) bottom else 0))
                .setVisible(WindowInsets.Type.ime(), bottom > stable)
        }
        return builder.build()
    }
    private fun dispatch(input: WindowInsets): WindowInsets {
        val lease = controller.dispatch(d, input) ?: error("missing root lease")
        try { assertNull(controller.dispatch(d, input)); return lease.insets } finally { lease.close() }
    }
    /** Real InsetsState path: Builder alone loses compatIgnoreVisibility. */
    private fun stableHiddenStatusInput(): WindowInsets {
        val type = Class.forName("android.view.InsetsState")
        val state = type.getDeclaredConstructor().newInstance()
        type.getMethod("setDisplayFrame", Rect::class.java).invoke(state, Rect(0, 0, 800, 1200))
        val sourceType = Class.forName("android.view.InsetsSource")
        fun source(id: Int, publicType: Int, frame: Rect, visible: Boolean) {
            val source = if (Build.VERSION.SDK_INT == 30)
                type.getMethod("getSource", Int::class.javaPrimitiveType).invoke(state, id)
            else type.getMethod("getOrCreateSource", Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType).invoke(state, id, publicType)
            sourceType.getMethod("setFrame", Rect::class.java).invoke(source, frame)
            sourceType.getMethod("setVisible", Boolean::class.javaPrimitiveType).invoke(source, visible)
        }
        source(0, WindowInsets.Type.statusBars(), Rect(0, 0, 800, 24), false)
        source(1, WindowInsets.Type.navigationBars(), Rect(0, 1152, 800, 1200), true)
        val calculate = type.declaredMethods.single { it.name == "calculateInsets" &&
            it.returnType == WindowInsets::class.java }
        calculate.isAccessible = true
        val result = if (Build.VERSION.SDK_INT == 30) {
            val rootType = Class.forName("android.view.ViewRootImpl")
            val mode = rootType.getDeclaredField("sNewInsetsMode").apply { isAccessible = true }
            val before = mode.getInt(null)
            try {
                mode.setInt(null, rootType.getDeclaredField("NEW_INSETS_MODE_FULL").getInt(null))
                calculate.invoke(state, Rect(0, 0, 800, 1200), null, false, false, null,
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, 0,
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE, null)
            } finally { mode.setInt(null, before) }
        } else calculate.invoke(state, Rect(0, 0, 800, 1200), null, false,
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, 0,
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE, WindowManager.LayoutParams.TYPE_APPLICATION, 1, null)
        return result as WindowInsets
    }
    private fun metadata(input: WindowInsets, name: String): Any =
        WindowInsets::class.java.getDeclaredField(name).apply { isAccessible = true }.get(input)!!
    @Test fun hiddenStatusStableCompatMetadataSurvivesActualBottomRewrite() {
        enable()
        if (Build.VERSION.SDK_INT >= 30) {
            val input = stableHiddenStatusInput()
            assertFalse(input.isVisible(WindowInsets.Type.statusBars()))
            assertEquals(0, input.getInsets(WindowInsets.Type.statusBars()).top)
            assertEquals(24, input.systemWindowInsetTop)
            assertEquals(true, metadata(input, "mCompatIgnoreVisibility"))
            assertEquals(48, input.systemWindowInsetBottom)
            val builderOnly = WindowInsets.Builder(input).build()
            assertEquals(false, metadata(builderOnly, "mCompatIgnoreVisibility"))
            assertEquals(0, builderOnly.systemWindowInsetTop)
            val result = dispatch(input)
            assertNotSame(input, result)
            assertEquals(0, result.getInsets(WindowInsets.Type.navigationBars()).bottom)
            assertEquals(0, result.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom)
            assertEquals(24, result.systemWindowInsetTop)
            assertFalse(result.isVisible(WindowInsets.Type.statusBars()))
            assertEquals(metadata(input, "mCompatInsetsTypes"), metadata(result, "mCompatInsetsTypes"))
            assertEquals(metadata(input, "mCompatIgnoreVisibility"), metadata(result, "mCompatIgnoreVisibility"))
            assertEquals(48, input.systemWindowInsetBottom)
            assertEquals(48, input.getInsets(WindowInsets.Type.navigationBars()).bottom)
        } else {
            d.systemUiVisibility = d.systemUiVisibility or View.SYSTEM_UI_FLAG_FULLSCREEN
            val input = raw(); val result = dispatch(input)
            assertEquals(0, result.systemWindowInsetBottom)
            assertEquals(24, result.systemWindowInsetTop)
            assertEquals(24, result.stableInsetTop)
            assertEquals(if (Build.VERSION.SDK_INT == 28) 48 else 0, result.stableInsetBottom)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
        }
    }
    @Test fun hideAcquisitionSamplesHostRequestAfterMasterFillOnly() {
        enable()
        if (Build.VERSION.SDK_INT >= 30) nav.visible = false
        else d.systemUiVisibility = d.systemUiVisibility or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        dispatch(raw()) // Actual visible Insets must not replace the host's requested hidden state.
        policy = policy.copy(hideNavigation = true); controller.refresh()
        assertEquals(0, dispatch(raw()).systemWindowInsetBottom)
        policy = policy.copy(hideNavigation = false); controller.refresh()
        if (Build.VERSION.SDK_INT >= 30) {
            assertFalse(nav.calls.any { it }); assertEquals(false, nav.visible)
        } else assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        disable()
        if (Build.VERSION.SDK_INT >= 30) assertFalse(nav.calls.any { it })
        else assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
    }
    @Test fun originallyHiddenLeaseIsNotResampledByImeSuspendOrClose() {
        nav.visible = false
        d.systemUiVisibility = d.systemUiVisibility or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        enable(true)
        val keyboard = raw(300)
        assertSame(keyboard, dispatch(keyboard))
        repeat(3) { assertSame(keyboard, dispatch(keyboard)) }
        controller.close()
        assertEquals(Color.BLACK, w.navigationBarColor)
        assertNull(controller.dispatch(d, keyboard))
        if (Build.VERSION.SDK_INT >= 30) {
            assertFalse("IME suspension may not issue native show", nav.calls.any { it })
            assertEquals(false, nav.visible)
        } else assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
    }
    @Test fun disabledAndHideOnlyAndNotReadyAreNoOps() {
        for (p in listOf(ImmersiveWindowController.Policy(true, false, false),
            ImmersiveWindowController.Policy(true, false, true), ImmersiveWindowController.Policy(false, true, true))) {
            policy = p; controller.lifecycle(activity)
            assertEquals(Color.BLACK, w.navigationBarColor)
            assertEquals(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR, d.systemUiVisibility)
            val input = raw(); assertSame(input, dispatch(input)); assertTrue(nav.calls.isEmpty())
            assertEquals(Color.RED, w.navigationBarDividerColor)
        }
    }
    @Test fun fillChangesActualBottomInputAndTransparentPrerequisitesNotStatusVisibility() {
        enable(); val input = raw(); val result = dispatch(input)
        assertEquals(0, result.systemWindowInsetBottom)
        assertEquals(if (Build.VERSION.SDK_INT == 28) 48 else 0, result.stableInsetBottom)
        assertEquals(input.systemWindowInsetTop, result.systemWindowInsetTop)
        assertEquals(input.systemWindowInsetLeft, result.systemWindowInsetLeft)
        assertEquals(input.systemWindowInsetRight, result.systemWindowInsetRight)
        assertEquals(Color.TRANSPARENT, w.navigationBarColor); assertEquals(Color.TRANSPARENT, w.navigationBarDividerColor)
        assertTrue(w.attributes.flags and WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS != 0)
        assertEquals(0, w.attributes.flags and WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN != 0)
        assertEquals(Color.TRANSPARENT, w.statusBarColor)
        if (Build.VERSION.SDK_INT >= 29) assertFalse(w.isNavigationBarContrastEnforced)
        assertTrue(nav.calls.isEmpty())
    }
    @Test fun navigationToggleRestoresNativeStateAndFillRemains() {
        enable(true)
        if (Build.VERSION.SDK_INT >= 30) assertEquals(listOf(false), nav.calls)
        else assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        policy = policy.copy(hideNavigation = false); controller.refresh()
        if (Build.VERSION.SDK_INT >= 30) assertEquals(listOf(false, true), nav.calls)
        else assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
        assertEquals(Color.TRANSPARENT, w.navigationBarColor)
        assertEquals(0, dispatch(raw()).systemWindowInsetBottom)
        disable(); assertEquals(Color.BLACK, w.navigationBarColor)
        assertEquals(Color.RED, w.navigationBarDividerColor)
        assertEquals(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR, d.systemUiVisibility)
    }
    @Test fun preexistingHiddenNavigationIsNotShownOnRelease() {
        nav.visible = false
        d.systemUiVisibility = d.systemUiVisibility or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        enable(true); policy = policy.copy(hideNavigation = false); controller.refresh()
        if (Build.VERSION.SDK_INT >= 30) {
            assertFalse(nav.calls.any { it }); assertEquals(false, nav.visible)
        }
        else assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
    }
    @Test fun imeInputIsIdenticalAndDoesNotHideOrConsumeKeyboard() {
        enable(true); val input = raw(300)
        assertSame(input, dispatch(input))
        if (Build.VERSION.SDK_INT >= 30) assertEquals(true, nav.calls.last())
        else assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
        assertEquals(0, dispatch(raw()).systemWindowInsetBottom)
        if (Build.VERSION.SDK_INT >= 30) assertEquals(false, nav.calls.last())
    }
    @Test fun transientSwipeInsetsAndFramesNeverRehide() {
        enable(true); val before = nav.calls.size
        repeat(8) { dispatch(raw()); d.viewTreeObserver.dispatchOnPreDraw() }
        assertEquals(before, nav.calls.size)
    }
    @Test fun unrelatedActivitySubclassAndDialogNeverReceivePolicy() {
        val other = Robolectric.buildActivity(Other::class.java).setup()
        val child = Robolectric.buildActivity(Child::class.java).setup()
        try {
            policy = policy.copy(immersive = true, hideNavigation = true)
            controller.lifecycle(other.get()); controller.lifecycle(child.get())
            val input = raw()
            assertNull(controller.dispatch(other.get().window.decorView, input))
            assertNull(controller.dispatch(child.get().window.decorView, input))
            enable(); val dialog = Dialog(activity)
            assertNull(controller.dispatch(dialog.window!!.decorView, input))
        } finally { other.pause().stop().destroy(); child.pause().stop().destroy() }
    }
    @Test fun disconnectAndCloseRestoreAndLateCallbacksAreHarmless() {
        enable(true); policy = policy.copy(ready = false); controller.refresh()
        assertEquals(Color.BLACK, w.navigationBarColor)
        assertEquals(Color.RED, w.navigationBarDividerColor)
        assertEquals(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR, d.systemUiVisibility)
        val input = raw(); assertSame(input, dispatch(input))
        policy = policy.copy(ready = true); controller.refresh(); assertEquals(Color.TRANSPARENT, w.navigationBarColor)
        controller.close(); assertEquals(Color.BLACK, w.navigationBarColor)
        controller.lifecycle(activity); assertNull(controller.dispatch(d, input))
    }
    @Test fun destroyRecreationUsesFreshStateAndIgnoresDestroyedIdentity() {
        enable(); controller.destroy(activity); assertEquals(Color.BLACK, w.navigationBarColor)
        controller.lifecycle(activity); assertEquals(Color.BLACK, w.navigationBarColor)
        val next = Robolectric.buildActivity(Main::class.java).setup()
        try {
            next.get().window.navigationBarColor = Color.BLUE
            controller.lifecycle(next.get()); assertEquals(Color.TRANSPARENT, next.get().window.navigationBarColor)
            controller.close(); assertEquals(Color.BLUE, next.get().window.navigationBarColor)
        } finally { next.pause().stop().destroy() }
    }
    @Test fun foreignColorsAndStatusBitsSurviveReassertAndDisable() {
        enable(true)
        w.navigationBarColor = Color.GREEN; w.navigationBarDividerColor = Color.YELLOW
        controller.windowWritten(w, "setNavigationBarColor", Color.GREEN)
        controller.windowWritten(w, "setNavigationBarDividerColor", Color.YELLOW)
        d.systemUiVisibility = controller.composeUi(d, d.systemUiVisibility or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        if (Build.VERSION.SDK_INT >= 30) {
            nav.behavior = 2
            controller.behaviorWritten(checkNotNull(w.insetsController), 2)
        }
        controller.lifecycle(activity); disable()
        assertEquals(Color.GREEN, w.navigationBarColor); assertEquals(Color.YELLOW, w.navigationBarDividerColor)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
        assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR != 0)
        if (Build.VERSION.SDK_INT < 30) assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
        else assertEquals(2, nav.behavior)
    }
    @Test fun rootLeaseDoesNotChangePaddingAndReentrancyEndsExactly() {
        d.setPadding(7, 11, 13, 17); enable()
        val input = raw(); val lease = controller.dispatch(d, input)!!
        assertNull(controller.dispatch(d, input)); lease.close()
        controller.dispatch(d, input)!!.close()
        assertEquals(7, d.paddingLeft); assertEquals(11, d.paddingTop)
        assertEquals(13, d.paddingRight); assertEquals(17, d.paddingBottom)
    }
    @Test fun legacyStatusShowClearsFullscreenButNavigationStaysTransient() {
        enable(true)
        if (Build.VERSION.SDK_INT < 30) {
            val hostShown = d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN.inv() and
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv()
            d.systemUiVisibility = controller.composeUi(d, hostShown)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
            policy = policy.copy(hideNavigation = false); controller.refresh()
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        } else {
            val original = nav.calls.size
            d.systemUiVisibility = controller.composeUi(d, View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
            repeat(3) { dispatch(raw()) }
            assertEquals(original, nav.calls.size)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
            policy = policy.copy(hideNavigation = false); controller.refresh()
            assertEquals(true, nav.visible)
        }
    }
    @Test fun stickyCompositionPreservesStatusOwnerChoice() {
        enable(true)
        val value = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val result = controller.composeUi(d, value)
        assertEquals(0, result and View.SYSTEM_UI_FLAG_FULLSCREEN)
        assertEquals(value, result and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv())
        if (Build.VERSION.SDK_INT < 30) assertTrue(result and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0)
        disable(); assertEquals(value, controller.composeUi(d, value))
    }
    @Test fun typedOrLegacyGeometryAndVisibilityArePreservedIncludingGestures() {
        if (Build.VERSION.SDK_INT >= 30) {
        val gesture = Insets.of(9, 10, 11, 32)
        val input = WindowInsets.Builder(raw()).setInsets(WindowInsets.Type.systemGestures(), gesture)
            .setInsetsIgnoringVisibility(WindowInsets.Type.systemGestures(), gesture)
            .setInsets(WindowInsets.Type.mandatorySystemGestures(), Insets.of(5, 6, 7, 18))
            .setInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures(), Insets.of(5, 6, 7, 18))
            .setInsets(WindowInsets.Type.tappableElement(), Insets.of(1, 2, 3, 10))
            .setInsetsIgnoringVisibility(WindowInsets.Type.tappableElement(), Insets.of(1, 2, 3, 10))
            .setInsets(WindowInsets.Type.captionBar(), Insets.of(0, 8, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsets.Type.captionBar(), Insets.of(0, 8, 0, 0)).build()
        enable(); val result = dispatch(input)
        assertEquals(gesture, result.getInsets(WindowInsets.Type.systemGestures()))
        for (type in listOf(WindowInsets.Type.systemGestures(), WindowInsets.Type.mandatorySystemGestures(),
            WindowInsets.Type.tappableElement(), WindowInsets.Type.captionBar(), WindowInsets.Type.displayCutout())) {
            assertEquals(input.getInsets(type), result.getInsets(type))
            assertEquals(input.getInsetsIgnoringVisibility(type), result.getInsetsIgnoringVisibility(type))
            assertEquals(input.isVisible(type), result.isVisible(type))
        }
        assertEquals(3, result.getInsets(WindowInsets.Type.navigationBars()).left)
        assertEquals(5, result.getInsets(WindowInsets.Type.navigationBars()).right)
        assertEquals(0, result.getInsets(WindowInsets.Type.navigationBars()).bottom)
        assertEquals(input.getInsets(WindowInsets.Type.statusBars()), result.getInsets(WindowInsets.Type.statusBars()))
        assertEquals(input.isVisible(WindowInsets.Type.navigationBars()), result.isVisible(WindowInsets.Type.navigationBars()))
        assertEquals(0, result.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom)
        } else {
            enable(); val input = raw(); val result = dispatch(input)
            assertEquals(0, result.systemWindowInsetBottom)
            assertEquals(3, result.systemWindowInsetLeft); assertEquals(5, result.systemWindowInsetRight)
            assertEquals(24, result.stableInsetTop)
            assertEquals(3, result.stableInsetLeft); assertEquals(5, result.stableInsetRight)
            if (Build.VERSION.SDK_INT == 29) {
                val gesture = Insets.of(7, 9, 11, 21)
                val rich = WindowInsets.Builder(input).setSystemGestureInsets(gesture)
                    .setMandatorySystemGestureInsets(Insets.of(2, 3, 4, 18))
                    .setTappableElementInsets(Insets.of(1, 2, 3, 12)).build()
                val adjusted = dispatch(rich)
                assertEquals(0, adjusted.systemWindowInsetBottom)
                assertEquals(rich.systemGestureInsets, adjusted.systemGestureInsets)
                assertEquals(rich.mandatorySystemGestureInsets, adjusted.mandatorySystemGestureInsets)
                assertEquals(rich.tappableElementInsets, adjusted.tappableElementInsets)
            }
        }
    }
    @Test fun sideNavigationAndBottomCutoutAreNotStripped() {
        enable()
        if (Build.VERSION.SDK_INT >= 30) {
            val input = WindowInsets.Builder(raw(0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(48, 0, 0, 0))
                .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(), Insets.of(48, 0, 0, 0)).build()
            assertSame(input, dispatch(input))
        } else { val input = raw(0, 0); assertSame(input, dispatch(input)) }
        if (Build.VERSION.SDK_INT >= 29) {
            val cutout = android.view.DisplayCutout(Rect(0, 0, 0, 12), listOf(Rect(0, 980, 30, 1000)))
            val input = WindowInsets.Builder(raw()).setDisplayCutout(cutout).build()
            assertSame(input, dispatch(input))
        } else {
            val cutout = android.view.DisplayCutout(Rect(0, 0, 0, 12), listOf(Rect(0, 980, 30, 1000)))
            val input = raw()
            ReflectionHelpers.setField(input, "mDisplayCutout", cutout)
            ReflectionHelpers.setField(input, "mDisplayCutoutConsumed", false)
            assertSame(input, dispatch(input))
            assertEquals(12, input.displayCutout!!.safeInsetBottom)
        }
    }
    @Test fun overlappingImeAnimationsKeepNativeInputUntilLastIdentityEnds() {
        enable(true)
        if (Build.VERSION.SDK_INT >= 30) {
            val first = WindowInsetsAnimation(WindowInsets.Type.ime(), null, 100)
            val second = WindowInsetsAnimation(WindowInsets.Type.ime(), null, 200)
            val bars = WindowInsetsAnimation(WindowInsets.Type.statusBars(), null, 100)
            controller.animation(d, first, true); controller.animation(d, first, true)
            controller.animation(d, second, true); controller.animation(d, bars, true)
            val input = raw(); assertSame(input, dispatch(input))
            controller.animation(d, first, false)
            assertSame(input, dispatch(input))
            controller.animation(d, first, false); controller.animation(d, bars, false)
            assertSame(input, dispatch(input))
            controller.animation(d, second, false)
            assertEquals(0, dispatch(input).systemWindowInsetBottom)
            assertEquals(false, nav.calls.last())
        } else {
            val keyboard = raw(300); assertSame(keyboard, dispatch(keyboard))
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
            val after = dispatch(raw())
            assertEquals(0, after.systemWindowInsetBottom)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
        }
    }
    @Test fun hostDecorFitsSetterOrLegacyLayoutOwnershipSurvivesDisable() {
        if (Build.VERSION.SDK_INT >= 30) {
        w.setDecorFitsSystemWindows(true); enable()
        w.setDecorFitsSystemWindows(false); controller.decorFitsWritten(w)
        disable()
        var type: Class<*>? = w.javaClass
        var found: java.lang.reflect.Field? = null
        while (type != null && found == null) {
            val at = type; found = runCatching { at!!.getDeclaredField("mDecorFitsSystemWindows") }.getOrNull(); type = at!!.superclass
        }
        assertNotNull("PhoneWindow decorFits must be observable in this SDK", found)
        found!!.isAccessible = true; assertFalse(found.getBoolean(w))
        } else {
            d.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            enable(); disable()
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION != 0)
            assertTrue(d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0)
            assertEquals(0, d.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }
}
