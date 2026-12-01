package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.os.Looper
import android.view.View
import org.junit.Before
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import android.widget.GridView
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class StreakSelectionDialogTest {
    private lateinit var controller: ActivityController<Activity>
    private lateinit var activity: Activity
    private var previousWindowVisible: String? = null
    private val windowVisible = "robolectric.areWindowsMarkedVisible"
    private val item = StreakSelectionDialog.Item("id", "opaque", "收藏")
    @Before fun setupWindow() {
        previousWindowVisible = System.getProperty(windowVisible)
        System.setProperty(windowVisible, "true")
        controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        activity = controller.get()
    }
    private fun settle(dialog: AlertDialog) {
        shadowOf(Looper.getMainLooper()).idle()
        val decor = dialog.window!!.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 800, 600)
        shadowOf(Looper.getMainLooper()).idle()
    }
    @After fun cleanup() {
        try { controller.pause().stop().destroy(); shadowOf(Looper.getMainLooper()).idle() }
        finally {
            if (previousWindowVisible == null) System.clearProperty(windowVisible)
            else System.setProperty(windowVisible, previousWindowVisible!!)
        }
    }
    @Test fun gridSelectsOnlySnapshotItemAndDismisses() {
        var selected: StreakSelectionDialog.Item? = null
        val items = mutableListOf(item)
        val dialog = StreakSelectionDialog.show(activity, items, { selected = it }, { fail("not clear") })!!
        items.clear()
        settle(dialog)
        val grid = dialog.findViewById<GridView>(android.R.id.list)
        assertEquals(3, grid.numColumns); assertEquals(1, grid.count)
        grid.performItemClick(null, 0, 0)
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(item, selected); assertFalse(dialog.isShowing)
    }
    @Test fun cancelNeverSelectsOrClearsAndClearNeverSelects() {
        var selections = 0; var clears = 0
        fun show() = StreakSelectionDialog.show(activity, listOf(item), { selections++ }, { clears++ })!!.also(::settle)
        show().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, selections); assertEquals(0, clears)
        show().getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, selections); assertEquals(1, clears)
    }
    @Test fun emptyInvalidAndDuplicateFavoritesDoNotInventRows() {
        val invalid = StreakSelectionDialog.Item("", "opaque", "bad")
        val dialog = StreakSelectionDialog.show(activity, listOf(invalid, item, item), { }, { })!!
        assertEquals(1, (dialog.findViewById<GridView>(android.R.id.list)).count)
        dialog.dismiss()
        val empty = StreakSelectionDialog.show(activity, emptyList(), { fail("empty selection") }, { })!!
        assertEquals(0, (empty.findViewById<GridView>(android.R.id.list)).count)
        (empty.findViewById<GridView>(android.R.id.list)).performItemClick(null, 0, 0)
    }
    @Test fun destroyedOrFinishingActivityDoesNotOpenWindow() {
        activity.finish()
        assertNull(StreakSelectionDialog.show(activity, listOf(item), { fail() }, { fail() }))
    }
}
