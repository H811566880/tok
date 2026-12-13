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
class PublishMetadata4813RuntimeTest {
    class Creator(var region: String?, var uid: String? = "fixture-author")
    class Aweme(var aid: String?, val desc: String?, val createTime: Long, var author: Creator?)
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
        HookRuntime.start("metadata-4813-runtime") { _, _ -> }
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
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("metadata-4813-runtime", Context.MODE_PRIVATE)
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
    @Test fun registered4813AuthorDescriptionAndCellMountUpdateClearThroughInitCallbacks() {
        for (kind in listOf("author", "desc", "cell")) {
            val s = Shape()
            val owner: Any = when (kind) { "author" -> s.authorOwner(); "desc" -> s.descOwner(); else -> Cell().also { it.root = s.outer } }
            val method = if (kind == "cell") "fixtureBind" else "Y1"
            val value = model(aid = "caption-$kind", desc = "caption")
            invoke(owner, method, if (owner is Cell) value.aweme else value)
            assertEquals(1, rows(s.outer).size); assertNative(s, View.VISIBLE)
            assertFalse(completeReplacement(s)); assertVisible(s, s.caption)
            val generated = rows(s.outer).single()
            val next = model(aid = "caption-$kind", desc = "caption", time = second, region = "UA")
            invoke(owner, if (owner is Cell) method else "Ws", if (owner is Cell) next.aweme else next)
            assertSame(generated, rows(s.outer).single()); assertVisible(s, s.caption, second, "UA")
            assertEquals(0, occurrences(s.outer, PublishMetadataRow.format(first)!!))
            invoke(owner, method, null); frame()
            assertTrue(rows(s.outer).isEmpty()); assertNative(s, View.VISIBLE)
            assertEquals("host caption", s.description.text.toString())
            assertEquals(1, s.caption.childCount); stage.removeView(s.outer)
        }
    }

    @Test fun registered4813FallbackCaptionPromotionWaitsForVisibleReplacementAndNeverDuplicates() {
        val s = Shape(); s.descWrapper.visibility = View.GONE
        val author = s.authorOwner(); invoke(author, "Ws", model(aid = "promotion"))
        val fallback = rows(s.outer).single().parent as LinearLayout
        assertTrue(PublishMetadataRow.isAuthorFallback(fallback)); assertSame(s.slot, fallback.parent)
        assertEquals(s.slot.indexOfChild(s.wrapper) + 1, s.slot.indexOfChild(fallback))
        assertNative(s, View.VISIBLE); assertFalse(completeReplacement(s)); assertVisible(s, fallback)
        val retired = rows(s.outer).single()
        s.descWrapper.visibility = View.VISIBLE; s.caption.alpha = 0f
        val desc = s.descOwner(); invoke(desc, "Y1", model(aid = "promotion"))
        assertEquals(1, rows(s.outer).size); assertSame(s.caption, rows(s.outer).single().parent)
        assertNull(retired.parent); assertNull(fallback.parent); assertNative(s, View.VISIBLE)
        frame(); assertFalse(completeReplacement(s)); assertNative(s, View.VISIBLE)
        s.caption.alpha = 1f; assertVisible(s, s.caption)
        repeat(3) { invoke(author, "Y1", model(aid = "promotion")); assertVisible(s, s.caption) }
        assertEquals(1, rows(s.outer).size)
        configure(false); assertNative(s, View.VISIBLE); assertFalse(completeReplacement(s))
        configure(true); assertVisible(s, s.caption)
        PublishMetadataHook.disposeRows(); frame(); assertTrue(rows(s.outer).isEmpty()); assertNative(s, View.VISIBLE)
    }

    @Test fun registered4813CarrierReparentBeforeAndAfterBindPreservesNativeIdentity() {
        for (moveBefore in listOf(false, true)) {
            val s = Shape(carrierMode = true); s.descWrapper.visibility = View.GONE
            val owner = s.authorOwner()
            if (moveBefore) s.moveNative()
            val nativeParams = s.native.layoutParams; val titleParams = s.title.layoutParams
            invoke(owner, "Ws", model(aid = "carrier-$moveBefore"))
            val fallback = rows(s.outer).single().parent as LinearLayout
            assertTrue(PublishMetadataRow.isAuthorFallback(fallback)); assertSame(s.slot, fallback.parent)
            assertEquals(s.slot.indexOfChild(s.carrier) + 1, s.slot.indexOfChild(fallback))
            assertNative(s, View.VISIBLE); assertVisible(s, fallback)
            if (!moveBefore) { s.moveNative(); frame() }
            assertSame(s.carrier, s.native.parent)
            assertSame(s.slot, PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, s.native, s.strip, exact))
            invoke(owner, "Y1", model(aid = "carrier-$moveBefore")); assertVisible(s, fallback)
            if (moveBefore) assertSame(nativeParams, s.native.layoutParams)
            assertSame(titleParams, s.title.layoutParams)
            s.descWrapper.visibility = View.VISIBLE; assertVisible(s, s.caption)
            assertNull(fallback.parent); assertEquals(1, rows(s.outer).size)
            invoke(owner, "Y1", null); frame(); assertTrue(rows(s.outer).isEmpty()); assertNative(s, View.VISIBLE)
            stage.removeView(s.outer)
        }
    }

    @Test fun registered4813ReparentRejectsForeignOwnerFieldsAndUnknownCarrier() {
        for (fault in listOf("nickname", "native", "strip", "container", "carrier", "vertical-carrier")) {
            val s = Shape(carrierMode = true); s.descWrapper.visibility = View.GONE
            val owner = s.authorOwner(); s.moveNative()
            when (fault) {
                "nickname" -> owner.LLJLILLLLZIIL = Tux(activity).apply { id = exact.nickname }
                "native" -> owner.LLJLL = Tux(activity).apply { id = exact.nativeTime }
                "strip" -> owner.LLL = LinearLayout(activity).apply { id = exact.strip }
                "container" -> owner.container = FrameLayout(activity).apply { id = exact.wrapper }
                "carrier" -> s.carrier.id = PublishMetadataLayoutSpec.LEGACY.carrier
                "vertical-carrier" -> s.carrier.orientation = LinearLayout.VERTICAL
            }
            invoke(owner, "Ws", model(aid = "foreign-$fault")); frame()
            assertTrue("no row for $fault", rows(s.outer).isEmpty()); assertNative(s, View.VISIBLE)
            assertSame(s.carrier, s.native.parent); assertEquals(2, s.slot.childCount)
            invoke(owner, "Y1", null); stage.removeView(s.outer)
        }
    }

    @Test fun registered4813MixedTreesDuplicatesAndBoundariesCannotHideNative() {
        for (fault in listOf("old-caption", "old-native", "duplicate-native", "duplicate-caption", "duplicate-author", "wrong-title", "list")) {
            val s = Shape(); val owner = s.authorOwner()
            when (fault) {
                "old-caption" -> s.caption.id = PublishMetadataLayoutSpec.LEGACY.caption
                "old-native" -> { s.native.id = PublishMetadataLayoutSpec.LEGACY.nativeTime; s.descWrapper.visibility = View.GONE }
                "duplicate-native" -> s.strip.addView(Tux(activity).apply { id = exact.nativeTime })
                "duplicate-caption" -> s.slot.addView(LinearLayout(activity).apply { id = exact.caption; orientation = LinearLayout.VERTICAL })
                "duplicate-author" -> s.slot.addView(FrameLayout(activity).apply { id = exact.author })
                "wrong-title" -> { s.strip.removeView(s.title); s.strip.addView(FrameLayout(activity).apply { id = exact.nickname }) }
                "list" -> s.slot.addView(BoundaryRecyclerView(activity))
            }
            invoke(owner, "Ws", model(aid = "invalid-$fault", desc = if (fault == "old-native") "" else "caption")); frame()
            assertTrue("registered callback rejects $fault", rows(s.outer).isEmpty()); assertNative(s, View.VISIBLE)
            invoke(owner, "Y1", null); stage.removeView(s.outer)
        }
    }

    @Test fun registered4813AdjacentVideoNeverBorrowsAnotherRowsVisibility() {
        val firstShape = Shape(); val secondShape = Shape()
        secondShape.descWrapper.visibility = View.GONE
        val firstOwner = firstShape.authorOwner(); val secondOwner = secondShape.authorOwner()
        invoke(firstOwner, "Ws", model(aid = "first-video", desc = "caption")); assertVisible(firstShape, firstShape.caption)
        invoke(secondOwner, "Ws", model(aid = "second-video", time = second, region = "UA"))
        val fallback = rows(secondShape.outer).single().parent as LinearLayout
        fallback.alpha = 0f; frame()
        assertVisible(firstShape, firstShape.caption)
        assertFalse(completeReplacement(secondShape)); assertNative(secondShape, View.VISIBLE)
        assertEquals(1, rows(firstShape.outer).size); assertEquals(1, rows(secondShape.outer).size)
        fallback.alpha = 1f; assertVisible(secondShape, fallback, second, "UA")
        invoke(firstOwner, "Y1", null); frame()
        assertTrue(rows(firstShape.outer).isEmpty()); assertNative(firstShape, View.VISIBLE)
        assertVisible(secondShape, fallback, second, "UA")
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
