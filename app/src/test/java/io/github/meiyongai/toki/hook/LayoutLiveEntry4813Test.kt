package io.github.meiyongai.toki.hook

import android.content.Context
import android.view.View
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class LayoutLiveEntry4813Test {
    class Generator {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        var value = "live"
        fun getTag() = value
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() {}
    }
    private class WatchedImage : ImageView(RuntimeEnvironment.getApplication()) {
        val watchers = mutableListOf<View.OnAttachStateChangeListener>()
        override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) { super.addOnAttachStateChangeListener(listener); watchers += listener }
        override fun removeOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) { super.removeOnAttachStateChangeListener(listener); watchers -= listener }
        fun detach() = watchers.toList().forEach { it.onViewDetachedFromWindow(this) }
        fun attach() = watchers.toList().forEach { it.onViewAttachedToWindow(this) }
    }
    @Test fun unknownIdentityDoesNotLoadHostAnd4813ContractChecksExactDescriptors() {
        for (identity in listOf(null, "", "unknown", HostSymbols.HOST_4804_IDENTITY))
            assertNull(LayoutLiveEntry4813.contract(identity) { error("must not load host") })
        val c = LayoutLiveEntry4813.contract(HostSymbols.HOST_4813_IDENTITY) { Generator::class.java }!!
        assertEquals(View::class.java, c.create.returnType)
        assertArrayEquals(arrayOf(Context::class.java), c.create.parameterTypes)
        val owner = Generator().apply { LLJJJIL = WatchedImage() }
        assertSame(owner.LLJJJIL, c.create.invoke(owner, RuntimeEnvironment.getApplication()))
        assertTrue(c.matches(owner, owner.LLJJJIL!!))
        owner.value = "search"; assertFalse(c.matches(owner, owner.LLJJJIL!!))
        owner.value = "live"; owner.LLJJJ = 3; assertFalse(c.matches(owner, owner.LLJJJIL!!))
    }
    @Test fun visibilityFollowsEffectiveConfigurationAndReleasesOnRebindDetachDestroyAndClose() {
        val gate = CleanViewGate()
        val bindings = LayoutLiveEntry4813.Bindings(gate)
        val owner = Any()
        val first = WatchedImage().apply { visibility = View.INVISIBLE }
        val next = WatchedImage()
        bindings.configure(true); bindings.bind(owner, first)
        assertEquals(View.GONE, first.visibility)
        bindings.configure(false)
        assertEquals(View.INVISIBLE, first.visibility)
        bindings.configure(true)
        assertEquals(View.GONE, first.visibility)
        first.visibility = gate.visibility(first, View.VISIBLE)
        assertEquals(View.GONE, first.visibility)
        bindings.bind(owner, next)
        // The host requested VISIBLE while hidden; release restores that latest intent.
        assertEquals(View.VISIBLE, first.visibility); assertTrue(first.watchers.isEmpty())
        assertEquals(View.GONE, next.visibility)
        next.detach(); assertEquals(View.VISIBLE, next.visibility)
        next.attach(); assertEquals(View.GONE, next.visibility)
        bindings.configure(false); assertEquals(View.VISIBLE, next.visibility)
        bindings.configure(true); assertEquals(View.GONE, next.visibility)
        bindings.finishDestroy(owner); assertEquals(View.VISIBLE, next.visibility); assertTrue(next.watchers.isEmpty())
        bindings.bind(owner, next); bindings.close()
        assertEquals(View.VISIBLE, next.visibility); assertTrue(next.watchers.isEmpty())
    }
    @Test fun claimsOnSharedNativeViewRemainIndependent() {
        val gate = CleanViewGate(); val bindings = LayoutLiveEntry4813.Bindings(gate)
        val a = Any(); val b = Any(); val shared = WatchedImage()
        bindings.configure(true); bindings.bind(a, shared); bindings.bind(b, shared)
        assertEquals(2, shared.watchers.size)
        bindings.finishDestroy(a); assertEquals(View.GONE, shared.visibility); assertEquals(1, shared.watchers.size)
        bindings.finishDestroy(b); assertEquals(View.VISIBLE, shared.visibility); assertTrue(shared.watchers.isEmpty())
        bindings.close()
    }
}
