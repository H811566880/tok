package io.github.meiyongai.toki.hook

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
class InteractionCount4804ContractTest {
    class Params
    open class Base {
        open fun Or(params: Params) = Unit
        open fun onViewCreated(view: View) = Unit
    }
    class DiggHelper { @JvmField var LJFF: TextView? = null }
    class FavoriteHelper { @JvmField var LJIIIZ: TextView? = null }
    class ShareHelper { @JvmField var LJI: TextView? = null }

    class Like : Base() {
        override fun onViewCreated(view: View) { super.onViewCreated(view) }
        fun X1(value: Any) { value as Params; Or(value) }
        fun Un(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun Xr() = DiggHelper()
    }
    class Comment : Base() {
        override fun onViewCreated(view: View) { super.onViewCreated(view) }
        fun X1(value: Any) { value as Params; Or(value) }
        fun Un(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun Xr(): TextView = throw UnsupportedOperationException("resolution-only fixture")
    }
    class Favorite : Base() {
        override fun onViewCreated(view: View) { super.onViewCreated(view) }
        fun X1(value: Any) { value as Params; Or(value) }
        fun Un(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun Tr() = FavoriteHelper()
    }
    class Share : Base() {
        override fun onViewCreated(view: View) { super.onViewCreated(view) }
        fun X1(value: Any) { value as Params; Or(value) }
        fun Un(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun ps() = ShareHelper()
    }
    class BadShare : Base() {
        override fun onViewCreated(view: View) { super.onViewCreated(view) }
        fun X1(value: Any) { value as Params; Or(value) }
        fun Un(): View = throw UnsupportedOperationException("resolution-only fixture")
        fun ps() = Any()
    }

    private fun fixtureLoader(share: Class<*> = Share::class.java): ClassLoader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            InteractionCountContract.specs4804[0].className -> Like::class.java
            InteractionCountContract.specs4804[1].className -> Comment::class.java
            InteractionCountContract.specs4804[2].className -> Favorite::class.java
            InteractionCountContract.specs4804[3].className -> share
            else -> super.loadClass(name)
        }
    }

    @Test fun completeFourMemberSetResolvesStrictlyWithPublicLabelFields() {
        val resolved = InteractionCountContract.resolveCompatible(fixtureLoader(), Params::class.java)
        assertEquals(listOf("like", "comment", "favorite", "share"), resolved.map { it.first.name })
        assertEquals(listOf("X1", "X1", "X1", "X1"), resolved.map { it.second.bind.name })
        assertEquals(listOf("Xr", "Xr", "Tr", "ps"), resolved.map { it.second.text.name })
        assertEquals(listOf("LJFF", null, "LJIIIZ", "LJI"), resolved.map { it.second.field?.name })
        assertTrue(resolved.all { it.second.root.returnType == View::class.java })
        assertTrue(resolved.all { it.second.viewCreated.name == "onViewCreated" })
        assertEquals("Or", resolved.first().second.bind.declaringClass.getMethod("Or", Params::class.java).name)
    }

    @Test fun wrongLabelTypeFailsClosedInsteadOfHookingAControl() {
        val resolved = InteractionCountContract.resolveCompatible(fixtureLoader(BadShare::class.java), Params::class.java)
        assertTrue("new contract is all-or-nothing", resolved.isEmpty())
    }

    @Test fun newSpecsDoNotMutateLegacyCatalog() {
        assertEquals(listOf("bs", "bs", "Yr", "js"), InteractionCountContract.specs.map { it.textAccessor })
        assertEquals(listOf("LJFF", null, "LJI", "LJI"), InteractionCountContract.specs.map { it.textField })
        assertFalse(InteractionCountContract.specs.any { it.bindName == "X1" })
    }
}
