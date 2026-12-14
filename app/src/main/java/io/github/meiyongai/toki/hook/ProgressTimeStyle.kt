package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSnapshot

internal data class ProgressTimeStyle(val color: String, val size: Int, val alpha: Int, val left: Int, val bottom: Int, val barAlpha: Int = 100) {
    companion object {
        fun from(config: ConfigSnapshot) = ProgressTimeStyle(
            config.string("progress_time_color") ?: "#FFFFFF",
            config.string("progress_time_size")?.toIntOrNull() ?: 13,
            config.string("progress_time_alpha")?.toIntOrNull() ?: 100,
            config.string("progress_time_left")?.toIntOrNull() ?: 0,
            config.string("progress_time_bottom")?.toIntOrNull() ?: 1,
            config.barOpacity()
        )
    }
}

internal inline fun clockAllowed(clean: Boolean, keep: () -> Boolean) = !clean || keep()

internal fun playbackSeconds(durationMs: Int, position: Long?, progress: Int, max: Int): Long? =
    if (durationMs > 0 && position != null && position in 0L..durationMs.toLong()) position / 1000L
    else progressSeconds(durationMs, progress, max)

internal fun progressSeconds(durationMs: Int, progress: Int, max: Int): Long? {
    if (durationMs <= 0 || max <= 0) return null
    return durationMs.toLong() * progress.coerceIn(0, max) / max / 1000
}

internal fun clockTime(seconds: Long): String {
    fun two(n: Long) = n.toString().padStart(2, '0')
    val hours = if (seconds >= 3600) "${seconds / 3600}:" else ""
    return "$hours${two(seconds / 60 % 60)}:${two(seconds % 60)}"
}

internal data class TimePlacement(val left: Int, val top: Int)

internal fun placeClock(trackLeft: Int, trackBottom: Int, dx: Int, dy: Int, width: Int, height: Int,
                        viewportWidth: Int, viewportHeight: Int): TimePlacement? {
    if (width > viewportWidth || height > viewportHeight) return null
    return TimePlacement((trackLeft + dx).coerceIn(0, viewportWidth - width),
        (trackBottom + dy).coerceIn(0, viewportHeight - height))
}

internal fun ConfigSnapshot.barOpacity(): Int =
    string("progress_bar_alpha")?.toIntOrNull()?.takeIf { it in 0..100 } ?: 100
