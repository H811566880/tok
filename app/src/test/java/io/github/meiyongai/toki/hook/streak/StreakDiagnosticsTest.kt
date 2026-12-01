package io.github.meiyongai.toki.hook.streak

import android.os.Bundle
import io.github.meiyongai.toki.hook.HookRuntime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class StreakDiagnosticsTest {
    @Test fun phaseTransitionsLogOnlyFixedEnumsAndNeverInventSendingSuccess88508() {
        val events = mutableListOf<Pair<String, String>>()
        val runtime = HookRuntime::class.java
        val reporter = runtime.getDeclaredField("reportEvent").apply { isAccessible = true }
        val process = runtime.getDeclaredField("process").apply { isAccessible = true }
        val event = StreakDiagnostics::class.java.getDeclaredField("lastEvent").apply { isAccessible = true }
        val oldReporter = reporter.get(null)
        val oldProcess = process.get(null)
        val oldEvent = event.get(null)
        val field = runtime.getDeclaredField("features").apply { isAccessible = true }
        val features = field.get(null) as Bundle
        val old = features.getBundle("StreakInboxHook")?.let { Bundle(it) }
        try {
            HookRuntime.start("fixture") { tag, message -> events += tag to message }
            event.set(null, null)
            for (phase in StreakDiagnostics.Phase.entries) {
                StreakDiagnostics.set(phase)
                StreakDiagnostics.set(phase)
            }
            assertEquals(StreakDiagnostics.Phase.entries.size, events.size)
            val fixed = StreakDiagnostics.Phase.entries.map { it.name }.toSet()
            for ((tag, message) in events) {
                assertEquals("TokiStreak", tag)
                val pieces = message.split(" ")
                assertTrue(pieces[0].startsWith("phase="))
                assertTrue(pieces[0].removePrefix("phase=") in fixed)
                if (pieces[0] == "phase=HOST_UNAVAILABLE") {
                    assertEquals(2, pieces.size)
                    assertTrue(pieces[1].removePrefix("last_open=") in StreakHostPorts.Failure.entries.map { it.name })
                } else assertEquals(1, pieces.size)
            }
            StreakDiagnostics.set(StreakDiagnostics.Phase.PAUSED)
            assertEquals("phase=PAUSED", events.last().second)
            assertEquals("PAUSED", features.getBundle("StreakInboxHook")!!.getString("detail"))
        } finally {
            reporter.set(null, oldReporter); process.set(null, oldProcess); event.set(null, oldEvent)
            if (old == null) features.remove("StreakInboxHook") else features.putBundle("StreakInboxHook", old)
        }
    }
    @Test fun fixedPhaseOnlyChangesDetailWithoutRegistrationOrCounts88488() {
        val field = HookRuntime::class.java.getDeclaredField("features").apply { isAccessible = true }
        val features = field.get(null) as Bundle
        val old = features.getBundle("StreakInboxHook")?.let { Bundle(it) }
        try {
            HookRuntime.state("StreakInboxHook", "kept-state")
            val row = features.getBundle("StreakInboxHook")!!
            row.putInt("registered", 7)
            row.putBoolean("appliedEnabled", false)
            val keys = row.keySet().toSet()
            for (phase in StreakDiagnostics.Phase.entries) {
                StreakDiagnostics.set(phase)
                assertEquals(phase.name, row.getString("detail"))
                assertEquals("kept-state", row.getString("state"))
                assertEquals(7, row.getInt("registered"))
                assertFalse(row.getBoolean("appliedEnabled"))
                assertEquals(keys + "detail", row.keySet().toSet())
            }
        } finally {
            if (old == null) features.remove("StreakInboxHook") else features.putBundle("StreakInboxHook", old)
        }
    }
}
