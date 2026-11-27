package io.github.meiyongai.toki.hook

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Pure display formatting only; no host discovery or view injection. */
object MessageDisplayFormat {
    /** Input contract is epoch milliseconds, never seconds. Missing values stay absent. */
    fun timestamp(epochMillis: Long?, locale: Locale, timeZone: TimeZone, includeSeconds: Boolean = true): String? {
        if (epochMillis == null) return null
        val pattern = if (includeSeconds) "MM-dd HH:mm:ss" else "MM-dd HH:mm"
        return SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }.format(Date(epochMillis))
    }

    /** Full integer count: no compact notation, suffixes, or decimal rounding. */
    fun count(value: Long, locale: Locale = Locale.ROOT): String =
        NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false; maximumFractionDigits = 0 }.format(value)

    /** Only an explicit positive host read state is eligible for the double-check indicator. */
    fun showReadDoubleCheck(explicitlyRead: Boolean?): Boolean = explicitlyRead == true

    /** Fit measured text into available width. Invalid measurements fail closed to minimum scale. */
    fun textScale(measuredWidthPx: Float, availableWidthPx: Float, minScale: Float = 0.75f): Float {
        require(minScale in 0f..1f)
        if (!measuredWidthPx.isFinite() || !availableWidthPx.isFinite() || measuredWidthPx <= 0f || availableWidthPx <= 0f) return minScale
        return (availableWidthPx / measuredWidthPx).coerceIn(minScale, 1f)
    }
}
