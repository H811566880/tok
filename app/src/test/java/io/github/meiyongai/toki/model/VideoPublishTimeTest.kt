package io.github.meiyongai.toki.model

import io.github.meiyongai.toki.provider.ConfigSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.ZoneId

class VideoPublishTimeTest {
    @Test fun formatsHostSecondsAndMillisecondsInLocalZone() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        assertEquals("2026-11-17 18:15:56", VideoPublishTime.format(1794910556, shanghai))
        assertEquals("2026-11-17 18:15:56", VideoPublishTime.format(1794910556123, shanghai))
        assertEquals("2026-11-17 10:15:56", VideoPublishTime.format(1794910556, ZoneId.of("UTC")))
        assertNull(VideoPublishTime.format(0, shanghai))
        assertNull(VideoPublishTime.format(-1, shanghai))
        assertNull(VideoPublishTime.format(Long.MAX_VALUE, shanghai))
    }

    @Test fun validatesPersistedSettingsAndUsesSafeDefaults() {
        assertFalse(ConfigSchema.booleanDefault(VideoPublishTime.ENABLED))
        assertEquals(13, VideoPublishTime.size(null))
        assertEquals(13, VideoPublishTime.size("25"))
        for ((color, size) in listOf("#ABCdef" to "10", "rainbow" to "24")) {
            val setting = mapOf(VideoPublishTime.COLOR to color, VideoPublishTime.SIZE to size)
            assertEquals(setting, ConfigSchema.validate(setting))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfigSchema.validate(mapOf(VideoPublishTime.COLOR to "#GGGGGG"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfigSchema.validate(mapOf(VideoPublishTime.SIZE to "25"))
        }
    }
}
