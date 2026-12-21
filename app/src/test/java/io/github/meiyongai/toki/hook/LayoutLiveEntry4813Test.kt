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
        @JvmField var LLJZ = "live"
        fun getTag() = LLJZ
        fun q2(context: Context): View? = LLJJJIL
        fun LJIIL(value: Boolean) {}
        fun onDestroyView() {}
    }
    class Generator4833 {
        @JvmField var LLJJL: ImageView? = null
        @JvmField var LLLFF = "live"
        @JvmField var LLJJJJLIIL = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag() = LLLFF
        fun X1(context: Context): View? = LLJJL
        fun LJIILJJIL(value: Boolean) {}
        fun onDestroyView() {}
    }
    class Generator4802 {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        @JvmField var LLJZ = "live"
        fun getTag() = LLJZ
        fun l2(context: Context): View? = LLJJJIL
        fun LJIIL(value: Boolean) {}
        fun onDestroyView() {}
    }
    class Generator4804 {
        @JvmField var LLJJJJJIL: ImageView? = null
        @JvmField var LLJJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        @JvmField var LLL = "live"
        fun getTag() = LLL
        fun p2(context: Context): View? = LLJJJJJIL
        fun LJIILIIL(value: Boolean) {}
        fun onDestroyView() {}
    }
    class Generator4821 {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        @JvmField var LLJZ = "live"
        fun getTag() = LLJZ
        fun x2(context: Context): View? = LLJJJIL
        fun LJIIL(value: Boolean) {}
        fun onDestroyView() {}
    }
    class Generator4823 {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        @JvmField var LLJZ = "live"
        fun getTag() = LLJZ
        fun s2(context: Context): View? = LLJJJIL
        fun LJIIL(value: Boolean) {}
        fun onDestroyView() {}
    }
    private class WatchedImage : ImageView(RuntimeEnvironment.getApplication()) {
        val watchers = mutableListOf<View.OnAttachStateChangeListener>()
        override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) { super.addOnAttachStateChangeListener(listener); watchers += listener }
        override fun removeOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) { super.removeOnAttachStateChangeListener(listener); watchers -= listener }
        fun detach() = watchers.toList().forEach { it.onViewDetachedFromWindow(this) }
        fun attach() = watchers.toList().forEach { it.onViewAttachedToWindow(this) }
    }
    @Test fun exactHostContractsSelectCreatorAndViewFieldsForAllSupportedVersions() {
        val unsupported = listOf(null, "", "unknown", "b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68b")
        unsupported.forEach { assertNull(LayoutLiveEntry4813.contract(it) { error("must not load host") }) }
        val rows = listOf(
            Triple(HostSymbols.HOST_4802_IDENTITY, Generator4802(), "l2" to "LJIIL"),
            Triple(HostSymbols.HOST_4804_IDENTITY, Generator4804(), "p2" to "LJIILIIL"),
            Triple(HostSymbols.HOST_4813_IDENTITY, Generator(), "q2" to "LJIIL"),
            Triple(HostSymbols.HOST_4821_IDENTITY, Generator4821(), "x2" to "LJIIL"),
            Triple(HostSymbols.HOST_4823_IDENTITY, Generator4823(), "s2" to "LJIIL"),
            Triple(HostSymbols.HOST_4824_IDENTITY, Generator4823(), "s2" to "LJIIL"),
            Triple(HostSymbols.HOST_4833_IDENTITY, Generator4833(), "X1" to "LJIILJJIL"),
        )
        rows.forEach { (identity, owner, methods) ->
            val c = LayoutLiveEntry4813.contract(identity) { owner.javaClass }!!
            assertEquals(methods.first, c.create.name)
            assertEquals(methods.second, c.update.name)
            assertEquals(Void.TYPE, c.update.returnType)
            assertArrayEquals(arrayOf(Boolean::class.javaPrimitiveType), c.update.parameterTypes)
            assertEquals(View::class.java, c.create.returnType)
            assertArrayEquals(arrayOf(Context::class.java), c.create.parameterTypes)
            if (identity == HostSymbols.HOST_4833_IDENTITY) {
                val liveTag = owner.javaClass.getDeclaredField("LLLFF").apply { isAccessible = true }
                liveTag.set(owner, "live")
                owner.javaClass.getDeclaredField("LLJJJJLIIL").apply { isAccessible = true }
                    .setInt(owner, LayoutLiveEntry4813.START_CENTER_VERTICAL)
                assertEquals("live", liveTag.get(owner))
                assertEquals("X1", c.create.name)
                assertEquals("LJIILJJIL", c.update.name)
                assertEquals("LLJJJJLIIL", c.gravity.name)
            }
            val image = WatchedImage()
            c.image.set(owner, image)
            assertSame(image, c.create.invoke(owner, RuntimeEnvironment.getApplication()))
            assertTrue(c.matches(owner, image))
            c.update.invoke(owner, true)
            c.tag.invoke(owner)
            c.gravity.setInt(owner, 3)
            assertFalse(c.matches(owner, image))
        }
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
