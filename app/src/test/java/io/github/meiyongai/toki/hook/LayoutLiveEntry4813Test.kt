package io.github.meiyongai.toki.hook

import android.app.Application
import android.view.View
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class LayoutLiveEntry4813Test {
    class Generator {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ: Int = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        fun q2(context: android.content.Context): View? = LLJJJIL
        fun onDestroyView() {}
    }
    private class NativeImage : ImageView(RuntimeEnvironment.getApplication<Application>()) {
        val listeners = mutableListOf<View.OnAttachStateChangeListener>()
        override fun addOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.addOnAttachStateChangeListener(listener); listeners += listener
        }
        override fun removeOnAttachStateChangeListener(listener: View.OnAttachStateChangeListener) {
            super.removeOnAttachStateChangeListener(listener); listeners -= listener
        }
        fun attach() = listeners.toList().forEach { it.onViewAttachedToWindow(this) }
        fun detach() = listeners.toList().forEach { it.onViewDetachedFromWindow(this) }
    }
    @Test fun unknownOrUnpreparedIdentityNeverEvenLoadsHostType() {
        for (identity in listOf(null, "", HostSymbols.HOST_4804_IDENTITY, "unknown")) {
            assertNull(LayoutLiveEntry4813.contract(identity) { error("must not load") })
        }
    }
    @Test fun exactDescriptorContractAndFieldIdentityAreRequired() {
        val c = LayoutLiveEntry4813.contract(HostSymbols.HOST_4813_IDENTITY) {
            assertEquals(LayoutLiveEntry4813.TYPE, it); Generator::class.java
        }!!
        assertEquals("q2", c.create.name)
        assertEquals(View::class.java, c.create.returnType)
        assertArrayEquals(arrayOf(android.content.Context::class.java), c.create.parameterTypes)
        val generator = Generator().apply { LLJJJIL = NativeImage() }
        val result = c.create.invoke(generator, RuntimeEnvironment.getApplication<Application>())
        assertSame(c.image.get(generator), result)
        assertEquals("onDestroyView", c.destroy.name)
    }
    @Test fun rebindDetachConfigNativeIntentAndCloseKeepOtherControlsUntouched() {
        val gate = CleanViewGate()
        val bindings = LayoutLiveEntry4813.Bindings(gate)
        bindings.configure(true)
        val generator = Any()
        val first = NativeImage()
        val next = NativeImage().apply { visibility = View.INVISIBLE }
        val search = NativeImage().apply { alpha = .6f }
        bindings.bind(generator, first)
        assertEquals(View.GONE, first.visibility)
        repeat(3) { first.visibility = gate.visibility(first, View.VISIBLE) }
        assertEquals(View.GONE, first.visibility)
        bindings.bind(generator, next)
        assertEquals(View.VISIBLE, first.visibility)
        assertTrue(first.listeners.isEmpty())
        assertEquals(View.GONE, next.visibility)
        next.detach()
        assertEquals(View.INVISIBLE, next.visibility)
        next.attach()
        assertEquals(View.GONE, next.visibility)
        bindings.configure(false)
        assertEquals(View.INVISIBLE, next.visibility)
        next.visibility = gate.visibility(next, View.VISIBLE)
        assertEquals(View.VISIBLE, next.visibility)
        bindings.configure(true)
        assertEquals(View.GONE, next.visibility)
        bindings.remove(generator)
        assertEquals(View.VISIBLE, next.visibility)
        assertTrue(next.listeners.isEmpty())
        bindings.bind(generator, next); bindings.close()
        assertEquals(View.VISIBLE, next.visibility)
        assertTrue(next.listeners.isEmpty())
        bindings.bind(generator, first)
        assertTrue(first.listeners.isEmpty())
        assertEquals(View.VISIBLE, first.visibility)
        assertEquals(View.VISIBLE, search.visibility)
        assertEquals(.6f, search.alpha)
    }
}
