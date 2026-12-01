package io.github.meiyongai.toki.hook.streak

import io.github.meiyongai.toki.hook.HookRuntime

/** Fixed content-free phases; no registration state or sending side effects. */
internal object StreakDiagnostics {
    enum class Phase { WAITING_INBOX, PAGE_ROOT_UNSUPPORTED, PAGE_MOUNTED_READING_FAVORITES, ACCOUNT_NOT_READY, HOST_UNAVAILABLE, FAVORITES_NOT_READY, NO_SELECTION, NO_RECIPIENTS, READY, USED, CLOCK_UNAVAILABLE, STORAGE_UNAVAILABLE, PAUSED, CLOSED }
    private var lastEvent: String? = null
    @Synchronized fun set(phase: Phase) {
        HookRuntime.detail("StreakInboxHook", phase.name)
        // Fixed enum names only. The open failure is a process-level recent result,
        // NOT a per-request trace, and is never an account/payload/exception string.
        val event = "phase=" + phase.name + if (phase == Phase.HOST_UNAVAILABLE)
            " last_open=" + StreakHostPorts.lastFailure().name else ""
        if (lastEvent == event) return
        lastEvent = event
        // Diagnostics must not disable the feature if its framework reporter is absent.
        try { HookRuntime.event("TokiStreak", event) } catch (_: Exception) { }
    }
}
