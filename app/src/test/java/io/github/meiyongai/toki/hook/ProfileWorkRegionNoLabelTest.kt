package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.LinearGradient
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Visible metadata has no source suffix; its typed and accessibility provenance remains. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfileWorkRegionNoLabelTest {
    private val seconds = 1700000000L
    private fun config(tag: String = "en", rainbow: Boolean = false, enabled: Boolean = true) = ConfigSnapshot(mapOf(
        "publish_metadata_enabled" to enabled, "publish_metadata_locale" to tag,
        "publish_metadata_rainbow" to rainbow, "publish_time_color" to "#448AFF", "publish_metadata_opacity" to "38"))
    private fun caption(activity: Activity) = LinearLayout(activity).apply {
        id = 2131368691; orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply { id = 2131370170; text = "host caption"; textSize = 18f })
    }
    private fun labels(row: PublishMetadataRow) = (0 until row.row.childCount).map { row.row.getChildAt(it) as TextView }
    private fun visibleLabels(row: PublishMetadataRow) = labels(row).filter { it.isShown }
    private fun visibleText(row: PublishMetadataRow) = visibleLabels(row).joinToString("|") { it.text.toString() }
    private fun icons(row: PublishMetadataRow) = visibleLabels(row).flatMap { label ->
        (label.text as? Spanned)?.getSpans(0, label.length(), RegionIconSpan::class.java)?.toList() ?: emptyList()
    }
    private fun frame(activity: Activity, host: LinearLayout, width: Int) {
        host.layoutParams = FrameLayout.LayoutParams(width, -2)
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 1080, 1920); decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }
    private fun withRow(body: (Activity, LinearLayout, PublishMetadataRow) -> Unit) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val host = caption(activity); val stage = FrameLayout(activity)
        stage.addView(host); activity.setContentView(stage)
        val row = PublishMetadataRow(host)
        try { body(activity, host, row) } finally { row.close(); activity.finish() }
    }
    private fun assertNoVisibleSource(row: PublishMetadataRow) {
        for (label in visibleLabels(row)) {
            assertFalse(label.text.toString(), label.text.contains("作品地区"))
            assertFalse(label.text.toString(), label.text.toString().lowercase(Locale.ROOT).contains("work region"))
        }
    }
    private fun assertCountry(row: PublishMetadataRow, activity: Activity, code: String, tag: String) {
        val date = PublishMetadataRow.format(seconds)!!
        val country = PublishMetadataRow.formatRegion(code, tag)!! + " " + RegionIconSpan.PLACEHOLDER
        val text = visibleLabels(row).map { it.text.toString() }
        assertEquals(if (text.size == 1) listOf("$date  ·  $country") else listOf(date, country), text)
        assertNoVisibleSource(row)
        val icon = icons(row).single()
        assertEquals(code, icon.countryCode)
        assertTrue("real bundled artwork", icon.bitmap.sameAs(RegionFlagAssets().bitmap(activity, code)!!))
        assertTrue(row.hasVisibleTime())
    }
    private fun assertAccessibility(row: PublishMetadataRow, code: String, tag: String, work: Boolean) {
        val country = PublishMetadataRow.formatRegion(code, tag)!!
        val marked = country + if (!work) "" else if (tag.startsWith("zh")) " · 作品地区" else " · Work region"
        assertEquals(PublishMetadataRow.format(seconds) + "  ·  " + marked, row.row.contentDescription.toString())
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, row.row.importantForAccessibility)
    }
    @Test fun visibleEnglishAndChineseKeepTimeCountryAndFlagWhileAccessibilityKeepsSource() = withRow { activity, host, row ->
        for (tag in listOf("en", "zh-Hans")) {
            row.configure(config(tag)); row.bindPublication(seconds, CurrentWorkRegion.Selection("PH", true))
            frame(activity, host, 1000)
            assertCountry(row, activity, "PH", tag); assertAccessibility(row, "PH", tag, true)
            assertEquals(View.GONE, row.row.getChildAt(1).visibility)
            assertEquals(seconds to CurrentWorkRegion.Selection("PH", true), row.publicationSnapshot())
            assertEquals("host caption", (host.getChildAt(0) as TextView).text.toString())
        }
    }
    @Test fun sameCountrySourceSwitchLeavesVisibleTextAndFlagStableButUpdatesTypedAndAccessibleSource() = withRow { activity, host, row ->
        row.configure(config())
        var before: String? = null
        var artwork: android.graphics.Bitmap? = null
        for (work in listOf(true, false, true)) {
            row.bindPublication(seconds, CurrentWorkRegion.Selection("LT", work)); frame(activity, host, 1000)
            assertCountry(row, activity, "LT", "en"); assertAccessibility(row, "LT", "en", work)
            assertEquals(CurrentWorkRegion.Selection("LT", work), row.publicationSnapshot().second)
            if (before == null) { before = visibleText(row); artwork = icons(row).single().bitmap }
            else { assertEquals(before, visibleText(row)); assertSame(artwork, icons(row).single().bitmap) }
        }
        row.bind(seconds, "LT"); frame(activity, host, 1000)
        assertCountry(row, activity, "LT", "en"); assertAccessibility(row, "LT", "en", false)
        assertEquals(before, visibleText(row)); assertSame(artwork, icons(row).single().bitmap)
        assertEquals(seconds to CurrentWorkRegion.Selection("LT"), row.publicationSnapshot())
    }
    @Test fun lateFillAndNullOrBlankClearCountryAndFlagWithoutRemovingTimeOrResurrectingSource() = withRow { activity, host, row ->
        row.configure(config())
        for (value in listOf(null, CurrentWorkRegion.Selection("JP", true), null, CurrentWorkRegion.Selection("UA", true), CurrentWorkRegion.Selection("   ", true))) {
            row.bindPublication(seconds, value); frame(activity, host, 1000)
            if (value == null || value.code.isBlank()) {
                assertEquals(listOf(PublishMetadataRow.format(seconds)), visibleLabels(row).map { it.text.toString() })
                assertEquals(seconds to null, row.publicationSnapshot()); assertTrue(icons(row).isEmpty())
                assertEquals(PublishMetadataRow.format(seconds), row.row.contentDescription.toString())
                assertEquals(View.GONE, row.row.getChildAt(1).visibility)
                assertTrue(labels(row).none { it.text.contains("Japan") || it.text.contains("Ukraine") })
                assertNoVisibleSource(row); assertTrue(row.hasVisibleTime())
            } else {
                assertCountry(row, activity, value.code, "en"); assertAccessibility(row, value.code, "en", true)
                assertEquals(seconds to value, row.publicationSnapshot())
            }
        }
    }
    @Test fun narrowAndWideRainbowRowsKeepCompleteCountryAndOneUntintedRealFlag() = withRow { activity, host, row ->
        var artwork: android.graphics.Bitmap? = null
        for (tag in listOf("en", "zh-Hans")) for (rainbow in listOf(false, true)) for (width in listOf(160, 1000, 160)) {
            row.configure(config(tag, rainbow)); row.bindPublication(seconds, CurrentWorkRegion.Selection("UA", true))
            frame(activity, host, width)
            assertCountry(row, activity, "UA", tag); assertAccessibility(row, "UA", tag, true)
            assertEquals(if (width == 160) View.VISIBLE else View.GONE, row.row.getChildAt(1).visibility)
            val icon = icons(row).single()
            if (artwork == null) artwork = icon.bitmap else assertSame(artwork, icon.bitmap)
            val flagLabel = visibleLabels(row).single { label ->
                val text = label.text as? Spanned
                text?.getSpans(0, text.length, RegionIconSpan::class.java)?.contains(icon) == true
            }
            val spanned = flagLabel.text as Spanned
            val start = spanned.getSpanStart(icon); val end = spanned.getSpanEnd(icon)
            assertEquals(RegionIconSpan.PLACEHOLDER, spanned.subSequence(start, end).toString())
            assertNull(flagLabel.paint.shader)
            val inks = visibleLabels(row).flatMap { label ->
                val text = label.text as? Spanned
                text?.getSpans(0, text.length, ForegroundColorSpan::class.java)?.filter {
                    it.javaClass.enclosingClass == PublishMetadataSpectrum::class.java
                } ?: emptyList()
            }
            assertEquals(rainbow, inks.isNotEmpty())
            if (rainbow) {
                assertTrue(visibleLabels(row).any { label ->
                    val text = label.text as? Spanned
                    text?.getSpans(0, text.length, ForegroundColorSpan::class.java)?.any { ink ->
                        val paint = TextPaint(label.paint); ink.updateDrawState(paint); paint.shader is LinearGradient
                    } == true
                })
                val flagInk = spanned.getSpans(start, end, ForegroundColorSpan::class.java).last {
                    it.javaClass.enclosingClass == PublishMetadataSpectrum::class.java
                }
                val paint = TextPaint(flagLabel.paint); flagInk.updateDrawState(paint); assertNull(paint.shader)
            }
            for (label in visibleLabels(row)) {
                val layout = label.layout
                assertNotNull(layout); assertNull(label.ellipsize)
                assertEquals(label.length(), layout.getLineEnd(layout.lineCount - 1))
                assertTrue(layout.getLineBottom(layout.lineCount - 1) <= label.height - label.compoundPaddingTop - label.compoundPaddingBottom)
                for (line in 0 until layout.lineCount) {
                    assertEquals(0, layout.getEllipsisCount(line)); assertTrue(layout.getLineLeft(line) >= -0.5f)
                    assertTrue(layout.getLineRight(line) <= label.width - label.compoundPaddingLeft - label.compoundPaddingRight + 0.5f)
                }
            }
            assertEquals("host caption", (host.getChildAt(0) as TextView).text.toString())
        }
    }
    @Test fun disabledInvalidTimeAndCloseHideVisibleMetadataAndClearAccessibility() = withRow { activity, host, row ->
        row.configure(config()); row.bindPublication(seconds, CurrentWorkRegion.Selection("PH", true)); frame(activity, host, 1000)
        assertCountry(row, activity, "PH", "en"); assertAccessibility(row, "PH", "en", true)
        row.configure(config(enabled = false)); frame(activity, host, 1000)
        assertEquals(View.GONE, row.row.visibility); assertTrue(visibleLabels(row).isEmpty()); assertNull(row.row.contentDescription)
        row.configure(config()); frame(activity, host, 1000)
        assertCountry(row, activity, "PH", "en")
        row.bindPublication(null, CurrentWorkRegion.Selection("PH", true)); frame(activity, host, 1000)
        assertEquals(View.GONE, row.row.visibility); assertTrue(visibleLabels(row).isEmpty()); assertNull(row.row.contentDescription)
        row.bindPublication(seconds, null); frame(activity, host, 1000)
        assertEquals(PublishMetadataRow.format(seconds), visibleText(row)); assertTrue(icons(row).isEmpty())
        assertEquals(PublishMetadataRow.format(seconds), row.row.contentDescription.toString())
        row.close()
        assertNull(row.row.parent); assertNull(row.row.contentDescription); assertEquals(null to null, row.publicationSnapshot())
        assertTrue(labels(row).all { it.text.isEmpty() }); assertEquals(1, host.childCount)
    }
    @Test fun formatterSourceSuffixRemainsAvailableOnlyForAccessibilityAndLegacyAuthorApiStaysCompatible() {
        assertEquals("(JP) Japan", PublishMetadataRow.formatRegion(" jp ", "en"))
        for (tag in listOf("en", "zh-Hans")) {
            val country = PublishMetadataRow.formatRegion("JP", tag)!!
            assertEquals(country, PublishMetadataRow.formatPublicationRegion("JP", tag, false))
            assertEquals(country + if (tag.startsWith("zh")) " · 作品地区" else " · Work region",
                PublishMetadataRow.formatPublicationRegion("JP", tag, true))
        }
        assertNull(PublishMetadataRow.formatPublicationRegion("USA", "en", true))
    }
}
