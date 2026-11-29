package io.github.meiyongai.toki.provider

import android.content.Context
import io.github.meiyongai.toki.hook.HostFeaturePlan
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

/** Real store/import and install-plan regression, not merely enum key assertions. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class LayoutOpacitySettingsTest {
    private fun newStore(): ConfigStore = ConfigStore({}, { throw AssertionError(it) }).also {
        it.attachLocal(RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE))
    }

    @Test fun legacyMetadataAloneActivatesLeftWithoutEnablingPublicationFeature() {
        val input = mutableMapOf<String, Any>("publish_metadata_opacity" to "38")
        val before = input.toMap()
        val normalized = ConfigSchema.validate(input)
        assertEquals(before, input)
        assertEquals(true, normalized["publish_metadata_opacity_required"])
        assertFalse(normalized.containsKey("layout_opacity_left_enabled"))
        val snapshot = ConfigSnapshot(input)
        assertEquals(38, LayoutOpacityRegion.LEFT.percent(snapshot))
        assertEquals(100, LayoutOpacityRegion.RIGHT.percent(snapshot))
        assertTrue(snapshot.hasEnabledFeatures())
        val plan = HostFeaturePlan(snapshot)
        assertTrue("LayoutCleanupHook" in plan.features)
        assertFalse("PublishMetadataHook" in plan.features)
        assertEquals(38, LayoutOpacityRegion.LEFT.percent(plan.apply(snapshot)))
    }

    @Test fun explicitLeftOffAndHundredBeatLegacyAndNeverFollowGlobal() {
        val off = ConfigSchema.validate(mapOf("publish_metadata_opacity" to "38", "layout_opacity_left_enabled" to false))
        assertEquals(false, off["layout_opacity_left_enabled"])
        assertEquals(38, LayoutOpacityRegion.LEFT.percent(ConfigSnapshot(off)))
        assertEquals(true, off["publish_metadata_opacity_required"])
        assertTrue(ConfigSnapshot(off).hasEnabledFeatures())
        val hundred = ConfigSchema.validate(mapOf("publish_metadata_opacity" to "100"))
        assertEquals(false, hundred["publish_metadata_opacity_required"])
        assertFalse(hundred.containsKey("layout_opacity_left_enabled"))
        assertFalse(ConfigSnapshot(hundred).hasEnabledFeatures())
        val global = ConfigSnapshot(mapOf("layout_opacity_side" to "17", "layout_opacity_side_enabled" to true))
        assertEquals(100, LayoutOpacityRegion.LEFT.percent(global))
        assertEquals(100, LayoutOpacityRegion.RIGHT.percent(global))
        assertEquals(0.17f, LayoutOpacityRegion.RIGHT.factor(global), 0.001f)
        assertEquals(1f, LayoutOpacityRegion.TOP.factor(global), 0f)
        assertEquals(1f, LayoutOpacityRegion.BOTTOM.factor(global), 0f)
        assertEquals(0.17f, LayoutOpacityRegion.LEFT.factor(global), 0.001f)
        assertFalse(global.configuration().containsKey("layout_opacity_right"))
        assertFalse(global.configuration().containsKey("publish_metadata_opacity"))
    }

    @Test fun validateOriginalTypesAndRangesBeforeCompatibilityProjection() {
        val invalid = listOf<Map<String, Any>>(
            mapOf("publish_metadata_opacity" to 38),
            mapOf("publish_metadata_opacity" to "NaN"),
            mapOf("publish_metadata_opacity" to "38", "layout_opacity_left_enabled" to "true"),
            mapOf("publish_metadata_opacity" to "38", "layout_opacity_left_enabled" to 1),
            mapOf("layout_opacity_right" to "101"),
            mapOf("layout_opacity_side" to "-1"),
            mapOf("layout_opacity_right_enabled" to "false")
        )
        invalid.forEach { values ->
            val before = values.toMap()
            assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(values) }
            assertEquals(before, values)
        }
        LayoutOpacityRegion.entries.forEach { region ->
            listOf("-1", "101", "NaN", "50.5").forEach { value ->
                assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf(region.opacityKey to value)) }
            }
            listOf("0", "100").forEach { ConfigSchema.validate(mapOf(region.opacityKey to it)) }
        }
    }

    @Test fun archiveRoundtripKeepsReleasedKeysAndIndependentRight() {
        val legacy = mapOf<String, Any>("publish_metadata_opacity" to "38", "layout_opacity_side" to "47",
            "layout_opacity_side_enabled" to true)
        val checked = ConfigSchema.validate(legacy)
        assertEquals(checked, ConfigArchive.decode(ConfigArchive.encode(legacy).toString(Charsets.UTF_8)))
        assertEquals("38", checked["publish_metadata_opacity"])
        assertEquals("47", checked["layout_opacity_side"])
        assertFalse(checked.containsKey("layout_opacity_right"))
        val independent = checked + mapOf("layout_opacity_right" to "87", "layout_opacity_right_enabled" to true)
        assertEquals(independent, ConfigArchive.decode(ConfigArchive.encode(independent).toString(Charsets.UTF_8)))
        val explicitHundred = independent + mapOf("publish_metadata_opacity" to "100", "layout_opacity_left_enabled" to false)
        assertEquals(explicitHundred, ConfigArchive.decode(ConfigArchive.encode(explicitHundred).toString(Charsets.UTF_8)))
        val snapshot = ConfigSnapshot(independent)
        assertEquals(100, LayoutOpacityRegion.RIGHT.percent(snapshot))
        assertEquals(0.47f, LayoutOpacityRegion.RIGHT.factor(snapshot), 0.001f)
        assertEquals(0.38f * 0.47f, LayoutOpacityRegion.LEFT.factor(snapshot), 0.001f)
        val retiredOnly = ConfigSnapshot(mapOf("layout_opacity_right" to "0", "layout_opacity_right_enabled" to true))
        assertFalse(retiredOnly.hasEnabledFeatures())
        assertFalse("LayoutCleanupHook" in HostFeaturePlan(retiredOnly).features)
        assertEquals(1f, LayoutOpacityRegion.RIGHT.factor(retiredOnly), 0f)
    }

    @Test fun realStoreChangesEachRegionWithoutTouchingTheOtherThreeOrGlobal() {
        val store = newStore()
        val regions = LayoutOpacityRegion.entries
        val values = regions.zip(listOf(21, 43, 65, 87)).toMap()
        val initial = buildMap<String, Any> {
            values.forEach { (region, percent) -> put(region.opacityKey, percent.toString()); put(region.opacityEnabledKey, true) }
            put(LayoutGroup.SIDE.opacityKey, "50"); put(LayoutGroup.SIDE.opacityEnabledKey, true)
        }
        store.update(initial, replace = true)
        regions.forEach { changed ->
            for (value in listOf(0, 100)) {
                store.update(mapOf(changed.opacityKey to value.toString(), changed.opacityEnabledKey to (value != 100)))
                val snapshot = store.snapshot()
                values.forEach { (region, old) ->
                    val requested = if (region == changed) value else old
                    assertEquals(requested.toString(), snapshot.string(region.opacityKey))
                    assertEquals(if (region == changed) value != 100 else true, snapshot.boolean(region.opacityEnabledKey))
                    val effective = if (region == LayoutOpacityRegion.RIGHT) 100 else requested
                    assertEquals(effective, region.percent(snapshot))
                    val global = if (region == LayoutOpacityRegion.LEFT || region == LayoutOpacityRegion.RIGHT) 0.5f else 1f
                    assertEquals(effective / 100f * global, region.factor(snapshot), 0.001f)
                }
                assertEquals(50, LayoutOpacityRegion.globalPercent(snapshot))
                store.update(initial, replace = true)
            }
        }
        val before = store.snapshot().configuration()
        assertThrows(IllegalArgumentException::class.java) { store.update(mapOf("layout_opacity_left_enabled" to "false")) }
        assertEquals(before, store.snapshot().configuration())
    }

    @Test fun storeReadsLegacyThenExplicitHundredSurvivesReloadExportAndImport() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE)
        prefs.edit().putString("publish_metadata_opacity", "38").commit()
        val store = ConfigStore({}, { throw AssertionError(it) })
        store.attachLocal(prefs)
        assertEquals(38, LayoutOpacityRegion.LEFT.percent(store.snapshot()))
        store.update(mapOf("publish_metadata_opacity" to "100", "layout_opacity_left_enabled" to false))
        val archive = ConfigArchive.encode(store.snapshot().configuration())
        val replacement = newStore()
        replacement.update(ConfigArchive.decode(archive.toString(Charsets.UTF_8)), replace = true)
        assertEquals(100, LayoutOpacityRegion.LEFT.percent(replacement.snapshot()))
        assertFalse(replacement.snapshot().boolean("layout_opacity_left_enabled"))
        assertFalse(replacement.snapshot().boolean("publish_metadata_enabled"))
    }

    @Test fun layoutPlanCannotCrossDisablePublicationAndPublicationOffKeepsLeft() {
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true,
            "publish_metadata_opacity" to "65", "layout_opacity_left_enabled" to true))
        assertFalse("publish_metadata_enabled" in ConfigSchema.featureSwitches.getValue("LayoutCleanupHook"))
        val plan = HostFeaturePlan(config)
        plan.reject("LayoutCleanupHook")
        assertTrue(plan.apply(config).boolean("publish_metadata_enabled"))
        val rejected = plan.apply(config)
        assertFalse(rejected.boolean("publish_metadata_opacity_required"))
        assertFalse(HostFeaturePlan.enabled("LayoutCleanupHook", rejected))
        assertEquals(65, LayoutOpacityRegion.LEFT.percent(rejected)) // preference is retained, installation is denied
        assertEquals("65", rejected.string("publish_metadata_opacity"))
        val metadataRejected = HostFeaturePlan(config)
        metadataRejected.reject("PublishMetadataHook")
        assertFalse(metadataRejected.apply(config).boolean("publish_metadata_enabled"))
        assertEquals(65, LayoutOpacityRegion.LEFT.percent(metadataRejected.apply(config)))
        assertTrue(metadataRejected.apply(config).boolean("publish_metadata_opacity_required"))
        assertTrue(HostFeaturePlan.enabled("LayoutCleanupHook", metadataRejected.apply(config)))
    }
}
