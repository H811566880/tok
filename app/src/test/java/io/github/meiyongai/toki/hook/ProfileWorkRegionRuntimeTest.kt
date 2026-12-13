package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Captures real production init callbacks; stand-ins model reflection, not APK instructions. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ProfileWorkRegionRuntimeTest {
    class Creator(var region: String?, var uid: String? = "fixture-author")
    class Aweme(var aid: String?, val desc: String?, val createTime: Long, var author: Creator?, var region: String? = null)
    class Params(var aweme: Aweme?)
    class Tux(context: Context) : TextView(context)
    open class UI {
        var container: View? = null
        fun getContainerView(): View? = container
    }
    open class Slot : UI() {
        var content: View? = null
        fun getContentView(): View? = content
    }
    open class Base : Slot() { var boundParams: Params? = null }
    class Author : Base() {
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // 48.1.3 dot, NOT the strip.
        fun Yn(): View? = getContainerView()
        fun Ws(item: Params?) { boundParams = item }
        fun Y1(item: Any?) { boundParams = item as? Params }
        fun onViewCreated(view: View) {
            container = view
            LLJLILLLLZIIL = content?.findViewById(0x7f0a88ee)
            LLJLL = content?.findViewById(0x7f0a94ae)
            LLL = content?.findViewById(0x7f0a700c)
            LLJZIJLIL = content?.findViewById(0x7f0a82f1)
        }
    }
    class Desc : Base() {
        fun Yn(): View? = getContainerView()
        fun Ws(item: Params?) { boundParams = item }
        fun Y1(item: Any?) { boundParams = item as? Params }
        fun onViewCreated(view: View) { container = view }
        fun onDestroyView() { container = null; content = null }
        fun onHostDestroy() { container = null; content = null }
    }
    class Cell {
        var root: View? = null
        fun getRootView(): View? = root
        var currentModel: Aweme? = null
        fun fixtureBind(item: Aweme?) { currentModel = item }
        fun fixtureUnselect(selected: Boolean) = Unit
    }
    private val exact = PublishMetadataLayoutSpec.EXACT_4813
    private val hooks = linkedMapOf<Method, XposedInterface.Hooker>()
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            "com.ss.android.ugc.aweme.profile.model.User" -> Creator::class.java
            "com.ss.android.ugc.aweme.feed.model.Aweme" -> Aweme::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem" -> Desc::class.java
            "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem" -> Author::class.java
            "com.bytedance.tux.input.TuxTextView" -> Tux::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> Base::class.java
            "com.bytedance.assem.arch.reused.ReusedUISlotAssem" -> Slot::class.java
            "com.bytedance.assem.arch.reused.ReusedUIAssem" -> UI::class.java
            Cell::class.java.name -> Cell::class.java
            else -> super.loadClass(name)
        }
    }
    private lateinit var activity: Activity
    private lateinit var stage: LinearLayout
    private lateinit var prefs: SharedPreferences
    private lateinit var originalSymbols: Properties
    private var originalIdentity: String? = null
    private var revision = 1L
    private val first = 1700000000L
    private val second = 1800000000L
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    @Before fun setUp() {
        HookRuntime.start("metadata-profile-work-runtime") { _, _ -> }
        resetRuntime()
        originalSymbols = field(HostSymbols::class.java, "resolved").get(null) as Properties
        originalIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null) as String?
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4813_IDENTITY)
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(stage)
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            setProperty(HostSymbol.VIDEO_CELL.name, Cell::class.java.name)
            setProperty("member.VIDEO_CELL.bind", "fixtureBind")
            setProperty("member.VIDEO_CELL.unselect", "fixtureUnselect")
        })
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("metadata-profile-work-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean("publish_metadata_enabled", true).putBoolean("publish_metadata_rainbow", false)
            .putString("publish_time_color", "#448AFF").putString("publish_metadata_opacity", "38")
            .putString("publish_metadata_locale", "en").commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = proxy(XposedInterface::class.java) { method, args ->
            when (method.name) {
                "log" -> null
                "hook" -> {
                    val executable = args!![0] as Executable
                    proxy(method.returnType) { option, options ->
                        when (option.name) {
                            "setExceptionMode", "setPriority" -> error("builder handled below")
                            "intercept" -> {
                                check(executable is Method)
                                check(hooks.put(executable, options!![0] as XposedInterface.Hooker) == null)
                                proxy(option.returnType) { handle, _ -> when (handle.name) {
                                    "unhook" -> null
                                    "getExecutable" -> executable
                                    else -> throw AssertionError(handle.name)
                                } }
                            }
                            else -> throw AssertionError(option.name)
                        }
                    }
                }
                else -> throw AssertionError(method.name)
            }
        } as XposedInterface
        val module = TokiModule().apply { attachFramework(framework) {} }
        PublishMetadataHook.init(module, loader, HostSymbols)
        val expected = setOf(
            Author::class.java.getDeclaredMethod("Ws", Params::class.java),
            Author::class.java.getDeclaredMethod("Y1", Any::class.java),
            Author::class.java.getDeclaredMethod("onViewCreated", View::class.java),
            Desc::class.java.getDeclaredMethod("Y1", Any::class.java),
            Desc::class.java.getDeclaredMethod("Ws", Params::class.java),
            Desc::class.java.getDeclaredMethod("onViewCreated", View::class.java),
            Desc::class.java.getDeclaredMethod("onDestroyView"),
            Desc::class.java.getDeclaredMethod("onHostDestroy"),
            Cell::class.java.getDeclaredMethod("fixtureBind", Aweme::class.java),
            Cell::class.java.getDeclaredMethod("fixtureUnselect", Boolean::class.javaPrimitiveType))
        assertEquals(expected, hooks.keys)
    }
    /** Builder fluent methods must return the same proxy, as the real API does. */
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    private fun invoke(owner: Any, name: String, vararg args: Any?, duringProceed: (() -> Unit)? = null) {
        val callbackArgs = Array<Any?>(args.size) { args[it] }
        val method = owner.javaClass.declaredMethods.single { it.name == name }
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, _ -> when (access.name) {
            "getThisObject" -> owner
            "getArgs" -> callbackArgs.toList()
            "proceed" -> { proceeded++; duringProceed?.invoke(); method.invoke(owner, *callbackArgs) }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        checkNotNull(hooks[method]) { "Unregistered callback: $method" }.intercept(chain)
        assertEquals("host original must run once", 1, proceeded)
    }
    private fun model(aid: String = "exact-4813", desc: String = "", time: Long = first, region: String? = "JP") =
        Params(Aweme(aid, desc, time, Creator(region)))
    private fun configure(enabled: Boolean) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision).putBoolean("publish_metadata_enabled", enabled).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun frame() {
        val decor = activity.window.decorView
        repeat(4) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 1080, 1920); decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }
    private fun rows(root: View): List<LinearLayout> {
        val result = mutableListOf<LinearLayout>()
        fun walk(view: View) {
            if (view is LinearLayout && view.tag is PublishMetadataRow) result += view
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(root); return result
    }
    private fun transitionAlpha(view: View) = (View::class.java.getMethod("getTransitionAlpha").invoke(view) as Number).toFloat()
    private fun occurrences(root: View, needle: String): Int {
        if (!root.isShown) return 0
        var count = if (root is TextView) Regex(Regex.escape(needle)).findAll(root.text).count() else 0
        if (root is android.view.ViewGroup) for (i in 0 until root.childCount) count += occurrences(root.getChildAt(i), needle)
        return count
    }
    private fun completeReplacement(shape: Shape): Boolean = rows(shape.outer).any { generated ->
        val controller = generated.tag as PublishMetadataRow
        val label = generated.getChildAt(0) as TextView
        val layout = label.layout
        val ancestors = generateSequence<View>(label) { it.parent as? View }.toList()
        val visible = android.graphics.Rect()
        PublishMetadataRow.format(controller.snapshot().first) != null &&
            prefs.getBoolean("publish_metadata_enabled", false) && label.isAttachedToWindow && label.isShown &&
            generated.width > 0 && generated.height > 0 && label.width > 0 && label.height > 0 &&
            ancestors.all { view -> view.alpha > 0f && transitionAlpha(view) > 0f &&
                (view.clipBounds?.let { clip ->
                    val bounds = android.graphics.Rect(0, 0, label.width, label.height)
                    if (view is android.view.ViewGroup) view.offsetDescendantRectToMyCoords(label, bounds)
                    clip.contains(bounds)
                } ?: true) } &&
            layout != null && !label.isLayoutRequested && layout.text.toString() == label.text.toString() &&
            layout.lineCount > 0 && layout.getLineEnd(layout.lineCount - 1) == label.length() &&
            label.height - label.compoundPaddingTop - label.compoundPaddingBottom >= layout.getLineBottom(layout.lineCount - 1) &&
            label.getLocalVisibleRect(visible) && visible.left <= 0 && visible.top <= 0 &&
            visible.right >= label.width && visible.bottom >= label.height &&
            (0 until layout.lineCount).all { layout.getEllipsisCount(it) == 0 &&
                layout.getLineLeft(it) >= -0.5f &&
                layout.getLineRight(it) <= label.width - label.compoundPaddingLeft - label.compoundPaddingRight + 0.5f }
    }
    private inner class Shape(carrierMode: Boolean = false) {
        val outer = LinearLayout(activity).apply { id = exact.outer; orientation = LinearLayout.VERTICAL }
        val slot = LinearLayout(activity).apply { id = exact.slot; orientation = LinearLayout.VERTICAL }
        val wrapper = LinearLayout(activity).apply { id = exact.wrapper; orientation = LinearLayout.HORIZONTAL }
        val carrier = LinearLayout(activity).apply { id = exact.carrier; orientation = LinearLayout.HORIZONTAL }
        val author = FrameLayout(activity).apply { id = exact.author }
        val strip = LinearLayout(activity).apply { id = exact.strip; orientation = LinearLayout.HORIZONTAL }
        val title = Tux(activity).apply { id = exact.nickname; text = "untouched creator" }
        val native = Tux(activity).apply { id = exact.nativeTime; text = "native relative time" }
        val dot = View(activity).apply { id = 0x7f0a82f1; visibility = View.GONE }
        val descWrapper = FrameLayout(activity).apply { id = exact.wrapper }
        val caption = LinearLayout(activity).apply { id = exact.caption; orientation = LinearLayout.VERTICAL }
        val description = TextView(activity).apply { id = exact.description; text = "host caption" }
        init {
            strip.addView(title); strip.addView(native); strip.addView(dot); author.addView(strip)
            wrapper.addView(author, LinearLayout.LayoutParams(-2, -2))
            if (carrierMode) { carrier.addView(wrapper); slot.addView(carrier) } else slot.addView(wrapper)
            caption.addView(description); descWrapper.addView(caption); slot.addView(descWrapper)
            outer.addView(slot); stage.addView(outer)
        }
        fun authorOwner() = Author().also { it.content = author; invoke(it, "onViewCreated", wrapper) }
        fun descOwner() = Desc().also { it.content = caption; invoke(it, "onViewCreated", descWrapper) }
        fun moveNative() {
            (native.parent as android.view.ViewGroup).removeView(native); carrier.addView(native)
        }
    }
    private class BoundaryRecyclerView(activity: Activity) : FrameLayout(activity)
    private fun assertNative(shape: Shape, expected: Int) {
        assertEquals("native text is never rewritten", "native relative time", shape.native.text.toString())
        assertEquals("creator is never a suffix target", "untouched creator", shape.title.text.toString())
        assertEquals(View.VISIBLE, shape.title.visibility); assertEquals(expected, shape.native.visibility)
    }
    private fun assertVisible(shape: Shape, parent: LinearLayout, time: Long = first, region: String? = "JP") {
        frame()
        val generated = rows(shape.outer).single()
        assertSame(parent, generated.parent)
        assertSame(exact, (generated.tag as PublishMetadataRow).layout)
        assertEquals(time to region, (generated.tag as PublishMetadataRow).snapshot())
        assertTrue("independent complete-layout oracle", completeReplacement(shape))
        assertTrue((generated.tag as PublishMetadataRow).hasVisibleTime())
        assertEquals(1, occurrences(shape.outer, PublishMetadataRow.format(time)!!))
        assertNative(shape, View.GONE)
    }

    private fun currentOwner(shape: Shape, kind: String): Any = when (kind) {
        "author" -> shape.authorOwner()
        "desc" -> shape.descOwner()
        else -> Cell().also { it.root = shape.outer }
    }
    private fun bindCurrent(owner: Any, value: Params?, method: String = "Y1") {
        if (owner is Cell) invoke(owner, "fixtureBind", value?.aweme)
        else invoke(owner, method, value)
    }
    private fun clearCurrent(owner: Any) {
        if (owner is Cell) invoke(owner, "fixtureUnselect", false)
        else invoke(owner, "Y1", null)
    }
    private fun worker(action: () -> Unit) {
        var failure: Throwable? = null
        Thread { try { action() } catch (error: Throwable) { failure = error } }.also { it.start(); it.join() }
        failure?.let { throw AssertionError(it) }
    }

    private fun assertPublication(shape: Shape, code: String?, work: Boolean, parent: LinearLayout? = null, seconds: Long = first) {
        frame()
        val generated = rows(shape.outer).single()
        if (parent != null) assertSame(parent, generated.parent)
        val controller = generated.tag as PublishMetadataRow
        val selection = controller.publicationSnapshot().second
        assertEquals(seconds, controller.publicationSnapshot().first)
        assertEquals(code, selection?.code)
        assertEquals(code != null && work, selection?.workRegion == true)
        val formatted = code?.let { PublishMetadataRow.formatRegion(it, "en") }
        val region = formatted?.let { if (work) "$it · Work region" else it }

        assertEquals(listOfNotNull(PublishMetadataRow.format(seconds), region).joinToString("  ·  "), generated.contentDescription.toString())
        assertEquals(0, occurrences(generated, "Work region"))
        assertEquals(1, occurrences(shape.outer, PublishMetadataRow.format(seconds)!!))
        if (formatted != null) assertEquals(1, occurrences(generated, formatted))
        assertTrue("independent complete-layout oracle", completeReplacement(shape))
        assertTrue(controller.hasVisibleTime())
        assertNative(shape, View.GONE)
    }
    private fun assertNoPublication(shape: Shape) {
        frame()
        assertTrue(rows(shape.outer).isEmpty())
        assertNative(shape, View.VISIBLE)
    }

    @Test fun currentWorkLateFillAndClearReachAllRegisteredOwnersOnPlainAndRuntimeRoots() {
        for (plain in listOf(false, true)) for (kind in listOf("author", "desc", "cell")) {
            val s = Shape()
            if (plain) s.slot.id = View.NO_ID
            val owner = currentOwner(s, kind)
            val value = model(aid = "late-$plain-$kind", desc = "caption", region = null)
            bindCurrent(owner, value)
            assertPublication(s, null, false, s.caption)
            for ((raw, expected) in listOf(" lt " to "LT", "UA" to "UA", null to null, " " to null,
                "ZZ" to null, "USA" to null, "uſ" to null, "ｃｎ" to null, "jp" to "JP")) {
                value.aweme!!.region = raw
                assertPublication(s, expected, expected != null, s.caption)
            }

            assertNull("WORK reader never fills author", value.aweme!!.author!!.region)
            clearCurrent(owner)
            assertNoPublication(s)
            value.aweme!!.region = "UA"
            assertNoPublication(s)
            stage.removeView(s.outer)
        }
    }
    @Test fun sameCodeSourceSwitchRepaintsAndDirectAuthorRemainsPriorityIncludingUnknownCode() {
        for (plain in listOf(false, true)) for (kind in listOf("author", "desc", "cell")) {
            val s = Shape()
            if (plain) s.slot.id = View.NO_ID
            val owner = currentOwner(s, kind)
            val value = model(aid = "source-$plain-$kind", desc = "caption", region = "LT")
            value.aweme!!.region = "LT"
            bindCurrent(owner, value)
            assertPublication(s, "LT", false)

            value.aweme!!.author!!.region = null
            assertPublication(s, "LT", true)
            value.aweme!!.author!!.region = "LT"
            assertPublication(s, "LT", false)
            value.aweme!!.region = "UA"
            assertPublication(s, "LT", false)
            value.aweme!!.author!!.region = "ZZ"
            assertPublication(s, "ZZ", false)
            value.aweme!!.author!!.region = "USA"
            assertPublication(s, null, false)
            value.aweme!!.author!!.region = null
            assertPublication(s, "UA", true)
            clearCurrent(owner); assertNoPublication(s); stage.removeView(s.outer)
        }
    }

    @Test fun currentWorkIdentityChangesClearAndCannotRecoverWithoutFreshVerifiedBind() {
        for (kind in listOf("author", "desc", "cell")) {
            val s = Shape(); val owner = currentOwner(s, kind)
            val value = model(aid = "identity-$kind", desc = "caption", region = null)
            val current = value.aweme!!; val creator = current.author!!
            current.region = "LT"
            bindCurrent(owner, value); assertPublication(s, "LT", true)
            current.author = Creator(null, creator.uid)
            assertPublication(s, null, false)
            current.author = creator; assertPublication(s, null, false)
            bindCurrent(owner, value); assertPublication(s, "LT", true)
            creator.uid = "changed"; assertPublication(s, null, false)
            creator.uid = "fixture-author"; assertPublication(s, null, false)

            bindCurrent(owner, value); assertPublication(s, "LT", true)
            current.aid = "reused-aid"; assertPublication(s, null, false)
            current.aid = "identity-$kind"; assertPublication(s, null, false)
            bindCurrent(owner, value); assertPublication(s, "LT", true)
            current.author = null; assertPublication(s, null, false)
            current.author = creator; assertPublication(s, null, false)
            bindCurrent(owner, value); assertPublication(s, "LT", true)
            if (kind != "cell") {
                value.aweme = Aweme(current.aid, "caption", first, creator, "UA")
                assertPublication(s, null, false)
                value.aweme = current; assertPublication(s, null, false)
                bindCurrent(owner, value); assertPublication(s, "LT", true)
            }
            clearCurrent(owner); assertNoPublication(s); stage.removeView(s.outer)
        }
    }

    @Test fun workSlotFallbackPromotionAndReparentKeepSourceWithTheCurrentBinding() {
        for (kind in listOf("author", "desc", "cell")) {
            val s = Shape(carrierMode = true); s.descWrapper.visibility = View.GONE
            val owner = currentOwner(s, kind)
            val value = model(aid = "promotion-$kind", region = null)
            value.aweme!!.region = "LT"
            bindCurrent(owner, value)
            val fallback = rows(s.outer).single().parent as LinearLayout
            assertTrue(PublishMetadataRow.isAuthorFallback(fallback))
            assertSame(s.slot, fallback.parent); assertPublication(s, "LT", true, fallback)
            s.moveNative(); assertPublication(s, "LT", true, fallback)
            value.aweme!!.region = "UA"; assertPublication(s, "UA", true, fallback)

            s.descWrapper.visibility = View.VISIBLE
            assertPublication(s, "UA", true, s.caption)
            assertNull(fallback.parent)
            value.aweme!!.author!!.region = "UA"
            assertPublication(s, "UA", false, s.caption)
            value.aweme!!.author!!.region = null; value.aweme!!.region = null
            assertPublication(s, null, false, s.caption)
            clearCurrent(owner); assertNoPublication(s); stage.removeView(s.outer)
        }
    }
    @Test fun independentDetailNeverBorrowsAnotherWorkEvenWithSameAuthorUid() {
        val one = Shape(); val two = Shape()
        val firstOwner = one.authorOwner(); val nextOwner = two.descOwner()
        val seen = model(aid = "profile-seen", desc = "caption", region = null)
        val detail = model(aid = "detail-current", desc = "caption", region = null)

        seen.aweme!!.region = "LT"
        bindCurrent(firstOwner, seen); bindCurrent(nextOwner, detail)
        assertPublication(one, "LT", true); assertPublication(two, null, false)
        seen.aweme!!.region = "UA"
        assertPublication(one, "UA", true); assertPublication(two, null, false)
        detail.aweme!!.region = "JP"; assertPublication(two, "JP", true)
        val replacement = model(aid = "detail-next", desc = "caption", region = null)
        bindCurrent(nextOwner, replacement); assertPublication(two, null, false)
        detail.aweme!!.region = "LT"; assertPublication(two, null, false)
        clearCurrent(firstOwner); clearCurrent(nextOwner)
        assertNoPublication(one); assertNoPublication(two)
    }

    @Test fun sameAidSlotsKeepLatestTrueWorkBindAndReelectSurvivorWithoutBorrowing() {
        val one = Shape(); val two = Shape()
        val oldOwner = one.descOwner(); val latestOwner = two.descOwner()
        val old = model(aid = "shared-aid", desc = "caption", region = null)
        val latest = model(aid = "shared-aid", desc = "caption", region = null)
        old.aweme!!.region = "LT"; latest.aweme!!.region = "UA"
        bindCurrent(oldOwner, old); assertPublication(one, "LT", true)
        bindCurrent(latestOwner, latest); assertPublication(two, "UA", true)
        assertNoPublication(one)
        old.aweme!!.region = "JP"
        repeat(4) { assertPublication(two, "UA", true); assertNoPublication(one) }

        latest.aweme!!.author!!.region = "UA"
        assertPublication(two, "UA", false); assertNoPublication(one)
        invoke(latestOwner, "onDestroyView")
        assertPublication(one, "JP", true); assertNoPublication(two)
        val next = model(aid = "new-work", desc = "caption", region = null)
        bindCurrent(oldOwner, next); assertPublication(one, null, false)
        old.aweme!!.region = "LT"
        invoke(latestOwner, "onViewCreated", two.descWrapper)
        assertPublication(one, null, false); assertNoPublication(two)
        clearCurrent(oldOwner); assertNoPublication(one)
    }

    @Test fun queuedAndNestedCallbacksCannotRestoreAnOldWorkRegion() {
        for (kind in listOf("author", "desc", "cell")) {
            val s = Shape(); val owner = currentOwner(s, kind)
            val old = model(aid = "queued-old-$kind", desc = "caption", region = null)
            val fresh = model(aid = "queued-fresh-$kind", desc = "caption", region = null)
            old.aweme!!.region = "LT"
            worker { bindCurrent(owner, old) }
            bindCurrent(owner, fresh)
            old.aweme!!.region = "UA"
            shadowOf(Looper.getMainLooper()).idle(); assertPublication(s, null, false)
            fresh.aweme!!.region = "JP"; assertPublication(s, "JP", true)
            val nested = model(aid = "nested-$kind", desc = "caption", region = null)
            nested.aweme!!.region = "LT"

            if (owner is Cell) invoke(owner, "fixtureBind", old.aweme, duringProceed = { bindCurrent(owner, nested) })
            else invoke(owner, "Y1", old, duringProceed = { bindCurrent(owner, nested, "Ws") })
            assertPublication(s, "LT", true)
            old.aweme!!.region = "UA"; fresh.aweme!!.region = "UA"
            assertPublication(s, "LT", true)
            clearCurrent(owner); assertNoPublication(s); stage.removeView(s.outer)
        }
    }

    @Test fun workLifecycleConfigDetachNullAndDisposeCannotResurrectRetiredCountry() {
        for (kind in listOf("author", "desc", "cell")) {
            val s = Shape(); val owner = currentOwner(s, kind)
            val value = model(aid = "life-$kind", desc = "caption", region = null)
            value.aweme!!.region = "LT"
            bindCurrent(owner, value); assertPublication(s, "LT", true)
            configure(false); value.aweme!!.region = "UA"; frame()
            assertEquals(View.GONE, rows(s.outer).single().visibility); assertNative(s, View.VISIBLE)
            configure(true); assertPublication(s, "UA", true)
            stage.removeView(s.outer); value.aweme!!.region = null
            stage.addView(s.outer)
            if (owner is Cell) bindCurrent(owner, value)

            else invoke(owner, "onViewCreated", if (owner is Author) s.wrapper else s.descWrapper)
            assertPublication(s, null, false)
            value.aweme!!.region = "LT"; assertPublication(s, "LT", true)
            clearCurrent(owner); assertNoPublication(s)
            value.aweme!!.region = "UA"; assertNoPublication(s)
            bindCurrent(owner, value); assertPublication(s, "UA", true)
            PublishMetadataHook.disposeRows(); assertNoPublication(s)
            value.aweme!!.region = "LT"; configure(false); configure(true)
            assertNoPublication(s); stage.removeView(s.outer)
        }
    }

    @Test fun workDestroyCancelsDetachedAndQueuedDescriptionBindings() {
        for (callback in listOf("onDestroyView", "onHostDestroy")) {
            val s = Shape(); val owner = s.descOwner()
            val value = model(aid = callback, desc = "caption", region = null)
            value.aweme!!.region = "LT"
            bindCurrent(owner, value); assertPublication(s, "LT", true)
            worker { bindCurrent(owner, value, "Ws") }
            stage.removeView(s.outer); invoke(owner, callback)
            shadowOf(Looper.getMainLooper()).idle()
            value.aweme!!.region = "UA"; stage.addView(s.outer)
            invoke(owner, "onViewCreated", s.descWrapper)
            assertNoPublication(s); stage.removeView(s.outer)
        }
    }

    @Test fun workCountryPrefixKeepsRealFlagThroughLocaleRainbowAndRowMigration() {
        val s = Shape(); val owner = s.authorOwner()
        val value = model(aid = "flag-work", region = null)
        value.aweme!!.region = "JP"
        bindCurrent(owner, value); assertPublication(s, "JP", true)
        for (tag in listOf("en", "zh-Hans")) for (rainbow in listOf(false, true)) {
            assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
                .putString("publish_metadata_locale", tag).putBoolean("publish_metadata_rainbow", rainbow).commit())
            shadowOf(Looper.getMainLooper()).idle()
            for (fallback in listOf(false, true, false)) {
                s.descWrapper.visibility = if (fallback) View.GONE else View.VISIBLE
                frame()

                val generated = rows(s.outer).single()
                val country = PublishMetadataRow.formatRegion("JP", tag)!!
                val marked = country + if (tag.startsWith("zh")) " · 作品地区" else " · Work region"
                assertEquals(PublishMetadataRow.format(first) + "  ·  " + marked, generated.contentDescription.toString())
                val labels = (0 until generated.childCount).map { generated.getChildAt(it) as TextView }.filter { it.visibility == View.VISIBLE }
                val icons = labels.flatMap { label ->
                    val text = label.text as? android.text.Spanned
                    text?.getSpans(0, text.length, RegionIconSpan::class.java)?.toList() ?: emptyList()
                }
                assertEquals("one real icon despite source suffix", 1, icons.size)

                assertEquals("JP", icons.single().countryCode)
                assertTrue(icons.single().bitmap.sameAs(RegionFlagAssets().bitmap(activity, "JP")!!))
                val countryLabel = labels.single { it.text.contains(country) }
                val countryStart = countryLabel.text.indexOf(country)
                val tail = countryLabel.text.subSequence(countryStart, countryLabel.length()).toString()
                assertTrue(tail, tail.startsWith(country))
                assertTrue(completeReplacement(s)); assertNative(s, View.GONE)
                assertEquals(first to CurrentWorkRegion.Selection("JP", true), (generated.tag as PublishMetadataRow).publicationSnapshot())
            }
        }
        clearCurrent(owner); assertNoPublication(s)
    }

    @After fun tearDown() {
        try { resetRuntime() } finally {
            field(HostSymbols::class.java, "resolved").set(null, originalSymbols)
            field(HostSymbols::class.java, "verifiedIdentity").set(null, originalIdentity)
            activity.finish()
        }
    }
    private fun resetRuntime() {
        shadowOf(Looper.getMainLooper()).idle()
        val resources = field(HookRuntime::class.java, "resources").get(null) as MutableMap<*, *>
        resources.values.toList().forEach { owned ->
            (owned as List<*>).toList().asReversed().forEach { (it as AutoCloseable).close() }
        }
        PublishMetadataHook.disposeRows()
        shadowOf(Looper.getMainLooper()).idle()
        for (name in listOf("resources", "handles", "scopes"))
            (field(HookRuntime::class.java, name).get(null) as MutableMap<*, *>).clear()
        (field(HookRuntime::class.java, "features").get(null) as Bundle).remove("PublishMetadataHook")
        val preferenceListener = field(ConfigClient::class.java, "preferenceListener").get(null)
            as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(ConfigClient::class.java, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)
            ?.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        hooks.clear()
    }
}
