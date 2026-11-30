package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.*
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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
import kotlin.math.ceil
import kotlin.math.floor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1080dp-h1920dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionIconSpanTest {
    private fun save(bitmap: Bitmap, name: String) {
        val file = File("build/reports/tests/region-flags/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
    private fun pixels(bitmap: Bitmap): List<Pair<Int, Int>> = buildList {
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width)
            if (Color.alpha(bitmap.getPixel(x, y)) != 0) add(x to y)
    }
    private fun icons(text: CharSequence): List<RegionIconSpan> =
        (text as? Spanned)?.getSpans(0, text.length, RegionIconSpan::class.java)?.toList() ?: emptyList()

    @Test fun nativePathPixelsRespectMetricsColorAlphaAndNeverLeakPaintOrCanvasState() {
        val span = RegionIconSpan("CN", checkNotNull(RegionFlagAssets().bitmap(org.robolectric.RuntimeEnvironment.getApplication(), "CN")))
        for (size in listOf(12f, 32f, 64f)) for (opacity in listOf(0, 97, 255)) {
            val paint = Paint().apply { textSize = size; color = Color.rgb(68, 138, 255); this.alpha = opacity }
            val before = Paint(paint)
            val fm = Paint.FontMetricsInt()
            val width = span.getSize(paint, "x", 0, 1, fm)
            assertTrue(width > 0)
            assertEquals(ceil(size * 1.05f).toInt(), width)
            assertEquals(paint.fontMetricsInt.ascent, fm.ascent)
            assertEquals(paint.fontMetricsInt.descent, fm.descent)
            val bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val count = canvas.saveCount
            span.draw(canvas, "x", 0, 1, 10f, 0, 90, 160, paint)
            val visible = pixels(bitmap)
            if (opacity == 0) assertTrue(visible.isEmpty()) else {
                assertTrue("must draw real non-font pixels", visible.size > size)
                assertTrue(visible.all { (x, y) -> x >= 10 && x < 10 + width &&
                    y >= floor(90 + paint.fontMetrics.ascent).toInt() &&
                    y <= ceil(90 + paint.fontMetrics.descent).toInt() })
                val strongest = visible.maxOf { (x, y) -> Color.alpha(bitmap.getPixel(x, y)) }
                assertEquals(opacity, strongest)
                val solid = visible.filter { (x, y) -> Color.alpha(bitmap.getPixel(x, y)) == strongest }
                assertTrue("CN must remain red, not blue foreground", solid.any { (x, y) ->
                    val color = bitmap.getPixel(x, y)
                    Color.red(color) > 180 && Color.green(color) < 100 && Color.blue(color) < 100
                })
            }
            assertEquals(count, canvas.saveCount)
            assertEquals(before.color, paint.color); assertEquals(before.textSize, paint.textSize, 0f)
            assertEquals(before.style, paint.style); assertEquals(before.isAntiAlias, paint.isAntiAlias)
            assertEquals(before.shader, paint.shader)
            save(bitmap, "span-${size.toInt()}-$opacity")
        }
    }
    private fun frame(activity: Activity, width: Int) {
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, width, 1920)
            decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }
    private fun assertAttachedIconPixels(label: TextView) {
        assertTrue(label.isAttachedToWindow)
        val text = label.text as Spanned
        val icon = icons(text).single()
        val start = text.getSpanStart(icon)
        assertEquals(text.length - 1, start); assertEquals(text.length, text.getSpanEnd(icon))
        assertEquals(RegionIconSpan.PLACEHOLDER, text.subSequence(start, text.length).toString())
        val layout = label.layout
        assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
        for (line in 0 until layout.lineCount) {
            assertEquals(0, layout.getEllipsisCount(line))
            assertTrue(layout.getLineRight(line) <= label.width + 0.5f)
            assertTrue(layout.getLineLeft(line) >= -0.5f)
        }
        val bitmap = Bitmap.createBitmap(label.width, label.height, Bitmap.Config.ARGB_8888)
        label.draw(Canvas(bitmap))
        val line = layout.getLineForOffset(start)
        val x = layout.getPrimaryHorizontal(start).toInt() + label.totalPaddingLeft
        val y = layout.getLineTop(line) + label.totalPaddingTop
        val right = (layout.getPrimaryHorizontal(text.length) + label.totalPaddingLeft).toInt()
        val bottom = layout.getLineBottom(line) + label.totalPaddingTop
        assertTrue("replacement must have visible measured width", right > x)
        assertTrue("TextView must invoke the replacement drawing", pixels(bitmap).any { (px, py) ->
            px in x until right && py in y until bottom
        })
    }
    @Test fun captionRowsRenderGenericPhByJpIconsInPlainRainbowBothLocalesAndNarrowLayouts() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = TextView(activity).apply { id = 2131370170; text = "caption 🇯🇵"; textSize = 20f }
        root.addView(description); activity.setContentView(root)
        val controller = PublishMetadataRow(root)
        try {
            for (rainbow in listOf(false, true, false)) for (locale in listOf("en", "zh-CN"))
                for (code in listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU", "PH", "BY", "JP")) for (width in listOf(1080, 180, 80)) {
                    controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true,
                        "publish_metadata_locale" to locale, "publish_metadata_rainbow" to rainbow,
                        "publish_time_color" to "#448AFF")))
                    controller.bind(1700000000, code); frame(activity, width)
                    val labels = (0 until controller.row.childCount).map { controller.row.getChildAt(it) as TextView }
                    val regionLabel = labels.single { it.visibility == View.VISIBLE && icons(it.text).isNotEmpty() }
                    assertAttachedIconPixels(regionLabel)
                    assertEquals(description.textSize, regionLabel.textSize, 0f)
                    assertTrue(controller.hasVisibleTime())
                    assertEquals("caption 🇯🇵", description.text.toString())
                    val visibleText = labels.filter { it.visibility == View.VISIBLE }.joinToString("  ·  ") { it.text }
                    assertTrue(visibleText.endsWith(RegionIconSpan.decorate(activity, PublishMetadataRow.formatRegion(code, locale)!!).toString()))
                    val bitmap = Bitmap.createBitmap(controller.row.width, controller.row.height, Bitmap.Config.ARGB_8888)
                    controller.row.draw(Canvas(bitmap))
                    save(bitmap, "row-$code-$locale-${if (rainbow) "rainbow" else "plain"}-$width")
                    // Rebind equal characters, strip a span as a host might, then repair it.
                    controller.bind(1700000000, code); frame(activity, width)
                    assertEquals(1, icons(regionLabel.text).size)
                    regionLabel.text = regionLabel.text.toString()
                    controller.bind(1700000000, code); frame(activity, width)
                    assertEquals(1, icons(regionLabel.text).size)
                }
            for (bad in listOf("", "USA", "12", "J1", "🇯🇵")) {
                controller.bind(1700000000, bad); frame(activity, 1080)
                for (i in 0 until controller.row.childCount)
                    assertTrue(icons((controller.row.getChildAt(i) as TextView).text).isEmpty())
            }
        } finally { controller.close(); activity.finish() }
        assertNull(controller.row.parent)
        for (i in 0 until controller.row.childCount)
            assertTrue(icons((controller.row.getChildAt(i) as TextView).text).isEmpty())
    }

    @Test fun inlineAuthorIconsUseSuffixSizeColorOpacityAndPreserveNicknameEmoji() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val label = TextView(activity).apply { text = "creator 🇵🇭"; textSize = 24f }
        activity.setContentView(label)
        val author = AuthorTimestamp(label)
        try {
            for (rainbow in listOf(false, true)) for (code in listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU", "PH", "BY", "JP"))
                for (locale in listOf("en", "zh-CN")) {
                    author.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true,
                        "publish_metadata_locale" to locale, "publish_metadata_rainbow" to rainbow,
                        "publish_metadata_opacity" to "38", "publish_time_color" to "#448AFF")))
                    author.bind(1700000000, code); frame(activity, 1080)
                    assertAttachedIconPixels(label)
                    assertTrue(label.text.toString().startsWith("creator 🇵🇭 · "))
                    val text = label.text as Spanned
                    val start = text.length - 1
                    val color = text.getSpans(start, text.length, ForegroundColorSpan::class.java).single()
                    assertEquals(38 * 255 / 100, Color.alpha(color.foregroundColor))
                    if (!rainbow) assertEquals(Color.parseColor("#448AFF") and 0xFFFFFF, color.foregroundColor and 0xFFFFFF)
                    val size = text.getSpans(start, text.length, android.text.style.RelativeSizeSpan::class.java).single()
                    assertEquals(0.8f, size.sizeChange, 0f)
                    val styled = android.text.TextPaint(label.paint)
                    size.updateMeasureState(styled)
                    val icon = icons(text).single()
                    val measured = icon.getSize(styled, text, start, text.length, null)
                    assertEquals(ceil(label.textSize * 0.8f * 1.05f).toInt(), measured)
                    val bitmap = Bitmap.createBitmap(label.width, label.height, Bitmap.Config.ARGB_8888)
                    label.draw(Canvas(bitmap)); save(bitmap, "inline-$code-$locale-$rainbow")
                }
        } finally { author.close(); activity.finish() }
        assertEquals("creator 🇵🇭", label.text.toString()); assertTrue(icons(label.text).isEmpty())
    }

    private fun renderIcon(span: RegionIconSpan, paint: Paint): Bitmap = Bitmap.createBitmap(180, 140, Bitmap.Config.ARGB_8888).also {
        span.draw(Canvas(it), RegionIconSpan.PLACEHOLDER, 0, 1, 12f, 0, 100, 140, paint)
    }
    @Test fun countryPixelsIgnoreForegroundRainbowFiltersShadersShadowsAndTypefaceGlyphs() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val loader = RegionFlagAssets()
        for (code in listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU", "PH", "BY", "JP")) {
            val span = RegionIconSpan(code, checkNotNull(loader.bitmap(context, code)))
            for (face in listOf(Typeface.MONOSPACE, Typeface.SERIF, Typeface.SANS_SERIF)) for (percent in listOf(0, 38, 100)) {
                val opacity = percent * 255 / 100
                val paint = Paint().apply { textSize = 64f; typeface = face; color = Color.MAGENTA; alpha = opacity }
                val reference = renderIcon(span, paint)
                for (color in listOf(Color.RED, Color.CYAN, Color.GREEN)) {
                    paint.color = color; paint.alpha = opacity
                    paint.shader = LinearGradient(0f, 0f, 100f, 0f, Color.BLUE, Color.YELLOW, Shader.TileMode.CLAMP)
                    paint.colorFilter = PorterDuffColorFilter(Color.BLUE, PorterDuff.Mode.SRC_IN)
                    paint.maskFilter = BlurMaskFilter(8f, BlurMaskFilter.Blur.NORMAL)
                    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    paint.setShadowLayer(10f, 30f, 30f, Color.GREEN)
                    val actual = renderIcon(span, paint)
                    assertTrue("$code must ignore host RGB and all text effects at $percent%", reference.sameAs(actual))
                    assertEquals(opacity, paint.alpha)
                    assertNotNull(paint.shader); assertNotNull(paint.colorFilter); assertNotNull(paint.maskFilter); assertNotNull(paint.xfermode)
                }
                if (opacity == 0) assertTrue(pixels(reference).isEmpty())
                else assertEquals(opacity, pixels(reference).maxOf { (x,y) -> Color.alpha(reference.getPixel(x,y)) })
            }
        }
    }

    @Test fun allExampleCountriesHaveDistinctPixelsInNativeContactSheet() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val loader = RegionFlagAssets()
        val codes = listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU", "PH", "BY", "JP")
        val sheet = Bitmap.createBitmap(700, 280, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        val rendered = mutableListOf<Bitmap>()
        codes.forEachIndexed { index, code ->
            val icon = RegionIconSpan(code, checkNotNull(loader.bitmap(context, code)))
            val paint = Paint().apply { textSize = 64f; color = Color.BLUE }
            val bitmap = renderIcon(icon, paint)
            assertFalse("$code must differ from every other sample", rendered.any { it.sameAs(bitmap) })
            rendered += bitmap
            val x = (index % 7) * 100f
            val y = (index / 7) * 140f
            val saved = canvas.save()
            canvas.translate(x, y)
            icon.draw(canvas, "x", 0, 1, 12f, 0, 92, 140, paint)
            canvas.drawText(code, 24f, 125f, Paint().apply { color = Color.BLACK; textSize = 18f })
            canvas.restoreToCount(saved)
        }
        save(sheet, "all-example-country-flags-contact-sheet")
    }
    @Test @Config(sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
    fun inlineTextViewPixelsConsumeSuffixOpacityWithoutTintingFlagRgb() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val label = TextView(activity).apply { text = "creator 🇨🇳 🇭🇰"; textSize = 48f; setTextColor(Color.BLUE) }
        activity.setContentView(label)
        val author = AuthorTimestamp(label)
        try {
            for (rainbow in listOf(false, true)) for (percent in listOf(0, 38, 100)) {
                author.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true,
                    "publish_metadata_locale" to "en", "publish_metadata_rainbow" to rainbow,
                    "publish_metadata_opacity" to percent.toString(), "publish_time_color" to "#448AFF")))
                author.bind(1700000000, "CN"); frame(activity, 1080)
                val text = label.text as Spanned
                val icon = icons(text).single()
                val start = text.getSpanStart(icon)
                val layout = label.layout
                val line = layout.getLineForOffset(start)
                val left = floor(layout.getPrimaryHorizontal(start) + label.totalPaddingLeft).toInt()
                val right = ceil(layout.getPrimaryHorizontal(start + 1) + label.totalPaddingLeft).toInt()
                val top = layout.getLineTop(line) + label.totalPaddingTop
                val bottom = layout.getLineBottom(line) + label.totalPaddingTop
                val bitmap = Bitmap.createBitmap(label.width, label.height, Bitmap.Config.ARGB_8888)
                label.draw(Canvas(bitmap))
                val colors = buildList {
                    for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(bitmap.height))
                        for (x in left.coerceAtLeast(0) until right.coerceAtMost(bitmap.width)) add(bitmap.getPixel(x, y))
                }
                val expected = percent * 255 / 100
                assertEquals("real TextLine replacement alpha $percent rainbow=$rainbow", expected,
                    colors.maxOf { Color.alpha(it) })
                if (percent > 0) assertTrue("CN artwork stays red despite blue/rainbow foreground", colors.any {
                    Color.alpha(it) == expected && Color.red(it) > 180 && Color.green(it) < 100 && Color.blue(it) < 100
                })
                assertTrue(label.text.toString().startsWith("creator 🇨🇳 🇭🇰 · "))
                save(bitmap, "inline-real-alpha-$percent-rainbow-$rainbow")
            }
        } finally { author.close(); activity.finish() }
    }
}
