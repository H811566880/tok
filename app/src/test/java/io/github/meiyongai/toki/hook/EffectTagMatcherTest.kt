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
    @Test fun matchesOnlyReferenceEffectTagSignatures() {
        assertTrue(EffectTagMatcher.matches("feed_multi_tag_layout", null, null))
        assertTrue(EffectTagMatcher.matches(null, "为你量身定制的滤镜", null))
        assertTrue(EffectTagMatcher.matches(null, "CapCut · Spring look", null))
        assertTrue(EffectTagMatcher.matches(null, null, "CapCut · template"))
        assertEquals(0x7f0a2c97, EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID)
        assertTrue(EffectTagMatcher.matches(EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID,
            null, null, null, setOf(EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID)))
        assertFalse(EffectTagMatcher.matches("b62", null, null))
        assertFalse(EffectTagMatcher.matches("b5y", null, null))
        assertFalse(EffectTagMatcher.matches(0x7f0d0630, "b5y", null, null,
            setOf(EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID)))
    }

    @Test fun doesNotMatchPublishInformationOrOrdinaryLabels() {
        assertFalse(EffectTagMatcher.matches("post_time", "2 days ago", null))
        assertFalse(EffectTagMatcher.matches("author_name", "Creator name", null))
        assertFalse(EffectTagMatcher.matches("publish_metadata", "No-caption photo", "Published yesterday"))
        assertFalse(EffectTagMatcher.matches(null, "Music · original sound", null))
    }

    @Test fun cellScanExcludesPublishMetadataAndStillFindsTheEffectChip() {
        val context = RuntimeEnvironment.getApplication()
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        val root = FrameLayout(context)
        val metadata = LinearLayout(context).apply { id = layout.caption }
        metadata.addView(TextView(context).apply { text = "No caption photo" })
        val noCaptionImageMetadata = TextView(context).apply {
            text = "CapCut · template"
            contentDescription = "Published yesterday"
        }
        val metadataSlot = FrameLayout(context).apply {
            id = layout.slot
            addView(noCaptionImageMetadata)
        }
        val effectChip = TextView(context).apply { text = "为你量身定制的滤镜" }
        val imageOnlyEffect = LinearLayout(context).apply {
            id = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
            addView(android.widget.ImageView(context))
        }
        val wrongResourceId = TextView(context).apply {
            id = 0x7f0d0630
            text = "ordinary layout carrier"
        }
        root.addView(metadata)
        root.addView(metadataSlot)
        root.addView(effectChip)
        root.addView(imageOnlyEffect)
        root.addView(wrongResourceId)
        val excluded = listOf(layout.caption, layout.description, layout.nickname, layout.nativeTime,
            layout.author, layout.strip, layout.wrapper, layout.carrier, layout.slot, layout.outer)
            .filter { it != 0 }.toSet()

        val result = EffectTagMatcher.scan(root, EffectTagMatcher.MAX_CELL_NODES, excluded,
            stopAtNestedFeedContainers = true,
            exactIds = setOf(EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID))

        assertEquals(listOf(effectChip, imageOnlyEffect), result.targets)
        assertFalse(result.truncated)
        assertTrue(noCaptionImageMetadata.visibility == View.VISIBLE)
        val gate = CleanViewGate()
        val owner = CleanViewGate.Owner(clean = true, hiddenVisibility = View.GONE)
        gate.replace(owner, result.targets.toSet())
        result.targets.forEach(gate::refresh)
        assertEquals(View.GONE, effectChip.visibility)
        assertEquals(View.GONE, imageOnlyEffect.visibility)
        assertEquals(View.VISIBLE, metadataSlot.visibility)
        assertEquals(View.VISIBLE, noCaptionImageMetadata.visibility)
        owner.clean = false
        gate.refresh()
        assertEquals(View.VISIBLE, effectChip.visibility)
        assertEquals(View.VISIBLE, imageOnlyEffect.visibility)
        assertEquals(View.VISIBLE, noCaptionImageMetadata.visibility)
    }

    @Test fun sharedBottomSlotKeepsMetadataVisibleWhileHidingBothPromotionChips() {
        val context = RuntimeEnvironment.getApplication()
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        val root = FrameLayout(context)
        val outer = LinearLayout(context).apply { id = layout.outer }
        val slot = LinearLayout(context).apply { id = layout.slot }
        val wrapper = LinearLayout(context).apply { id = layout.wrapper }
        root.addView(outer); outer.addView(slot); slot.addView(wrapper)
        val effect = LinearLayout(context).apply {
            id = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
            addView(TextView(context).apply { text = "特效 · bunny idol glow" })
        }
        val capcut = TextView(context).apply { text = "CapCut · 试用此模板" }
        wrapper.addView(effect); slot.addView(capcut)
        val author = FrameLayout(context).apply { id = layout.author }
        val nickname = TextView(context).apply { text = "CapCut · creator"; id = layout.nickname }
        author.addView(nickname); wrapper.addView(author)
        val caption = LinearLayout(context).apply { id = layout.caption; orientation = LinearLayout.VERTICAL }
        caption.addView(TextView(context).apply { id = layout.description; text = "特效 · ordinary caption" })
        slot.addView(caption)
        val metadata = PublishMetadataRow(caption, layout = layout)
        metadata.row.addView(TextView(context).apply { text = "CapCut · protected metadata" })
        val fallback = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        PublishMetadataRow.markAuthorFallback(fallback)
        fallback.addView(TextView(context).apply { text = "CapCut · protected photo metadata" })
        slot.addView(fallback)
        // Generated rows must also remain protected when reparented outside the caption.
        caption.removeView(metadata.row); slot.addView(metadata.row)

        val scan = EffectTagMatcher.scan4823Cell(root)
        assertEquals(listOf(capcut, effect), scan.targets)
        assertFalse(scan.truncated)
        val gate = CleanViewGate()
        val owner = CleanViewGate.Owner(clean = true, hiddenVisibility = View.GONE)
        gate.replace(owner, scan.targets.toSet()); gate.refresh()
        assertEquals(View.GONE, effect.visibility)
        assertEquals(View.GONE, capcut.visibility)
        listOf(outer, slot, wrapper, author, nickname, caption, metadata.row, fallback).forEach {
            assertEquals(View.VISIBLE, it.visibility)
        }
        owner.clean = false; gate.refresh()
        assertEquals(View.VISIBLE, effect.visibility)
        assertEquals(View.VISIBLE, capcut.visibility)
        metadata.close()
    }

    @Test fun recognizesScreenshotEffectLabelWithoutMatchingBareEffectWords() {
        assertTrue(EffectTagMatcher.matches(null, "特效 · bunny idol glow", null))
        assertFalse(EffectTagMatcher.matches(null, "特效很好看", null))
    }

    @Test fun followingTemplatePromptDoesNotHideAuthorOrCaption() {
        val root = FrameLayout(RuntimeEnvironment.getApplication())
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        val slot = LinearLayout(root.context).apply { id = layout.slot }
        root.addView(slot)
        val prompt = FrameLayout(root.context).apply { contentDescription = "发 TikTok 同款模板" }
        val label = TextView(root.context).apply { text = "发\u00a0TikTok 同款模板" }
        prompt.addView(label)
        val author = TextView(root.context).apply { id = layout.nickname; text = "发 TikTok 同款模板" }
        val caption = TextView(root.context).apply { id = layout.description; text = "发 TikTok 同款模板" }
        val unrelated = TextView(root.context).apply { text = "今天发 TikTok 同款模板给你看" }
        listOf(prompt, author, caption, unrelated).forEach { slot.addView(it) }

        assertTrue(EffectTagMatcher.findTargets(root).isEmpty())
        val targets = EffectTagMatcher.scan4823Cell(root).targets
        assertEquals(listOf(prompt), targets)
        val gate = CleanViewGate()
        val owner = CleanViewGate.Owner(clean = true, hiddenVisibility = View.GONE)
        gate.replace(owner, targets.toSet())
        gate.refresh()
        assertEquals(View.GONE, prompt.visibility)
        listOf(slot, author, caption, unrelated).forEach { assertEquals(View.VISIBLE, it.visibility) }
        owner.clean = false
        gate.refresh()
        assertEquals(View.VISIBLE, prompt.visibility)
        prompt.contentDescription = null
        assertEquals(listOf(label), EffectTagMatcher.scan4823Cell(root).targets)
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
