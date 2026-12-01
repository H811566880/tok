package io.github.meiyongai.toki.ui.screen

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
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
    private val context get() = RuntimeEnvironment.getApplication<android.app.Application>()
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

    @Before fun createHost() {
        resetConfig()
        context.getSharedPreferences(ConfigStore.LOCAL_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        view = ComposeView(controller.get())
        controller.get().setContentView(view)
        view.setContent {
            CompositionLocalProvider(LocalContext provides context) {
                MaterialTheme { StreakSettingsCard() }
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
        compose.onNode(isToggleable()).assertIsOff()
        compose.onNodeWithText(context.getString(R.string.feature_streak)).assertExists()
        compose.onNodeWithText(context.getString(R.string.feature_streak_summary)).assertExists()
        compose.runOnIdle {
            assertFalse(ConfigClient.getBoolean("streak_enabled"))
            assertFalse(ConfigClient.snapshot().hasEnabledFeatures())
            assertFalse(context.getSharedPreferences(ConfigStore.LOCAL_NAME, Context.MODE_PRIVATE).contains("streak_enabled"))
        }
    }

    @Test fun realSwitchPersistsBothDirectionsAndExternalImportRefreshesIt() {
        compose.onNode(isToggleable()).performClick()
        compose.onNode(isToggleable()).assertIsOn()
        compose.runOnIdle {
            assertTrue(ConfigClient.getBoolean("streak_enabled"))
            assertFalse(ConfigClient.getBoolean("dm_translate_enabled"))
        }
        compose.onNode(isToggleable()).performClick()
        compose.onNode(isToggleable()).assertIsOff()
        compose.runOnIdle {
            assertFalse(ConfigClient.getBoolean("streak_enabled"))
            ConfigClient.replace(context, mapOf("streak_enabled" to true))
        }
        compose.onNode(isToggleable()).assertIsOn()
        compose.runOnIdle { ConfigClient.replace(context, emptyMap()) }
        compose.onNode(isToggleable()).assertIsOff()
    }

    @Test fun compositionDisposalReleasesItsConfigurationSubscription() {
        compose.runOnIdle {
            assertEquals(1, (field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).size)
            view.disposeComposition()
            assertTrue((field(ConfigClient::class.java, "stateListeners").get(null) as Collection<*>).isEmpty())
        }
    }
}
