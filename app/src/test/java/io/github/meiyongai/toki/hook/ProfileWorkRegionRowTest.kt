package io.github.meiyongai.toki.hook

import android.app.Activity
import android.text.Spanned
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileWorkRegionRowTest {
    private fun config(tag: String = "en", rainbow: Boolean = false, enabled: Boolean = true) = ConfigSnapshot(mapOf(
        "publish_metadata_enabled" to enabled, "publish_metadata_locale" to tag,
        "publish_metadata_rainbow" to rainbow, "publish_time_color" to "#448AFF", "publish_metadata_opacity" to "38"))
    private fun caption(activity: Activity): LinearLayout = LinearLayout(activity).apply {
        id = 2131368691; orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply { id = 2131370170; text = "host caption" })
    }
    private fun layout(row: PublishMetadataRow, width: Int) {
        row.row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        row.row.layout(0, 0, width, row.row.measuredHeight)
    }
    private fun labels(row: PublishMetadataRow) = (0 until row.row.childCount).map { row.row.getChildAt(it) as TextView }
    private fun allText(row: PublishMetadataRow) = labels(row).joinToString("|") { it.text.toString() }
    private fun icons(row: PublishMetadataRow) = labels(row).filter { it.visibility == View.VISIBLE }.flatMap { label ->
        (label.text as? Spanned)?.getSpans(0, label.length(), RegionIconSpan::class.java)?.toList() ?: emptyList()
    }

    @Test fun legacyBindAndFormatterAreByteCompatibleForAuthorData() {
        assertEquals("(JP) Japan", PublishMetadataRow.formatRegion(" jp ", "en"))
        assertEquals(PublishMetadataRow.formatRegion("ZZ", "en"), PublishMetadataRow.formatPublicationRegion("ZZ", "en", false))
        assertFalse(PublishMetadataRow.formatPublicationRegion("JP", "en", false)!!.contains("Work"))
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val row = PublishMetadataRow(host)
        try {
            row.configure(config()); row.bind(1700000000L, " jp "); layout(row, 1000)
            assertEquals(1700000000L to "jp", row.snapshot())
            assertEquals(1700000000L to CurrentWorkRegion.Selection("jp"), row.publicationSnapshot())
            assertFalse(allText(row).contains("Work region"))
        } finally { row.close(); activity.finish() }
    }
    @Test fun workLabelAndAccessibilityAreExplicitInEnglishAndChinese() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val row = PublishMetadataRow(host)
        try {
            row.configure(config()); row.bindPublication(1700000000L, CurrentWorkRegion.Selection("JP", true)); layout(row, 1000)
            assertFalse(allText(row).contains("Work region")); assertFalse(allText(row).contains("Author"))
            assertTrue(host.getChildAt(1).contentDescription.toString().contains("Work region"))
            row.configure(config("zh-Hans")); layout(row, 1000)
            assertFalse(allText(row).contains("作品地区")); assertFalse(allText(row).contains("作者地区"))
            assertTrue(host.getChildAt(1).contentDescription.toString().contains("作品地区"))
            assertEquals("JP", icons(row).single().countryCode)
        } finally { row.close(); activity.finish() }
    }
    @Test fun sameCountrySwitchesSourceWithoutLeavingStaleLabel() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val row = PublishMetadataRow(host)
        try {
            row.configure(config()); row.bindPublication(1700000000L, CurrentWorkRegion.Selection("LT", true)); layout(row, 1000)
            assertFalse(allText(row).contains("Work region"))
            row.bindPublication(1700000000L, CurrentWorkRegion.Selection("LT")); layout(row, 1000)
            assertFalse(allText(row).contains("Work region"))
            assertEquals(CurrentWorkRegion.Selection("LT"), row.publicationSnapshot().second)
            row.bindPublication(1700000000L, CurrentWorkRegion.Selection("LT", true)); layout(row, 1000)
            assertFalse(allText(row).contains("Work region"))
            row.bind(1700000000L, "LT"); layout(row, 1000)
            assertFalse(allText(row).contains("Work region"))
        } finally { row.close(); activity.finish() }
    }
    @Test fun emptySourceClearsCountryFlagAndWorkLabelButKeepsTime() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val row = PublishMetadataRow(host)
        try {
            row.configure(config()); row.bindPublication(1700000000L, CurrentWorkRegion.Selection("JP", true)); layout(row, 1000)
            assertEquals(1, icons(row).size)
            row.bindPublication(1700000000L, null); layout(row, 1000)
            assertNull(row.snapshot().second); assertNull(row.publicationSnapshot().second)
            assertFalse(allText(row).contains("Japan")); assertFalse(allText(row).contains("Work region")); assertTrue(icons(row).isEmpty())
            assertTrue(allText(row).contains(PublishMetadataRow.format(1700000000L)!!))
        } finally { row.close(); activity.finish() }
    }
    @Test fun narrowAndWideWorkRowsKeepOneRealUntintedFlag() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val row = PublishMetadataRow(host)
        try {
            row.configure(config("zh-Hans", true)); row.bindPublication(1700000000L, CurrentWorkRegion.Selection("UA", true))
            layout(row, 160)
            assertEquals(View.VISIBLE, row.row.getChildAt(1).visibility)
            assertFalse(allText(row).contains("作品地区")); assertEquals("UA", icons(row).single().countryCode)
            val bitmap = icons(row).single().bitmap
            layout(row, 1000)
            assertEquals(View.GONE, row.row.getChildAt(1).visibility)
            assertSame(bitmap, icons(row).single().bitmap)
            assertEquals("host caption", (host.getChildAt(0) as TextView).text.toString())
        } finally { row.close(); activity.finish() }
    }
    @Test fun typedSnapshotRetainsSourceWhenMovingAcrossContainers() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val one = caption(activity); val two = caption(activity)
        val first = PublishMetadataRow(one); val second = PublishMetadataRow(two)
        try {
            first.configure(config()); second.configure(config())
            first.bindPublication(1700000000L, CurrentWorkRegion.Selection("CA", true))
            val snapshot = first.publicationSnapshot(); second.bindPublication(snapshot.first, snapshot.second); layout(second, 1000)
            assertEquals(snapshot, second.publicationSnapshot()); assertFalse(allText(second).contains("Work region"))
            first.close(); assertEquals(snapshot, second.publicationSnapshot())
        } finally { first.close(); second.close(); activity.finish() }
    }
    @Test fun disabledOrInvalidTimeNeverShowsWorkRegionAlone() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val row = PublishMetadataRow(host)
        try {
            row.configure(config()); row.bindPublication(null, CurrentWorkRegion.Selection("LT", true))
            assertEquals(View.GONE, host.getChildAt(1).visibility)
            row.bindPublication(1700000000L, CurrentWorkRegion.Selection("LT", true)); row.configure(config(enabled = false))
            assertEquals(View.GONE, host.getChildAt(1).visibility)
            row.configure(config()); layout(row, 1000)
            assertEquals(View.VISIBLE, host.getChildAt(1).visibility); assertFalse(allText(row).contains("Work region"))
        } finally { row.close(); activity.finish() }
    }
    @Test fun reuseAcrossAidPreservesLatestSourceAndNoDuplicateRow() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = caption(activity); activity.setContentView(host); val owner = Any()
        try {
            val first = PublishMetadataHook.ensureForOwner(owner, host, config(), 1700000000L, "JP", videoAid = "one", workRegion = true)
            layout(first, 1000); assertFalse(allText(first).contains("Work region"))
            val second = PublishMetadataHook.ensureForOwner(owner, host, config(), 1800000000L, null, videoAid = "two")
            layout(second, 1000); assertSame(first, second); assertEquals(2, host.childCount)
            assertNull(second.publicationSnapshot().second); assertFalse(allText(second).contains("Work region"))
        } finally { PublishMetadataHook.disposeRows(); activity.finish() }
    }
    @Test fun hookUpdateFalseMigrationKeepsPublicationSourceNotOnlyCode() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val one = caption(activity); val two = caption(activity); val owner = Any()
        try {
            PublishMetadataHook.ensureForOwner(owner, one, config(), 1700000000L, "JP", videoAid = "same", workRegion = true)
            val moved = PublishMetadataHook.ensureForOwner(owner, two, config(), null, null, update = false, videoAid = "same")
            assertEquals(1700000000L to CurrentWorkRegion.Selection("JP", true), moved.publicationSnapshot())
            layout(moved, 1000); assertFalse(allText(moved).contains("Work region")); assertEquals(1, one.childCount)
        } finally { PublishMetadataHook.disposeRows(); activity.finish() }
    }
}
