package io.github.meiyongai.toki.hook

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class StreakChoiceTest {
    @Test fun samplesForEachPeerWithoutUsingDefault() {
        val random = Random(23)
        val pool = listOf(1, 2, 3)
        val picks = List(60) { streakChoice({ pool }, { error("unexpected fallback") }, random) }
        assertEquals(pool.toSet(), picks.toSet())
    }

    @Test fun defaultOnReadFailureOrEmptyFavorites() {
        assertEquals("default", streakChoice({ error("unavailable") }, { "default" }))
        assertEquals("default", streakChoice({ emptyList() }, { "default" }))
        assertNull(streakChoice<String>({ emptyList() }, { null }))
    }
}
