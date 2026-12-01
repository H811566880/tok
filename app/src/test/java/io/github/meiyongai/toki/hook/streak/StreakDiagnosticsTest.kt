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
