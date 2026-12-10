package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** JVM fixtures for the exact 48.2.1 interaction count member layout. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class InteractionCount4821ContractTest {
    class Params
    class DiggHelper { @JvmField var LJFF: TextView? = null }
    class FavoriteHelper { @JvmField var LJI: TextView? = null }
    class ShareHelper { @JvmField var LJI: TextView? = null }
    open class BaseCellSlotComponent
    open class Like : BaseCellSlotComponent() {
        @JvmField var LLLI = DiggHelper()
        open fun X1(v: Any) { v as Params }
        fun Mt(v: Params) = Unit
        open fun Un(): View = throw UnsupportedOperationException()
        open fun Yt() = LLLI
        open fun onViewCreated(v: View) = Unit
    }
    class Comment : BaseCellSlotComponent() {
        @JvmField var LLLFFI: TextView? = null
        fun X1(v: Any) { v as Params }
        fun Mt(v: Params) = Unit
        fun Un(): View = throw UnsupportedOperationException()
        fun Yt(): TextView? = LLLFFI
        fun onViewCreated(v: View) = Unit
    }
    class Favorite : BaseCellSlotComponent() {
        @JvmField var LLLF = FavoriteHelper()
        fun X1(v: Any) { v as Params }
        fun Mt(v: Params) = Unit
        fun Un(): View = throw UnsupportedOperationException()
        fun Ut() = LLLF
        fun onViewCreated(v: View) = Unit
    }
    class Share : BaseCellSlotComponent() {
        @JvmField var LLLF = ShareHelper()
        fun X1(v: Any) { v as Params }
        fun Mt(v: Params) = Unit
        fun Un(): View = throw UnsupportedOperationException()
        fun hu() = LLLF
        fun onViewCreated(v: View) = Unit
    }
    private fun loader(overrides: Map<String, Class<*>> = emptyMap()): ClassLoader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = overrides[name] ?: when (name) {
            InteractionCountContract.specs4821[0].className -> Like::class.java
            InteractionCountContract.specs4821[1].className -> Comment::class.java
            InteractionCountContract.specs4821[2].className -> Favorite::class.java
            InteractionCountContract.specs4821[3].className -> Share::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> BaseCellSlotComponent::class.java
            else -> super.loadClass(name)
        }
    }
    @Test fun resolvesFourTypedTextFieldsFromExactNativeHelperShapes() {
        val loader = loader()
        val result = InteractionCountContract.specs4821.map { spec ->
            spec to InteractionCountContract.resolve4821(loader, loader.loadClass(spec.className), Params::class.java, spec)
        }
        assertEquals(listOf("like", "comment", "favorite", "share"), result.map { it.first.name })
        assertEquals(listOf("Yt", "Yt", "Ut", "hu"), result.map { it.second.text.name })
        assertEquals(listOf("LJFF", null, "LJI", "LJI"), result.map { it.second.field?.name })
        assertTrue(result.all { it.second.bind.name == "X1" && it.second.root.name == "Un" })
        val context = RuntimeEnvironment.getApplication()
        val labels = List(4) { TextView(context) }
        val owners = listOf(Like().apply { LLLI.LJFF = labels[0] },
            Comment().apply { LLLFFI = labels[1] }, Favorite().apply { LLLF.LJI = labels[2] },
            Share().apply { LLLF.LJI = labels[3] })
        result.forEachIndexed { index, (_, contract) ->
            assertTrue(contract.label(owners[index]) === labels[index])
            contract.bind.invoke(owners[index], Params())
        }
    }
    @Test fun compatibleResolverSelectsTheComplete4821SetWithoutMixingGenerations() {
        val result = InteractionCountContract.resolveCompatible(loader(), Params::class.java)
        assertEquals(InteractionCountContract.specs4821, result.map { it.first })
        assertTrue(result.all { it.second.bind.name == "X1" })
    }
}
