package io.github.meiyongai.toki.ui.screen

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigArchive
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import io.github.meiyongai.toki.provider.StreakSettingsBridge
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Real Compose switch + ConfigClient storage: no replacement UI model or send runtime. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class StreakSettingsCardTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var controller: ActivityController<ComponentActivity>
    private lateinit var view: ComposeView
    private val context get() = RuntimeEnvironment.getApplication()
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun resetConfig() {
        (field(ConfigClient::class.java, "main").get(null) as Handler).removeCallbacksAndMessages(null)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        val store = field(ConfigClient::class.java, "store").get(null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
    }

    private val backend = PickerClient()

    @Before fun createHost() {
        resetConfig()
        context.getSharedPreferences(ConfigStore.LOCAL_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        view = ComposeView(controller.get())
        controller.get().setContentView(view)
        view.setContent {
            CompositionLocalProvider(LocalContext provides context) {
                MaterialTheme { StreakSettingsCard(backend) }
            }
        }
        compose.waitForIdle()
    }

    @After fun destroyHost() {
        compose.runOnUiThread { view.disposeComposition() }
        controller.pause().stop().destroy()
        shadowOf(Looper.getMainLooper()).idle()
        resetConfig()
    }

    @Test fun defaultOffCompositionDoesNotWriteConfigurationOrEnableOtherFeatures() {
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.onNodeWithText(context.getString(R.string.feature_streak)).assertExists()
        compose.onNodeWithText(context.getString(R.string.streak_settings_rule)).assertExists()
        compose.onNodeWithText(context.getString(R.string.feature_streak_summary)).assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(ConfigClient.getBoolean("streak_enabled"))
            assertFalse(ConfigClient.snapshot().hasEnabledFeatures())
            assertFalse(context.getSharedPreferences(ConfigStore.LOCAL_NAME, Context.MODE_PRIVATE).contains("streak_enabled"))
        }
    }

    @Test fun realSwitchPersistsBothDirectionsAndExternalImportRefreshesIt() {
        compose.onNodeWithTag("streak-master-switch").performClick()
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.runOnIdle {
            assertTrue(ConfigClient.getBoolean("streak_enabled"))
            assertFalse(ConfigClient.getBoolean("dm_translate_enabled"))
        }
        compose.onNodeWithTag("streak-master-switch").performClick()
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.runOnIdle {
            assertFalse(ConfigClient.getBoolean("streak_enabled"))
            ConfigClient.replace(context, mapOf("streak_enabled" to true))
        }
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.runOnIdle { ConfigClient.replace(context, emptyMap()) }
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
    }

    @Test fun compositionDisposalReleasesItsConfigurationSubscription() {
        compose.runOnIdle {
            assertEquals(1, (field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).size)
            view.disposeComposition()
            assertTrue((field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).isEmpty())
        }
    }
    private class PickerClient : StreakSettingsBridge.Client {
        var queries = 0; var selects = 0; var clears = 0; var selected: String? = null
        var response = "ok"
        var hold = false
        var showLabel = true
        var emptyFavorites = false
        var tokenAvailable = true
        var mutationResponse = "ok"
        var late: Continuation<StreakSettingsBridge.Result>? = null
        private fun value() = StreakSettingsBridge.Result(response, "token-$queries".takeIf { tokenAvailable }, selected,
            selected?.takeIf { showLabel }?.let { "Favorite label" },
            if (emptyFavorites) emptyList() else listOf(StreakSettingsBridge.Favorite("1:77", if (showLabel) "Favorite label" else "1:77")))
        override suspend fun query(context: Context): StreakSettingsBridge.Result {
            queries++
            if (hold) return suspendCancellableCoroutine { late = it }
            return value()
        }
        override suspend fun select(context: Context, token: String, id: String): StreakSettingsBridge.Result {
            selects++; if (mutationResponse == "ok") selected = id
            return StreakSettingsBridge.Result(mutationResponse)
        }
        override suspend fun clear(context: Context, token: String): StreakSettingsBridge.Result {
            clears++; if (mutationResponse == "ok") selected = null
            return StreakSettingsBridge.Result(mutationResponse)
        }
    }
    private fun enable() {
        compose.runOnIdle { ConfigClient.replace(context, mapOf("streak_enabled" to true)) }
        compose.waitForIdle() // Enabling now performs its one automatic read before the next user action.
    }

    @Test fun actualComposeEntrySelectsCurrentThenClearsAndRequeriesWithoutSendSurface() {
        enable()
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithText("Favorite label").performClick()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertExists()
        compose.runOnIdle { assertEquals(1, backend.selects); assertEquals("1:77", backend.selected) }
        compose.onNodeWithTag("streak-picker-clear").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithTag("streak-picker-clear").performClick()
        compose.onNodeWithTag("streak-picker-open").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.streak_picker_choose)).assertExists()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, backend.clears); assertTrue(backend.queries >= 4); assertNull(backend.selected) }
    }
    @Test fun actualComposeCancelNeverMutatesAndMarksSavedFavorite() {
        enable(); backend.selected = "1:77"
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithText(context.getString(R.string.streak_picker_selected)).assertExists()
        compose.onNodeWithText(context.getString(R.string.streak_picker_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears); assertEquals("1:77", backend.selected) }
    }
    @Test fun hostUnavailableShowsRestartAndLoginRatherThanEmptyFavorites() {
        backend.response = "host_not_running"
        enable()
        compose.onNodeWithTag("streak-picker-error").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.streak_picker_restart)).assertExists()
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithTag("streak-picker-refresh").assertIsEnabled()
        compose.onNodeWithText(context.getString(R.string.streak_picker_empty)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }
    @Test fun disposedComposeIgnoresLateReplyAndNeverStartsMutation() {
        enable(); backend.hold = true
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.runOnIdle { assertNotNull(backend.late); view.disposeComposition() }
        compose.runOnUiThread { backend.late!!.resume(StreakSettingsBridge.Result("ok", "late", "1:77", "Late preset")) }
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }
    @Test fun disabledConfigInvalidatesInFlightQueryAndLateResultCannotRestoreCurrentPreset() {
        enable(); backend.hold = true
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.runOnIdle { ConfigClient.replace(context, emptyMap()) }
        compose.runOnUiThread { backend.late!!.resume(StreakSettingsBridge.Result("ok", "old", "1:77", "Late preset")) }
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Late preset")).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun visibleButtonDefaultNeverEnablesMasterOrWritesASetting() {
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.onNodeWithTag("streak-button-switch").assertIsOn()
        compose.onNodeWithTag("streak-picker-open").assertIsNotEnabled()
        compose.runOnIdle {
            assertTrue(ConfigClient.getBoolean("streak_button_enabled"))
            assertFalse(ConfigClient.getBoolean("streak_enabled"))
            assertFalse(ConfigClient.snapshot().hasEnabledFeatures())
            assertFalse(ConfigSchema.featureSwitches.values.flatten().contains("streak_button_enabled"))
            assertFalse(context.getSharedPreferences(ConfigStore.LOCAL_NAME, Context.MODE_PRIVATE).contains("streak_button_enabled"))
            assertEquals(0, backend.selects); assertEquals(0, backend.clears)
        }
    }
    @Test fun buttonSwitchPersistsWithoutChangingMasterOrMutatingPreset() {
        val queries = backend.queries
        compose.onNodeWithTag("streak-button-switch").performClick().assertIsOff()
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.runOnIdle {
            assertFalse(ConfigClient.getBoolean("streak_button_enabled"))
            assertFalse(context.getSharedPreferences(ConfigStore.LOCAL_NAME, Context.MODE_PRIVATE).getBoolean("streak_button_enabled", true))
            assertFalse(ConfigClient.snapshot().hasEnabledFeatures())
        }
        compose.onNodeWithTag("streak-button-switch").performClick().assertIsOn()
        compose.onNodeWithTag("streak-master-switch").performClick().assertIsOn()
        compose.onNodeWithTag("streak-button-switch").performClick().assertIsOff()
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.runOnIdle {
            assertTrue(ConfigClient.getBoolean("streak_enabled")); assertFalse(ConfigClient.getBoolean("streak_button_enabled"))
            assertEquals(queries + 1, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears)
        }
    }
    @Test fun importedButtonOptionUpdatesIndependentlyAndOmissionRestoresDefault() {
        compose.runOnIdle { ConfigClient.replace(context, mapOf("streak_button_enabled" to false)) }
        compose.onNodeWithTag("streak-button-switch").assertIsOff()
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.runOnIdle { ConfigClient.replace(context, mapOf("streak_enabled" to true, "streak_button_enabled" to false)) }
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.onNodeWithTag("streak-button-switch").assertIsOff()
        compose.runOnIdle { ConfigClient.replace(context, mapOf("streak_enabled" to true)) }
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.onNodeWithTag("streak-button-switch").assertIsOn()
        compose.runOnIdle { ConfigClient.replace(context, emptyMap()) }
        compose.onNodeWithTag("streak-master-switch").assertIsOff()
        compose.onNodeWithTag("streak-button-switch").assertIsOn()
    }
    @Test fun buttonOptionArchiveRoundTripAndTypeChecksCannotEnableMaster() {
        for (visible in listOf(false, true)) {
            val values = mapOf<String, Any>("streak_button_enabled" to visible)
            val decoded = ConfigArchive.decode(ConfigArchive.encode(values).toString(Charsets.UTF_8))
            assertEquals(values, decoded); assertFalse(ConfigSnapshot(decoded).hasEnabledFeatures())
            compose.runOnIdle { ConfigClient.replace(context, decoded) }
            if (visible) compose.onNodeWithTag("streak-button-switch").assertIsOn()
            else compose.onNodeWithTag("streak-button-switch").assertIsOff()
            compose.onNodeWithTag("streak-master-switch").assertIsOff()
        }
        for (bad in listOf<Any>("true", 1, "false")) {
            try { ConfigSchema.validate(mapOf("streak_button_enabled" to bad)); fail("non-boolean button option") }
            catch (_: IllegalArgumentException) { }
        }
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }
    @Test fun buttonOptionChangeRejectsLatePickerResultWithoutStartingMutation() {
        enable(); backend.hold = true
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.runOnIdle { assertNotNull(backend.late) }
        compose.onNodeWithTag("streak-button-switch").performClick().assertIsOff()
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.runOnUiThread { backend.late!!.resume(StreakSettingsBridge.Result("ok", "old", "1:77", "Late preset")) }
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Late preset")).assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun nativeOptionsCardShowsAllThreeControlsAndKeepsPickerUsableWhenButtonHidden() {
        backend.selected = "1:77"; enable()
        compose.onNodeWithTag("streak-picker-open").assertIsEnabled().assertIsDisplayed()
        compose.onNodeWithTag("streak-master-switch").assertIsOn().assertIsDisplayed()
        compose.onNodeWithTag("streak-button-switch").assertIsOn().assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertIsDisplayed()
        captureOptions("button-on.png")
        compose.onNodeWithTag("streak-button-switch").performClick().assertIsOff()
        compose.onNodeWithTag("streak-master-switch").assertIsOn()
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithText(context.getString(R.string.streak_picker_selected)).assertExists()
        compose.onNodeWithText(context.getString(R.string.streak_picker_cancel)).performClick()
        captureOptions("button-off.png")
        compose.runOnIdle { assertEquals("1:77", backend.selected); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }
    @Test fun compactCardHasExactlyThreeControlsOnePresetAndNoTechnicalClutter() {
        backend.selected = "1:77"; enable()
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
        compose.onNodeWithTag("streak-master-switch").assertIsOn().assertIsDisplayed()
        compose.onNodeWithTag("streak-picker-open").assertIsEnabled().assertIsDisplayed()
        compose.onNodeWithTag("streak-button-switch").assertIsOn().assertIsDisplayed()
        compose.onAllNodesWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertCountEquals(1)
        compose.onAllNodesWithText(context.getString(R.string.streak_settings_rule)).assertCountEquals(1)
        compose.onNodeWithTag("streak-picker-status").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.streak_picker_status_saved)).assertIsDisplayed()
        compose.onNodeWithTag("streak-picker-refresh").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-clear").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_picker_scope)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_button_summary)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.feature_streak_summary)).assertDoesNotExist()
        compose.onNodeWithText("1:77", substring = true).assertDoesNotExist()
        captureOptions("simple-ui-88494-ready.png")
        compose.runOnIdle { assertEquals(1, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun disabledSimpleCardKeepsOnlyThreeControlsAndDoesNotContactHost() {
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
        compose.onNodeWithTag("streak-picker-open").assertIsNotEnabled()
        compose.onNodeWithTag("streak-picker-status").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.streak_picker_disabled)).assertIsDisplayed()
        compose.onNodeWithTag("streak-picker-error").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-refresh").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-clear").assertDoesNotExist()
        captureOptions("simple-ui-88494-disabled.png")
        compose.runOnIdle { assertEquals(0, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun missingLabelsNeverExposeIdsOnCardOrInStickerChooser() {
        backend.selected = "1:77"; backend.showLabel = false; enable()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current,
            context.getString(R.string.streak_picker_saved))).assertIsDisplayed()
        compose.onNodeWithText("1:77", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithText(context.getString(R.string.streak_picker_sticker_number, 1)).assertIsDisplayed()
        compose.onNodeWithText("1:77", substring = true).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_picker_scope)).assertExists()
        compose.onNodeWithTag("streak-picker-item-0").performClick()
        compose.onNodeWithText("1:77", substring = true).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, backend.selects); assertEquals(0, backend.clears); assertEquals("1:77", backend.selected) }
    }

    @Test fun returningFromTikTokQueriesExactlyOnceWithoutPollingOrPresetMutation() {
        enable()
        val initial = backend.queries
        compose.runOnUiThread { controller.pause().stop() }
        compose.runOnIdle { assertEquals(initial, backend.queries) }
        backend.selected = "1:77"
        compose.runOnUiThread { controller.start().resume().visible() }
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(60_000)
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(initial + 1, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
        compose.onNodeWithTag("streak-button-switch").performClick()
        compose.runOnIdle { assertEquals(initial + 1, backend.queries) }
    }

    @Test fun timeoutKeepsHonestStatusAndRetryIsOnlyInsideChooser() {
        backend.response = "timeout"; enable()
        compose.onNodeWithText(context.getString(R.string.streak_picker_restart)).assertIsDisplayed()
        compose.onNodeWithTag("streak-picker-error").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.streak_picker_status_saved)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_picker_empty)).assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-refresh").assertDoesNotExist()
        captureOptions("simple-ui-88494-unavailable.png")
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithTag("streak-picker-dialog-error").assertIsDisplayed()
        backend.response = "ok"; backend.selected = "1:77"
        compose.onNodeWithTag("streak-picker-refresh").performClick()
        compose.onNodeWithTag("streak-picker-dialog-error").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_picker_cancel)).performClick()
        compose.onNodeWithTag("streak-picker-error").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_picker_status_saved)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(3, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun unavailableFavoritesStayErrorsAndNeverBecomeAnEmptyOrReadyState() {
        val cases = listOf(
            "account_changed" to R.string.streak_picker_account,
            "config_unavailable" to R.string.streak_picker_config,
            "favorites_unavailable" to R.string.streak_picker_favorites_error,
            "storage_unavailable" to R.string.streak_picker_storage_error,
            "selection_unknown" to R.string.streak_picker_unknown,
            "busy" to R.string.streak_picker_busy,
            "unavailable" to R.string.streak_picker_error
        )
        for ((code, message) in cases) {
            backend.response = code
            enable()
            compose.onNodeWithTag("streak-picker-open").performClick()
            compose.onNodeWithTag("streak-picker-dialog-error").assertIsDisplayed().assertTextEquals(context.getString(message))
            compose.onNodeWithText(context.getString(R.string.streak_picker_empty)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.streak_picker_status_saved)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.streak_picker_cancel)).performClick()
            compose.onNodeWithTag("streak-picker-error").assertIsDisplayed()
            compose.onNodeWithText(context.getString(message)).assertIsDisplayed()
        }
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun noFavoritesGivesOneActionableStatusWithoutPermanentRefresh() {
        backend.emptyFavorites = true; enable()
        compose.onNodeWithText(context.getString(R.string.streak_picker_empty)).assertIsDisplayed()
        compose.onNodeWithTag("streak-picker-refresh").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-error").assertDoesNotExist()
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
        captureOptions("simple-ui-88494-empty.png")
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun chooserWithoutTokenCannotSelectOrClearAndCancelNeverMutates() {
        backend.selected = "1:77"; backend.tokenAvailable = false; enable()
        compose.onNodeWithTag("streak-picker-clear").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithTag("streak-picker-item-0").assertIsNotEnabled()
        compose.onNodeWithTag("streak-picker-clear").assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.streak_picker_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears); assertEquals("1:77", backend.selected) }
    }

    @Test fun unknownClearResultRequiresReadOnlyRecheckAndNeverRetriesMutation() {
        backend.selected = "1:77"; enable()
        compose.onNodeWithTag("streak-picker-open").performClick()
        backend.mutationResponse = "selection_unknown"
        compose.onNodeWithTag("streak-picker-clear").performClick()
        compose.onNodeWithTag("streak-picker-dialog-error").assertIsDisplayed()
            .assertTextEquals(context.getString(R.string.streak_picker_unknown))
        compose.onNodeWithTag("streak-picker-item-0").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-refresh").performClick()
        compose.onNodeWithText(context.getString(R.string.streak_picker_selected)).assertExists()
        compose.onNodeWithText(context.getString(R.string.streak_picker_cancel)).performClick()
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(1, backend.clears); assertEquals("1:77", backend.selected) }
    }

    @Test fun pausedChooserRejectsLateReplyAndResumesWithSingleFreshRead() {
        enable(); backend.hold = true
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.runOnIdle { assertNotNull(backend.late) }
        val pending = backend.late!!
        val before = backend.queries
        compose.runOnUiThread { controller.pause().stop() }
        backend.hold = false
        compose.runOnUiThread { controller.start().resume().visible() }
        compose.runOnUiThread { pending.resume(StreakSettingsBridge.Result("ok", "old", "1:77", "Late preset")) }
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Late preset")).assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-open").assertIsEnabled()
        compose.onNodeWithTag("streak-picker-item-0").assertDoesNotExist()
        compose.runOnIdle { assertEquals(before + 1, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test fun connectionNotReadyStatusTapRechecksWithoutAssumingLogoutOrSending() {
        backend.response = "account_unavailable"; enable()
        compose.onNodeWithTag("streak-picker-error").assertIsDisplayed()
            .assertTextEquals(context.getString(R.string.streak_picker_account))
        compose.onNodeWithTag("streak-picker-refresh").assertDoesNotExist()
        backend.response = "ok"; backend.selected = "1:77"
        compose.onNodeWithTag("streak-picker-error").performClick()
        compose.onNodeWithTag("streak-picker-error").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertIsDisplayed()
        compose.runOnIdle { assertEquals(2, backend.queries); assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h1000dp-mdpi")
    fun simplifiedChineseCardRendersThreeControlsAndHonestConnectionState() {
        backend.selected = "1:77"; enable()
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
        compose.onNodeWithText(context.getString(R.string.streak_settings_rule)).assertIsDisplayed()
        compose.onNodeWithText("1:77", substring = true).assertDoesNotExist()
        captureOptions("simple-ui-88494-zh-ready.png")
        backend.response = "account_unavailable"
        compose.runOnUiThread { controller.pause().stop(); controller.start().resume().visible() }
        compose.onNodeWithTag("streak-picker-error").assertIsDisplayed()
            .assertTextEquals(context.getString(R.string.streak_picker_account))
        compose.onNodeWithText(context.getString(R.string.streak_picker_status_saved)).assertDoesNotExist()
        captureOptions("simple-ui-88494-zh-connection.png")
        compose.runOnIdle { assertEquals(0, backend.selects); assertEquals(0, backend.clears) }
    }

    private fun captureOptions(name: String) {
        compose.waitForIdle()
        compose.runOnUiThread {
            assertTrue("real Compose card must be visible and measured", view.width > 0 && view.height > 0 && view.isShown)
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                view.draw(android.graphics.Canvas(bitmap))
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                assertTrue("native screenshot must contain real rendered controls", pixels.toSet().size > 16)
                val file = java.io.File("build/reports/tests/streak-options-88490", name)
                file.parentFile!!.mkdirs()
                file.outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
                assertTrue(file.length() > 1024)
            } finally { bitmap.recycle() }
        }
    }

    private fun assertLoadingErrorAndRecovery88523() {
        assertNotEquals(context.getString(R.string.streak_picker_favorite_changed), context.getString(R.string.streak_picker_favorites_error))
        backend.response = "favorites_unavailable"; enable()
        compose.onNodeWithTag("streak-picker-error").assertTextEquals(context.getString(R.string.streak_picker_favorites_error))
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithTag("streak-picker-dialog-error").assertTextEquals(context.getString(R.string.streak_picker_favorites_error))
        compose.onNodeWithText(context.getString(R.string.streak_picker_favorite_changed)).assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-item-0").assertDoesNotExist()
        captureOptions("picker-88523-loading.png")
        backend.response = "ok"
        compose.onNodeWithTag("streak-picker-refresh").performClick()
        compose.onNodeWithTag("streak-picker-dialog-error").assertDoesNotExist()
        compose.onNodeWithTag("streak-picker-item-0").assertIsDisplayed().performClick()
        compose.onNodeWithText(context.getString(R.string.streak_picker_current, "Favorite label")).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, backend.selects); assertEquals(0, backend.clears) }
        backend.mutationResponse = "favorite_unavailable"
        compose.onNodeWithTag("streak-picker-open").performClick()
        compose.onNodeWithTag("streak-picker-item-0").performClick()
        compose.onNodeWithTag("streak-picker-dialog-error").assertTextEquals(context.getString(R.string.streak_picker_favorite_changed))
        compose.runOnIdle { assertEquals(2, backend.selects); assertEquals(0, backend.clears) }
    }
    @Test fun loadingErrorIsDistinctAndReadyReplyStillAllowsSelection88523() {
        assertLoadingErrorAndRecovery88523()
    }
    @Test
    @Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h1000dp-mdpi")
    fun chineseLoadingErrorDoesNotClaimFavoritesChanged88523() {
        assertLoadingErrorAndRecovery88523()
    }

}
