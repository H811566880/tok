package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35], qualifiers = "w1080dp-h1920dp-mdpi")
class PublishMetadata4833LayoutTest {
    private val exact = PublishMetadataLayoutSpec.EXACT_4833
    private lateinit var activity: Activity
    @Before fun setUp() {
        PublishMetadataHook.disposeRows()
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
    }
    @After fun tearDown() { PublishMetadataHook.disposeRows(); activity.finish() }
    private fun vertical(id: Int) = LinearLayout(activity).apply { this.id = id; orientation = LinearLayout.VERTICAL }
    private fun horizontal(id: Int) = LinearLayout(activity).apply { this.id = id; orientation = LinearLayout.HORIZONTAL }

    /** Pinned 48.3.3 runtime shape: dir(outer) > n1c(slot) > gl_(wrapper/FrameLayout) > jz7(author). */
    private inner class Shape {
        val outer = vertical(exact.outer)
        val slot = vertical(exact.slot)
        val wrapper = FrameLayout(activity).apply { id = exact.wrapper }
        val author = FrameLayout(activity).apply { id = exact.author }
        val strip = horizontal(exact.strip)
        val title = TextView(activity).apply { id = exact.nickname; text = "host creator" }
        val native = TextView(activity).apply { id = exact.nativeTime; text = "native relative time" }
        init {
            strip.addView(title); strip.addView(native); author.addView(strip)
            wrapper.addView(author); slot.addView(wrapper)
            outer.addView(slot)
            activity.setContentView(outer)
        }
        fun addCaption(): TextView {
            val caption = vertical(exact.caption)
            val descWrapper = FrameLayout(activity).apply { id = exact.wrapper }
            val description = TextView(activity).apply { id = exact.description; text = "caption" }
            caption.addView(description); descWrapper.addView(caption); slot.addView(descWrapper)
            return description
        }
    }

    @Test fun exactMemberShapeSelectsThePinned4833Layout() {
        assertEquals(exact, PublishMetadataLayoutSpec.forAbi(HostSymbols.HOST_4833_IDENTITY,
            "pu", "c2", "Kn", "LLJZIJLIL", "LLJZ", "LLLI"))
        assertEquals(PublishMetadataLayoutSpec.LEGACY, PublishMetadataLayoutSpec.forAbi(HostSymbols.HOST_4833_IDENTITY,
            "tt", "d2", "Zn", "LLJLL", "LLJLILLLLZIIL", "LLL"))
        assertEquals(PublishMetadataLayoutSpec.LEGACY, PublishMetadataLayoutSpec.forAbi("unknown-musically-build",
            "pu", "c2", "Kn", "LLJZIJLIL", "LLJZ", "LLLI"))
    }

    @Test fun blankCaptionStillFindsTheRuntimeSlotAndAuthorHost() {
        val shape = Shape()
        assertEquals(shape.slot, PublishMetadataRow.runtimeSlot(shape.author, exact))
        val host = PublishMetadataRow.resolveAuthorHost(shape.author, exact)
        assertNotNull(host)
        assertSame(shape.slot, host!!.parent)
        assertEquals(shape.slot.indexOfChild(shape.wrapper) + 1, shape.slot.indexOfChild(host))
    }

    @Test fun blankCaptionCellContentKeepsAuthorAndDropsNoNativeMembers() {
        val shape = Shape()
        val content = PublishMetadataRow.resolve4833CellContent(shape.author, exact)
        assertNotNull(content)
        assertNull(content!!.caption)
        assertSame(shape.author, content.author)
        assertSame(shape.title, content.nickname)
        assertSame(shape.native, content.nativeTime)
    }

    @Test fun captionCellContentIsResolvedThroughTheShared4833Wrapper() {
        val shape = Shape()
        val description = shape.addCaption()
        val content = PublishMetadataRow.resolve4833CellContent(shape.author, exact)
        assertNotNull(content)
        assertSame(description.parent, content!!.caption)
        assertEquals(shape.slot, PublishMetadataRow.runtimeSlot(shape.author, exact))
    }

    @Test fun aDifferentWrapperTypeIsRejectedInsteadOfPromoted() {
        val shape = Shape()
        val wrong = horizontal(exact.wrapper)
        (shape.wrapper as ViewGroup).removeView(shape.author)
        wrong.addView(shape.author)
        shape.slot.addView(wrong)
        // Remove the original empty wrapper so the slot keeps one author wrapper.
        shape.slot.removeView(shape.wrapper)
        assertNull(PublishMetadataRow.runtimeSlot(shape.author, exact))
    }
}
