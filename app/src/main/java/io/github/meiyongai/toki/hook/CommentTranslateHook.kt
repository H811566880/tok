package io.github.meiyongai.toki.hook

import android.content.Context
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient

/** 按 Toki 1.0.14 原版 DEX 恢复的评论翻译门控。 */
object CommentTranslateHook {
    private const val TAG = "TokiCommentTrans"
    const val KEY_COMMENT_TRANSLATE_ENABLED = "comment_translate_enabled"

    // 原版 Lh5;->o：刷新时更新；三个拦截器仍直接读取 ConfigClient。
    private var isEnabled: Boolean = false

    fun refreshConfig(context: Context) {
        isEnabled = ConfigClient.getBoolean(context, KEY_COMMENT_TRANSLATE_ENABLED)
        Log.i(TAG, "评论区一键翻译功能配置同步: isEnabled=$isEnabled")
    }

    fun init(module: XposedModule, classLoader: ClassLoader) {
        val gatingClass = HostSymbols.resolve(classLoader, HostSymbol.COMMENT_TRANSLATION)
        if (HostSymbols.is4833(HostSymbols.planIdentity())) {
            // Same three native availability gates as the production 48.2.x hook.
            // Do not force 06ww.LIZLLL or manufacture a separate translation state:
            // the official buttons must keep their TRUE/FALSE write/state-flow path.
            fun force(method: java.lang.reflect.Method) {
                check(java.lang.reflect.Modifier.isStatic(method.modifiers) &&
                    method.returnType == Boolean::class.javaPrimitiveType)
                method.isAccessible = true
                module.trackHook("CommentTranslateHook", method).intercept { chain ->
                    if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                    else chain.proceed()
                }
            }
            force(gatingClass.getDeclaredMethod(
                HostSymbols.member(HostSymbol.COMMENT_TRANSLATION, "button")))
            force(gatingClass.getDeclaredMethod(
                HostSymbols.member(HostSymbol.COMMENT_TRANSLATION, "translation"),
                Boolean::class.javaPrimitiveType))
            force(gatingClass.getDeclaredMethod(
                HostSymbols.member(HostSymbol.COMMENT_TRANSLATION, "preload")))
            // Root experiment used by the 48.3.3 text/preload path. Keep per-comment
            // language, safety and per-aweme state predicates untouched.
            force(HostClassNames.load(classLoader, "LX/0B0H;").getDeclaredMethod("LIZ"))
            Log.i(TAG, "评论区官方原生一键翻译门控挂载完成")
            return
        }

        val buttonGate = gatingClass.getDeclaredMethod("LIZJ")
        module.trackHook("CommentTranslateHook", buttonGate).intercept { chain ->
            if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
            else chain.proceed()
        }

        val translationGate = gatingClass.getDeclaredMethod("LIZ", Boolean::class.javaPrimitiveType)
        module.trackHook("CommentTranslateHook", translationGate).intercept { chain ->
            if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
            else chain.proceed()
        }

        val preloadGate = gatingClass.getDeclaredMethod("LIZIZ")
        module.trackHook("CommentTranslateHook", preloadGate).intercept { chain ->
            if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
            else chain.proceed()
        }

        Log.i(TAG, "评论区官方原生一键翻译门控挂载完成")
    }
}
