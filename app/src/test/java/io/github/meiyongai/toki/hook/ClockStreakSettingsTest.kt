package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Test

class ClockStreakSettingsTest {
    @Test fun clockFollowsCurrentPanel() {
        check(clockAllowed(false) { error("Normal mode should ignore the clean setting") })
        check(!clockAllowed(true) { false })
        check(clockAllowed(true) { true })
        check(clockAllowed(false) { false })
    }

    @Test fun stickerEntryIsOptIn() {
        val key = ConfigSchema.STREAK_STICKER
        check(!ConfigSnapshot(emptyMap()).boolean(key))
        for (value in listOf(true, false)) {
            check(ConfigSnapshot(ConfigSchema.validate(mapOf(key to value))).boolean(key) == value)
        }
    }
}
