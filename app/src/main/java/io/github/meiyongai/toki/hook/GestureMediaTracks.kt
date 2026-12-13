package io.github.meiyongai.toki.hook

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** The caller owns the returned temporary file. Playback sources can contribute audio only. */
internal object GestureMediaTracks {
    data class Tracks(val video: Int? = null, val audio: Int? = null)
    private const val MAX_SAMPLE = 16 * 1024 * 1024

    fun prepare(
        cache: File, clean: List<String>, playback: List<String>, muted: Boolean,
        fetch: (String, File) -> Unit,
        probe: (File) -> Tracks = ::inspect,
        combine: (File, Int, File, Int, File) -> Unit = ::remux
    ): File {
        val pending = mutableListOf<File>()
        fun temp() = File.createTempFile("toki", ".mp4", cache).also { pending.add(it) }
        fun keep(file: File): File = file.also { pending.remove(it) }
        var fallback: Pair<File, Int>? = null
        try {
            for (url in clean) {
                val file = temp()
                try {
                    fetch(url, file)
                    val tracks = probe(file)
                    val video = tracks.video ?: continue
                    if (tracks.audio != null) return keep(file)
                    if (!muted && fallback == null) fallback = file to video
                } catch (_: Exception) {
                    // A failed CDN response or unsupported container must not mask another candidate.
                } finally {
                    if (file !== fallback?.first && file in pending) file.delete()
                }
            }
            val (picture, video) = checkNotNull(fallback) { "缺少可用无水印画面" }
            for (url in playback) {
                val source = temp()
                val output = temp()
                try {
                    fetch(url, source)
                    val audio = probe(source).audio ?: continue
                    combine(picture, video, source, audio, output)
                    val result = probe(output)
                    if (result.video != null && result.audio != null) return keep(output)
                } catch (_: Exception) {
                    // Try the next original stream, including when the muxer rejects this codec.
                } finally {
                    source.delete()
                    if (output in pending) output.delete()
                }
            }
            error("无法保存带原声音轨的无水印视频")
        } finally { pending.forEach { it.delete() } }
    }

    /** Prefer the exact mix saved by video download, including a repaired silent picture. */
    fun prepareAudio(
        cache: File, clean: List<String>, playback: List<String>, muted: Boolean,
        fetch: (String, File) -> Unit,
        probe: (File) -> Tracks = ::inspect,
        combine: (File, Int, File, Int, File) -> Unit = ::remux,
        export: (File, Int, File) -> Unit = ::exportTrack,
        isMp3: (File, Int) -> Boolean = { file, index -> extract(file) { input ->
            input.trackCount == 1 && input.getTrackFormat(index).getString(MediaFormat.KEY_MIME) == "audio/mpeg"
        } }
    ): File {
        check(!muted)
        fun render(input: File): File {
            val tracks = probe(input)
            val index = checkNotNull(tracks.audio)
            val mp3 = tracks.video == null && isMp3(input, index)
            val output = File.createTempFile("toki", if (mp3) ".mp3" else ".m4a", cache)
            try {
                if (mp3) input.copyTo(output, overwrite = true) else export(input, index, output)
                val result = probe(output)
                check(result.video == null && result.audio != null && output.length() > 0)
                return output
            } catch (failure: Throwable) {
                output.delete()
                throw failure
            }
        }
        if (clean.isNotEmpty()) {
            try {
                val prepared = prepare(cache, clean, playback, false, fetch, probe, combine)
                try { return render(prepared) } finally { prepared.delete() }
            } catch (_: Exception) {
                // A failed video merge may still leave a usable standalone playback track.
            }
        }
        for (url in (playback + clean).distinct()) {
            val input = File.createTempFile("toki", ".part", cache)
            try {
                fetch(url, input)
                return render(input)
            } catch (_: Exception) {
                // Retry the entire conversion, including sample writes and output validation.
            } finally { input.delete() }
        }
        error("缺少可导出的原声音轨")
    }

    private fun exportTrack(source: File, index: Int, output: File) = extract(source) { input ->
        val mux = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val stream = Stream(input, index, mux)
            mux.start()
            val info = MediaCodec.BufferInfo()
            var buffer = ByteBuffer.allocateDirect(64 * 1024)
            while (stream.time != Long.MAX_VALUE) {
                val size = input.sampleSize
                check(size in 1L..MAX_SAMPLE.toLong())
                if (size > buffer.capacity()) buffer = ByteBuffer.allocateDirect(size.toInt())
                stream.write(mux, buffer, info)
            }
            mux.stop()
        } finally { mux.release() }
    }

    private inline fun <T> extract(file: File, block: (MediaExtractor) -> T): T {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            return block(extractor)
        } finally { extractor.release() }
    }

    internal fun readableSample(size: Long, encrypted: Boolean, read: (Int) -> Int): Boolean =
        !encrypted && size in 1L..MAX_SAMPLE.toLong() && read(size.toInt()).toLong() == size

    fun inspect(file: File): Tracks = extract(file) { catalog ->
        fun first(prefix: String): Int? = (0 until catalog.trackCount).firstOrNull { index ->
            catalog.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true &&
                extract(file) { input ->
                    input.selectTrack(index)
                    input.sampleTrackIndex == index && readableSample(input.sampleSize,
                        input.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED != 0) { size ->
                        input.readSampleData(ByteBuffer.allocateDirect(size), 0)
                    }
                }
        }
        Tracks(first("video/"), first("audio/"))
    }

    private class Stream(val input: MediaExtractor, index: Int, mux: MediaMuxer) {
        val format = input.getTrackFormat(index)
        private val target = mux.addTrack(format)
        private val start: Long
        var time: Long = 0
            private set
        init {
            input.selectTrack(index)
            check(input.sampleTrackIndex == index)
            start = input.sampleTime
        }

        fun write(mux: MediaMuxer, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            buffer.clear()
            val flags = input.sampleFlags
            check(flags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
            val size = input.readSampleData(buffer, 0)
            check(size > 0)
            val sync = flags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
            info.set(0, size, time, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            mux.writeSampleData(target, buffer, info)
            time = if (input.advance()) input.sampleTime - start else Long.MAX_VALUE
            check(time >= 0)
        }
    }

    /** Copy compressed samples in timestamp order. Keep the dedicated picture's rotation. */
    private fun remux(picture: File, videoIndex: Int, source: File, audioIndex: Int, output: File) {
        extract(picture) { video ->
            val mux = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val image = Stream(video, videoIndex, mux)
                val format = image.format
                if (format.containsKey(MediaFormat.KEY_ROTATION)) mux.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION))
                val duration = if (format.containsKey(MediaFormat.KEY_DURATION))
                    format.getLong(MediaFormat.KEY_DURATION).takeIf { it > 0 } ?: Long.MAX_VALUE else Long.MAX_VALUE
                extract(source) { input ->
                    val audio = Stream(input, audioIndex, mux)
                    mux.start()
                    val info = MediaCodec.BufferInfo()
                    var buffer = ByteBuffer.allocateDirect(256 * 1024)
                    while (true) {
                        val next = if (audio.time < duration && audio.time < image.time) audio
                            else if (image.time != Long.MAX_VALUE) image else break
                        val size = next.input.sampleSize
                        check(size in 1L..MAX_SAMPLE.toLong())
                        if (size > buffer.capacity()) buffer = ByteBuffer.allocateDirect(size.toInt())
                        next.write(mux, buffer, info)
                    }
                    mux.stop()
                }
            } finally { mux.release() }
        }
    }
}
