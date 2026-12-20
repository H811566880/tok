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
            val preference = gatingClass.getDeclaredMethod(
                HostSymbols.member(HostSymbol.COMMENT_TRANSLATION, "preference")
            ).apply {
                check(java.lang.reflect.Modifier.isStatic(modifiers) &&
                    returnType == Boolean::class.javaPrimitiveType)
                isAccessible = true
            }
            module.trackHook("CommentTranslateHook", preference).intercept { chain ->
                if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                else chain.proceed()
            }
            val perAweme = classLoader.loadClass("com.ss.android.ugc.aweme.service.CaptionKevaServiceImpl")
                .getDeclaredMethod("LJJLIIIJILLIZJL", String::class.java).apply {
                    check(!java.lang.reflect.Modifier.isStatic(modifiers) &&
                        returnType == Boolean::class.javaPrimitiveType)
                    isAccessible = true
                }
            module.trackHook("CommentTranslateHook", perAweme).intercept { chain ->
                if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                else chain.proceed()
            }
            fun declared(owner: Class<*>, name: String, vararg params: Class<*>): java.lang.reflect.Method =
                owner.getDeclaredMethod(name, *params)
            fun force(method: java.lang.reflect.Method) {
                check(java.lang.reflect.Modifier.isStatic(method.modifiers) &&
                    method.returnType == Boolean::class.javaPrimitiveType)
                method.isAccessible = true
                module.trackHook("CommentTranslateHook", method).intercept { chain ->
                    if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                    else chain.proceed()
                }
            }
            val entry = classLoader.loadClass("LX.0L3n")
            force(declared(entry, "LJII",
                classLoader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")))
            force(declared(classLoader.loadClass("LX.0B0H"), "LIZIZ"))
            force(declared(entry, "LJIILIIL"))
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
