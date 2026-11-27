package io.github.meiyongai.toki.provider

import org.junit.Assert.*
import org.junit.Test

class ConfigSchemaStandaloneSettingsTest {
    @Test fun presentationOptionsAreRegisteredAsNonFeatureBooleans() {
        val expected = setOf("chat_message_time_enabled", "chat_message_time_seconds",
            "feed_full_counts_enabled", "feed_publish_time_enabled")
        assertTrue(ConfigSchema.keys.containsAll(expected))
        assertTrue(ConfigSchema.booleanDefaults.keys.containsAll(expected))
        expected.forEach { key ->
            assertFalse("UI-only option must not claim a fake host feature: $key",
                ConfigSchema.featureSwitches.values.flatten().contains(key))
            assertFalse("new display options default off: $key", ConfigSchema.booleanDefault(key))
        }
        assertEquals(expected, ConfigSchema.standaloneBooleanDefaults.keys)
    }

    @Test fun validStandaloneOptionsSurviveSchemaValidationAndRoundTrip() {
        val values = mapOf(
            "chat_message_time_enabled" to true,
            "chat_message_time_seconds" to true,
            "feed_full_counts_enabled" to true,
            "feed_publish_time_enabled" to true
        )
        assertEquals(values, ConfigSchema.validate(values))
    }
}
