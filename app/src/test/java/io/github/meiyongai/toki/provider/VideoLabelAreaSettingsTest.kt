package io.github.meiyongai.toki.provider

import android.content.Context
import io.github.meiyongai.toki.hook.HostFeaturePlan
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import io.github.meiyongai.toki.ui.screen.HookStatusCatalog
import io.github.meiyongai.toki.ui.screen.HookProcessReport
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

/** Settings-only contracts; no claim about unimplemented host view hiding. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class VideoLabelAreaSettingsTest {
    private val key = "layout_hide_video_label_area"

    private fun newStore(): ConfigStore = ConfigStore({}, { throw AssertionError(it) }).also {
        it.attachLocal(RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE))
    }

    @Test fun defaultsOffThroughExistingFeatureSwitchListWithoutNewElementOrOpacityKey() {
        assertEquals(false, ConfigSchema.booleanDefaults.getValue(key))
        assertFalse(ConfigSchema.booleanDefault(key))
        assertFalse(ConfigSnapshot(emptyMap()).boolean(key))
        assertFalse(newStore().snapshot().boolean(key))
        assertTrue(ConfigSchema.validate(emptyMap()).isEmpty())
        assertFalse(ConfigSnapshot(emptyMap()).hasEnabledFeatures())
        assertEquals(setOf("LayoutCleanupHook"), ConfigSchema.featureSwitches.filterValues { key in it }.keys)
        assertFalse(key in ConfigSchema.layoutOpacityKeys)
        assertFalse(LayoutElement.entries.any { it.key == key })
        assertEquals("layout_hide_tags", LayoutElement.TAGS.key)
        assertEquals(LayoutOpacityRegion.RIGHT, LayoutElement.TAGS.opacityRegion)
        assertEquals(LayoutElement.entries.map { it.key } + LayoutGroup.entries.map { it.opacityEnabledKey } +
            listOf("publish_metadata_opacity_required", key), ConfigSchema.featureSwitches.getValue("LayoutCleanupHook"))
    }

    @Test fun strictBooleanRejectsOtherTypesWithoutMutatingInputOrStore() {
        val store = newStore()
        for (value in listOf(false, true)) {
            val input = mutableMapOf<String, Any>(key to value)
            assertEquals(input, ConfigSchema.validate(input))
            assertEquals(mapOf(key to value), input)
            store.update(input, replace = true)
            assertEquals(value, store.snapshot().boolean(key))
        }
        val before = store.snapshot().configuration()
        val revision = store.snapshot().revision
        for (value in listOf<Any>("true", "false", "0", "100", 0, 1, 1L, 1.0)) {
            val input = mutableMapOf<String, Any>(key to value)
            assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(input) }
            assertThrows(IllegalArgumentException::class.java) { ConfigArchive.encode(input) }
            assertThrows(IllegalArgumentException::class.java) { store.update(input) }
            assertEquals(mapOf(key to value), input)
            assertEquals(before, store.snapshot().configuration())
            assertEquals(revision, store.snapshot().revision)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfigSchema.validate(mapOf("layout_hide_video_label_area_typo" to true))
        }
    }

    @Test fun archiveRoundtripPreservesBothBooleanStatesWithoutOpacityOrMetadataProjection() {
        for (hidden in listOf(false, true)) for (percent in listOf("0", "100")) {
            val values = mapOf<String, Any>(key to hidden, LayoutGroup.SIDE.opacityKey to percent,
                LayoutGroup.SIDE.opacityEnabledKey to (percent != "100"), "publish_metadata_opacity" to percent,
                "publish_metadata_enabled" to false, LayoutElement.TAGS.key to true)
            val before = values.toMap()
            val decoded = ConfigArchive.decode(ConfigArchive.encode(values).toString(Charsets.UTF_8))
            assertEquals(ConfigSchema.validate(values), decoded)
            assertEquals(before, values)
            assertEquals(hidden, ConfigSnapshot(decoded).boolean(key))
            assertEquals(percent, decoded[LayoutGroup.SIDE.opacityKey])
            assertEquals(percent, decoded["publish_metadata_opacity"])
            assertEquals(false, decoded["publish_metadata_enabled"])
        }
        for (hidden in listOf(false, true)) {
            val values = mapOf<String, Any>(key to hidden)
            assertEquals(values, ConfigArchive.decode(ConfigArchive.encode(values).toString(Charsets.UTF_8)))
        }
    }

    @Test fun existingFeatureOwnsInstallationAndCatalogRetainsExactly23UserRows() {
        val snapshot = ConfigSnapshot(mapOf(key to true))
        assertTrue(snapshot.hasEnabledFeatures())
        assertTrue(HostFeaturePlan.enabled("LayoutCleanupHook", snapshot))
        assertFalse(HostFeaturePlan.enabled("PublishMetadataHook", snapshot))
        val labelPlan = HostFeaturePlan(snapshot)
        val originalPlan = HostFeaturePlan(ConfigSnapshot(mapOf(LayoutElement.LIKE.key to true)))
        assertEquals(setOf("LayoutCleanupHook"), labelPlan.features)
        assertEquals(originalPlan.features, labelPlan.features)
        assertEquals(originalPlan.symbols, labelPlan.symbols)
        assertEquals(originalPlan.platformFeatures, labelPlan.platformFeatures)
        assertEquals(originalPlan.directHostFeatures, labelPlan.directHostFeatures)
        assertEquals(originalPlan.adaptedFeatures, labelPlan.adaptedFeatures)
        assertEquals(originalPlan.requiresScan, labelPlan.requiresScan)
        val ids = HookStatusCatalog.features.map { it.id }
        assertEquals(23, ids.size)
        assertEquals(23, ids.toSet().size)
        assertEquals(ConfigSchema.featureSwitches.keys - "SpeedOptions", ids.toSet())
        assertEquals(23, HookProcessReport("com.zhiliaoapp.musically", 1L, emptyMap()).features.size)
        assertEquals(1, ids.count { it == "LayoutCleanupHook" })
    }

    @Test fun existingHostPlanMasksRejectedAndLateRequestsButHotTogglesInstalledLayout() {
        val startup = ConfigSnapshot(mapOf(LayoutElement.LIKE.key to true, "publish_metadata_enabled" to true))
        val installed = HostFeaturePlan(startup)
        for (hidden in listOf(true, false, true)) {
            val request = ConfigSnapshot(startup.configuration() + (key to hidden), 2L)
            assertEquals(hidden, installed.apply(request).boolean(key))
            assertTrue(installed.apply(request).boolean("publish_metadata_enabled"))
            assertFalse(installed.requiresRestart("LayoutCleanupHook", request))
        }
        val request = ConfigSnapshot(startup.configuration() + (key to true), 3L)
        installed.reject("LayoutCleanupHook")
        assertFalse(installed.apply(request).boolean(key))
        assertTrue(installed.apply(request).boolean("publish_metadata_enabled"))
        val absent = HostFeaturePlan(ConfigSnapshot(emptyMap()))
        assertFalse(absent.apply(request).boolean(key))
        assertTrue(absent.requiresRestart("LayoutCleanupHook", request))
        val metadataRejected = HostFeaturePlan(request)
        metadataRejected.reject("PublishMetadataHook")
        assertTrue(metadataRejected.apply(request).boolean(key))
        assertFalse(metadataRejected.apply(request).boolean("publish_metadata_enabled"))
    }

    @Test fun realStoreKeepsHideIndependentAtZeroAndHundredForEveryOpacityRegion() {
        for (percent in listOf("0", "100")) for (metadata in listOf(false, true)) {
            val store = newStore()
            val initial = buildMap<String, Any> {
                LayoutOpacityRegion.entries.forEach {
                    put(it.opacityKey, percent); put(it.opacityEnabledKey, percent != "100")
                }
                put(LayoutGroup.SIDE.opacityKey, percent)
                put(LayoutGroup.SIDE.opacityEnabledKey, percent != "100")
                put("publish_metadata_enabled", metadata)
                put(LayoutElement.TAGS.key, true); put(LayoutElement.LIKE.key, true)
            }
            store.update(initial, replace = true)
            assertFalse(store.snapshot().boolean(key))
            val before = store.snapshot().configuration()
            val factors = LayoutOpacityRegion.entries.associateWith { it.factor(store.snapshot()) }
            for (hidden in listOf(true, false, true)) {
                store.update(mapOf(key to hidden))
                assertEquals(before + (key to hidden), store.snapshot().configuration())
                factors.forEach { (region, factor) -> assertEquals(factor, region.factor(store.snapshot()), 0f) }
            }
            for (hidden in listOf(false, true)) {
                store.update(mapOf(key to hidden))
                for (changed in listOf("0", "100")) {
                    store.update(mapOf(LayoutGroup.SIDE.opacityKey to changed,
                        LayoutGroup.SIDE.opacityEnabledKey to (changed != "100"),
                        "publish_metadata_opacity" to changed,
                        "publish_metadata_opacity_required" to (changed != "100"),
                        "publish_metadata_enabled" to !metadata))
                    assertEquals(hidden, store.snapshot().boolean(key))
                    assertTrue(store.snapshot().boolean(LayoutElement.TAGS.key))
                }
            }
        }
    }

    @Test fun savedBooleanReloadsAndImportsThenRemovalRestoresDefaultWithoutLinkedWrites() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE)
        val store = ConfigStore({}, { throw AssertionError(it) }).also { it.attachLocal(prefs) }
        val initial = mapOf<String, Any>(LayoutGroup.SIDE.opacityKey to "100",
            LayoutGroup.SIDE.opacityEnabledKey to false, "publish_metadata_enabled" to false)
        store.update(initial, replace = true)
        store.update(mapOf(key to true))
        val reloaded = ConfigStore({}, { throw AssertionError(it) }).also { it.attachLocal(prefs) }
        assertEquals(initial + (key to true), reloaded.snapshot().configuration())
        val imported = newStore()
        imported.update(ConfigArchive.decode(ConfigArchive.encode(reloaded.snapshot().configuration()).toString(Charsets.UTF_8)), replace = true)
        assertEquals(reloaded.snapshot().configuration(), imported.snapshot().configuration())
        imported.update(mapOf(key to null))
        assertEquals(initial, imported.snapshot().configuration())
        assertFalse(imported.snapshot().boolean(key))
        assertFalse(imported.snapshot().hasEnabledFeatures())
    }
}
