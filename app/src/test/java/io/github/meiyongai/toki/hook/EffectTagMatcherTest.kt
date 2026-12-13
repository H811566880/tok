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
