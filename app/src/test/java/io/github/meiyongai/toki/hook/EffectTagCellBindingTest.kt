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
    private fun tagContainer(activity: Activity, label: String) = FrameLayout(activity).apply {
        id = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
        addView(TextView(activity).apply { text = label })
    }

    @Test fun hidesWholeFeedRowRegardlessOfCopyAndRestoresIt() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val cell = FrameLayout(activity)
        activity.setContentView(cell)
        val author = TextView(activity).apply { text = "nickname" }
        val row = FrameLayout(activity)
        cell.addView(author); cell.addView(row)
        val first = FrameLayout(activity).apply { id = 0x7f0a2c79 }
        val second = FrameLayout(activity).apply { id = 0x7f0a2c7a }
        row.addView(first)
        val binding = EffectTagCellBinding(root = cell, gate = CleanViewGate(), onScan = { _, _, _ -> })
        binding.update(true, "initial")
        assertEquals(View.VISIBLE, row.visibility)
        row.addView(second)
        first.addView(TextView(activity).apply { text = "试用特效 2" })
        second.addView(TextView(activity).apply { text = "直播中" })
        frame(cell)
        assertEquals(View.GONE, row.visibility)
        assertEquals(View.VISIBLE, author.visibility)
        assertEquals(View.VISIBLE, cell.visibility)
        binding.update(false, "disabled")
        assertEquals(View.VISIBLE, row.visibility)
        binding.close(); controller.pause().stop().destroy()
    }

    private fun frame(root: View) {
        root.viewTreeObserver.dispatchOnGlobalLayout()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))
    }

    @Test fun hidesVerifiedContainersInsertedAndReplacedAfterInitialBinding() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val caption = TextView(activity).apply {
            id = PublishMetadataLayoutSpec.EXACT_4823.description
            text = "CapCut · ordinary caption"
        }
        val textOnlyPromotion = TextView(activity).apply { text = "特效 · unrelated copy" }
        root.addView(caption); root.addView(textOnlyPromotion)
        var scans = 0
        val binding = EffectTagCellBinding(root = root, gate = CleanViewGate(), onScan = { _, _, _ -> scans++ })
        binding.update(true, "bind")
        val chip = tagContainer(activity, "any text at all")
        root.addView(chip)
        frame(root)
        assertEquals(View.GONE, chip.visibility)
        assertEquals(View.VISIBLE, caption.visibility)
        assertEquals(View.VISIBLE, textOnlyPromotion.visibility)
        val stableScans = scans
        frame(root)
        assertEquals(stableScans, scans)
        root.removeView(chip)
        val replacement = tagContainer(activity, "not a promotion phrase")
        root.addView(replacement)
        frame(root)
        assertEquals(View.VISIBLE, chip.visibility)
        assertEquals(View.GONE, replacement.visibility)
        binding.update(false, "config")
        assertEquals(View.VISIBLE, replacement.visibility)
        val later = tagContainer(activity, "arbitrary label")
        root.addView(later)
        frame(root)
        assertEquals(View.VISIBLE, later.visibility)
        binding.close()
        controller.pause().stop().destroy()
    }

    @Test fun detachReleasesVerifiedContainersReattachFindsChangesAndCloseCancelsQueuedScan() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val host = FrameLayout(activity)
        val root = FrameLayout(activity)
        host.addView(root)
        activity.setContentView(host)
        val chip = tagContainer(activity, "CapCut · template")
        root.addView(chip)
        val binding = EffectTagCellBinding(root = root, gate = CleanViewGate(), onScan = { _, _, _ -> })
        binding.update(true, "bind")
        assertEquals(View.GONE, chip.visibility)
        host.removeView(root)
        assertEquals(View.VISIBLE, chip.visibility)
        val second = tagContainer(activity, "特效 · later")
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

    @Test fun exactMultiTagRootStaysHiddenAcrossLaterContentReplacement() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val cell = FrameLayout(activity)
        val root = FrameLayout(activity)
        val sibling = TextView(activity).apply { text = "author" }
        cell.addView(root); cell.addView(sibling); activity.setContentView(cell)
        val binding = EffectTagCellBinding(
            root = root,
            gate = CleanViewGate(),
            onScan = { _, _, _ -> },
            targetScanner = { EffectTagMatcher.ScanResult(listOf(it), 1, false) }
        )
        assertTrue(binding.ownsRoot(root))
        assertFalse(binding.ownsRoot(sibling))
        binding.update(true, "create")
        assertEquals(View.GONE, root.visibility)
        repeat(3) { index ->
            root.visibility = View.VISIBLE
            root.removeAllViews()
            root.addView(TextView(activity).apply { text = "later-$index" })
            frame(root)
            assertEquals(View.GONE, root.visibility)
            assertEquals(View.VISIBLE, sibling.visibility)
        }
        binding.update(false, "disabled")
        assertEquals(View.VISIBLE, root.visibility)
        binding.close()
        controller.pause().stop().destroy()
    }
}
