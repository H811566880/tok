package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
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
    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val item = StreakSelectionDialog.Item("id", "opaque", "收藏")
    @After fun cleanup() { controller.pause().stop().destroy() }
    @Test fun gridSelectsOnlySnapshotItemAndDismisses() {
        var selected: StreakSelectionDialog.Item? = null
        val items = mutableListOf(item)
        val dialog = StreakSelectionDialog.show(activity, items, { selected = it }, { fail("not clear") })!!
        items.clear()
        val grid = dialog.findViewById<GridView>(android.R.id.list)
        assertEquals(3, grid.numColumns); assertEquals(1, grid.count)
        grid.performItemClick(null, 0, 0)
        assertSame(item, selected); assertFalse(dialog.isShowing)
    }
    @Test fun cancelNeverSelectsOrClearsAndClearNeverSelects() {
        var selections = 0; var clears = 0
        fun show() = StreakSelectionDialog.show(activity, listOf(item), { selections++ }, { clears++ })!!
        show().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        assertEquals(0, selections); assertEquals(0, clears)
        show().getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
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
