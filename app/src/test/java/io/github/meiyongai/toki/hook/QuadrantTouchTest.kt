package io.github.meiyongai.toki.hook

import android.view.MotionEvent
import android.view.InputDevice
import android.view.SurfaceView
import android.view.View
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import android.view.ViewConfiguration
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuadrantTouchTest {
    private val native = mutableListOf<Int>()
    private val times = mutableListOf<Long>()
    private val sources = mutableListOf<Int>()
    private val scheduled = mutableListOf<Runnable>()
    private val pager = object : FrameLayout(RuntimeEnvironment.getApplication()) {
        override fun postDelayed(action: Runnable, delayMillis: Long): Boolean = scheduled.add(action)
        override fun removeCallbacks(action: Runnable): Boolean = scheduled.remove(action)
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            times.add(event.eventTime)
            sources.add(event.source)
            return native.add(event.actionMasked)
        }
    }.apply { layout(0, 0, 600, 900) }
    private val actions = mutableListOf<Char>()
    private var cell = Any()
    private fun session(n: Int) = QuadrantGestureHook.Session(pager,
        QuadrantSettings(true, "NM" + "NN".repeat(n * n - 1)), { cell }, { true }, { actions.add(it) })
    private fun tap(s: QuadrantGestureHook.Session, time: Long, x: Float): Boolean {
        fun event(action: Int, delta: Long): Boolean {
            val e = MotionEvent.obtain(time, time + delta, action, x, 100f, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            return try { s.touch(pager, e) } finally { e.recycle() }
        }
        return event(MotionEvent.ACTION_DOWN, 0) && event(MotionEvent.ACTION_UP, 35)
    }

    @Test fun doubleAcrossBoundaryUsesFirstActionOnceForBothGrids() {
        for (n in 2..3) {
            val s = session(n)
            assertTrue(tap(s, 100, 600f / n - 1))
            assertTrue(tap(s, 230, 600f / n + 1))
            assertEquals(listOf('M'), actions)
            actions.clear()
        }
        assertTrue(native.isEmpty())
    }

    @Test fun recycledCardCannotInheritFirstTap() {
        val s = session(2)
        assertTrue(tap(s, 100, 90f))
        cell = Any()
        assertTrue(tap(s, 200, 90f))
        assertTrue(actions.isEmpty())
        assertTrue(native.isEmpty())
        s.reset()
    }

    @Test fun lateSecondTapReplaysSingleAndLeavesNativeRegionAlone() {
        val s = session(2)
        assertTrue(tap(s, 100, 90f))
        assertFalse(tap(s, 200L + ViewConfiguration.getDoubleTapTimeout(), 450f))
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), native)
        assertTrue(actions.isEmpty())
    }

    @Test fun configuredDoubleOnClickableVideoDispatchesOnceButButtonsStayNative() {
        val video = SurfaceView(pager.context).apply { setOnClickListener {} }
        val button = View(pager.context).apply { setOnClickListener {} }
        pager.addView(video)
        pager.addView(button)
        video.layout(0, 0, 600, 300)
        button.layout(10, 70, 60, 130)
        for (nine in listOf(false, true)) {
            val key = if (nine) ConfigSchema.NINE_SLOTS else ConfigSchema.QUADRANT_SLOTS
            for (code in "OCABMSD") {
                val config = ConfigSnapshot(mapOf(ConfigSchema.QUADRANT_ENABLED to true,
                    ConfigSchema.QUADRANT_NINE to nine, key to "N$code".repeat(if (nine) 9 else 4)))
                val grid = HostFeaturePlan(config, HostSymbols.HOST_4823_IDENTITY).apply(config).quadrantSettings()
                val s = QuadrantGestureHook.Session(pager, grid, { cell }, { true }, { actions.add(it) })
                assertFalse(tap(s, 50, 30f))
                assertTrue(tap(s, 100, 120f))
                assertTrue(actions.isEmpty())
                assertTrue(tap(s, 220, 125f))
                assertEquals(listOf(code), actions)
                assertTrue(scheduled.isEmpty())
                actions.clear()
            }
        }
        assertTrue(native.isEmpty())
    }

    @Test fun commentMatchesHiddenCurrentPostAcrossModelCopiesOnlyInOwnPager() {
        val root = View(pager.context).apply { visibility = View.GONE }
        pager.addView(root)
        val outside = View(pager.context)
        val binding = QuadrantGestureHook.CommentBinding(cell, Any(), "123")
        val map = mapOf(root to binding, outside to binding)
        assertSame(root, QuadrantGestureHook.commentRoot(pager, Any(), "123", map))
        assertNull(QuadrantGestureHook.commentRoot(pager, Any(), "124", map))
        assertNull(QuadrantGestureHook.commentRoot(pager, Any(), null, map))
        pager.addView(outside.apply { visibility = View.GONE })
        assertNull(QuadrantGestureHook.commentRoot(pager, Any(), "123", map))
        pager.removeView(root)
        pager.removeView(outside)
        assertNull(QuadrantGestureHook.commentRoot(pager, Any(), "123", map))
    }

    @Test fun timeoutReplaysOriginalSingleOnlyOnce() {
        val s = session(2)
        assertTrue(tap(s, 100, 90f))
        assertTrue(native.isEmpty())
        scheduled.single().run()
        assertEquals(listOf(100L, 135L), times)
        assertTrue(scheduled.isEmpty())
        assertTrue(actions.isEmpty())
    }

    @Test fun playPauseDoubleDeliversOnlyOneNativeTap() {
        val s = QuadrantGestureHook.Session(pager, QuadrantSettings(true, "NP".repeat(4)), { cell }, { true })
        assertTrue(tap(s, 100, 90f))
        assertTrue(native.isEmpty())
        assertTrue(tap(s, 220, 90f))
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), native)
        assertEquals(listOf(220L, 255L), times)
    }

    @Test fun nativeDoubleWithCustomHoldRetainsInputSourceAndTiming() {
        val s = QuadrantGestureHook.Session(pager, QuadrantSettings(true, "CN".repeat(4)), { cell }, { true })
        assertTrue(tap(s, 100, 90f))
        assertTrue(tap(s, 210, 91f))
        assertEquals(listOf(100L, 135L, 210L, 245L), times)
        assertEquals(List(4) { InputDevice.SOURCE_TOUCHSCREEN }, sources)
    }

    @Test fun commentDoubleDispatchesVerifiedOpenAction() {
        val s = QuadrantGestureHook.Session(
            pager, QuadrantSettings(true, "NO" + "NN".repeat(3)), { cell }, { true },
            { actions.add(it) }, { true })
        assertTrue(tap(s, 100, 90f))
        assertTrue(tap(s, 210, 91f))
        assertEquals(listOf('O'), actions)
        assertTrue(native.isEmpty())
    }
}
