package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exact identity-specific resolver fixture for TikTok 48.2.3 right-side count labels. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class InteractionCount4823ContractTest {
    class Params
    class Tux : TextView(org.robolectric.RuntimeEnvironment.getApplication())
    open class Base { fun getContainerView(): View = View(org.robolectric.RuntimeEnvironment.getApplication()) }
    class LikeLabel { @JvmField val text = Tux() }
    class FavoriteLabel { @JvmField val text = Tux() }
    class ShareLabel { @JvmField val text = Tux() }
    class Like : Base() { fun d2(value: Any?) {} ; fun Nt() = LikeLabel(); fun onViewCreated(view: View) {} }
    class Comment : Base() { @JvmField val LLLFFI = Tux(); fun d2(value: Any?) {}; fun Nt(): Tux = LLLFFI; fun onViewCreated(view: View) {} }
    class Favorite : Base() { fun d2(value: Any?) {}; fun Lt() = FavoriteLabel(); fun onViewCreated(view: View) {} }
    class Share : Base() { fun d2(value: Any?) {}; fun au() = ShareLabel(); fun onViewCreated(view: View) {} }
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> Base::class.java
            "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem" -> Like::class.java
            "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem" -> Comment::class.java
            "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem" -> Favorite::class.java
            "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem" -> Share::class.java
            else -> super.loadClass(name)
        }
    }
    @Test fun exact4823SpecsResolveAllFourIndependentNativeCounters() {
        assertEquals(listOf("like", "comment", "favorite", "share"), InteractionCountContract.specs4823.map { it.name })
        val resolved = InteractionCountContract.specs4823.map { spec ->
            spec.name to InteractionCountContract.resolve4823(loader, Params::class.java, spec)
        }.toMap()
        resolved.forEach { (name, c) ->
            assertEquals("d2", c.bind.name)
            assertEquals("getContainerView", c.root.name)
            assertEquals("onViewCreated", c.viewCreated.name)
            if (name == "comment") assertNull(c.field) else assertEquals("text", c.field?.name)
        }
    }
}
