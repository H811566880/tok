package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.*
import android.text.*
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PublishMetadataSpectrumTest {
    private fun frame(activity: Activity) {
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 1080, 1920)
            decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }
    private fun pixels(label: TextView) = Bitmap.createBitmap(label.width, label.height, Bitmap.Config.ARGB_8888).also { label.draw(Canvas(it)) }
    private fun save(bitmap: Bitmap, name: String) {
        val file = File("build/reports/tests/metadata-spectrum/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
    private fun ink(text: CharSequence): List<ForegroundColorSpan> = (text as? Spanned)?.getSpans(0, text.length, ForegroundColorSpan::class.java)?.toList() ?: emptyList()
    private fun config(rainbow: Boolean = true, enabled: Boolean = true, percent: Int = 38) = ConfigSnapshot(mapOf(
        "publish_metadata_enabled" to enabled, "publish_metadata_rainbow" to rainbow,
        "publish_time_color" to "#448AFF", "publish_metadata_locale" to "en", "publish_metadata_opacity" to percent.toString()))
    private fun spectrum(owner: Any, name: String): PublishMetadataSpectrum = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as PublishMetadataSpectrum

    @Test fun saturatedSpectrumOrderAndSixSecondSeamAreContinuous() {
        val expected = intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED)
        expected.forEachIndexed { i, color -> assertEquals(color, PublishMetadataSpectrum.sample(i / 6f)) }
        for (i in 0..600) {
            val color = PublishMetadataSpectrum.sample(i / 600f)
            assertEquals(255, maxOf(Color.red(color), Color.green(color), Color.blue(color)))
            assertEquals(0, minOf(Color.red(color), Color.green(color), Color.blue(color)))
        }
        assertEquals(6000L, PublishMetadataSpectrum.LOOP_MILLIS)
        assertEquals(0f, PublishMetadataSpectrum.phase(0), 0f)
        assertEquals(0.25f, PublishMetadataSpectrum.phase(1500), 0f)
        assertEquals(0.5f, PublishMetadataSpectrum.phase(3000), 0f)
        assertEquals(0f, PublishMetadataSpectrum.phase(6000), 0f)
        for (i in 0 until 6000) {
            val a = PublishMetadataSpectrum.sample(PublishMetadataSpectrum.phase(i.toLong()))
            val b = PublishMetadataSpectrum.sample(PublishMetadataSpectrum.phase(i + 1L))
            assertTrue(abs(Color.red(a) - Color.red(b)) <= 1)
            assertTrue(abs(Color.green(a) - Color.green(b)) <= 1)
            assertTrue(abs(Color.blue(a) - Color.blue(b)) <= 1)
        }
    }

    @Test fun nativeTextViewPixelsFlowSmoothlyAtFixedTimesAndFlagAndNicknameNeverChange() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val nickname = "creator 🇯🇵"
        val bold = StyleSpan(Typeface.BOLD)
        val label = TextView(activity).apply { textSize = 32f; setTextColor(Color.rgb(70, 80, 90)); alpha = 0.73f }
        root.addView(label); activity.setContentView(root)
        val source = SpannableStringBuilder(nickname).apply {
            append(" · 2026-11-28 12:30  ·  ").append(RegionIconSpan.decorate(activity, "(CN) China"))
            setSpan(bold, 0, nickname.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        val suffixStart = nickname.length
        val flag = source.getSpans(0, source.length, RegionIconSpan::class.java).single()
        var now = 0L
        val controller = PublishMetadataSpectrum(label) { now }
        try {
            label.text = controller.decorate(source, true, suffixStart)
            frame(activity)
            assertTrue(controller.framePosted)
            val originalText = label.text
            val originalLayout = label.layout
            val width = label.measuredWidth; val height = label.measuredHeight
            assertEquals(1, originalLayout.lineCount)
            val at0 = pixels(label); save(at0, "text-0000ms")
            now = 1; val at1 = pixels(label)
            now = 1500; val at1500 = pixels(label); save(at1500, "text-1500ms")
            now = 3000; val at3000 = pixels(label); save(at3000, "text-3000ms")
            now = 6000; val at6000 = pixels(label); save(at6000, "text-6000ms")
            assertFalse("same text pixels must move, not just span metadata", at0.sameAs(at1500))
            assertFalse(at1500.sameAs(at3000)); assertFalse(at0.sameAs(at3000))
            assertTrue("six-second pixel seam is exact", at0.sameAs(at6000))
            fun distance(a: Bitmap, b: Bitmap): Long {
                var total = 0L
                for (y in 0 until a.height) for (x in 0 until a.width) {
                    val one = a.getPixel(x, y); val two = b.getPixel(x, y)
                    total += abs(Color.red(one) - Color.red(two)) + abs(Color.green(one) - Color.green(two)) + abs(Color.blue(one) - Color.blue(two))
                }
                return total
            }
            assertTrue("one millisecond must be a small movement, not a palette jump", distance(at0, at1) < distance(at0, at1500) / 20)
            assertSame(originalText, label.text); assertSame(originalLayout, label.layout)
            assertEquals(width, label.measuredWidth); assertEquals(height, label.measuredHeight)
            assertEquals(source.toString(), label.text.toString()); assertEquals(0.73f, label.alpha, 0f)
            val text = label.text as Spanned
            assertEquals(0, text.getSpanStart(bold)); assertEquals(nickname.length, text.getSpanEnd(bold))
            assertEquals(Spanned.SPAN_INCLUSIVE_INCLUSIVE, text.getSpanFlags(bold))
            val left = floor(originalLayout.getPrimaryHorizontal(text.getSpanStart(flag)) + label.totalPaddingLeft).toInt().coerceAtLeast(0)
            val right = ceil(originalLayout.getPrimaryHorizontal(text.getSpanEnd(flag)) + label.totalPaddingLeft).toInt().coerceAtMost(label.width)
            val top = label.totalPaddingTop
            val bottom = (top + originalLayout.getLineBottom(0)).coerceAtMost(label.height)
            val flagPixels = buildList { for (y in top until bottom) for (x in left until right) add(x to y) }
            assertTrue(flagPixels.any { (x, y) -> val c = at0.getPixel(x, y); Color.alpha(c) == 255 && Color.red(c) > 180 && Color.green(c) < 100 && Color.blue(c) < 100 })
            for (image in listOf(at1500, at3000, at6000)) for ((x, y) in flagPixels) assertEquals(at0.getPixel(x, y), image.getPixel(x, y))
            controller.setEnabled(false); label.text = source; frame(activity)
            assertFalse(controller.framePosted)
            val plain = pixels(label); save(plain, "text-toggle-off")
            val nicknameRight = floor(originalLayout.getPrimaryHorizontal(nickname.length) + label.totalPaddingLeft).toInt()
            for (y in 0 until label.height) for (x in 0 until nicknameRight) assertEquals("shader cannot leak into nickname glyphs", plain.getPixel(x, y), at0.getPixel(x, y))
            val hostPaint = TextPaint(label.paint)
            assertNull(hostPaint.shader)
            label.text = controller.decorate(source, true, suffixStart); frame(activity)
            val spans = ink(label.text)
            val paints = spans.filter { (label.text as Spanned).getSpanStart(it) < left }.map { span -> TextPaint(label.paint).also { span.updateDrawState(it) } }
            assertTrue(paints.any { it.shader is LinearGradient })
            val shaders = paints.mapNotNull { it.shader }
            assertTrue("all glyph runs share one continuous shader", shaders.all { it === shaders.first() })
            val flagPaint = TextPaint(label.paint)
            spans.last().updateDrawState(flagPaint); assertNull(flagPaint.shader)
            controller.close(); assertFalse(controller.framePosted)
            val retired = TextPaint(label.paint); spans.first().updateDrawState(retired); assertNull(retired.shader)
            label.text = source
        } finally { controller.close(); activity.finish() }
    }

    @Test fun invisibleTransparentOffscreenDetachedAndReleasedViewsNeverKeepFrameCallbacks() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val label = TextView(activity).apply { textSize = 32f }
        root.addView(label); activity.setContentView(root)
        val controller = PublishMetadataSpectrum(label) { 0L }
        try {
            label.text = controller.decorate("2026-11-28 12:30  ·  (JP) Japan", true)
            frame(activity); assertTrue(controller.framePosted)
            label.visibility = View.INVISIBLE; frame(activity); assertFalse(controller.framePosted)
            label.visibility = View.VISIBLE; frame(activity); assertTrue(controller.framePosted)
            root.alpha = 0f; frame(activity); assertFalse(controller.framePosted)
            root.alpha = 0.71f; frame(activity); assertTrue(controller.framePosted)
            label.translationY = 5000f; frame(activity); assertFalse(controller.framePosted)
            label.translationY = 0f; frame(activity); assertTrue(controller.framePosted)
            root.removeView(label); assertFalse(controller.framePosted)
            val detachedPaint = TextPaint(label.paint); ink(label.text).first().updateDrawState(detachedPaint); assertNull(detachedPaint.shader)
            root.addView(label); frame(activity); assertTrue(controller.framePosted)
            controller.setEnabled(false); assertFalse(controller.framePosted)
            controller.setEnabled(true); frame(activity); assertTrue(controller.framePosted)
            controller.close(); controller.close(); frame(activity); assertFalse(controller.framePosted)
            root.removeView(label); root.addView(label); controller.setEnabled(true); frame(activity)
            assertFalse("released animation cannot resurrect", controller.framePosted)
            assertNull(label.paint.shader); assertEquals(0.71f, root.alpha, 0f)
        } finally { controller.close(); activity.finish() }
    }

    @Test fun captionAndExistingAuthorFallbackShareShaderWithoutTextOrHierarchyChanges() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = TextView(activity).apply { id = 2131370170; text = "host caption 🇯🇵"; textSize = 24f }
        caption.addView(description)
        val fallback = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; PublishMetadataRow.markAuthorFallback(this) }
        root.addView(caption); root.addView(fallback); activity.setContentView(root)
        val one = PublishMetadataRow(caption); val two = PublishMetadataRow.createAuthorFallback(fallback)
        try {
            for (controller in listOf(one, two)) { controller.bind(1700000000, "CN"); controller.configure(config()) }
            frame(activity)
            for (controller in listOf(one, two)) {
                val label = controller.row.getChildAt(0) as TextView
                val before = label.text.toString(); val height = label.measuredHeight; val parent = controller.row.parent
                assertTrue(ink(label.text).map { span -> TextPaint(label.paint).also { span.updateDrawState(it) }.shader }.any { it is LinearGradient })
                val animator = spectrum(controller, "timeSpectrum"); assertTrue(animator.framePosted)
                controller.configure(config(rainbow = false)); frame(activity)
                assertFalse(animator.framePosted); assertEquals(before, label.text.toString())
                assertEquals(height, label.measuredHeight); assertSame(parent, controller.row.parent)
                assertEquals(Color.parseColor("#448AFF"), label.currentTextColor); assertNull(label.paint.shader)
                assertTrue(ink(label.text).isEmpty())
                controller.configure(config()); frame(activity); assertTrue(animator.framePosted)
                controller.configure(config(enabled = false)); frame(activity); assertFalse(animator.framePosted)
                controller.configure(config()); frame(activity); assertTrue(animator.framePosted)
                controller.close(); frame(activity); assertFalse(animator.framePosted)
                assertNull(controller.row.parent)
            }
            assertEquals("host caption 🇯🇵", description.text.toString()); assertEquals(24f, description.textSize, 0f)
            assertEquals(1, caption.childCount); assertEquals(0, fallback.childCount)
        } finally { one.close(); two.close(); activity.finish() }
    }

    @Test fun inlineSuffixRetainsEveryHostSpanAndFlagOpacityAndStopsAfterRelease() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val name = "creator 🇨🇳"; val bold = StyleSpan(Typeface.BOLD)
        val label = TextView(activity).apply { textSize = 32f; setTextColor(Color.MAGENTA); alpha = 0.73f
            text = SpannableString(name).apply { setSpan(bold, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) } }
        root.addView(label); activity.setContentView(root)
        val author = AuthorTimestamp(label, observeAttachment = true)
        try {
            author.bind(1700000000, "CN"); author.configure(config()); frame(activity)
            val animator = spectrum(author, "spectrum"); assertTrue(animator.framePosted)
            val current = label.text as Spanned; val icon = current.getSpans(0, current.length, RegionIconSpan::class.java).single()
            val start = current.getSpanStart(icon)
            val bounds = Rect(floor(label.layout.getPrimaryHorizontal(start) + label.totalPaddingLeft).toInt(), label.totalPaddingTop,
                ceil(label.layout.getPrimaryHorizontal(start + 1) + label.totalPaddingLeft).toInt(), label.totalPaddingTop + label.layout.getLineBottom(0))
            val image = pixels(label); save(image, "inline-alpha38")
            val colors = buildList { for (y in bounds.top until bounds.bottom) for (x in bounds.left until bounds.right) add(image.getPixel(x, y)) }
            assertEquals(38 * 255 / 100, colors.maxOf { Color.alpha(it) })
            assertTrue(colors.any { Color.alpha(it) == 38 * 255 / 100 && Color.red(it) > 180 && Color.green(it) < 100 && Color.blue(it) < 100 })
            assertEquals(0, current.getSpanStart(bold)); assertEquals(name.length, current.getSpanEnd(bold))
            assertEquals(Spanned.SPAN_INCLUSIVE_INCLUSIVE, current.getSpanFlags(bold))
            val before = label.text.toString(); val height = label.measuredHeight
            author.configure(config(rainbow = false)); frame(activity)
            assertFalse(animator.framePosted); assertEquals(before, label.text.toString()); assertEquals(height, label.measuredHeight)
            assertTrue(ink(label.text).all { val p = TextPaint(label.paint); it.updateDrawState(p); p.shader == null })
            author.configure(config()); frame(activity); assertTrue(animator.framePosted)
            root.removeView(label); assertFalse(animator.framePosted); assertEquals(name, label.text.toString())
            root.addView(label); frame(activity); assertTrue(animator.framePosted)
            author.configure(config(percent = 0)); frame(activity); assertFalse(animator.framePosted)
            author.configure(config()); frame(activity); assertTrue(animator.framePosted)
            author.close(); frame(activity); assertFalse(animator.framePosted); assertEquals(name, label.text.toString())
            author.configure(config()); author.bind(1800000000, "JP"); frame(activity)
            assertFalse(animator.framePosted); assertEquals(name, label.text.toString())
            val restored = label.text as Spanned
            assertEquals(0, restored.getSpanStart(bold)); assertEquals(name.length, restored.getSpanEnd(bold))
            assertEquals(Spanned.SPAN_INCLUSIVE_INCLUSIVE, restored.getSpanFlags(bold))
            assertEquals(Color.MAGENTA, label.currentTextColor); assertEquals(0.73f, label.alpha, 0f)
            assertNull(label.paint.shader)
        } finally { author.close(); activity.finish() }
    }

    @Test fun spectrumCannotLeakIntoFollowingHostRunsOrBackground() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val label = TextView(activity).apply { textSize = 32f; setTextColor(Color.rgb(70, 80, 90)) }
        activity.setContentView(label)
        val source = "prefix 2026-11-28 12:30 suffix"
        val start = 7; val end = 23
        var now = 0L
        val controller = PublishMetadataSpectrum(label) { now }
        try {
            val decorated = SpannableStringBuilder(source)
            for (index in start until end) decorated.setSpan(controller.createSpan(Color.RED), index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            controller.setEnabled(true); label.text = decorated; frame(activity)
            val rainbow = pixels(label); save(rainbow, "middle-run-0000ms")
            now = 1500; val later = pixels(label); assertFalse(rainbow.sameAs(later))
            controller.setEnabled(false); label.text = source; frame(activity)
            val plain = pixels(label)
            val prefixEnd = floor(label.layout.getPrimaryHorizontal(start)).toInt()
            val suffixStart = ceil(label.layout.getPrimaryHorizontal(end)).toInt()
            for (y in 0 until label.height) for (x in 0 until label.width) {
                if (x < prefixEnd || x >= suffixStart) {
                    assertEquals(plain.getPixel(x, y), rainbow.getPixel(x, y))
                    assertEquals(plain.getPixel(x, y), later.getPixel(x, y))
                }
                if (Color.alpha(plain.getPixel(x, y)) == 0) assertEquals(0, Color.alpha(rainbow.getPixel(x, y)))
            }
            assertNull(label.paint.shader); assertFalse(controller.framePosted)
        } finally { controller.close(); activity.finish() }
    }

    @Test fun firstAttachedMeasureLayoutDrawAndTextLayoutRebuildCannotReenterShaderPreparation() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val label = TextView(activity).apply { textSize = 24f }
        activity.setContentView(label)
        val controller = PublishMetadataSpectrum(label) { 1500L }
        try {
            assertTrue(label.isAttachedToWindow)
            frame(activity)
            repeat(3) { index ->
                val source = SpannableStringBuilder("2026-11-28 12:3$index  ·  ")
                    .append(RegionIconSpan.decorate(activity, if (index % 2 == 0) "(CN) China" else "(JP) Japan"))
                label.text = controller.decorate(source, true)
                val width = if (index % 2 == 0) 1080 else 320
                label.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                label.layout(0, 0, width, label.measuredHeight)
                label.viewTreeObserver.dispatchOnPreDraw()
                val image = Bitmap.createBitmap(width, label.height, Bitmap.Config.ARGB_8888)
                label.draw(Canvas(image))
                assertTrue(controller.framePosted)
                assertTrue(label.layout.lineCount > 0)
                assertEquals(source.toString(), label.text.toString())
                assertEquals(width, label.width)
            }
            label.text = "host after close"; controller.close(); label.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); label.layout(0, 0, 1080, label.measuredHeight)
            val image = Bitmap.createBitmap(1080, label.height, Bitmap.Config.ARGB_8888); label.draw(Canvas(image))
            assertFalse(controller.framePosted); assertNull(label.paint.shader)
        } finally { controller.close(); activity.finish() }
    }

    @Test fun mainLooperDrainsWhileVisibleSpectrumRetainsOnlyAFutureFrame() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val label = TextView(activity).apply { textSize = 24f }
        activity.setContentView(label)
        val controller = PublishMetadataSpectrum(label)
        try {
            label.text = controller.decorate("2026-11-28 12:30  ·  (JP) Japan", true)
            frame(activity)
            assertTrue(controller.framePosted)
            val originalText = label.text
            val originalLayout = label.layout
            val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            repeat(3) {
                var dispatched = false
                android.os.Handler(android.os.Looper.getMainLooper()).post { dispatched = true }
                looper.idle()
                assertTrue("ordinary main-thread messages cannot starve", dispatched)
                assertTrue(controller.framePosted)
                looper.idleFor(java.time.Duration.ofMillis(16))
                assertTrue(controller.framePosted)
                assertSame(originalText, label.text)
                assertSame(originalLayout, label.layout)
            }
            controller.close()
            looper.idleFor(java.time.Duration.ofMillis(32))
            assertFalse(controller.framePosted)
            assertNull(label.paint.shader)
        } finally { controller.close(); activity.finish() }
    }
}
