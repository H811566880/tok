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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Production-init callbacks for the exact 48.3.3 photo author/description ABI. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PublishMetadata4833RuntimeTest {
    class Creator(val region: String?, val uid: String? = "fixture-author")
    class Aweme(val aid: String?, val desc: String?, val createTime: Long, val author: Creator?)
    class Params(val aweme: Aweme?)
    class Tux(context: Context) : TextView(context)
    open class UI {
        var container: View? = null
        fun getContainerView(): View? = container
    }
    open class Slot : UI() {
        var content: View? = null
        fun getContentView(): View? = content
    }
    open class Base : Slot()
    class Author : Base() {
        @JvmField var LLJZIJLIL: Tux? = null
        @JvmField var LLJZ: Tux? = null
        @JvmField var LLLI: View? = null
        fun pu(item: Params?) = Unit
        fun c2(item: Any?) = Unit
        fun Kn(): View? = getContainerView()
    }
    class Desc : Base() {
        fun pu(item: Params?) = Unit
        fun c2(item: Any?) = Unit
        fun Kn(): View? = getContainerView()
        fun onViewCreated(view: View) { container = view }
        fun onDestroyView() { container = null; content = null }
        fun onHostDestroy() { container = null; content = null }
    }
    class Cell {
        var root: View? = null
        fun getRootView(): View? = root
        fun LJFF(item: Aweme?) = Unit
        fun su(selected: Boolean) = Unit
    }

    private val spec = PublishMetadataLayoutSpec.EXACT_4833
    // c2 is both authorCreate and authorUpdate in the pinned 4833 contract.
    private val hooks = linkedMapOf<Method, MutableList<XposedInterface.Hooker>>()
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

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }

    @Before fun setUp() {
        HookRuntime.start("metadata-4833-runtime") { _, _ -> }
        resetRuntime()
        originalSymbols = field(HostSymbols::class.java, "resolved").get(null) as Properties
        originalIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null) as String?
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4833_IDENTITY)
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            setProperty(HostSymbol.VIDEO_CELL.name, Cell::class.java.name)
            setProperty("member.VIDEO_CELL.bind", "LJFF")
            setProperty("member.VIDEO_CELL.unselect", "su")
        })
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(stage)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("metadata-4833-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, 1)
            .putBoolean("publish_metadata_enabled", true).putBoolean("publish_metadata_rainbow", false)
            .putString("publish_time_color", "#448AFF").putString("publish_metadata_locale", "en").commit())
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
                                hooks.getOrPut(executable) { mutableListOf() }
                                    .add(options!![0] as XposedInterface.Hooker)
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
        assertEquals(1, hooks[Author::class.java.getDeclaredMethod("pu", Params::class.java)]?.size)
    }

    /** Builder fluent methods must return the same proxy, as the real API does. */
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }

    private fun invokeCellBind(owner: Cell, value: Aweme) {
        val method = Cell::class.java.getDeclaredMethod("LJFF", Aweme::class.java)
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, _ -> when (access.name) {
            "getThisObject" -> owner
            "getArgs" -> listOf(value)
            "proceed" -> { proceeded++; method.invoke(owner, value) }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        checkNotNull(hooks[method]?.single()).intercept(chain)
        assertEquals("host original cell bind must run once", 1, proceeded)
    }

    private fun invokeAuthorPu(owner: Author, value: Params) {
        val method = Author::class.java.getDeclaredMethod("pu", Params::class.java)
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, _ -> when (access.name) {
            "getThisObject" -> owner
            "getArgs" -> listOf(value)
            "proceed" -> { proceeded++; method.invoke(owner, value) }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        checkNotNull(hooks[method]?.single()).intercept(chain)
        assertEquals("host original author pu must run once", 1, proceeded)
    }

    private fun vertical(id: Int) = LinearLayout(activity).apply {
        this.id = id
        orientation = LinearLayout.VERTICAL
    }

    private inner class PhotoShape(
        val slotToCellEdges: Int,
        val hasNative: Boolean = true,
        val nativeInNestedCarrier: Boolean = false,
    ) {
        val cell = FrameLayout(activity)
        val outer = vertical(spec.outer)
        val slot = vertical(spec.slot)
        val authorWrapper = LinearLayout(activity).apply {
            id = spec.wrapper
            orientation = LinearLayout.HORIZONTAL
        }
        val nativeCarrier = LinearLayout(activity).apply {
            id = spec.nativeCarrier
            orientation = LinearLayout.HORIZONTAL
        }
        val author = FrameLayout(activity).apply { id = spec.author }
        val strip = LinearLayout(activity).apply {
            id = spec.strip
            orientation = LinearLayout.HORIZONTAL
        }
        val nickname = Tux(activity).apply { id = spec.nickname; text = "photo creator" }
        val native = Tux(activity).apply { id = spec.nativeTime; text = "native relative time" }
        val caption = vertical(spec.caption).apply {
            addView(TextView(activity).apply { id = spec.description; text = "" })
        }
        val owner = Author()
        val cellOwner = Cell()

        init {
            require(slotToCellEdges >= 2)
            strip.addView(nickname)
            author.addView(strip)
            authorWrapper.addView(author)
            if (hasNative && !nativeInNestedCarrier) authorWrapper.addView(native)
            if (nativeInNestedCarrier) {
                nativeCarrier.addView(authorWrapper)
                if (hasNative) nativeCarrier.addView(native)
            }
            val captionWrapper = FrameLayout(activity).apply {
                id = spec.wrapper
                visibility = View.GONE
                addView(caption)
            }
            slot.addView(if (nativeInNestedCarrier) nativeCarrier else authorWrapper)
            slot.addView(captionWrapper)
            outer.addView(slot)
            var cellContent: ViewGroup = outer
            repeat(slotToCellEdges - 2) {
                cellContent = FrameLayout(activity).apply { addView(cellContent) }
            }
            cell.addView(cellContent)
            stage.addView(cell)
            cellOwner.root = cell
            owner.container = cell
            owner.content = author
            owner.LLJZ = nickname
            owner.LLJZIJLIL = native.takeIf { hasNative }
            owner.LLLI = strip
        }
    }

    private fun frame() {
        val decor = activity.window.decorView
        repeat(4) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 1080, 1920)
            decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }

    private fun rows(view: View): List<PublishMetadataRow> = buildList {
        (view.tag as? PublishMetadataRow)?.let(::add)
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(rows(view.getChildAt(i)))
    }

    @Test fun registered4833BlankPhotoWithoutNativeTimeMountsThroughAuthorPu() {
        val shape = PhotoShape(slotToCellEdges = 6, hasNative = false)
        invokeAuthorPu(shape.owner, Params(Aweme("blank-photo-no-native", "", 1700000000L, Creator("JP"))))
        shadowOf(Looper.getMainLooper()).idle()
        frame()

        val row = rows(shape.cell).single()
        assertEquals(1700000000L, row.snapshot().first)
        assertTrue("publication time must be visible without a native timestamp", row.hasVisibleTime())
        assertEquals("photo creator", shape.nickname.text.toString())
    }

    @Test fun registered4833BlankPhotoWithoutNativeTimeMountsThroughCellBind() {
        val shape = PhotoShape(slotToCellEdges = 6, hasNative = false)
        invokeCellBind(shape.cellOwner, Aweme("blank-photo-cell-no-native", "", 1700000000L, Creator("JP")))
        shadowOf(Looper.getMainLooper()).idle()
        frame()

        val row = rows(shape.cell).single()
        assertEquals(1700000000L, row.snapshot().first)
        assertTrue("publication time must be visible through cellBind without a native timestamp", row.hasVisibleTime())
        assertEquals("photo creator", shape.nickname.text.toString())
    }

    @Test fun registered4833PhotoWithNativeTimeInObservedNestedCarrierResolvesExactSlot() {
        val shape = PhotoShape(slotToCellEdges = 6, nativeInNestedCarrier = true)
        assertSame("observed nested carrier must remain within the exact photo slot",
            shape.slot, PublishMetadataRow.runtimeSlot(shape.author, spec))
    }

    @Test fun registered4833PhotoRejectsNativeTimestampAsUnrelatedSlotSibling() {
        val shape = PhotoShape(slotToCellEdges = 6, hasNative = false)
        shape.slot.addView(shape.native)

        assertNull("native timestamp outside the exact author wrapper/carrier must not match",
            PublishMetadataRow.exact4833PhotoSlot(shape.author, shape.native, spec))
    }

    @Test fun registered4833PhotoBlankCaptionMountsThroughOfficialCellBindWithShallowCell() {
        assertCellBindMountsVisibleRow(slotToCellEdges = 2)
    }

    @Test fun registered4833PhotoBlankCaptionMountsThroughOfficialCellBindAcrossOrdinaryCellWrappers() {
        // The release cell resolver explicitly supports ordinary wrappers up to depth 32.
        assertCellBindMountsVisibleRow(slotToCellEdges = 6)
    }

    private fun assertCellBindMountsVisibleRow(slotToCellEdges: Int) {
        val shape = PhotoShape(slotToCellEdges)
        assertSame("the downstream slot remains valid at depth=$slotToCellEdges",
            shape.slot, PublishMetadataRow.runtimeSlot(shape.author, spec))

        invokeCellBind(shape.cellOwner, Aweme("blank-photo-$slotToCellEdges", "", 1700000000L, Creator("JP")))
        shadowOf(Looper.getMainLooper()).idle()
        frame()

        val generated = rows(shape.cell)
        assertEquals("official cell bind must mount a visible row at slot-to-cell depth=$slotToCellEdges", 1, generated.size)
        val row = generated.single()
        assertSame(shape.slot, (row.row.parent as View).parent)
        assertEquals(1700000000L to "JP", row.snapshot())
        assertEquals(View.VISIBLE, row.row.visibility)
        assertTrue("generated publication time must be completely visible at depth=$slotToCellEdges", row.hasVisibleTime())
        assertEquals(View.GONE, shape.native.visibility)
        assertEquals("native relative time", shape.native.text.toString())
        assertEquals("photo creator", shape.nickname.text.toString())
    }

    @After fun tearDown() {
        try {
            resetRuntime()
        } finally {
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
        val features = field(HookRuntime::class.java, "features").get(null) as Bundle
        features.remove("PublishMetadataHook")
        features.remove("LayoutCleanupHook")
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null)
            as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(ConfigClient::class.java, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)
            ?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote"))
            field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        hooks.clear()
    }
}
