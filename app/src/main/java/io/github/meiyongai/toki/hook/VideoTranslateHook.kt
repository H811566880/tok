package io.github.meiyongai.toki.hook

import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.reflect.Modifier

/** 按 Toki 1.0.14 原版 installHost 分支恢复的字幕翻译 Hook。 */
object VideoTranslateHook {
    const val KEY_VIDEO_TRANSLATE_ENABLED = "video_translate_enabled"

    fun init(module: XposedModule, classLoader: ClassLoader) {
        val reverseClass = HostSymbols.resolve(classLoader, HostSymbol.TRANSLATION_REVERSE)
        val blockedGate = reverseClass.getDeclaredMethod(
            HostSymbols.member(HostSymbol.TRANSLATION_REVERSE, "blocked")
        ).apply {
            check(Modifier.isStatic(modifiers) && returnType == Boolean::class.javaPrimitiveType)
            isAccessible = true
        }
        module.trackHook("VideoTranslateHook", blockedGate).intercept { chain ->
            val blocked = chain.proceed() as Boolean
            blocked && !ConfigClient.getBoolean(KEY_VIDEO_TRANSLATE_ENABLED)
        }

        val captionClass = HostSymbols.resolve(classLoader, HostSymbol.CAPTION_CONSUMER)
        val captionGate = captionClass.declaredMethods.single {
            Modifier.isStatic(it.modifiers) && it.parameterCount == 0 &&
                it.returnType == Boolean::class.javaPrimitiveType
        }.apply { isAccessible = true }
        module.trackHook("VideoTranslateHook", captionGate).intercept { chain ->
            if (ConfigClient.getBoolean(KEY_VIDEO_TRANSLATE_ENABLED)) true
            else chain.proceed()
        }

        val menuAcl = HostSymbols.resolve(classLoader, HostSymbol.MENU_CAPTION_ACL)
            .getDeclaredMethod(
                HostSymbols.member(HostSymbol.MENU_CAPTION_ACL, "resolve"),
                String::class.java,
                String::class.java,
                classLoader.loadClass("com.ss.android.ugc.aweme.feed.model.AwemeACLShare")
            )
        module.trackHook("VideoTranslateHook", menuAcl).intercept { chain ->
            if (ConfigClient.getBoolean(KEY_VIDEO_TRANSLATE_ENABLED) &&
                chain.args[0] == "captions" && chain.args[1] == "long_press") null
            else chain.proceed()
        }
    }
}
