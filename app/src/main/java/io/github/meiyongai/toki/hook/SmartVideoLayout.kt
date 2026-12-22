package io.github.meiyongai.toki.hook

import android.os.Build
import android.view.View
import android.view.WindowInsets
import java.lang.reflect.Modifier

/**
 * 在信息流布局提交入口替换视频尺寸，保留宿主参数和结果类型。
 * @param feed 已验证的信息流适配组件。
 * @param result 视频适配结果类。
 * @param operator 多容器适配结果类型。
 * Callers: ImmersiveFullScreenHook.init；SmartVideoLayoutTest。
 */
internal class SmartVideoLayout(feed: Class<*>, result: Class<*>, private val operator: Class<*>) {
    var lastGeometry: String = "等待视频适配"
        private set
    val apply = feed.declaredMethods.single {
        !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
            it.parameterTypes.contentEquals(arrayOf(result, String::class.java))
    }.apply { isAccessible = true }
    private val getContainerView = runCatching { feed.getMethod("getContainerView") }
        .getOrNull()?.takeIf { it.parameterCount == 0 && View::class.java.isAssignableFrom(it.returnType) &&
            !Modifier.isStatic(it.modifiers) }
    private val getOperator = result.getMethod("getResultOperator")
    private val getWidth = result.getMethod("getWidth")
    private val getHeight = result.getMethod("getHeight")
    private val resultConstructor = result.getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        java.lang.Float::class.java, java.lang.Float::class.java, getOperator.returnType)
    private val getParams = operator.getMethod("getVideoAdaptionParams")
    private val dimensions = listOf("getVideoWidth", "getVideoHeight", "getContainerWidth", "getContainerHeight")
        .map { name -> getParams.returnType.getMethod(name).apply {
            check(returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
        } }
    private val align = operator.getMethod("getAlignType").returnType
    private val scale = operator.getMethod("getAdaptionScaleType").returnType
    private val heightAlign = align.getField("HEIGHT")
    private val widthAlign = align.getField("WIDTH")
    private val cropScale = scale.getField("CROP")
    private val fitScale = scale.getField("FIT")
    private val getters = listOf("getTopType", "getBottomType", "getTopHeight", "getBottomHeight",
        "getAdjustContainerHeight", "getAdjustContainerWidth", "getAdaptionScaleType", "getAlignType",
        "getAreaDiff", "getVideoAdaptionParams", "getOcrEffective").map { operator.getMethod(it) }
    private val operatorConstructor = operator.getConstructor(*getters.map { it.returnType }.toTypedArray())

    init {
        check(getOperator.returnType.isAssignableFrom(operator))
        check(align.isEnum && scale.isEnum)
        for (field in listOf(heightAlign, widthAlign, cropScale, fitScale)) check(Modifier.isStatic(field.modifiers))
        // 验证父类消费同一契约；读取类型信息不初始化宿主枚举或静态对象。
        check(feed.superclass.getDeclaredMethod(apply.name, result, String::class.java).returnType == Void.TYPE)
    }

    /** Read the measured feed-cell viewport from the exact layout owner, if available. */
    fun viewport(owner: Any?): View? = owner?.let { target ->
        runCatching { getContainerView?.invoke(target) as? View }.getOrNull()
    }

    /**
     * 对支持的宿主策略构造居中等比结果；空策略只在 cell 已测量时依据真实视口回退，
     * 其他未知策略、未测量结果继续沿用原对象。
     * @param fill 沉浸时等比铺满，居中时完整显示。
     * @param original 宿主当前计算结果，可以为空。
     * @param viewportView 当前视频 cell 的容器视图。
     * @return 新结果或原对象；不原地修改宿主缓存中的结果。
     * Callers: ImmersiveFullScreenHook 的视频提交拦截；SmartVideoLayoutTest。
     */
    fun replace(original: Any?, viewportView: View? = null, fill: Boolean = false): Any? {
        if (original == null) return null
        val measured = viewportView?.takeIf { it.width > 0 && it.height > 0 }
        val viewportHeight = measured?.let { if (fill) fillViewportHeight(it) else it.height }
        val source = getOperator.invoke(original)
        if (!operator.isInstance(source)) {
            if (source == null && measured != null) {
                val width = getWidth.invoke(original) as Int
                val height = getHeight.invoke(original) as Int
                val size = VideoFillGeometry.calculate(width, height, measured.width, viewportHeight!!, fill)
                if (size != null) {
                    lastGeometry = "operator=null video=${width}x${height} viewport=${measured.width}x${viewportHeight} result=${size.width}x${size.height} fill=$fill"
                    return resultConstructor.newInstance(size.width, size.height, 0f, 0f, null)
                }
            }
            lastGeometry = "宿主特殊适配策略，保留原结果 operator=${source?.javaClass?.name ?: "null"}" +
                if (source == null) " viewport=${viewportView?.width ?: 0}x${viewportView?.height ?: 0}" else ""
            return original
        }
        val params = getParams.invoke(source)
        val d = dimensions.map { it.invoke(params) as Int }
        val width = if (fill) measured?.width ?: d[2] else minOf(d[2], viewportView?.width?.takeIf { it > 0 } ?: d[2])
        val height = if (fill) viewportHeight ?: d[3] else minOf(d[3], viewportView?.height?.takeIf { it > 0 } ?: d[3])
        val size = VideoFillGeometry.calculate(d[0], d[1], width, height, fill) ?: return original
        lastGeometry = "video=${d[0]}x${d[1]} viewport=${width}x${height} result=${size.width}x${size.height} fill=$fill"
        val args = getters.map { it.invoke(source) }.toTypedArray()
        args[2] = 0f
        args[3] = 0f
        args[4] = height.toFloat()
        args[5] = width.toFloat()
        args[6] = (if (fill) cropScale else fitScale).get(null)
        args[7] = (if (size.fitHeight) heightAlign else widthAlign).get(null)
        val adjusted = operatorConstructor.newInstance(*args)
        return resultConstructor.newInstance(size.width, size.height, 0f, 0f, adjusted)
    }

    /**
     * The host keeps a bottom navigation inset so its glass tab bar stays above the gesture area.
     * Extend only the video viewport into the portion of that inset lying below its measured cell.
     */
    private fun fillViewportHeight(view: View): Int {
        val root = view.rootView
        val insets = root.rootWindowInsets ?: view.rootWindowInsets ?: return view.height
        val navigationInset = if (Build.VERSION.SDK_INT >= 30) {
            insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        } else insets.stableInsetBottom
        if (navigationInset <= 0 || root.height <= 0) return view.height
        val viewLocation = IntArray(2)
        val rootLocation = IntArray(2)
        view.getLocationOnScreen(viewLocation)
        root.getLocationOnScreen(rootLocation)
        val viewBottom = viewLocation[1] + view.height
        val rootBottom = rootLocation[1] + root.height
        return VideoFillGeometry.includeBottomInset(view.height, viewBottom, rootBottom, navigationInset)
    }
}
