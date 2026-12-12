package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.provider.ConfigSchema
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test fun independentSwitchIsRegisteredAndOffByDefault() {
        val key = LayoutElement.EFFECT_TAGS.key
        assertTrue(key in ConfigSchema.keys)
        assertFalse(ConfigSchema.booleanDefault(key))
    }
}
