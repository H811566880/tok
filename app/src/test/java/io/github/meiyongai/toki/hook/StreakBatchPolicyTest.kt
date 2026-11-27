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
        val base = prefs()
        val broken = object : SharedPreferences by base {
            override fun getBoolean(key: String, defValue: Boolean) = false
            override fun edit(): SharedPreferences.Editor {
                val delegate = base.edit()
                return object : SharedPreferences.Editor by delegate {
                    override fun commit() = false
                }
            }
        }
        assertFalse(SharedPreferencesStreakDailyLedger(broken).claim("a", day))
    }

    @Test fun concurrentClaimsOnlyOneWins() {
        val ledger = SharedPreferencesStreakDailyLedger(prefs())
        val ready = CountDownLatch(12); val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(12); val wins = AtomicInteger()
        repeat(12) { pool.submit { ready.countDown(); start.await(); if (ledger.claim("a", day)) wins.incrementAndGet() } }
        assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown()
        pool.shutdown(); assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); assertEquals(1, wins.get())
    }

    @Test fun partialFailureAndRestartNeverRetry() {
        val shared = prefs(); val ledger = SharedPreferencesStreakDailyLedger(shared)
        val plan = requireNotNull(StreakBatchPolicy.plan(valid(listOf(
            StreakBatchPolicy.Contact("x", true), StreakBatchPolicy.Contact("y", true)
        )), day))
        val calls = AtomicInteger()
        val result = StreakBatchPolicy.execute(plan, ledger) { _, _ -> calls.incrementAndGet(); false }
        assertEquals(StreakBatchPolicy.Result.Completed(0, 2), result)
        assertEquals(StreakBatchPolicy.Result.AlreadyClaimed,
            StreakBatchPolicy.execute(plan, SharedPreferencesStreakDailyLedger(shared)) { _, _ -> calls.incrementAndGet(); true })
        assertEquals(2, calls.get())
    }
}
