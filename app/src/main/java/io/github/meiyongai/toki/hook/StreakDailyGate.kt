package io.github.meiyongai.toki.hook

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reusable daily, per-account/per-friend gate. It performs no network or UI work.
 * The caller supplies the local daily threshold and may inject a clock/zone for tests.
 */
class StreakDailyGate internal constructor(
    private val preferences: SharedPreferences,
    private val allowedAt: LocalTime,
    private val nowMillis: () -> Long,
    private val zoneId: () -> ZoneId,
) {
    constructor(
        context: Context,
        allowedAt: LocalTime,
        nowMillis: () -> Long = System::currentTimeMillis,
        zoneId: () -> ZoneId = { ZoneId.systemDefault() },
        preferencesName: String = DEFAULT_PREFERENCES,
    ) : this(context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE), allowedAt, nowMillis, zoneId)

    /** Atomically consumes today's allowance, returning true at most once for this key/date. */
    fun tryAcquire(accountId: String, friendId: String): Boolean =
        available(accountId, friendId, acquire = true)

    /** Read-only conservative check: true means today's allowance is already claimed or uncertain. */
    fun hasClaim(accountId: String, friendId: String): Boolean =
        !available(accountId, friendId, acquire = false)

    // SharedPreferences does not support cross-process transactions. Use one owner process.
    private fun available(accountId: String, friendId: String, acquire: Boolean): Boolean =
        synchronized(GLOBAL_LOCK) {
            if (accountId.isBlank() || friendId.isBlank()) return false
            try {
                val now = nowMillis()
                val lastSeen = preferences.getLong(KEY_LAST_SEEN_MILLIS, NO_TIME)
                if (now < lastSeen) return false

                val local = Instant.ofEpochMilli(now).atZone(zoneId())
                val day = local.toLocalDate().toEpochDay()
                val key = peerKey(accountId, friendId)
                val unclaimed = preferences.getLong(key, NO_TIME) < day
                if (!acquire) return unclaimed

                // Preserve the clock high-water mark even on early or duplicate attempts.
                val grant = unclaimed && !local.toLocalTime().isBefore(allowedAt)
                if (!grant && now == lastSeen) return false
                val editor = preferences.edit().putLong(KEY_LAST_SEEN_MILLIS, now)
                if (grant) editor.putLong(key, day)
                editor.commit() && grant
            } catch (_: RuntimeException) {
                // Missing access or corrupted preferences must never grant an allowance.
                false
            }
        }

    private fun peerKey(accountId: String, friendId: String): String =
        "$ENTRY_PREFIX${encode(accountId)}:${encode(friendId)}"

    private fun encode(value: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))

    companion object {
        const val DEFAULT_PREFERENCES = "streak_daily_gate"
        private const val KEY_LAST_SEEN_MILLIS = "_last_seen_millis"
        private const val NO_TIME = Long.MIN_VALUE
        private const val ENTRY_PREFIX = "entry:"
        private val GLOBAL_LOCK = Any()
    }
}
