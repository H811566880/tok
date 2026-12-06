package io.github.meiyongai.toki.provider

import android.content.Context
import android.content.SharedPreferences
import java.io.ByteArrayInputStream
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Read-only migration of abandoned label settings, not restoration of the cancelled feature. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class CancelledLabelConfigMigrationTest {
    private val retiredKey = "layout_hide_video_label_area"
    private val unknownKey = "layout_hide_video_label_area_typo"

    private fun preferences(): SharedPreferences = RuntimeEnvironment.getApplication()
        .getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE)

    /** Explicitly cover every currently supported key, including disabled switches and strings. */
    private fun supportedConfiguration(): Map<String, Any> {
        val values = linkedMapOf<String, Any>().apply {
            putAll(ConfigSchema.booleanDefaults)
            putAll(mapOf("feed_remove_ads" to true, "feed_remove_live" to false,
                "fixed_speed_enabled" to true, "video_duration_alert_enabled" to true,
                "language_follow_region" to false, "publish_metadata_opacity_required" to true))
            putAll(mapOf("target_region" to "JP", "sim_operator_code" to "44010",
                "sim_operator_name" to "Test Carrier", "custom_language" to "ja-JP",
                "custom_timezone" to "Asia/Tokyo", "custom_latitude" to "35.6",
                "custom_longitude" to "139.7", "fixed_speed_value" to "2.0",
                "speed_expand_list" to "0.5,1,2", "download_video_path" to "Movies/TikTok",
                "download_image_path" to "Pictures/TikTok", "video_duration_alert_threshold" to "3.5",
                "feed_filter_keywords_json" to """{"desc":["中文"],"tag":["猫"],"author":[]}""",
                "video_fit_mode" to "smart", "publish_time_color" to "#112233",
                "publish_location_color" to "#445566", "publish_metadata_opacity" to "65",
                "publish_metadata_locale" to "zh-CN"))
            for (prefix in listOf("feed_filter_views", "feed_filter_likes", "feed_filter_duration")) {
                put("${prefix}_min", "40")
                put("${prefix}_max", "50")
            }
            for (key in ConfigSchema.layoutOpacityKeys - ConfigSchema.booleanDefaults.keys) put(key, "65")
        }
        assertEquals("Fixture must retain every supported setting", ConfigSchema.keys, values.keys)
        assertEquals(values, ConfigArchive.validate(values))
        return values
    }

    private fun seeded(retired: Boolean, published: Boolean = false): SharedPreferences = preferences().also {
        val editor = it.edit()
        supportedConfiguration().forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                else -> throw AssertionError("Unexpected fixture value: $key")
            }
        }
        editor.putBoolean(retiredKey, retired).putLong(ConfigStore.REVISION, 75L)
            .putLong(ConfigStore.IMPORT_REVISION, 43L)
        if (published) editor.putInt(ConfigStore.PROTOCOL, 1)
        assertTrue(editor.commit())
    }

    private fun readOnly(source: SharedPreferences): SharedPreferences = object : SharedPreferences by source {
        override fun edit(): SharedPreferences.Editor = throw AssertionError("Migration reads must not edit preferences")
    }

    private fun assertSnapshot(snapshot: ConfigSnapshot, values: Map<String, Any>,
        revision: Long = 75L, imported: Long = 43L) {
        assertEquals(values, snapshot.configuration())
        assertEquals(revision, snapshot.revision)
        assertEquals(imported, snapshot.importRevision)
        // configuration() alone projects unknown keys out; also check the raw snapshot accessors.
        assertFalse(snapshot.boolean(retiredKey))
        assertNull(snapshot.string(retiredKey))
    }

    private fun stored(values: Map<String, Any>, revision: Long, imported: Long,
        published: Boolean = false): Map<String, Any> = values + mapOf(
        ConfigStore.REVISION to revision, ConfigStore.IMPORT_REVISION to imported) +
        if (published) mapOf(ConfigStore.PROTOCOL to 1) else emptyMap()

    @Test fun localStartupIgnoresRetiredTrueAndPreservesSettingsAndRevisions() {
        // Prepatch attachLocal -> accept -> ConfigArchive.validate throws for this exact stale key.
        val store = ConfigStore({}, { throw AssertionError(it) })
        store.attachLocal(seeded(true))
        assertTrue(store.isReady)
        assertNull(store.syncError)
        assertSnapshot(store.snapshot(), supportedConfiguration())
    }

    @Test fun localStartupIgnoresRetiredFalseAndPreservesSettingsAndRevisions() {
        val store = ConfigStore({}, { throw AssertionError(it) })
        store.attachLocal(seeded(false))
        assertTrue(store.isReady)
        assertNull(store.syncError)
        assertSnapshot(store.snapshot(), supportedConfiguration())
    }

    @Test fun startupReadDoesNotRewriteLocalPreferences() {
        for (retired in listOf(true, false)) {
            val local = seeded(retired)
            val before = local.all.toMap()
            val store = ConfigStore({}, { throw AssertionError(it) })
            store.attachLocal(readOnly(local))
            assertSnapshot(store.snapshot(), supportedConfiguration())
            assertEquals(before, local.all)
            assertEquals(retired, local.getBoolean(retiredKey, !retired))
        }
    }

    @Test fun frameworkPublicationOmitsRetiredKeyAndPreservesSettings() {
        val local = seeded(true)
        val before = local.all.toMap()
        val manager = ConfigStore({}, { throw AssertionError(it) })
        manager.attachLocal(local)
        val remote = preferences()
        assertTrue(remote.edit().putBoolean(retiredKey, true).commit())
        manager.connect { remote }
        assertEquals(stored(supportedConfiguration(), 75L, 43L, published = true), remote.all)
        assertFalse(remote.contains(retiredKey))
        assertEquals(before, local.all)
        assertSnapshot(manager.snapshot(), supportedConfiguration())
    }

    @Test fun hostSnapshotFiltersOldPublishedRetiredKeyWithoutWriting() {
        for (retired in listOf(true, false)) {
            val remote = seeded(retired, published = true)
            val before = remote.all.toMap()
            var notifications = 0
            val host = ConfigStore({ notifications++ }, { throw AssertionError(it) })
            assertTrue(host.attachHost({ readOnly(remote) }, {}))
            assertTrue(host.isReady)
            assertNull(host.syncError)
            assertSnapshot(host.snapshot(), supportedConfiguration())
            host.reloadHost()
            assertSnapshot(host.snapshot(), supportedConfiguration())
            assertEquals(1, notifications)
            assertEquals(before, remote.all)
        }
    }

    @Test fun validUpdateDropsRetiredKeyAndPreservesSettingsAndRevisionSemantics() {
        val local = seeded(true)
        val manager = ConfigStore({}, { throw AssertionError(it) })
        manager.attachLocal(local)
        val remote = preferences()
        manager.connect { remote }
        val expected = supportedConfiguration() + ("feed_remove_ads" to false)
        assertEquals(76L, manager.update(mapOf("feed_remove_ads" to false)))
        assertSnapshot(manager.snapshot(), expected, 76L, 43L)
        assertEquals(stored(expected, 76L, 43L), local.all)
        assertEquals(stored(expected, 76L, 43L, published = true), remote.all)
        assertFalse(local.contains(retiredKey))
        assertFalse(remote.contains(retiredKey))
        assertEquals(77L, manager.update(expected, replace = true))
        assertSnapshot(manager.snapshot(), expected, 77L, 77L)
        assertEquals(stored(expected, 77L, 77L), local.all)
        assertEquals(stored(expected, 77L, 77L, published = true), remote.all)
        assertEquals(78L, manager.update(emptyMap()))
        assertSnapshot(manager.snapshot(), expected, 78L, 77L)
        assertEquals(stored(expected, 78L, 77L), local.all)
        assertEquals(stored(expected, 78L, 77L, published = true), remote.all)
    }

    @Test fun otherUnknownKeysStillRejectWithoutRewritingPreferences() {
        val local = seeded(true)
        assertTrue(local.edit().putBoolean(unknownKey, true).commit())
        val localBefore = local.all.toMap()
        val rejected = ConfigStore({}, { throw AssertionError(it) })
        val failure = assertThrows(IllegalArgumentException::class.java) { rejected.attachLocal(local) }
        assertEquals("不支持的配置项：$unknownKey", failure.message)
        assertFalse(rejected.isReady)
        assertEquals(localBefore, local.all)

        val remote = seeded(false, published = true)
        assertTrue(remote.edit().putBoolean(unknownKey, false).commit())
        val remoteBefore = remote.all.toMap()
        val errors = mutableListOf<Exception>()
        val host = ConfigStore({}, errors::add)
        assertFalse(host.attachHost({ readOnly(remote) }, {}))
        assertFalse(host.isReady)
        assertEquals(1, errors.size)
        assertTrue(errors.single() is IllegalArgumentException)
        assertEquals("不支持的配置项：$unknownKey", errors.single().message)
        assertEquals(remoteBefore, remote.all)

        val validLocal = seeded(true)
        val manager = ConfigStore({}, { throw AssertionError(it) })
        manager.attachLocal(validLocal)
        val before = validLocal.all.toMap()
        assertThrows(IllegalArgumentException::class.java) {
            manager.update(mapOf("feed_remove_ads" to false, unknownKey to true))
        }
        assertEquals(before, validLocal.all)
        assertSnapshot(manager.snapshot(), supportedConfiguration())
    }

    @Test fun strictArchiveAndImportRejectRetiredKeyWithoutRestoringSchemaOrDefault() {
        assertFalse(retiredKey in ConfigSchema.keys)
        assertFalse(retiredKey in ConfigSchema.booleanDefaults)
        assertFalse(retiredKey in ConfigSchema.featureSwitches.values.flatten())
        assertThrows(NoSuchElementException::class.java) { ConfigSchema.booleanDefault(retiredKey) }
        val local = seeded(true)
        val manager = ConfigStore({}, { throw AssertionError(it) })
        manager.attachLocal(local)
        val remote = preferences()
        manager.connect { remote }
        val localBefore = local.all.toMap()
        val remoteBefore = remote.all.toMap()
        for (retired in listOf(true, false)) {
            val values = supportedConfiguration() + (retiredKey to retired)
            val document = """{"format":"toki-config","version":1,"values":{"$retiredKey":$retired}}"""
            assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(values) }
            assertThrows(IllegalArgumentException::class.java) { ConfigArchive.validate(values) }
            assertThrows(IllegalArgumentException::class.java) { ConfigArchive.encode(values) }
            assertThrows(IllegalArgumentException::class.java) { ConfigArchive.decode(document) }
            assertThrows(IllegalArgumentException::class.java) {
                manager.update(ConfigArchive.read(ByteArrayInputStream(document.toByteArray(Charsets.UTF_8))), replace = true)
            }
            assertThrows(IllegalArgumentException::class.java) { manager.update(values, replace = true) }
            assertThrows(IllegalArgumentException::class.java) { manager.update(mapOf(retiredKey to retired)) }
            assertEquals(localBefore, local.all)
            assertEquals(remoteBefore, remote.all)
            assertSnapshot(manager.snapshot(), supportedConfiguration())
        }
        assertThrows(IllegalArgumentException::class.java) { manager.update(mapOf(retiredKey to null)) }
        assertEquals(localBefore, local.all)
        assertEquals(remoteBefore, remote.all)
        assertSnapshot(manager.snapshot(), supportedConfiguration())
    }
}
