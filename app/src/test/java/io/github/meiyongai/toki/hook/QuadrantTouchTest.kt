package io.github.meiyongai.toki.hook

import android.view.MotionEvent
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
    private val pager = object : FrameLayout(RuntimeEnvironment.getApplication()) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean = native.add(event.actionMasked)
    }.apply { layout(0, 0, 600, 900) }
    private val actions = mutableListOf<Char>()
    private var cell = Any()
    private fun session(n: Int) = QuadrantGestureHook.Session(pager,
        QuadrantSettings(true, "NM" + "NN".repeat(n * n - 1)), { cell }, { true }, { actions.add(it) })
    private fun tap(s: QuadrantGestureHook.Session, time: Long, x: Float): Boolean {
        fun event(action: Int, delta: Long): Boolean {
            val e = MotionEvent.obtain(time, time + delta, action, x, 100f, 0)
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
}
