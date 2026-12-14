package io.github.meiyongai.toki.hook

import android.app.Application
import io.github.libxposed.api.XposedModule
import java.util.Properties
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 缺失的符号必须在注册前报告，不能潜伏到全局 View.setAlpha 回调中。 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
class ProgressBarRegistrationTest {
    class Seek(context: android.content.Context) : android.view.View(context) {
        /** @param mode 显示模式。@return Unit。Callers: 反射契约测试。 */
        fun renamedApply(mode: Int) {}
    }
    class Mask(context: android.content.Context) : android.view.View(context) {
        /** @param canvas 绘制画布。@return Unit。Callers: Android、反射契约测试。 */
        override fun onDraw(canvas: android.graphics.Canvas) {}
    }
    interface Panel
    class Controller {
        @JvmField var renamedPanel: Panel? = null
        @JvmField var renamedView: Seek? = null
        @JvmField var renamedDuration: android.view.ViewGroup? = null
        /** @param show 请求显隐。@return 模式。Callers: 反射契约测试。 */
        fun renamedDecision(show: Boolean): Int = 0
    }
    class AmbiguousController {
        @JvmField var first: Seek? = null
        @JvmField var second: Seek? = null
    }
    class MissingController

    /** 控件字段和方法改名仍按实际类型关联解析。无参数，无返回。Callers: JUnit。 */
    @Test fun renamedMembersResolveThroughViewRelationship() {
        val contract = ProgressBarHook.ViewContract(Seek::class.java, Controller::class.java, Mask::class.java,
            "renamedDecision", "renamedApply", Panel::class.java)
        assertEquals("renamedPanel", contract.panel.name)
        assertEquals("renamedView", contract.field.name)
        assertEquals("renamedDuration", contract.duration.name)
        assertEquals("renamedDecision", contract.decide.name)
        assertEquals("renamedApply", contract.apply.name)
    }

    /** 缺失或重复控件字段及不存在的方法不能留下部分契约。无参数，无返回。Callers: JUnit。 */
    @Test fun incompleteAndAmbiguousViewRelationshipsAreRejected() {
        for (type in listOf(MissingController::class.java, AmbiguousController::class.java)) {
            assertThrows(RuntimeException::class.java) {
                ProgressBarHook.ViewContract(Seek::class.java, type, Mask::class.java, "renamedDecision", "renamedApply", Panel::class.java)
            }
        }
        assertThrows(NoSuchMethodException::class.java) {
            ProgressBarHook.ViewContract(Seek::class.java, Controller::class.java, Mask::class.java, "missing", "renamedApply", Panel::class.java)
        }
    }

    /** 净屏的保留开关只影响播放态，暂停和拖拽不被改写。无参数，无返回。Callers: JUnit。 */
    @Test fun cleanModePreservesPauseAndDragStates() {
        for (keep in listOf(false, true)) {
            for (mode in listOf(0, 4)) assertEquals(if (keep) 0 else 4, ProgressBarHook.cleanMode(mode, keep))
            for (mode in listOf(1, 2, 100, 101)) assertEquals(mode, ProgressBarHook.cleanMode(mode, keep))
        }
    }

    @Test fun exitingCleanRestoresTheTrackOncePerToggle() {
        val state = ProgressBarHook.SeekMode()
        val writes = mutableListOf<Int>()
        state.request(0, false, false)
        repeat(2) {
            state.sync(true, false) {
                assertTrue(state.applying)
                writes.add(it)
            }
            assertEquals(0, state.mode)
            state.sync(false, false) { writes.add(it) }
            state.sync(false, false) { fail("duplicate restore") }
        }
        assertEquals(listOf(4, 0, 4, 0), writes)
    }

    @Test fun cleanOverridesRespectLatestHostRequest() {
        val state = ProgressBarHook.SeekMode()
        assertEquals(0, state.request(4, true, true))
        state.sync(false, true) { assertEquals(4, it) }
        assertEquals(4, state.request(0, true, false))
        state.sync(false, false) { assertEquals(0, it) }
        for (mode in listOf(1, 2, 3, 4, 100, 101)) {
            state.request(0, true, false)
            assertEquals(mode, state.request(mode, true, false))
            state.sync(false, false) { fail("stale playback mode") }
        }
    }

    @Test fun transparentTrackKeepsNativeTouchAndRestoresAfterDragAndRebind() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val bar = android.widget.SeekBar(context)
        val next = android.widget.SeekBar(context)
        val track = TrackOpacity()
        assertEquals(1f, track.apply(bar, 0, false), 0f)
        assertEquals(0f, bar.alpha, 0f)
        assertEquals(android.view.View.VISIBLE, bar.visibility)
        assertTrue(bar.isEnabled)
        track.apply(bar, 0, true)
        assertEquals(1f, bar.alpha, 0f)
        track.apply(bar, 0, false)
        assertEquals(0f, bar.alpha, 0f)
        next.alpha = 0.8f
        repeat(5) { track.apply(next, 50, false) }
        assertEquals(1f, bar.alpha, 0f)
        assertEquals(0.4f, next.alpha, 0.001f)
        track.restore()
        assertEquals(0.8f, next.alpha, 0.001f)
        track.apply(next, 50, false)
        next.alpha = 0f
        track.restore()
        assertEquals(0f, next.alpha, 0f)
    }

    @Test fun missingSeekBarIsRejectedBeforeAccessingAnyHostMethods() {
        val field = HostSymbols::class.java.getDeclaredField("resolved").apply { isAccessible = true }
        val previous = field.get(null)
        field.set(null, Properties().apply {
            setProperty("DARK_LAYER", "android.view.View|test")
            setProperty("error.SEEK_BAR", "候选数量=0")
        })
        try {
            val failure = assertThrows(IllegalStateException::class.java) {
                ProgressBarHook.init(object : XposedModule() {}, javaClass.classLoader!!)
            }
            assertTrue(failure.message.orEmpty().contains("SEEK_BAR"))
        } finally {
            field.set(null, previous)
        }
    }
}
