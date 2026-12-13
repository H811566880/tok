package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EffectTagLabelBindingTest {
    @Test fun hidesWholeEffectContainerAndRestoresItOnReuseAndConfigChanges() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val gate = CleanViewGate()
        val binding = EffectTagLabelBinding(gate)
        val effectContainer = FrameLayout(activity)
        val icon = View(activity)
        val label = TextView(activity)
        effectContainer.addView(icon)
        effectContainer.addView(label)
        val ordinary = FrameLayout(activity)

        binding.update(effectContainer, effect = true, enabled = true)
        assertEquals(View.GONE, effectContainer.visibility)
        assertEquals(View.VISIBLE, icon.visibility)
        assertEquals(View.VISIBLE, label.visibility)
        assertEquals(View.VISIBLE, ordinary.visibility)

        binding.update(ordinary, effect = false, enabled = true)
        assertEquals(View.VISIBLE, effectContainer.visibility)
        assertEquals(View.VISIBLE, ordinary.visibility)

        binding.update(effectContainer, effect = true, enabled = false)
        assertEquals(View.VISIBLE, effectContainer.visibility)
        binding.setEnabled(true)
        assertEquals(View.GONE, effectContainer.visibility)
        binding.setEnabled(false)
        assertEquals(View.VISIBLE, effectContainer.visibility)

        binding.update(effectContainer, effect = true, enabled = true)
        binding.close()
        assertEquals(View.VISIBLE, effectContainer.visibility)
        controller.pause().stop().destroy()
    }
}
