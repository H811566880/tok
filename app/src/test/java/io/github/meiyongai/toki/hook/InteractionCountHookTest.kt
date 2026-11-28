package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InteractionCountHookTest {
    @Test fun exactCountsUpdateOnRebindWithoutReplacingOrInterceptingIcon() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val icon = TextView(activity).apply { text = "♥"; isClickable = true }
        var clicks = 0
        icon.setOnClickListener { clicks++ }
        parent.addView(icon)
        activity.setContentView(parent)
        val owner = Any()
        InteractionCountLabels.render(owner, icon, 12345L, true)
        val label = parent.getChildAt(1) as TextView
        assertEquals("12345", label.text.toString())
        assertFalse(label.isClickable)
        assertSame(icon, parent.getChildAt(0))
        icon.performClick()
        assertEquals(1, clicks)
        InteractionCountLabels.render(owner, icon, 0L, true)
        assertEquals("0", label.text.toString())
        InteractionCountLabels.render(owner, icon, Long.MAX_VALUE, true)
        assertEquals(Long.MAX_VALUE.toString(), label.text.toString())
        InteractionCountLabels.render(owner, icon, null, true)
        assertEquals(1, parent.childCount)
        assertSame(icon, parent.getChildAt(0))
    }
    @Test fun lifecycleRemovalOnDisableAndDisposeAndExactFormatting() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = LinearLayout(activity)
        val icon = View(activity)
        parent.addView(icon)
        val owner = Any()
        assertEquals("1000000", InteractionCountLabels.format(1_000_000))
        assertEquals("0", InteractionCountLabels.format(-1))
        InteractionCountLabels.render(owner, icon, 27L, true)
        assertEquals(2, parent.childCount)
        InteractionCountLabels.render(owner, icon, 27L, false)
        assertEquals(1, parent.childCount)
        InteractionCountLabels.render(owner, icon, 31L, true)
        assertEquals(2, parent.childCount)
        InteractionCountLabels.dispose(owner)
        assertEquals(1, parent.childCount)
    }
}
