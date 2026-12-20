package io.github.meiyongai.toki.hook

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoScrollDefaultsTest {
    @Test fun exactVersionsSelectTheirAssemblyControllerAndSocialPageMethods() {
        fun verify(identity: String, names: String) {
            val abi = checkNotNull(AutoScrollAbi.forIdentity(identity))
            assertEquals(names.split(' '), listOf(abi.keyFactory, abi.assembler, abi.keyType,
                abi.status, abi.start, abi.stop, abi.pager, abi.current))
        }
        verify(HostSymbols.HOST_4802_IDENTITY, "X.02qV X.06BT X.02qa Om2 JP DS1 LLILIL LJI")
        verify(HostSymbols.HOST_4804_IDENTITY, "X.02qc X.06Bu X.02qh bn2 MP US1 LLILIL LJI")
        verify(HostSymbols.HOST_4813_IDENTITY, "X.030m X.059U X.0DWS Mn2 WP iT1 LLIIZ LIZLLL")
        verify(HostSymbols.HOST_4821_IDENTITY, "X.02zn X.04FJ X.039n Em2 iP fS1 LLIILZL LIZLLL")
        for (identity in listOf(HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY)) {
            verify(identity, "X.02zz X.06xE X.039i Tm2 oP wS1 LLIILZL LIZLLL")
        }
        verify(HostSymbols.HOST_4833_IDENTITY, "X.02nb X.06qs X.02pr co2 gP iT1 LLIILII getCurrentAweme")
        assertEquals(null, AutoScrollAbi.forIdentity(null))
        assertEquals(null, AutoScrollAbi.forIdentity("48.2.4"))
    }

    @Test fun socialFallbackRespectsPauseAndManualStopAfterNativePlayback() {
        val defaults = AutoScrollDefaults()
        val page = Any()
        defaults.applyOnce(page, { true }) { /* native start rejected */ }
        assertEquals(true, defaults.allowFallback(page, "AUTO_SCROLL_STATE_STOP"))
        assertEquals(true, defaults.allowFallback(page, "AUTO_SCROLL_STATE_START"))
        assertEquals(false, defaults.allowFallback(page, "AUTO_SCROLL_STATE_PAUSE"))
        assertEquals(false, defaults.allowFallback(page, "AUTO_SCROLL_STATE_STOP"))
    }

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
