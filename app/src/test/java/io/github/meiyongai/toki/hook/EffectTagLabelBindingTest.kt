package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EffectTagLabelBindingTest {
    @Test fun onlyEffectLabelIsHiddenAndReuseAndConfigChangesRestoreIt() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val gate = CleanViewGate()
        val binding = EffectTagLabelBinding(gate)
        val effect = TextView(activity)
        val ordinary = TextView(activity)

        binding.update(effect, effect = true, enabled = true)
        assertEquals(View.GONE, effect.visibility)
        assertEquals(View.VISIBLE, ordinary.visibility)

        binding.update(ordinary, effect = false, enabled = true)
        assertEquals(View.VISIBLE, effect.visibility)
        assertEquals(View.VISIBLE, ordinary.visibility)

        binding.update(effect, effect = true, enabled = false)
        assertEquals(View.VISIBLE, effect.visibility)
        binding.setEnabled(true)
        assertEquals(View.GONE, effect.visibility)
        binding.setEnabled(false)
        assertEquals(View.VISIBLE, effect.visibility)

        binding.update(effect, effect = true, enabled = true)
        binding.close()
        assertEquals(View.VISIBLE, effect.visibility)
        controller.pause().stop().destroy()
    }
}
