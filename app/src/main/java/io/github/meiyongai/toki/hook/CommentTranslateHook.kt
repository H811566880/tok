package io.github.meiyongai.toki.hook

import android.content.Context
import android.util.Log
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.libxposed.api.XposedModule

/**
 * 评论区一键翻译功能 Hook 处理器。
 *
 * 通过挂载 TikTok 官方评论区原生批量自动翻译的总门控类（46.8.3 中为 [X.08Ut]），
 * 激活官方原生评论区一键翻译功能。
 *
 * 激活后，官方架构将自闭环完成以下完整生命周期：
 * 1. 在评论区操作栏（CommentPageActionBarAssem）中自动呈现官方原生的文A翻译切换图标，
 *    并由官方状态流（TranslationToggleVM 与 Keva）管理点击事件与选中状态；
 * 2. 触发列表组件（CommentPowerListAssem）向官方服务端批量并发拉取当前所有一级评论
 *    与二级折叠回复的高质量译文并存入中央缓存；
 * 3. 驱动全量评论单元格状态机（OverallCommentTranslationStateMachine）响应式渲染译文，
 *    并在用户再次点击按钮时全自动还原为原文；
 * 4. 用户在滑动过程中滑出的新评论以及展开的折叠楼中楼，自动由官方预加载链路（CommentPreload）
 *    执行预拉取并直接展示译文。
 *
 * Args:
 *     无构造参数，该对象为全局单例。
 *
 * Returns:
 *     Unit: 无返回值。
 *
 * Callers:
 *     - `io.github.meiyongai.toki.hook.TokiModule.onPackageLoaded`: 宿主目标包加载就绪后初始化挂载。
 *     - `io.github.meiyongai.toki.hook.TokiModule.hookApplication`: 目标应用初始化时同步开关配置。
 */
object CommentTranslateHook {

    private const val TAG = "TokiCommentTrans"

    /** 评论区一键翻译功能开关配置项键名 */
    const val KEY_COMMENT_TRANSLATE_ENABLED = "comment_translate_enabled"

    @Volatile
    private var isEnabled: Boolean = false

    /**
     * 同步持久化存储中的评论区一键翻译功能配置开关。
     *
     * 从 ContentProvider 读取最新配置并更新内存中的 [isEnabled] 状态。
     *
     * Args:
     *     context (Context): 宿主目标应用上下文对象。
     *
     * Returns:
     *     Unit: 无返回值。
     *
     * Callers:
     *     - `io.github.meiyongai.toki.hook.TokiModule.hookApplication`: 应用启动阶段同步配置。
     */
    fun refreshConfig(context: Context) {
        isEnabled = ConfigClient.getBoolean(context, KEY_COMMENT_TRANSLATE_ENABLED)
        Log.i(TAG, "评论区一键翻译功能配置同步: isEnabled=$isEnabled")
    }

    /**
     * 初始化挂载评论区官方翻译门控拦截。
     *
     * 解析官方门控类 [X.08Ut]，拦截其控制操作栏翻译按钮展示的 [LIZJ] 方法以及控制
     * 自动批量翻译协程启动的 [LIZ] 与 [LIZIZ] 方法，使其在功能开关启用时直接返回 true。
     *
     * Args:
     *     module (XposedModule): LSPosed 模块上下文实例。
     *     classLoader (ClassLoader): 宿主目标应用的核心类加载器。
     *
     * Returns:
     *     Unit: 无返回值。
     *
     * Callers:
     *     - `io.github.meiyongai.toki.hook.TokiModule.onPackageLoaded`: 宿主主包加载完成后调用。
     */
    fun init(module: XposedModule, classLoader: ClassLoader) {
        val gatingClass = HostSymbols.resolve(classLoader, HostSymbol.COMMENT_TRANSLATION)
        val method = gatingClass.getDeclaredMethod(
            HostSymbols.member(HostSymbol.COMMENT_TRANSLATION, "gate"),
            classLoader.loadClass("com.ss.android.ugc.aweme.comment.model.Comment")
        ).apply {
            check(returnType == Boolean::class.javaPrimitiveType && !java.lang.reflect.Modifier.isStatic(modifiers)) {
                "评论可翻译判断签名不符合宿主契约"
            }
            isAccessible = true
        }
        module.trackHook("CommentTranslateHook", method).intercept { chain ->
            val result = chain.proceed() as Boolean
            if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED) && chain.args.firstOrNull() != null) true else result
        }
        Log.i(TAG, "评论区原生翻译触发门控挂载完成：${method.name}${method.parameterTypes.contentToString()}")
    }
}
