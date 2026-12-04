package io.github.meiyongai.toki.hook

import android.content.Context
import org.robolectric.RuntimeEnvironment
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** JVM-only strict-resolution fixtures; Robolectric executes this on SDK 28 and 35. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class InteractionCount4813ContractTest {
    class Params
    class Tux(context: Context) : TextView(context)
    open class UI { fun getContainerView(): View? = null }
    open class Slot : UI() { fun getContentView(): View? = null }
    open class Base : Slot() {
        open fun Ws(params: Params) = Unit
        open fun onViewCreated(view: View) = Unit
    }
    class DiggHelper { @JvmField var LJFF: Tux? = null }
    class FavoriteHelper { @JvmField var LJI: Tux? = null }
    class ShareHelper { @JvmField var LJI: Tux? = null }
    class Like : Base() {
        @JvmField var LLLI = DiggHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun et() = LLLI
    }
    class Comment : Base() {
        @JvmField var LLLFFI: Tux? = null
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun et(): Tux? = LLLFFI
    }
    class Favorite : Base() {
        @JvmField var LLLF = FavoriteHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun at() = LLLF
    }
    class Share : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    private fun fixtureLoader(overrides: Map<String, Class<*>> = emptyMap()): ClassLoader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = overrides[name] ?: when (name) {
            InteractionCountContract.specs4813[0].className -> Like::class.java
            InteractionCountContract.specs4813[1].className -> Comment::class.java
            InteractionCountContract.specs4813[2].className -> Favorite::class.java
            InteractionCountContract.specs4813[3].className -> Share::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> Base::class.java
            "com.bytedance.assem.arch.reused.ReusedUISlotAssem" -> Slot::class.java
            "com.bytedance.assem.arch.reused.ReusedUIAssem" -> UI::class.java
            "com.bytedance.tux.input.TuxTextView" -> Tux::class.java
            "X.07TZ" -> DiggHelper::class.java
            "X.07YG" -> FavoriteHelper::class.java
            "X.07ZF" -> ShareHelper::class.java
            else -> super.loadClass(name)
        }
    }
    private fun rejected(overrides: Map<String, Class<*>>) {
        assertTrue("48.1.3 resolution must be all-or-nothing: $overrides",
            InteractionCountContract.resolveCompatible(fixtureLoader(overrides), Params::class.java).isEmpty())
    }
    private fun rejectedShare(type: Class<*>) = rejected(mapOf(InteractionCountContract.specs4813[3].className to type))
    @Test fun complete4813FourControlAbiResolvesStrictlyAndLabelsComeFromExactFields() {
        val result = InteractionCountContract.resolveCompatible(fixtureLoader(), Params::class.java)
        assertEquals(InteractionCountContract.specs4813, result.map { it.first })
        assertEquals(listOf("Y1", "Y1", "Y1", "Y1"), result.map { it.second.bind.name })
        assertEquals(listOf("et", "et", "at", "nt"), result.map { it.second.text.name })
        assertEquals(listOf("LJFF", null, "LJI", "LJI"), result.map { it.second.field?.name })
        assertTrue(result.all { it.second.root.name == "Yn" && it.second.root.returnType == View::class.java })
        assertTrue(result.all { it.second.viewCreated.name == "onViewCreated" })
        assertEquals(Base::class.java, Comment::class.java.getMethod("Ws", Params::class.java).declaringClass)
        val labels = List(4) { Tux(RuntimeEnvironment.getApplication()) }
        val owners = listOf(Like().apply { LLLI.LJFF = labels[0] }, Comment().apply { LLLFFI = labels[1] },
            Favorite().apply { LLLF.LJI = labels[2] }, Share().apply { LLLF.LJI = labels[3] })
        result.forEachIndexed { index, (_, resolved) ->
            assertTrue(resolved.label(owners[index]) === labels[index])
            resolved.bind.invoke(owners[index], Params())
        }
    }
    @Test fun exact4813MissingWrongPrivateStaticAndNonpublicHelperFieldsRejectWholeSet() {
        listOf(MissingHelperFieldShare::class.java to MissingFieldHelper::class.java,
            WrongHelperFieldShare::class.java to WrongFieldHelper::class.java,
            PrivateHelperFieldShare::class.java to PrivateFieldHelper::class.java,
            StaticHelperFieldShare::class.java to StaticFieldHelper::class.java,
            NonpublicHelperShare::class.java to NonpublicHelper::class.java).forEach { (owner, helper) ->
            // Match the exact getter/cache type first, so each test reaches the helper field check.
            rejected(mapOf(InteractionCountContract.specs4813[3].className to owner, "X.07ZF" to helper))
        }
        listOf(WrongHelperShare::class.java, MissingCacheShare::class.java, WrongCacheShare::class.java,
            PrivateCacheShare::class.java, StaticCacheShare::class.java).forEach(::rejectedShare)
        listOf(MissingLabelComment::class.java, WrongLabelComment::class.java,
            PrivateLabelComment::class.java, StaticLabelComment::class.java).forEach {
            rejected(mapOf(InteractionCountContract.specs4813[1].className to it))
        }
    }
    @Test fun exact4813RejectsPrivateStaticAbstractNativeWrongAndMissingCallbacks() {
        listOf(PrivateBindShare::class.java, StaticBindShare::class.java, AbstractBindShare::class.java,
            NativeBindShare::class.java, WrongReturnShare::class.java, WrongParamsShare::class.java,
            MissingBindShare::class.java, PrivateRootShare::class.java, StaticRootShare::class.java,
            AbstractRootShare::class.java, WrongRootShare::class.java,
            PrivateTextShare::class.java, StaticTextShare::class.java, AbstractTextShare::class.java,
            MissingTextShare::class.java, AbstractCreateShare::class.java, InheritedCreateShare::class.java,
            InheritedTypedShare::class.java).forEach(::rejectedShare)
    }
    @Test fun exact4813MixedGenerationsAndWrongHierarchyNeverBorrowOtherMembers() {
        rejectedShare(LegacyShare::class.java)
        rejectedShare(Exact4804Share::class.java)
        rejected(mapOf("X.07ZF" to DiggHelper::class.java))
        rejected(mapOf("com.bytedance.tux.input.TuxTextView" to TextView::class.java))
        rejected(mapOf("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" to Slot::class.java))
        rejected(mapOf("com.bytedance.assem.arch.reused.ReusedUISlotAssem" to Base::class.java))
        rejected(mapOf("com.bytedance.assem.arch.reused.ReusedUIAssem" to Any::class.java))
    }
    @Test fun exact4813NullLabelsWrongParamsAndUnknownSpecsAreHandledWithoutFallback() {
        val loader = fixtureLoader()
        val result = InteractionCountContract.resolveCompatible(loader, Params::class.java)
        val owners = listOf(Like(), Comment(), Favorite(), Share())
        assertEquals(4, result.size)
        result.forEachIndexed { index, (_, resolved) -> assertEquals(null, resolved.label(owners[index])) }
        assertTrue(InteractionCountContract.resolveCompatible(loader, Any::class.java).isEmpty())
        assertTrue(runCatching { InteractionCountContract.resolve4813(loader, Share::class.java,
            Params::class.java, InteractionCountContract.specs[3]) }.isFailure)
    }
    @Test fun adding4813LeavesBothOlderExactCatalogsFrozen() {
        assertEquals(listOf("U1", "U1", "U1", "U1"), InteractionCountContract.specs.map { it.bindName })
        assertEquals(listOf("bs", "bs", "Yr", "js"), InteractionCountContract.specs.map { it.textAccessor })
        assertEquals(listOf("LJFF", null, "LJI", "LJI"), InteractionCountContract.specs.map { it.textField })
        assertEquals(listOf("X1", "X1", "X1", "X1"), InteractionCountContract.specs4804.map { it.bindName })
        assertEquals(listOf("Xr", "Xr", "Tr", "ps"), InteractionCountContract.specs4804.map { it.textAccessor })
        assertEquals(listOf("LJFF", null, "LJIIIZ", "LJI"), InteractionCountContract.specs4804.map { it.textField })
        assertFalse(InteractionCountContract.specs4813.any { it.bindName != "Y1" || !it.erased })
    }

    class MissingFieldHelper
    class MissingHelperFieldShare : Base() {
        @JvmField var LLLF = MissingFieldHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class WrongFieldHelper { @JvmField var LJI: TextView? = null }
    class WrongHelperFieldShare : Base() {
        @JvmField var LLLF = WrongFieldHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class PrivateFieldHelper { private var LJI: Tux? = null }
    class PrivateHelperFieldShare : Base() {
        @JvmField var LLLF = PrivateFieldHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class StaticFieldHelper { companion object { @JvmField var LJI: Tux? = null } }
    class StaticHelperFieldShare : Base() {
        @JvmField var LLLF = StaticFieldHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    private class NonpublicHelper { @JvmField var LJI: Tux? = null }
    private class NonpublicHelperShare : Base() {
        @JvmField var LLLF = NonpublicHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class WrongHelperShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = DiggHelper()
    }
    class MissingCacheShare : Base() {

        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = ShareHelper()
    }
    class WrongCacheShare : Base() {
        @JvmField var LLLF: Any = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = ShareHelper()
    }
    class PrivateCacheShare : Base() {
        private var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = ShareHelper()
    }
    class StaticCacheShare : Base() {
        companion object { @JvmField var LLLF = ShareHelper() }
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = ShareHelper()
    }
    class MissingLabelComment : Base() {

        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun et(): Tux? = null
    }
    class WrongLabelComment : Base() {
        @JvmField var LLLFFI: TextView? = null
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun et(): Tux? = null
    }
    class PrivateLabelComment : Base() {
        private var LLLFFI: Tux? = null
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun et(): Tux? = null
    }
    class StaticLabelComment : Base() {
        companion object { @JvmField var LLLFFI: Tux? = null }
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun et(): Tux? = null
    }
    class PrivateBindShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        private fun Y1(value: Any) = Unit
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class StaticBindShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        companion object { @JvmStatic fun Y1(value: Any) = Unit }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    abstract class AbstractBindShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        abstract fun Y1(value: Any)
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class NativeBindShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        external fun Y1(value: Any)
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class WrongReturnShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) = 7
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class WrongParamsShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Params) = Unit
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class MissingBindShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit

        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class PrivateRootShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        private fun Yn(): View? = null
        fun nt() = LLLF
    }
    class StaticRootShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        companion object { @JvmStatic fun Yn(): View? = null }
        fun nt() = LLLF
    }
    abstract class AbstractRootShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        abstract fun Yn(): View
        fun nt() = LLLF
    }
    class WrongRootShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): TextView? = null
        fun nt() = LLLF
    }
    class PrivateTextShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        private fun nt() = LLLF
    }
    class StaticTextShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        companion object { @JvmStatic fun nt() = ShareHelper() }
    }
    abstract class AbstractTextShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        abstract fun nt(): ShareHelper
    }
    class MissingTextShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")

    }
    abstract class AbstractCreateShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit
        abstract override fun onViewCreated(view: View)
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class InheritedCreateShare : Base() {
        @JvmField var LLLF = ShareHelper()
        override fun Ws(params: Params) = Unit

        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class InheritedTypedShare : Base() {
        @JvmField var LLLF = ShareHelper()

        override fun onViewCreated(view: View) = Unit
        fun Y1(value: Any) { value as Params; Ws(value) }
        fun Yn(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun nt() = LLLF
    }
    class LegacyShare : Base() {
        @JvmField var LLLF = ShareHelper()
        fun Rr(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun U1(value: Any) { value as Params; Rr(value) }
        fun bo(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun js() = LLLF
    }
    class Exact4804Share : Base() {
        @JvmField var LLLF = ShareHelper()
        fun Or(params: Params) = Unit
        override fun onViewCreated(view: View) = Unit
        fun X1(value: Any) { value as Params; Or(value) }
        fun Un(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun ps() = LLLF
    }
}
