package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.util.Locale
import java.util.zip.ZipFile

/** Offline module-owned artwork. Never queries host Resources, package visibility or a network. */
internal class RegionFlagAssets(private val modulePath: String? = null) {
    // Do not recycle on eviction: a live ReplacementSpan can still own the bitmap.
    private val cache = LruCache<String, Bitmap>(32)

    @Synchronized
    internal fun bitmap(context: Context, rawCode: String): Bitmap? {
        val code = normalize(rawCode) ?: return null
        if (modulePath == null && context.packageName != MODULE_PACKAGE) return null
        cache.get(code)?.let { return it }
        val path = "assets/toki-flags/$code.png"
        val decoded = runCatching {
            if (modulePath != null) {
                ZipFile(modulePath).use { zip ->
                    val entry = zip.getEntry(path) ?: return@use null
                    if (entry.isDirectory || entry.size <= 0L || entry.size > 131072L) return@use null
                    zip.getInputStream(entry).use { decode(it) }
                }
            } else if (context.packageName == MODULE_PACKAGE) {
                context.assets.open("toki-flags/$code.png").use { decode(it) }
            } else null
        }.getOrNull()?.takeIf { it.width == 72 && it.height == 72 }
        if (decoded != null) cache.put(code, decoded)
        return decoded
    }

    companion object {
        internal const val MODULE_PACKAGE = "io.github.meiyongai.toki"
        private val supportedCodes = ("AC AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CP CQ CR CU CV CW CX CY CZ DE DG DJ DK DM DO DZ EA EC EE EG EH ER ES ET EU FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU IC ID IE IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TA TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM UN US UY UZ VA VC VE VG VI VN VU WF WS XK YE YT ZA ZM ZW").split(" ").toSet()
        @Volatile private var runtime = RegionFlagAssets()
        // Called only when the publication feature is installed, before its first bind.
        internal fun initialize(modulePath: String) { runtime = RegionFlagAssets(modulePath) }
        internal fun load(context: Context, code: String): Bitmap? = runtime.bitmap(context, code)
        internal fun normalize(raw: String): String? = raw.trim()
            .takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' || c in 'a'..'z' } }
            ?.uppercase(Locale.ROOT)?.takeIf { it in supportedCodes }
        private fun decode(input: java.io.InputStream): Bitmap? {
            val data = ByteArray(131073)
            var count = 0
            while (count < data.size) {
                val read = input.read(data, count, data.size - count)
                if (read <= 0) break
                count += read
            }
            if (count == data.size || count < 8) return null
            val signature = intArrayOf(137, 80, 78, 71, 13, 10, 26, 10)
            if (signature.indices.any { (data[it].toInt() and 255) != signature[it] }) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, count, bounds)
            if (bounds.outWidth != 72 || bounds.outHeight != 72) return null
            return BitmapFactory.decodeByteArray(data, 0, count, BitmapFactory.Options().apply {
                inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        }
    }
}
