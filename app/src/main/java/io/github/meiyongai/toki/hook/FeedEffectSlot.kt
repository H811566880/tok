package io.github.meiyongai.toki.hook

import java.lang.reflect.Method

/** Video feed only. Keep the entire slot when any anchor is unrelated or unknown. */
internal class FeedEffectSlot(loader: ClassLoader) {
    private val owner = loader.loadClass("com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagAssem")
    private val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
    private val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
    private val anchor = loader.loadClass("com.ss.android.ugc.aweme.feed.model.AnchorCommonStruct")
    private val kind = loader.loadClass("LX.0971")
    private val getAweme = params.getMethod("getAweme").apply { check(returnType == aweme) }
    private val getAnchors = aweme.getMethod("getAnchors").apply { check(returnType == List::class.java) }
    private val getType = anchor.getMethod("getType").apply { check(returnType == Integer.TYPE) }
    private val prop = kind.getMethod("getTYPE").invoke(kind.getDeclaredField("PROP").get(null)) as Int
    val checks: List<Method> = listOf(owner.getDeclaredMethod("mt", params), owner.getDeclaredMethod("ek", Any::class.java))
        .onEach { check(it.returnType == java.lang.Boolean.TYPE && !java.lang.reflect.Modifier.isStatic(it.modifiers)) }

    fun effectsOnly(item: Any?): Boolean = runCatching {
        if (!params.isInstance(item)) return false
        val video = getAweme.invoke(item) ?: return false
        val anchors = getAnchors.invoke(video) as? List<*> ?: return false
        onlyEffects(anchors, prop) { if (anchor.isInstance(it)) getType.invoke(it) as? Int else null }
    }.getOrDefault(false)

    companion object {
        fun onlyEffects(items: List<*>, prop: Int, type: (Any) -> Int?): Boolean =
            items.isNotEmpty() && items.all { it != null && type(it) == prop }
    }
}
