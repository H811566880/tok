package io.github.meiyongai.toki.ui.screen

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.provider.ConfigClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], qualifiers = "en-w400dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class VideoLabelAreaControlTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var controller: ActivityController<ComponentActivity>
    private lateinit var view: ComposeView
    private val hideKey = "layout_hide_video_label_area"
    private val hideLabel get() = controller.get().getString(R.string.zzzz_video_label_area)

    @Before fun createHost() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        view = ComposeView(controller.get())
        controller.get().setContentView(view)
        ConfigClient.replace(controller.get(), emptyMap())
    }

    @After fun destroyHost() {
        compose.runOnUiThread { view.disposeComposition() }
        controller.pause().stop().destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun scene(content: @androidx.compose.runtime.Composable () -> Unit) {
        view.setContent { MaterialTheme { Surface { content() } } }
        compose.waitForIdle()
    }

    private fun openGroup(group: LayoutGroup) {
        scene { LayoutCleanupSection() }
        compose.onNodeWithText(controller.get().getString(group.title)).performClick()
        compose.waitForIdle()
    }

    private fun hideSwitch(): SemanticsNodeInteraction {
        val switches = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
        switches.assertCountEquals(LayoutElement.entries.count { it.group == LayoutGroup.SIDE } + 1)
        return switches[0]
    }

    private fun closeDialog() {
        compose.onNodeWithText(controller.get().getString(R.string.common_done)).performClick()
        compose.waitForIdle()
    }

    private fun setSidePercent(percent: Int) {
        compose.onNodeWithTag("opacity:${LayoutGroup.SIDE.opacityKey}").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) {
                assertTrue("slider must accept $percent", it(percent.toFloat()))
            }
        compose.waitForIdle()
    }

    @Test fun videoLabelSwitchIsShownOnlyInSideDialog() {
        openGroup(LayoutGroup.TOP)
        compose.onNodeWithText(hideLabel).assertDoesNotExist()
        closeDialog()

        openGroup(LayoutGroup.BOTTOM)
        compose.onNodeWithText(hideLabel).assertDoesNotExist()
        closeDialog()

        openGroup(LayoutGroup.SIDE)
        compose.onNodeWithText(hideLabel).assertExists().assertIsDisplayed()
        compose.onNodeWithTag("opacity:${LayoutGroup.SIDE.opacityKey}").assertExists()
    }

    @Test fun clickingNewSwitchChangesOnlyItsKeyAndSurvivesCloseAndReopen() {
        val context = controller.get()
        val original = mapOf<String, Any>(LayoutElement.LIKE.key to true,
            LayoutGroup.SIDE.opacityKey to "37", LayoutGroup.SIDE.opacityEnabledKey to true)
        ConfigClient.replace(context, original)
        openGroup(LayoutGroup.SIDE)
        assertFalse(ConfigClient.requestedSnapshot().boolean(hideKey))
        hideSwitch().performClick()
        compose.waitForIdle()
        assertTrue(ConfigClient.requestedSnapshot().boolean(hideKey))
        assertEquals(original + (hideKey to true), ConfigClient.requestedSnapshot().configuration())

        closeDialog()
        openGroup(LayoutGroup.SIDE)
        hideSwitch().assertIsOn()
        assertTrue(ConfigClient.requestedSnapshot().boolean(hideKey))
        assertEquals(original + (hideKey to true), ConfigClient.requestedSnapshot().configuration())

        hideSwitch().performClick()
        compose.waitForIdle()
        assertFalse(ConfigClient.requestedSnapshot().boolean(hideKey))
        assertEquals(original + (hideKey to false), ConfigClient.requestedSnapshot().configuration())
        closeDialog()
    }

    @Test fun sideOpacityAtZeroAndHundredNeverChangesNewSwitchEitherDirection() {
        val context = controller.get()
        for (hidden in listOf(false, true)) {
            ConfigClient.replace(context, mapOf(hideKey to hidden))
            openGroup(LayoutGroup.SIDE)
            for (percent in listOf(0, 100)) {
                setSidePercent(percent)
                val expected = mapOf<String, Any>(
                    LayoutGroup.SIDE.opacityKey to percent.toString(),
                    LayoutGroup.SIDE.opacityEnabledKey to (percent != 100),
                    hideKey to hidden
                )
                assertEquals(expected, ConfigClient.requestedSnapshot().configuration())
                assertEquals(hidden, ConfigClient.requestedSnapshot().boolean(hideKey))
                if (hidden) hideSwitch().assertIsOn()
                else hideSwitch().assertIsOff()

                val beforeClick = ConfigClient.requestedSnapshot().configuration()
                hideSwitch().performClick()
                compose.waitForIdle()
                val toggled = !hidden
                assertEquals(toggled, ConfigClient.requestedSnapshot().boolean(hideKey))
                assertEquals(beforeClick + (hideKey to toggled), ConfigClient.requestedSnapshot().configuration())
                if (toggled) hideSwitch().assertIsOn()
                else hideSwitch().assertIsOff()

                hideSwitch().performClick()
                compose.waitForIdle()
                assertEquals(expected, ConfigClient.requestedSnapshot().configuration())
                assertEquals(hidden, ConfigClient.requestedSnapshot().boolean(hideKey))
            }
            closeDialog()
        }
    }

    @Test fun newSwitchFollowsSideOpacitySliderAndPrecedesOriginalSwitches() {
        openGroup(LayoutGroup.SIDE)
        val originalNode = compose.onNodeWithText(controller.get().getString(LayoutElement.AVATAR.title))
        originalNode.performScrollTo()
        val sliderBounds = compose.onNodeWithTag("opacity:${LayoutGroup.SIDE.opacityKey}").fetchSemanticsNode().boundsInRoot
        val switchBounds = compose.onNodeWithText(hideLabel).fetchSemanticsNode().boundsInRoot
        val originalBounds = originalNode.fetchSemanticsNode().boundsInRoot
        assertTrue("opacity slider should precede new switch", sliderBounds.top < switchBounds.top)
        assertTrue("new switch should precede original SIDE switches", switchBounds.top < originalBounds.top)
    }
}
