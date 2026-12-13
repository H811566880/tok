package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.hook.GestureMediaTracks.Tracks
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GestureMediaTracksTest {
    @get:Rule val cache = TemporaryFolder()
    private val requests = mutableListOf<String>()
    private val merges = mutableListOf<Pair<String, String>>()

    private fun prepare(clean: List<String>, play: List<String>, muted: Boolean = false): File =
        GestureMediaTracks.prepare(cache.root, clean, play, muted,
            fetch = { source, file ->
                requests.add(source)
                if (source == "broken") error("CDN unavailable")
                file.writeText(source)
            },
            probe = { file -> when (file.readText()) {
                "clean" -> Tracks(video = 3)
                "sound", "merged" -> Tracks(video = 0, audio = 1)
                "play", "badMux" -> Tracks(video = 2, audio = 4)
                "audio" -> Tracks(audio = 4)
                else -> Tracks()
            } },
            combine = { picture, video, source, audio, output ->
                assertEquals(3, video)
                assertEquals(4, audio)
                merges.add(picture.readText() to source.readText())
                output.writeText(if (source.readText() == "badMux") "clean" else "merged")
            })

    @Test fun onlyNonemptyReadableUnencryptedSamplesCount() {
        assertFalse(GestureMediaTracks.readableSample(-1L, false) { error("no sample") })
        assertFalse(GestureMediaTracks.readableSample(0L, false) { error("empty") })
        assertFalse(GestureMediaTracks.readableSample(10L, true) { error("encrypted") })
        assertFalse(GestureMediaTracks.readableSample(10L, false) { 9 })
        assertTrue(GestureMediaTracks.readableSample(10L, false) { it })
    }

    @Test fun preferIntactDedicatedAlternativeOverRemux() {
        val file = prepare(listOf("broken", "clean", "sound"), listOf("play"))
        assertEquals("sound", file.readText())
        assertEquals(listOf("broken", "clean", "sound"), requests)
        assertTrue(merges.isEmpty())
        assertEquals(listOf(file), cache.root.listFiles()!!.toList())
    }

    @Test fun onlyAudioComesFromPlaybackAndOutputIsRechecked() {
        val file = prepare(listOf("clean"), listOf("empty", "badMux", "play"))
        assertEquals("merged", file.readText())
        assertEquals(listOf("clean" to "badMux", "clean" to "play"), merges)
        assertEquals(listOf(file), cache.root.listFiles()!!.toList())
    }

    @Test fun missingAudioOrEmptyMuxOutputNeverSucceeds() {
        assertThrows(IllegalStateException::class.java) {
            prepare(listOf("clean"), listOf("empty", "clean", "badMux"))
        }
        assertTrue(cache.root.listFiles()!!.isEmpty())
    }

    @Test fun playbackCannotReplaceMissingDedicatedPicture() {
        assertThrows(IllegalStateException::class.java) { prepare(listOf("audio"), listOf("play")) }
        assertEquals(listOf("audio"), requests)
        assertTrue(cache.root.listFiles()!!.isEmpty())
    }

    @Test fun mutePreservesEmbeddedAudioAndPreventsSupplement() {
        assertThrows(IllegalStateException::class.java) { prepare(listOf("clean"), listOf("play"), true) }
        val file = prepare(listOf("sound"), listOf("play"), true)
        assertEquals("sound", file.readText())
        assertEquals(listOf("clean", "sound"), requests)
        assertTrue(merges.isEmpty())
    }

    class Address(val urlList: List<String>)
    class Video {
        val playAddr = Address(listOf("https://media/play", "http://media/rejected"))
        val playAddrH264 = Address(listOf("https://media/play", "https://media/h264"))
        val downloadAddr = Address(listOf("https://media/ordinary"))
        val music = Address(listOf("https://media/music"))
    }

    @Test fun originalUsesOnlySameVideoPlaybackAddresses() {
        val video = Video()
        assertEquals(listOf("https://media/play", "https://media/h264"), GestureMedia.originalSources(video, false))
        assertTrue(GestureMedia.originalSources(video, true).isEmpty())
        assertTrue(GestureMedia.videoSources(video).isEmpty())
    }
}
