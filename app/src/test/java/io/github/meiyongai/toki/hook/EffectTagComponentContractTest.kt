package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EffectTagComponentContractTest {
    class FakeOwner(@JvmField val container: View) {
        fun onViewCreated(view: View) = Unit
    }

    @Test fun fieldAndIdMustBeFromSameIdentityGeneration() {
        assertEquals("LLJZIJLIL", EffectTagComponentContract.fieldFor(HostSymbols.HOST_4823_IDENTITY))
        assertEquals(0x7f0a2c97, EffectTagComponentContract.idFor(HostSymbols.HOST_4823_IDENTITY))
        assertEquals("LLLFFI", EffectTagComponentContract.fieldFor(HostSymbols.HOST_4833_IDENTITY))
        assertEquals(0x7f0a2c40, EffectTagComponentContract.idFor(HostSymbols.HOST_4833_IDENTITY))
        assertNull(EffectTagComponentContract.fieldFor("unknown"))
        assertNull(EffectTagComponentContract.idFor("unknown"))
    }

    @Test fun onlyReturnsDexOwnedContainerWithVerifiedIdInsideComponentRoot() {
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val container = FrameLayout(context).apply {
            id = EffectTagComponentContract.ID_4823
        }
        root.addView(container)
        val owner = FakeOwner(container)
        val field = FakeOwner::class.java.getDeclaredField("container").apply { isAccessible = true }
        val lifecycle = FakeOwner::class.java.getMethod("onViewCreated", View::class.java)
        val contract = EffectTagComponentContract(FakeOwner::class.java, lifecycle, field, EffectTagComponentContract.ID_4823)

        assertSame(container, contract.target(owner, root))
        assertSame(container, contract.target(owner))
        assertNull(contract.target(Any(), root))
        assertNull(contract.target(owner, FrameLayout(context)))

        container.id = 0x7f0a2c96
        assertNull(contract.target(owner, root))
    }

    @Test fun contractKeepsPinnedOwnerAndFieldDescriptorExplicit() {
        assertEquals("LLJZIJLIL", EffectTagComponentContract.FIELD_4823)
        assertEquals("LLLFFI", EffectTagComponentContract.FIELD_4833)
        assertEquals(0x7f0a2c97, EffectTagComponentContract.ID_4823)
        assertEquals(0x7f0a2c40, EffectTagComponentContract.ID_4833)
        assertEquals("com.ss.android.ugc.aweme.base.ui.TagLayout", EffectTagComponentContract.CONTAINER_TYPE)
        assertEquals("LLLFFI", EffectTagComponentContract.fieldFor(HostSymbols.HOST_4833_IDENTITY))
        assertEquals(0x7f0a2c40, EffectTagComponentContract.idFor(HostSymbols.HOST_4833_IDENTITY))
    }
}
