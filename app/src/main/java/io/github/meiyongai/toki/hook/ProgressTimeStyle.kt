package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSnapshot

internal data class ProgressTimeStyle(val color: String, val size: Int, val alpha: Int, val left: Int, val bottom: Int) {
    companion object {
        fun from(config: ConfigSnapshot) = ProgressTimeStyle(
            config.string("progress_time_color") ?: "#FFFFFF",
            config.string("progress_time_size")?.toIntOrNull() ?: 13,
            config.string("progress_time_alpha")?.toIntOrNull() ?: 100,
            config.string("progress_time_left")?.toIntOrNull() ?: 12,
            config.string("progress_time_bottom")?.toIntOrNull() ?: 1
        )
    }
}

internal fun progressTimeTop(trackBottom: Int, gap: Int, height: Int, viewportBottom: Int): Int? {
    val lastTop = viewportBottom - height
    if (lastTop < trackBottom) return null
    return (trackBottom + gap).coerceIn(trackBottom, lastTop)
}

internal fun progressSeconds(durationMs: Int, progress: Int, max: Int): Long? {
    if (durationMs <= 0 || max <= 0) return null
    return durationMs.toLong() * progress.coerceIn(0, max) / max / 1000
}

internal fun clockTime(seconds: Long): String {
    fun two(n: Long) = n.toString().padStart(2, '0')
    val hours = if (seconds >= 3600) "${seconds / 3600}:" else ""
    return "$hours${two(seconds / 60 % 60)}:${two(seconds % 60)}"
}

/** Keep the requested left edge. First reduce the gap, then fit the text before the icon. */
internal data class TimePlacement(val top: Int, val scale: Float)

internal fun fitProgressTime(left: Int, width: Int, height: Int, trackBottom: Int, preferredTop: Int,
                             controls: List<TimeObstacle>): TimePlacement? {
    var top = preferredTop
    var scale = 1f
    for (control in controls) {
        if (control.right <= left || control.left >= left + width || control.bottom <= trackBottom ||
            control.top >= preferredTop + height) continue
        val above = control.top - trackBottom
        if (above >= height) {
            top = minOf(top, control.top - height)
            continue
        }
        val beside = (control.left - left).toFloat() / width
        val over = above.toFloat() / height
        if (over >= beside) top = trackBottom
        scale = minOf(scale, maxOf(beside, over))
    }
    return if (scale >= 0.5f) TimePlacement(top, scale) else null
}

internal data class TimeObstacle(val left: Int, val top: Int, val right: Int, val bottom: Int)
