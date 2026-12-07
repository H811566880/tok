package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.ImageView
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
class LayoutLiveDiagnosticsBudgetTest {
    class DiagnosticGenerator {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        var tagValue: String? = "live"
        var calls = 0
        var failure: Throwable? = null
        fun getTag(): String? { calls++; failure?.let { throw it }; return tagValue }
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() { }
    }
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun diagnosticContract() = LayoutLiveEntry4813.contract(HostSymbols.HOST_4813_IDENTITY) {
        DiagnosticGenerator::class.java
    }!!
    private fun sample() = LayoutLiveDiagnostics.Sample(1)
    private fun image() = ImageView(RuntimeEnvironment.getApplication())
    private fun messages() = Collections.synchronizedList(mutableListOf<String>())
    @Before
    fun resetDiagnosticProcessForFixtureOnly() {
        val budget = field(LayoutLiveDiagnostics::class.java, "process").get(null)
        val type = LayoutLiveDiagnostics.Budget::class.java
        synchronized(field(type, "lock").get(budget)) {
            (field(type, "counts").get(budget) as IntArray).fill(0)
            for (name in listOf("slots", "samples")) field(type, name).setInt(budget, 0)
            for (name in listOf("full", "markerPending", "configSeen", "lastReady")) field(type, name).setBoolean(budget, false)
            field(type, "lastTop").set(budget, null)
        }
    }
    @Test fun ld11ProcessBudgetCapsEveryCategoryAcrossIndependentCallersAndNeverRestarts() {
        val rows = messages()
        val budget = LayoutLiveDiagnostics.Budget { tag, message -> rows += "$tag $message" }
        repeat(9) { budget.install(true, true, true, true, true, LayoutLiveDiagnostics.InstallReason.READY) }
        repeat(9) { n -> budget.configuration(true, n % 2 == 0) { n.toLong() } }
        repeat(12) {
            budget.begin()?.let { token ->
                repeat(3) { budget.created(token) { true } }
                budget.claim(token, true, true, 0) { 8 }
            }
        }
        repeat(9) { budget.released(LayoutLiveDiagnostics.Release.REBIND) }
        repeat(9) { budget.attached(true, true, 0) { 8 } }
        assertTrue(rows.size <= 32)
        assertTrue(rows.sumOf { it.toByteArray(Charsets.UTF_8).size + 1 } <= 16384)
        assertTrue(rows.count { "event=INSTALL" in it } <= 4)
        assertTrue(rows.count { "event=CONFIG" in it } <= 4)
        assertTrue(rows.count { "event=CREATE" in it } <= 16)
        assertTrue(rows.count { "event=RELEASE" in it } <= 4)
        assertEquals(1, rows.count { "event=BUDGET_REACHED" in it })
        val count = rows.size
        repeat(40) { assertNull(budget.begin()); budget.configuration(false, null) { error("after full") } }
        assertEquals(count, rows.size)
    }
    @Test fun ld11EightQ2SamplesShareTwoEventsEachAndSkipThirdLazyRead() {
        val rows = messages(); val reads = AtomicInteger()
        val budget = LayoutLiveDiagnostics.Budget { _, line -> rows += line }
        repeat(8) { id ->
            val token = budget.begin()!!
            assertEquals(id + 1, token.id)
            budget.created(token) { true }
            budget.claim(token, id % 2 == 0, true, 4) { reads.incrementAndGet(); 8 }
            budget.claim(token, true, true, 0) { error("third event") }
            budget.created(token) { error("third event") }
        }
        assertNull(budget.begin())
        assertEquals(16, rows.size); assertEquals(8, reads.get())
    }
    @Test fun ld11ConfigurationOnlyReadyOrEffectiveTopChangesReadRevision() {
        val rows = messages(); val reads = AtomicInteger()
        val budget = LayoutLiveDiagnostics.Budget { _, line -> rows += line }
        budget.configuration(false, null) { reads.incrementAndGet().toLong() }
        repeat(3) { budget.configuration(false, null) { error("unchanged") } }
        budget.configuration(true, false) { reads.incrementAndGet().toLong() }
        budget.configuration(true, true) { reads.incrementAndGet().toLong() }
        budget.configuration(false, null) { reads.incrementAndGet().toLong() }
        budget.configuration(true, true) { error("config cap") }
        assertEquals(4, rows.size); assertEquals(4, reads.get())
        assertTrue(rows.first().contains("ready=false revision=1 top=null"))
    }
    @Test fun ld11ConcurrentOwnersCannotExceedCountOrUtf8Budget() {
        val rows = messages()
        val budget = LayoutLiveDiagnostics.Budget { tag, line -> rows += "$tag $line" }
        val start = CountDownLatch(1)
        val workers = (1..16).map { index -> Thread {
            start.await()
            repeat(30) { round ->
                budget.install(true, true, true, true, true, LayoutLiveDiagnostics.InstallReason.READY)
                budget.configuration(true, (index + round) % 2 == 0) { Long.MIN_VALUE }
                budget.begin()?.let { token ->
                    budget.created(token) { false }
                    budget.claim(token, true, true, 0) { 8 }
                }
                budget.released(LayoutLiveDiagnostics.Release.DESTROY)
                budget.attached(true, true, 0) { 8 }
            }
        }.apply { start() } }
        start.countDown(); workers.forEach { it.join(5000); assertFalse(it.isAlive) }
        assertTrue(rows.size <= 32)
        assertTrue(rows.sumOf { it.toByteArray(Charsets.UTF_8).size + 1 } <= 16384)
        assertEquals(1, rows.count { "BUDGET_REACHED" in it })
    }
    @Test fun ld11FullBudgetStopsAllExtraGetterAndRendererWork() {
        val budget = LayoutLiveDiagnostics.Budget { _, _ -> }
        repeat(4) { budget.install(true, true, true, true, true, LayoutLiveDiagnostics.InstallReason.READY) }
        repeat(4) { n -> budget.configuration(true, n % 2 == 0) { 1L } }
        val tokens = (1..8).map { budget.begin()!! }
        tokens.forEach { token -> repeat(2) { budget.created(token) { true } } }
        repeat(4) { budget.released(LayoutLiveDiagnostics.Release.DISPOSE) }
        repeat(3) { budget.attached(true, true, 0) { 8 } }
        assertNull(budget.begin())
        val rejectedReads = AtomicInteger()
        assertNull(budget.before(budget.reserveClaim(tokens.first())) { rejectedReads.incrementAndGet(); 0 })
        assertNull(budget.beforeAttach { rejectedReads.incrementAndGet(); 0 })
        budget.configuration(false, null) { rejectedReads.incrementAndGet(); 1L }
        budget.claim(tokens.first(), true, true, 0) { rejectedReads.incrementAndGet(); 0 }
        budget.attached(true, true, 0) { rejectedReads.incrementAndGet(); 0 }
        assertEquals(0, rejectedReads.get())
    }
    @Test fun ld11LoggerRunsOutsideDiagnosticLockAndCannotBlockAnotherAdmission() {
        lateinit var budget: LayoutLiveDiagnostics.Budget
        var worker: Thread? = null
        budget = LayoutLiveDiagnostics.Budget { _, line ->
            if ("event=INSTALL" in line) {
                worker = Thread { budget.configuration(false, null) { null } }.apply { start() }
                worker!!.join(1000)
            }
        }
        budget.install(true, true, true, true, true, LayoutLiveDiagnostics.InstallReason.READY)
        assertFalse(worker!!.isAlive)
    }
    @Test fun ld11LoggerAndLazyReadThrowableNeverEscapeDiagnostics() {
        val budget = LayoutLiveDiagnostics.Budget { _, _ -> throw AssertionError("private logger error") }
        budget.install(true, true, true, true, true, LayoutLiveDiagnostics.InstallReason.READY)
        budget.configuration(false, null) { throw AssertionError("private getter error") }
        val token = budget.begin()!!
        budget.created(token) { throw AssertionError("main probe error") }
        budget.claim(token, true, true, 0) { throw AssertionError("visibility error") }
        assertNull(budget.beforeAttach { throw AssertionError("visibility error") })
        budget.released(LayoutLiveDiagnostics.Release.DETACH)
    }
    @Test fun ld11PredicateRecordsEveryIndependentFixedRejectionWithSingleTagRead() {
        val contract = diagnosticContract(); val owner = DiagnosticGenerator(); val image = image()
        owner.LLJJJIL = image
        val nonImage = View(RuntimeEnvironment.getApplication()); val a = sample()
        assertFalse(contract.matches(owner, nonImage, a)); assertEquals(false, a.image)
        assertNull(a.same); assertEquals(0, owner.calls)
        val b = sample(); assertFalse(contract.matches(owner, image(), b))
        assertEquals(true, b.image); assertEquals(false, b.same); assertNull(b.tag)
        assertEquals(0, owner.calls)
        owner.tagValue = "secret-account-video-page"; val c = sample()
        assertFalse(contract.matches(owner, image, c)); assertEquals(false, c.tag)
        assertNull(c.gravity); assertEquals(1, owner.calls)
        owner.tagValue = "live"; owner.LLJJJ = 19; val d = sample()
        assertFalse(contract.matches(owner, image, d)); assertEquals(false, d.gravity)
        assertEquals(2, owner.calls)
        owner.LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL; val e = sample()
        assertTrue(contract.matches(owner, image, e)); assertEquals(true, e.gravity)
        assertEquals(3, owner.calls)
    }
    @Test fun ld11PredicateExceptionIdentityAndShortCircuitAreUnchanged() {
        val contract = diagnosticContract(); val owner = DiagnosticGenerator(); val image = image()
        val original = IllegalStateException("secret host exception message")
        owner.failure = original
        owner.LLJJJIL = image
        val normal = assertThrows(java.lang.reflect.InvocationTargetException::class.java) {
            contract.matches(owner, image)
        }
        val token = sample()
        val observed = assertThrows(java.lang.reflect.InvocationTargetException::class.java) {
            contract.matches(owner, image, token)
        }
        assertSame(original, normal.cause); assertSame(original, observed.cause)
        assertEquals(2, owner.calls); assertNull(token.tag); assertNull(token.gravity)
        assertFalse(contract.matches(owner, image(), sample()))
        assertEquals(2, owner.calls)
    }
    @Test fun ld11ContentPrivacyAllowsOnlyFixedBooleansEnumsAndVisibilityWhitelist() {
        val rows = messages(); val budget = LayoutLiveDiagnostics.Budget { _, line -> rows += line }
        val owner = DiagnosticGenerator(); val image = image(); owner.LLJJJIL = image
        owner.tagValue = "账号-video-url-page-tree-exception"
        val token = budget.begin()!!
        assertFalse(diagnosticContract().matches(owner, image, token))
        budget.created(token) { true }; budget.claim(token, false, false, 123456789) { -9 }
        assertTrue(rows.all { it.all { ch -> ch.code < 128 } })
        assertTrue(rows.none { "账号" in it || "url" in it || "123456789" in it || "-9" in it })
        assertTrue(rows.last().contains("before=unknown after=unknown"))
        assertTrue(rows.first().startsWith("live-diag-v1 event=CREATE"))
    }
    @Test fun ld11SampleAndBudgetDoNotRetainHostOwnerViewOrArbitraryStrings() {
        val fields = LayoutLiveDiagnostics.Sample::class.java.declaredFields
        assertTrue(fields.none { View::class.java.isAssignableFrom(it.type) || it.type == Any::class.java || it.type == String::class.java })
        assertTrue(fields.all { it.type.isPrimitive || it.type == java.lang.Boolean::class.java || it.type.isEnum })
        val budgets = LayoutLiveDiagnostics::class.java.declaredFields.filter { it.type == LayoutLiveDiagnostics.Budget::class.java }
        assertEquals(1, budgets.size)
        assertTrue(java.lang.reflect.Modifier.isStatic(budgets.single().modifiers))
    }
    @Test fun ld11AttachReservationsExhaustBeforeExtraVisibilityReads() {
        val rows = messages(); val reads = AtomicInteger()
        val budget = LayoutLiveDiagnostics.Budget { _, line -> rows += line }
        repeat(12) {
            val token = budget.reserveAttach()
            val before = budget.before(token) { reads.incrementAndGet(); 4 }
            budget.attachedReserved(token, true, true, before) { reads.incrementAndGet(); 8 }
        }
        assertEquals(3, rows.size); assertEquals(6, reads.get())
        assertNull(budget.reserveAttach())
        assertNull(budget.beforeAttach { reads.incrementAndGet(); 0 })
        assertEquals(6, reads.get())
    }
    @Test fun ld11ClaimReservationConsumesSecondSampleEventExactlyOnce() {
        val rows = messages(); val reads = AtomicInteger()
        val budget = LayoutLiveDiagnostics.Budget { _, line -> rows += line }
        val sample = budget.begin()!!; budget.created(sample) { true }
        val token = budget.reserveClaim(sample)!!
        assertNull(budget.reserveClaim(sample))
        val before = budget.before(token) { reads.incrementAndGet(); 4 }
        assertNull(budget.before(token) { reads.incrementAndGet(); 0 })
        budget.claimReserved(token, true, true, before) { reads.incrementAndGet(); 8 }
        budget.claimReserved(token, true, true, 0) { reads.incrementAndGet(); 0 }
        assertEquals(2, rows.size); assertEquals(2, reads.get())
    }
    @Test fun ld11ReservationReentrantGetterCannotReadOrReserveAgain() {
        val rows = messages(); val budget = LayoutLiveDiagnostics.Budget { _, line -> rows += line }
        val sample = budget.begin()!!; budget.created(sample) { true }
        val token = budget.reserveClaim(sample)!!
        val rejectedReads = AtomicInteger()
        assertEquals(4, budget.before(token) {
            assertNull(budget.reserveClaim(sample))
            assertNull(budget.before(token) { rejectedReads.incrementAndGet(); 0 }); 4
        })
        budget.claimReserved(token, true, true, 4) { 8 }
        assertEquals(2, rows.size)
        val other = LayoutLiveDiagnostics.Budget { _, _ -> error("foreign token") }
        assertNull(other.before(token) { rejectedReads.incrementAndGet(); 0 })
        other.claimReserved(token, true, true, 0) { rejectedReads.incrementAndGet(); 0 }
        assertEquals(0, rejectedReads.get())
    }
    @Test fun ld11ConcurrentReservationOnlyThreeBeforeGettersCanRun() {
        val budget = LayoutLiveDiagnostics.Budget { _, _ -> }; val start = CountDownLatch(1)
        val winners = AtomicInteger(); val reads = AtomicInteger()
        val workers = (1..24).map { Thread {
            start.await(); val token = budget.reserveAttach()
            if (token != null) winners.incrementAndGet()
            val before = budget.before(token) { reads.incrementAndGet(); 0 }
            budget.attachedReserved(token, true, true, before) { 8 }
        }.apply { start() } }
        start.countDown(); workers.forEach { it.join(5000); assertFalse(it.isAlive) }
        assertEquals(3, winners.get()); assertEquals(3, reads.get())
    }
    @Test fun ld11ReservedGetterAndLoggerFailuresCannotReplaceOriginalThrowable() {
        val original = AssertionError("original")
        val budget = LayoutLiveDiagnostics.Budget { _, _ -> throw IllegalStateException("logger") }
        val token = budget.reserveAttach()
        assertNull(budget.before(token) { throw AssertionError("getter") })
        val caught = assertThrows(AssertionError::class.java) {
            try { throw original } finally {
                budget.attachedReserved(token, true, false, null) { throw AssertionError("after") }
            }
        }
        assertSame(original, caught)
    }
}
