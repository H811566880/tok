package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.util.Properties
import org.junit.Assert.*
import org.junit.Test

class HostFeaturePlanTest {
    /** 无参数。显示模式在当前会话冻结，旧配置保留居中模式。返回 Unit。Callers: JUnit。 */
    @Test fun videoFitModeRequiresRestartAndDoesNotEnableLayoutAlone() {
        val plan = HostFeaturePlan(config("immersive_full_screen" to true))
        val smart = config("immersive_full_screen" to true, "video_fit_mode" to "smart")
        assertTrue(plan.requiresRestart("ImmersiveFullScreenHook", smart))
        assertEquals("center", plan.apply(smart).string("video_fit_mode", "center"))
        assertTrue(HostFeaturePlan(config("video_fit_mode" to "smart")).features.isEmpty())
        assertEquals("smart", HostFeaturePlan(smart).apply(smart).string("video_fit_mode"))
        assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("video_fit_mode" to "stretch")) }
    }
    /** 后台音频实验缓存只能通过重启更改。无参数，无返回。Callers: JUnit。 */
    @Test fun backgroundAudioFreezesExperimentUntilRestart() {
        val plan = HostFeaturePlan(config("background_audio_unlock" to true))
        assertEquals(setOf(HostSymbol.BACKGROUND_AUDIO), plan.symbols)
        val disabled = config("background_audio_unlock" to false)
        assertTrue(plan.requiresRestart("BackgroundAudioHook", disabled))
        assertTrue(plan.apply(disabled).boolean("background_audio_unlock"))
    }
    @Test fun effectTagCleanupIncludesTheVerifiedFeedCellRoot() {
        val plan = HostFeaturePlan(config("layout_hide_effect_tags" to true), HostSymbols.HOST_4823_IDENTITY)
        assertTrue("LayoutCleanupHook" in plan.features)
        assertTrue("effect tags may live outside the genre-tag Assem; scan is still cell-local",
            HostSymbol.VIDEO_CELL in plan.symbols)
    }
    /** 字幕菜单依赖菜单契约与原生启用门控，失败时停用入口解锁。无参数，无返回。Callers: JUnit。 */
    @Test fun captionMenuRequiresAclAndEnableGate() {
        val requested = config("video_translate_enabled" to true)
        val plan = HostFeaturePlan(requested)
        assertEquals(setOf(HostSymbol.MENU_CAPTION_ACL, HostSymbol.CAPTION_CONSUMER, HostSymbol.TRANSLATION_REVERSE), plan.symbols)
        plan.reject("VideoTranslateHook")
        assertFalse(plan.apply(requested).boolean("video_translate_enabled"))
        assertTrue(HostFeaturePlan(config("video_translate_enabled" to false)).symbols.isEmpty())
    }
    @Test fun downloadRepairRequiresVerifiedSymbolsButPathOnlyDoesNot() {
        val repair = HostFeaturePlan(config("download_force_no_watermark" to true))
        assertTrue(repair.requiresScan)
        assertEquals(setOf(HostSymbol.DOWNLOAD_SOURCE), repair.symbols)
        val pathOnly = HostFeaturePlan(config("download_path_enabled" to true))
        assertFalse(pathOnly.requiresScan)
        assertEquals(setOf("DownloadHook"), pathOnly.directHostFeatures)
        val requested = config("download_path_enabled" to true, "download_force_no_watermark" to true)
        assertTrue(pathOnly.requiresRestart("DownloadHook", requested))
        assertFalse(pathOnly.apply(requested).boolean("download_force_no_watermark"))
    }

    private fun config(vararg values: Pair<String, Any>, revision: Long = 1) = ConfigSnapshot(mapOf(*values), revision)

    @Test fun platformAndDirectFeaturesNeverRequireDexAdaptation() {
        for (feature in HostFeaturePlan.platform + HostFeaturePlan.directHost) {
            val key = ConfigSchema.featureSwitches.getValue(feature).first()
            val identity = if (feature in HostFeaturePlan.directHost) HostSymbols.HOST_4823_IDENTITY else null
            val plan = HostFeaturePlan(config(key to true), identity)
            assertEquals(feature, setOf(feature), plan.features)
            assertFalse(feature, plan.requiresScan)
        }
    }

    @Test fun interactionCountsRequireAnExplicitlySupportedHostIdentity() {
        val requested = config("interaction_counts_enabled" to true)
        val unknown = HostFeaturePlan(requested, "09b9f60e2f49303676f97605a03c987a77bf525ae943023ba74841df12994cca")
        assertFalse("InteractionCountHook" in unknown.features)
        assertFalse("InteractionCountHook" in unknown.directHostFeatures)
        val supported = HostFeaturePlan(requested, HostSymbols.HOST_4823_IDENTITY)
        assertTrue("InteractionCountHook" in supported.directHostFeatures)
    }

    @Test fun verified4833DmTranslationIsEnabledWhileUnverifiedFeaturesStayDisabled() {
        val requested = config(
            "interaction_counts_enabled" to true,
            "publish_metadata_enabled" to true,
            "layout_hide_effect_tags" to true,
            "auto_scroll_unlock" to true,
            "comment_translate_enabled" to true,
            "video_translate_enabled" to true,
            "dm_translate_enabled" to true,
        )
        val plan = HostFeaturePlan(requested, HostSymbols.HOST_4833_IDENTITY)
        assertTrue(setOf(
            "InteractionCountHook", "PublishMetadataHook", "LayoutCleanupHook", "AutoScrollHook",
            "CommentTranslateHook", "VideoTranslateHook"
        ).intersect(plan.features).isEmpty())
        assertTrue("verified DM translation feature must not be blanket-disabled", "DmTranslateHook" in plan.features)
        assertTrue(plan.symbols.containsAll(setOf(
            HostSymbol.DM_TRANSLATE, HostSymbol.DM_AUTO_TRANSLATE,
            HostSymbol.DM_TRANSLATE_BIND, HostSymbol.DM_SELF_CHECK
        )))
        val effective = plan.apply(requested)
        assertFalse(effective.boolean("interaction_counts_enabled"))
        assertFalse(effective.boolean("publish_metadata_enabled"))
        assertFalse(effective.boolean("layout_hide_effect_tags"))
        assertFalse(effective.boolean("auto_scroll_unlock"))
        assertFalse(effective.boolean("comment_translate_enabled"))
        assertFalse(effective.boolean("video_translate_enabled"))
        assertTrue(effective.boolean("dm_translate_enabled"))
    }

    @Test fun unknownHostRejectsHooksWithVersionSpecificContracts() {
        val unknown = HostFeaturePlan(config(
            "publish_metadata_enabled" to true,
            "layout_hide_effect_tags" to true,
            "auto_scroll_unlock" to true,
        ), "09b9f60e2f49303676f97605a03c987a77bf525ae943023ba74841df12994cca")
        assertTrue(unknown.features.isEmpty())
        assertTrue(unknown.symbols.isEmpty())
    }

    @Test fun cleanOwnsProgressEvenWhenProgressPreservationIsOff() {
        val plan = HostFeaturePlan(config("clean_mode_on_play" to true))
        assertEquals(setOf("ProgressBarHook", "AutoCleanModeHook"), plan.features)
        assertTrue(plan.symbols.containsAll(setOf(HostSymbol.SEEK_BAR, HostSymbol.SEEK_CONTROLLER, HostSymbol.VIDEO_CELL, HostSymbol.PLAY_BUTTON)))
        assertFalse(plan.symbols.contains(HostSymbol.PLAYER_CONTROLLER))
        assertFalse(plan.symbols.contains(HostSymbol.SPEED_OPTIONS))
        assertTrue(HostFeaturePlan(config("clean_mode_show_progress_bar" to true)).features.isEmpty())
    }

    @Test fun lateCleanAndImmersiveRequestsCannotPartiallyActivateExistingHooks() {
        val progress = HostFeaturePlan(config("always_show_progress_bar" to true))
        val requested = config("always_show_progress_bar" to true, "clean_mode_on_play" to true,
            "clean_mode_show_progress_bar" to true, revision = 2)
        assertFalse(progress.apply(requested).boolean("clean_mode_on_play"))
        assertFalse(progress.apply(requested).boolean("clean_mode_show_progress_bar"))
        assertTrue(progress.requiresRestart("AutoCleanModeHook", requested))
        val clean = HostFeaturePlan(config("clean_mode_on_play" to true))
        val immersive = config("clean_mode_on_play" to true, "immersive_full_screen" to true)
        assertFalse(clean.apply(immersive).boolean("immersive_full_screen"))
        assertTrue(clean.requiresRestart("ImmersiveFullScreenHook", immersive))
    }

    @Test fun startupSettingsKeepAppliedStateAndReportRestartOnlyForRelevantFields() {
        val plan = HostFeaturePlan(config("language_spoof_enabled" to true, "custom_language" to "ja", revision = 3))
        val disabled = config("language_spoof_enabled" to false, "custom_language" to "en", revision = 4)
        assertTrue(plan.apply(disabled).boolean("language_spoof_enabled"))
        assertEquals("ja", plan.apply(disabled).string("custom_language"))
        assertTrue(plan.requiresRestart("LocaleHook", disabled))
        assertEquals(3L, plan.appliedRevision("LocaleHook", disabled))
        val unrelated = config("language_spoof_enabled" to true, "custom_language" to "ja", "feed_remove_live" to true, revision = 5)
        assertFalse(plan.requiresRestart("LocaleHook", unrelated))
    }

    @Test fun installedLiveFeaturesCanDisableAndReenableWithinTheirSession() {
        val plan = HostFeaturePlan(config("feed_remove_ads" to true, "clean_mode_on_play" to true))
        val disabled = config("feed_remove_ads" to false, "clean_mode_on_play" to false)
        assertFalse(plan.apply(disabled).boolean("feed_remove_ads"))
        assertFalse(plan.apply(disabled).boolean("clean_mode_on_play"))
        assertFalse(plan.requiresRestart("FeedFilterHook", disabled))
        assertTrue(plan.apply(config("feed_remove_live" to true)).boolean("feed_remove_live"))
    }

    @Test fun fixedSpeedAndMenuHaveSeparateSymbolContracts() {
        val fixed = HostFeaturePlan(config("fixed_speed_enabled" to true))
        assertEquals(setOf(HostSymbol.PLAYER_CONTROLLER, HostSymbol.PLAYER_MANAGER, HostSymbol.SPEED_MANAGER), fixed.symbols)
        assertFalse(fixed.apply(config("fixed_speed_enabled" to true, "speed_expand_enabled" to true)).boolean("speed_expand_enabled"))
        val menu = HostFeaturePlan(config("speed_expand_enabled" to true))
        assertFalse(menu.symbols.contains(HostSymbol.PLAYER_CONTROLLER))
        assertEquals(setOf(HostSymbol.SPEED_OPTIONS), menu.symbols)
    }

    @Test fun speedMemoryCannotClaimAnImportFromOutsideItsStartupSession() {
        val original = ConfigSnapshot(mapOf("fixed_speed_enabled" to true), revision = 3L, importRevision = 2L)
        val imported = ConfigSnapshot(mapOf("fixed_speed_enabled" to true), revision = 4L, importRevision = 4L)
        val plan = HostFeaturePlan(original)
        assertEquals(2L, plan.apply(imported).importRevision)
        assertTrue(plan.requiresRestart("PlaybackSpeedHook", imported))
        assertTrue(plan.requiresRestart("SpeedOptions", imported))
        assertEquals(3L, plan.appliedRevision("PlaybackSpeedHook", imported))
    }

    @Test fun unavailableStartupHasNoInstallationOrLateActivation() {
        val plan = HostFeaturePlan(null)
        assertTrue(plan.features.isEmpty())
        val later = config("sim_spoof_enabled" to true)
        assertFalse(plan.apply(later).boolean("sim_spoof_enabled"))
        assertTrue(plan.requiresRestart("SimHook", later))
    }

    @Test fun failedInstallationRemovesItsEffectiveScopeAndDependentCleanState() {
        val requested = config("clean_mode_on_play" to true, "always_show_progress_bar" to true)
        val cleanFailed = HostFeaturePlan(requested)
        cleanFailed.reject("AutoCleanModeHook")
        assertFalse(cleanFailed.apply(requested).boolean("clean_mode_on_play"))
        assertTrue(cleanFailed.apply(requested).boolean("always_show_progress_bar"))
        val progressFailed = HostFeaturePlan(requested)
        progressFailed.reject("ProgressBarHook")
        assertFalse(progressFailed.apply(requested).boolean("clean_mode_on_play"))
        assertFalse(progressFailed.apply(requested).boolean("always_show_progress_bar"))
    }

    @Test fun selectedRulesExcludeUnrelatedSymbolsAndCoverageIsExplicit() {
        val rules = javaClass.getResourceAsStream("/toki-host-rules.tsv")!!.bufferedReader().use { it.readText() }
        val targets = setOf(HostSymbol.COMMENT_TRANSLATION, HostSymbol.MENU_CAPTION_ACL)
        val selected = HostSymbols.selectRules(rules, targets)
        assertEquals(targets.map { it.name }.toSet(), selected.lineSequence().filter { it.isNotBlank() }.map { it.substringBefore('\t') }.toSet())
        assertThrows(IllegalStateException::class.java) { HostSymbols.selectRules(selected, setOf(HostSymbol.VIDEO_CELL)) }
        assertThrows(IllegalStateException::class.java) { HostSymbols.coverage(Properties()) }
        assertEquals(targets, HostSymbols.coverage(Properties().apply {
            setProperty("cache.symbols", targets.joinToString(",") { it.name })
        }))
    }

    @Test fun completedFailureIsCachedButMissingResultsRequireScanning() {
        val stored = Properties().apply {
            setProperty("cache.symbols", HostSymbol.COMMENT_TRANSLATION.name)
            setProperty("error.${HostSymbol.COMMENT_TRANSLATION.name}", "候选数量=0")
        }
        val coverage = HostSymbols.coverage(stored)
        assertTrue(HostSymbols.cacheComplete(stored, coverage, setOf(HostSymbol.COMMENT_TRANSLATION)))
        stored.remove("error.${HostSymbol.COMMENT_TRANSLATION.name}")
        assertFalse(HostSymbols.cacheComplete(stored, coverage, setOf(HostSymbol.COMMENT_TRANSLATION)))
        stored.setProperty(HostSymbol.COMMENT_TRANSLATION.name, "com.example.Resolved")
        assertTrue(HostSymbols.cacheComplete(stored, coverage, setOf(HostSymbol.COMMENT_TRANSLATION)))
        assertFalse(HostSymbols.cacheComplete(stored, coverage, setOf(HostSymbol.VIDEO_CELL)))
        stored.setProperty("error.${HostSymbol.COMMENT_TRANSLATION.name}", "候选数量=0")
        assertFalse(HostSymbols.cacheComplete(stored, coverage, setOf(HostSymbol.COMMENT_TRANSLATION)))
    }

    @Test fun packagedRulesHaveFiveColumnsUniqueContractsAndEveryLogicalSymbol() {
        val rows = javaClass.getResourceAsStream("/toki-host-rules.tsv")!!.bufferedReader().use { reader ->
            reader.readLines().filter { it.isNotBlank() && !it.startsWith('#') }.map { it.split('\t') }
        }
        assertTrue(rows.isNotEmpty())
        assertTrue(rows.all { it.size == 5 && it.none(String::isEmpty) })
        assertEquals(rows.size, rows.distinct().size)
        assertEquals(HostSymbol.entries.map { it.name }.toSet(), rows.map { it[0] }.toSet())
        val digest = Regex("[0-9a-f]{64}")
        assertTrue(rows.all { row ->
            if (row[1] == "method-v1") {
                HostMethodRule.parse(row.toTypedArray())
                true
            } else if (row[1] == "speed-v1") {
                row[0] in setOf("PLAYER_CONTROLLER", "PLAYER_MANAGER", "SPEED_MANAGER", "SPEED_OPTIONS") &&
                    row.drop(2) == listOf("relations", "-", "-")
            } else if (row[1] == "comment-v1") {
                row[0] == "COMMENT_COPY" && row.drop(2) == listOf("relations", "-", "-")
            } else (1..3).all { digest.matches(row[it]) }
        })
    }
}
