package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoScrollDefaultsTest {
    @Test fun pausedPageIsStillMountedButCannotBeStarted() {
        val state = AutoScrollPageState()
        val page = Any()
        state.attach(page, resumed = false, visible = true)
        assertEquals(true, state.attached { it === page })
        assertEquals(null, state.current { it === page })
        state.remove(page)
        assertEquals(false, state.attached { it === page })
    }

    @Test fun repeatedResumeAndManualStopDoNotRestartThePage() {
        val defaults = AutoScrollDefaults()
        val page = Any()
        var stopped = true
        var starts = 0
        fun resume() = defaults.applyOnce(page, { stopped }) { starts++; stopped = false }
        resume()
        resume()
        stopped = true
        resume()
        assertEquals(1, starts)
        defaults.forget(page)
        resume()
        assertEquals(2, starts)
    }

    @Test fun releaseOnlyStopsSuccessfulDefaultStartsAndAllowsReEnable() {
        val defaults = AutoScrollDefaults()
        val native = Any()
        val owned = Any()
        val rejected = Any()
        var stopped = true
        defaults.applyOnce(native, { false }) { error("must preserve paused or playing state") }
        defaults.applyOnce(owned, { stopped }) { stopped = false }
        defaults.applyOnce(rejected, { true }) { /* native gate rejected the start */ }
        val released = mutableListOf<Any>()
        defaults.release { released.add(it) }
        assertEquals(listOf(owned), released)
        defaults.release { error("release must be idempotent") }
        stopped = true
        defaults.applyOnce(owned, { stopped }) { stopped = false }
        assertEquals(false, stopped)
    }

    @Test fun destroyAndReentrantCallbacksDoNotDuplicateWork() {
        val defaults = AutoScrollDefaults()
        val page = Any()
        var stopped = true
        defaults.applyOnce(page, { stopped }) {
            defaults.applyOnce(page, { true }) { error("nested start") }
            stopped = false
        }
        defaults.forget(page)
        defaults.release { error("destroyed component must not be invoked") }
    }
}
