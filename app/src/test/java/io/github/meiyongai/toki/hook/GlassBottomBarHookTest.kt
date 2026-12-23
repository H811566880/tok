package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.graphics.Rect
import android.content.res.Configuration
import android.os.Looper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GlassBottomBarHookTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun backgroundIsClearWhiteGlassAndRounded() {
        val background = GlassBottomBarHook.glassBackground(context) as InsetDrawable
        val gradient = background.drawable as GradientDrawable
        val colors = requireNotNull(gradient.colors)
        assertEquals(2, colors.size)
        assertTrue(colors.all { Color.alpha(it) in 0x08..0x60 })
        assertTrue(colors.all { Color.red(it) == 255 && Color.green(it) == 255 && Color.blue(it) == 255 })
        assertEquals(28f * context.resources.displayMetrics.density, gradient.cornerRadius)
        val padding = Rect()
        assertTrue(background.getPadding(padding))
        assertEquals(14, padding.left)
        assertEquals(14, padding.right)
    }

    @Test fun navigationClearanceRestoresAndKeepsSixDpWhenGestureBarIsHidden() {
        val bar = FrameLayout(context)
        bar.layoutParams = ViewGroup.MarginLayoutParams(300, 80).apply { bottomMargin = 9 }
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, 24))
            .setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, 24))
            .build()

        GlassBottomBarHook.syncNavigationClearance(bar, insets, immersive = true, hideNavigation = true)
        assertEquals(27, (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
        GlassBottomBarHook.syncNavigationClearance(bar, insets, immersive = true, hideNavigation = false)
        assertEquals(33, (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
        GlassBottomBarHook.syncNavigationClearance(bar, insets, immersive = false, hideNavigation = false)
        assertEquals(9, (bar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
    }

    @Test fun glassFollowsDayAndNightWithoutDarkFill() {
        fun modeContext(night: Boolean) = Configuration(context.resources.configuration).let { config ->
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            context.createConfigurationContext(config)
        }
        val day = GlassBottomBarHook.glassColors(modeContext(false))
        val night = GlassBottomBarHook.glassColors(modeContext(true))

        assertEquals(2, day.size)
        assertEquals(2, night.size)
        assertTrue(Color.alpha(day[0]) > Color.alpha(night[0]))
        assertTrue(Color.alpha(day[1]) > Color.alpha(night[1]))
        assertTrue((day + night).all {
            Color.red(it) == 255 && Color.green(it) == 255 && Color.blue(it) == 255
        })
    }

    @Test fun stylingHidesOnlyLabelsAndKeepsTabsBadgesColorsAndClicks() {
        val bar = FrameLayout(context)
        val tabs = List(6) { index ->
            FrameLayout(context).apply {
                visibility = if (index == 4) View.GONE else View.VISIBLE
                addView(ImageView(context).apply { imageTintList = android.content.res.ColorStateList.valueOf(Color.RED) })
                addView(TextView(context).apply {
                    text = "Tab $index"
                    setTextColor(Color.CYAN)
                })
            }
        }
        val unreadBadge = TextView(context).apply { text = "99+" }
        val createIcon = TextView(context).apply { text = "+" }
        tabs[3].addView(unreadBadge)
        tabs[2].addView(createIcon)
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
            assertEquals(View.GONE, (tab.getChildAt(1) as TextView).visibility)
        }
        assertEquals(View.VISIBLE, unreadBadge.visibility)
        assertEquals(View.VISIBLE, createIcon.visibility)
        assertTrue(tabs[0].performClick())
        assertEquals(1, clicks)
        assertFalse(bar.clipToOutline)
        assertEquals(10f * context.resources.displayMetrics.density, bar.elevation)
    }

    @Test fun hostRelayoutCannotRestoreVisibleLabels() {
        val bar = FrameLayout(context)
        val label = TextView(context).apply { text = "Home" }
        val badge = TextView(context).apply { text = "1" }
        bar.addView(label)
        bar.addView(badge)
        GlassBottomBarHook.applyGlass(bar)

        label.visibility = View.VISIBLE
        bar.layout(0, 0, 300, 100)

        assertEquals(View.GONE, label.visibility)
        assertEquals(View.VISIBLE, badge.visibility)
    }

    @Test fun hostRelayoutCannotRestoreNativeBackground() {
        val bar = FrameLayout(context)
        GlassBottomBarHook.applyGlass(bar)
        assertTrue(bar.background is InsetDrawable)

        // 宿主在创建后重新设置原生背景（冷启动时序）。
        bar.background = ColorDrawable(Color.BLACK)
        bar.layout(0, 0, 300, 100)

        assertTrue(bar.background is InsetDrawable)
    }

    @Test fun firstFrameReappliesAfterOtherBottomBarHooks() {
        val bar = FrameLayout(context)

        GlassBottomBarHook.applyInstalled(bar)
        assertTrue(bar.background != null)
        bar.background = null
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(bar.background is android.graphics.drawable.InsetDrawable)
    }

    @Test fun highlightStrokeIsThinWhiteAndSubtle() {
        val (strokeWidth, strokeColor) = GlassBottomBarHook.highlightStroke(context)
        assertTrue(strokeWidth > 0)
        assertTrue(Color.alpha(strokeColor) in 1..80)
        assertTrue(Color.red(strokeColor) == 255 && Color.green(strokeColor) == 255 && Color.blue(strokeColor) == 255)
    }

    @Test fun coldStartBindWaitsForFirstLayoutThenStops() {
        val bar = FrameLayout(context)
        val label = TextView(context).apply { text = "Home" }
        bar.addView(label)
        var provided: ViewGroup? = null
        val watcher = GlassBottomBarHook.BottomViewWatcher(bar.viewTreeObserver, { provided }, GlassBottomBarHook::applyGlass)

        // 宿主取视图方法此刻返回 null（视图尚未创建）：不得报错，也不得提前结束等待。
        watcher.tryBind()
        watcher.onGlobalLayout()
        assertFalse(watcher.bound)
        assertTrue(bar.background == null)

        provided = bar
        watcher.onGlobalLayout()

        assertTrue(watcher.bound)
        assertTrue(bar.background is InsetDrawable)
        assertEquals(View.GONE, label.visibility)

        // 绑定后监听已移除，后续布局不再重复应用样式。
        bar.background = null
        watcher.onGlobalLayout()
        assertTrue(bar.background == null)
    }

    @Test fun coldStartBindWithoutBarKeepsNativeLook() {
        val bar = FrameLayout(context)
        val watcher = GlassBottomBarHook.BottomViewWatcher(bar.viewTreeObserver, { null }, GlassBottomBarHook::applyGlass)

        repeat(3) { watcher.onGlobalLayout() }

        assertFalse(watcher.bound)
        assertTrue(bar.background == null)
    }
}
