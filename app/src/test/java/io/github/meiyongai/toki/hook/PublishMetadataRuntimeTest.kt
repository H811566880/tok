package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Locale
import java.util.Properties
import java.util.TimeZone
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

/** Executes callbacks captured from production init, not placement helpers.
 * Prepared VIDEO_CELL symbols deliberately avoid an APK scan. These stand-ins test
 * reflection/control flow only; PublishMetadataDexTest owns real-host evidence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class PublishMetadataRuntimeTest {
    class Creator(val region: String?)
    class Aweme(val aid: String?, val desc: String?, val createTime: Long, val author: Creator?)
    class Params(val aweme: Aweme?)
    class Author {
        @JvmField var LLJLL: TextView? = null
        var root: View? = null
        fun bo(): View? = root
        fun Rr(item: Params?) = Unit
        fun U1(item: Any?) = Unit
        fun onViewCreated(view: View) {
            root = view
            LLJLL = view.findViewById(2131400082)
        }
    }
    class Desc {
        var root: View? = null
        fun bo(): View? = root
        fun U1(item: Any?) = Unit
        fun Rr(item: Params?) = Unit
        fun onViewCreated(view: View) { root = view }
        fun onDestroyView() { root = null }
        fun onHostDestroy() { root = null }
    }
    class Cell {
        var root: View? = null
        fun getRootView(): View? = root
        fun fixtureBind(item: Aweme?) = Unit
        fun fixtureUnselect(selected: Boolean) = Unit
    }
    private inner class Screen {
        private val context = activity
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val author = TextView(context).apply { id = 2131400082; text = "[🇯🇵JP] creator" }
        val caption = LinearLayout(context).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val text = TextView(context).apply { id = 2131370170; this.text = "native caption" }
        init { caption.addView(text); root.addView(author); root.addView(caption); stage.addView(root) }
        fun authorOwner() = Author().also { it.LLJLL = author; it.root = root }
        fun descOwner() = Desc().also { it.root = root }
    }
    private val hooks = linkedMapOf<Method, XposedInterface.Hooker>()
    private val loaded = mutableListOf<String>()
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> {
            loaded += name
            return when (name) {
                "com.ss.android.ugc.aweme.feed.model.Aweme" -> Aweme::class.java
                "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
                "com.ss.android.ugc.aweme.feed.assem.desc.VideoDescAssem" -> Desc::class.java
                "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoRelationAssem" -> Author::class.java
                Cell::class.java.name -> Cell::class.java
                else -> super.loadClass(name)
            }
        }
    }
    private lateinit var activity: Activity
    private lateinit var stage: LinearLayout
    private lateinit var prefs: SharedPreferences
    private lateinit var originalSymbols: Properties
    private lateinit var originalLocale: Locale
    private lateinit var originalZone: TimeZone
    private var revision = 1L
    private val first = 1700000000L
    private val second = 1800000000L
    private val firstText = "2023-11-14 22:13"
    private val secondText = "2027-01-15 08:00"
    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }

    @Before fun setUp() {
        HookRuntime.start("metadata-runtime") { _, _ -> }
        resetRuntime()
        originalLocale = Locale.getDefault(); originalZone = TimeZone.getDefault()
        Locale.setDefault(Locale.US); TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        originalSymbols = field(HostSymbols::class.java, "resolved").get(null) as Properties
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(stage)
        field(HostSymbols::class.java, "resolved").set(null, Properties().apply {
            setProperty(HostSymbol.VIDEO_CELL.name, Cell::class.java.name)
            setProperty("member.VIDEO_CELL.bind", "fixtureBind")
            setProperty("member.VIDEO_CELL.unselect", "fixtureUnselect")
        })
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("metadata-runtime", Context.MODE_PRIVATE)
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
            Author::class.java.getDeclaredMethod("Rr", Params::class.java),
            Author::class.java.getDeclaredMethod("U1", Any::class.java),
            Author::class.java.getDeclaredMethod("onViewCreated", View::class.java),
            Desc::class.java.getDeclaredMethod("U1", Any::class.java),
            Desc::class.java.getDeclaredMethod("Rr", Params::class.java),
            Desc::class.java.getDeclaredMethod("onViewCreated", View::class.java),
            Desc::class.java.getDeclaredMethod("onDestroyView"),
            Desc::class.java.getDeclaredMethod("onHostDestroy"),
            Cell::class.java.getDeclaredMethod("fixtureBind", Aweme::class.java),
            Cell::class.java.getDeclaredMethod("fixtureUnselect", Boolean::class.javaPrimitiveType))
        assertEquals(expected, hooks.keys)
        assertTrue(loaded.contains(Cell::class.java.name))
    }
    /** Builder fluent methods must return the same proxy, as the real API does. */
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }
    private fun invoke(owner: Any, name: String, vararg args: Any?, duringProceed: (() -> Unit)? = null) {
        val method = owner.javaClass.declaredMethods.single { it.name == name }
        var proceeded = 0
        val chain = proxy(XposedInterface.Chain::class.java) { access, _ -> when (access.name) {
            "getThisObject" -> owner
            "getArgs" -> args.toList()
            "proceed" -> { proceeded++; duringProceed?.invoke(); method.invoke(owner, *args) }
            else -> throw AssertionError(access.name)
        } } as XposedInterface.Chain
        checkNotNull(hooks[method]) { "Unregistered callback: $method" }.intercept(chain)
        assertEquals("host original must run once", 1, proceeded)
    }
    private fun model(aid: String = "a", desc: String? = "", time: Long = first, region: String? = " jp ") =
        Params(Aweme(aid, desc, time, Creator(region)))
    private fun inline(label: TextView, time: String = firstText, name: String = "[🇯🇵JP] creator") {
        assertEquals("$name · $time", label.text.toString())
        assertEquals(1, Regex(" · ").findAll(label.text).count())
    }
    private fun visibleTimes(screen: Screen, expected: String) {
        var occurrences = 0
        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            if (view is TextView) occurrences += Regex(Regex.escape(expected)).findAll(view.text).count()
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(screen.root)
        assertEquals("timestamp occurrences across the whole video subtree", 1, occurrences)
    }
    private fun row(screen: Screen): LinearLayout {
        assertEquals(2, screen.caption.childCount)
        assertSame(screen.text, screen.caption.getChildAt(0))
        return screen.caption.getChildAt(1) as LinearLayout
    }
    private fun configure(enabled: Boolean, rainbow: Boolean = false) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
            .putBoolean("publish_metadata_enabled", enabled).putBoolean("publish_metadata_rainbow", rainbow).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun worker(action: () -> Unit) {
        var failure: Throwable? = null
        val thread = Thread { try { action() } catch (error: Throwable) { failure = error } }
        thread.start(); thread.join(5000)
        assertFalse("callback worker did not finish", thread.isAlive)
        failure?.let { throw it }
    }

    private fun runtimeOwner(screen: Screen, kind: String): Any = when (kind) {
        "desc" -> screen.descOwner()
        "author" -> screen.authorOwner().also { invoke(it, "onViewCreated", screen.root) }
        "cell" -> Cell().also { it.root = screen.root }
        else -> error(kind)
    }
    private fun bindRuntimeModel(owner: Any, value: Params?, method: String = "U1", duringProceed: (() -> Unit)? = null) {
        invoke(owner, if (owner is Cell) "fixtureBind" else method,
            if (owner is Cell) value?.aweme else value, duringProceed = duringProceed)
    }
    private fun clearedMetadata(screen: Screen, name: String = "[🇯🇵JP] creator", caption: String = "native caption") {
        assertEquals("only the native caption child may remain", 1, screen.caption.childCount)
        assertSame(screen.text, screen.caption.getChildAt(0))
        assertEquals(caption, screen.text.text.toString())
        assertEquals(name, screen.author.text.toString())
        assertEquals(1f, screen.text.alpha, 0f)
        assertEquals("no generated author container", 2, screen.root.childCount)
    }

    @Test fun explicitNullModelsClearOnlyOwnedPlacementAndAllowValidModelReuse() {
        for (kind in listOf("desc", "author", "cell")) {
            val emptyModels = if (kind == "cell") listOf<Params?>(null) else listOf(null, Params(null))
            for ((index, empty) in emptyModels.withIndex()) for (captioned in listOf(false, true)) {
                val screen = Screen(); val owner = runtimeOwner(screen, kind)
                val aid = "null-$kind-$index-$captioned"
                val native = "native caption 2001-02-03 04:05"
                val name = "[🇯🇵JP] creator 2001-02-03 04:05"
                val nameSpan = StyleSpan(android.graphics.Typeface.BOLD)
                val captionSpan = StyleSpan(android.graphics.Typeface.ITALIC)
                screen.author.text = SpannableString(name).apply {
                    setSpan(nameSpan, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                screen.text.text = SpannableString(native).apply {
                    setSpan(captionSpan, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                screen.text.setTextColor(Color.MAGENTA)
                val tag = Any(); screen.text.tag = tag
                var clicks = 0; screen.text.setOnClickListener { clicks++ }
                bindRuntimeModel(owner, model(aid = aid, desc = if (captioned) native else " \n\t"))
                val generated = if (captioned) row(screen) else null
                if (!captioned) inline(screen.author, name = name)
                visibleTimes(screen, firstText)

                // Distinguish explicit U1(null)/U1(Params(null)) from an unbound view callback.
                bindRuntimeModel(owner, empty)
                clearedMetadata(screen, name, native)
                generated?.let { assertNull(it.parent); assertNull(it.tag) }
                assertSame(tag, screen.text.tag)
                assertEquals(Color.MAGENTA, screen.text.currentTextColor)
                assertTrue(screen.text.performClick()); assertEquals(1, clicks)
                val actualName = screen.author.text as Spanned
                assertEquals(0, actualName.getSpanStart(nameSpan))
                assertEquals(name.length, actualName.getSpanEnd(nameSpan))
                val actualCaption = screen.text.text as Spanned
                assertEquals(0, actualCaption.getSpanStart(captionSpan))
                assertEquals(native.length, actualCaption.getSpanEnd(captionSpan))
                if (owner !is Cell) invoke(owner, "onViewCreated", screen.root)
                shadowOf(Looper.getMainLooper()).idle()
                clearedMetadata(screen, name, native)

                // Reuse the same aid and view, switching placement through the real Rr hook.
                bindRuntimeModel(owner, model(aid = aid, desc = if (captioned) "" else native,
                    time = second, region = "ua"), method = "Rr")
                if (captioned) {
                    inline(screen.author, secondText, name)
                    assertEquals(1, screen.caption.childCount)
                } else {
                    assertEquals(name, screen.author.text.toString())
                    val restored = row(screen)
                    assertEquals(second to "ua", (restored.tag as PublishMetadataRow).snapshot())
                    assertEquals(0.38f, restored.alpha, 0f)
                    assertEquals(Color.parseColor("#448AFF"), (restored.getChildAt(0) as TextView).currentTextColor)
                }
                assertEquals(native, screen.text.text.toString())
                visibleTimes(screen, secondText)
            }
        }
    }

    @Test fun nullModelsPreserveUnboundViewsAndBoundPartnersUntilLastSharedOwnerClears() {
        for (captioned in listOf(false, true)) {
            val screen = Screen(); val desc = screen.descOwner()
            val cell = Cell().also { it.root = screen.root }
            val item = model(aid = "shared-$captioned", desc = if (captioned) "caption" else "")
            bindRuntimeModel(cell, item)
            val generated = if (captioned) row(screen) else null
            invoke(desc, "onViewCreated", screen.root)
            bindRuntimeModel(desc, null) // This owner has never had a verified model.
            visibleTimes(screen, firstText)
            generated?.let { assertSame(it, row(screen)) }
            bindRuntimeModel(desc, item)
            bindRuntimeModel(desc, Params(null)) // The bound cell still owns this exact placement.
            visibleTimes(screen, firstText)
            generated?.let { assertSame(it, row(screen)); assertEquals(first to "jp", (it.tag as PublishMetadataRow).snapshot()) }
            if (!captioned) inline(screen.author)
            bindRuntimeModel(cell, null)
            clearedMetadata(screen)
            invoke(desc, "onViewCreated", screen.root)
            clearedMetadata(screen)
        }
    }

    @Test fun queuedAndNestedNullCallbacksCannotResurrectOrEraseNewerBindings() {
        for (kind in listOf("desc", "author", "cell")) for (captioned in listOf(false, true)) {
            val screen = Screen(); val owner = runtimeOwner(screen, kind)
            val aid = "queued-$kind-$captioned"
            val item = model(aid = aid, desc = if (captioned) "caption" else "")
            bindRuntimeModel(owner, item)
            worker { bindRuntimeModel(owner, model(aid = aid, desc = item.aweme!!.desc, time = second)) }
            bindRuntimeModel(owner, null)
            shadowOf(Looper.getMainLooper()).idle()
            clearedMetadata(screen) // Older valid post must not undo an explicit clear.

            bindRuntimeModel(owner, item)
            worker { bindRuntimeModel(owner, null) }
            bindRuntimeModel(owner, model(aid = "new-$aid", desc = item.aweme!!.desc, time = second))
            shadowOf(Looper.getMainLooper()).idle()
            if (captioned) assertEquals(second to "jp", (row(screen).tag as PublishMetadataRow).snapshot())
            else inline(screen.author, secondText)
            visibleTimes(screen, secondText) // Older null post must not erase a newer video.

            bindRuntimeModel(owner, null, duringProceed = {
                bindRuntimeModel(owner, model(aid = "nested-$aid", desc = item.aweme!!.desc, time = second))
            })
            visibleTimes(screen, secondText)
            bindRuntimeModel(owner, item, duringProceed = { bindRuntimeModel(owner, null) })
            clearedMetadata(screen) // An outer valid completion cannot undo a nested clear.
        }
        for (kind in listOf("desc", "author")) {
            val owner: Any = if (kind == "desc") Desc() else Author()
            bindRuntimeModel(owner, model(aid = "late-$kind", desc = if (kind == "desc") "caption" else ""))
            bindRuntimeModel(owner, Params(null)) // Cancel the pending bounded view retry.
            val screen = Screen()
            invoke(owner, "onViewCreated", screen.root)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(8200))
            clearedMetadata(screen)
            bindRuntimeModel(owner, model(aid = "late-$kind", desc = if (kind == "desc") "caption" else "", time = second))
            visibleTimes(screen, secondText)
        }
    }

    @Test fun nullFromOldOwnerCannotClearPartnerReusedViewOrAdjacentVideo() {
        for (kind in listOf("desc", "author", "cell")) for (captioned in listOf(false, true)) {
            val screen = Screen(); val adjacent = Screen()
            val old = runtimeOwner(screen, kind); val newer = runtimeOwner(screen, kind)
            val other = runtimeOwner(adjacent, kind)
            val suffix = "$kind-$captioned"
            val desc = if (captioned) "caption" else ""
            bindRuntimeModel(old, model(aid = "old-$suffix", desc = desc))
            worker { bindRuntimeModel(old, null) }
            bindRuntimeModel(newer, model(aid = "new-$suffix", desc = desc, time = second, region = "ua"))
            bindRuntimeModel(other, model(aid = "adjacent-$suffix", desc = desc))
            val generated = if (captioned) row(screen) else null
            shadowOf(Looper.getMainLooper()).idle()
            bindRuntimeModel(old, Params(null)) // Repeated null after the old owner's state is gone.
            generated?.let { assertSame(it, row(screen)); assertEquals(second to "ua", (it.tag as PublishMetadataRow).snapshot()) }
            if (!captioned) inline(screen.author, secondText)
            visibleTimes(screen, secondText); visibleTimes(adjacent, firstText)
            bindRuntimeModel(newer, null)
            clearedMetadata(screen)
            visibleTimes(adjacent, firstText)
        }
    }

    @Test fun authorU1BeforeViewAndRepeatedRrAppendOneSuffixToNativeField() {
        val screen = Screen()
        val owner = Author()
        invoke(owner, "U1", model(desc = " \n\t")) // Real state bind before LLJLL exists.
        assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        invoke(owner, "onViewCreated", screen.root)
        inline(screen.author)
        // Prove the exact LLJLL wins even if no resource-id traversal can find it.
        screen.author.id = View.NO_ID
        repeat(4) {
            invoke(owner, "Rr", model())
            invoke(owner, "U1", model())
            inline(screen.author)
        }
        screen.author.text = "[🇺🇦UA] renamed"
        inline(screen.author, name = "[🇺🇦UA] renamed")
        invoke(owner, "U1", model(time = second))
        inline(screen.author, secondText, "[🇺🇦UA] renamed")
        assertEquals(1, screen.caption.childCount)
        assertEquals(2, screen.root.childCount) // No synthetic author row/container.
    }

    @Test fun captionedDescU1AndRrPreserveNativePlacementSpansAndStyle() {
        val screen = Screen(); val owner = screen.descOwner()
        val span = StyleSpan(android.graphics.Typeface.ITALIC)
        screen.text.text = SpannableString("native caption").apply {
            setSpan(span, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        screen.text.setTextColor(Color.MAGENTA)
        val tag = Any(); screen.text.tag = tag
        var clicks = 0; screen.text.setOnClickListener { clicks++ }
        invoke(screen.authorOwner(), "U1", model(desc = "native caption"))
        invoke(owner, "U1", model(desc = "native caption"))
        val generated = row(screen)
        assertEquals(first to "jp", (generated.tag as PublishMetadataRow).snapshot())
        assertEquals(firstText, (generated.getChildAt(0) as TextView).text.toString())
        assertEquals("🇯🇵 Japan", (generated.getChildAt(1) as TextView).text.toString())
        assertEquals(Color.parseColor("#448AFF"), (generated.getChildAt(0) as TextView).currentTextColor)
        assertEquals(0.38f, generated.alpha, 0f)
        repeat(4) {
            invoke(owner, "Rr", model(desc = "native caption", time = second, region = "ua"))
            invoke(owner, "onViewCreated", screen.root)
            assertSame(generated, row(screen))
        }
        assertEquals(second to "ua", (generated.tag as PublishMetadataRow).snapshot())
        assertEquals(secondText, (generated.getChildAt(0) as TextView).text.toString())
        assertEquals("🇺🇦 Ukraine", (generated.getChildAt(1) as TextView).text.toString())
        assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        assertSame(screen.root, screen.caption.parent)
        assertEquals("native caption", screen.text.text.toString())
        assertEquals(Color.MAGENTA, screen.text.currentTextColor)
        assertEquals(0.38f, screen.text.alpha, 0f) // Existing caption-opacity contract.
        assertSame(tag, screen.text.tag); assertTrue(screen.text.performClick()); assertEquals(1, clicks)
        val actual = screen.text.text as Spanned
        assertEquals(0, actual.getSpanStart(span)); assertEquals(14, actual.getSpanEnd(span))
        assertEquals(Spanned.SPAN_INCLUSIVE_INCLUSIVE, actual.getSpanFlags(span))
    }

    @Test fun unboundViewAndRepeatedBlankCaptionTransitionsKeepOneVisibleTimePerVideo() {
        val screen = Screen(); val author = screen.authorOwner(); val desc = screen.descOwner()
        invoke(author, "U1", model())
        invoke(desc, "onViewCreated", screen.root) // No model: not an explicit null bind.
        inline(screen.author); assertEquals(1, screen.caption.childCount); visibleTimes(screen, firstText)
        repeat(3) {
            for (callback in listOf("U1", "Rr")) {
                invoke(author, callback, model(desc = "caption", time = second, region = "ua"))
                invoke(desc, callback, model(desc = "caption", time = second, region = "ua"))
                assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
                assertEquals(second to "ua", (row(screen).tag as PublishMetadataRow).snapshot())
                visibleTimes(screen, secondText)
            }
            for (callback in listOf("U1", "Rr")) {
                invoke(author, callback, model(desc = " \t"))
                invoke(desc, callback, model(desc = " \t"))
                inline(screen.author); assertEquals(1, screen.caption.childCount); visibleTimes(screen, firstText)
            }
        }
        // Host-written date text is content, not a suffix to deduplicate or delete.
        val native = "Original publication 2001-02-03 04:05"
        screen.text.text = native
        invoke(desc, "U1", model(desc = native, time = second))
        assertEquals(native, screen.text.text.toString())
        visibleTimes(screen, secondText)
    }

    @Test fun differentVideoIdsDoNotContaminateEachOtherOrRetireReusedAuthor() {
        val one = Screen(); val two = Screen()
        val author = one.authorOwner(); val other = two.authorOwner()
        invoke(author, "U1", model(aid = "one"))
        invoke(other, "Rr", model(aid = "two", time = second))
        inline(one.author); inline(two.author, secondText)
        invoke(two.descOwner(), "U1", model(aid = "two", desc = "caption", time = second))
        inline(one.author)
        assertEquals("[🇯🇵JP] creator", two.author.text.toString())
        one.author.text = "next creator"
        invoke(author, "U1", model(aid = "three", time = second))
        inline(one.author, secondText, "next creator")
        // A different owner resolving the old aid must not close aid=three's controller.
        val old = Screen()
        invoke(old.descOwner(), "U1", model(aid = "one", desc = "old caption"))
        inline(one.author, secondText, "next creator")
        assertEquals(first to "jp", (row(old).tag as PublishMetadataRow).snapshot())
    }

    @Test fun nestedAndQueuedAuthorBindsKeepLatestModelInsteadOfOuterCompletion() {
        val screen = Screen(); val owner = screen.authorOwner()
        invoke(owner, "Rr", model(aid = "outer"), duringProceed = {
            invoke(owner, "U1", model(aid = "latest", time = second))
        })
        inline(screen.author, secondText)
        worker { invoke(owner, "U1", model(aid = "queued", time = first)) }
        invoke(owner, "U1", model(aid = "newest", time = second))
        shadowOf(Looper.getMainLooper()).idle()
        inline(screen.author, secondText)
    }

    @Test fun nestedDescAndLateViewUseLatestBindAndDestroyCancelsQueuedWork() {
        val screen = Screen(); val owner = Desc()
        invoke(owner, "U1", model(desc = "outer"), duringProceed = {
            invoke(owner, "Rr", model(aid = "latest", desc = "new", time = second, region = "ua"))
        })
        invoke(owner, "onViewCreated", screen.root)
        assertEquals(second to "ua", (row(screen).tag as PublishMetadataRow).snapshot())
        for (destroy in listOf("onDestroyView", "onHostDestroy")) {
            val fresh = Screen(); val target = Desc()
            worker { invoke(target, "U1", model(desc = "pending")) }
            invoke(target, destroy)
            shadowOf(Looper.getMainLooper()).idle()
            invoke(target, "onViewCreated", fresh.root)
            assertEquals("destroyed pending bind must not populate recreated view", 1, fresh.caption.childCount)
            invoke(target, "Rr", model(desc = "new", time = second))
            assertEquals(second to "jp", (row(fresh).tag as PublishMetadataRow).snapshot())
        }
    }

    @Test fun preparedVideoCellBindUsesRawModelWithoutDescriptionCallback() {
        val screen = Screen(); val cell = Cell().also { it.root = screen.root }
        invoke(cell, "fixtureBind", model(aid = "cell", desc = null).aweme)
        inline(screen.author); assertEquals(1, screen.caption.childCount)
        invoke(cell, "fixtureBind", model(aid = "cell", desc = "caption", time = second, region = "ua").aweme)
        assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        assertEquals(second to "ua", (row(screen).tag as PublishMetadataRow).snapshot())
        invoke(cell, "fixtureUnselect", true)
    }

    @Test fun configSubscriptionDisablesAndReenablesLatestInlineAndCaptionBindings() {
        val blank = Screen(); val captioned = Screen()
        val author = blank.authorOwner(); val desc = captioned.descOwner()
        invoke(author, "U1", model(aid = "blank"))
        invoke(desc, "U1", model(aid = "captioned", desc = "caption"))
        val generated = row(captioned)
        configure(false)
        assertEquals("[🇯🇵JP] creator", blank.author.text.toString())
        assertEquals(View.GONE, generated.visibility); assertNull(generated.contentDescription)
        assertEquals(1f, captioned.text.alpha, 0f)
        invoke(author, "U1", model(aid = "blank", time = second))
        invoke(desc, "Rr", model(aid = "captioned", desc = "caption", time = second, region = "ua"))
        blank.author.text = "latest host name"
        assertEquals("latest host name", blank.author.text.toString())
        configure(true, rainbow = true)
        inline(blank.author, secondText, "latest host name")
        assertSame(generated, row(captioned)); assertEquals(View.VISIBLE, generated.visibility)
        assertEquals(second to "ua", (generated.tag as PublishMetadataRow).snapshot())
        val styled = blank.author.text as Spanned
        val colors = styled.getSpans(0, styled.length, android.text.style.ForegroundColorSpan::class.java)
        assertTrue(colors.isNotEmpty())
        assertTrue(colors.map { it.foregroundColor }.distinct().size > 1)
        assertTrue(colors.all { styled.getSpanStart(it) >= "latest host name".length })
        configure(false); configure(true)
        inline(blank.author, secondText, "latest host name")
    }

    @After fun tearDown() {
        resetRuntime()
        field(HostSymbols::class.java, "resolved").set(null, originalSymbols)
        Locale.setDefault(originalLocale); TimeZone.setDefault(originalZone)
        activity.finish()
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
        hooks.clear(); loaded.clear()
    }
}
