package io.github.meiyongai.toki.hook

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakDailyGateTest {
    private val persisted = mutableMapOf<String, Long>()
    private var commitSucceeds = true
    private val zone = ZoneId.of("America/Los_Angeles")
    private var now = Instant.parse("2026-05-01T07:00:00Z").toEpochMilli() // local midnight

    // Each new gate gets a fresh preferences handle. Only synchronous commits survive recreation.
    private fun gate(): StreakDailyGate {
        val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getLong" -> persisted[args[0] as String] ?: args[1]
                "edit" -> editor()
                else -> error(method.name)
            }
        } as SharedPreferences
        return StreakDailyGate(prefs, LocalTime.of(8, 30), { now }, { zone })
    }

    private fun editor(): SharedPreferences.Editor {
        val changes = mutableMapOf<String, Long>()
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { proxy, method, args ->
            when (method.name) {
                "putLong" -> { changes[args[0] as String] = args[1] as Long; proxy }
                "commit" -> { if (commitSucceeds) persisted.putAll(changes); commitSucceeds }
                else -> error(method.name)
            }
        } as SharedPreferences.Editor
    }

    @Test fun failedCommitAndBlankIdsNeverGrant() {
        val gate = gate()
        now = Instant.parse("2026-05-01T15:30:00Z").toEpochMilli()
        assertFalse(gate.tryAcquire(" ", "f"))
        assertFalse(gate.tryAcquire("a", ""))
        commitSucceeds = false
        assertFalse(gate.tryAcquire("a", "f"))
        assertTrue(persisted.isEmpty())
    }

    @Test fun deniesUntilLocalThresholdAndThenClaimsOnce() {
        val gate = gate()
        assertFalse(gate.tryAcquire("acct", "friend"))
        now = Instant.parse("2026-05-01T15:29:59Z").toEpochMilli() // 08:29:59 local
        assertFalse(gate.tryAcquire("acct", "friend"))
        now += 1_000
        assertTrue(gate.tryAcquire("acct", "friend"))
        assertFalse(gate.tryAcquire("acct", "friend"))
    }

    @Test fun scopeIsAccountFriendAndLocalDate() {
        val gate = gate()
        now = Instant.parse("2026-05-01T15:30:00Z").toEpochMilli()
        assertTrue(gate.tryAcquire("a", "f"))
        assertTrue(gate.tryAcquire("b", "f"))
        assertTrue(gate.tryAcquire("a", "other"))
        assertFalse(gate.tryAcquire("a", "f"))
        val size = persisted.size
        now = Instant.parse("2026-05-02T15:30:00Z").toEpochMilli()
        assertTrue(gate.tryAcquire("a", "f"))
        assertEquals(size, persisted.size)
    }

    @Test fun queryDoesNotWriteAndRestartDoesNotRepeat() {
        val gate = gate()
        now = Instant.parse("2026-05-01T15:30:00Z").toEpochMilli()
        assertFalse(gate.hasClaim("a", "f"))
        assertTrue(persisted.isEmpty())
        assertTrue(gate.tryAcquire("a", "f"))
        val recreated = gate()
        assertTrue(recreated.hasClaim("a", "f"))
        assertFalse(recreated.tryAcquire("a", "f"))
    }

    @Test fun rejectsClockRollbackConservatively() {
        val gate = gate()
        now = Instant.parse("2026-05-01T15:30:00Z").toEpochMilli()
        assertTrue(gate.tryAcquire("a", "f"))
        now += 120_000
        assertFalse(gate.tryAcquire("a", "f"))
        now -= 60_000
        val recreated = gate()
        assertFalse(recreated.tryAcquire("a", "other"))
        assertTrue(recreated.hasClaim("a", "other"))
        now += 60_000
        assertTrue(recreated.tryAcquire("a", "other"))
    }

    @Test fun concurrentInstancesOnlyGrantOneClaim() {
        now = Instant.parse("2026-05-01T15:30:00Z").toEpochMilli()
        val gates = List(12) { gate() }
        val ready = CountDownLatch(gates.size)
        val start = CountDownLatch(1)
        val wins = AtomicInteger()
        val threads = gates.map { candidate ->
            Thread {
                ready.countDown()
                start.await()
                if (candidate.tryAcquire("a", "f")) wins.incrementAndGet()
            }.apply { start() }
        }
        ready.await()
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(1, wins.get())
    }
}
