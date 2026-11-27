package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class DmTranslationPolicyTest {
    @Test fun gatesAndSelfFollowAllConfigurationCombinations() {
        for (enabled in listOf(false, true)) for (receivedOnly in listOf(false, true)) {
            val policy = DmTranslationPolicy { key -> when (key) {
                DmTranslationPolicy.ENABLED -> enabled
                DmTranslationPolicy.RECEIVED_ONLY -> receivedOnly
                else -> error(key)
            } }
            // Toggle and auto share the same read-only gate; disabled preserves the original result.
            repeat(2) {
                var calls = 0
                assertEquals(if (enabled) true else "original", policy.gate { calls++; "original" })
                assertEquals(if (enabled) 0 else 1, calls)
            }
            assertEquals("outside", policy.self { "outside" })
            var calls = 0
            val result = policy.bind { policy.self { calls++; "original" } }
            val overrideSelf = enabled && !receivedOnly
            assertEquals(if (overrideSelf) false else "original", result)
            assertEquals(if (overrideSelf) 0 else 1, calls)
            assertEquals("outside", policy.self { "outside" })
        }
    }

    @Test fun nestedBindingsRestoreOuterScopeAndPreserveExceptions() {
        val policy = DmTranslationPolicy { it == DmTranslationPolicy.ENABLED }
        val failure = IllegalStateException("bind failure")
        policy.bind {
            assertEquals(false, policy.self { true })
            assertEquals("inner", policy.bind { "inner" })
            assertEquals(false, policy.self { true })
            assertSame(failure, assertThrows(IllegalStateException::class.java) {
                policy.bind { throw failure }
            })
            assertEquals(false, policy.self { true })
        }
        assertEquals(true, policy.self { true })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            policy.bind { throw failure }
        })
        assertEquals(true, policy.self { true })
    }

    @Test fun bindingScopeDoesNotLeakToAnotherThread() {
        val policy = DmTranslationPolicy { it == DmTranslationPolicy.ENABLED }
        val worker = Executors.newSingleThreadExecutor()
        try {
            policy.bind {
                assertEquals(false, policy.self { true })
                assertEquals(true, worker.submit<Boolean> {
                    assertEquals(true, policy.self { true })
                    assertEquals(false, policy.bind { policy.self { true } })
                    policy.self { true } as Boolean
                }.get(5, TimeUnit.SECONDS))
                assertEquals(false, policy.self { true })
            }
            assertEquals(true, policy.self { true })
        } finally {
            worker.shutdownNow()
        }
    }
}
