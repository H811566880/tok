package io.github.meiyongai.toki.hook

import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class SmartVideoLayoutTest {
    @Test fun centerKeepsBothEdgesAndImmersiveJustCoversMeasuredBounds() {
        val layout = SmartVideoLayout(Feed::class.java, Result::class.java, Multi::class.java)
        val viewport = View(org.robolectric.RuntimeEnvironment.getApplication()).apply { layout(0, 0, 1080, 2378) }
        val op = Multi(0, 0, 0f, 0f, 2800f, 1272f, Scale.CROP, Align.HEIGHT, 0f,
            Params(1080, 1920, 1272, 2800), null)
        val input = Result(1575, 2800, 10f, 20f, op)
        for (item in listOf(input, input.copy(resultOperator = null))) {
            val out = layout.replace(item, viewport) as Result
            assertEquals(1080, out.width)
            assertEquals(1920, out.height)
            assertEquals(0f, out.translateX)
            assertEquals(0f, out.translateY)
            val shouldFill = ImmersiveFullScreenHook.shouldFillVideo("center", hideNavigationBar = true)
            val filled = layout.replace(item, viewport, fill = shouldFill) as Result
            assertEquals(1338, filled.width)
            assertEquals(2378, filled.height)
            if (item.resultOperator != null) {
                val adjusted = filled.resultOperator as Multi
                assertEquals(Scale.CROP, adjusted.adaptionScaleType)
                assertEquals(Align.HEIGHT, adjusted.alignType)
                assertEquals(1080f, adjusted.adjustContainerWidth)
                assertEquals(2378f, adjusted.adjustContainerHeight)
            }
            if (item.resultOperator != null) assertEquals(Scale.FIT, (out.resultOperator as Multi).adaptionScaleType)
        }
    }

    enum class Align { WIDTH, HEIGHT, MATCH_PARENT }
    enum class Scale { FIT, CROP }
    interface Operator
    data class Params(val videoWidth: Int, val videoHeight: Int, val containerWidth: Int, val containerHeight: Int)
    data class Multi(val topType: Int, val bottomType: Int, val topHeight: Float, val bottomHeight: Float,
        val adjustContainerHeight: Float, val adjustContainerWidth: Float, val adaptionScaleType: Scale,
        val alignType: Align, val areaDiff: Float, val videoAdaptionParams: Params, val ocrEffective: Boolean?) : Operator
    data class Result(val width: Int, val height: Int, val translateX: Float?, val translateY: Float?, val resultOperator: Operator?)
    open class Base {
        var containerView: View? = null
        /** 宿主提交契约测试替身。@param result 布局结果。@param reason 原因。@return Unit。Callers: Feed。 */
        open fun submit(result: Result?, reason: String) = Unit
    }
    class Feed : Base() {
        /** 宿主覆盖方法测试替身。@param result 布局结果。@param reason 原因。@return Unit。Callers: 反射契约验证。 */
        override fun submit(result: Result?, reason: String) = Unit
    }
    /** 无参数。验证 MATCH_PARENT 分支转换、参数保留及原对象不被修改。返回 Unit。Callers: JUnit。 */
    @Test fun replacesPortraitGeometryWithoutMutatingCachedResult() {
        val contract = SmartVideoLayout(Feed::class.java, Result::class.java, Multi::class.java)
        val params = Params(1080, 1920, 1080, 2356)
        val op = Multi(1, 2, 100f, 200f, 2056f, 1080f, Scale.FIT, Align.MATCH_PARENT, 0.3f, params, true)
        val original = Result(1080, 1920, 10f, 20f, op)
        val changed = contract.replace(original) as Result
        assertEquals(1920, changed.height)
        assertEquals(1080, changed.width)
        assertEquals(0f, changed.translateY)
        val adjusted = changed.resultOperator as Multi
        assertEquals(Align.WIDTH, adjusted.alignType)
        assertEquals(Scale.FIT, adjusted.adaptionScaleType)
        assertSame(params, adjusted.videoAdaptionParams)
        assertEquals(true, adjusted.ocrEffective)
        assertEquals(20f, original.translateY)
        assertEquals(Align.MATCH_PARENT, op.alignType)
    }
    /** 空 operator 的 Follow/For You 视频按实际 cell 视口回退，未测量则保留原布局。 */
    @Test fun nullOperatorUsesMeasuredCellViewport() {
        val contract = SmartVideoLayout(Feed::class.java, Result::class.java, Multi::class.java)
        val owner = Feed()
        val viewport = View(org.robolectric.RuntimeEnvironment.getApplication()).apply { layout(0, 0, 1272, 2800) }
        owner.containerView = viewport
        assertSame(viewport, contract.viewport(owner))

        val original = Result(720, 1280, null, null, null)
        val changed = contract.replace(original, contract.viewport(owner)) as Result
        assertNotSame(original, changed)
        assertEquals(1272, changed.width)
        assertEquals(2261, changed.height)
        assertNull(changed.resultOperator)
        assertTrue(contract.lastGeometry.contains("operator=null video=720x1280 viewport=1272x2800"))

        val unmeasured = View(org.robolectric.RuntimeEnvironment.getApplication())
        owner.containerView = unmeasured
        assertSame(original, contract.replace(original, contract.viewport(owner)))
    }

    /** 无参数。验证横屏完整显示、未测量和不支持的策略保留。返回 Unit。Callers: JUnit。 */
    @Test fun landscapeIsContainedAndOtherStrategiesStayUntouched() {
        val contract = SmartVideoLayout(Feed::class.java, Result::class.java, Multi::class.java)
        val op = Multi(0, 0, 0f, 0f, 2356f, 1080f, Scale.CROP, Align.MATCH_PARENT, 0f,
            Params(1920, 1080, 1080, 2356), null)
        val changed = contract.replace(Result(1920, 1080, null, null, op)) as Result
        assertEquals(1080, changed.width)
        assertEquals(608, changed.height)
        assertEquals(Scale.FIT, (changed.resultOperator as Multi).adaptionScaleType)
        val special = Result(1, 1, null, null, object : Operator {})
        assertSame(special, contract.replace(special))
        assertTrue(contract.lastGeometry.contains("operator=${special.resultOperator!!.javaClass.name}"))
        val unmeasured = Result(1, 1, null, null, op.copy(videoAdaptionParams = Params(0, 0, 1080, 2356)))
        assertSame(unmeasured, contract.replace(unmeasured))
        assertNull(contract.replace(null))
    }
}
