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
import androidx.compose.ui.test.assert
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
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(1)
    }

    private fun setPercent(key: String, percent: Int) {
        compose.onNodeWithTag("opacity:$key").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(percent.toFloat())) }
        compose.waitForIdle()
    }

    @Test fun fiveSlidersWriteFourDistinctKeysAndGlobalWithoutCrossRegionMutation() {
        openVideoDialog()
        setPercent(LayoutGroup.SIDE.opacityKey, 50)
        compose.runOnIdle {
            val snapshot = ConfigClient.requestedSnapshot()
            assertEquals(50, LayoutOpacityRegion.globalPercent(snapshot))
            LayoutOpacityRegion.entries.forEach { assertEquals(100, it.percent(snapshot)) }
            assertFalse(snapshot.boolean("publish_metadata_enabled"))
            assertFalse(snapshot.configuration().containsKey("layout_opacity_right"))
            assertFalse(snapshot.configuration().containsKey("publish_metadata_opacity"))
        }
        saveDialog("video-global-only")
    }

    @Test fun zeroAndHundredAffectOnlyOneRegionAndPreserveHostHideSwitches() {
        ConfigClient.replace(controller.get(), mapOf(LayoutElement.LIKE.key to true,
            "publish_metadata_opacity" to "38", "layout_opacity_left_enabled" to false,
            "layout_opacity_right" to "0", "layout_opacity_right_enabled" to true))
        openVideoDialog()
        for (percent in listOf(0, 100)) {
            setPercent(LayoutGroup.SIDE.opacityKey, percent)
            compose.runOnIdle {
                val snapshot = ConfigClient.requestedSnapshot()
                assertEquals(percent.toString(), snapshot.string(LayoutGroup.SIDE.opacityKey))
                assertEquals(percent != 100, snapshot.boolean(LayoutGroup.SIDE.opacityEnabledKey))
                assertEquals(38, LayoutOpacityRegion.LEFT.percent(snapshot))
                assertEquals(0.38f, LayoutOpacityRegion.LEFT.factor(snapshot), 0.001f)
                assertEquals(percent / 100f, LayoutOpacityRegion.RIGHT.factor(snapshot), 0.001f)
                assertEquals(100, LayoutOpacityRegion.RIGHT.percent(snapshot))
                assertTrue(snapshot.boolean(LayoutElement.LIKE.key))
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
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(1)
        compose.onNodeWithText("Preview (example time)").assertIsDisplayed()
        compose.onNodeWithText("Rainbow text").assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))[1].performClick()
        compose.runOnIdle {
            assertTrue(ConfigClient.requestedSnapshot().boolean("publish_metadata_rainbow"))
            assertEquals(0.8f, LayoutOpacityRegion.LEFT.factor(ConfigClient.requestedSnapshot()), 0.001f)
        }
        val before = ConfigClient.requestedSnapshot().configuration()
        for (percent in listOf(38, 0, 100)) {
            compose.onNodeWithTag("opacity:publish_metadata_opacity")
                .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(percent.toFloat())) }
            compose.waitForIdle()
            compose.runOnIdle {
                val snapshot = ConfigClient.requestedSnapshot()
                assertEquals(before + mapOf("publish_metadata_opacity" to percent.toString(),
                    "publish_metadata_opacity_required" to (percent != 100)), snapshot.configuration())
                assertEquals(percent / 100f, LayoutOpacityRegion.LEFT.factor(snapshot), 0.001f)
                assertEquals(0.5f, LayoutOpacityRegion.RIGHT.factor(snapshot), 0.001f)
            }
            compose.onNodeWithTag("publish-metadata-preview").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Preview opacity: $percent%")))
        }
        compose.runOnIdle { ConfigClient.putLayoutOpacity(controller.get(), LayoutGroup.SIDE, 0) }
        compose.waitForIdle()
        compose.onNodeWithTag("publish-metadata-preview").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Preview opacity: 100%")))
        compose.onNodeWithText("Module timestamp and region color").performClick()
        compose.onNodeWithText("Choose color").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(1)
    }

    @Test fun englishCardExplainsNicknameAndExcludesNativeGrayTime() {
        ConfigClient.replace(controller.get(), mapOf("publish_metadata_enabled" to true,
            "publish_metadata_opacity" to "38", "layout_opacity_side_enabled" to true,
            "layout_opacity_side" to "0"))
        scene { PublishMetadataCard() }
        compose.onNodeWithText("Text opacity").assertExists()
        compose.onNodeWithText("38%").assertExists()
        compose.onNodeWithText("Module timestamp and region color").assertExists()
        compose.onNodeWithText("Native time and side buttons", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Details").performClick()
        compose.onNodeWithText("Native time and side buttons", substring = true).assertExists()
        compose.onNodeWithText("Flags keep their original colors.", substring = true).assertExists()
        compose.onNodeWithTag("publish-metadata-preview").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Preview opacity: 38%")))
    }

    @Test
    @Config(qualifiers = "zh-rCN-w400dp-h900dp-mdpi")
    fun chineseCardExplainsNicknameAndExcludesNativeGrayTime() {
        ConfigClient.replace(controller.get(), mapOf("publish_metadata_enabled" to true,
            "publish_metadata_opacity" to "38", "layout_opacity_side_enabled" to true,
            "layout_opacity_side" to "0"))
        scene { PublishMetadataCard() }
        compose.onNodeWithText("文字透明度").assertExists()
        compose.onNodeWithText("38%").assertExists()
        compose.onNodeWithText("时间与地区颜色").assertExists()
        compose.onNodeWithText("原生时间和右侧按钮", substring = true).assertDoesNotExist()
        compose.onNodeWithText("说明").performClick()
        compose.onNodeWithText("国旗保留原色", substring = true).assertExists()
        compose.onNodeWithText("收起").performClick()
        compose.onNodeWithText("原生时间和右侧按钮", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("publish-metadata-preview").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Preview opacity: 38%")))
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
    @Test fun restoredCardSliderAndPreviewIgnoreRetiredGatesAndReactToImport() {
        ConfigClient.replace(controller.get(), mapOf("publish_metadata_enabled" to true,
            "publish_metadata_opacity" to "80", "layout_opacity_left_enabled" to false,
            "layout_opacity_side" to "50", "layout_opacity_side_enabled" to true,
            "layout_opacity_right" to "0", "layout_opacity_right_enabled" to true))
        scene { PublishMetadataCard() }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(1)
        compose.onNodeWithText("Nickname, description and module timestamp/region opacity: 80%").assertIsDisplayed()
        compose.onNodeWithTag("opacity:publish_metadata_opacity")
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(38f)) }
        compose.waitForIdle()
        compose.onNodeWithText("Nickname, description and module timestamp/region opacity: 38%").assertIsDisplayed()
        compose.onNodeWithTag("publish-metadata-preview").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Preview opacity: 38%")))
        compose.runOnIdle {
            assertEquals("38", ConfigClient.requestedSnapshot().string("publish_metadata_opacity"))
            assertFalse(ConfigClient.requestedSnapshot().boolean("layout_opacity_left_enabled"))
            ConfigClient.replace(controller.get(), mapOf("publish_metadata_enabled" to true,
                "publish_metadata_opacity" to "62", "layout_opacity_left_enabled" to false))
        }
        compose.waitForIdle()
        compose.onNodeWithText("Nickname, description and module timestamp/region opacity: 62%").assertIsDisplayed()
        compose.onNodeWithTag("publish-metadata-preview").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Preview opacity: 62%")))
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))[0].performClick()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertCountEquals(0)
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))[0].performClick()
        compose.onNodeWithText("Nickname, description and module timestamp/region opacity: 62%").assertIsDisplayed()
    }

}
