package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class VideoFillGeometryTest {
    @Test fun immersiveVideoExtendsIntoBottomNavigationInsetButNotPastRoot() {
        assertEquals(2800, VideoFillGeometry.includeBottomInset(2736, 2736, 2800, 64))
        assertEquals(2800, VideoFillGeometry.includeBottomInset(2736, 2736, 2800, 96))
        assertEquals(2736, VideoFillGeometry.includeBottomInset(2736, 2800, 2800, 64))
        assertEquals(2736, VideoFillGeometry.includeBottomInset(2736, 2736, 2800, 0))
    }

    @Test fun immersiveUsesMinimumCoverOnEitherAxis() {
        for ((vw, vh, w, h) in listOf(listOf(1080, 1920, 1272, 2800), listOf(1080, 2400, 1080, 1920),
            listOf(1920, 1080, 1080, 2356), listOf(720, 1280, 1080, 1920), listOf(1080, 1920, 2356, 1080))) {
            val size = checkNotNull(VideoFillGeometry.calculate(vw, vh, w, h, fill = true))
            assertTrue(size.width >= w && size.height >= h)
            assertTrue(size.width == w || size.height == h)
            val scale = maxOf(w.toDouble() / vw, h.toDouble() / vh)
            assertEquals(vw * scale, size.width.toDouble(), 0.5)
            assertEquals(vh * scale, size.height.toDouble(), 0.5)
        }
    }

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
