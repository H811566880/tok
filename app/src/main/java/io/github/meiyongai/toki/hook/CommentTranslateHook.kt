package io.github.meiyongai.toki.hook

import android.content.Context
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.reflect.Modifier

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

        if (HostSymbols.is4833(HostSymbols.planIdentity())) {
            // The comment list pre-translates a loaded page only while the newer
            // per-comment flow is disabled: if (!LX/0B0H.LIZIZ() && LX/07DN.LIZIZ()).
            // Report the older flow so the official list preload runs and the
            // per-comment translate buttons disappear; the three native
            // availability gates above stay forced.
            val perCommentFlow = HostClassNames.load(classLoader, "LX/0B0H;").getDeclaredMethod("LIZIZ")
            check(Modifier.isStatic(perCommentFlow.modifiers) &&
                perCommentFlow.returnType == Boolean::class.javaPrimitiveType)
            perCommentFlow.isAccessible = true
            module.trackHook("CommentTranslateHook", perCommentFlow).intercept { chain ->
                if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) false
                else chain.proceed()
            }
        }
        Log.i(TAG, "评论区官方原生一键翻译门控挂载完成")
    }
}
