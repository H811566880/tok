package io.github.meiyongai.toki.hook

import kotlin.math.roundToInt

/** 按实际视口等比显示视频，不以固定视频分辨率判断。 */
internal object VideoFillGeometry {
    /** 渲染尺寸与缩放依据；中心位置由宿主居中容器承担。 */
    data class Size(val width: Int, val height: Int, val fitHeight: Boolean)

    /** Add only the navigation inset that lies outside the measured video cell. */
    fun includeBottomInset(height: Int, viewBottom: Int, rootBottom: Int, navigationInset: Int): Int =
        height + minOf(navigationInset.coerceAtLeast(0), (rootBottom - viewBottom).coerceAtLeast(0))

    /**
     * 居中以先触边的一轴为准，沉浸以最后触边的一轴为准，避免额外放大。
     * @param fill 是否以最小等比缩放铺满视口。
     * @param videoWidth 视频原始宽度。
     * @param videoHeight 视频原始高度。
     * @param width 视口宽度。
     * @param height 视口高度。
     * @return 等比例显示尺寸；未测量或无效尺寸返回 null，不改变宿主结果。
     * Callers: SmartVideoLayout.replace；VideoFillGeometryTest。
     */
    fun calculate(videoWidth: Int, videoHeight: Int, width: Int, height: Int, fill: Boolean = false): Size? {
        if (minOf(videoWidth, videoHeight, width, height) <= 0) return null
        val x = width.toDouble() / videoWidth
        val y = height.toDouble() / videoHeight
        val fitHeight = if (fill) y >= x else y <= x
        val other = if (fitHeight) videoWidth * y else videoHeight * x
        if (other > Int.MAX_VALUE) return null
        val pixels = other.roundToInt().coerceAtLeast(1)
        return if (fitHeight) Size(pixels, height, true) else Size(width, pixels, false)
    }
}
