package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.Color
import android.content.res.Configuration
import android.os.Looper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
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

    @Test fun interactionLabelsUseTheirNarrowCommonContainer() {
        val root = FrameLayout(context)
        val right = FrameLayout(context)
        val caption = FrameLayout(context)
        root.addView(right, FrameLayout.LayoutParams(180, 1000))
        root.addView(caption, FrameLayout.LayoutParams(600, 300))
        val labels = List(3) {
            TextView(context).also { right.addView(it) }
        }
        root.layout(0, 0, 1000, 2000)
        right.layout(800, 400, 980, 1400)
        caption.layout(0, 900, 600, 1200)

        assertSame(right, GlassBottomBarHook.commonControlContainer(labels))
        assertNull(GlassBottomBarHook.commonControlContainer(labels + TextView(context).also(caption::addView)))
    }

    @Test fun interactionLabelsResolveCommonContainerAfterAttachAndLayout() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val root = FrameLayout(activity)
        val right = FrameLayout(activity)
        root.addView(right, FrameLayout.LayoutParams(80, 1000))
        val labels = List(3) { index ->
            TextView(activity).apply { text = "${index + 1}" }.also(right::addView)
        }
        ReflectionHelpers.setField(GlassBottomBarHook, "installed", true)
        try {
            labels.forEach(GlassBottomBarHook::registerBottomControlCluster)
            assertTrue(registeredBottomControls().isEmpty())

            activity.setContentView(root)
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 1000, 2000)
            shadowOf(Looper.getMainLooper()).idle()

            assertTrue(root.width >= right.width * 2)
            assertEquals(80, right.width)
            assertTrue(labels.all { it.isAttachedToWindow })
            val controls = registeredBottomControls()
            val description = controls.keys.joinToString { it.javaClass.name + "@" + it.width }
            assertTrue(description, controls.containsKey(right))
        } finally {
            GlassBottomBarHook::class.java.getDeclaredMethod("clear").apply {
                isAccessible = true
                invoke(GlassBottomBarHook)
            }
            controller.pause().stop().destroy()
        }
        assertTrue(registeredBottomControls().isEmpty())
    }

    @Test fun labeledTabIconsAreCenteredWithoutMovingCreateButton() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val bar = FrameLayout(activity)
        activity.setContentView(bar, ViewGroup.LayoutParams(200, 100))
        val tab = FrameLayout(activity)
        bar.addView(tab, FrameLayout.LayoutParams(100, 100))
        val icon = ImageView(activity)
        tab.addView(icon, FrameLayout.LayoutParams(20, 20).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
            topMargin = 10
        })
        tab.addView(TextView(activity).apply { text = "Home" }, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL })
        val create = FrameLayout(activity)
        bar.addView(create, FrameLayout.LayoutParams(100, 100).apply { leftMargin = 100 })
        val plus = TextView(activity).apply { text = "+" }
        create.addView(plus, FrameLayout.LayoutParams(40, 40).apply {
            gravity = android.view.Gravity.CENTER
        })
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
        )
        bar.layout(0, 0, 200, 100)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(100, bar.height)
        ReflectionHelpers.setField(GlassBottomBarHook, "installed", true)
        try {
            GlassBottomBarHook.applyGlass(bar)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(bar.height / 2f, tab.top + tab.translationY + icon.top + icon.height / 2f, 0.01f)
            assertEquals(0f, create.translationY, 0f)
            val alignedTranslation = tab.translationY
            GlassBottomBarHook.applyGlass(bar)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(alignedTranslation, tab.translationY, 0.01f)
            assertEquals(bar.height / 2f, tab.top + tab.translationY + icon.top + icon.height / 2f, 0.01f)
            assertEquals(0f, create.translationY, 0f)
            // A host reset/animation replaces our total translation. Re-align from
            // that new baseline and restore the host value rather than subtracting twice.
            tab.translationY = 5f
            GlassBottomBarHook.applyGlass(bar)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(bar.height / 2f, tab.top + tab.translationY + icon.top + icon.height / 2f, 0.01f)
        } finally {
            GlassBottomBarHook::class.java.getDeclaredMethod("clear").apply {
                isAccessible = true
                invoke(GlassBottomBarHook)
            }
            controller.pause().stop().destroy()
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(5f, tab.translationY, 0f)
    }

    @Test fun eachPreloadedVideoCellRegistersItsOwnNarrowControlColumn() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val cells = List(2) { FrameLayout(activity) }
        val columns = cells.map { cell ->
            val column = FrameLayout(activity)
            cell.addView(column, FrameLayout.LayoutParams(100, 800))
            root.addView(cell, FrameLayout.LayoutParams(1000, 1000))
            column
        }
        val labels = columns.flatMap { column ->
            List(3) { TextView(activity).apply { text = "${it + 1}" }.also(column::addView) }
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 1000, 1000)
        ReflectionHelpers.setField(GlassBottomBarHook, "installed", true)
        try {
            labels.forEach(GlassBottomBarHook::registerBottomControlCluster)
            shadowOf(Looper.getMainLooper()).idle()
            val controls = registeredBottomControls()
            assertTrue(controls.containsKey(columns[0]))
            assertTrue(controls.containsKey(columns[1]))
        } finally {
            GlassBottomBarHook::class.java.getDeclaredMethod("clear").apply {
                isAccessible = true
                invoke(GlassBottomBarHook)
            }
            controller.pause().stop().destroy()
        }
    }

    @Test fun uniformControlLimitUsesLowestControlWithoutCollapsingRows() {
        val bottoms = listOf(600, 560)
        val progressLimit = GlassBottomBarHook.uniformControlLimit(600, bottoms, 400)
        val metadataLimit = GlassBottomBarHook.uniformControlLimit(560, bottoms, 400)

        assertEquals(400, progressLimit)
        assertEquals(360, metadataLimit)
        assertEquals(200, 600 - progressLimit)
        assertEquals(200, 560 - metadataLimit)
        assertEquals(40, progressLimit - metadataLimit)
        assertEquals(560, GlassBottomBarHook.uniformControlLimit(560, bottoms, 700))
    }

    @Test fun verticallyOrHorizontallyPreloadedControlsDoNotCountAsVisible() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val current = FrameLayout(activity)
        val next = FrameLayout(activity)
        val horizontal = FrameLayout(activity)
        root.addView(current, FrameLayout.LayoutParams(100, 100))
        root.addView(next, FrameLayout.LayoutParams(100, 100))
        root.addView(horizontal, FrameLayout.LayoutParams(100, 100))
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 1000, 1000)
        current.layout(0, 800, 100, 900)
        next.layout(0, 1000, 100, 1100)
        horizontal.layout(1000, 800, 1100, 900)
        try {
            assertTrue(GlassBottomBarHook.isVisibleOnScreen(current))
            assertFalse(GlassBottomBarHook.isVisibleOnScreen(next))
            assertFalse(GlassBottomBarHook.isVisibleOnScreen(horizontal))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun registeredBottomControls(): Map<View, *> =
        ReflectionHelpers.getField(GlassBottomBarHook, "bottomControls")
}
