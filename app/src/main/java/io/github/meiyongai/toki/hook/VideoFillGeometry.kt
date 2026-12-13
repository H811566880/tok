package io.github.meiyongai.toki.hook

import kotlin.math.min
import kotlin.math.roundToInt

/** 按实际视口等比完整显示视频，不以固定视频分辨率判断。 */
internal object VideoFillGeometry {
    /** 渲染尺寸与缩放依据；中心位置由宿主居中容器承担。 */
    data class Size(val width: Int, val height: Int, val fitHeight: Boolean)

    /**
     * 居中和沉浸模式均以先触及视口边界的一轴为准。
     * @param videoWidth 视频原始宽度。
     * @param videoHeight 视频原始高度。
     * @param width 视口宽度。
     * @param height 视口高度。
     * @return 等比例显示尺寸；未测量或无效尺寸返回 null，不改变宿主结果。
     * Callers: SmartVideoLayout.replace；VideoFillGeometryTest。
     */
    fun calculate(videoWidth: Int, videoHeight: Int, width: Int, height: Int): Size? {
        if (minOf(videoWidth, videoHeight, width, height) <= 0) return null
        val x = width.toDouble() / videoWidth
        val y = height.toDouble() / videoHeight
        val scale = min(x, y)
        return Size((videoWidth * scale).roundToInt().coerceIn(1, width),
            (videoHeight * scale).roundToInt().coerceIn(1, height), y <= x)
    }
}
