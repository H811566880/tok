package io.github.meiyongai.toki.hook

import android.app.Application
import android.view.View
import android.widget.ImageView
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
class LayoutLiveMountBudgetTest {
    private val rows = mutableListOf<String>()
    private fun probe(main: () -> Boolean = { true }) = LayoutLiveMountDiagnostics.Probe({ _, text -> rows += text }, main)
    @Test fun ld13PairsAreReservedBeforeAnyArgumentOrSinkAndTotalFits32By512() {
        val p = probe()
        repeat(40) { val t = p.setterEnter { if (it == 1) "live" else null }; p.setterExit(t, false) }
        assertTrue(rows.size <= 32)
        assertTrue(p.snapshot()[0] <= 32)
        assertTrue(rows.all { it.toByteArray(Charsets.UTF_8).size + 24 <= 512 })
        assertTrue(rows.sumOf { it.toByteArray(Charsets.UTF_8).size + 24 } <= 16384)
    }
    @Test fun ld13ExhaustionDoesNotReadArgumentsOrMainAgain() {
        var mainReads = 0; var args = 0
        val p = probe { mainReads++; true }
        repeat(6) { val t = p.q2Enter(); p.q2Exit(t) }
        repeat(8) { val t = p.setterEnter { if (it == 1) "live" else null }; p.setterExit(t, false) }
        val before = mainReads
        repeat(100) { assertNull(p.setterEnter { args++; error("forbidden argument getter") }); assertNull(p.q2Enter()) }
        assertEquals(0, args); assertEquals(before, mainReads)
    }
    @Test fun ld13SinkFailureConsumesTokensAndCannotRetryWithoutBound() {
        val attempts = AtomicInteger()
        val p = LayoutLiveMountDiagnostics.Probe({ _, _ -> attempts.incrementAndGet(); error("sink") }, { true })
        repeat(100) { val t = p.q2Enter(); p.q2Exit(t) }
        assertEquals(12, attempts.get()); assertEquals(12, p.snapshot()[1])
    }
    @Test fun ld13RecursiveSinkCannotReenterBudgetOrReadArguments() {
        lateinit var p: LayoutLiveMountDiagnostics.Probe
        var reads = 0; var writes = 0
        p = LayoutLiveMountDiagnostics.Probe({ _, _ ->
            writes++
            assertNull(p.q2Enter())
            assertNull(p.setterEnter { reads++; null })
        }, { true })
        val t = p.q2Enter(); p.q2Exit(t)
        assertEquals(2, writes); assertEquals(0, reads); assertEquals(2, p.snapshot()[0])
    }
    @Test fun ld13ConcurrentReservationsHaveUniqueFiniteSequenceNumbers() {
        val out = java.util.Collections.synchronizedList(mutableListOf<String>())
        val p = LayoutLiveMountDiagnostics.Probe({ _, text -> out += text }, { false })
        val start = CountDownLatch(1)
        val threads = List(8) { Thread { start.await(); repeat(20) { val t = p.q2Enter(); p.q2Exit(t) } } }
        threads.forEach { it.start() }; start.countDown(); threads.forEach { it.join(5000); assertFalse(it.isAlive) }
        assertEquals(12, out.size)
        val sequence = out.map { it.substringAfter("seq=").substringBefore(" ").toInt() }
        assertEquals((1..12).toSet(), sequence.toSet())
        assertEquals(0, p.snapshot()[2])
    }
    @Test fun ld13DuplicateExitAndInstallCannotSpendOrWriteAgain() {
        val p = probe(); val t = p.installEnter()
        p.installExit(t, LayoutLiveMountDiagnostics.Install.READY, true)
        repeat(20) { assertNull(p.installEnter()); p.installExit(t, LayoutLiveMountDiagnostics.Install.THREW, null) }
        assertEquals(2, rows.size); assertEquals(2, p.snapshot()[0])
    }
    @Test fun ld13ThrowingMainAndArgumentGettersNeverEscapeOrRetry() {
        val brokenMain = LayoutLiveMountDiagnostics.Probe({ _, _ -> error("no sink") }, { error("main") })
        repeat(30) { assertNull(brokenMain.q2Enter()) }
        assertEquals(12, brokenMain.snapshot()[0])
        val p = probe(); var reads = 0
        repeat(30) { assertNull(p.setterEnter { reads++; error("arg") }) }
        assertEquals(1, reads); assertEquals(0, p.snapshot()[0]); assertEquals(1, rows.size)
        assertTrue(rows.single().contains("readFailures=1"))
    }
    @Test fun ld13EnteredButNotExitedRemainsAnEntryNotInventedSuccess() {
        val p = probe(); assertNotNull(p.q2Enter())
        assertEquals(1, rows.size); assertTrue(rows.single().contains("event=Q2_ENTER"))
        assertTrue(rows.none { "Q2_EXIT" in it }); assertEquals(2, p.snapshot()[0])
    }
    @Test fun ld13OtherBusinessBeforeLiveCannotSpendReservedLiveEvents() {
        val p = probe(); var viewReads = 0
        repeat(48) { assertNull(p.setterEnter { if (it == 1) "search" else { viewReads++; null } }) }
        assertTrue(rows.isEmpty()); assertEquals(0, viewReads)
        val t = p.setterEnter { if (it == 1) "live" else null }; p.setterExit(t, false)
        assertTrue(rows.first().contains("event=SETTER_ENTER")); assertTrue(rows.last().contains("ignored=48"))
    }
    @Test fun ld13WorkCapEmitsTerminalOnceThenReadsNothingEvenBeforeLive() {
        val p = probe(); var reads = 0
        repeat(100) { p.setterEnter { reads++; "search" } }
        assertEquals(64, reads); assertEquals(1, rows.size)
        assertTrue(rows.single().contains("event=BUDGET_END")); assertTrue(rows.single().contains("ignored=64"))
    }
}
