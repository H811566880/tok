package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.WindowManager.LayoutParams
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 29, 30, 35])
class ImmersiveWindowStyleTest {
    class HostActivity : Activity() {
        override fun onPostResume() { super.onPostResume() }
        override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus) }
    }
    class InheritedActivity : Activity()

    @Suppress("DEPRECATION")
    @Test fun transparentBarsPreserveGestureVisibilityAndKeyboardPolicy() {
        val controller = Robolectric.buildActivity(HostActivity::class.java).setup()
        try {
            val window = controller.get().window
            window.addFlags(LayoutParams.FLAG_TRANSLUCENT_STATUS or LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            window.setSoftInputMode(LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            window.statusBarColor = Color.BLACK
            window.navigationBarColor = Color.BLACK
            window.navigationBarDividerColor = Color.BLACK
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            ImmersiveWindowStyle.apply(window)
            assertEquals(Color.TRANSPARENT, window.statusBarColor)
            assertEquals(Color.TRANSPARENT, window.navigationBarColor)
            assertEquals(Color.TRANSPARENT, window.navigationBarDividerColor)
            assertEquals(0, window.attributes.flags and
                (LayoutParams.FLAG_TRANSLUCENT_STATUS or LayoutParams.FLAG_TRANSLUCENT_NAVIGATION))
            assertTrue(window.attributes.flags and LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS != 0)
            assertEquals(LayoutParams.SOFT_INPUT_ADJUST_RESIZE, window.attributes.softInputMode)
            val flags = window.decorView.systemUiVisibility
            assertTrue(flags and View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION != 0)
            assertTrue(flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0)
            assertEquals(0, flags and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
            assertEquals(0, flags and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
            ImmersiveWindowStyle.apply(window)
            assertEquals(flags, window.decorView.systemUiVisibility)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun hooksActualHostOverridesAndFallsBackToSuperclass() {
        assertEquals(HostActivity::class.java,
            ImmersiveWindowStyle.callback(HostActivity::class.java, "onPostResume").declaringClass)
        assertEquals(HostActivity::class.java, ImmersiveWindowStyle.callback(HostActivity::class.java,
            "onWindowFocusChanged", Boolean::class.javaPrimitiveType!!).declaringClass)
        assertEquals(Activity::class.java,
            ImmersiveWindowStyle.callback(InheritedActivity::class.java, "onPostResume").declaringClass)
        assertThrows(NoSuchMethodException::class.java) {
            ImmersiveWindowStyle.callback(HostActivity::class.java, "notARealCallback")
        }
    }
}
