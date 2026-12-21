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
            // 07DN is only the availability gate. Forcing 06ww.LIZLLL() permanently ON
            // leaves TikTok's own toggle unable to show originals again, so the host
            // preference must keep tracking its real state.
            val preference = HostClassNames.load(classLoader, "LX/06ww;").getDeclaredMethod("LIZLLL").apply {
                check(java.lang.reflect.Modifier.isStatic(modifiers) &&
                    returnType == Boolean::class.javaPrimitiveType)
                isAccessible = true
            }
            module.trackHook("CommentTranslateHook", preference).intercept { chain ->
                if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                else chain.proceed()
            }
            // LJJLIIIJILLIZJL(String) is a per-aweme state/cache query, not
            // an enable switch. Leave it and all language/emoji/safety predicates untouched.
            val entry = HostClassNames.load(classLoader, "LX/0L3n;")
            module.trackHook("CommentTranslateHook", entry.getDeclaredMethod("LJII",
                classLoader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")).apply {
                isAccessible = true
            }).intercept { chain ->
                if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                else chain.proceed()
            }
            val experiment = HostClassNames.load(classLoader, "LX/0B0H;")
            // LIZ is the root experiment shared by text translation and preload.
            // LIZIZ and 0L3n.LJIILIIL derive from it; do not force those combined
            // predicates independently or bypass their remaining host conditions.
            module.trackHook("CommentTranslateHook", experiment.getDeclaredMethod("LIZ").apply {
                isAccessible = true
            }).intercept { chain ->
                if (ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) true
                else chain.proceed()
            }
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
