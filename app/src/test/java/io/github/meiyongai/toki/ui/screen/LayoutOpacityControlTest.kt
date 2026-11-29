package io.github.meiyongai.toki.ui.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.model.LayoutOpacityRegion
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
import java.io.File

/** Operates the REAL existing AlertDialog and actual Compose Slider semantics. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-w400dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LayoutOpacityControlTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var controller: ActivityController<ComponentActivity>
    private lateinit var view: ComposeView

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

    private fun openVideoDialog() {
        scene { LayoutCleanupSection() }
        compose.onNodeWithText(controller.get().getString(R.string.layout_side)).performClick()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(5)
    }

    private fun setPercent(key: String, percent: Int) {
        compose.onNodeWithTag("opacity:$key").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(percent.toFloat())) }
        compose.waitForIdle()
    }

    @Test fun fiveSlidersWriteFourDistinctKeysAndGlobalWithoutCrossRegionMutation() {
        openVideoDialog()
        val values = LayoutOpacityRegion.entries.zip(listOf(21, 43, 65, 87)).toMap()
        val written = mutableMapOf<LayoutOpacityRegion, Int>()
        values.forEach { (region, percent) ->
            setPercent(region.opacityKey, percent)
            written[region] = percent
            compose.runOnIdle {
                val snapshot = ConfigClient.requestedSnapshot()
                LayoutOpacityRegion.entries.forEach { other ->
                    assertEquals(written[other] ?: 100, other.percent(snapshot))
                    assertEquals(other in written, snapshot.boolean(other.opacityEnabledKey))
                }
                assertFalse(snapshot.boolean(LayoutGroup.SIDE.opacityEnabledKey))
            }
        }
        setPercent(LayoutGroup.SIDE.opacityKey, 50)
        compose.runOnIdle {
            val snapshot = ConfigClient.requestedSnapshot()
            values.forEach { (region, percent) ->
                assertEquals(percent, region.percent(snapshot))
                assertEquals(percent / 100f * 0.5f, region.factor(snapshot), 0.001f)
            }
            assertEquals(50, LayoutOpacityRegion.globalPercent(snapshot))
            assertFalse(snapshot.boolean("publish_metadata_enabled"))
        }
        saveDialog("five-sliders-global50-independent21-43-65-87")
    }

    @Test fun zeroAndHundredAffectOnlyOneRegionAndPreserveHostHideSwitches() {
        ConfigClient.replace(controller.get(), mapOf(LayoutElement.LIKE.key to true))
        openVideoDialog()
        LayoutOpacityRegion.entries.forEach { region ->
            for (percent in listOf(0, 100)) {
                setPercent(region.opacityKey, percent)
                compose.runOnIdle {
                    val snapshot = ConfigClient.requestedSnapshot()
                    assertEquals(percent.toString(), snapshot.string(region.opacityKey))
                    assertEquals(percent != 100, snapshot.boolean(region.opacityEnabledKey))
                    LayoutOpacityRegion.entries.filter { it != region }.forEach { assertEquals(100, it.percent(snapshot)) }
                    assertTrue(snapshot.boolean(LayoutElement.LIKE.key))
                }
            }
        }
    }

    @Test fun dialogScrollsToOriginalSwitchAndDoneRemainsFixed() {
        openVideoDialog()
        val context = controller.get()
        val last = LayoutElement.entries.last { it.group == LayoutGroup.SIDE }
        val switches = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
        val count = LayoutElement.entries.count { it.group == LayoutGroup.SIDE }
        switches.assertCountEquals(count)
        switches[count - 1].performScrollTo().performClick()
        compose.runOnIdle { assertTrue(ConfigClient.requestedSnapshot().boolean(last.key)) }
        val done = context.getString(R.string.common_done)
        compose.onNodeWithText(done).assertIsDisplayed()
        saveDialog("video-dialog-scrolled-switches-fixed-done")
        compose.onNodeWithText(done).performClick()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(0)
    }

    @Test fun publicationCardHasNoOpacitySliderButKeepsColorRainbowAndPreview() {
        ConfigClient.replace(controller.get(), mapOf("publish_metadata_enabled" to true,
            "layout_opacity_side" to "50", "layout_opacity_side_enabled" to true,
            "publish_metadata_opacity" to "80", "layout_opacity_left_enabled" to true))
        scene { PublishMetadataCard() }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(0)
        compose.onNodeWithText("Preview (example time)").assertIsDisplayed()
        compose.onNodeWithText("Rainbow text").assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))[1].performClick()
        compose.runOnIdle {
            assertTrue(ConfigClient.requestedSnapshot().boolean("publish_metadata_rainbow"))
            assertEquals(0.4f, LayoutOpacityRegion.LEFT.factor(ConfigClient.requestedSnapshot()), 0.001f)
        }
        compose.onNodeWithText("Timestamp and region color").performClick()
        compose.onNodeWithText("Choose color").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(0)
    }

    private fun saveDialog(name: String) {
        val directory = File("build/reports/tests/opacity-ui")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.runOnIdle {
            val root = Class.forName("android.view.WindowManagerGlobal").getDeclaredMethod("getInstance").apply { isAccessible = true }.invoke(null)
            val roots = root.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(root) as List<*>
            val decor = roots.filterIsInstance<android.view.View>().lastOrNull { it.width > 0 && it.height > 0 }
                ?: controller.get().window.decorView
            Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888).also { decor.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
