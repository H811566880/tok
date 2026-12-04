package io.github.meiyongai.toki.provider

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.hook.HostFeaturePlan
import io.github.meiyongai.toki.hook.ImmersiveFullScreenHook
import io.github.meiyongai.toki.ui.screen.VideoDisplayCard
import io.github.meiyongai.toki.util.AppLanguage
import io.github.meiyongai.toki.util.LocaleHelper
import org.junit.After
import org.junit.Assert.*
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
import java.util.UUID
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import kotlin.math.ceil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ImmersiveNavigationSettingsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val key = "hide_immersive_navigation_bar"
    private val master = "immersive_full_screen"
    private var controller: ActivityController<ComponentActivity>? = null
    private var view: ComposeView? = null
    private fun store() = ConfigStore({}, { throw AssertionError(it) }).also {
        it.attachLocal(RuntimeEnvironment.getApplication().getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE))
    }
    @Test fun newOptionDefaultsOffAndCannotInstallImmersiveByItself() {
        assertEquals(key, ImmersiveFullScreenHook.KEY_HIDE_NAVIGATION_BAR)
        assertFalse(ConfigSchema.booleanDefault(key))
        assertFalse(ConfigSnapshot(emptyMap()).boolean(key))
        assertEquals(listOf(master), ConfigSchema.featureSwitches.getValue("ImmersiveFullScreenHook"))
        val alone = ConfigSnapshot(mapOf(key to true))
        assertFalse(alone.hasEnabledFeatures())
        assertTrue(HostFeaturePlan(alone).features.isEmpty())
        assertFalse(HostFeaturePlan.enabled("ImmersiveFullScreenHook", alone))
    }
    @Test fun schemaAcceptsOnlyBooleanAndNeverMutatesInput() {
        for (value in listOf(true, false)) {
            val input = mutableMapOf<String, Any>(key to value, master to false)
            assertEquals(input, ConfigSchema.validate(input))
            assertEquals(mapOf(key to value, master to false), input)
        }
        for (value in listOf<Any>("true", "false", 1, 0, 1.0)) {
            val input = mapOf(key to value, master to true)
            assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(input) }
            assertEquals(value, input[key])
        }
        assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("hide_immersive_nav_typo" to true)) }
    }
    @Test fun archiveRoundtripKeepsSubordinateIndependentFromMasterAndStatusBar() {
        for (enabled in listOf(false, true)) for (hidden in listOf(false, true)) {
            val input = mapOf<String, Any>(key to hidden, master to enabled, "video_fit_mode" to "smart",
                "status_bar_hidden" to false, "publish_metadata_enabled" to true)
            val decoded = ConfigArchive.decode(ConfigArchive.encode(input).toString(Charsets.UTF_8))
            assertEquals(input, decoded)
            assertEquals(hidden, ConfigSnapshot(decoded).boolean(key))
            assertEquals(enabled, ConfigSnapshot(decoded).boolean(master))
            assertFalse(ConfigSnapshot(decoded).boolean("status_bar_hidden"))
        }
    }
    @Test fun actualStoreTogglesPersistWithoutChangingAnyOtherFeature() {
        val store = store()
        val initial = mapOf<String, Any>(master to true, "video_fit_mode" to "smart", "status_bar_hidden" to true,
            "publish_metadata_enabled" to true, "interaction_counts_enabled" to true)
        store.update(initial, replace = true)
        assertFalse(store.snapshot().boolean(key))
        for (value in listOf(true, false, true)) {
            store.update(mapOf(key to value))
            assertEquals(initial + (key to value), store.snapshot().configuration())
        }
        store.update(mapOf(master to false))
        assertTrue(store.snapshot().boolean(key))
        assertFalse(store.snapshot().boolean(master))
        val before = store.snapshot().configuration()
        assertThrows(IllegalArgumentException::class.java) { store.update(mapOf(key to "true")) }
        assertEquals(before, store.snapshot().configuration())
    }
    @Test fun fullImportAndReloadDoNotTurnOnMasterOrLosePreference() {
        val source = store()
        source.update(mapOf(key to true, master to false, "video_fit_mode" to "center"), replace = true)
        val replacement = store()
        replacement.update(ConfigArchive.decode(ConfigArchive.encode(source.snapshot().configuration()).toString(Charsets.UTF_8)), replace = true)
        assertTrue(replacement.snapshot().boolean(key))
        assertFalse(replacement.snapshot().hasEnabledFeatures())
        replacement.update(emptyMap(), replace = true)
        assertFalse(replacement.snapshot().boolean(key))
        assertFalse(replacement.snapshot().hasEnabledFeatures())
    }
    @Test fun installedImmersiveCanHotToggleSubordinateWithoutRestartOrStatusInterference() {
        val initial = ConfigSnapshot(mapOf(master to true, key to false, "video_fit_mode" to "smart", "status_bar_hidden" to true))
        val plan = HostFeaturePlan(initial)
        val request = ConfigSnapshot(initial.configuration() + (key to true), 2)
        assertTrue(plan.apply(request).boolean(key))
        assertTrue(plan.apply(request).boolean("status_bar_hidden"))
        assertFalse(plan.requiresRestart("ImmersiveFullScreenHook", request))
        plan.reject("ImmersiveFullScreenHook")
        val rejected = plan.apply(request)
        assertFalse(rejected.boolean(master))
        assertTrue(rejected.boolean(key))
        assertTrue(rejected.boolean("status_bar_hidden"))
        assertFalse(HostFeaturePlan.enabled("ImmersiveFullScreenHook", rejected))
    }
    @Test fun actualCardRetainsIndependentToggleAndOriginalModeControls() {
        var enabled by mutableStateOf(true)
        var hidden by mutableStateOf(false)
        var mode by mutableStateOf("center")
        var hideChanges = 0
        var modeChanges = 0
        scene { VideoDisplayCard(MaterialTheme.shapes.medium, enabled, mode,
            { enabled = it }, { mode = it; modeChanges++ }, hidden, { hidden = it; hideChanges++ }) }
        compose.onNodeWithText("Hide bottom gesture bar").assertIsDisplayed()
        compose.onAllNodes(isToggleable())[1].performClick()
        compose.runOnIdle { assertTrue(hidden); assertEquals(1, hideChanges); assertEquals("center", mode); assertTrue(enabled) }
        val host = controller!!.get()
        val smart = LocaleHelper.wrapContext(host, AppLanguage.ENGLISH, host.resources.configuration).getString(R.string.video_fit_smart)
        compose.onNodeWithText(smart).performClick()
        compose.runOnIdle { assertEquals("smart", mode); assertEquals(1, modeChanges); assertTrue(hidden) }
        compose.onAllNodes(isToggleable())[0].performClick()
        compose.runOnIdle { assertFalse(enabled) }
        compose.waitForIdle()
        compose.onNodeWithText("Hide bottom gesture bar").assertDoesNotExist()
        compose.runOnIdle { assertTrue(hidden) }
        compose.onAllNodes(isToggleable())[0].performClick()
        compose.onNodeWithText("Hide bottom gesture bar").assertIsDisplayed()
        compose.onAllNodes(isToggleable())[1].performClick()
        compose.runOnIdle { assertFalse(hidden); assertEquals(2, hideChanges); assertEquals("smart", mode) }
    }
    @Test fun newCardTextFitsAllLanguagesAndLargeFontWithoutTruncation() {
        var selected by mutableStateOf(AppLanguage.ENGLISH)
        var scale by mutableStateOf(1f)
        scene({ selected }, { scale }) {
            VideoDisplayCard(MaterialTheme.shapes.medium, true, "smart", {}, {}, false, {})
        }
        for (language in AppLanguage.entries.filter { it != AppLanguage.SYSTEM }) {
            for (size in listOf(1f, 1.5f)) {
                compose.runOnIdle { selected = language; scale = size }
                compose.waitForIdle()
                val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
                assertTrue(nodes.fetchSemanticsNodes().size >= 5)
                for (index in nodes.fetchSemanticsNodes().indices) {
                    val results = mutableListOf<TextLayoutResult>()
                    nodes[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                    assertEquals(1, results.size)
                    val result = results.single()
                    val paragraph = MultiParagraph(intrinsics = result.multiParagraph.intrinsics,
                        constraints = Constraints(maxWidth = if (result.layoutInput.softWrap) result.size.width
                            else ceil(result.multiParagraph.intrinsics.maxIntrinsicWidth).toInt()),
                        maxLines = result.layoutInput.maxLines, ellipsis = false)
                    val diagnostic = "${language.languageTag}/$size: ${result.layoutInput.text} ${result.size}"
                    assertFalse(diagnostic, paragraph.didExceedMaxLines)
                    assertTrue(diagnostic, paragraph.height <= result.size.height)
                    for (line in 0 until paragraph.lineCount) {
                        assertTrue(diagnostic, paragraph.getLineRight(line) - paragraph.getLineLeft(line) <= result.size.width)
                    }
                }
            }
        }
    }
    @Test fun everyLanguageHasTranslatedNavigationOptionAndMeaningfulSummary() {
        val context = RuntimeEnvironment.getApplication() as Context
        for (language in AppLanguage.entries.filter { it != AppLanguage.SYSTEM }) {
            val localized = LocaleHelper.wrapContext(context, language, context.resources.configuration)
            val title = localized.getString(R.string.immersive_hide_navigation_bar)
            val summary = localized.getString(R.string.immersive_hide_navigation_bar_summary)
            assertTrue(language.languageTag, title.isNotBlank() && summary.isNotBlank())
            val parts = language.languageTag.split('-').toMutableList()
            parts[0] = when (parts[0]) { "id" -> "in"; "he" -> "iw"; else -> parts[0] }
            val file = File("src/main/res/values-b+${parts.joinToString("+")}/immersive_navigation.xml")
            assertTrue("Missing translated additions: ${language.languageTag}", file.isFile)
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                isXIncludeAware = false; isExpandEntityReferences = false
            }
            val nodes = factory.newDocumentBuilder().parse(file).getElementsByTagName("string")
            assertEquals(2, nodes.length)
            for (index in 0 until nodes.length) {
                val node = nodes.item(index) as Element
                val name = node.getAttribute("name")
                val expected = node.textContent.removeSurrounding("\"")
                    .replace("\\'", "'").replace("\\\"", "\"")
                val id = localized.resources.getIdentifier(name, "string", localized.packageName)
                assertTrue(id != 0)
                assertEquals("${language.languageTag}/$name", expected, localized.getString(id))
            }
            if (!language.languageTag.startsWith("en")) assertNotEquals(language.languageTag, "Hide bottom gesture bar", title)
        }
        val chinese = LocaleHelper.wrapContext(context, AppLanguage.entries.single { it.languageTag == "zh-Hans" }, context.resources.configuration)
        assertEquals("隐藏底部手势条", chinese.getString(R.string.immersive_hide_navigation_bar))
    }
    @Test fun persistedPreferenceReloadsAndPublishesWithoutActivatingMaster() {
        val context = RuntimeEnvironment.getApplication() as Context
        val local = context.getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE)
        val remote = context.getSharedPreferences(UUID.randomUUID().toString(), Context.MODE_PRIVATE)
        val errors = mutableListOf<Exception>()
        val manager = ConfigStore({}, errors::add)
        manager.attachLocal(local)
        manager.connect { remote }
        val host = ConfigStore({}, errors::add)
        assertTrue(host.attachHost({ remote }, {}))
        assertFalse(host.snapshot().boolean(key))
        manager.update(mapOf(key to true, master to false), replace = true)
        host.reloadHost()
        assertTrue(host.snapshot().boolean(key))
        assertFalse(host.snapshot().hasEnabledFeatures())
        assertFalse(host.snapshot().boolean(master))
        val reloaded = ConfigStore({}, errors::add)
        reloaded.attachLocal(local)
        assertEquals(manager.snapshot().configuration(), reloaded.snapshot().configuration())
        assertTrue(reloaded.snapshot().boolean(key))
        manager.update(mapOf(key to null))
        host.reloadHost()
        assertFalse(host.snapshot().boolean(key))
        assertFalse(remote.contains(key))
        assertFalse(host.snapshot().hasEnabledFeatures())
        assertTrue(errors.isEmpty())
    }
    private fun scene(language: () -> AppLanguage = { AppLanguage.ENGLISH }, fontScale: () -> Float = { 1f }, content: @Composable () -> Unit) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        controller = host
        val composition = ComposeView(host.get())
        view = composition
        host.get().setContentView(composition)
        composition.setContent {
            val activity = host.get()
            val context = LocaleHelper.wrapContext(activity, language(), activity.resources.configuration)
            val direction = if (context.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL)
                LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalDensity provides Density(1f, fontScale()), LocalLayoutDirection provides direction) {
                MaterialTheme { Column(Modifier.width(320.dp)) { content() } }
            }
        }
        compose.waitForIdle()
    }
    @After fun cleanComposition() {
        view?.let { compose.runOnUiThread { it.disposeComposition() } }
        controller?.pause()?.stop()?.destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
