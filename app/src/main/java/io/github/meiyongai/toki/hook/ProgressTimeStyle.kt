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
internal data class TimeObstacle(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Keep the right edge stable as digits change. Reserve the share column even if its view is custom. */
internal fun clockRight(viewport: Int, top: Int, height: Int, controls: List<TimeObstacle>): Int {
    var end = viewport * 82 / 100
    for (item in controls) {
        if (item.bottom <= top || item.top >= top + height || item.left >= end) continue
        if (item.left >= viewport / 2) end = item.left
    }
    return end
}

internal fun clockFits(x: Int, y: Int, width: Int, height: Int, track: Int, controls: List<TimeObstacle>) =
    x >= 0 && y >= 0 && y + height <= track && controls.none {
        it.right > x && it.left < x + width && it.bottom > y && it.top < y + height
    }
