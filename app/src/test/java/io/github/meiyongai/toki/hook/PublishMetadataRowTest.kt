package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.FrameLayout
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PublishMetadataRowTest {
    @Test fun reuseDisableAndDestructionRestoreHost() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL; alpha = 0f }
        val block = FrameLayout(activity)
        block.addView(View(activity).apply { id = 2131370170 })
        root.addView(block)
        activity.setContentView(root)
        val row = PublishMetadataRow(root)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "layout_opacity_side_enabled" to true, "layout_opacity_side" to "62")))
        row.bind(1700000000)
        assertEquals(2, root.childCount)
        assertEquals(0.62f, row.row.alpha, 0f)
        assertEquals(0f, root.alpha, 0f)
        assertTrue(root.getChildAt(1).contentDescription.toString().contains("2023"))
        row.bind(1700000000, "JP")
        assertTrue(root.getChildAt(1).contentDescription.toString().contains("🇯🇵 Japan"))
        assertEquals(1, row.row.childCount)
        assertTrue(row.row.getChildAt(0) is android.widget.TextView)
        assertEquals(android.widget.LinearLayout.HORIZONTAL, row.row.orientation)
        assertEquals("🇵🇭 菲律宾", PublishMetadataRow.formatRegion("PH", "zh-Hans"))
        assertEquals("🇧🇷 Brasil", PublishMetadataRow.formatRegion("BR", "pt-BR"))
        assertNull(PublishMetadataRow.formatRegion("", "zh-Hans"))
        assertNull(PublishMetadataRow.formatRegion("USA", "en"))
        row.bind(null, null)
        assertNull(root.getChildAt(1).contentDescription)
        assertEquals(0, root.getChildAt(1).layoutParams.height)
        row.bind(1800000000)
        row.configure(null)
        assertNull(root.getChildAt(1).contentDescription)
        row.close(); row.close()
        assertEquals(1, root.childCount)
        assertSame(block, root.getChildAt(0))
    }
    @Test fun timestampsAndSchemaRejectInvalidInputs() {
        assertNull(PublishMetadataRow.format(null))
        assertNull(PublishMetadataRow.format(0))
        assertNull(PublishMetadataRow.format(Long.MAX_VALUE))
        assertFalse(ConfigSchema.booleanDefault("publish_metadata_enabled"))
        for (bad in listOf("#80FFFFFF", "blue", "#ZZZZZZ")) {
            assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("publish_time_color" to bad)) }
        }
        assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("publish_metadata_opacity" to "101")) }
        val requested = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        assertFalse(HostFeaturePlan(ConfigSnapshot(emptyMap())).apply(requested).boolean("publish_metadata_enabled"))
        assertTrue("PublishMetadataHook" in HostFeaturePlan(requested).directHostFeatures)
    }
}
