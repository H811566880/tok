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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.meiyongai.toki.model.LayoutElement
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

/** Enter through production init/install using ABI-specific fixtures; pinned-Dex suites verify each host contract. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PublishMetadata4821RuntimeTest {
    class User(val region: String?, val uid: String? = "author")
    class Aweme(val aid: String?, val desc: String?, val createTime: Long, val author: User?)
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
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLLF: View? = null
        fun Mt(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun tt(item: Params?) = Unit
        fun d2(item: Any?) = Unit
        fun Un(): View? = getContainerView()
        fun Zn(): View? = getContainerView()
        fun onViewCreated(view: View) { container = view }
    }
    class Desc : Base() {
        fun Mt(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun tt(item: Params?) = Unit
        fun d2(item: Any?) = Unit
        fun Un(): View? = getContainerView()
        fun Zn(): View? = getContainerView()
        fun onViewCreated(view: View) { container = view }
        fun onDestroyView() { container = null; content = null }
        fun onHostDestroy() { container = null; content = null }
    }
    open class Cell {
        var root: View? = null
        fun getRootView(): View? = root
        // Real 48.2.1 VIDEO_CELL methods, not supplementary fixture-only callbacks.
        open fun LJFF(item: Aweme?) = Unit
        fun su(selected: Boolean) = Unit
    }
    open class BaseSimpleFeedViewCell : Cell() {
        var photoBindDelegations = 0
        override fun LJFF(item: Aweme?) { super.LJFF(item); photoBindDelegations++ }
    }
    class FeedPhotosHolder : BaseSimpleFeedViewCell()
    class ViewPagerFixture(context: Context) : FrameLayout(context)
    class Live {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJZ = "live"
        @JvmField var LLJJJ = 8388627
        fun getTag() = LLJZ
        fun x2(context: Context): View? = LLJJJIL
        fun LJIIL(enabled: Boolean) = Unit
        fun onDestroyView() = Unit
    }
    class PreviousDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class WrongLive {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJZ = "live"
        @JvmField var LLJJJ = 8388627
        fun getTag() = LLJZ
        fun x2(context: Context): ImageView? = LLJJJIL // Real ABI returns View, not ImageView.
        fun LJIIL(enabled: Boolean) = Unit
        fun onDestroyView() = Unit
    }
    private val hooks = linkedMapOf<Method, XposedInterface.Hooker>()
    private val diagnosticEvents = mutableListOf<String>()
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            "com.ss.android.ugc.aweme.profile.model.User" -> User::class.java
            "com.ss.android.ugc.aweme.feed.model.Aweme" -> Aweme::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem" -> Desc::class.java
            "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem" -> Author::class.java
            "com.bytedance.tux.input.TuxTextView" -> Tux::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> Base::class.java
            "com.bytedance.assem.arch.reused.ReusedUISlotAssem" -> Slot::class.java
            "com.bytedance.assem.arch.reused.ReusedUIAssem" -> UI::class.java
            LayoutLiveEntry4813.TYPE -> Live::class.java
            Cell::class.java.name -> Cell::class.java
            else -> super.loadClass(name)
        }
    }
    private lateinit var activity: Activity
    private lateinit var stage: LinearLayout
    private lateinit var prefs: SharedPreferences
    private lateinit var symbols: Properties
    private var identity: Any? = null
    private var revision = 1L
    private lateinit var module: TokiModule
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    @Before fun setUp() {
        diagnosticEvents.clear()
        HookRuntime.start("metadata-live-4821-runtime") { tag, message -> diagnosticEvents += "$tag $message" }
        reset()
        symbols = field(HostSymbols::class.java, "resolved").get(null) as Properties
        identity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4821_IDENTITY)
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            setProperty(HostSymbol.VIDEO_CELL.name, Cell::class.java.name)
            setProperty("member.VIDEO_CELL.bind", "LJFF")
            setProperty("member.VIDEO_CELL.unselect", "su")
        })
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(stage)
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("metadata-live-4821-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean("publish_metadata_enabled", true).putBoolean("publish_metadata_rainbow", false)
            .putString("publish_time_color", "#448AFF").putString("publish_metadata_locale", "en")
            .putBoolean(LayoutElement.TOP_LIVE.key, true).commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = proxy(XposedInterface::class.java) { method, args ->
            when (method.name) {
                "log" -> null
                "hook" -> {
                    val executable = args!![0] as Executable
                    proxy(method.returnType) { option, options ->
                        when (option.name) {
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
        module = TokiModule().apply { attachFramework(framework) {} }
    }
    private fun invoke(owner: Any, name: String, vararg args: Any?): Any? {
        val method = hooks.keys.singleOrNull { it.name == name && it.declaringClass.isAssignableFrom(owner.javaClass) }
            ?: generateSequence(owner.javaClass as Class<*>?) { it.superclass }
                .flatMap { it.declaredMethods.asSequence() }.single { it.name == name }
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, _ -> when (access.name) {
            "getThisObject" -> owner
            "getArgs" -> args.toList()
            "proceed" -> { proceeded++; method.invoke(owner, *args) }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        val result = checkNotNull(hooks[method]) { "Unregistered real callback: $method" }.intercept(chain)
        assertEquals(1, proceeded)
        return result
    }
    private fun configure(key: String, enabled: Boolean) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision).putBoolean(key, enabled).commit())
        shadowOf(Looper.getMainLooper()).idle()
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
    @Test fun publicEntrypointsRejectMixedMetadataOrWrongLiveReturnBeforeHookingAnything() {
        val mixed = object : ClassLoader(loader) {
            override fun loadClass(name: String): Class<*> = if (name == "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem")
                PreviousDesc::class.java else super.loadClass(name)
        }
        assertTrue(runCatching { PublishMetadataHook.init(module, mixed, HostSymbols) }.isFailure)
        assertTrue(hooks.isEmpty())
        val wrongLive = object : ClassLoader(loader) {
            override fun loadClass(name: String): Class<*> = if (name == LayoutLiveEntry4813.TYPE)
                WrongLive::class.java else super.loadClass(name)
        }
        assertTrue(runCatching { LayoutLiveEntry4813.install(module, wrongLive, "LayoutCleanupHook") }.isFailure)
        assertTrue(hooks.isEmpty())
        field(HostSymbols::class.java, "verifiedIdentity").set(null, "unknown")
        LayoutLiveEntry4813.install(module, object : ClassLoader(loader) {
            override fun loadClass(name: String): Class<*> = error("Unknown identity must not load host: $name")
        }, "LayoutCleanupHook")
        assertTrue(hooks.isEmpty())
    }
    // Exact local shape measured in the user's 48.2.3 mount log: dcb > mxl >
    // gg9(HORIZONTAL) > bl0 > wfw(HORIZONTAL), with a separate gg9 caption wrapper.
    private fun mount4823(author: FrameLayout, caption: LinearLayout? = null): LinearLayout {
        val spec = PublishMetadataLayoutSpec.EXACT_4823
        val outer = LinearLayout(activity).apply { id = spec.outer; orientation = LinearLayout.VERTICAL }
        val slot = LinearLayout(activity).apply { id = spec.slot; orientation = LinearLayout.VERTICAL }
        val wrapper = LinearLayout(activity).apply { id = spec.wrapper; orientation = LinearLayout.HORIZONTAL }
        wrapper.addView(author); slot.addView(wrapper)
        if (caption != null) slot.addView(FrameLayout(activity).apply {
            id = spec.wrapper; visibility = View.GONE; addView(caption)
        })
        outer.addView(slot); stage.addView(outer)
        return slot
    }
    private fun assertBelow(author: View, row: PublishMetadataRow) {
        val authorPosition = IntArray(2); val rowPosition = IntArray(2)
        author.getLocationOnScreen(authorPosition); row.row.getLocationOnScreen(rowPosition)
        assertTrue("metadata must start below author, not share its nickname line",
            rowPosition[1] >= authorPosition[1] + author.height)
        assertTrue(row.hasVisibleTime())
    }
    @Test fun exact4823BlankCaptionPublishesThroughContentRootNotZnContainer() {
        val hostIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        try {
            field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4823_IDENTITY)
            PublishMetadataHook.init(module, loader, HostSymbols)
            val spec = PublishMetadataLayoutSpec.EXACT_4823
            val content = FrameLayout(activity).apply { id = spec.author }
            val strip = LinearLayout(activity).apply { id = spec.strip; orientation = LinearLayout.HORIZONTAL }
            val nickname = Tux(activity).apply { id = spec.nickname; text = "creator" }
            val native = Tux(activity).apply { id = spec.nativeTime; text = "relative date" }
            strip.addView(nickname); strip.addView(native); content.addView(strip)
            val slot = mount4823(content)
            val outer = slot.parent as View
            val owner = Author().apply {
                container = outer; this.content = content
                LLJLILLLLZIIL = nickname; LLJLL = native; LLLF = strip
            }
            assertSame("pinned 48.2.3 Zn() returns the outer container", outer, owner.Zn())
            invoke(owner, "onViewCreated", outer)
            invoke(owner, "tt", Params(Aweme("blank-caption-4823", " \n\t", 1700000000L, User("JP"))))
            shadowOf(Looper.getMainLooper()).idle()
            frame()
            assertEquals("creator", nickname.text.toString())
            val row = rows(stage).single()
            assertSame(slot, (row.row.parent as View).parent)
            assertBelow(content.parent as View, row)
            assertEquals("relative date", native.text.toString())
            assertEquals(View.GONE, native.visibility)
            // Host rewrites cannot revive a duplicate relative time on the next frame.
            native.visibility = View.VISIBLE; frame()
            assertEquals(View.GONE, native.visibility)
            configure("publish_metadata_enabled", false); frame()
            assertEquals(View.VISIBLE, native.visibility)
            assertEquals(View.GONE, row.row.visibility)
            configure("publish_metadata_enabled", true); frame()
            assertEquals(View.GONE, native.visibility)
            assertEquals("creator", nickname.text.toString())
        } finally {
            PublishMetadataHook.disposeRows()
            shadowOf(Looper.getMainLooper()).idle()
            field(HostSymbols::class.java, "verifiedIdentity").set(null, hostIdentity)
            reset()
        }
    }

    @Test fun exact4823MigratedNativeTimeUsesOuterOwnerAndMountsBelowTitleCarrier() {
        val hostIdentity = field(HostSymbols::class.java, "verifiedIdentity").get(null)
        try {
            field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4823_IDENTITY)
            PublishMetadataHook.init(module, loader, HostSymbols)
            val spec = PublishMetadataLayoutSpec.EXACT_4823
            val outer = LinearLayout(activity).apply { id = spec.outer; orientation = LinearLayout.VERTICAL }
            val slot = LinearLayout(activity).apply { id = spec.slot; orientation = LinearLayout.VERTICAL }
            val titleCarrier = LinearLayout(activity).apply { id = spec.titleCarrier; orientation = LinearLayout.HORIZONTAL }
            val wrapper = LinearLayout(activity).apply { id = spec.wrapper; orientation = LinearLayout.HORIZONTAL }
            val content = FrameLayout(activity).apply { id = spec.author }
            val strip = LinearLayout(activity).apply { id = spec.strip; orientation = LinearLayout.HORIZONTAL }
            val nickname = Tux(activity).apply { id = spec.nickname; text = "creator" }
            val native = Tux(activity).apply { id = spec.nativeTime; text = "relative date" }
            strip.addView(nickname); content.addView(strip)
            wrapper.addView(content); titleCarrier.addView(wrapper); titleCarrier.addView(native)
            slot.addView(titleCarrier); outer.addView(slot); stage.addView(outer)
            assertSame(slot, PublishMetadataRow.migratedAuthorSlot4823(content, outer, nickname, native, strip))
            assertSame(native, PublishMetadataRow.resolveNativeTime(content, spec))
            assertSame(native, PublishMetadataRow.resolve4823CellContent(outer, spec)?.nativeTime)
            assertSame(slot, PublishMetadataRow.runtimeSlot(slot, spec))
            assertNull("Zn() owner root must not be confused with the inner author wrapper",
                PublishMetadataRow.migratedAuthorSlot4823(content, wrapper, nickname, native, strip))
            assertNull("foreign strip field must fail closed",
                PublishMetadataRow.migratedAuthorSlot4823(content, outer, nickname, native, wrapper))
            val owner = Author().apply {
                container = outer; this.content = content
                LLJLILLLLZIIL = nickname; LLJLL = native; LLLF = strip
            }
            assertSame("48.2.3 Zn() exposes the outer container", outer, owner.Zn())
            invoke(owner, "onViewCreated", outer)
            invoke(owner, "tt", Params(Aweme("migrated-blank-4823", " \n\t", 1700000000L, User("JP"))))
            shadowOf(Looper.getMainLooper()).idle()
            frame()
            val row = rows(stage).single()
            assertSame(slot, (row.row.parent as View).parent)
            val carrierPosition = IntArray(2); val rowPosition = IntArray(2)
            titleCarrier.getLocationOnScreen(carrierPosition); row.row.getLocationOnScreen(rowPosition)
            assertTrue("fallback starts below host title/timestamp carrier",
                rowPosition[1] >= carrierPosition[1] + titleCarrier.height)
            assertTrue(row.hasVisibleTime())
            assertEquals("creator", nickname.text.toString())
            assertEquals("relative date", native.text.toString())
            assertEquals(View.GONE, native.visibility)
            configure("publish_metadata_enabled", false); frame()
            assertEquals(View.VISIBLE, native.visibility)
            assertEquals(View.GONE, row.row.visibility)
            configure("publish_metadata_enabled", true); frame()
            assertEquals(View.GONE, native.visibility)
            assertEquals("creator", nickname.text.toString())
        } finally {
            PublishMetadataHook.disposeRows()
            shadowOf(Looper.getMainLooper()).idle()
            field(HostSymbols::class.java, "verifiedIdentity").set(null, hostIdentity)
            reset()
        }
    }

    @Test fun exact4823CellLargeTreeMountsBlankCaptionAndRetiresRecycledBinding() {
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4823_IDENTITY)
        PublishMetadataHook.init(module, loader, HostSymbols)
        val spec = PublishMetadataLayoutSpec.EXACT_4823
        val root = FrameLayout(activity)
        val local = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(local); stage.addView(root)
        val author = FrameLayout(activity).apply { id = spec.author }
        val nickname = Tux(activity).apply { id = spec.nickname; text = "creator" }
        val native = Tux(activity).apply { id = spec.nativeTime; text = "relative date" }
        author.addView(LinearLayout(activity).apply { addView(nickname); addView(native) })
        val caption = LinearLayout(activity).apply {
            id = spec.caption; orientation = LinearLayout.VERTICAL
            addView(TextView(activity).apply { id = spec.description; visibility = View.GONE })
        }
        local.addView(author); local.addView(caption)
        // Reproduce the log: one semantic root of each kind, but unrelated cell children
        // exhaust the generic n257 budget AFTER those roots have already been visited.
        repeat(300) { local.addView(View(activity), LinearLayout.LayoutParams(1, 1)) }
        assertTrue(PublishMetadataRow.rejectionSummary(root, spec).contains("node-budget:n257"))
        assertNull(PublishMetadataRow.resolveContainer(root, spec))
        val cell = Cell().apply { this.root = root }
        invoke(cell, "LJFF", Aweme("cell-blank-4823", " \n\t", 1700000000L, User("JP")))
        frame()
        assertSame(caption, rows(stage).single().row.parent)
        assertEquals(1700000000L to "JP", rows(stage).single().snapshot())
        assertTrue(rows(stage).single().hasVisibleTime())
        assertEquals("creator", nickname.text.toString())
        assertEquals("relative date", native.text.toString())
        assertEquals(View.GONE, native.visibility)
        invoke(cell, "LJFF", Aweme("cell-recycled-4823", "", 1800000000L, User("GB")))
        frame()
        assertEquals(1800000000L to "GB", rows(stage).single().snapshot())
        configure("publish_metadata_enabled", false); frame()
        assertEquals(View.GONE, rows(stage).single().row.visibility)
        assertEquals(View.VISIBLE, native.visibility)
        configure("publish_metadata_enabled", true); frame()
        assertTrue(rows(stage).single().hasVisibleTime())
        invoke(cell, "su", false); frame()
        assertTrue(rows(stage).isEmpty())
        assertEquals(View.VISIBLE, native.visibility)
    }

    @Test fun exact4823CellContentRejectsAmbiguityBoundariesAndOlderLayout() {
        val spec = PublishMetadataLayoutSpec.EXACT_4823
        val root = FrameLayout(activity)
        fun author() = FrameLayout(activity).apply {
            id = spec.author
            addView(Tux(activity).apply { id = spec.nickname })
            addView(Tux(activity).apply { id = spec.nativeTime })
        }
        val one = author(); root.addView(one)
        assertNotNull(PublishMetadataRow.resolve4823CellContent(root, spec))
        assertNull(PublishMetadataRow.resolve4823CellContent(root, PublishMetadataLayoutSpec.LEGACY))
        val duplicate = author(); root.addView(duplicate)
        assertNull(PublishMetadataRow.resolve4823CellContent(root, spec))
        root.removeView(duplicate)
        val wrongCaption = FrameLayout(activity).apply { id = spec.caption }
        root.addView(wrongCaption)
        assertNull(PublishMetadataRow.resolve4823CellContent(root, spec))
        root.removeView(wrongCaption)
        val native = one.findViewById<View>(spec.nativeTime)
        one.removeView(native); root.addView(native)
        assertNull("native time must belong to this exact author root", PublishMetadataRow.resolve4823CellContent(root, spec))
        root.removeView(native); one.addView(native)
        val boundary = FrameLayout(activity).apply { id = android.R.id.content }
        root.addView(boundary)
        assertNull(PublishMetadataRow.resolve4823CellContent(root, spec))
        root.removeView(boundary)
        repeat(2050) { root.addView(View(activity)) }
        assertNotNull("the exact 48.2.3 video-cell budget includes this large but bounded feed row",
            PublishMetadataRow.resolve4823CellContent(root, spec))
        repeat(2100) { root.addView(View(activity)) }
        assertNull("the cell scan fails closed once it exceeds its bounded node budget",
            PublishMetadataRow.resolve4823CellContent(root, spec))
    }

    @Test fun exact4823CellBlankCaptionWithoutVisibleDescriptionUsesLowerRow() {
        field(HostSymbols::class.java, "verifiedIdentity").set(null, HostSymbols.HOST_4823_IDENTITY)
        PublishMetadataHook.init(module, loader, HostSymbols)
        val spec = PublishMetadataLayoutSpec.EXACT_4823
        val author = FrameLayout(activity).apply { id = spec.author }
        val nickname = Tux(activity).apply { id = spec.nickname; text = "creator" }
        val native = Tux(activity).apply { id = spec.nativeTime; text = "relative date" }
        author.addView(LinearLayout(activity).apply {
            id = spec.strip; orientation = LinearLayout.HORIZONTAL; addView(nickname); addView(native)
        })
        val caption = LinearLayout(activity).apply {
            id = spec.caption; orientation = LinearLayout.VERTICAL
            addView(TextView(activity).apply { id = spec.description })
        }
        val slot = mount4823(author, caption)
        val outer = slot.parent as ViewGroup
        stage.removeView(outer)
        val root = FrameLayout(activity).apply { addView(outer) }
        stage.addView(root)
        // A multi-photo post hosts its media pager inside the same cell. The pager is
        // not a neighboring feed item: ignore that branch, but keep exact metadata IDs
        // inside the current cell and reject duplicates in the active metadata tree.
        root.addView(ViewPagerFixture(activity).apply {
            addView(FrameLayout(activity).apply {
                id = spec.author
                addView(Tux(activity).apply { id = spec.nickname })
                addView(Tux(activity).apply { id = spec.nativeTime })
            })
        })
        repeat(300) { root.addView(View(activity)) }
        val cell = FeedPhotosHolder().apply { this.root = root }
        invoke(cell, "LJFF", Aweme("lower-cell-4823", "", 1700000000L, User("JP")))
        assertEquals("photo-holder bind must delegate once through the hooked video-cell method", 1, cell.photoBindDelegations)
        frame()
        assertEquals("creator", nickname.text.toString())
        assertBelow(author, rows(stage).single())
        assertEquals(View.GONE, native.visibility)
        assertEquals(View.GONE, (caption.parent as View).visibility)
        invoke(cell, "LJFF", Aweme("next-cell-4823", "", 1800000000L, User("GB")))
        assertEquals("recycled photo-holder bind must still delegate exactly once", 2, cell.photoBindDelegations)
        frame()
        assertEquals(1800000000L to "GB", rows(stage).single().snapshot())
        assertEquals("creator", nickname.text.toString())
        assertEquals(View.GONE, native.visibility)
        // Caption is published later: promote to its independent row, retiring fallback.
        (caption.parent as View).visibility = View.VISIBLE
        val descOwner = Desc().apply { content = caption; container = caption }
        invoke(descOwner, "tt", Params(Aweme("next-cell-4823", "caption", 1800000000L, User("GB"))))
        frame()
        assertSame(caption, rows(stage).single().row.parent)
        assertEquals(View.GONE, native.visibility)
        assertEquals("creator", nickname.text.toString())
        invoke(cell, "su", false); frame()
        // The surviving description owner keeps the same video's one row alive.
        assertEquals(1, rows(stage).size)
        invoke(descOwner, "onDestroyView"); frame()
        assertEquals("relative date", native.text.toString())
    }

    @Test fun initRegistersOnlyReal4821MethodsAndCallbacksMountRebindDisableDestroy() {
        PublishMetadataHook.init(module, loader, HostSymbols)
        assertEquals(setOf("Mt", "X1", "onViewCreated"), hooks.keys.filter { it.declaringClass == Author::class.java }.map { it.name }.toSet())
        assertEquals(setOf("Mt", "X1", "onViewCreated", "onDestroyView", "onHostDestroy"),
            hooks.keys.filter { it.declaringClass == Desc::class.java }.map { it.name }.toSet())
        assertEquals(setOf("LJFF", "su"), hooks.keys.filter { it.declaringClass == Cell::class.java }.map { it.name }.toSet())
        assertEquals(10, hooks.size)
        val spec = PublishMetadataLayoutSpec.forMembers(PublishMetadataContract.resolve(loader, Desc::class.java, Author::class.java), HostSymbols.HOST_4821_IDENTITY)
        // This callback fixture verifies lifecycle behavior with the existing fallback
        // layout; 48.2.1 XML compatibility remains unverified. Do not invent a layout
        // mapping merely to satisfy a fixture built from the selected resource IDs.
        assertEquals("Unverified 48.2.1 retains its existing fallback", PublishMetadataLayoutSpec.LEGACY, spec)
        assertNotEquals("48.2.1 must not reuse the verified 48.1.3 layout", PublishMetadataLayoutSpec.EXACT_4813, spec)
        val wrapper = FrameLayout(activity)
        val caption = LinearLayout(activity).apply { id = spec.caption; orientation = LinearLayout.VERTICAL }
        val description = TextView(activity).apply { id = spec.description; text = "caption" }
        caption.addView(description); wrapper.addView(caption); stage.addView(wrapper)
        val desc = Desc().apply { content = caption }
        invoke(desc, "onViewCreated", wrapper)
        val first = Params(Aweme("one", "caption", 1700000000L, User("JP")))
        invoke(desc, "X1", first); frame()
        val row = rows(stage).single()
        assertSame(spec, row.layout)
        assertSame(caption, row.row.parent)
        assertEquals(1700000000L to "JP", row.snapshot())
        assertTrue(row.hasVisibleTime())
        invoke(desc, "Mt", Params(Aweme("two", "caption", 1800000000L, User("GB")))); frame()
        assertEquals(1800000000L to "GB", rows(stage).single().snapshot())
        configure("publish_metadata_enabled", false); frame()
        assertEquals(View.GONE, rows(stage).single().row.visibility)
        configure("publish_metadata_enabled", true); frame()
        assertTrue(rows(stage).single().hasVisibleTime())
        invoke(desc, "onDestroyView")
        assertTrue(rows(stage).isEmpty())
        invoke(desc, "onHostDestroy")
        assertTrue(rows(stage).isEmpty())
    }
    @Test fun authorCallbacksUseExactNativeFieldsAndKeepFallbackScopedToCurrentVideo() {
        PublishMetadataHook.init(module, loader, HostSymbols)
        val spec = PublishMetadataLayoutSpec.forMembers(PublishMetadataContract.resolve(loader, Desc::class.java, Author::class.java), HostSymbols.HOST_4821_IDENTITY)
        fun linear(id: Int, orientation: Int) = LinearLayout(activity).apply { this.id = id; this.orientation = orientation }
        val outer = linear(spec.outer, LinearLayout.VERTICAL)
        val slot = linear(spec.slot, LinearLayout.VERTICAL)
        val wrapper = linear(spec.wrapper, LinearLayout.HORIZONTAL)
        val authorRoot = FrameLayout(activity).apply { id = spec.author }
        val strip = linear(spec.strip, LinearLayout.HORIZONTAL)
        val nickname = Tux(activity).apply { id = spec.nickname; text = "creator stays intact" }
        val native = Tux(activity).apply { id = spec.nativeTime; text = "relative host date" }
        strip.addView(nickname); strip.addView(native); authorRoot.addView(strip)
        wrapper.addView(authorRoot); slot.addView(wrapper); outer.addView(slot); stage.addView(outer)
        val owner = Author().apply {
            content = authorRoot; LLJLL = native; LLJLILLLLZIIL = nickname; LLL = strip
        }
        invoke(owner, "onViewCreated", wrapper)
        invoke(owner, "X1", Params(Aweme("no-caption", "", 1700000000L, User("JP"))))
        frame()
        val fallback = rows(stage).single()
        assertSame(spec, fallback.layout)
        assertSame(slot, (fallback.row.parent as View).parent)
        assertTrue(fallback.hasVisibleTime())
        assertEquals(View.GONE, native.visibility)
        assertEquals("relative host date", native.text.toString())
        assertEquals("creator stays intact", nickname.text.toString())
        assertEquals(View.VISIBLE, nickname.visibility)
        invoke(owner, "Mt", Params(Aweme("another-video", "", 1800000000L, User("GB"))))
        frame()
        assertEquals(1800000000L to "GB", rows(stage).single().snapshot())
        invoke(owner, "X1", null)
        frame()
        assertTrue(rows(stage).isEmpty())
        assertEquals(View.VISIBLE, native.visibility)
        assertEquals(View.VISIBLE, nickname.visibility)
    }
    @Test fun liveInstallUsesX2AndReleasesOnReplacementConfigurationAndDestroy() {
        LayoutLiveEntry4813.install(module, loader, "LayoutCleanupHook")
        assertEquals(setOf("x2", "LJIIL", "onDestroyView"), hooks.keys.map { it.name }.toSet())
        val first = ImageView(activity).apply { visibility = View.INVISIBLE }
        val owner = Live().apply { LLJJJIL = first }
        assertSame(first, invoke(owner, "x2", activity))
        assertEquals(View.GONE, first.visibility)
        configure(LayoutElement.TOP_LIVE.key, false)
        assertEquals(View.INVISIBLE, first.visibility)
        configure(LayoutElement.TOP_LIVE.key, true)
        assertEquals(View.GONE, first.visibility)
        val next = ImageView(activity)
        owner.LLJJJIL = next
        invoke(owner, "LJIIL", true)
        assertEquals(View.INVISIBLE, first.visibility)
        assertEquals(View.GONE, next.visibility)
        owner.LLJZ = "other"
        invoke(owner, "LJIIL", true)
        assertEquals(View.VISIBLE, next.visibility)
        owner.LLJZ = "live"; owner.LLJJJ = 3
        invoke(owner, "LJIIL", true)
        assertEquals(View.VISIBLE, next.visibility)
        owner.LLJJJ = 8388627
        invoke(owner, "LJIIL", true)
        assertEquals(View.GONE, next.visibility)
        invoke(owner, "onDestroyView")
        assertEquals(View.VISIBLE, next.visibility)
    }
    @After fun tearDown() {
        reset()
        field(HostSymbols::class.java, "resolved").set(null, symbols)
        field(HostSymbols::class.java, "verifiedIdentity").set(null, identity)
        activity.finish()
    }
    private fun reset() {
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
        features.remove("PublishMetadataHook"); features.remove("LayoutCleanupHook")
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(ConfigClient::class.java, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache")) field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        hooks.clear()
    }
}
