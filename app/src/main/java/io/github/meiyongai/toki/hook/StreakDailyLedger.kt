package io.github.meiyongai.toki.hook

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/** Durable one-claim-per-account/local-date store. commit() is synchronous; false means no send may start. */
interface StreakDailyLedger {
    fun claim(accountId: String, date: LocalDate): Boolean
}

class SharedPreferencesStreakDailyLedger(private val preferences: SharedPreferences) : StreakDailyLedger {
    private val lock = Any()

    override fun claim(accountId: String, date: LocalDate): Boolean {
        val account = accountId.trim()
        require(account.isNotEmpty()) { "accountId must be explicit" }
        val key = KEY_PREFIX + account.length + ":" + account + ":" + date
        synchronized(lock) {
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
        fun from(context: Context): SharedPreferencesStreakDailyLedger =
            SharedPreferencesStreakDailyLedger(context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE))
        const val PREFERENCES_NAME = "streak_daily_ledger"
    }
}
