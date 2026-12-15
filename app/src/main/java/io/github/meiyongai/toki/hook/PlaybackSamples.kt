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

    /** Return the duration reported by the active player when Aweme has no video duration. */
    fun duration(id: String?): Int? {
        val sample = latest ?: return null
        if (id == null || id != sample.id || sample.duration !in 1..Int.MAX_VALUE.toLong()) return null
        return sample.duration.toInt()
    }
}

/** TikTok player contracts expose duration as either int or long, both in milliseconds. */
internal fun validDurationMs(value: Any?): Int? =
    (value as? Number)?.toLong()?.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()

/** Per overlay. Follow a moving source and hold its last value during a pause. */
internal class PlaybackCursor {
    private var video: Any? = null
    private var duration = 0
    private var callback: Long? = null
    private var player: Long? = null
    private var bar: Long? = null
    private var last: Long? = null

    fun read(id: Any, ms: Int, event: Long?, polled: Long?, progress: Int, max: Int, dragging: Boolean): Long? {
        if (ms <= 0) return null
        val position = polled?.takeIf { it in 0L..ms.toLong() }
        val track = if (max > 0) ms.toLong() * progress.coerceIn(0, max) / max else null
        val next = when {
            dragging && track != null -> track
            video != id || duration != ms -> event ?: position ?: track
            event != null && callback != event -> event
            position != null && player != position -> position
            track != null && bar != track -> track
            else -> last
        }
        video = id
        duration = ms
        callback = event
        player = position
        bar = track
        last = next
        return next
    }
}
