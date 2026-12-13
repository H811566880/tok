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

    @Test fun onlyReturnsDexOwnedContainerWithVerifiedIdInsideComponentRoot() {
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val container = FrameLayout(context).apply {
            id = EffectTagMatcher.TIKTOK_4823_FEED_MULTI_TAG_VIEW_ID
        }
        root.addView(container)
        val owner = FakeOwner(container)
        val field = FakeOwner::class.java.getDeclaredField("container").apply { isAccessible = true }
        val lifecycle = FakeOwner::class.java.getMethod("onViewCreated", View::class.java)
        val contract = EffectTagComponentContract(FakeOwner::class.java, lifecycle, field)

        assertSame(container, contract.target(owner, root))
        assertNull(contract.target(Any(), root))
        assertNull(contract.target(owner, FrameLayout(context)))

        container.id = 0x7f0a2c96
        assertNull(contract.target(owner, root))
    }

    @Test fun contractKeepsPinnedOwnerAndFieldDescriptorExplicit() {
        assertEquals(
            "com.ss.android.ugc.feed.platform.cell.interact.info.horiontag.tag.FeedSocialTextViewTagAssem",
            EffectTagComponentContract.OWNER,
        )
        assertEquals("LLJZIJLIL", EffectTagComponentContract.FIELD)
        assertEquals("com.ss.android.ugc.aweme.base.ui.TagLayout", EffectTagComponentContract.CONTAINER_TYPE)
    }
}
