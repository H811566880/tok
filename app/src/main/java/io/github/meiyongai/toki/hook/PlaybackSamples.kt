package io.github.meiyongai.toki.hook

/** Keep the latest media sample only. Never extrapolate while paused or buffering. */
internal class PlaybackSamples {
    private data class Sample(val id: String, val position: Long, val duration: Long)
    @Volatile private var latest: Sample? = null

    fun record(id: String, first: Long, second: Long) {
        val duration = maxOf(first, second)
        val position = minOf(first, second)
        latest = if (duration > 0 && position >= 0) Sample(id, position, duration) else null
    }

    fun position(id: String?, durationMs: Int): Long? {
        val sample = latest ?: return null
        if (id != sample.id || durationMs <= 0 || kotlin.math.abs(sample.duration - durationMs) > 1000L) return null
        return sample.position.coerceAtMost(durationMs.toLong())
    }
}
