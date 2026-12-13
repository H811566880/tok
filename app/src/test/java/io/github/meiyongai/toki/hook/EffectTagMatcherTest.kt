package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.provider.ConfigSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EffectTagMatcherTest {
    @Test fun pinnedFeedRowsRemainIsolatedAndReversible() {
        val versions = mapOf(HostSymbols.HOST_4802_IDENTITY to 0x7f0a2cf3, HostSymbols.HOST_4804_IDENTITY to 0x7f0a2cf3,
            HostSymbols.HOST_4813_IDENTITY to 0x7f0a2ca2, HostSymbols.HOST_4821_IDENTITY to 0x7f0a2c7b,
            HostSymbols.HOST_4823_IDENTITY to 0x7f0a2c79)
        assertTrue(EffectTagMatcher.feedRowIds("unknown") == null)
        for ((host, primary) in versions) {
            val ids = checkNotNull(EffectTagMatcher.feedRowIds(host))
            val context = RuntimeEnvironment.getApplication()
            val row = FrameLayout(context)
            row.addView(FrameLayout(context).apply { id = primary })
            row.addView(FrameLayout(context).apply { id = primary + 1 })
            assertTrue(EffectTagMatcher.isFeedRow(row, ids))
            val gate = CleanViewGate()
            val owner = CleanViewGate.Owner(true, View.GONE)
            gate.bind(owner, row); gate.refresh(row)
            assertEquals(View.GONE, row.visibility)
            owner.clean = false; gate.refresh()
            assertEquals(View.VISIBLE, row.visibility)
            row.getChildAt(1).id = View.NO_ID
            assertFalse(EffectTagMatcher.isFeedRow(row, ids))
            assertFalse(EffectTagMatcher.isFeedRow(row, EffectTagMatcher.RowIds(primary + 2, primary + 3)))
        }
    }

    @Test fun matchingUsesContainerIdentityAndNeverLabelText() {
        val verifiedId = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
        assertEquals(0x7f0a2c97, verifiedId)
        assertTrue(EffectTagMatcher.matches(verifiedId, setOf(verifiedId)))
        assertFalse(EffectTagMatcher.matches(0x7f0a2c96, setOf(verifiedId)))
        assertFalse(EffectTagMatcher.matches(0x7f0a2c79, setOf(verifiedId)))
        assertFalse(EffectTagMatcher.matches(0x7f0a2c96, "b5y", "CapCut · template", null, setOf(verifiedId)))
        // A different ID is not accepted even if it has a familiar resource name.
        assertFalse(EffectTagMatcher.matches(0x7f0a2c79, "feed_multi_tag_layout", null, null, setOf(verifiedId)))
        assertFalse(EffectTagMatcher.matches(View.NO_ID, setOf(verifiedId)))
        assertTrue(EffectTagMatcher.matches("feed_multi_tag_layout", null, null))
    }

    @Test fun cellScanTargetsOnlyVerifiedContainerAndPreservesMatchingTextElsewhere() {
        val context = RuntimeEnvironment.getApplication()
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        val root = FrameLayout(context)
        val caption = LinearLayout(context).apply { id = layout.caption }
        caption.addView(TextView(context).apply { id = layout.description; text = "CapCut · ordinary caption" })
        val standaloneCopy = TextView(context).apply { text = "为你量身定制的滤镜" }
        val effectContainer = LinearLayout(context).apply {
            id = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
            addView(TextView(context).apply { text = "CapCut · template" })
            addView(TextView(context).apply { text = "特效 · bunny idol glow" })
        }
        val wrongContainer = LinearLayout(context).apply {
            id = 0x7f0a2c79 // resource-name ID is not the DEX-owned TagLayout field
            addView(TextView(context).apply { text = "CapCut · not the verified effect container" })
        }
        root.addView(caption)
        root.addView(standaloneCopy)
        root.addView(effectContainer)
        root.addView(wrongContainer)

        val scan = EffectTagMatcher.scan4823Cell(root)
        assertEquals(listOf(effectContainer), scan.targets)
        assertFalse(scan.truncated)
        val gate = CleanViewGate()
        val owner = CleanViewGate.Owner(clean = true, hiddenVisibility = View.GONE)
        gate.replace(owner, scan.targets.toSet()); gate.refresh()
        assertEquals(View.GONE, effectContainer.visibility)
        assertEquals(View.VISIBLE, caption.visibility)
        assertEquals(View.VISIBLE, standaloneCopy.visibility)
        assertEquals(View.VISIBLE, wrongContainer.visibility)
        owner.clean = false; gate.refresh()
        assertEquals(View.VISIBLE, effectContainer.visibility)
    }

    @Test fun sharedMetadataSlotIsNotHiddenAlongWithVerifiedEffectContainer() {
        val context = RuntimeEnvironment.getApplication()
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        val root = FrameLayout(context)
        val outer = LinearLayout(context).apply { id = layout.outer }
        val slot = LinearLayout(context).apply { id = layout.slot }
        val wrapper = LinearLayout(context).apply { id = layout.wrapper }
        root.addView(outer); outer.addView(slot); slot.addView(wrapper)
        val effectContainer = LinearLayout(context).apply {
            id = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
            addView(TextView(context).apply { text = "CapCut · use template" })
            addView(TextView(context).apply { text = "特效 · example" })
        }
        wrapper.addView(effectContainer)
        val author = FrameLayout(context).apply { id = layout.author }
        author.addView(TextView(context).apply { id = layout.nickname; text = "CapCut · creator" })
        wrapper.addView(author)
        val caption = LinearLayout(context).apply { id = layout.caption; orientation = LinearLayout.VERTICAL }
        caption.addView(TextView(context).apply { id = layout.description; text = "特效 · ordinary caption" })
        slot.addView(caption)
        val row = PublishMetadataRow(caption, layout = layout)
        row.row.addView(TextView(context).apply { text = "CapCut · protected metadata" })
        val fallback = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        PublishMetadataRow.markAuthorFallback(fallback)
        fallback.addView(TextView(context).apply { text = "CapCut · protected photo metadata" })
        slot.addView(fallback)
        caption.removeView(row.row); slot.addView(row.row)

        val scan = EffectTagMatcher.scan4823Cell(root)
        assertEquals(listOf(effectContainer), scan.targets)
        val gate = CleanViewGate()
        val owner = CleanViewGate.Owner(clean = true, hiddenVisibility = View.GONE)
        gate.replace(owner, scan.targets.toSet()); gate.refresh()
        assertEquals(View.GONE, effectContainer.visibility)
        listOf(outer, slot, wrapper, author, caption, row.row, fallback).forEach {
            assertEquals(View.VISIBLE, it.visibility)
        }
        owner.clean = false; gate.refresh()
        assertEquals(View.VISIBLE, effectContainer.visibility)
        row.close()
    }

    @Test fun textOnlyPromptDoesNotQualifyWithoutVerifiedContainer() {
        val root = FrameLayout(RuntimeEnvironment.getApplication())
        root.addView(TextView(root.context).apply { text = "发 TikTok 同款模板" })
        root.addView(TextView(root.context).apply { text = "CapCut · template" })
        root.addView(TextView(root.context).apply { text = "特效 · bunny idol glow" })
        assertTrue(EffectTagMatcher.scan4823Cell(root).targets.isEmpty())
    }

    @Test fun cellScanReportsBoundWhenTheSubtreeExceedsItsBudget() {
        val root = FrameLayout(RuntimeEnvironment.getApplication())
        repeat(4) { root.addView(View(root.context)) }
        val result = EffectTagMatcher.scan(root, nodeLimit = 2)
        assertEquals(2, result.visitedViews)
        assertTrue(result.truncated)
    }

    @Test fun independentSwitchIsRegisteredAndOffByDefault() {
        val key = LayoutElement.EFFECT_TAGS.key
        assertTrue(key in ConfigSchema.keys)
        assertFalse(ConfigSchema.booleanDefault(key))
    }
}
