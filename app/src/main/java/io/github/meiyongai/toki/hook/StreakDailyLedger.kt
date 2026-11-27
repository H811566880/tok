package io.github.meiyongai.toki.hook

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/** Durable one-claim-per-account/local-date store. Single-host-process only: multi-process use is unsupported. */
interface StreakDailyLedger {
    fun claim(accountId: String, date: LocalDate): Boolean
}

/**
 * SharedPreferences claims are serialized across every ledger instance in this process.
 * Production must send from one host process; this is not a multi-process transaction.
 */
class SharedPreferencesStreakDailyLedger(private val preferences: SharedPreferences) : StreakDailyLedger {
    override fun claim(accountId: String, date: LocalDate): Boolean {
        val account = accountId.trim()
        require(account.isNotEmpty()) { "accountId must be explicit" }
        val key = KEY_PREFIX + account.length + ":" + account + ":" + date
        synchronized(PROCESS_LOCK) {
            if (preferences.getBoolean(key, false)) return false
            // Mark attempted before any external effect. A failed commit is fail-closed.
            return try {
                preferences.edit().putBoolean(key, true).commit()
            } catch (_: RuntimeException) {
                false
            }
        }
    }

    companion object {
        private const val KEY_PREFIX = "streak_batch_claim_v1:"
        // A shared process lock also coordinates separately constructed ledger wrappers.
        private val PROCESS_LOCK = Any()
        fun from(context: Context): SharedPreferencesStreakDailyLedger =
            SharedPreferencesStreakDailyLedger(context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE))
        const val PREFERENCES_NAME = "streak_daily_ledger"
    }
}
