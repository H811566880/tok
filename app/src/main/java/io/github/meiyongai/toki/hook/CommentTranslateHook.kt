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
            // 07DN is an availability gate, not the toggle state. Keep it enabled so
            // TikTok installs its own action-bar buttons, then initialize translation
            // through the same service write used by those buttons. Never force the
            // preference to true: LJLJJLL(false) must restore original comments.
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
            val experiment = HostClassNames.load(classLoader, "LX/0B0H;")
            force(experiment.getDeclaredMethod("LIZ"))

            val service = HostClassNames.load(classLoader, "LX/06yv;")
            val provider = service.getDeclaredMethod("LIZ").apply {
                check(java.lang.reflect.Modifier.isStatic(modifiers))
                isAccessible = true
            }
            val enable = provider.returnType.getMethod("LJLJJLL",
                java.lang.Boolean::class.java,
                HostClassNames.load(classLoader, "LX/0vO4;"))
            val vm = classLoader.loadClass(
                "com.ss.android.ugc.aweme.comment.translation.TranslationCommentAssemVM")
            val aweme = classLoader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
            val initialized = java.util.WeakHashMap<Any, Unit>()
            fun initialize(owner: Any, model: Any?) {
                if (model == null || !aweme.isInstance(model) ||
                    !ConfigClient.getBoolean(KEY_COMMENT_TRANSLATE_ENABLED)) return
                // Once per comment-page VM, not once per read: later native TRUE/FALSE
                // writes and the state flow remain entirely under the user's control.
                if (initialized.put(owner, Unit) != null) return
                runCatching {
                    enable.invoke(provider.invoke(null), true, null)
                    Log.i(TAG, "评论区自动翻译已通过原生状态写入初始化")
                }.onFailure {
                    initialized.remove(owner)
                    Log.w(TAG, "评论区自动翻译初始化失败: ${it.javaClass.simpleName}")
                }
            }
            vm.getDeclaredMethod("Nb3", aweme).apply { isAccessible = true }.also { bind ->
                module.trackHook("CommentTranslateHook", bind).intercept { chain ->
                    val result = chain.proceed()
                    chain.thisObject?.let { initialize(it, chain.args.firstOrNull()) }
                    result
                }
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
