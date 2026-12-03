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
import android.widget.FrameLayout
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Executes callbacks captured from production init, not placement helpers.
 * Prepared VIDEO_CELL symbols deliberately avoid an APK scan. These stand-ins test
 * reflection/control flow only; PublishMetadataDexTest owns real-host evidence.
 */
@RunWith(RobolectricTestRunner::class)
// Match the actual attached window/display to the measured multi-video fixture.
// A 1080px label in Robolectric's default 320px display is genuinely clipped.
@Config(application = Application::class, sdk = [35], qualifiers = "w1080dp-h16384dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PublishMetadataRuntimeTest {
    class Creator(var region: String?, var uid: String? = "fixture-author")
    class Aweme(var aid: String?, val desc: String?, val createTime: Long, var author: Creator?)
    class Params(var aweme: Aweme?)
    // Host bo() is getContainerView(); getContentView() is a distinct inherited getter.
    open class ContentSlot {
        // Retain the bound host model, as the real reused assem does. No test body changes.
        var boundParams: Params? = null
        var content: View? = null
        var contentReads = 0
        fun getContentView(): View? { contentReads++; return content }
    }
    class Author : ContentSlot() {
        @JvmField var LLJLILLLLZIIL: TextView? = null // Nickname title.
        @JvmField var LLJLL: TextView? = null // Native postTimeView, never our suffix target.
        @JvmField var LLJZIJLIL: View? = null // Exact v5x strip selected by onViewCreated.
        var root: View? = null
        fun bo(): View? = root
        fun Rr(item: Params?) { boundParams = item }
        fun U1(item: Any?) { boundParams = item as? Params }
        fun onViewCreated(view: View) {
            root = view
            LLJLILLLLZIIL = (content ?: view).findViewById(2131397052)
            LLJLL = (content ?: view).findViewById(2131400082)
            LLJZIJLIL = (content ?: view).findViewById(0x7f0a70ad)
        }
    }
    class Desc : ContentSlot() {
        var root: View? = null
        fun bo(): View? = root
        fun U1(item: Any?) { boundParams = item as? Params }
        fun Rr(item: Params?) { boundParams = item }
        fun onViewCreated(view: View) { root = view }
        fun onDestroyView() { root = null }
        fun onHostDestroy() { root = null }
    }
    class Cell {
        var root: View? = null
        fun getRootView(): View? = root
        var currentModel: Aweme? = null
        fun fixtureBind(item: Aweme?) { currentModel = item }
        fun fixtureUnselect(selected: Boolean) = Unit
    }
    // XML evidence: b65 has a horizontal 0x7f0a70ad strip inside exact author root
    // 0x7f0a2d20. FrameLayout models that constraint root structurally, NOT its host
    // implementation. b5t is a separate vertical caption root with nested desc.
    private val screens = mutableListOf<Screen>()
    private inner class Screen(val nativeTimeText: String = "native post time", val nativeTimeVisibility: Int = View.GONE) {
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val authorBlock = FrameLayout(activity).apply { id = 0x7f0a2d20 }
        val authorStrip = LinearLayout(activity).apply { id = 0x7f0a70ad; orientation = LinearLayout.HORIZONTAL }
        var expectedNativeParent: android.view.ViewParent = authorStrip
        val author = TextView(activity).apply {
            id = 2131397052; text = "[🇯🇵JP] creator"; maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
        }
        val nativeTime = TextView(activity).apply {
            id = 2131400082; text = nativeTimeText; visibility = nativeTimeVisibility
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = 4; topMargin = 4 }
        }
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val captionBlock = FrameLayout(activity).apply { id = 0x7f0a20d4 }
        val captionContent = LinearLayout(activity).apply { id = 0x7f0a212e; orientation = LinearLayout.VERTICAL }
        val text = TextView(activity).apply { id = 2131370170; this.text = "native caption" }
        init {
            authorStrip.addView(author); authorStrip.addView(nativeTime)
            authorBlock.addView(authorStrip, FrameLayout.LayoutParams(-1, -2))
            authorBlock.addView(View(activity).apply { id = 0x7f0a1827; visibility = View.GONE })
            captionContent.addView(text); captionBlock.addView(captionContent)
            caption.addView(captionBlock); root.addView(authorBlock); root.addView(caption)
            stage.addView(root); screens += this
        }
        fun authorOwner() = Author().also { it.LLJLILLLLZIIL = author; it.LLJLL = nativeTime; it.root = authorBlock }
        fun descOwner() = Desc().also { it.root = caption }
    }
    open class ProfileFrame {
        var loaded: Creator? = null
        var view: View? = null
        var lifecycleToken: Any = Any()
        var added = true; var hidden = false; var removing = false
        fun getUser(): Creator? = loaded
        fun getViewLifecycleOwner(): Any = lifecycleToken
        fun isAdded(): Boolean = added
        fun isHidden(): Boolean = hidden
        fun isRemoving(): Boolean = removing
    }
    class LegacyProfile : ProfileFrame() {
        fun qY(value: Aweme?) = Unit
        fun xA(value: Aweme?) = Unit
        fun onDestroyView() { view = null }
        fun onDestroy() { view = null; added = false }
    }
    class CurrentProfile : ProfileFrame() {
        fun MA(value: Aweme?) = Unit
        fun SY(value: Aweme?) = Unit
        fun onDestroyView() { view = null }
        fun onDestroy() { view = null; added = false }
    }
    private var profileType: Class<*>? = null
    private lateinit var framework: XposedInterface
    private val hooks = linkedMapOf<Method, XposedInterface.Hooker>()
    private val loaded = mutableListOf<String>()
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> {
            loaded += name
            return when (name) {
                "com.ss.android.ugc.profile.business.profile.ui.v2.I18nUserProfileFragment" -> profileType ?: super.loadClass(name)
                "com.ss.android.ugc.aweme.profile.model.User" -> Creator::class.java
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
        framework = proxy(XposedInterface::class.java) { method, args ->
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
        val callbackArgs = Array<Any?>(args.size) { args[it] }
        if (name == "onViewCreated") screens.singleOrNull { it.root === args.firstOrNull() }?.let { screen ->
            callbackArgs[0] = if (owner is Author) screen.authorBlock else screen.caption
        }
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
    private fun model(aid: String = "a", desc: String? = "", time: Long = first, region: String? = " jp ") =
        Params(Aweme(aid, desc, time, Creator(region)))
    private fun info(label: TextView, time: String = firstText, name: String = "[🇯🇵JP] creator",
                     expectedRegion: String? = "jp") {
        val screen = screens.single { it.author === label }
        assertEquals("never append metadata to nickname", name, label.text.toString())
        val generated = metadataRows(screen).single()
        val region = expectedRegion?.let {
            PublishMetadataRow.formatRegion(it, prefs.getString("publish_metadata_locale", "en"))
        }
        assertEquals(listOfNotNull(time, region).joinToString("  ·  "), generated.contentDescription.toString())
        assertEquals("one owned timestamp", 1, occurrences(generated, time))
        region?.let { assertEquals("one owned formatted region", 1, occurrences(generated, it)) }
        if (screen.caption.parent != null) {
            assertSame("blank and nonblank both use exact b5t container", screen.caption, generated.parent)
            assertEquals(2, screen.caption.childCount)
            assertFalse("no author fallback with a caption root", (0 until screen.root.childCount).any {
                (screen.root.getChildAt(it) as? LinearLayout)?.let { host -> PublishMetadataRow.isAuthorFallback(host) } == true
            })
        }
    }
    private fun metadataRows(screen: Screen): List<LinearLayout> {
        val result = mutableListOf<LinearLayout>()
        fun walk(v: View) {
            if (v is LinearLayout && v.tag is PublishMetadataRow) result += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(screen.root); return result
    }
    private fun occurrences(root: View, text: String): Int {
        if (root.visibility != View.VISIBLE) return 0
        var count = if (root is TextView) Regex(Regex.escape(text)).findAll(root.text).count() else 0
        if (root is android.view.ViewGroup) for (i in 0 until root.childCount) count += occurrences(root.getChildAt(i), text)
        return count
    }
    private fun transitionAlpha(view: View): Float =
        (View::class.java.getDeclaredMethod("getTransitionAlpha").invoke(view) as Number).toFloat()
    private fun transitionAlpha(view: View, value: Float) {
        View::class.java.getDeclaredMethod("setTransitionAlpha", Float::class.javaPrimitiveType).invoke(view, value)
    }
    private fun frame(width: Int = 1080) {
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(16384, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, width, 16384)
            decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }
    // Independent layout oracle: text != empty or visibility == VISIBLE alone is NOT rendering.
    private fun completeReplacement(screen: Screen): Boolean = metadataRows(screen).any { generated ->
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
    private fun nativeTimeUnchanged(screen: Screen, suppressed: Boolean = completeReplacement(screen)) {
        assertEquals("native postTimeView text must be untouched", screen.nativeTimeText, screen.nativeTime.text.toString())
        assertEquals("native hides only for a fully rendered owned replacement",
            if (suppressed) View.GONE else screen.nativeTimeVisibility, screen.nativeTime.visibility)
        assertSame("module must preserve the latest host-assigned parent", screen.expectedNativeParent, screen.nativeTime.parent)
        assertEquals("nickname must remain visible", View.VISIBLE, screen.author.visibility)
    }
    private fun visibleTimes(screen: Screen, expected: String) {
        frame()
        nativeTimeUnchanged(screen)
        assertTrue("replacement must really render after measure/layout/preDraw: " + metadataRows(screen).joinToString { generated ->
            val label = generated.getChildAt(0) as TextView
            val layout = label.layout
            val visible = android.graphics.Rect()
            val actuallyVisible = label.getLocalVisibleRect(visible)
            "text=${label.text} bounds=${label.width}x${label.height} attached=${label.isAttachedToWindow} shown=${label.isShown} requested=${label.isLayoutRequested} " +
                "visible=$actuallyVisible:$visible display=${label.resources.displayMetrics.widthPixels}x${label.resources.displayMetrics.heightPixels} " +
                "padding=${label.compoundPaddingLeft},${label.compoundPaddingTop},${label.compoundPaddingRight},${label.compoundPaddingBottom} " +
                "lineBounds=${layout?.let { if (it.lineCount > 0) listOf(it.getLineLeft(0), it.getLineRight(0), it.getLineBottom(it.lineCount-1)) else emptyList<Any>() }} " +
                "layout=${layout?.javaClass?.simpleName} lines=${layout?.lineCount} ends=${layout?.let { if (it.lineCount > 0) it.getLineEnd(it.lineCount-1) else -1 }} " +
                "ancestors=" + generateSequence<View>(label) { it.parent as? View }.joinToString { view ->
                    "${view.javaClass.simpleName}:${view.width}x${view.height},v=${view.visibility},a=${view.alpha},ta=${transitionAlpha(view)},req=${view.isLayoutRequested}"
                }
        }, completeReplacement(screen))
        assertEquals("timestamp occurrences across the whole video subtree", 1, occurrences(screen.root, expected))
    }
    private fun row(screen: Screen): LinearLayout {
        assertEquals(2, screen.caption.childCount)
        assertSame(screen.captionBlock, screen.caption.getChildAt(0))
        return screen.caption.getChildAt(1) as LinearLayout
    }
    private fun configure(enabled: Boolean, rainbow: Boolean = false) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
            .putBoolean("publish_metadata_enabled", enabled).putBoolean("publish_metadata_rainbow", rainbow).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun configureLocale(locale: String) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
            .putString("publish_metadata_locale", locale).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun visibleOccurrences(screen: Screen, text: String): Int {
        var count = 0
        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            if (view is TextView) count += Regex(Regex.escape(text)).findAll(view.text).count()
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(screen.root)
        return count
    }
    private fun visibleRegion(screen: Screen, expected: String?, vararg absent: String) {
        expected?.let { assertEquals("one visible model region: $it", 1, visibleOccurrences(screen, it)) }
        for (region in absent) assertEquals("no stale model region: $region", 0, visibleOccurrences(screen, region))
        nativeTimeUnchanged(screen)
    }
    private fun captionMetadata(screen: Screen, time: String, region: String): LinearLayout {
        val generated = row(screen)
        val timeLabel = generated.getChildAt(0) as TextView
        val regionLabel = generated.getChildAt(1) as TextView
        assertEquals(View.VISIBLE, generated.visibility)
        assertEquals(View.VISIBLE, timeLabel.visibility)
        assertEquals(region, regionLabel.text.toString())
        // Keep the caption row's existing two-line/fit-on-one-line contract unchanged.
        if (regionLabel.visibility == View.VISIBLE) assertEquals(time, timeLabel.text.toString())
        else {
            assertEquals(View.GONE, regionLabel.visibility)
            assertEquals("$time  ·  $region", timeLabel.text.toString())
        }
        assertEquals("$time  ·  ${region.removeSuffix(" \uFFFC")}", generated.contentDescription.toString())
        assertEquals("metadata leaves View.alpha to its host", 1f, generated.alpha, 0f)
        return generated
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
        assertSame(screen.captionBlock, screen.caption.getChildAt(0))
        val remaining = metadataRows(screen)
        assertTrue("no visible owned placement may survive a clear/off/invalid model",
            remaining.all { it.visibility == View.GONE && it.contentDescription == null })
        assertEquals(1 + remaining.count { it.parent === screen.caption }, screen.caption.childCount)
        assertEquals(caption, screen.text.text.toString())
        assertEquals(name, screen.author.text.toString())
        assertEquals(1f, screen.text.alpha, 0f)
        assertEquals("no generated author container", 2, screen.root.childCount)
        nativeTimeUnchanged(screen, suppressed = false)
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
                val generated = row(screen)
                if (!captioned) info(screen.author, name = name)
                visibleTimes(screen, firstText)

                // Distinguish explicit U1(null)/U1(Params(null)) from an unbound view callback.
                bindRuntimeModel(owner, empty)
                clearedMetadata(screen, name, native)
                generated.let { assertNull(it.parent); assertNull(it.tag) }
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
                    info(screen.author, secondText, name, expectedRegion = "ua")
                    assertEquals(2, screen.caption.childCount)
                } else {
                    assertEquals(name, screen.author.text.toString())
                    val restored = row(screen)
                    assertEquals(second to "ua", (restored.tag as PublishMetadataRow).snapshot())
                    assertEquals(1f, restored.alpha, 0f)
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
            val generated = row(screen)
            invoke(desc, "onViewCreated", screen.root)
            bindRuntimeModel(desc, null) // This owner has never had a verified model.
            visibleTimes(screen, firstText)
            generated.let { assertSame(it, row(screen)) }
            bindRuntimeModel(desc, item)
            bindRuntimeModel(desc, Params(null)) // The bound cell still owns this exact placement.
            visibleTimes(screen, firstText)
            generated.let { assertSame(it, row(screen)); assertEquals(first to "jp", (it.tag as PublishMetadataRow).snapshot()) }
            if (!captioned) info(screen.author)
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
            else info(screen.author, secondText)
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
            val generated = row(screen)
            shadowOf(Looper.getMainLooper()).idle()
            bindRuntimeModel(old, Params(null)) // Repeated null after the old owner's state is gone.
            generated.let { assertSame(it, row(screen)); assertEquals(second to "ua", (it.tag as PublishMetadataRow).snapshot()) }
            if (!captioned) info(screen.author, secondText, expectedRegion = "ua")
            visibleTimes(screen, secondText); visibleTimes(adjacent, firstText)
            bindRuntimeModel(newer, null)
            clearedMetadata(screen)
            visibleTimes(adjacent, firstText)
        }
    }

    @Test fun authorU1BeforeViewAndRepeatedRrAppendOneSuffixToNativeField() {
        // Legacy method name retained; the new contract is an in-flow information row,
        // never a suffix in the nickname, even for blank model descriptions.
        val screen = Screen(); val owner = Author()
        invoke(owner, "U1", model(desc = " \n\t"))
        assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        invoke(owner, "onViewCreated", screen.root)
        info(screen.author)
        val generated = row(screen)
        screen.author.id = View.NO_ID
        repeat(4) {
            invoke(owner, "Rr", model()); invoke(owner, "U1", model())
            info(screen.author); assertSame(generated, row(screen))
        }
        screen.author.text = "[🇺🇦UA] renamed"
        info(screen.author, name = "[🇺🇦UA] renamed")
        invoke(owner, "U1", model(time = second))
        info(screen.author, secondText, "[🇺🇦UA] renamed")
        assertSame(screen.authorStrip, screen.author.parent)
        assertEquals(2, screen.authorStrip.childCount)
        assertEquals(2, screen.root.childCount)
        visibleTimes(screen, secondText)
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
        assertEquals("(JP) Japan \uFFFC", (generated.getChildAt(1) as TextView).text.toString())
        assertEquals(Color.parseColor("#448AFF"), (generated.getChildAt(0) as TextView).currentTextColor)
        assertEquals("metadata leaves View.alpha to its host", 1f, generated.alpha, 0f)
        repeat(4) {
            invoke(owner, "Rr", model(desc = "native caption", time = second, region = "ua"))
            invoke(owner, "onViewCreated", screen.root)
            assertSame(generated, row(screen))
        }
        assertEquals(second to "ua", (generated.tag as PublishMetadataRow).snapshot())
        assertEquals(secondText, (generated.getChildAt(0) as TextView).text.toString())
        assertEquals("(UA) Ukraine \uFFFC", (generated.getChildAt(1) as TextView).text.toString())
        assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        assertSame(screen.root, screen.caption.parent)
        assertEquals("native caption", screen.text.text.toString())
        assertEquals(Color.MAGENTA, screen.text.currentTextColor)
        assertEquals("LEFT opacity must not rewrite host alpha", 1f, screen.text.alpha, 0f)
        assertSame(tag, screen.text.tag); assertTrue(screen.text.performClick()); assertEquals(1, clicks)
        val actual = screen.text.text as Spanned
        assertEquals(0, actual.getSpanStart(span)); assertEquals(14, actual.getSpanEnd(span))
        assertEquals(Spanned.SPAN_INCLUSIVE_INCLUSIVE, actual.getSpanFlags(span))
    }

    @Test fun unboundViewAndRepeatedBlankCaptionTransitionsKeepOneVisibleTimePerVideo() {
        val screen = Screen(); val author = screen.authorOwner(); val desc = screen.descOwner()
        invoke(author, "U1", model())
        invoke(desc, "onViewCreated", screen.root) // No model: not an explicit null bind.
        info(screen.author); assertEquals(2, screen.caption.childCount); visibleTimes(screen, firstText)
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
                info(screen.author); assertEquals(2, screen.caption.childCount); visibleTimes(screen, firstText)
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
        info(one.author); info(two.author, secondText)
        invoke(two.descOwner(), "U1", model(aid = "two", desc = "caption", time = second))
        info(one.author)
        assertEquals("[🇯🇵JP] creator", two.author.text.toString())
        one.author.text = "next creator"
        invoke(author, "U1", model(aid = "three", time = second))
        info(one.author, secondText, "next creator")
        // A different owner resolving the old aid must not close aid=three's controller.
        val old = Screen()
        invoke(old.descOwner(), "U1", model(aid = "one", desc = "old caption"))
        info(one.author, secondText, "next creator")
        assertEquals(first to "jp", (row(old).tag as PublishMetadataRow).snapshot())
    }

    @Test fun nestedAndQueuedAuthorBindsKeepLatestModelInsteadOfOuterCompletion() {
        val screen = Screen(); val owner = screen.authorOwner()
        invoke(owner, "Rr", model(aid = "outer"), duringProceed = {
            invoke(owner, "U1", model(aid = "latest", time = second))
        })
        info(screen.author, secondText)
        worker { invoke(owner, "U1", model(aid = "queued", time = first)) }
        invoke(owner, "U1", model(aid = "newest", time = second))
        shadowOf(Looper.getMainLooper()).idle()
        info(screen.author, secondText)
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
        info(screen.author); assertEquals(2, screen.caption.childCount)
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
        val firstRow = row(blank); val generated = row(captioned)
        configure(false)
        for (screen in listOf(blank, captioned)) {
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
            assertEquals(View.GONE, row(screen).visibility)
            assertNull(row(screen).contentDescription)
            assertEquals("metadata off never forces host alpha to 1", 1f, screen.text.alpha, 0f)
            nativeTimeUnchanged(screen, suppressed = false)
        }
        invoke(author, "U1", model(aid = "blank", time = second))
        invoke(desc, "Rr", model(aid = "captioned", desc = "caption", time = second, region = "ua"))
        blank.author.text = "latest host name"
        configure(true, rainbow = true)
        info(blank.author, secondText, "latest host name")
        assertSame(firstRow, row(blank)); assertSame(generated, row(captioned))
        assertEquals(second to "ua", (generated.tag as PublishMetadataRow).snapshot())
        val styled = firstRow.getChildAt(0) as TextView
        val spans = styled.text as Spanned
        val colors = spans.getSpans(0, spans.length, android.text.style.ForegroundColorSpan::class.java)
        assertTrue(colors.isNotEmpty()); assertTrue(colors.map { it.foregroundColor }.distinct().size > 1)
        assertEquals("latest host name", blank.author.text.toString())
        configure(false); configure(true)
        info(blank.author, secondText, "latest host name")
        visibleTimes(blank, secondText); visibleTimes(captioned, secondText)
    }

    @Test fun dualControlCallbacksAppendOnlyToVisibleNicknameAndPreserveNativeTimeSlot() {
        for ((nativeText, nativeVisibility) in listOf("" to View.GONE,
            "native post time" to View.INVISIBLE, "native post time" to View.VISIBLE)) {
            val screen = Screen(nativeText, nativeVisibility); val owner = Author()
            invoke(owner, "onViewCreated", screen.root)
            assertSame(screen.author, owner.LLJLILLLLZIIL)
            assertSame(screen.nativeTime, owner.LLJLL)
            for (callback in listOf("U1", "Rr", "U1", "Rr")) {
                invoke(owner, callback, model(desc = " \n\t"))
                info(screen.author); visibleTimes(screen, firstText)
                assertEquals(2, screen.caption.childCount)
                assertEquals(2, screen.root.childCount)
                invoke(owner, "onViewCreated", screen.root)
                info(screen.author); nativeTimeUnchanged(screen)
            }
            invoke(owner, "Rr", model(time = second))
            info(screen.author, secondText); visibleTimes(screen, secondText)
        }
    }

    @Test fun exactNicknameFieldBeatsNativeTimeSlotAndDuplicateIdDecoys() {
        val screen = Screen(); val owner = Author()
        invoke(owner, "onViewCreated", screen.root)
        screen.author.id = View.NO_ID
        screen.nativeTime.id = 2131397052 // ID traversal alone now points at the wrong host slot.
        val decoy = TextView(activity).apply { id = 2131397052; text = "decoy nickname" }
        screen.root.addView(decoy)
        // Independent row mounting does not append to the exact nickname field anymore.
        // Malformed/ambiguous IDs must fail closed, never mount into an uncertain local tree.
        repeat(3) {
            invoke(owner, "U1", model())
            invoke(owner, "Rr", model(time = second))
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
            assertSame(screen.author, owner.LLJLILLLLZIIL)
            assertSame(screen.nativeTime, owner.LLJLL)
            assertEquals("decoy nickname", decoy.text.toString())
            assertEquals(View.VISIBLE, decoy.visibility)
            assertEquals(1, screen.caption.childCount)
            assertTrue(metadataRows(screen).isEmpty())
            nativeTimeUnchanged(screen, false)
        }
        screen.author.id = 2131397052
        screen.nativeTime.id = 2131400082
        screen.root.removeView(decoy)
        invoke(owner, "Rr", model(time = second))
        info(screen.author, secondText); visibleTimes(screen, secondText)
        assertEquals("exact native field remains untouched after valid row recovery", screen.nativeTimeText, screen.nativeTime.text.toString())
        assertEquals(2, screen.caption.childCount)
    }

    @Test fun nullNicknameFieldFallsBackOnlyToUniqueNicknameIdAndRejectsAmbiguity() {
        val screen = Screen("", View.GONE)
        screen.root.removeView(screen.caption) // Exercise nickname fallback only when b5t is truly absent.
        val owner = Author(); invoke(owner, "onViewCreated", screen.root)
        owner.LLJLILLLLZIIL = null
        invoke(owner, "U1", model()); info(screen.author); visibleTimes(screen, firstText)
        invoke(owner, "Rr", model(time = second)); info(screen.author, secondText)
        assertNull(owner.LLJLILLLLZIIL)
        val ambiguous = Screen("native relative time", View.VISIBLE)
        ambiguous.root.removeView(ambiguous.caption)
        val target = Author(); invoke(target, "onViewCreated", ambiguous.root)
        target.LLJLILLLLZIIL = null
        val duplicate = TextView(activity).apply { id = 2131397052; text = "duplicate nickname" }
        ambiguous.authorStrip.addView(duplicate)
        invoke(target, "U1", model(aid = "ambiguous")); invoke(target, "Rr", model(aid = "ambiguous"))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(8200))
        assertEquals("[🇯🇵JP] creator", ambiguous.author.text.toString())
        assertEquals("duplicate nickname", duplicate.text.toString())
        assertEquals(View.VISIBLE, duplicate.visibility)
        assertTrue(metadataRows(ambiguous).isEmpty()); nativeTimeUnchanged(ambiguous, suppressed = false)
        info(screen.author, secondText); visibleTimes(screen, secondText)
        ambiguous.authorStrip.removeView(duplicate)
        invoke(target, "Rr", model(aid = "ambiguous"))
        info(ambiguous.author); visibleTimes(ambiguous, firstText)
        assertNull(target.LLJLILLLLZIIL); assertSame(ambiguous.nativeTime, target.LLJLL)
    }

    @Test fun lateAttachAndHostNicknameRewritePreservePrefixSpansThroughInstalledCallbacks() {
        val screen = Screen("", View.GONE); stage.removeView(screen.root)
        val owner = Author(); invoke(owner, "U1", model()); invoke(owner, "onViewCreated", screen.root)
        assertFalse(screen.author.isAttachedToWindow)
        assertEquals("[🇯🇵JP] creator", screen.author.text.toString()); nativeTimeUnchanged(screen, false)
        val name = "[🇺🇦UA] renamed"; val span = StyleSpan(android.graphics.Typeface.BOLD)
        fun hostText() = SpannableString(name).apply {
            setSpan(span, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        screen.author.text = hostText()
        stage.addView(screen.root); shadowOf(Looper.getMainLooper()).idle()
        invoke(owner, "Rr", model()) // Row lifecycle is container-owned across detach.
        fun preservedPrefix() {
            val text = screen.author.text as Spanned
            assertEquals(name, text.toString()); assertEquals(0, text.getSpanStart(span))
            assertEquals(name.length, text.getSpanEnd(span))
            assertEquals(Spanned.SPAN_EXCLUSIVE_EXCLUSIVE, text.getSpanFlags(span))
        }
        info(screen.author, name = name); visibleTimes(screen, firstText); preservedPrefix()
        repeat(3) {
            screen.author.text = hostText()
            invoke(owner, "Rr", model(time = second)); invoke(owner, "U1", model(time = second))
            info(screen.author, secondText, name); preservedPrefix(); visibleTimes(screen, secondText)
        }
        stage.removeView(screen.root); assertEquals(name, screen.author.text.toString())
        invoke(owner, "Rr", model()); stage.addView(screen.root)
        shadowOf(Looper.getMainLooper()).idle(); invoke(owner, "onViewCreated", screen.root)
        info(screen.author, name = name); preservedPrefix(); visibleTimes(screen, firstText)
    }

    @Test fun sameAidRegionsFollowRegisteredAuthorDescAndCellCallbacksAndClearInvalidValues() {
        val formattedRegions = listOf("(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC", "(US) United States \uFFFC")
        val steps = listOf(" jp " to "(JP) Japan \uFFFC", "uA" to "(UA) Ukraine \uFFFC", null to null,
            " \n\t" to null, "USA" to null, "J1" to null, " us " to "(US) United States \uFFFC")
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen(); val owner = runtimeOwner(screen, kind)
            val name = "[🇺🇸US] pinkvibe"
            screen.author.text = name
            val aid = "region-$kind"
            for ((index, step) in steps.withIndex()) {
                val (raw, expected) = step
                bindRuntimeModel(owner, model(aid = aid, region = raw),
                    method = if (index % 2 == 0) "U1" else "Rr")
                info(screen.author, name = name, expectedRegion = raw)
                assertEquals(2, screen.caption.childCount)
                visibleTimes(screen, firstText)
                visibleRegion(screen, expected, *formattedRegions.filter { it != expected }.toTypedArray())
            }
            // Absence of the author itself must not fall back to the visible US prefix.
            bindRuntimeModel(owner, Params(Aweme(aid, "", first, null)), method = "Rr")
            info(screen.author, name = name, expectedRegion = null)
            visibleRegion(screen, null, *formattedRegions.toTypedArray())
            for (invalidTime in listOf(0L, -1L, 253402300800L, Long.MAX_VALUE)) {
                bindRuntimeModel(owner, model(aid = aid, time = invalidTime, region = "ua"))
                clearedMetadata(screen, name)
                assertEquals(0, visibleOccurrences(screen, firstText))
                assertEquals(0, visibleOccurrences(screen, secondText))
                visibleRegion(screen, null, *formattedRegions.toTypedArray())
            }
            bindRuntimeModel(owner, model(aid = aid, time = second, region = "ua"), method = "Rr")
            info(screen.author, secondText, name, expectedRegion = "ua")
            visibleTimes(screen, secondText)
            visibleRegion(screen, "(UA) Ukraine \uFFFC", "(JP) Japan \uFFFC", "(US) United States \uFFFC")
        }
    }

    @Test fun detachedConfigUpdatesKeepLatestRegionAndHostSpansThroughAuthorCallbacks() {
        val screen = Screen("", View.GONE); stage.removeView(screen.root)
        val owner = Author(); val aid = "detached-region"; val name = "[🇺🇸US] pinkvibe"
        val hostStyle = StyleSpan(android.graphics.Typeface.BOLD)
        val hostColor = android.text.style.ForegroundColorSpan(Color.MAGENTA)
        fun hostText() = SpannableString(name).apply {
            setSpan(hostStyle, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(hostColor, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        fun preservedHost() {
            val text = screen.author.text as Spanned; assertEquals(name, text.toString())
            for (span in listOf(hostStyle, hostColor)) {
                assertEquals(0, text.getSpanStart(span)); assertEquals(name.length, text.getSpanEnd(span))
                assertEquals(Spanned.SPAN_EXCLUSIVE_EXCLUSIVE, text.getSpanFlags(span))
            }
            assertEquals(Color.MAGENTA, hostColor.foregroundColor)
            assertEquals(2, text.getSpans(0, text.length, Any::class.java).size)
        }
        screen.author.text = hostText()
        invoke(owner, "U1", model(aid = aid, region = "jp")); invoke(owner, "onViewCreated", screen.root)
        configure(false); invoke(owner, "Rr", model(aid = aid, time = second, region = "ua"))
        screen.author.text = hostText(); configure(true, rainbow = true); preservedHost()
        stage.addView(screen.root); shadowOf(Looper.getMainLooper()).idle()
        invoke(owner, "onViewCreated", screen.root)
        info(screen.author, secondText, name, expectedRegion = "ua")
        preservedHost(); visibleTimes(screen, secondText)
        visibleRegion(screen, "(UA) Ukraine \uFFFC", "(JP) Japan \uFFFC", "(US) United States \uFFFC")
        val generated = row(screen)
        for (label in (0 until generated.childCount).map { generated.getChildAt(it) as TextView }
            .filter { it.visibility == View.VISIBLE }) {
            val styled = label.text as Spanned
            val colors = styled.getSpans(0, styled.length, android.text.style.ForegroundColorSpan::class.java)
            assertTrue(colors.map { it.foregroundColor }.distinct().size > 1)
            for (index in 0 until styled.length) assertTrue(styled.getSpans(index, index + 1,
                android.text.style.ForegroundColorSpan::class.java).isNotEmpty())
        }
        configure(false); clearedMetadata(screen, name); preservedHost()
        stage.removeView(screen.root); invoke(owner, "U1", model(aid = aid, time = first, region = null))
        configure(true); stage.addView(screen.root); shadowOf(Looper.getMainLooper()).idle()
        invoke(owner, "onViewCreated", screen.root)
        info(screen.author, name = name, expectedRegion = null); preservedHost(); visibleTimes(screen, firstText)
        visibleRegion(screen, null, "(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC", "(US) United States \uFFFC")
    }

    @Test fun localePreferenceRevisionRerendersBothPlacementsWithoutAnotherModelBind() {
        val blank = Screen(); val captioned = Screen()
        val author = blank.authorOwner(); val desc = captioned.descOwner()
        invoke(author, "U1", model(aid = "locale-blank", region = "ua"))
        invoke(desc, "Rr", model(aid = "locale-caption", desc = "caption", region = "ua"))
        val blankRow = captionMetadata(blank, firstText, "(UA) Ukraine \uFFFC")
        val generated = captionMetadata(captioned, firstText, "(UA) Ukraine \uFFFC")
        for ((locale, expected, absent) in listOf(Triple("zh", "（UA）乌克兰 \uFFFC", "(UA) Ukraine \uFFFC"),
            Triple("en", "(UA) Ukraine \uFFFC", "（UA）乌克兰 \uFFFC"))) {
            configureLocale(locale) // Real preference listener -> ConfigClient -> installed subscription.
            assertSame(blankRow, captionMetadata(blank, firstText, expected))
            assertSame(generated, captionMetadata(captioned, firstText, expected))
            info(blank.author, expectedRegion = "ua")
            for (screen in listOf(blank, captioned)) {
                assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
                visibleTimes(screen, firstText); visibleRegion(screen, expected, absent, "(JP) Japan \uFFFC")
            }
        }
    }

    @Test fun sameAidBlankCaptionTransitionsMoveTimeAndRegionTogetherAcrossRegisteredOwners() {
        val screen = Screen("native relative time", View.VISIBLE)
        val name = "[🇺🇸US] pinkvibe"
        screen.author.text = name
        val author = Author(); val desc = Desc()
        val cell = Cell().also { it.root = screen.root }
        val aid = "same-placement"
        invoke(author, "U1", model(aid = aid, region = "jp"))
        invoke(author, "onViewCreated", screen.root)
        invoke(desc, "onViewCreated", screen.root) // Unbound view must not retire verified inline metadata.
        info(screen.author, name = name, expectedRegion = "jp")
        visibleTimes(screen, firstText); visibleRegion(screen, "(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC", "(US) United States \uFFFC")
        repeat(3) {
            for (callback in listOf("U1", "Rr")) {
                invoke(desc, callback, model(aid = aid, desc = "caption", time = second, region = "ua"))
                val generated = captionMetadata(screen, secondText, "(UA) Ukraine \uFFFC")
                assertEquals(second to "ua", (generated.tag as PublishMetadataRow).snapshot())
                assertEquals(name, screen.author.text.toString())
                assertEquals(0, visibleOccurrences(screen, firstText))
                visibleTimes(screen, secondText)
                visibleRegion(screen, "(UA) Ukraine \uFFFC", "(JP) Japan \uFFFC", "(US) United States \uFFFC")
                invoke(cell, "fixtureBind", model(aid = aid, desc = " \n\t", region = "us").aweme)
                info(screen.author, name = name, expectedRegion = "us")
                assertEquals(2, screen.caption.childCount)
                assertSame(generated, row(screen)); assertSame(screen.caption, generated.parent)
                assertEquals(1f, screen.text.alpha, 0f)
                assertEquals(0, visibleOccurrences(screen, secondText))
                visibleTimes(screen, firstText)
                visibleRegion(screen, "(US) United States \uFFFC", "(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC")
            }
            invoke(author, "Rr", model(aid = aid, time = second, region = null))
            info(screen.author, secondText, name, expectedRegion = null)
            assertEquals(2, screen.caption.childCount)
            visibleTimes(screen, secondText)
            visibleRegion(screen, null, "(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC", "(US) United States \uFFFC")
            invoke(author, "onViewCreated", screen.root)
            info(screen.author, secondText, name, expectedRegion = null)
        }
    }

    @Test fun queuedAndNestedSameAidRegionBindsCannotRestoreOlderModelRegion() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen(); val owner = runtimeOwner(screen, kind)
            val aid = "region-generation-$kind"
            bindRuntimeModel(owner, model(aid = aid, region = "jp"))
            worker { bindRuntimeModel(owner, model(aid = aid, region = "ua"), method = "Rr") }
            bindRuntimeModel(owner, model(aid = aid, region = "us"))
            shadowOf(Looper.getMainLooper()).idle()
            info(screen.author, expectedRegion = "us")
            visibleTimes(screen, firstText)
            visibleRegion(screen, "(US) United States \uFFFC", "(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC")
            bindRuntimeModel(owner, model(aid = aid, region = "jp"), method = "Rr", duringProceed = {
                bindRuntimeModel(owner, model(aid = aid, region = "ua"))
            })
            info(screen.author, expectedRegion = "ua")
            visibleTimes(screen, firstText)
            visibleRegion(screen, "(UA) Ukraine \uFFFC", "(JP) Japan \uFFFC", "(US) United States \uFFFC")
            worker { bindRuntimeModel(owner, model(aid = aid, region = "us")) }
            bindRuntimeModel(owner, model(aid = aid, region = "bad"), method = "Rr")
            shadowOf(Looper.getMainLooper()).idle()
            info(screen.author, expectedRegion = "bad")
            visibleTimes(screen, firstText)
            visibleRegion(screen, null, "(JP) Japan \uFFFC", "(UA) Ukraine \uFFFC", "(US) United States \uFFFC")
            assertEquals(2, screen.caption.childCount)
        }
    }

    @Test fun blankCaptionExactInformationRowPreservesNicknameSpansAndLayoutThroughRealCallbacks() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen("native relative time", View.VISIBLE)
            val name = "[🇺🇸US] pinkvibe"
            val style = StyleSpan(android.graphics.Typeface.BOLD)
            val color = android.text.style.ForegroundColorSpan(Color.MAGENTA)
            screen.author.text = SpannableString(name).apply {
                setSpan(style, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(color, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val labelParams = screen.author.layoutParams
            val rootParams = screen.authorBlock.layoutParams
            val tag = Any(); screen.author.tag = tag
            var clicks = 0; screen.author.setOnClickListener { clicks++ }
            val originalSize = screen.author.textSize; val originalTypeface = screen.author.typeface
            screen.nativeTime.visibility = View.GONE
            frame()
            val baseline = listOf(screen.author.left, screen.author.top, screen.author.right, screen.author.bottom,
                screen.authorStrip.height, screen.authorBlock.height)
            screen.nativeTime.visibility = View.VISIBLE
            frame()
            val owner = runtimeOwner(screen, kind)
            val aid = "unchanged-nickname-$kind"
            bindRuntimeModel(owner, model(aid = aid, desc = null))
            val generated = row(screen)
            for ((index, caption) in listOf<String?>(null, "", " \n\t", "caption", "").withIndex()) {
                bindRuntimeModel(owner, model(aid = aid, desc = caption, time = second, region = "ua"),
                    method = if (index % 2 == 0) "U1" else "Rr")
                info(screen.author, secondText, name, expectedRegion = "ua")
                assertSame(generated, row(screen)); visibleTimes(screen, secondText)
                assertEquals("nickname bounds equal the same native-GONE host layout", baseline,
                    listOf(screen.author.left, screen.author.top, screen.author.right, screen.author.bottom,
                        screen.authorStrip.height, screen.authorBlock.height))
                assertSame(labelParams, screen.author.layoutParams); assertSame(rootParams, screen.authorBlock.layoutParams)
                assertEquals(0, screen.authorStrip.indexOfChild(screen.author))
                assertSame(screen.authorStrip, screen.author.parent); assertSame(tag, screen.author.tag)
                assertEquals(originalSize, screen.author.textSize, 0f); assertSame(originalTypeface, screen.author.typeface)
                assertEquals(1, screen.author.maxLines)
                assertEquals(android.text.TextUtils.TruncateAt.END, screen.author.ellipsize)
                val styled = screen.author.text as Spanned
                assertEquals(name, styled.toString())
                for (span in listOf(style, color)) {
                    assertEquals(0, styled.getSpanStart(span)); assertEquals(name.length, styled.getSpanEnd(span))
                    assertEquals(Spanned.SPAN_EXCLUSIVE_EXCLUSIVE, styled.getSpanFlags(span))
                }
                assertEquals(2, styled.getSpans(0, styled.length, Any::class.java).size)
                assertTrue(screen.author.performClick()); assertEquals(index + 1, clicks)
                assertEquals("author strip height and nickname vertical placement must not be rewritten",
                    baseline[1], screen.author.top)
                assertEquals(baseline[3], screen.author.bottom)
                assertEquals(baseline[4], screen.authorStrip.height)
                assertEquals(baseline[5], screen.authorBlock.height)
            }
        }
    }

    @Test fun nativeTimestampWaitsForMeasuredAttachedShownCompleteReplacementAndRestoresOnHiddenFrames() {
        for (kind in listOf("author", "desc", "cell")) for (captioned in listOf(false, true)) {
            val screen = Screen("native relative time", View.VISIBLE)
            val owner = runtimeOwner(screen, kind); val aid = "visibility-$kind-$captioned"
            bindRuntimeModel(owner, model(aid = aid, desc = if (captioned) "caption" else ""))
            val generated = row(screen); val controller = generated.tag as PublishMetadataRow
            assertTrue((generated.getChildAt(0) as TextView).text.isNotEmpty())
            assertEquals("nonempty text before layout is not evidence", 0, generated.width)
            assertFalse(controller.hasVisibleTime()); assertFalse(PublishMetadataHook.hasVisibleTime(aid))
            nativeTimeUnchanged(screen, suppressed = false)
            visibleTimes(screen, firstText)
            assertTrue(controller.hasVisibleTime()); assertTrue(PublishMetadataHook.hasVisibleTime(aid))
            val time = generated.getChildAt(0) as TextView
            val changes: List<Pair<() -> Unit, () -> Unit>> = listOf(
                ({ generated.visibility = View.INVISIBLE }) to ({ generated.visibility = View.VISIBLE }),
                ({ generated.alpha = 0f }) to ({ generated.alpha = 1f }),
                ({ screen.caption.alpha = 0f }) to ({ screen.caption.alpha = 1f }),
                ({ transitionAlpha(screen.caption, 0f) }) to ({ transitionAlpha(screen.caption, 1f) }),
                ({ screen.caption.visibility = View.INVISIBLE }) to ({ screen.caption.visibility = View.VISIBLE }),
                ({ time.visibility = View.INVISIBLE }) to ({ time.visibility = View.VISIBLE }),
                ({ time.clipBounds = android.graphics.Rect(0, 0, time.width, 1) }) to ({ time.clipBounds = null }),
                ({ time.layout(time.left, time.top, time.right, time.top + 1) }) to ({ time.requestLayout(); frame() }),
                ({ time.layout(time.left, time.top, time.left, time.bottom) }) to ({ time.requestLayout(); frame() }))
            for ((hide, restore) in changes) {
                hide(); activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
                assertFalse("hidden/transparent/zero-size/clipped replacement must not suppress", controller.hasVisibleTime())
                assertFalse(PublishMetadataHook.hasVisibleTime(aid)); nativeTimeUnchanged(screen, suppressed = false)
                restore(); frame(); assertTrue(controller.hasVisibleTime()); nativeTimeUnchanged(screen)
            }
            stage.removeView(screen.root)
            assertFalse(PublishMetadataHook.hasVisibleTime(aid)); nativeTimeUnchanged(screen, suppressed = false)
        }
    }

    @Test fun nativeTimestampRestoresForOffNullInvalidTimeAndDisposeAcrossRegisteredOwners() {
        for (kind in listOf("author", "desc", "cell")) for (captioned in listOf(false, true)) {
            val screen = Screen("native relative time", View.VISIBLE)
            val owner = runtimeOwner(screen, kind); val aid = "restoration-$kind-$captioned"
            fun item(time: Long = first) = model(aid = aid, desc = if (captioned) "caption" else "", time = time)
            bindRuntimeModel(owner, item()); visibleTimes(screen, firstText)
            configure(false); nativeTimeUnchanged(screen, false)
            assertFalse(PublishMetadataHook.hasVisibleTime(aid))
            configure(true); visibleTimes(screen, firstText)
            for (invalid in listOf(0L, -1L, 253402300800L, Long.MAX_VALUE)) {
                bindRuntimeModel(owner, item(invalid)); frame(); nativeTimeUnchanged(screen, false)
                assertFalse(PublishMetadataHook.hasVisibleTime(aid))
            }
            bindRuntimeModel(owner, item(second)); visibleTimes(screen, secondText)
            bindRuntimeModel(owner, null); frame(); clearedMetadata(screen)
            assertFalse(PublishMetadataHook.hasVisibleTime(aid))
            bindRuntimeModel(owner, item()); visibleTimes(screen, firstText)
            PublishMetadataHook.disposeRows(); frame(); clearedMetadata(screen)
            assertFalse(PublishMetadataHook.hasVisibleTime(aid))
        }
    }

    @Test fun verifiedAuthorFallbackUsesSeparateRowBelowExactRootThenPromotesEvenWhenCaptionIsBlank() {
        val screen = Screen("native relative time", View.VISIBLE)
        screen.root.removeView(screen.caption)
        val owner = screen.authorOwner(); val aid = "safe-author-fallback"
        val authorParams = screen.author.layoutParams; val rootParams = screen.authorBlock.layoutParams
        invoke(owner, "U1", model(aid = aid, region = "ua"))
        val fallback = metadataRows(screen).single()
        val fallbackHost = fallback.parent as LinearLayout
        assertTrue(PublishMetadataRow.isAuthorFallback(fallbackHost))
        assertSame(screen.root, fallbackHost.parent)
        assertEquals(screen.root.indexOfChild(screen.authorBlock) + 1, screen.root.indexOfChild(fallbackHost))
        assertEquals(LinearLayout.VERTICAL, fallbackHost.orientation)
        assertSame(rootParams, screen.authorBlock.layoutParams); assertSame(authorParams, screen.author.layoutParams)
        info(screen.author, expectedRegion = "ua"); visibleTimes(screen, firstText)
        assertTrue(fallback.top >= 0); assertTrue(fallbackHost.top >= screen.authorBlock.bottom)
        screen.root.addView(screen.caption)
        val desc = screen.descOwner(); invoke(desc, "onViewCreated", screen.caption)
        assertSame(fallback, metadataRows(screen).single()) // Unbound view alone cannot replace known data.
        invoke(desc, "Rr", model(aid = aid, desc = " \n\t", time = second, region = "us"))
        info(screen.author, secondText, expectedRegion = "us"); visibleTimes(screen, secondText)
        assertNull(fallback.parent); assertNull(fallback.tag); assertNull(fallbackHost.parent)
        assertEquals(1, metadataRows(screen).size); assertEquals(2, screen.root.childCount)
        assertSame(rootParams, screen.authorBlock.layoutParams); assertSame(authorParams, screen.author.layoutParams)
    }

    @Test fun unknownAuthorParentsAndAdjacentVideoAmbiguityFailClosedWithoutInlineOrNativeSuppression() {
        for (shape in listOf("horizontal", "frame", "unknown-root", "adjacent")) {
            val screen = Screen("native relative time", View.VISIBLE)
            screen.root.removeView(screen.caption)
            when (shape) {
                "horizontal" -> screen.root.orientation = LinearLayout.HORIZONTAL
                "frame" -> {
                    screen.root.removeView(screen.authorBlock)
                    screen.root.addView(FrameLayout(activity).also { it.addView(screen.authorBlock) })
                }
                "unknown-root" -> screen.authorBlock.id = View.NO_ID
                "adjacent" -> screen.root.addView(FrameLayout(activity).apply {
                    id = 0x7f0a2d20
                    addView(TextView(activity).apply { id = 2131397052; text = "adjacent creator" })
                    addView(TextView(activity).apply { id = 2131400082; text = "adjacent relative time" })
                })
            }
            val params = screen.author.layoutParams; val owner = screen.authorOwner()
            invoke(owner, "U1", model(aid = "unsafe-$shape"))
            invoke(owner, "Rr", model(aid = "unsafe-$shape", time = second))
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(8200)); frame()
            assertTrue(metadataRows(screen).isEmpty()); assertSame(params, screen.author.layoutParams)
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
            nativeTimeUnchanged(screen, false); assertFalse(PublishMetadataHook.hasVisibleTime("unsafe-$shape"))
        }
    }

    @Test fun visibleNativeTimeIsScopedToAidAndSharedOwnersUntilLastClear() {
        val one = Screen("native one", View.VISIBLE); val two = Screen("native two", View.VISIBLE)
        val author = one.authorOwner(); val desc = one.descOwner(); val other = two.authorOwner()
        invoke(author, "U1", model(aid = "native-one", region = "jp"))
        invoke(desc, "Rr", model(aid = "native-one", region = "jp"))
        invoke(other, "U1", model(aid = "native-two", time = second, region = "ua"))
        visibleTimes(one, firstText); visibleTimes(two, secondText)
        assertEquals(1, metadataRows(one).size); assertEquals(1, metadataRows(two).size)
        invoke(author, "U1", null); visibleTimes(one, firstText); visibleTimes(two, secondText)
        invoke(desc, "Rr", Params(null)); frame()
        nativeTimeUnchanged(one, false); visibleTimes(two, secondText)
        assertEquals(0, visibleOccurrences(one, secondText))
        visibleRegion(two, "(UA) Ukraine \uFFFC", "(JP) Japan \uFFFC")
        assertFalse(PublishMetadataHook.hasVisibleTime("native-one"))
        assertTrue(PublishMetadataHook.hasVisibleTime("native-two"))
    }

    @Test fun exactNativeFieldBeatsDuplicateIdsAndAmbiguousFallbackCannotHideOtherViews() {
        val screen = Screen("exact native time", View.VISIBLE); val owner = screen.authorOwner()
        val decoy = TextView(activity).apply { id = 2131400082; text = "decoy native time" }
        stage.addView(decoy) // Outside this video's local tree; exact owner field must win.
        screen.nativeTime.id = View.NO_ID
        invoke(owner, "U1", model(aid = "native-field-priority"))
        visibleTimes(screen, firstText); assertEquals(View.VISIBLE, decoy.visibility)
        assertEquals("decoy native time", decoy.text.toString()); assertSame(screen.nativeTime, owner.LLJLL)
        PublishMetadataHook.disposeRows(); frame(); nativeTimeUnchanged(screen, false)
        val ambiguous = Screen("native relative time", View.VISIBLE)
        val target = ambiguous.authorOwner(); target.LLJLL = null
        val duplicate = TextView(activity).apply { id = 2131400082; text = "another native time" }
        ambiguous.authorStrip.addView(duplicate)
        invoke(target, "U1", model(aid = "native-id-ambiguous")); frame()
        assertEquals(View.VISIBLE, ambiguous.nativeTime.visibility)
        assertEquals(View.VISIBLE, duplicate.visibility)
        assertEquals("[🇯🇵JP] creator", ambiguous.author.text.toString())
        assertNull(target.LLJLL)
    }

    @Test fun regionDiagnosticsCoverAllBoundSourcesWithoutRecordingUserData() {
        val entries = mutableListOf<Pair<String, String>>()
        HookRuntime.start("metadata-runtime") { tag, message -> entries += tag to message }
        val screen = Screen("native relative time", View.VISIBLE)
        val author = screen.authorOwner(); val desc = screen.descOwner(); val cell = Cell().also { it.root = screen.root }
        val secretAid = "do-not-log-this-video-identity"
        val secretCaption = "do-not-log-this-caption"
        invoke(author, "U1", model(aid = secretAid, desc = secretCaption, region = "jp"))
        invoke(author, "Rr", model(aid = secretAid, desc = secretCaption, region = null))
        invoke(desc, "U1", model(aid = secretAid, desc = secretCaption, region = "ua"))
        invoke(cell, "fixtureBind", model(aid = secretAid, desc = secretCaption, region = null).aweme)
        val messages = entries.filter { it.first == "PublishMetadataRegionDiag" }.map { it.second }
        assertTrue(messages.any { it.contains("source=author-U1") && it.contains("regionPresent=true") })
        assertTrue(messages.any { it.contains("source=author-Rr") && it.contains("regionPresent=false") && it.contains("sameOwnerAid=true") && it.contains("previousOwnerRegionPresent=true") })
        assertTrue(messages.any { it.contains("source=desc-U1") && it.contains("regionPresent=true") })
        assertTrue(messages.any { it.contains("source=cell-bind") && it.contains("regionPresent=false") && it.contains("previousRowRegionPresent=true") })
        assertTrue(messages.all { it.contains("sourceField=Aweme.author.region") })
        for (message in messages) for (privateValue in listOf(secretAid, secretCaption, "[🇯🇵JP] creator", "region=jp", "region=ua"))
            assertFalse("state-only diagnostics must not leak content", message.contains(privateValue))
        info(screen.author, expectedRegion = null)
    }

    // Resource-backed b65/b5t content, but bo() deliberately returns a shared container.
    // The extra FrameLayout is an UNKNOWN runtime wrapper, never a fallback insertion slot.
    private fun wrappedContent(screen: Screen): FrameLayout {
        screen.root.removeView(screen.authorBlock)
        val wrapper = FrameLayout(activity)
        wrapper.addView(screen.authorBlock, FrameLayout.LayoutParams(-2, -2))
        screen.root.addView(wrapper, 0, LinearLayout.LayoutParams(-1, -2))
        screen.authorStrip.layoutParams = FrameLayout.LayoutParams(-2, -2) // b65 XML is WRAP/WRAP.
        return wrapper
    }
    private fun contentOwner(screen: Screen, kind: String): ContentSlot = when (kind) {
        "author" -> Author().also { it.content = screen.authorBlock; invoke(it, "onViewCreated", stage) }
        "desc" -> Desc().also { it.content = screen.caption; invoke(it, "onViewCreated", stage) }
        else -> error(kind)
    }
    @Test fun sharedContainerAndInheritedContentGetterRenderOnlyTheOwningVideo() {
        val one = Screen("native first", View.VISIBLE); val two = Screen("native second", View.VISIBLE)
        wrappedContent(one); wrappedContent(two)
        val firstOwner = contentOwner(one, "author"); val secondOwner = contentOwner(two, "desc")
        bindRuntimeModel(firstOwner, model(aid = "content-one", desc = " \n\t"))
        bindRuntimeModel(secondOwner, model(aid = "content-two", desc = "caption", time = second, region = "ua"))
        assertTrue(firstOwner.contentReads > 0); assertTrue(secondOwner.contentReads > 0)
        assertSame(stage, (firstOwner as Author).bo()); assertSame(stage, (secondOwner as Desc).bo())
        info(one.author); info(two.author, secondText, expectedRegion = "ua")
        visibleTimes(one, firstText); visibleTimes(two, secondText)
        assertEquals(0, occurrences(one.root, secondText)); assertEquals(0, occurrences(two.root, firstText))
        assertSame(one.caption, row(one).parent); assertSame(two.caption, row(two).parent)
        assertEquals(1, metadataRows(one).size); assertEquals(1, metadataRows(two).size)
        bindRuntimeModel(firstOwner, null); frame(); nativeTimeUnchanged(one, false)
        visibleTimes(two, secondText)
    }

    @Test fun lateInheritedContentAppearsDuringBoundedRetryWithoutAnotherBind() {
        for (kind in listOf("author", "desc")) {
            val screen = Screen("native late", View.VISIBLE); wrappedContent(screen)
            val adjacent = Screen("native adjacent", View.VISIBLE) // Keep the aggregate genuinely ambiguous.
            val owner: ContentSlot = if (kind == "author") Author() else Desc()
            invoke(owner, "onViewCreated", stage)
            bindRuntimeModel(owner, model(aid = "late-content-$kind", desc = null))
            assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
            owner.content = if (kind == "author") screen.authorBlock else screen.caption
            if (owner is Author) { owner.LLJLILLLLZIIL = screen.author; owner.LLJLL = screen.nativeTime }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
            assertTrue(owner.contentReads > 0); info(screen.author); visibleTimes(screen, firstText)
            assertSame(screen.caption, row(screen).parent)
        }
    }

    @Test fun emptyContentGetterKeepsVerifiedCallbackRootAndNativeSafety() {
        val screen = Screen("native callback", View.VISIBLE)
        val owner = Author()
        invoke(owner, "onViewCreated", screen.authorBlock)
        bindRuntimeModel(owner, model(aid = "empty-content-safe-root", desc = null))
        assertTrue(owner.contentReads > 0); assertNull(owner.content)
        info(screen.author); visibleTimes(screen, firstText)
        val generated = row(screen); configure(false); nativeTimeUnchanged(screen, false)
        assertFalse(completeReplacement(screen)); configure(true)
        visibleTimes(screen, firstText); assertSame(generated, row(screen))
    }

    @Test fun foreignDetachedContentCannotBorrowAnotherOwnersVideoOrSuppressItsNativeTime() {
        val local = Screen("native local", View.VISIBLE); val foreign = Screen("native foreign", View.VISIBLE)
        stage.removeView(foreign.root) // Getter is not in this owner container or window.
        val owner = Author().also { it.content = foreign.authorBlock }
        invoke(owner, "onViewCreated", local.authorBlock)
        owner.LLJLILLLLZIIL = local.author; owner.LLJLL = local.nativeTime
        bindRuntimeModel(owner, model(aid = "foreign-getter", desc = null))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)); frame()
        assertTrue(metadataRows(foreign).isEmpty()); nativeTimeUnchanged(foreign, false)
        assertEquals(0, occurrences(foreign.root, firstText))
        // Either reject mismatched getter or safely use the exact callback tree; never foreign.
        if (metadataRows(local).isNotEmpty()) { info(local.author); visibleTimes(local, firstText) }
        else nativeTimeUnchanged(local, false)
        owner.content = local.authorBlock
        bindRuntimeModel(owner, model(aid = "foreign-getter", time = second), method = "Rr")
        info(local.author, secondText); visibleTimes(local, secondText)
        assertTrue(metadataRows(foreign).isEmpty()); nativeTimeUnchanged(foreign, false)
    }

    @Test fun goneDescriptionContentKeepsInformationRowAndSharedContentVisibilityRestoresNative() {
        for (kind in listOf("author", "desc")) {
            val screen = Screen("native visibility", View.VISIBLE); wrappedContent(screen)
            screen.text.text = ""; screen.captionBlock.visibility = View.GONE
            val owner = contentOwner(screen, kind)
            bindRuntimeModel(owner, model(aid = "content-gone-$kind", desc = " \n\t"))
            info(screen.author); visibleTimes(screen, firstText)
            val generated = row(screen)
            assertEquals(View.GONE, screen.captionBlock.visibility)
            assertSame(screen.caption, generated.parent)
            screen.caption.alpha = 0f; activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
            assertFalse(completeReplacement(screen)); nativeTimeUnchanged(screen, false)
            screen.caption.alpha = 1f; visibleTimes(screen, firstText)
            screen.caption.clipBounds = android.graphics.Rect(0, 0, screen.caption.width, 1)
            activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
            assertFalse(completeReplacement(screen)); nativeTimeUnchanged(screen, false)
            screen.caption.clipBounds = null; visibleTimes(screen, firstText)
            bindRuntimeModel(owner, model(aid = "reused-content-$kind", time = second, region = "ua"))
            visibleTimes(screen, secondText); info(screen.author, secondText, expectedRegion = "ua")
            assertSame(generated, row(screen)); assertEquals(0, occurrences(screen.root, firstText))
            configure(false); nativeTimeUnchanged(screen, false); assertFalse(completeReplacement(screen))
            configure(true); visibleTimes(screen, secondText)
            stage.removeView(screen.root); nativeTimeUnchanged(screen, false)
        }
    }

    @Test fun goneWholeCaptionDoesNotGetForcedVisibleAndPromotesOnlyAfterSafeRemount() {
        val screen = Screen("native hidden caption", View.VISIBLE)
        screen.caption.visibility = View.GONE
        val author = contentOwner(screen, "author")
        bindRuntimeModel(author, model(aid = "whole-caption-gone", desc = ""))
        val fallback = metadataRows(screen).single()
        assertTrue(PublishMetadataRow.isAuthorFallback(fallback.parent as LinearLayout))
        assertEquals(View.GONE, screen.caption.visibility)
        assertEquals(1, screen.caption.childCount); visibleTimes(screen, firstText)
        screen.caption.visibility = View.VISIBLE
        val desc = contentOwner(screen, "desc")
        bindRuntimeModel(desc, model(aid = "whole-caption-gone", desc = "caption", time = second, region = "ua"), method = "Rr")
        assertNull(fallback.parent); assertNull(fallback.tag)
        info(screen.author, secondText, expectedRegion = "ua"); visibleTimes(screen, secondText)
        assertEquals(1, metadataRows(screen).size); assertEquals(2, screen.root.childCount)
    }

    // Real on-device resource/shape contract. Reuse existing registered callbacks and
    // measured rendering oracle so this compiles against the pre-fix production too.
    private inner class RuntimeSlots(val screen: Screen) {
        val outer = LinearLayout(activity).apply { id = 2131364361; orientation = LinearLayout.VERTICAL }
        val slot = LinearLayout(activity).apply { id = 2131377535; orientation = LinearLayout.VERTICAL }
        val authorWrapper = LinearLayout(activity).apply { id = 2131368686; orientation = LinearLayout.HORIZONTAL }
        val descWrapper = FrameLayout(activity).apply { id = 2131368686 }
        init {
            screen.root.removeView(screen.authorBlock); screen.root.removeView(screen.caption)
            authorWrapper.addView(screen.authorBlock, LinearLayout.LayoutParams(-2, -2))
            descWrapper.addView(screen.caption, FrameLayout.LayoutParams(-1, -2))
            slot.addView(authorWrapper, LinearLayout.LayoutParams(-1, -2))
            slot.addView(descWrapper, LinearLayout.LayoutParams(-1, -2))
            outer.addView(slot, LinearLayout.LayoutParams(-1, -2)); screen.root.addView(outer)
            screen.text.text = ""
        }
        fun owner(kind: String): Any = when (kind) {
            "author" -> Author().also { it.content = screen.authorBlock; invoke(it, "onViewCreated", authorWrapper) }
            "desc" -> Desc().also { it.content = screen.caption; invoke(it, "onViewCreated", descWrapper) }
            "cell" -> Cell().also { it.root = screen.root }
            else -> error(kind)
        }
        fun fallback(): LinearLayout {
            val generated = metadataRows(screen).single()
            val host = generated.parent as LinearLayout
            assertTrue(PublishMetadataRow.isAuthorFallback(host))
            assertSame(slot, host.parent)
            assertEquals(slot.indexOfChild(authorWrapper) + 1, slot.indexOfChild(host))
            assertEquals(LinearLayout.VERTICAL, host.orientation)
            assertEquals(1, screen.caption.childCount)
            assertEquals(1, occurrences(screen.root, PublishMetadataRow.format((generated.tag as PublishMetadataRow).snapshot().first)!!))
            return host
        }
    }

    @Test fun registeredRealSlotWithExtraSiblingsAndCaptionTitleMigratesWithoutRebind() {
        for (kind in listOf("author", "desc", "cell")) for (textTitle in listOf(false, true)) {
            val screen = Screen("native real slot", View.VISIBLE); val slots = RuntimeSlots(screen)
            repeat(8) { slots.slot.addView(FrameLayout(activity).apply {
                id = 2131368686; visibility = View.GONE
            }, 0) }
            slots.slot.addView(FrameLayout(activity).apply { id = 2131368686 })
            val descriptionFrame = FrameLayout(activity).apply { id = 0x7f0a20d4 }
            val line = LinearLayout(activity).apply { id = 0x7f0a212e }
            val content = FrameLayout(activity).apply { id = 0x7f0a2108 }
            (screen.text.parent as android.view.ViewGroup).removeView(screen.text)
            content.addView((if (textTitle) TextView(activity) else FrameLayout(activity)).apply {
                id = 2131397052; visibility = View.GONE
            })
            content.addView(screen.text); line.addView(content); descriptionFrame.addView(line); screen.caption.addView(descriptionFrame)
            val owner = slots.owner(kind)
            bindRuntimeModel(owner, model(aid = "real-slot-$kind-$textTitle", desc = "caption", region = "ua"))
            visibleTimes(screen, firstText)
            assertSame(screen.caption, metadataRows(screen).single().parent)
            bindRuntimeModel(owner, model(aid = "real-slot-$kind-$textTitle", desc = "", region = "ua"), method = "Rr")
            slots.descWrapper.visibility = View.GONE
            visibleTimes(screen, firstText)
            val host = metadataRows(screen).single().parent as LinearLayout
            assertTrue(PublishMetadataRow.isAuthorFallback(host)); assertSame(slots.slot, host.parent)
            assertEquals(slots.slot.indexOfChild(slots.authorWrapper) + 1, slots.slot.indexOfChild(host))
            assertEquals(View.GONE, slots.descWrapper.visibility)
            slots.descWrapper.visibility = View.VISIBLE
            visibleTimes(screen, firstText); assertNull(host.parent)
            assertSame(screen.caption, metadataRows(screen).single().parent)
            assertEquals(1, occurrences(screen.root, "(UA) Ukraine \uFFFC"))
            bindRuntimeModel(owner, null); frame(); assertTrue(metadataRows(screen).isEmpty())
            stage.removeView(screen.root)
        }
    }

    @Test fun registeredCallbacksMigrateLaterGoneDescriptionWrapperWithoutAnotherBind() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen("native runtime", View.VISIBLE); val slots = RuntimeSlots(screen)
            val owner = slots.owner(kind); val aid = "later-gone-$kind"
            val hostParams = screen.authorBlock.layoutParams; val titleParams = screen.author.layoutParams
            val wrapperParams = slots.descWrapper.layoutParams
            bindRuntimeModel(owner, model(aid = aid, desc = "")); visibleTimes(screen, firstText)
            val original = row(screen); assertSame(screen.caption, original.parent)
            slots.descWrapper.visibility = View.GONE
            visibleTimes(screen, firstText)
            val fallback = slots.fallback()
            assertEquals(View.GONE, slots.descWrapper.visibility)
            assertNull(original.parent); assertNull(original.tag)
            assertSame(hostParams, screen.authorBlock.layoutParams); assertSame(titleParams, screen.author.layoutParams)
            assertSame(wrapperParams, slots.descWrapper.layoutParams)
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
            assertEquals(1, occurrences(screen.root, "(JP) Japan \uFFFC"))
            slots.descWrapper.visibility = View.VISIBLE; visibleTimes(screen, firstText)
            assertSame(screen.caption, metadataRows(screen).single().parent); assertNull(fallback.parent)
            repeat(5) { frame(); assertSame(screen.caption, metadataRows(screen).single().parent) }
            assertEquals(first to "jp", (metadataRows(screen).single().tag as PublishMetadataRow).snapshot())
        }
    }
    @Test fun registeredHiddenWrapperStartsBelowAuthorAndMissingDescriptionReappearsWithUniqueData() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen("native hidden runtime", View.VISIBLE); val slots = RuntimeSlots(screen)
            slots.descWrapper.visibility = View.GONE
            val owner = slots.owner(kind); val aid = "hidden-start-$kind"
            bindRuntimeModel(owner, model(aid = aid, desc = " \n\t", region = "ua"))
            visibleTimes(screen, firstText); val firstHost = slots.fallback()
            assertEquals(View.GONE, slots.descWrapper.visibility)
            assertEquals(1, occurrences(screen.root, "(UA) Ukraine \uFFFC"))
            slots.slot.removeView(slots.descWrapper); frame()
            assertSame(firstHost, slots.fallback()); visibleTimes(screen, firstText)
            slots.descWrapper.visibility = View.VISIBLE
            slots.slot.addView(slots.descWrapper, LinearLayout.LayoutParams(-1, -2))
            visibleTimes(screen, firstText); assertNull(firstHost.parent)
            assertSame(screen.caption, metadataRows(screen).single().parent)
            for (captioned in listOf(true, false)) {
                slots.descWrapper.visibility = View.GONE; frame()
                bindRuntimeModel(owner, model(aid = aid, desc = if (captioned) "caption" else "",
                    time = second, region = "us"), method = "Rr")
                slots.descWrapper.visibility = View.VISIBLE
                visibleTimes(screen, secondText)
                assertSame(screen.caption, metadataRows(screen).single().parent)
                assertEquals(1, occurrences(screen.root, "(US) United States \uFFFC"))
                assertEquals(0, occurrences(screen.root, "(UA) Ukraine \uFFFC")); assertEquals(0, occurrences(screen.root, firstText))
            }
        }
    }
    @Test fun runtimeSlotDetachReattachRetainsLatestBindButClearAndDisposeCannotResurrectIt() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen("native detach runtime", View.VISIBLE); val slots = RuntimeSlots(screen)
            val owner = slots.owner(kind); val aid = "slot-detach-$kind"
            bindRuntimeModel(owner, model(aid = aid)); visibleTimes(screen, firstText)
            stage.removeView(screen.root); nativeTimeUnchanged(screen, false)
            bindRuntimeModel(owner, model(aid = aid, time = second, region = "ua"), method = "Rr")
            slots.descWrapper.visibility = View.GONE; configure(false); configure(true)
            stage.addView(screen.root); visibleTimes(screen, secondText); slots.fallback()
            assertEquals(second to "ua", (metadataRows(screen).single().tag as PublishMetadataRow).snapshot())
            assertEquals(0, occurrences(screen.root, firstText))
            bindRuntimeModel(owner, null); frame(); assertTrue(metadataRows(screen).isEmpty())
            slots.descWrapper.visibility = View.VISIBLE; stage.removeView(screen.root); stage.addView(screen.root)
            configure(false); configure(true); frame()
            assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
            bindRuntimeModel(owner, model(aid = aid)); visibleTimes(screen, firstText)
            PublishMetadataHook.disposeRows(); frame()
            slots.descWrapper.visibility = View.GONE; stage.removeView(screen.root); stage.addView(screen.root); frame()
            assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
        }
    }
    @Test fun runtimeSlotLatestRealBindSurvivesOldOwnerViewCallbacksAndRecycledAid() {
        val screen = Screen("native latest runtime", View.VISIBLE); val slots = RuntimeSlots(screen)
        val author = slots.owner("author"); val desc = slots.owner("desc"); val cell = slots.owner("cell")
        bindRuntimeModel(author, model(aid = "old-slot", region = "jp"))
        bindRuntimeModel(desc, model(aid = "old-slot", time = second, region = "ua"), method = "Rr")
        slots.descWrapper.visibility = View.GONE; visibleTimes(screen, secondText); slots.fallback()
        invoke(author, "onViewCreated", slots.authorWrapper)
        visibleTimes(screen, secondText); assertEquals(0, occurrences(screen.root, firstText))
        bindRuntimeModel(cell, model(aid = "new-slot", time = first, region = "us"))
        invoke(desc, "onViewCreated", slots.descWrapper)
        visibleTimes(screen, firstText); slots.fallback()
        assertFalse(PublishMetadataHook.hasVisibleTime("old-slot"))
        assertEquals(0, occurrences(screen.root, "(JP) Japan \uFFFC")); assertEquals(0, occurrences(screen.root, "(UA) Ukraine \uFFFC"))
        assertEquals(1, occurrences(screen.root, "(US) United States \uFFFC"))
        invoke(cell, "fixtureUnselect", true)
        slots.descWrapper.visibility = View.VISIBLE; frame(); configure(false); configure(true)
        assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
        assertFalse(PublishMetadataHook.hasVisibleTime("new-slot"))
    }
    @Test fun runtimeSlotsStayIndependentAndDestroyCancelsDetachedPlacement() {
        val one = Screen("native one runtime", View.VISIBLE); val firstSlots = RuntimeSlots(one)
        val two = Screen("native two runtime", View.VISIBLE); val secondSlots = RuntimeSlots(two)
        val firstOwner = firstSlots.owner("desc"); val secondOwner = secondSlots.owner("author")
        bindRuntimeModel(firstOwner, model(aid = "runtime-one"))
        bindRuntimeModel(secondOwner, model(aid = "runtime-two", time = second, region = "ua"))
        firstSlots.descWrapper.visibility = View.GONE
        visibleTimes(one, firstText); firstSlots.fallback(); visibleTimes(two, secondText)
        assertSame(two.caption, metadataRows(two).single().parent)
        assertEquals(0, occurrences(one.root, secondText)); assertEquals(0, occurrences(two.root, firstText))
        stage.removeView(one.root); invoke(firstOwner, "onDestroyView")
        stage.addView(one.root); firstSlots.descWrapper.visibility = View.VISIBLE
        configure(false); configure(true); frame()
        assertTrue(metadataRows(one).isEmpty()); nativeTimeUnchanged(one, false)
        visibleTimes(two, secondText); assertEquals(1, occurrences(two.root, "(UA) Ukraine \uFFFC"))
        secondSlots.descWrapper.visibility = View.GONE; visibleTimes(two, secondText); secondSlots.fallback()
    }

    @Test fun runtimeSlotWinnerClearSelectsLatestLivePartnerAndDestroyRetiresIt() {
        val screen = Screen("native partner runtime", View.VISIBLE); val slots = RuntimeSlots(screen)
        val author = slots.owner("author"); val desc = slots.owner("desc"); val cell = slots.owner("cell")
        bindRuntimeModel(author, model(aid = "partners", region = "jp"))
        bindRuntimeModel(desc, model(aid = "partners", time = second, region = "ua"))
        bindRuntimeModel(cell, model(aid = "partners", region = "us"))
        slots.descWrapper.visibility = View.GONE; visibleTimes(screen, firstText); slots.fallback()
        bindRuntimeModel(cell, null)
        visibleTimes(screen, secondText); slots.fallback()
        assertEquals(1, occurrences(screen.root, "(UA) Ukraine \uFFFC"))
        invoke(author, "onViewCreated", slots.authorWrapper)
        visibleTimes(screen, secondText)
        stage.removeView(screen.root); invoke(desc, "onDestroyView")
        stage.addView(screen.root); visibleTimes(screen, firstText); slots.fallback()
        assertEquals(1, occurrences(screen.root, "(JP) Japan \uFFFC"))
        assertEquals(0, occurrences(screen.root, "(UA) Ukraine \uFFFC"))
        bindRuntimeModel(author, null); frame()
        assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
        slots.descWrapper.visibility = View.VISIBLE
        stage.removeView(screen.root); stage.addView(screen.root); configure(false); configure(true); frame()
        assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
    }

    @Test fun newAidWithPendingOrRejectedRootPreservesOldSlotPartnerAndRetriesActualRoot() {
        for (rejected in listOf(false, true)) for (partnerPresent in listOf(true, false)) {
            val old = Screen("native old pending", View.VISIBLE); val oldSlots = RuntimeSlots(old)
            val next = Screen("native next pending", View.VISIBLE); val nextSlots = RuntimeSlots(next)
            val owner = oldSlots.owner("desc") as Desc
            val partner = oldSlots.owner("author")
            val suffix = "$rejected-$partnerPresent"
            bindRuntimeModel(owner, model(aid = "pending-A-$suffix"))
            if (partnerPresent) bindRuntimeModel(partner, model(aid = "pending-A-$suffix"))
            visibleTimes(old, firstText)
            val original = metadataRows(old).single()
            // bo remains the old wrapper; a foreign getter must be rejected, not
            // silently replaced by ownerSlots. A null getter is equally pending.
            owner.content = if (rejected) next.caption else null
            bindRuntimeModel(owner, model(aid = "pending-B-$suffix", time = second, region = "ua"), method = "Rr")
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
            frame()
            assertEquals(0, occurrences(old.root, secondText))
            assertEquals(0, occurrences(old.root, "(UA) Ukraine \uFFFC"))
            assertTrue(metadataRows(next).isEmpty()); nativeTimeUnchanged(next, false)
            assertFalse(PublishMetadataHook.hasVisibleTime("pending-B-$suffix"))
            if (partnerPresent) {
                assertSame(original, metadataRows(old).single()); visibleTimes(old, firstText)
            } else {
                assertTrue(metadataRows(old).isEmpty()); nativeTimeUnchanged(old, false)
                assertNull(original.parent); assertNull(original.tag)
            }
            // Publish the actual B root without another model/view callback.
            owner.root = nextSlots.descWrapper; owner.content = next.caption
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
            visibleTimes(next, secondText)
            assertEquals(second to "ua", (metadataRows(next).single().tag as PublishMetadataRow).snapshot())
            assertEquals(1, occurrences(next.root, "(UA) Ukraine \uFFFC"))
            assertEquals(0, occurrences(next.root, firstText))
            if (partnerPresent) {
                assertSame(original, metadataRows(old).single()); visibleTimes(old, firstText)
                bindRuntimeModel(partner, null)
            }
            bindRuntimeModel(owner, null); frame()
            assertTrue(metadataRows(old).isEmpty()); assertTrue(metadataRows(next).isEmpty())
        }
    }

    @Test fun sameAidRuntimeSlotsElectLatestTrueBindWithoutDrawReclaimAndReleaseToSurvivor() {
        for (reverse in listOf(false, true)) for (destroy in listOf(false, true)) {
            val one = Screen("native arbitration one", View.VISIBLE); val oneSlots = RuntimeSlots(one)
            val two = Screen("native arbitration two", View.VISIBLE); val twoSlots = RuntimeSlots(two)
            val oneOwner = oneSlots.owner("desc"); val twoOwner = twoSlots.owner("desc")
            val loser = if (reverse) two else one; val winner = if (reverse) one else two
            val loserOwner = if (reverse) twoOwner else oneOwner
            val winnerOwner = if (reverse) oneOwner else twoOwner
            val aid = "arbitration-$reverse-$destroy"
            bindRuntimeModel(loserOwner, model(aid = aid, region = "jp"))
            visibleTimes(loser, firstText)
            val retired = metadataRows(loser).single()
            bindRuntimeModel(winnerOwner, model(aid = aid, time = second, region = "ua"), method = "Rr")
            visibleTimes(winner, secondText)
            val generated = metadataRows(winner).single()
            val nativeEntries = field(PublishMetadataHook::class.java, "nativeTimes").get(null) as Map<*, *>
            val nativeEntry = nativeEntries[winner.nativeTime]
            assertNotNull(nativeEntry)
            assertNull(retired.parent); assertNull(retired.tag)
            repeat(8) {
                frame()
                assertSame(generated, metadataRows(winner).single())
                assertEquals(second to "ua", (generated.tag as PublishMetadataRow).snapshot())
                assertTrue(metadataRows(loser).isEmpty()); nativeTimeUnchanged(loser, false)
                assertEquals(0, occurrences(loser.root, secondText))
                assertSame("no native controller flip on draw", nativeEntry, nativeEntries[winner.nativeTime])
                assertNull(nativeEntries[loser.nativeTime])
                assertTrue(completeReplacement(winner)); nativeTimeUnchanged(winner, true)
                assertFalse("settled row must not request another layout", generated.isLayoutRequested)
                activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
                assertFalse("preDraw must not rebuild/request layout", generated.isLayoutRequested)
            }
            // Migration must request a real later layout, even while the older
            // same-aid slot keeps receiving layout/preDraw callbacks.
            val winnerSlots = if (reverse) oneSlots else twoSlots
            winnerSlots.descWrapper.visibility = View.GONE
            visibleTimes(winner, secondText)
            val fallback = winnerSlots.fallback()
            val migrated = metadataRows(winner).single()
            assertTrue(migrated.width > 0 && migrated.height > 0)
            assertFalse(migrated.isLayoutRequested)
            assertTrue(metadataRows(loser).isEmpty()); nativeTimeUnchanged(loser, false)
            winnerSlots.descWrapper.visibility = View.VISIBLE
            visibleTimes(winner, secondText)
            assertNull(fallback.parent)
            val restored = metadataRows(winner).single()
            winner.caption.alpha = 0f
            activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
            assertFalse(completeReplacement(winner)); nativeTimeUnchanged(winner, false)
            assertTrue(metadataRows(loser).isEmpty()); nativeTimeUnchanged(loser, false)
            winner.caption.alpha = 1f; visibleTimes(winner, secondText)
            if (destroy) invoke(winnerOwner, "onDestroyView") else bindRuntimeModel(winnerOwner, null)
            visibleTimes(loser, firstText)
            val surviving = metadataRows(loser).single()
            assertNull(generated.parent); assertNull(generated.tag)
            assertNull(restored.parent); assertNull(restored.tag)
            repeat(4) {
                frame(); assertSame(surviving, metadataRows(loser).single())
                assertTrue(metadataRows(winner).isEmpty()); nativeTimeUnchanged(winner, false)
                assertEquals(first to "jp", (surviving.tag as PublishMetadataRow).snapshot())
                assertEquals(1, occurrences(loser.root, firstText))
                assertEquals(1, occurrences(loser.root, "(JP) Japan \uFFFC"))
            }
            // A new aid invalidates the old local generation; view callbacks and
            // disposal cannot let either old same-aid contender reclaim it.
            bindRuntimeModel(loserOwner, model(aid = "reused-$aid", time = second, region = "us"))
            invoke(winnerOwner, "onViewCreated", if (reverse) oneSlots.descWrapper else twoSlots.descWrapper)
            visibleTimes(loser, secondText); assertTrue(metadataRows(winner).isEmpty())
            assertFalse(PublishMetadataHook.hasVisibleTime(aid))
            PublishMetadataHook.disposeRows(); frame()
            configure(false); configure(true); frame()
            assertTrue(metadataRows(one).isEmpty()); assertTrue(metadataRows(two).isEmpty())
            nativeTimeUnchanged(one, false); nativeTimeUnchanged(two, false)
        }
    }

    @Test fun runtimeFallbackDetachCleanupCannotRemoveReboundHostBeforeQueueDrains() {
        val screen = Screen("native rapid detach", View.VISIBLE); val slots = RuntimeSlots(screen)
        slots.descWrapper.visibility = View.GONE
        val owner = slots.owner("desc")
        bindRuntimeModel(owner, model(aid = "rapid-detach")); visibleTimes(screen, firstText)
        val host = slots.fallback(); val retired = metadataRows(screen).single()
        stage.removeView(screen.root)
        nativeTimeUnchanged(screen, false)
        assertNull(retired.tag); assertFalse(PublishMetadataHook.hasVisibleTime("rapid-detach"))
        assertTrue(metadataRows(screen).isEmpty())
        // Do not drain the old cleanup before a new row adopts the same host.
        stage.addView(screen.root)
        bindRuntimeModel(owner, model(aid = "rapid-detach", time = second, region = "ua"))
        val replacement = metadataRows(screen).single()
        assertNotSame(retired, replacement); assertSame(host, replacement.parent)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(retired.parent); assertSame(host, replacement.parent); assertSame(slots.slot, host.parent)
        visibleTimes(screen, secondText); assertSame(replacement, metadataRows(screen).single())
        assertEquals(0, occurrences(screen.root, firstText)); assertEquals(1, host.childCount)
        // Repeat with an outstanding cleanup, then retire the binding entirely.
        stage.removeView(screen.root); nativeTimeUnchanged(screen, false)
        invoke(owner, "onDestroyView")
        stage.addView(screen.root); shadowOf(Looper.getMainLooper()).idle()
        configure(false); configure(true); frame()
        assertTrue(metadataRows(screen).isEmpty()); assertNull(host.parent)
        nativeTimeUnchanged(screen, false)
    }

    @Test fun runtimeDetachedFallbackClearAndDisposeCannotResurrectBeforeCleanup() {
        for (dispose in listOf(false, true)) {
            val screen = Screen("native retired detach", View.VISIBLE); val slots = RuntimeSlots(screen)
            slots.descWrapper.visibility = View.GONE
            val owner = slots.owner("author")
            bindRuntimeModel(owner, model(aid = "retired-detach-$dispose")); visibleTimes(screen, firstText)
            val host = slots.fallback(); val retired = metadataRows(screen).single()
            stage.removeView(screen.root); nativeTimeUnchanged(screen, false)
            if (dispose) PublishMetadataHook.disposeRows() else bindRuntimeModel(owner, null)
            stage.addView(screen.root); configure(false); configure(true); frame()
            assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(retired.parent); assertNull(retired.tag); assertNull(host.parent)
            stage.removeView(screen.root); stage.addView(screen.root); frame()
            assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
        }
    }


    @Test fun genericPhByJpIconsSurviveRuntimePlainRainbowRebindAndFallbackMigration() {
        val screen = Screen("native caption", View.VISIBLE); val slots = RuntimeSlots(screen)
        val owner = slots.owner("desc")
        for (rainbow in listOf(false, true, false)) {
            configure(true, rainbow)
            for (code in listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU", "PH", "BY", "JP")) for (fallback in listOf(false, true)) {
                slots.descWrapper.visibility = if (fallback) View.GONE else View.VISIBLE
                bindRuntimeModel(owner, model(aid = "generic-icons", region = code))
                visibleTimes(screen, firstText)
                val generated = metadataRows(screen).single()
                val labels = (0 until generated.childCount).map { generated.getChildAt(it) as TextView }
                val label = labels.single { it.visibility == View.VISIBLE &&
                    (it.text as? Spanned)?.getSpans(0, it.length(), RegionIconSpan::class.java)?.isNotEmpty() == true }
                val text = label.text as Spanned
                val icon = text.getSpans(0, text.length, RegionIconSpan::class.java).single()
                assertEquals(code, icon.countryCode)
                assertTrue(icon.bitmap.sameAs(RegionFlagAssets().bitmap(activity, code)!!))
                assertEquals(text.length - 1, text.getSpanStart(icon))
                assertEquals(text.length, text.getSpanEnd(icon))
                assertTrue(text.toString().endsWith(RegionIconSpan.decorate(activity, PublishMetadataRow.formatRegion(code, "en")!!).toString()))
                assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
                if (fallback) assertTrue(PublishMetadataRow.isAuthorFallback(generated.parent as LinearLayout))
                else assertSame(screen.caption, generated.parent)
                if (rainbow) assertEquals(1, text.getSpans(text.length - 1, text.length,
                    android.text.style.ForegroundColorSpan::class.java).size)
                assertTrue(completeReplacement(screen))
                assertEquals(1, visibleOccurrences(screen, firstText))
            }
        }
        bindRuntimeModel(owner, null); frame(); assertTrue(metadataRows(screen).isEmpty())
        nativeTimeUnchanged(screen, false)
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
    @Test fun unknownRegionAtRuntimeRetainsCountryTextAndTimeWithoutBarePlaceholderOrGenericFlag() {
        val screen = Screen("native caption", View.VISIBLE)
        val slots = RuntimeSlots(screen)
        val owner = slots.owner("desc")
        configure(true, true)
        for (fallback in listOf(false, true)) {
            slots.descWrapper.visibility = if (fallback) View.GONE else View.VISIBLE
            bindRuntimeModel(owner, model(aid = "unknown-country", region = "ZZ"))
            visibleTimes(screen, firstText)
            val generated = metadataRows(screen).single()
            val labels = (0 until generated.childCount).map { generated.getChildAt(it) as TextView }
                .filter { it.visibility == View.VISIBLE }
            assertTrue(labels.joinToString("  ·  ") { it.text }.contains("(ZZ)"))
            assertTrue(labels.none { it.text.contains(RegionIconSpan.PLACEHOLDER) })
            assertTrue(labels.all { (it.text as? Spanned)?.getSpans(0, it.length(), RegionIconSpan::class.java)?.isEmpty() != false })
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        }
    }
    @Test fun runtimeRejectsUnicodeFoldedRegionsWithoutManufacturingValidCountryFlags() {
        val screen = Screen("native caption", View.VISIBLE)
        val slots = RuntimeSlots(screen)
        val owner = slots.owner("desc")
        for (raw in listOf("ß", "uſ", "ıo", "ｃｎ")) for (fallback in listOf(false, true)) {
            slots.descWrapper.visibility = if (fallback) View.GONE else View.VISIBLE
            bindRuntimeModel(owner, model(aid = "invalid-unicode-region", region = raw))
            visibleTimes(screen, firstText)
            val generated = metadataRows(screen).single()
            assertEquals(firstText, generated.contentDescription.toString())
            val labels = (0 until generated.childCount).map { generated.getChildAt(it) as TextView }
            assertTrue(labels.none { it.text.contains(RegionIconSpan.PLACEHOLDER) })
            assertTrue(labels.all { (it.text as? Spanned)?.getSpans(0, it.length(), RegionIconSpan::class.java)?.isEmpty() != false })
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
        }
    }

    /** Exact photo author carrier observed in 48.0.2: lkr > f4o > f4l > iih. */
    private inner class ReparentedPhoto(val screen: Screen) {
        val slots = RuntimeSlots(screen)
        val carrier = LinearLayout(activity).apply { id = 2131368689; orientation = LinearLayout.HORIZONTAL }
        val owner = slots.owner("author") as Author
        init {
            slots.slot.removeView(slots.authorWrapper)
            carrier.addView(slots.authorWrapper, LinearLayout.LayoutParams(-2, -2))
            carrier.addView(FrameLayout(activity).apply { id = 0x7f0a1b08; visibility = View.GONE })
            slots.slot.addView(carrier, 0, LinearLayout.LayoutParams(-1, -2))
        }
        fun moveNative() {
            (screen.nativeTime.parent as android.view.ViewGroup).removeView(screen.nativeTime)
            carrier.addView(screen.nativeTime, LinearLayout.LayoutParams(-2, -2))
            screen.expectedNativeParent = carrier
        }
        fun fallback() {
            val generated = metadataRows(screen).single()
            val host = generated.parent as LinearLayout
            assertTrue(PublishMetadataRow.isAuthorFallback(host)); assertSame(slots.slot, host.parent)
            assertEquals(slots.slot.indexOfChild(carrier) + 1, slots.slot.indexOfChild(host))
            assertEquals(3, carrier.childCount)
            assertEquals(1, slots.authorWrapper.childCount)
            assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
            assertEquals(1, occurrences(screen.root, firstText))
        }
    }
    @Test fun registeredPhotoReparentedNativeUsesSameOwnerSlotAndOnlyVisibleReplacementSuppresses() {
        val screen = Screen("photo native", View.VISIBLE); val photo = ReparentedPhoto(screen)
        photo.moveNative(); photo.slots.descWrapper.visibility = View.GONE
        val nativeParams = screen.nativeTime.layoutParams; val titleParams = screen.author.layoutParams
        repeat(3) { bindRuntimeModel(photo.owner, model(aid = "photo-exact", desc = ""), method = if (it % 2 == 0) "Rr" else "U1") }
        visibleTimes(screen, firstText); photo.fallback()
        assertSame(nativeParams, screen.nativeTime.layoutParams); assertSame(titleParams, screen.author.layoutParams)
        val generated = metadataRows(screen).single(); generated.alpha = 0f
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw(); nativeTimeUnchanged(screen, false)
        generated.alpha = 1f; visibleTimes(screen, firstText); photo.fallback()
        configure(false); nativeTimeUnchanged(screen, false)
        configure(true); visibleTimes(screen, firstText)
        bindRuntimeModel(photo.owner, null); frame(); assertTrue(metadataRows(screen).isEmpty())
        nativeTimeUnchanged(screen, false)
    }
    @Test fun registeredPhotoNativeMovesAfterBindAndCaptionReturnsWithoutDuplicate() {
        val screen = Screen("late photo native", View.VISIBLE); val photo = ReparentedPhoto(screen)
        bindRuntimeModel(photo.owner, model(aid = "photo-late", desc = ""))
        visibleTimes(screen, firstText); assertSame(screen.caption, metadataRows(screen).single().parent)
        photo.moveNative(); photo.slots.descWrapper.visibility = View.GONE
        visibleTimes(screen, firstText); photo.fallback()
        photo.slots.descWrapper.visibility = View.VISIBLE
        visibleTimes(screen, firstText); assertSame(screen.caption, metadataRows(screen).single().parent)
        bindRuntimeModel(photo.owner, model(aid = "photo-new", desc = "caption", time = second, region = null), method = "Rr")
        visibleTimes(screen, secondText); assertEquals(0, occurrences(screen.root, firstText))
        assertEquals(second to null, (metadataRows(screen).single().tag as PublishMetadataRow).snapshot())
        assertEquals(1, metadataRows(screen).size)
    }
    @Test fun registeredPhotoReparentDoesNotAcceptForeignFieldsOrUnexpectedWrapper() {
        for (fault in listOf("nickname", "strip", "native", "carrierId", "carrierOrientation", "container")) {
            val screen = Screen("reject photo native", View.VISIBLE); val photo = ReparentedPhoto(screen)
            photo.moveNative(); photo.slots.descWrapper.visibility = View.GONE
            when (fault) {
                "nickname" -> photo.owner.LLJLILLLLZIIL = TextView(activity).apply { id = 2131397052 }
                "strip" -> photo.owner.LLJZIJLIL = LinearLayout(activity).apply { id = 0x7f0a70ad }
                "native" -> photo.owner.LLJLL = TextView(activity).apply { id = 2131400082 }
                "carrierId" -> photo.carrier.id = 2131368686
                "carrierOrientation" -> photo.carrier.orientation = LinearLayout.VERTICAL
                "container" -> photo.owner.root = FrameLayout(activity).apply { id = 2131368686 }
            }
            bindRuntimeModel(photo.owner, model(aid = "photo-reject-$fault", desc = ""))
            frame(); assertTrue("reject $fault", metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
            stage.removeView(screen.root)
        }
    }
    @Test fun registeredPhotoDuplicateNativeOrAuthorStillFailsClosed() {
        for (kind in listOf("native", "author")) {
            val screen = Screen("duplicate photo", View.VISIBLE); val photo = ReparentedPhoto(screen)
            photo.moveNative(); photo.slots.descWrapper.visibility = View.GONE
            photo.carrier.addView(if (kind == "native") TextView(activity).apply { id = 2131400082 }
                else FrameLayout(activity).apply { id = 0x7f0a2d20 })
            bindRuntimeModel(photo.owner, model(aid = "photo-duplicate-$kind", desc = ""))
            frame(); assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
            stage.removeView(screen.root)
        }
    }


    private fun liveRegionInfo(label: TextView, time: String = firstText, expectedRegion: String?) {
        val screen = screens.single { it.author === label }
        assertEquals("[🇯🇵JP] creator", label.text.toString())
        val generated = metadataRows(screen).single()
        val region = expectedRegion?.let { PublishMetadataRow.formatRegion(it, prefs.getString("publish_metadata_locale", "en")) }
        assertEquals(listOfNotNull(time, region).joinToString("  ·  "), generated.contentDescription.toString())
        assertEquals("one exact current timestamp", 1, occurrences(generated, time))
        region?.let { assertEquals("one current formatted region", 1, occurrences(generated, it)) }
    }

    @Test fun currentAuthorRegionFillsAndClearsOnPlainDetailWithoutAnyRebind() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen("native live", View.VISIBLE)
            val owner = runtimeOwner(screen, kind)
            val value = model(aid = "live-plain-$kind", region = null)
            bindRuntimeModel(owner, value); visibleTimes(screen, firstText)
            liveRegionInfo(screen.author, expectedRegion = null)
            for (raw in listOf("LT", "ua", null, " ", "USA", "J1", " lt ")) {
                value.aweme!!.author!!.region = raw
                frame()
                liveRegionInfo(screen.author, expectedRegion = raw)
                visibleTimes(screen, firstText)
                val expected = raw?.let { PublishMetadataRow.formatRegion(it, "en") }
                val row = metadataRows(screen).single()
                assertEquals(listOfNotNull(firstText, expected).joinToString("  ·  "), row.contentDescription.toString())
                assertEquals("[🇯🇵JP] creator", screen.author.text.toString())
            }
        }
    }

    @Test fun currentAuthorRegionTracksRealRuntimeSlotAndAuthorFallbackWithoutRebind() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen("native slot", View.VISIBLE); val slots = RuntimeSlots(screen)
            // Caption-first production behavior is correct. Explicitly make its
            // wrapper unavailable to exercise (not merely assume) author fallback.
            slots.descWrapper.visibility = View.GONE
            val owner = slots.owner(kind); val value = model(aid = "live-slot-$kind", region = null)
            bindRuntimeModel(owner, value); frame(); slots.fallback()
            for (raw in listOf("LT", "ua", null, "USA", "lt")) {
                value.aweme!!.author!!.region = raw; frame()
                liveRegionInfo(screen.author, expectedRegion = raw)
                visibleTimes(screen, firstText)
                slots.fallback()
            }
            invoke(owner, if (owner is Cell) "fixtureUnselect" else "U1", if (owner is Cell) false else null)
            frame()
            assertTrue(metadataRows(screen).isEmpty())
            assertEquals("", screen.text.text.toString())
            assertEquals(1, screen.root.childCount)
            nativeTimeUnchanged(screen, false)
            value.aweme!!.author!!.region = "LT"; frame()
            assertTrue(metadataRows(screen).isEmpty())
        }
    }

    @Test fun independentDetailUsesItsOwnCurrentAuthorAndNeverBorrowsOtherWorkRegion() {
        val profile = Screen(); val profileOwner = runtimeOwner(profile, "desc")
        val seen = model(aid = "profile-work", region = "LT")
        seen.aweme!!.author!!.uid = "same-author"
        bindRuntimeModel(profileOwner, seen); visibleTimes(profile, firstText)
        // Separate Activity, no shared Fragment/view ancestor or inherited profile model.
        val previousActivity = activity; val previousStage = stage
        val detail = Robolectric.buildActivity(Activity::class.java).setup().visible()
        try {
            activity = detail.get(); stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            activity.setContentView(stage)
            val screen = Screen(); val owner = runtimeOwner(screen, "cell")
            val value = model(aid = "detail-work", region = null)
            value.aweme!!.author!!.uid = "same-author"
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            assertEquals(0, visibleOccurrences(screen, PublishMetadataRow.formatRegion("LT", "en")!!))
            value.aweme!!.author!!.region = "LT"; frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            assertEquals(1, visibleOccurrences(screen, PublishMetadataRow.formatRegion("LT", "en")!!))
            // Same UID alone never transfers region to a different Aweme.
            val next = model(aid = "detail-next", region = null)
            next.aweme!!.author!!.uid = "same-author"
            bindRuntimeModel(owner, next); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            seen.aweme!!.author!!.region = "UA"; value.aweme!!.author!!.region = "UA"
            frame(); liveRegionInfo(screen.author, expectedRegion = null)
        } finally {
            detail.pause().stop().destroy()
            activity = previousActivity; stage = previousStage
        }
    }

    @Test fun authorReplacementAndIdentityMutationClearRegionUntilFreshVerifiedBind() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen(); val owner = runtimeOwner(screen, kind)
            val value = model(aid = "identity-$kind", region = "LT")
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            val original = value.aweme!!.author!!
            value.aweme!!.author = Creator("UA", original.uid)
            frame(); liveRegionInfo(screen.author, expectedRegion = null)
            value.aweme!!.author = original
            frame(); liveRegionInfo(screen.author, expectedRegion = null)
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            original.uid = "different-author"; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            original.uid = "fixture-author"; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            val aid = value.aweme!!.aid
            value.aweme!!.aid = "reused-object"; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            value.aweme!!.aid = aid; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
        }
    }

    @Test fun liveRegionObserverCannotReviveAQueuedOrNestedSupersededBinding() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen(); val owner = runtimeOwner(screen, kind)
            val old = model(aid = "queued-old-$kind", region = "LT")
            val latest = model(aid = "queued-new-$kind", region = null)
            bindRuntimeModel(owner, old); frame()
            worker { bindRuntimeModel(owner, old) }
            bindRuntimeModel(owner, latest)
            old.aweme!!.author!!.region = "UA"
            shadowOf(Looper.getMainLooper()).idle(); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            latest.aweme!!.author!!.region = "LT"; frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            bindRuntimeModel(owner, old, duringProceed = { bindRuntimeModel(owner, latest) })
            old.aweme!!.author!!.region = "UA"; frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
        }
    }

    @Test fun liveRegionDisableDetachDisposeAndNullClearCannotRetainAnOldCountry() {
        for (kind in listOf("author", "desc", "cell")) {
            val screen = Screen(); val owner = runtimeOwner(screen, kind)
            val value = model(aid = "life-$kind", region = "LT")
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            configure(false); value.aweme!!.author!!.region = "UA"; frame()
            assertEquals(View.GONE, metadataRows(screen).single().visibility)
            configure(true); frame(); liveRegionInfo(screen.author, expectedRegion = "UA")
            stage.removeView(screen.root); value.aweme!!.author!!.region = null
            stage.addView(screen.root)
            if (owner !is Cell) invoke(owner, "onViewCreated", screen.root) else bindRuntimeModel(owner, value)
            frame(); liveRegionInfo(screen.author, expectedRegion = null)
            value.aweme!!.author!!.region = "LT"; frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            bindRuntimeModel(owner, null); frame()
            assertTrue(metadataRows(screen).isEmpty())
            value.aweme!!.author!!.region = "UA"; frame(); assertTrue(metadataRows(screen).isEmpty())
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "UA")
            PublishMetadataHook.disposeRows(); frame()
            value.aweme!!.author!!.region = "LT"; frame()
            assertTrue(metadataRows(screen).isEmpty()); nativeTimeUnchanged(screen, false)
        }
    }

    private fun installProfileBridge(legacy: Boolean): ProfileFrame {
        resetRuntime(); hooks.clear(); loaded.clear()
        profileType = if (legacy) LegacyProfile::class.java else CurrentProfile::class.java
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val module = TokiModule().apply { attachFramework(framework) {} }
        PublishMetadataHook.init(module, loader, HostSymbols)
        assertEquals("stable callbacks plus four optional exact-source callbacks", 14, hooks.size)
        return if (legacy) LegacyProfile() else CurrentProfile()
    }
    private fun profileCallback(legacy: Boolean, second: Boolean = false): String =
        if (legacy) { if (second) "xA" else "qY" } else { if (second) "SY" else "MA" }

    @Test fun profileExactObjectSupplementRendersInIndependentDetailForBothDeclaredAbis() {
        for (legacy in listOf(true, false)) {
            val page = installProfileBridge(legacy)
            val profileView = FrameLayout(activity); stage.addView(profileView)
            page.view = profileView; page.loaded = Creator("LT", "actual-author")
            val value = model(aid = "profile-exact-$legacy", region = null)
            value.aweme!!.author!!.uid = "actual-author"
            // Real intercepted profile callback receives the exact model. No nav semantics assumed.
            invoke(page, profileCallback(legacy), value.aweme)
            val previousActivity = activity; val previousStage = stage
            val detail = Robolectric.buildActivity(Activity::class.java).setup().visible()
            try {
                activity = detail.get(); stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                activity.setContentView(stage)
                val screen = Screen("detail native", View.VISIBLE)
                val owner = runtimeOwner(screen, "cell")
                bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
                visibleTimes(screen, firstText)
                assertNull("supplement never mutates host author region", value.aweme!!.author!!.region)
                page.loaded!!.region = "UA"; frame(); liveRegionInfo(screen.author, expectedRegion = "UA")
                page.loaded!!.region = null; frame(); liveRegionInfo(screen.author, expectedRegion = null)
                page.loaded!!.region = "LT"; frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
                value.aweme!!.author!!.region = "JP"; frame(); liveRegionInfo(screen.author, expectedRegion = "JP")
                value.aweme!!.author!!.region = null; frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
                // Different object, even same aid/author UID, must not inherit source.
                val copy = model(aid = value.aweme!!.aid!!, region = null)
                copy.aweme!!.author!!.uid = "actual-author"
                bindRuntimeModel(owner, copy); frame(); liveRegionInfo(screen.author, expectedRegion = null)
                invoke(page, profileCallback(legacy, second = true), copy.aweme)
                frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
                invoke(page, "onDestroyView"); frame(); liveRegionInfo(screen.author, expectedRegion = null)
                assertNull(copy.aweme!!.author!!.region)
            } finally {
                detail.pause().stop().destroy(); activity = previousActivity; stage = previousStage
                stage.removeView(profileView)
            }
        }
    }

    @Test fun profileSupplementRequiresUidAndNeverFallsBackAcrossUnrelatedWorksOrPages() {
        for (legacy in listOf(true, false)) {
            val page = installProfileBridge(legacy)
            val screen = Screen(); val owner = runtimeOwner(screen, "desc")
            val profileView = FrameLayout(activity); stage.addView(profileView)
            page.view = profileView; page.loaded = Creator("LT", "profile-owner")
            val wrong = model(aid = "wrong-source-$legacy", region = null)
            wrong.aweme!!.author!!.uid = "different-author"
            invoke(page, profileCallback(legacy), wrong.aweme)
            bindRuntimeModel(owner, wrong); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            val correct = model(aid = "correct-source-$legacy", region = null)
            correct.aweme!!.author!!.uid = "profile-owner"
            bindRuntimeModel(owner, correct); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            invoke(page, profileCallback(legacy), correct.aweme); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            page.loaded!!.uid = "changed-page-owner"; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            page.loaded!!.uid = "profile-owner"; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            invoke(page, profileCallback(legacy), correct.aweme); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            val previous = page.lifecycleToken
            page.lifecycleToken = Any(); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            page.lifecycleToken = previous; frame(); liveRegionInfo(screen.author, expectedRegion = null)
            invoke(page, profileCallback(legacy), correct.aweme); frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            // Loaded-User replacement is a new identity, even when both UIDs match.
            page.loaded = Creator("UA", "profile-owner"); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            invoke(page, profileCallback(legacy), correct.aweme); frame(); liveRegionInfo(screen.author, expectedRegion = "UA")
            invoke(page, "onDestroy"); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            stage.removeView(profileView)
        }
    }

    @Test fun synchronousProfileCallbackBindsExactWorkBeforeNavigationReturnsWithoutHostMutation() {
        for (legacy in listOf(true, false)) {
            val page = installProfileBridge(legacy)
            val screen = Screen(); val owner = runtimeOwner(screen, "cell")
            val profileView = FrameLayout(activity); stage.addView(profileView)
            page.view = profileView; page.loaded = Creator("LT", "source-author")
            val value = model(aid = "synchronous-source-$legacy", region = null)
            value.aweme!!.author!!.uid = "source-author"
            invoke(page, profileCallback(legacy), value.aweme, duringProceed = {
                bindRuntimeModel(owner, value)
                liveRegionInfo(screen.author, expectedRegion = "LT")
                page.hidden = true // Navigation may hide the profile before callback returns.
            })
            frame(); liveRegionInfo(screen.author, expectedRegion = "LT")
            assertNull(value.aweme!!.author!!.region)
            PublishMetadataHook.disposeRows(); frame(); assertTrue(metadataRows(screen).isEmpty())
            bindRuntimeModel(owner, value); frame(); liveRegionInfo(screen.author, expectedRegion = null)
            stage.removeView(profileView)
        }
    }
}
