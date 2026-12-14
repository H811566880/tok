package io.github.meiyongai.toki.hook

import kotlin.random.Random

/** 每次为一个好友单独抽取，绝不在提交消息之后尝试第二张。 */
internal fun <T : Any> streakChoice(
    favorites: () -> Collection<T>,
    fallback: () -> T?,
    random: Random = Random.Default
): T? {
    val selected = try {
        favorites().toList().randomOrNull(random)
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }
    return selected ?: fallback()
}
