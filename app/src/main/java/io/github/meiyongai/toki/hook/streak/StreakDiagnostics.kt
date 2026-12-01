package io.github.meiyongai.toki.hook.streak

import io.github.meiyongai.toki.hook.HookRuntime

/** Fixed content-free phases; no registration state or sending side effects. */
internal object StreakDiagnostics {
    enum class Phase { WAITING_INBOX, PAGE_ROOT_UNSUPPORTED, PAGE_MOUNTED_READING_FAVORITES, ACCOUNT_NOT_READY, HOST_UNAVAILABLE, FAVORITES_NOT_READY, NO_SELECTION, NO_RECIPIENTS, READY, USED, CLOCK_UNAVAILABLE, STORAGE_UNAVAILABLE, PAUSED, CLOSED }
    fun set(phase: Phase) { HookRuntime.detail("StreakInboxHook", phase.name) }
}
