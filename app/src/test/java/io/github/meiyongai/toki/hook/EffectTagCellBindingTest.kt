package io.github.meiyongai.toki.hook

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class EffectTagCellBindingTest {
    private fun frame(root: View) {
        root.viewTreeObserver.dispatchOnGlobalLayout()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
    }

    @Test fun hidesTagsInsertedAndReplacedAfterInitialBindingWithoutHidingMetadata() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val caption = TextView(activity).apply {
            id = PublishMetadataLayoutSpec.EXACT_4823.description
            text = "CapCut · ordinary caption"
        }
        root.addView(caption)
        var scans = 0
        val binding = EffectTagCellBinding(root, CleanViewGate()) { _, _, _ -> scans++ }
        binding.update(true, "bind")
        val chip = TextView(activity).apply { text = "特效 · bunny idol glow" }
        root.addView(chip)
        frame(root)
        assertEquals(View.GONE, chip.visibility)
        assertEquals(View.VISIBLE, caption.visibility)
        val stableScans = scans
        frame(root)
        assertEquals(stableScans, scans)
        root.removeView(chip)
        val replacement = TextView(activity).apply { text = "CapCut · template" }
        root.addView(replacement)
        frame(root)
        assertEquals(View.VISIBLE, chip.visibility)
        assertEquals(View.GONE, replacement.visibility)
        binding.update(false, "config")
        assertEquals(View.VISIBLE, replacement.visibility)
        val later = TextView(activity).apply { text = "CapCut · later" }
        root.addView(later)
        frame(root)
        assertEquals(View.VISIBLE, later.visibility)
        binding.close()
        controller.pause().stop().destroy()
    }

    @Test fun detachReleasesTagsReattachFindsChangesAndCloseCancelsQueuedScan() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val host = FrameLayout(activity)
        val root = FrameLayout(activity)
        host.addView(root)
        activity.setContentView(host)
        val chip = TextView(activity).apply { text = "CapCut · template" }
        root.addView(chip)
        val binding = EffectTagCellBinding(root, CleanViewGate()) { _, _, _ -> }
        binding.update(true, "bind")
        assertEquals(View.GONE, chip.visibility)
        host.removeView(root)
        assertEquals(View.VISIBLE, chip.visibility)
        val second = TextView(activity).apply { text = "特效 · later" }
        root.addView(second)
        host.addView(root)
        frame(root)
        assertEquals(View.GONE, chip.visibility)
        assertEquals(View.GONE, second.visibility)
        root.viewTreeObserver.dispatchOnGlobalLayout()
        binding.close()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
        assertEquals(View.VISIBLE, chip.visibility)
        assertEquals(View.VISIBLE, second.visibility)
        binding.update(true, "after-close")
        frame(root)
        assertEquals(View.VISIBLE, second.visibility)
        controller.pause().stop().destroy()
    }
}
