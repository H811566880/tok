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
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class LayoutOpacityRuntimeTest {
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
    private lateinit var module: XposedModule
    private lateinit var previous: Properties
    private var revision = 1L
    private var absentHostClass: String? = null
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> {
            if (name == absentHostClass) throw ClassNotFoundException(name)
            return when (name) {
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
    }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    @Before fun setUp() {
        HookRuntime.start("opacity-runtime") { tag, message -> diagnostics += "$tag $message" }
        resetRuntime()
        previous = field(HostSymbols::class.java, "resolved").get(null) as Properties
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            setProperty("LAYOUT_TOP_TABS", Top::class.java.name); setProperty("member.LAYOUT_TOP_TABS.bind", "bind")
            setProperty("LAYOUT_TOOLBAR", Toolbar::class.java.name); setProperty("member.LAYOUT_TOOLBAR.tag", "tag")
            setProperty("LAYOUT_BOTTOM_ITEM", Bottom::class.java.name)
        })
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = FrameLayout(activity); activity.setContentView(stage)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("opacity-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean("layout_opacity_side_enabled", true).putString("layout_opacity_side", "50")
            .putBoolean("layout_opacity_top_enabled", true).putString("layout_opacity_top", "21")
            .putBoolean("layout_opacity_bottom_enabled", true).putString("layout_opacity_bottom", "43")
            .putBoolean("layout_opacity_left_enabled", true).putString("publish_metadata_opacity", "65")
            .putBoolean("layout_opacity_right_enabled", true).putString("layout_opacity_right", "87").commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = fakeFramework()
        module = object : XposedModule() {}.apply { attachFramework(framework) {} }
        installLayoutHook(module)
    }

    private fun fakeFramework() = proxy(XposedInterface::class.java) { method, args -> when (method.name) {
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

    private fun installLayoutHook(module: XposedModule = this.module) {
        HookRuntime.install("LayoutCleanupHook") { LayoutCleanupHook.init(module, loader) }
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
    private class Video(context: Context) : FrameLayout(context) {
        val nickname = TextView(context).apply { id = 2131397052; text = "native nickname" }
        val time = TextView(context).apply { id = 2131400082; text = "native time" }
        val authorStrip = LinearLayout(context).apply { id = 0x7f0a70ad; orientation = LinearLayout.HORIZONTAL; addView(nickname); addView(time) }
        val authorRoot = FrameLayout(context).apply { id = 0x7f0a2d20; addView(authorStrip) }
        val caption = LinearLayout(context).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val captionText = TextView(context).apply { text = "native caption" }
        val right = FrameLayout(context)
        init { caption.addView(captionText); addView(authorRoot); addView(caption); addView(right) }
    }
    @Test fun missingHostLayoutComponentDoesNotRollbackOtherLayoutHooks() {
        absentHostClass = "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.FcpHighTagAssem"
        resetRuntime()
        ConfigClient.initHost({ prefs }) {}
        module = object : XposedModule() {}.apply { attachFramework(fakeFramework()) {} }
        installLayoutHook()
        assertTrue("layout registration stays active", HookRuntime.scope("LayoutCleanupHook").active)
        assertTrue("unrelated lifecycle hook remains", hooks.containsKey(Component::class.java.getMethod("onViewCreated", View::class.java)))
        assertTrue(diagnostics.any { it.contains("跳过宿主缺失布局组件") && it.contains("FcpHighTagAssem") })
    }

    @Test fun photoIndicatorsHideOnlyExclusiveContentAndReleaseOnRebind() {
        configure(LayoutElement.PHOTO_INDICATORS.key to true)
        val album = FrameLayout(activity).also(stage::addView)
        val image = android.widget.ImageView(activity).also(album::addView)
        val indicator = TextView(activity).apply { text = "1/4" }.also(album::addView)
        val owner = C1().apply { content = indicator; container = album }
        callback(owner, "onViewCreated", album)
        assertEquals(View.VISIBLE, album.visibility)
        assertEquals(View.VISIBLE, image.visibility)
        assertEquals(View.GONE, indicator.visibility)
        configure(LayoutElement.PHOTO_INDICATORS.key to false)
        assertEquals(View.VISIBLE, indicator.visibility)
        configure(LayoutElement.PHOTO_INDICATORS.key to true)
        assertEquals(View.GONE, indicator.visibility)
        owner.content = null
        callback(owner, "U1", Params())
        assertEquals(View.VISIBLE, indicator.visibility)
        assertEquals(View.VISIBLE, album.visibility)
        assertEquals(View.VISIBLE, image.visibility)
    }

    @Test fun allPhotoIndicatorVariantsLeaveSharedCallbackAndContainerVisible() {
        configure(LayoutElement.PHOTO_INDICATORS.key to true)
        val album = FrameLayout(activity).also(stage::addView)
        val image = android.widget.ImageView(activity).also(album::addView)
        for (owner in listOf(C1(), C2(), C3(), C4(), C5(), C6())) {
            owner.container = album
            callback(owner, "onViewCreated", album)
            assertEquals(View.VISIBLE, album.visibility)
            assertEquals(View.VISIBLE, image.visibility)
            // Some hosts expose the lifecycle root as content too; do not hide it.
            owner.content = album
            callback(owner, "U1", Params())
            assertEquals(View.VISIBLE, album.visibility)
            assertEquals(View.VISIBLE, image.visibility)
            callback(owner, "onDestroyView")
        }
    }

    @Test fun quickMessageBackgroundIsTransparentOnlyWhenItsCleanupSettingIsEnabledAndRestoresOnDispose() {
        val root = FrameLayout(activity).also(stage::addView)
        val composer = FrameLayout(activity).apply { setBackgroundColor(android.graphics.Color.BLACK) }.also(root::addView)
        val originalBackground = composer.background
        repeat(3) { index -> TextView(activity).apply { text = "control$index" }.also(composer::addView) }
        val emoji = TextView(activity).apply { setBackgroundColor(android.graphics.Color.YELLOW) }.also(composer::addView)
        val emojiBackground = emoji.background
        val owner = C7().apply { content = root; container = stage }
        callback(owner, "onViewCreated", root)
        assertNull("nested structural QuickDM surface background is removed", composer.background)
        assertSame("leaf emoji/control background is untouched", emojiBackground, emoji.background)
        assertEquals(View.VISIBLE, composer.visibility)
        assertSame("children and click behavior stay untouched", root, owner.content)
        configure(LayoutElement.QUICK_MESSAGE.key to false)
        assertNull("the background correction is independent of hide visibility", composer.background)
        resetRuntime()
        shadowOf(Looper.getMainLooper()).idle()
        assertSame("disposing the hook restores the native drawable", originalBackground, composer.background)
        assertSame("disposing leaves the emoji drawable unchanged", emojiBackground, emoji.background)
    }

    @Test fun quickMessageTwoChildRelativeLayoutSurfaceIsClearedButIconDrawableIsPreserved() {
        val root = FrameLayout(activity).also(stage::addView)
        val composer = android.widget.RelativeLayout(activity).also(root::addView)
        composer.id = 0x7f0a6939
        composer.setBackgroundColor(android.graphics.Color.BLACK)
        val originalBackground = composer.background
        val input = TextView(activity).also(composer::addView)
        val controls = LinearLayout(activity).also(composer::addView)
        val icon = android.widget.ImageView(activity).apply {
            setBackgroundColor(android.graphics.Color.YELLOW)
        }.also(controls::addView)
        val iconBackground = icon.background
        val owner = C7().apply { content = root; container = stage }

        callback(owner, "onViewCreated", root)

        assertNull("two-child structural composer background is removed", composer.background)
        assertSame("input remains intact", composer, input.parent)
        assertSame("icon background is not cleared", iconBackground, icon.background)
        resetRuntime()
        shadowOf(Looper.getMainLooper()).idle()
        assertSame("disposing restores only the composer background", originalBackground, composer.background)
        assertSame(iconBackground, icon.background)
    }

    @Test fun quickMessageDiagnosticContainsOnlyBoundedViewAndDrawableMetadata() {
        val root = FrameLayout(activity).also(stage::addView)
        root.id = 0x7f0a1234
        root.setBackgroundColor(android.graphics.Color.BLACK)
        val secret = "PRIVATE_MESSAGE_SENTINEL"
        val child = TextView(activity).apply {
            text = secret
            contentDescription = secret
            setBackgroundColor(android.graphics.Color.YELLOW)
        }.also(root::addView)
        val summary = LayoutCleanupHook.quickMessageViewSummary(root)
        assertTrue(summary.contains("android.widget.FrameLayout#id=0x7f0a1234"))
        assertTrue(summary.contains("#bg=ColorDrawable"))
        assertTrue(summary.contains("#fg=none"))
        assertTrue(summary.contains("android.widget.TextView"))
        assertFalse(summary.contains(secret))
        assertFalse(summary.contains(child.text.toString()))

        val wide = FrameLayout(activity)
        repeat(100) { wide.addView(View(activity)) }
        val bounded = LayoutCleanupHook.quickMessageViewSummary(wide)
        assertTrue(bounded.length <= 6000)
        assertTrue(bounded.contains("truncated=true"))
    }

    @Test fun registeredCallbacksUseOwnerContentAcrossSharedMultiVideoRootAndComposeAllFiveValuesOnce() {
        val one = Video(activity).also(stage::addView)
        val two = Video(activity).also(stage::addView)
        val owner = Like().apply { content = two.right; container = stage }
        callback(owner, "onViewCreated", stage) // shared callback contains LEFT and two mounted videos
        assertEquals(0.5f, transition(two.right), 0.001f)
        assertEquals(1f, transition(one.right), 0f); assertEquals(1f, transition(stage), 0f)
        assertEquals(1f, transition(one), 0f); assertEquals(1f, transition(two), 0f)
        val desc = Desc().apply { content = two.caption; container = stage }
        callback(desc, "onViewCreated", stage)
        val author = Author().apply {
            content = two.authorRoot; container = stage
            LLJLILLLLZIIL = two.nickname; LLJLL = two.time
        }
        callback(author, "onViewCreated", stage)
        val row = LinearLayout(activity).also(two.caption::addView)
        row.addView(TextView(activity).apply { text = "generated time" })
        row.addView(TextView(activity).apply { text = "generated region" })
        LayoutCleanupHook.bindMetadataOpacity(row)
        assertEquals(0.65f, transition(two.caption), 0.001f)
        assertEquals(0.65f, transition(two.nickname), 0.001f)
        assertEquals(0.5f, transition(two.time), 0.001f)
        assertEquals(1f, transition(row), 0f) // metadata and caption share LEFT exactly once
        assertEquals(1f, transition(one.caption), 0f)
        val standaloneMetadata = LinearLayout(activity).also(two::addView)
        val generatedTime = TextView(activity).apply { text = "generated time" }.also(standaloneMetadata::addView)
        val generatedRegion = TextView(activity).apply { text = "generated region" }.also(standaloneMetadata::addView)
        LayoutCleanupHook.bindMetadataOpacity(standaloneMetadata)
        assertEquals(0.65f, transition(standaloneMetadata), 0.001f)
        assertEquals(1f, transition(generatedTime), 0f)
        assertEquals(1f, transition(generatedRegion), 0f)
        val top = TabView(activity).also(stage::addView)
        invoke(Top::class.java.getMethod("bind", View::class.java, Tag::class.java), Top(), top, Tag("For You"))
        assertEquals(0.21f, transition(top), 0.001f)
        val bottom = Bottom(IconData(activity, "HOME")).also(stage::addView)
        invoke(Toolbar::class.java.getMethod("tag", View::class.java, String::class.java), null, bottom, "coin")
        assertEquals("toolbar override remains TOP", 0.21f, transition(bottom), 0.001f)
        val icon = IconData(activity, "HOME")
        // Drive the real constructor hooks too; reflection cannot re-run a Kotlin constructor.
        invokeConstructor(IconBase::class.java.getDeclaredConstructor(Context::class.java, String::class.java, String::class.java),
            icon, activity, "HOME", "HOME")
        invokeConstructor(Bottom::class.java.getConstructor(IconData::class.java), bottom, icon)
        assertEquals(0.43f, transition(bottom), 0.001f)
        configure("layout_opacity_side" to "0")
        assertEquals(0.65f, transition(two.caption), 0.001f)
        assertEquals(0.65f, transition(standaloneMetadata), 0.001f)
        assertEquals(0f, transition(two.right), 0f)
        configure("layout_opacity_side" to "50")
        configure("publish_metadata_opacity" to "0")
        assertEquals(0f, transition(standaloneMetadata), 0f)
        assertEquals(0f, transition(two.caption), 0f); assertEquals(0f, transition(two.nickname), 0f)
        assertEquals(0.5f, transition(two.time), 0f); assertEquals(1f, transition(row), 0f)
        assertEquals(0.5f, transition(two.right), 0.001f)
        assertEquals(0.21f, transition(top), 0.001f); assertEquals(0.43f, transition(bottom), 0.001f)
        configure("publish_metadata_opacity" to "100", "layout_opacity_left_enabled" to false)
        assertEquals(1f, transition(two.caption), 0.001f)
        assertEquals(1f, transition(standaloneMetadata), 0f)
        configure("layout_opacity_side_enabled" to false)
        assertEquals(1f, transition(two.caption), 0f)
        assertEquals(1f, transition(two.right), 0.001f)
        LayoutCleanupHook.bindMetadataOpacity(row, false)
        LayoutCleanupHook.bindMetadataOpacity(standaloneMetadata, false)
        assertTrue(diagnostics.any { it.contains("source=config") && it.contains("global=50") })
        assertTrue(diagnostics.any { it.contains("root=getContentView") && it.contains("targets=1") })
    }
    private fun effectiveOpacity(view: View): Float {
        var result = 1f
        var current: View? = view
        while (current != null) {
            result *= current.alpha * transition(current)
            current = current.parent as? View
        }
        return result
    }

    @Test fun registeredNicknameAndMetadataRemainVisibleAtGlobalZeroAndRestoreNativeState() {
        val video = Video(activity).also(stage::addView)
        val span = android.text.style.StyleSpan(android.graphics.Typeface.BOLD)
        video.nickname.setText(android.text.SpannableString("native nickname").apply {
            setSpan(span, 0, 6, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }, TextView.BufferType.SPANNABLE)
        val originalText = video.nickname.text
        val layout = video.nickname.layoutParams
        var clicks = 0
        video.nickname.setOnClickListener { clicks++ }
        val author = Author().apply {
            content = video.authorRoot; container = stage
            LLJLILLLLZIIL = video.nickname; LLJLL = video.time
        }
        val desc = Desc().apply { content = video.caption; container = stage }
        val right = Like().apply { content = video.right; container = stage }
        callback(author, "onViewCreated", stage)
        callback(desc, "onViewCreated", stage)
        callback(right, "onViewCreated", stage)
        val nested = LinearLayout(activity).also(video.caption::addView)
        val standalone = LinearLayout(activity).also(video::addView)
        val generated = listOf(nested, standalone).flatMap { row ->
            listOf("module time", "module region").map { text ->
                TextView(activity).apply { this.text = text }.also(row::addView)
            }
        }
        LayoutCleanupHook.bindMetadataOpacity(nested)
        LayoutCleanupHook.bindMetadataOpacity(standalone)
        val top = TabView(activity).also(stage::addView)
        invoke(Top::class.java.getMethod("bind", View::class.java, Tag::class.java), Top(), top, Tag("For You"))
        val icon = IconData(activity, "HOME")
        val bottom = Bottom(icon).also(stage::addView)
        invokeConstructor(IconBase::class.java.getDeclaredConstructor(Context::class.java, String::class.java, String::class.java),
            icon, activity, "HOME", "HOME")
        invokeConstructor(Bottom::class.java.getConstructor(IconData::class.java), bottom, icon)
        configure("layout_opacity_side" to "0", "publish_metadata_opacity" to "38")
        callback(author, "U1", Params()) // Rebind must release old claims before assigning regions.
        callback(desc, "Rr", Params())
        for (view in listOf(video.nickname, video.captionText, nested, standalone) + generated) {
            assertEquals("effective ancestor product for ${view.javaClass.simpleName}", 0.38f, effectiveOpacity(view), 0.001f)
        }
        assertEquals(1f, transition(nested), 0f)
        assertEquals(0f, effectiveOpacity(video.time), 0f)
        assertEquals(0f, effectiveOpacity(video.right), 0f)
        assertEquals(0.21f, effectiveOpacity(top), 0.001f)
        assertEquals(0.43f, effectiveOpacity(bottom), 0.001f)
        for (root in listOf(stage, video, video.authorRoot, video.authorStrip)) assertEquals(1f, transition(root), 0f)
        assertSame(originalText, video.nickname.text)
        val spans = video.nickname.text as android.text.Spanned
        assertSame(span, spans.getSpans(0, spans.length, android.text.style.StyleSpan::class.java).single())
        assertEquals(0, spans.getSpanStart(span)); assertEquals(6, spans.getSpanEnd(span))
        assertEquals(android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE, spans.getSpanFlags(span))
        assertSame(layout, video.nickname.layoutParams)
        assertEquals(View.VISIBLE, video.nickname.visibility)
        video.nickname.performClick(); assertEquals(1, clicks)
        video.nickname.alpha = 0.73f
        nativeTransition(video.nickname, 0.62f)
        nativeTransition(video.time, 0.81f)
        callback(author, "Rr", Params())
        assertEquals(0.62f * 0.38f, transition(video.nickname), 0.001f)
        assertEquals(0f, transition(video.time), 0f)
        callback(author, "onDestroyView")
        assertEquals(0.62f, transition(video.nickname), 0.001f)
        assertEquals(0.81f, transition(video.time), 0.001f)
        assertEquals(0.73f, video.nickname.alpha, 0f)
        assertSame(originalText, video.nickname.text); assertSame(layout, video.nickname.layoutParams)
        video.nickname.performClick(); assertEquals(2, clicks)
        callback(author, "onViewCreated", stage)
        HookRuntime.install("LayoutCleanupHook") { throw IllegalStateException("test author disposal") }
        assertEquals(0.62f, transition(video.nickname), 0.001f)
        assertEquals(0.81f, transition(video.time), 0.001f)
        assertEquals(1f, transition(video.caption), 0f)
        assertEquals(1f, transition(standalone), 0f)
        assertEquals(1f, transition(video.right), 0f)
        assertTrue(hooks.isEmpty())
    }

    @Test fun registeredAuthorFieldsValidateExactIdsAndFallbackRejectsNonTextViews() {
        val video = Video(activity).also(stage::addView)
        val unrelated = TextView(activity).apply { id = 42 }.also(video.authorStrip::addView)
        val author = Author().apply {
            content = video.authorRoot; container = stage
            LLJLILLLLZIIL = video.time; LLJLL = video.nickname // Wrong IDs cannot exchange regions.
        }
        configure("layout_opacity_side" to "0", "publish_metadata_opacity" to "38")
        callback(author, "onViewCreated", stage)
        assertEquals(0.38f, transition(video.nickname), 0.001f)
        assertEquals(0f, transition(video.time), 0f)
        author.LLJLILLLLZIIL = unrelated; author.LLJLL = unrelated
        callback(author, "U1", Params())
        assertEquals(1f, transition(unrelated), 0f)
        assertEquals(0.38f, transition(video.nickname), 0.001f)
        assertEquals(0f, transition(video.time), 0f)
        video.authorStrip.removeView(video.nickname); video.authorStrip.removeView(video.time)
        val wrongNickname = FrameLayout(activity).apply { id = 2131397052 }.also(video.authorStrip::addView)
        val wrongTime = FrameLayout(activity).apply { id = 2131400082 }.also(video.authorStrip::addView)
        callback(author, "Rr", Params())
        assertEquals(1f, transition(video.nickname), 0f)
        assertEquals(1f, transition(video.time), 0f)
        assertEquals(1f, transition(wrongNickname), 0f)
        assertEquals(1f, transition(wrongTime), 0f)
        assertEquals(1f, transition(unrelated), 0f)
        assertEquals(1f, transition(video.authorRoot), 0f)
        assertEquals(1f, transition(video.authorStrip), 0f)
    }

    private fun invokeConstructor(point: java.lang.reflect.Constructor<*>, owner: Any, vararg values: Any?) {
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, _ -> when (access.name) {
            "getThisObject" -> owner
            "getArgs" -> values.toList()
            "proceed" -> { proceeded++; null }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        hooks.getValue(point).intercept(chain)
        assertEquals(1, proceeded)
    }

    @Test fun detachedOnViewCreatedAttachesWithoutSecondCallbackAndReattachUsesLatestConfiguration() {
        for (owner in listOf<Component>(Like(), Comment(), Favorite(), Share(), Avatar(), Music())) {
            val target = FrameLayout(activity)
            owner.content = target; owner.container = target
            callback(owner, "onViewCreated", target)
            assertEquals("detached callback must not fade an unproven root", 1f, transition(target), 0f)
            stage.addView(target)
            assertEquals(0.5f, transition(target), 0.001f)
            nativeTransition(target, 0.62f)
            assertEquals(0.62f * 0.5f, transition(target), 0.001f)
            stage.removeView(target)
            assertEquals("detach releases only the regional multiplier", 0.62f, transition(target), 0.001f)
            configure("layout_opacity_right" to "20")
            stage.addView(target)
            assertEquals(0.31f, transition(target), 0.001f)
            callback(owner, "onDestroyView")
            assertEquals(0.62f, transition(target), 0.001f)
            stage.removeView(target); stage.addView(target)
            assertEquals("destroy removed the attachment retry", 0.62f, transition(target), 0.001f)
            configure("layout_opacity_right" to "87")
            stage.removeView(target)
        }
    }

    @Test fun lateOwnerContentOnRegisteredRebindReleasesPreviousTargetAndPreservesHideOwnership() {
        val video = Video(activity).also(stage::addView)
        val owner = Like().apply { container = stage }
        callback(owner, "onViewCreated", stage)
        assertEquals("shared root is still refused", 1f, transition(stage), 0f)
        owner.content = video.right
        callback(owner, "U1", Params())
        assertEquals(0.5f, transition(video.right), 0.001f)
        val replacement = FrameLayout(activity).also(video::addView)
        owner.content = replacement
        callback(owner, "Rr", Params())
        assertEquals(1f, transition(video.right), 0f)
        assertEquals(0.5f, transition(replacement), 0.001f)
        val nativeHidden = View(activity).also(stage::addView)
        val local = Comment().apply { content = nativeHidden; container = nativeHidden }
        configure(LayoutElement.COMMENT.key to true)
        callback(local, "onViewCreated", nativeHidden)
        assertEquals(View.GONE, nativeHidden.visibility)
        invoke(View::class.java.getMethod("setVisibility", Int::class.javaPrimitiveType), nativeHidden, View.VISIBLE)
        assertEquals(View.GONE, nativeHidden.visibility)
        configure("layout_opacity_right" to "0")
        assertEquals(View.GONE, nativeHidden.visibility)
        configure(LayoutElement.COMMENT.key to false)
        assertEquals(View.VISIBLE, nativeHidden.visibility)
        assertEquals(0.5f, transition(nativeHidden), 0f)
    }

    @Test fun ambiguousIdFallbackRejectsTwoVideosButExactOwnerFieldAndSingleVideoRemainValid() {
        val one = Video(activity).also(stage::addView)
        val two = Video(activity).also(stage::addView)
        val desc = Desc().apply { content = stage; container = stage }
        callback(desc, "onViewCreated", stage)
        assertEquals(1f, transition(one.caption), 0f); assertEquals(1f, transition(two.caption), 0f)
        val author = Author().apply { content = stage; container = stage }
        callback(author, "onViewCreated", stage)
        assertEquals(1f, transition(one.nickname), 0f); assertEquals(1f, transition(two.nickname), 0f)
        author.LLJLILLLLZIIL = two.nickname; author.LLJLL = two.time
        callback(author, "U1", Params())
        assertEquals("fields alone must not bypass ambiguous b65", 1f, transition(two.nickname), 0f)
        assertEquals(1f, transition(two.time), 0f)
        author.content = two.authorRoot
        callback(author, "Rr", Params())
        assertEquals(0.65f, transition(two.nickname), 0.001f)
        assertEquals(0.5f, transition(two.time), 0.001f)
        assertEquals(1f, transition(one.nickname), 0f); assertEquals(1f, transition(one.time), 0f)
        stage.removeView(two)
        callback(desc, "U1", Params())
        assertEquals("normal single-video fallback is not rejected", 0.65f, transition(one.caption), 0.001f)
        val singleAuthor = Author().apply { content = one.authorRoot; container = stage }
        callback(singleAuthor, "onViewCreated", stage)
        assertEquals(0.65f, transition(one.nickname), 0.001f)
        assertEquals(0.5f, transition(one.time), 0.001f)
        assertEquals(1f, transition(stage), 0f)
    }

    class FakeRecyclerView(context: Context) : FrameLayout(context)
    class FakeViewPager(context: Context) : FrameLayout(context)
    @Test fun windowListAndNestedListBoundariesStayClosedAndHostSetterSurvivesNullAndDispose() {
        val video = Video(activity).also(stage::addView)
        val owner = Like().apply { content = video.right; container = stage }
        callback(owner, "onViewCreated", stage)
        video.right.alpha = 0.73f
        nativeTransition(video.right, 0.38f)
        assertEquals(0.38f * 0.5f, transition(video.right), 0.001f)
        prefs.edit().remove(ConfigStore.PROTOCOL).commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(ConfigClient.isReady)
        assertEquals("null subscription restores native transition", 0.38f, transition(video.right), 0.001f)
        assertEquals(0.73f, video.right.alpha, 0f)
        assertTrue(prefs.edit().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, ++revision).commit())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0.38f * 0.5f, transition(video.right), 0.001f)
        val forbidden = listOf(activity.window.decorView, activity.findViewById<View>(android.R.id.content),
            FakeRecyclerView(activity).also(stage::addView), FakeViewPager(activity).also(stage::addView))
        for (root in forbidden) {
            val refused = Share().apply { content = root; container = root }
            callback(refused, "onViewCreated", root)
            assertEquals("do not fade window/list", 1f, transition(root), 0f)
        }
        for (nested in listOf(FakeRecyclerView(activity), FakeViewPager(activity), FrameLayout(activity).apply { id = android.R.id.content })) {
            val wrapper = FrameLayout(activity).also(stage::addView)
            val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
            nested.addView(caption); wrapper.addView(nested)
            val refused = Desc().apply { content = wrapper; container = wrapper }
            callback(refused, "onViewCreated", wrapper)
            assertEquals("no traversal into nested window/list", 1f, transition(caption), 0f)
        }
        HookRuntime.install("LayoutCleanupHook") { throw IllegalStateException("test disposal") }
        assertFalse(HookRuntime.scope("LayoutCleanupHook").active)
        assertEquals(0.38f, transition(video.right), 0.001f)
        stage.removeView(video); stage.addView(video)
        assertEquals("disposed listener cannot reactivate", 0.38f, transition(video.right), 0.001f)
        assertTrue(hooks.isEmpty())
    }
    @After fun tearDown() {
        resetRuntime()
        field(HostSymbols::class.java, "resolved").set(null, previous)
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
    @Test fun retiredLeftAndRightSwitchCallbacksCannotOverrideSharedCardOpacity() {
        val video = Video(activity).also(stage::addView)
        val desc = Desc().apply { content = video.caption; container = stage }
        val right = Like().apply { content = video.right; container = stage }
        val author = Author().apply {
            content = video.authorRoot; container = stage
            LLJLILLLLZIIL = video.nickname; LLJLL = video.time
        }
        callback(desc, "onViewCreated", stage); callback(right, "onViewCreated", stage)
        callback(author, "onViewCreated", stage)
        val row = LinearLayout(activity).also(video.caption::addView)
        row.addView(TextView(activity).apply { text = "generated time" })
        row.addView(TextView(activity).apply { text = "generated region" })
        LayoutCleanupHook.bindMetadataOpacity(row)
        video.caption.alpha = 0.73f
        val layout = video.caption.layoutParams
        nativeTransition(video.caption, 0.62f)
        configure("layout_opacity_left_enabled" to false, "layout_opacity_right_enabled" to true,
            "layout_opacity_right" to "0", "publish_metadata_opacity" to "38")
        assertEquals(0.62f * 0.38f, transition(video.caption), 0.001f)
        assertEquals(1f, transition(row), 0f)
        assertEquals(0.5f, transition(video.right), 0.001f)
        assertEquals(0.38f, transition(video.nickname), 0.001f)
        configure("layout_opacity_left_enabled" to true, "layout_opacity_right_enabled" to false)
        assertEquals(0.62f * 0.38f, transition(video.caption), 0.001f)
        assertEquals(0.5f, transition(video.right), 0.001f)
        assertEquals(0.73f, video.caption.alpha, 0f)
        assertSame(layout, video.caption.layoutParams)
        assertEquals("native nickname", video.nickname.text.toString())
        assertEquals(1f, transition(stage), 0f)
        LayoutCleanupHook.bindMetadataOpacity(row, false)
        callback(desc, "onDestroyView")
        assertEquals(0.62f, transition(video.caption), 0.001f)
    }

}
