package io.github.meiyongai.toki.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedSessionTest {
    @Test fun completionRunsOnceOnNextDispatchAndDropsStaleRequests() {
        val gate = CompletionGate()
        val queue = mutableListOf<Runnable>()
        val item = Any()
        var count = 0
        fun submit(card: Any) = gate.schedule(card, { queue.add(it) }) { count++ }
        submit(item)
        submit(item)
        assertTrue(queue.size == 1 && count == 0)
        queue.removeAt(0).run()
        assertTrue(count == 1)
        submit(item)
        submit(Any())
        queue.removeAt(0).run()
        assertTrue(count == 1)
        gate.clear()
        queue.removeAt(0).run()
        assertTrue(count == 1)
    }

    @Test fun manualChoiceOutlivesPlaybackAndRecycling() {
        val state = CleanPlaybackState().apply { visible = true; select(true) }
        assertTrue(state.cleanForSession(true))
        state.stop()
        assertFalse(state.cleanForSession(true))
        assertFalse(state.hideForNavigation(true, true))
        state.play()
        assertTrue(state.cleanForSession(true))
        state.stop()
        state.release()
        assertFalse(state.cleanForSession(true))
        state.clear()
        assertFalse(state.cleanForSession(true))
        state.select()
        state.play()
        assertTrue(state.cleanForSession(true))
        state.enabled = true
        assertFalse(state.cleanForSession(false))
        assertTrue(state.cleanForSession(null))
        state.visible = false
        assertFalse(state.cleanForSession(true))
    }

    @Test fun liveNeedsTenContinuousSecondsOnSameCard() {
        val timer = LiveDwell()
        val a = Any()
        val b = Any()
        assertFalse(timer.due(a, 0))
        assertFalse(timer.due(a, 9999))
        assertFalse(timer.due(b, 10000))
        assertFalse(timer.due(null, 19000))
        assertFalse(timer.due(b, 20000))
        assertTrue(timer.due(b, 30000))
        assertFalse(timer.due(b, 30500))
    }

    @Test fun nativePauseAndManualStopBlockFallback() {
        val defaults = AutoScrollDefaults()
        val target = Any()
        defaults.applyOnce(target, { true }) {}
        assertTrue(defaults.allowFallback(target, "AUTO_SCROLL_STATE_STOP"))
        assertTrue(defaults.allowFallback(target, "AUTO_SCROLL_STATE_START"))
        assertFalse(defaults.allowFallback(target, "AUTO_SCROLL_STATE_PAUSE"))
        assertFalse(defaults.allowFallback(target, "AUTO_SCROLL_STATE_STOP"))
    }
}
