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
        assertTrue(EffectTagMatcher.matches("b62", null, null))
        assertTrue(EffectTagMatcher.matches(null, "为你量身定制的滤镜", null))
        assertTrue(EffectTagMatcher.matches(null, "CapCut · Spring look", null))
        assertTrue(EffectTagMatcher.matches(null, null, "CapCut · template"))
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
        root.addView(metadata)
        root.addView(metadataSlot)
        root.addView(effectChip)
        val excluded = listOf(layout.caption, layout.description, layout.nickname, layout.nativeTime,
            layout.author, layout.strip, layout.wrapper, layout.carrier, layout.slot, layout.outer)
            .filter { it != 0 }.toSet()

        val result = EffectTagMatcher.scan(root, EffectTagMatcher.MAX_CELL_NODES, excluded,
            stopAtNestedFeedContainers = true)

        assertEquals(listOf(effectChip), result.targets)
        assertFalse(result.truncated)
        assertTrue(noCaptionImageMetadata.visibility == View.VISIBLE)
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
