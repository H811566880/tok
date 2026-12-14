package io.github.meiyongai.toki.hook

import android.os.Looper

/** 48.2.3 当前账号收藏快照。仅从续火工作线程调用，失败交给默认贴纸策略。 */
internal class StreakFavorites(val loader: ClassLoader) {
    private fun type(name: String) = loader.loadClass(name)

    fun read(account: String): Map<String, Any> {
        if (account.isBlank() || account == "0" || Looper.myLooper() == Looper.getMainLooper()) return emptyMap()
        return try {
            snapshot(account)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            emptyMap()
        } catch (_: Exception) {
            emptyMap()
        } catch (_: LinkageError) {
            emptyMap()
        }
    }

    private fun snapshot(account: String): Map<String, Any> {
        val service = type("X.09UP").getMethod("LIZ")
        val uid = type("X.09DI").getMethod("getCurUserId")
        fun current() = uid.invoke(service.invoke(null)) == account
        if (!current()) return emptyMap()
        val provider = type("X.0Jfi").getMethod("LJI")
        val repo = provider.invoke(null) ?: return emptyMap()
        if (!type("X.1AeJ").isInstance(repo)) return emptyMap()
        val base = type("X.1AeT")
        val lock = base.getDeclaredField("LIZJ").apply { isAccessible = true }.get(repo) ?: return emptyMap()
        val owner = base.getMethod("LIZJ")
        val api = type("X.0Jbk")
        // getFavouriteStickersFlow 会初始化仓库账号监听，先取流再核对所有者。
        val flow = api.getMethod("getFavouriteStickersFlow").invoke(repo) ?: return emptyMap()
        val value = type("X.03gQ").getMethod("getValue")
        val success = type("X.0Jfa")
        val data = type("X.0JeO").getMethod("LIZ")
        fun owned() = current() && provider.invoke(null) === repo && synchronized(lock) { owner.invoke(repo) == account }
        if (!owned()) return emptyMap()
        for (attempt in 0..20) {
            val items = synchronized(lock) {
                if (owner.invoke(repo) != account) return emptyMap()
                val state = value.invoke(flow)
                if (success.isInstance(state)) (data.invoke(state) as? List<*>)?.toList() else null
            }
            if (items != null) {
                val result = index(items)
                return if (owned()) result else emptyMap()
            }
            if (attempt == 20 || !owned()) return emptyMap()
            if (attempt == 0) {
                api.getMethod("refreshFavouriteStickers", Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType, String::class.java).invoke(repo, false, false, "toki_streak")
            }
            Thread.sleep(100)
        }
        return emptyMap()
    }

    private fun index(items: List<*>): Map<String, Any> {
        val itemType = type("com.ss.android.ugc.aweme.im.common.model.StickerItem")
        val base = itemType.getDeclaredField("stickerBase").apply { isAccessible = true }
        val id = base.type.getDeclaredField("id").apply { isAccessible = true }
        val stickers = linkedMapOf<String, Any>()
        for (item in items) {
            if (item == null || !itemType.isInstance(item)) continue
            val sticker = base.get(item) ?: continue
            val key = (id.get(sticker) as? Long)?.takeIf { it > 0 } ?: continue
            stickers.putIfAbsent(key.toString(), item)
        }
        return stickers
    }
}
