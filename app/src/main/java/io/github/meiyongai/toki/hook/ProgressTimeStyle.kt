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

/** Keep the chosen sp size. Reduce the gap first, then try the nearest free icon boundary. */
internal data class TimePlacement(val left: Int, val top: Int)

internal fun fitProgressTime(left: Int, width: Int, height: Int, trackBottom: Int, preferredTop: Int,
                             controls: List<TimeObstacle>, viewportWidth: Int): TimePlacement {
    fun at(x: Int): TimePlacement? {
        if (x < 0 || x + width > viewportWidth) return null
        var top = preferredTop
        for (control in controls) {
            if (control.right <= x || control.left >= x + width || control.bottom <= trackBottom) continue
            top = minOf(top, control.top - height)
            if (top < trackBottom) return null
        }
        return TimePlacement(x, top)
    }
    at(left)?.let { return it }
    var nearest: TimePlacement? = null
    var distance = Int.MAX_VALUE
    fun consider(x: Int) {
        val shift = kotlin.math.abs(x - left)
        if (shift >= distance) return
        nearest = at(x) ?: return
        distance = shift
    }
    for (control in controls) {
        consider(control.right)
        consider(control.left - width)
    }
    // A crowded navigation row can have no free span. Keep the clock visible at the saved offset.
    return nearest ?: TimePlacement(left, preferredTop)
}

internal data class TimeObstacle(val left: Int, val top: Int, val right: Int, val bottom: Int)
