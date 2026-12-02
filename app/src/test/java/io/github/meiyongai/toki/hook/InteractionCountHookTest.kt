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
    @Test fun nativeCountTextIsReplacedExactAndLatestHostTextRestored() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = LinearLayout(activity)
        val icon = View(activity).apply { isClickable = true }
        val count = TextView(activity).apply { text = "1.2K" }
        parent.addView(icon)
        parent.addView(count)
        var clicks = 0
        icon.setOnClickListener { clicks++ }
        val owner = Any()
        InteractionCountLabels.render(owner, count, 12345L, true)
        assertEquals("12345", count.text.toString())
        InteractionCountLabels.render(owner, count, 12346L, true)
        assertEquals("12346", count.text.toString())
        count.text = "1.3万"
        assertEquals("12346", count.text.toString())
        icon.performClick()
        assertEquals(1, clicks)
        InteractionCountLabels.dispose(owner)
        assertEquals("1.3万", count.text.toString())
    }

    @Test fun exactInteractionCounterContractsCoverFourVisibleRailControlsOnly() {
        assertEquals(listOf("like", "comment", "favorite", "share"), InteractionCountContract.specs.map { it.name })
        assertEquals(listOf("getDiggCount", "getCommentCount", "getCollectCount", "getShareCount"), InteractionCountContract.specs.map { it.counter })
        assertFalse("play count has no visible side-rail anchor", InteractionCountContract.specs.any { it.name == "play" })
    }

    @Test fun partiallyAvailableControlsRemainIndependentlyInstallable() {
        val installed = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val count = InteractionCountContract.independently(listOf("like", "comment", "favorite", "share"), { name ->
            if (name == "comment") throw NoSuchMethodException("optional component")
            installed.add(name)
        }, { name, _ -> failed.add(name) })
        assertEquals(3, count)
        assertEquals(listOf("like", "favorite", "share"), installed)
        assertEquals(listOf("comment"), failed)
    }

    @Test fun observersKeepExactCountsThroughLateHostUpdatesAndRestoreLatestText() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val count = TextView(activity).apply { text = "15.4万" }
        val owner = Any()
        var value: Long? = 154321L
        InteractionCountLabels.observe(owner, count, true, { true }) { value }
        assertEquals("154321", count.text.toString())
        value = 154322L
        count.text = "15.5万"
        assertEquals("154322", count.text.toString())
        InteractionCountLabels.dispose(owner)
        assertEquals("15.5万", count.text.toString())
        count.text = "15.6万"
        assertEquals("15.6万", count.text.toString())
    }
    @Test fun countsRetainLongPrecisionAndNeverAddPlaybackOrIconLabels() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = LinearLayout(activity)
        val icon = View(activity)
        parent.addView(icon)
        val owner = Any()
        InteractionCountLabels.render(owner, icon, 154321L, true)
        assertEquals(1, parent.childCount)
        val count = TextView(activity)
        parent.addView(count)
        for (value in listOf(0L, 1898L, 13321L, Long.MAX_VALUE)) {
            InteractionCountLabels.render(owner, count, value, true)
            assertEquals(value.toString(), count.text.toString())
        }
        InteractionCountLabels.clear()
    }
}
