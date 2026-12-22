package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BottomOverflowTest {
    @Test fun onlyOverflowingAncestorsLoseClippingAndAreRestored() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val root = FrameLayout(activity)
        val parent = FrameLayout(activity)
        val child = FrameLayout(activity)
        root.addView(parent, FrameLayout.LayoutParams(400, 200))
        parent.addView(child, FrameLayout.LayoutParams(100, 100))
        activity.setContentView(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 500, 800)
        parent.layout(50, 300, 450, 500)
        child.layout(0, 0, 100, 100)
        try {
            // Moves above the parent's top edge: the parent must stop clipping it.
            child.translationY = -260f
            BottomOverflow.update(child, 260)
            assertFalse(parent.clipChildren)
            assertTrue(root.clipChildren)

            BottomOverflow.update(child, 0)
            assertTrue(parent.clipChildren)
            assertTrue(parent.clipToPadding)
        } finally {
            BottomOverflow.clear()
            controller.pause().stop().destroy()
        }
    }
}
