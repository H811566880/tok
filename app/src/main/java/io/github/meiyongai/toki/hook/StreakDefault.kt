package io.github.meiyongai.toki.hook

/** 48.2.3 自带的 Nudge 贴纸。收藏仓库不可用时仍能从 APK 的默认配置构造。 */
internal class StreakDefault(val loader: ClassLoader) {
    // 宿主 DEX 类名可用数字开头，Lint 直接按 Java 类型解析会崩溃。
    private fun hostClass(name: String): Class<*> = loader.loadClass(name)

    fun sticker(): Any? = runCatching {
        val prefix = "com.ss.android.ugc.aweme.im.common."
        val config = loader.loadClass(prefix + "experiment.TTDmNudgeConfigNudgeSticker")
        val nudge = config.getConstructor().newInstance()
        fun value(name: String) = config.getDeclaredField(name).apply { isAccessible = true }.get(nudge)
        val id = value("id") as Long
        val width = value("width") as Int
        val height = value("height") as Int
        require(id > 0 && width > 0 && height > 0)

        // 与宿主 X.0MdL 的 Nudge 初始化和 X.0Mti 的贴纸包图片转换共用同一套方法。
        val urlFactory = hostClass("X.0MZO").getDeclaredMethod(
            "LIZ", Integer.TYPE, Integer.TYPE, String::class.java
        ).apply { isAccessible = true }
        val imageFactory = hostClass("X.0Mti").getDeclaredMethod(
            "LJ", loader.loadClass("com.ss.android.ugc.aweme.base.model.UrlModel")
        ).apply { isAccessible = true }
        fun image(key: String): Any {
            val url = value(key) as String
            require(url.startsWith("https://"))
            val model = urlFactory.invoke(null, width, height, url)
            return checkNotNull(imageFactory.invoke(null, model))
        }

        val kind = hostClass("X.0FcM")
        val animated = kind.getField("ANIMATED").get(null)
        val type = kind.getMethod("getType").invoke(animated) as Int
        val imageClass = loader.loadClass(prefix + "model.StickerImage")
        val baseClass = loader.loadClass(prefix + "model.StickerBase")
        val base = baseClass.getConstructor(
            Long::class.javaObjectType, imageClass, imageClass, Int::class.javaObjectType,
            Int::class.javaObjectType, String::class.java, String::class.java
        ).newInstance(id, image("animate_url"), image("static_url"), type, null, value("display_name"), null)
        val item = loader.loadClass(prefix + "model.StickerItem").constructors.single {
            it.parameterCount == 24 && it.parameterTypes.first() == baseClass && it.parameterTypes.none { p -> p.isPrimitive }
        }
        val args = arrayOfNulls<Any>(item.parameterCount)
        args[0] = base
        item.newInstance(*args)
    }.getOrNull()
}
