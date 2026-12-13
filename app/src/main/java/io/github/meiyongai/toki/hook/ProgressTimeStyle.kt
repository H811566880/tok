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

/** Find the closest free start position between occupied horizontal spans (end exclusive). */
internal fun progressTimeLeft(preferred: Int, width: Int, viewport: Int, occupied: List<IntRange>): Int? {
    if (width > viewport) return null
    var start = 0
    var best: Int? = null
    var distance = Int.MAX_VALUE
    fun consider(end: Int) {
        if (end - start < width) return
        val x = preferred.coerceIn(start, end - width)
        val delta = kotlin.math.abs(x - preferred)
        if (delta < distance) {
            best = x
            distance = delta
        }
    }
    for (span in occupied.sortedBy { it.first }) {
        consider(span.first.coerceAtMost(viewport))
        start = maxOf(start, span.last + 1)
    }
    consider(viewport)
    return best
}
