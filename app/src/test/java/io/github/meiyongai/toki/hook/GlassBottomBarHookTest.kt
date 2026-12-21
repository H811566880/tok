package io.github.meiyongai.toki.hook

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class GlassBottomBarHookTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun backgroundIsNeutralTranslucentAndRounded() {
        val background = GlassBottomBarHook.glassBackground(context) as InsetDrawable
        val gradient = background.drawable as GradientDrawable
        val colors = requireNotNull(gradient.colors)
        assertEquals(2, colors.size)
        assertTrue(colors.all { Color.alpha(it) in 0x50..0xB0 })
        assertTrue(colors.all { Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it) })
        assertEquals(28f * context.resources.displayMetrics.density, gradient.cornerRadius)
    }

    @Test fun stylingKeepsEveryTabHiddenStateColorsAndClicks() {
        val bar = FrameLayout(context)
        val tabs = List(6) { index ->
            FrameLayout(context).apply {
                visibility = if (index == 4) View.GONE else View.VISIBLE
                addView(ImageView(context).apply { imageTintList = android.content.res.ColorStateList.valueOf(Color.RED) })
                addView(TextView(context).apply { setTextColor(Color.CYAN) })
            }
        }
        tabs.forEach(bar::addView)
        var clicks = 0
        tabs[0].setOnClickListener { clicks++ }
        val originalTints = tabs.map { (it.getChildAt(0) as ImageView).imageTintList }
        val originalTextColors = tabs.map { (it.getChildAt(1) as TextView).textColors }

        GlassBottomBarHook.applyGlass(bar)

        assertEquals(6, bar.childCount)
        tabs.forEachIndexed { index, tab ->
            assertSame(tab, bar.getChildAt(index))
            assertEquals(if (index == 4) View.GONE else View.VISIBLE, tab.visibility)
            assertSame(originalTints[index], (tab.getChildAt(0) as ImageView).imageTintList)
            assertSame(originalTextColors[index], (tab.getChildAt(1) as TextView).textColors)
        }
        assertTrue(tabs[0].performClick())
        assertEquals(1, clicks)
        assertFalse(bar.clipToOutline)
        assertEquals(10f * context.resources.displayMetrics.density, bar.elevation)
    }

    @Test fun highlightStrokeIsVisibleOnTheCapsuleEdge() {
        val gradient = (GlassBottomBarHook.glassBackground(context) as InsetDrawable).drawable as GradientDrawable
        val size = 100
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        gradient.setBounds(0, 0, size, size)
        gradient.draw(Canvas(bitmap))
        val center = bitmap.getPixel(size / 2, size / 2)
        val edge = bitmap.getPixel(0, size / 2)

        assertTrue(Color.alpha(edge) > Color.alpha(center))
        assertTrue(Color.red(edge) > Color.red(center))
        assertTrue(Color.green(edge) > Color.green(center))
        assertTrue(Color.blue(edge) > Color.blue(center))
        bitmap.recycle()
    }
}
