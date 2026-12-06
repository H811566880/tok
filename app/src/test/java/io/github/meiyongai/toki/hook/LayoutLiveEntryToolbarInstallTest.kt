package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Properties
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Captures and drives REAL LayoutCleanupHook.init callbacks, remote preferences,
 * owner-local content vs shared container, attachment and setter interception.
 * Stand-ins reproduce existing DEX evidence, not certification of a host device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
@LooperMode(LooperMode.Mode.PAUSED)
class LayoutLiveEntryToolbarInstallTest {
    class ModuleC : XposedModule()
    class Generator {
        @JvmField var LLJJJIL: android.widget.ImageView? = null
        @JvmField var LLJJJ: Int = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() {}
    }
    private var oldIdentity: Any? = null

    class Params
    open class Component {
        var content: View? = null
        var container: View? = null
        fun getContentView(): View? = content
        fun bo(): View? = container
        fun getContainerView(): View? = container
        open fun onViewCreated(view: View) = Unit
        fun U1(item: Any?) = Unit
        fun Rr(item: Params?) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class C0 : Component() { }
    class C1 : Component() { }
    class C2 : Component() { }
    class C3 : Component() { }
    class C4 : Component() { }
    class C5 : Component() { }
    class C6 : Component() { }
    class C7 : Component() { }
    class C8 : Component() { }
    class C9 : Component() { }
    class C10 : Component() { }
    class C11 : Component() { }
    class C12 : Component() { }
    class C13 : Component() { }
    class C14 : Component() { }
    class C15 : Component() { }
    class C16 : Component() { }
    class C17 : Component() { }
    class C18 : Component() { }
    class C19 : Component() { }
    class C20 : Component() { }
    class C21 : Component() { }
    class C22 : Component() { }
    class C23 : Component() { }
    class C24 : Component() { }
    class C25 : Component() { }
    class C26 : Component() { }
    class C27 : Component() { }
    class C28 : Component() { }
    class C29 : Component() { }
    class C30 : Component() { }
    class C31 : Component() { }
    class C32 : Component() { }
    class C33 : Component() { }
    class C34 : Component() { }
    class C35 : Component() { }
    class C36 : Component() { }
    class C37 : Component() { }
    class C38 : Component() { }
    class C39 : Component() { }
    class C40 : Component() { }
    class C41 : Component() { }
    class C42 : Component() { }
    class C43 : Component() { }
    class C44 : Component() { }
    class C45 : Component() { }
    class Avatar : Component() { }
    class Like : Component() { }
    class Comment : Component() { }
    class Favorite : Component() { }
    class Share : Component() { }
    class Music : Component() { }
    class Author : Component() {
        @JvmField var LLJLILLLLZIIL: TextView? = null
        @JvmField var LLJLL: TextView? = null }
    class Desc : Component() { }
    class C54 : Component() { }
    class C55 : Component() { }
    class C56 : Component() { }
    class C57 : Component() { }
    class C58 : Component() { }
    class C59 : Component() { }
    class C60 : Component() { }
    class C61 : Component() { }
    class Follow : Component() {
        @JvmField var follow: ViewGroup? = null
        override fun onViewCreated(view: View) = Unit
    }
    class Tag(private val value: String) { fun tag(): String = value }
    class TabView(context: Context) : View(context)
    class Tab(@JvmField val view: TabView)
    class Top { fun bind(view: View, tag: Tag): Tab = Tab(view as TabView) }
    class Strip(context: Context) : HorizontalScrollView(context) {
        fun setSelectedTabIndicatorHeight(value: Int) = Unit
    }
    class TopStrip(root: FrameLayout) { @JvmField val strip = Strip(root.context) }
    class Toolbar { companion object { @JvmStatic fun tag(view: View, tag: String) = Unit } }
    open class IconBase(val context: Context, val tag: String, val label: String)
    class IconData(context: Context, tag: String) : IconBase(context, tag, tag)
    class Bottom(val iconData: IconData) : View(iconData.context)
    class Reward {
        @JvmField var specActStaticView: View? = null
        fun bind(parent: ViewGroup) = Unit
    }
    class Timer {
        var view: View? = null
        fun fixtureBind(context: Context, root: ViewGroup) = Unit
        fun LJIJ(): View? = view
    }
    private val hooks = linkedMapOf<Executable, XposedInterface.Hooker>()
    private val diagnostics = mutableListOf<String>()
    private lateinit var activity: Activity
    private lateinit var stage: FrameLayout
    private lateinit var prefs: SharedPreferences
    private lateinit var previous: Properties
    private var revision = 1L
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            LayoutLiveEntry4813.TYPE -> Generator::class.java
                "com.ss.android.ugc.aweme.feed.landscape.LandscapeEntranceAssem" -> C0::class.java
                "com.ss.android.ugc.aweme.ui.feed.photos.assem.PhotoNumIndicatorAssem" -> C1::class.java
                "com.ss.android.ugc.aweme.ui.feed.photos.assem.PhotoSlideIndicatorAssem" -> C2::class.java
                "com.ss.android.ugc.aweme.ui.feed.photos.assem.AbsPhotosDotIndicatorAssem" -> C3::class.java
                "com.ss.android.ugc.aweme.ui.feed.photos.assem.TopPhotosDotIndicatorAssem" -> C4::class.java
                "com.ss.android.ugc.aweme.ui.feed.photos.assem.TabletsPhotosDotIndicatorAssem" -> C5::class.java
                "com.ss.android.ugc.aweme.ui.feed.photos.assem.PhotoSwipeHintAssem" -> C6::class.java
                "com.ss.android.ugc.aweme.feed.assem.quickreply.QuickDMBoxAssem" -> C7::class.java
                "com.ss.android.ugc.aweme.feed.assem.quickreply.MUFQuickDMBoxAssem" -> C8::class.java
                "com.ss.android.ugc.aweme.feed.assem.story.QuickDMEntranceAssem" -> C9::class.java
                "com.ss.android.ugc.aweme.feed.assem.unreadshare.ShareUnreadVideoQuickDMAssem" -> C10::class.java
                "com.ss.android.ugc.aweme.feed.assem.sharer.VideoExposeSharerInformationAssem" -> C11::class.java
                "com.ss.android.ugc.aweme.story.feed.immersive.dm.StoryQuickDMBottomBarAssem" -> C12::class.java
                "com.ss.android.ugc.aweme.feed.assem.usercard.VideoUserCardAssem" -> C13::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.BottomSurveyAssem" -> C14::class.java
                "com.ss.android.ugc.aweme.feed.assem.pushsurvey.PushSurveyAssem" -> C15::class.java
                "com.ss.android.ugc.aweme.feed.assem.earlyfeedback.EarlyFeedbackButtonAssem" -> C16::class.java
                "com.ss.android.ugc.aweme.commercialize.feed.assem.product.AdProductTileAssem" -> C17::class.java
                "com.ss.android.ugc.aweme.commercialize.feed.assem.interactivead.AdInteractiveAssem" -> C18::class.java
                "com.ss.android.ugc.aweme.commercialize.feed.assem.playfun.AdPlayFunAssem" -> C19::class.java
                "com.ss.android.ugc.aweme.feed.assem.commoditycard.CustomCommodityCardAssem" -> C20::class.java
                "com.ss.android.ugc.aweme.ad.feed.liveshopping.AdAnoleSlotBottomBannerAssem" -> C21::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.banner.FeedCommonBannerAssem" -> C22::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.banner.standard.StandardInteractBottomBannerAssem" -> C23::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.InteractReferralBottomBannerAssem" -> C24::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.GiftBagBottomBarAssem" -> C25::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.LiveTaskBarBottomBarAssem" -> C26::class.java
                "com.ss.android.ugc.aweme.feed.assem.collab.CollabInvitedButtonAssem" -> C27::class.java
                "com.ss.android.ugc.aweme.feed.assem.analyticsinspiration.AnalyticsInspirationButtonAssem" -> C28::class.java
                "com.ss.android.ugc.aweme.story.feed.immersive.component.bottombutton.addtostorybutton.assem.AddToStoryButtonFeedAssem" -> C29::class.java
                "com.ss.android.ugc.aweme.feed.assem.tikbot.TakoAssem" -> C30::class.java
                "com.ss.android.ugc.aweme.feed.assem.tikbot.TakoAssemRoof" -> C31::class.java
                "com.ss.android.ugc.aweme.feed.assem.incentive.IncentiveBottomButtonAssem" -> C32::class.java
                "com.ss.android.ugc.aweme.feed.assem.incentive.IncentiveShareButtonAssem" -> C33::class.java
                "com.ss.android.ugc.aweme.feed.assem.quickcomment.VideoQuickCommentAssem" -> C34::class.java
                "com.ss.android.ugc.aweme.feed.assem.quickcomment.ZeroCommentQuickCommentAssem" -> C35::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.InteractPlayListBottomBarAssem" -> C36::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.PlayListStandardBannerAssem" -> C37::class.java
                "com.ss.android.ugc.aweme.feed.assem.duetbutton.VideoDuetButtonAssem" -> C38::class.java
                "com.ss.android.ugc.aweme.feed.assem.stitchbutton.VideoStitchButtonAssem" -> C39::class.java
                "com.ss.android.ugc.aweme.feed.assem.pugc.VideoTemplateButtonAssem" -> C40::class.java
                "com.ss.android.ugc.aweme.feed.assem.addyours.AddYoursEntranceButtonAssem" -> C41::class.java
                "com.ss.android.ugc.aweme.feed.assem.live.LiveNoticeCTAButtonAssem" -> C42::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.AdFeedSearchBottomBarAssem" -> C43::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.FeedEcSearchBottomBarAssem" -> C44::class.java
                "com.ss.android.ugc.feed.platform.panel.autoscroll.AutoScrollComponent" -> C45::class.java
                "com.ss.android.ugc.aweme.feed.assem.avatar.FeedAvatarAssemWrap" -> Avatar::class.java
                "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem" -> Like::class.java
                "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem" -> Comment::class.java
                "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem" -> Favorite::class.java
                "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem" -> Share::class.java
                "com.ss.android.ugc.aweme.feed.assem.music.VideoMusicCoverAssem" -> Music::class.java
                "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem" -> Author::class.java
                "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem" -> Desc::class.java
                "com.ss.android.ugc.aweme.feed.assem.music.VideoMusicTitleAssem" -> C54::class.java
                "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoInfoGenreTagContainerAssem" -> C55::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.FcpHighTagAssem" -> C56::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.FcpMetaTagAssem" -> C57::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.info.bottomlabel.FcpBottomTagContainerAssem" -> C58::class.java
                "com.ss.android.ugc.feed.platform.cell.interact.bottom.bar.FeedSearchBottomBarAssem" -> C59::class.java
                "com.ss.android.ugc.aweme.feed.assem.duetbutton.VideoDuetStandardButtonAssem" -> C60::class.java
                "com.ss.android.ugc.aweme.feed.assem.quickcomment.HelpPostQuickCommentAssem" -> C61::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.aweme.homepage.ui.view.tab.top.MainTabStrip" -> TopStrip::class.java
            "com.ss.android.ugc.aweme.feed.assem.avatar.FeedAvatarDefaultAssem" -> Follow::class.java
            "com.bytedance.touchpoint.ui.pendant.SpecActWidget" -> Reward::class.java
            "com.bytedance.touchpoint.core.pendant.base.BaseTimerPendantManager" -> Timer::class.java
            else -> super.loadClass(name)
        }
    }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    @Before fun setUp() {
        HookRuntime.start("opacity-runtime") { tag, message -> diagnostics += "$tag $message" }
        resetRuntime()
        oldIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4813_IDENTITY)
        previous = field(HostSymbols::class.java, "resolved").get(null) as Properties
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            setProperty("LAYOUT_TOP_TABS", Top::class.java.name); setProperty("member.LAYOUT_TOP_TABS.bind", "bind")
            setProperty("LAYOUT_TOOLBAR", Toolbar::class.java.name); setProperty("member.LAYOUT_TOOLBAR.tag", "tag")
            setProperty("LAYOUT_BOTTOM_ITEM", Bottom::class.java.name)
        })
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = FrameLayout(activity); activity.setContentView(stage)
        prefs = RuntimeEnvironment.getApplication<Application>().getSharedPreferences("opacity-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean(LayoutElement.TOP_LIVE.key, true)
            .putBoolean("layout_opacity_side_enabled", true).putString("layout_opacity_side", "50")
            .putBoolean("layout_opacity_top_enabled", true).putString("layout_opacity_top", "21")
            .putBoolean("layout_opacity_bottom_enabled", true).putString("layout_opacity_bottom", "43")
            .putBoolean("layout_opacity_left_enabled", true).putString("publish_metadata_opacity", "65")
            .putBoolean("layout_opacity_right_enabled", true).putString("layout_opacity_right", "87").commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = proxy(XposedInterface::class.java) { method, args -> when (method.name) {
            "log" -> null
            "hook" -> {
                val executable = args!![0] as Executable
                proxy(method.returnType) { option, options -> when (option.name) {
                    "intercept" -> {
                        check(hooks.put(executable, options!![0] as XposedInterface.Hooker) == null) { "Duplicate point: $executable" }
                        proxy(option.returnType) { handle, _ -> when (handle.name) {
                            "unhook" -> { hooks.remove(executable); null }
                            "getExecutable" -> executable
                            else -> throw AssertionError(handle.name)
                        } }
                    }
                    else -> throw AssertionError(option.name)
                } }
            }
            else -> throw AssertionError(method.name)
        } } as XposedInterface
        val module = ModuleC().apply { attachFramework(framework) {} }
        var failed: Throwable? = null
        HookRuntime.install("LayoutCleanupHook") {
            try { LayoutCleanupHook.init(module, loader) } catch (error: Throwable) { failed = error; throw error }
        }
        failed?.let { throw it }
        assertTrue(HookRuntime.scope("LayoutCleanupHook").active)
        assertTrue(hooks.containsKey(Component::class.java.getMethod("onViewCreated", View::class.java)))
    }

    private fun invoke(point: Method, owner: Any?, vararg values: Any?, original: (() -> Any?)? = null): Any? {
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, args -> when (access.name) {
            "getThisObject" -> owner
            "getExecutable" -> point
            "getArgs" -> values.toList()
            "getArg" -> values[args!![0] as Int]
            "proceed" -> {
                proceeded++
                val actual = if (args.isNullOrEmpty()) values else args[0] as Array<*>
                original?.invoke() ?: point.invoke(owner, *actual)
            }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        val result = hooks.getValue(point).intercept(chain)
        assertEquals("native original exactly once: ${point.name}", 1, proceeded)
        return result
    }
    private fun callback(owner: Component, name: String, vararg values: Any?) {
        val point = owner.javaClass.methods.single { it.name == name }
        invoke(point, owner, *values)
    }
    private fun transition(view: View) = View::class.java.getMethod("getTransitionAlpha").invoke(view) as Float
    private fun nativeTransition(view: View, alpha: Float) {
        invoke(View::class.java.getMethod("setTransitionAlpha", Float::class.javaPrimitiveType), view, alpha)
    }
    private fun configure(vararg values: Pair<String, Any>) {
        val editor = prefs.edit().putLong(ConfigStore.REVISION, ++revision)
        values.forEach { (key, value) -> when (value) {
            is String -> editor.putString(key, value)
            is Boolean -> editor.putBoolean(key, value)
            else -> throw AssertionError(key)
        } }
        assertTrue(editor.commit()); shadowOf(Looper.getMainLooper()).idle()
    }
    @After fun tearDown() {
        resetRuntime()
        field(HostSymbols::class.java, "resolved").set(null, previous)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, oldIdentity)
        activity.finish()
    }
    private fun resetRuntime() {
        shadowOf(Looper.getMainLooper()).idle()
        val resources = field(HookRuntime::class.java, "resources").get(null) as MutableMap<*, *>
        resources.values.toList().forEach { owned -> (owned as List<*>).toList().asReversed().forEach { (it as AutoCloseable).close() } }
        shadowOf(Looper.getMainLooper()).idle()
        for (name in listOf("resources", "handles", "scopes")) (field(HookRuntime::class.java, name).get(null) as MutableMap<*, *>).clear()
        (field(HookRuntime::class.java, "features").get(null) as Bundle).remove("LayoutCleanupHook")
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(ConfigClient::class.java, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners")) (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache")) field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        hooks.clear()
    }
    private class EntryImage(context: Context) : android.widget.ImageView(context) {
        val listeners = mutableListOf<View.OnAttachStateChangeListener>()
        override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.addOnAttachStateChangeListener(listener); listeners += listener
        }
        override fun removeOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.removeOnAttachStateChangeListener(listener); listeners -= listener
        }
        fun detachFixture() = listeners.toList().forEach { it.onViewDetachedFromWindow(this) }
        fun attachFixture() = listeners.toList().forEach { it.onViewAttachedToWindow(this) }
    }
    @Test fun actualLayoutInitToolbarAndSupplementalHooksNeverShareReleaseOrOpacityOwnership() {
        val image = EntryImage(activity).apply { alpha = .73f }.also(stage::addView)
        val owner = Generator().apply { LLJJJIL = image }
        val toolbar = Toolbar::class.java.getMethod("tag", View::class.java, String::class.java)
        val create = Generator::class.java.getMethod("q2", Context::class.java)
        val destroy = Generator::class.java.getMethod("onDestroyView")
        invoke(toolbar, null, image, "live")
        assertEquals(View.GONE, image.visibility)
        assertEquals(.21f, transition(image), .001f)
        assertSame(image, invoke(create, owner, activity))
        image.detachFixture(); image.attachFixture()
        invoke(destroy, owner)
        assertEquals("destroy cannot release old toolbar", View.GONE, image.visibility)
        assertEquals(.21f, transition(image), .001f)
        assertTrue(image.listeners.isEmpty())
        invoke(create, owner, activity)
        nativeTransition(image, .62f)
        assertEquals(.62f * .21f, transition(image), .001f)
        image.detachFixture()
        assertEquals(View.GONE, image.visibility)
        assertEquals(.62f * .21f, transition(image), .001f)
        image.attachFixture()
        configure(LayoutElement.TOP_LIVE.key to false)
        assertEquals(View.VISIBLE, image.visibility)
        assertEquals(.62f * .21f, transition(image), .001f)
        configure(LayoutElement.TOP_LIVE.key to true)
        assertEquals(View.GONE, image.visibility)
        HookRuntime.configure("LayoutCleanupHook") { throw IllegalStateException("dispose whole parent") }
        assertEquals(View.VISIBLE, image.visibility)
        assertEquals(.62f, transition(image), .001f)
        assertEquals(.73f, image.alpha, 0f)
        assertTrue(image.listeners.isEmpty()); assertTrue(hooks.isEmpty())
    }
}
