package io.github.meiyongai.toki.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object VideoPublishTime {
    const val ENABLED = "show_video_publish_time"
    const val COLOR = "video_publish_time_color"
    const val SIZE = "video_publish_time_size"
    const val RAINBOW = "rainbow"
    const val DEFAULT_COLOR = "#FFFFFF"
    const val DEFAULT_SIZE = 13
    val sizes = 10..24
    private val hex = Regex("#[0-9a-fA-F]{6}")
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun isSolidColor(value: String) = hex.matches(value)
    fun size(value: String?) = value?.toIntOrNull()?.takeIf { it in sizes } ?: DEFAULT_SIZE

    fun format(createTime: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        // Aweme supplies Unix seconds. Also recognize millisecond values from host variants.
        val seconds = if (createTime >= 100_000_000_000L) createTime / 1000 else createTime
        if (seconds <= 0 || seconds > 253_402_214_399L) return null
        return formatter.withZone(zone).format(Instant.ofEpochSecond(seconds))
    }
}
