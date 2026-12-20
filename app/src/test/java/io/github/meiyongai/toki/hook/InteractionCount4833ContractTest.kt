package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class InteractionCount4833ContractTest {
    class Params
    class Tux : TextView(RuntimeEnvironment.getApplication())
    open class Ui
    open class Slot : Ui() { fun getContentView(): View = View(RuntimeEnvironment.getApplication()) }
    open class Base : Slot() { fun pu(params: Params) {} }
    open class FavoriteLabel { @JvmField val LJI = Tux() }
    open class ShareLabel { @JvmField val LJI = Tux() }
    open class LikeLabel { @JvmField val LJFF = Tux() }
    class Like : Base() { @JvmField val LLLIIIL = LikeLabel(); fun wu() = LLLIIIL; fun onViewCreated(view: View) {} }
    class Comment : Base() { @JvmField var LLLIIII = Tux(); fun c2(item: Any) {}; fun wu(): Tux = LLLIIII; fun onViewCreated(view: View) {} }
    class Favorite : Base() { @JvmField val LLLI = FavoriteLabel(); fun vu() = LLLI; fun onViewCreated(view: View) {} }
    class Share : Base() { @JvmField val LLLI = ShareLabel(); fun Eu() = LLLI; fun onViewCreated(view: View) {} }
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> Base::class.java
            "com.bytedance.assem.arch.reused.ReusedUISlotAssem" -> Slot::class.java
            "com.bytedance.assem.arch.reused.ReusedUIAssem" -> Ui::class.java
            "com.bytedance.tux.input.TuxTextView" -> Tux::class.java
            "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem" -> Like::class.java
            "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem" -> Comment::class.java
            "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem" -> Favorite::class.java
            "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem" -> Share::class.java
            "X.09Kb" -> LikeLabel::class.java
            "X.09Qo" -> FavoriteLabel::class.java
            "X.09U9" -> ShareLabel::class.java
            else -> super.loadClass(name)
        }
    }
    @Test fun exactFourLabelContractsResolveWithoutTouchingOlderContracts() {
        val resolved = InteractionCountContract.specs4833.associate { spec ->
            spec.name to try { InteractionCountContract.resolve4833(loader, Params::class.java, spec) }
            catch (error: Throwable) { throw AssertionError("Failed spec ${spec.name}: ${error.message}", error) }
        }
        assertEquals(listOf("like", "comment", "favorite", "share"), resolved.keys.toList())
        assertEquals("LJFF", resolved.getValue("like").field?.name)
        assertEquals("LLLIIIL", resolved.getValue("like").holder?.name)
        assertEquals(null, resolved.getValue("comment").field)
        assertEquals(Tux::class.java, resolved.getValue("comment").text.returnType)
        assertEquals(null, resolved.getValue("comment").holder)
        assertEquals("LJI", resolved.getValue("favorite").field?.name)
        assertEquals("LJI", resolved.getValue("share").field?.name)
        assertEquals("LLLI", resolved.getValue("favorite").holder?.name)
        assertEquals("LLLI", resolved.getValue("share").holder?.name)
        assertEquals(listOf("pu", "c2", "pu", "pu"), resolved.values.map { it.bind.name })
        assertTrue(resolved.values.all { it.root.name == "getContentView" && it.viewCreated.name == "onViewCreated" })
        assertEquals(listOf("like", "comment", "favorite", "share"),
            InteractionCountContract.specsForHost(HostSymbols.HOST_4833_IDENTITY).map { it.name })
        assertEquals(listOf("like", "comment", "favorite", "share"),
            InteractionCountContract.resolveCompatible(loader, Params::class.java, null).map { it.first.name })
        assertFalse(HostSymbols.is482x(HostSymbols.HOST_4833_IDENTITY))
        val commentSpec = InteractionCountContract.specs4833.single { it.name == "comment" }
        assertTrue(commentSpec.erased)
        val commentBind = QuadrantGestureHook.bindingMethod(Comment::class.java, commentSpec, Params::class.java)
        assertEquals(Any::class.java, commentBind.parameterTypes.single())
    }
}
