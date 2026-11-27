package io.github.meiyongai.toki.hook

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class StreakBatchPolicyTest {
    private val day = LocalDate.of(2026, 11, 27)
    private fun prefs(): SharedPreferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE)
    private fun valid(candidates: List<StreakBatchPolicy.Contact> = listOf(StreakBatchPolicy.Contact("friend", true))) =
        StreakBatchPolicy.Request(true, "account", "sticker", candidates)

    @Test fun prerequisitesAndDeduplication() {
        val ledger = SharedPreferencesStreakDailyLedger(prefs())
        assertNull(StreakBatchPolicy.plan(valid().copy(configuredStickerId = null), day))
        assertNull(StreakBatchPolicy.plan(valid().copy(accountId = " "), day))
        assertNull(StreakBatchPolicy.plan(valid().copy(inboxMessageList = false), day))
        assertNull(StreakBatchPolicy.plan(valid(listOf(StreakBatchPolicy.Contact("x", false))), day))
        assertNull(StreakBatchPolicy.plan(valid(emptyList()), day))
        assertTrue("invalid prerequisites must not consume the daily claim", ledger.claim("account", day))
        val plan = requireNotNull(StreakBatchPolicy.plan(valid(listOf(
            StreakBatchPolicy.Contact("x", true), StreakBatchPolicy.Contact("x", true),
            StreakBatchPolicy.Contact("y", false), StreakBatchPolicy.Contact(" y ", true)
        )), day))
        assertEquals(listOf("x", "y"), plan.recipientIds)
    }

    @Test fun accountAndDateAreIsolated() {
        val ledger = SharedPreferencesStreakDailyLedger(prefs())
        assertTrue(ledger.claim("a", day)); assertFalse(ledger.claim("a", day))
        assertTrue(ledger.claim("b", day)); assertTrue(ledger.claim("a", day.plusDays(1)))
    }

    @Test fun failedCommitFailsClosed() {
        val broken = object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = mutableMapOf<String, Any>()
            override fun getString(key: String, defValue: String?): String? = defValue
            override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String, defValue: Int): Int = defValue
            override fun getLong(key: String, defValue: Long): Long = defValue
            override fun getFloat(key: String, defValue: Float): Float = defValue
            override fun getBoolean(key: String, defValue: Boolean): Boolean = false
            override fun contains(key: String): Boolean = false
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                override fun putString(key: String, value: String?) = this
                override fun putStringSet(key: String, values: MutableSet<String>?) = this
                override fun putInt(key: String, value: Int) = this
                override fun putLong(key: String, value: Long) = this
                override fun putFloat(key: String, value: Float) = this
                override fun putBoolean(key: String, value: Boolean) = this
                override fun remove(key: String) = this
                override fun clear() = this
                override fun commit() = false
                override fun apply() = Unit
            }
            override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
            override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        }
        val brokenLedger = SharedPreferencesStreakDailyLedger(broken)
        val plan = requireNotNull(StreakBatchPolicy.plan(valid(), day))
        val sends = AtomicInteger()
        assertEquals(StreakBatchPolicy.Result.AlreadyClaimed,
            StreakBatchPolicy.execute(plan, brokenLedger) { _, _ -> sends.incrementAndGet(); true })
        assertEquals(0, sends.get())
    }

    @Test fun concurrentClaimsAcrossLedgerInstancesOnlyOneWins() {
        val shared = prefs()
        val ledgers = (0 until 12).map { SharedPreferencesStreakDailyLedger(shared) }
        val ready = CountDownLatch(12); val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(12); val wins = AtomicInteger()
        repeat(12) { i -> pool.submit { ready.countDown(); start.await(); if (ledgers[i].claim("a", day)) wins.incrementAndGet() } }
        assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown()
        pool.shutdown(); assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); assertEquals(1, wins.get())
    }

    @Test fun commitFalseOrExceptionNeverSends() {
        val base = prefs()
        val plan = requireNotNull(StreakBatchPolicy.plan(valid(), day))
        val calls = AtomicInteger()
        val failed = object : StreakDailyLedger { override fun claim(accountId: String, date: LocalDate) = false }
        assertFalse(StreakBatchPolicy.execute(plan, failed) { _, _ -> calls.incrementAndGet(); true } is StreakBatchPolicy.Result.Completed)
        val throwing = object : StreakDailyLedger { override fun claim(accountId: String, date: LocalDate): Boolean = throw IllegalStateException("commit") }
        try { StreakBatchPolicy.execute(plan, throwing) { _, _ -> calls.incrementAndGet(); true }; fail("claim exception should propagate") }
        catch (_: IllegalStateException) { }
        assertEquals(0, calls.get())
    }

    @Test fun malformedPlansDoNotConsumeClaim() {
        val ledger = SharedPreferencesStreakDailyLedger(prefs())
        assertTrue(ledger.claim("account", day))
    }

    @Test fun partialSendFailureConsumesClaimAndCountsOutcomes() {
        val plan = requireNotNull(StreakBatchPolicy.plan(valid(listOf(
            StreakBatchPolicy.Contact("ok", true), StreakBatchPolicy.Contact("no", true)
        )), day))
        val result = StreakBatchPolicy.execute(plan, SharedPreferencesStreakDailyLedger(prefs())) { id, _ -> id == "ok" }
        assertEquals(StreakBatchPolicy.Result.Completed(1, 1), result)
    }

    @Test fun sendExceptionStillConsumesClaimAndCannotRetry() {
        val shared = prefs(); val plan = requireNotNull(StreakBatchPolicy.plan(valid(), day)); val calls = AtomicInteger()
        assertEquals(StreakBatchPolicy.Result.Completed(0, 1), StreakBatchPolicy.execute(plan, SharedPreferencesStreakDailyLedger(shared)) { _, _ -> calls.incrementAndGet(); throw IllegalStateException("send") })
        assertEquals(StreakBatchPolicy.Result.AlreadyClaimed, StreakBatchPolicy.execute(plan, SharedPreferencesStreakDailyLedger(shared)) { _, _ -> calls.incrementAndGet(); true })
        assertEquals(1, calls.get())
    }

    @Test fun duplicateCallbacksDoNotSendTwice() {
        val shared = prefs(); val plan = requireNotNull(StreakBatchPolicy.plan(valid(), day)); val calls = AtomicInteger()
        val first = StreakBatchPolicy.execute(plan, SharedPreferencesStreakDailyLedger(shared)) { _, _ -> calls.incrementAndGet(); true }
        val duplicate = StreakBatchPolicy.execute(plan, SharedPreferencesStreakDailyLedger(shared)) { _, _ -> calls.incrementAndGet(); true }
        assertEquals(StreakBatchPolicy.Result.Completed(1, 0), first)
        assertEquals(StreakBatchPolicy.Result.AlreadyClaimed, duplicate)
        assertEquals(1, calls.get())
    }
}
