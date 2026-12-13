package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class VideoFillGeometryTest {
    /** 无参数。验证常见竖屏完整显示。返回 Unit。Callers: JUnit。 */
    @Test fun portraitFitsTallViewportWithoutStretching() {
        val value = checkNotNull(VideoFillGeometry.calculate(1080, 1920, 1080, 2356))
        assertEquals(VideoFillGeometry.Size(1080, 1920, false), value)
        assertEquals(VideoFillGeometry.Size(900, 1800, true),
            VideoFillGeometry.calculate(1080, 2160, 1080, 1800))
    }
    /** 无参数。验证横屏、方形、过长视频和旋转后视口不被裁切。返回 Unit。Callers: JUnit。 */
    @Test fun unsuitableRatiosRemainComplete() {
        for ((vw, vh, w, h) in listOf(listOf(1920, 1080, 1080, 2356), listOf(1000, 1000, 1080, 2356),
            listOf(100, 1000, 1080, 2356), listOf(1080, 1920, 2356, 1080))) {
            val value = checkNotNull(VideoFillGeometry.calculate(vw, vh, w, h))
            assertTrue(value.width <= w && value.height <= h)
        }
    }
    /** 无参数。验证边界、未测量及大尺寸计算。返回 Unit。Callers: JUnit。 */
    @Test fun measurementBoundaries() {
        assertEquals(VideoFillGeometry.Size(9, 12, false), VideoFillGeometry.calculate(9, 12, 9, 16))
        assertNull(VideoFillGeometry.calculate(0, 1920, 1080, 2356))
        assertNull(VideoFillGeometry.calculate(1080, 1920, -1, 2356))
        assertTrue(checkNotNull(VideoFillGeometry.calculate(Int.MAX_VALUE - 1, Int.MAX_VALUE, 1080, 2356)).width <= 1080)
    }
}
