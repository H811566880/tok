package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.view.View
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import io.github.meiyongai.toki.util.AppLanguage
import io.github.meiyongai.toki.util.languageResourceFile
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.Locale
import java.util.Properties
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/** Exercises the real hook's private card -> threshold -> module resources -> posted Toast path. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = Application::class, manifest = Config.NONE,
    shadows = [ModuleResourcesTest.HiddenModulePackageManager::class])
@LooperMode(LooperMode.Mode.PAUSED)
class VideoDurationAlertLocalizationTest {
    class Video(private val milliseconds: Long) { fun getDuration(): Long = milliseconds }
    class Aweme(private val aid: String, milliseconds: Long) {
        private val video = Video(milliseconds)
        fun getAid(): String = aid
        fun getVideo(): Video = video
    }
    class Cell(private val aweme: Aweme, private val root: View?) {
        fun getAweme(): Aweme = aweme
        fun getRootView(): View? = root
    }

    /** If module IDs ever reach host Resources, return an obvious same-ID collision sentinel. */
    @Suppress("DEPRECATION")
    private class HostResources(base: Resources, private val hostConfiguration: Configuration) :
        Resources(base.assets, base.displayMetrics, hostConfiguration) {
        // ResourcesImpl fills empty locales internally; expose the deliberate caller configuration.
        override fun getConfiguration(): Configuration = hostConfiguration
        var moduleReads = 0
        override fun getString(id: Int, vararg formatArgs: Any): String {
            if (id == R.string.zzzzzz_video_duration_alert_message) { moduleReads++; return "HOST_COLLISION" }
            return super.getString(id, *formatArgs)
        }
        override fun getText(id: Int): CharSequence {
            if (id == R.string.zzzzzz_video_duration_alert_message) { moduleReads++; return "HOST_COLLISION" }
            return super.getText(id)
        }
    }
    private class HostContext(base: Context, private val hostResources: Resources) : ContextWrapper(base) {
        override fun getResources(): Resources = hostResources
    }

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun setHook(name: String, value: Any?) = field(VideoDurationAlertHook::class.java, name).set(null, value)
    private fun store() = field(ConfigClient::class.java, "store").get(null) as ConfigStore
    private lateinit var preferences: android.content.SharedPreferences
    private lateinit var modules: ModuleResources
    private var nextAid = 0

    private fun resetState() {
        (field(VideoDurationAlertHook::class.java, "mainHandler").get(null) as Handler).removeCallbacksAndMessages(null)
        for (name in listOf("appContext", "lastAlertedAid", "getVideoMethod", "getDurationMethod",
            "getAwemeMethod", "getRootViewMethod", "awemeField", "moduleResources")) setHook(name, null)
        (field(ConfigClient::class.java, "main").get(null) as Handler).removeCallbacksAndMessages(null)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store(), null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store(), false)
        ShadowToast.reset()
    }

    @Before fun prepare() {
        resetState()
        val app = RuntimeEnvironment.getApplication()
        preferences = app.getSharedPreferences("duration-alert-localization", Context.MODE_PRIVATE)
        preferences.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, 1L)
            .putBoolean(VideoDurationAlertHook.KEY_VIDEO_DURATION_ALERT_ENABLED, true)
            .putString(VideoDurationAlertHook.KEY_VIDEO_DURATION_ALERT_THRESHOLD, "3").commit()
        assertTrue(ConfigClient.initHost({ preferences }) {})
        modules = compiledModuleResources()
        setHook("moduleResources", modules)
        setHook("getVideoMethod", Aweme::class.java.getMethod("getVideo"))
        setHook("getDurationMethod", Video::class.java.getMethod("getDuration"))
        setHook("getAwemeMethod", Cell::class.java.getMethod("getAweme"))
        setHook("getRootViewMethod", Cell::class.java.getMethod("getRootView"))
        VideoDurationAlertHook.refreshConfig(app)
    }
    @After fun clean() = resetState()

    private fun compiledModuleResources(): ModuleResources {
        val properties = Properties().apply {
            VideoDurationAlertLocalizationTest::class.java.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")!!.use(::load)
        }
        val apk = File(properties.getProperty("android_resource_apk")).absoluteFile
        assertTrue("Missing compiled module resource APK: $apk", apk.isFile)
        ZipFile(apk).use { assertNotNull(it.getEntry("resources.arsc")) }
        val info = ApplicationInfo().apply {
            packageName = "io.github.meiyongai.toki"
            uid = RuntimeEnvironment.getApplication().applicationInfo.uid + 1
            sourceDir = apk.path
            publicSourceDir = apk.path
        }
        return ModuleResources(info, javaClass.classLoader!!)
    }

    private fun configure(language: String?, enabled: Boolean = true, threshold: String = "3") {
        preferences.edit().putLong(ConfigStore.REVISION, preferences.getLong(ConfigStore.REVISION, 1) + 1)
            .putString("publish_metadata_locale", language)
            .putBoolean(VideoDurationAlertHook.KEY_VIDEO_DURATION_ALERT_ENABLED, enabled)
            .putString(VideoDurationAlertHook.KEY_VIDEO_DURATION_ALERT_THRESHOLD, threshold).commit()
        store().reloadHost()
        assertTrue(ConfigClient.isReady)
    }

    private fun host(vararg locales: Locale): Pair<Context, HostResources> {
        val app = RuntimeEnvironment.getApplication()
        val config = Configuration(app.resources.configuration).apply { setLocales(LocaleList(*locales)) }
        val resources = HostResources(app.resources, config)
        return HostContext(app, resources) to resources
    }
    private fun alert(context: Context, duration: Long, aid: String = "aid-${nextAid++}", root: Boolean = true,
        beforeDisplay: () -> Unit = {}): String? {
        ShadowToast.reset()
        val cell = Cell(Aweme(aid, duration), if (root) View(context) else null)
        val method = VideoDurationAlertHook::class.java.getDeclaredMethod("handleVideoSelectedOrReady", Any::class.java)
        method.isAccessible = true
        method.invoke(VideoDurationAlertHook, cell)
        beforeDisplay()
        shadowOf(Looper.getMainLooper()).idle()
        return ShadowToast.getTextOfLatestToast()
    }

    @Test fun actualHookReadsEveryExplicitLanguageFromModuleNotHost() {
        val (host, resources) = host(Locale.US)
        assertEquals(57, AppLanguage.entries.count { it != AppLanguage.SYSTEM })
        for (language in AppLanguage.entries.filter { it != AppLanguage.SYSTEM }) {
            configure(language.languageTag)
            assertEquals(language.languageTag, expected(language).replace("%1\$s", "210"), alert(host, 210000))
        }
        assertEquals(0, resources.moduleReads)
        assertEquals(Locale.US, host.resources.configuration.locales[0])
        assertFalse("Using language preference must not enable metadata", ConfigClient.getBoolean("publish_metadata_enabled"))
    }

    @Test fun languageChangesUseCurrentSnapshotAndSystemConfigurationWithoutCache() {
        val (englishHost, englishResources) = host(Locale.US)
        configure("zh-Hans")
        assertEquals("请注意！此视频时长180秒！", alert(englishHost, 180000))
        configure("en")
        assertEquals("Heads up! Video length: 180 s.", alert(englishHost, 180000))
        configure("zh-Hant-TW")
        assertEquals("請注意！此影片長度為180秒！", alert(englishHost, 180000))
        configure("system")
        assertEquals("Heads up! Video length: 180 s.", alert(englishHost, 180000))
        val (chineseHost, chineseResources) = host(Locale.SIMPLIFIED_CHINESE)
        assertEquals("请注意！此视频时长180秒！", alert(chineseHost, 180000))
        configure(null)
        assertEquals("请注意！此视频时长180秒！", alert(chineseHost, 180000))
        assertEquals(0, englishResources.moduleReads + chineseResources.moduleReads)
    }

    @Test fun queuedToastReadsLanguageAtDisplayTimeRatherThanSelectionTime() {
        val (context, _) = host(Locale.US)
        configure("zh-Hans")
        assertEquals("Heads up! Video length: 180 s.", alert(context, 180000) { configure("en") })
        configure("en")
        assertEquals("请注意！此视频时长180秒！", alert(context, 180000) { configure("zh-Hans") })
    }

    @Test fun formattingDoesNotReinterpretNumbersOrFormatTokensAcrossScripts() {
        val (context, _) = host(Locale.US)
        val cases = mapOf("ar" to "تنبيه! مدة الفيديو: 210 ثانية.",
            "hi-IN" to "ध्यान दें! वीडियो की अवधि: 210 सेकंड।",
            "ja-JP" to "ご注意ください！この動画の長さは210秒です。",
            "ru-RU" to "Внимание! Длительность видео: 210 с.")
        for ((language, expected) in cases) {
            configure(language)
            assertEquals(expected, alert(context, 210000))
        }
        assertEquals("Heads up! Video length: %2\$s 3.5 s.",
            modules.getString(context, R.string.zzzzzz_video_duration_alert_message, "en", "%2\$s 3.5"))
    }

    @Test fun englishFallbackEmptyLocalesAndApplicationContextWorkWithoutActivity() {
        configure("system")
        val (unsupported, _) = host(Locale.forLanguageTag("zu-ZA"))
        assertEquals("Heads up! Video length: 180 s.", alert(unsupported, 180000))
        val (empty, _) = host()
        assertTrue(empty.resources.configuration.locales.isEmpty)
        assertEquals("Heads up! Video length: 180 s.", alert(empty, 180000))
        configure("en")
        assertEquals("Heads up! Video length: 180 s.", alert(empty, 180000, root = false))
    }

    @Test fun savedSecondsKeepLegacyMinutePreferencesCompatible() {
        assertEquals("180", DurationSeconds.display("3"))
        assertEquals("210", DurationSeconds.display("3.5"))
        for (seconds in listOf("1", "59", "90", "121", "300")) {
            assertEquals(seconds, DurationSeconds.display(DurationSeconds.toMinutes(seconds)))
        }
        val (context, _) = host(Locale.US)
        configure("en", threshold = DurationSeconds.toMinutes("59"))
        assertNull(alert(context, 58999))
        assertEquals("Heads up! Video length: 59 s.", alert(context, 59000))
    }

    @Test fun secondsRoundingThresholdAndAidDedupe() {
        val (context, _) = host(Locale.US)
        configure("en", enabled = false)
        assertNull(alert(context, 600000))
        configure("en")
        assertNull(alert(context, 0))
        assertNull(alert(context, -1))
        assertNull(alert(context, 179999, "boundary"))
        assertEquals("Heads up! Video length: 180 s.", alert(context, 180000, "boundary"))
        assertNull(alert(context, 600000, "boundary"))
        configure("en", threshold = "3.5")
        assertNull(alert(context, 209999))
        assertEquals("Heads up! Video length: 210 s.", alert(context, 210000))
        configure("en")
        assertEquals("Heads up! Video length: 183 s.", alert(context, 182999))
        assertEquals("Heads up! Video length: 183 s.", alert(context, 183000))
        for (raw in listOf(null, "", "0", "-2", "bad"))
            assertEquals(3.0, VideoDurationAlertHook.parseThresholdMinutes(raw), 0.0)
        assertEquals(3.5, VideoDurationAlertHook.parseThresholdMinutes(" 3.5 "), 0.0)
    }

    @Test fun missingModuleResourcesSuppressToastWithoutHostFallbackOrPlaybackException() {
        val (context, resources) = host(Locale.US)
        configure("en")
        val info = ApplicationInfo().apply {
            packageName = "io.github.meiyongai.toki"
            sourceDir = "/missing-duration-module/toki.apk"
            publicSourceDir = sourceDir
        }
        setHook("moduleResources", ModuleResources(info, javaClass.classLoader!!))
        assertNull(alert(context, 180000))
        assertEquals(0, resources.moduleReads)
        // The pre-existing AID update point is intentionally retained, even on lookup failure.
        setHook("moduleResources", modules)
        assertNull(alert(context, 180000, "aid-0"))
        assertEquals("Heads up! Video length: 180 s.", alert(context, 180000))
    }

    private fun expected(language: AppLanguage): String {
        val file = File(languageResourceFile(language).parentFile, "duration_alert.xml")
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val text = factory.newDocumentBuilder().parse(file).getElementsByTagName("string").item(0).textContent
        assertTrue(text.startsWith('"') && text.endsWith('"'))
        return text.substring(1, text.length - 1).replace("\\'", "'")
    }
}
