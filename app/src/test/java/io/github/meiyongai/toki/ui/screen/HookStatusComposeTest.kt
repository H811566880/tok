package io.github.meiyongai.toki.ui.screen

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import io.github.meiyongai.toki.R
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.android.controller.ActivityController

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HookStatusComposeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var controller: ActivityController<ComponentActivity>
    private lateinit var view: ComposeView
    private val phase = mutableStateOf("NO_SELECTION")
    @Before fun setup() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        view = ComposeView(controller.get())
        controller.get().setContentView(view)
        view.setContent {
            MaterialTheme {
                val report = HookFeatureReport(true, "已注册", 5, appliedEnabled = true, detail = phase.value)
                HookStatusContent(listOf(HookProcessReport("com.zhiliaoapp.musically", 1000,
                    mapOf("StreakInboxHook" to report))), null)
            }
        }
        compose.waitForIdle()
    }
    @After fun cleanup() {
        compose.runOnUiThread { view.disposeComposition() }
        controller.pause().stop().destroy()
    }
    @Test fun actualMonitoringRowShowsLocalizedPhaseInsteadOfRawDetail88488() {
        fun visible(resource: Int) {
            val text = controller.get().getString(resource)
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        visible(R.string.streak_status_no_selection)
        compose.runOnIdle { phase.value = "READY" }
        visible(R.string.streak_status_ready)
        compose.runOnIdle { phase.value = "private-account-and-sticker" }
        visible(R.string.streak_status_waiting_inbox)
        compose.onNodeWithText("private-account-and-sticker").assertDoesNotExist()
        compose.runOnIdle { phase.value = "STORAGE_UNAVAILABLE" }
        visible(R.string.streak_status_storage_unavailable)
    }
}
