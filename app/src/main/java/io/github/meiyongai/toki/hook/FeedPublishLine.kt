package io.github.meiyongai.toki.hook

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Combines the real post timestamp with the host's existing post-publishing-location value.
 * Never accepts creator-profile region as a substitute; missing timestamp/location stays absent.
 */
object FeedPublishLine {
    /** Convert verified host epoch seconds; absent or overflowing values stay absent. */
    fun fromEpochSeconds(seconds: Long?): Long? = seconds?.takeIf { it > 0L && it <= Long.MAX_VALUE / 1000L }?.times(1000L)

    const val DEFAULT_PATTERN = "yyyy-MM-dd HH:mm:ss"

    /** Timestamp input is epoch milliseconds; invalid/missing values never become current time. */
    fun format(
        epochMillis: Long?,
        verifiedPostLocation: String?,
        pattern: String = DEFAULT_PATTERN,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): String? {
        val instant = epochMillis?.takeIf { it > 0L } ?: return null
        val time = try {
            SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }.format(Date(instant))
        } catch (_: IllegalArgumentException) {
            return null
        }
        val location = verifiedPostLocation?.trim()?.takeIf(String::isNotEmpty)
        return if (location == null) time else "$time 发布地: $location"
    }
}
