package io.github.meiyongai.toki.hook

import android.app.Activity
import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot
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
class PublishMetadata4813LayoutTest {
    private val exact = PublishMetadataLayoutSpec.EXACT_4813
    private val legacy = PublishMetadataLayoutSpec.LEGACY
    private val exact4823 = PublishMetadataLayoutSpec.EXACT_4823
    private lateinit var activity: Activity
    private val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_locale" to "en"))
    @Before fun setUp() {
        PublishMetadataHook.disposeRows()
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
    }
    @After fun tearDown() { PublishMetadataHook.disposeRows(); activity.finish() }
    private fun vertical(id: Int) = LinearLayout(activity).apply { this.id = id; orientation = LinearLayout.VERTICAL }
    private fun horizontal(id: Int) = LinearLayout(activity).apply { this.id = id; orientation = LinearLayout.HORIZONTAL }
    private inner class Shape(val ids: PublishMetadataLayoutSpec = exact, carrierMode: Boolean = false) {
        val outer = vertical(ids.outer)
        val slot = vertical(ids.slot)
        val wrapper = horizontal(ids.wrapper)
        val author = FrameLayout(activity).apply { id = ids.author }
        val strip = horizontal(ids.strip)
        val title = TextView(activity).apply { id = ids.nickname; text = "host creator" }
        val native = TextView(activity).apply { id = ids.nativeTime; text = "native relative time" }
        val descWrapper = FrameLayout(activity).apply { id = ids.wrapper; visibility = View.GONE }
        val caption = vertical(ids.caption)
        val carrier = horizontal(ids.carrier)
        init {
            strip.addView(title); strip.addView(native); author.addView(strip)
            wrapper.addView(author)
            if (carrierMode) { carrier.addView(wrapper); slot.addView(carrier) } else slot.addView(wrapper)
            descWrapper.addView(caption); slot.addView(descWrapper); outer.addView(slot)
            activity.setContentView(outer)
        }
        fun moveNative() {
            (native.parent as ViewGroup).removeView(native)
            carrier.addView(native)
        }
    }
    private class BoundaryRecyclerView(activity: Activity) : FrameLayout(activity)
    private fun generated(root: ViewGroup) = (0 until root.childCount).count { root.getChildAt(it).tag is PublishMetadataRow }

    @Test fun exact4823NamesAndBoundedRootsAreNotGuessedOrCrossed() {
        assertEquals(exact4823, PublishMetadataLayoutSpec.forAbi(HostSymbols.HOST_4823_IDENTITY, "tt", "d2", "Zn", "LLJLL", "LLJLILLLLZIIL", "LLLF"))
        assertNotEquals(exact, exact4823)
        val videoDesc = vertical(exact4823.caption).apply {
            addView(TextView(activity).apply { id = exact4823.description; text = "caption" })
            repeat(300) { addView(View(activity)) }
        }
        assertSame(videoDesc, PublishMetadataRow.resolveContainer(videoDesc, exact4823))
        val authorLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            id = exact4823.author
            addView(TextView(activity).apply { id = exact4823.nativeTime; text = "native time" })
            repeat(300) { addView(View(activity)) }
        }
        assertSame(authorLayout.getChildAt(0), PublishMetadataRow.resolveNativeTime(authorLayout, exact4823))
        assertNull(PublishMetadataRow.resolveContainer(authorLayout, exact4823))
        val parent = FrameLayout(activity).apply { addView(videoDesc); addView(authorLayout) }
        assertNull("do not promote across sibling roots to a shared feed parent",
            PublishMetadataRow.resolveContainer(parent, exact4823))
    }

    @Test fun exact4833CaptionAndAuthorFallbackUsePinnedFieldsAndShape() {
        val spec = PublishMetadataLayoutSpec.EXACT_4833
        assertEquals(spec, PublishMetadataLayoutSpec.forAbi(HostSymbols.HOST_4833_IDENTITY,
            "pu", "c2", "Kn", "LLJZIJLIL", "LLJZ", "LLLI"))
        val caption = vertical(spec.caption).apply {
            addView(TextView(activity).apply { id = spec.description; text = "caption" })
        }
        assertSame(caption, PublishMetadataRow.resolveContainer(caption, spec))

        val outer = vertical(spec.outer)
        val slot = vertical(spec.slot)
        outer.addView(slot)
        // Runtime evidence: jz7 -> gl_ (05Xf/FrameLayout) -> n1c -> dir.
        // An empty caption shares gl_ with author; it is not a direct n1c child.
        val author = FrameLayout(activity).apply { id = spec.author }
        val strip = horizontal(spec.strip)
        val title = TextView(activity).apply { id = spec.nickname; text = "creator" }
        val native = TextView(activity).apply { id = spec.nativeTime; text = "native time" }
        strip.addView(title); strip.addView(native); author.addView(strip)
        val wrapper = LinearLayout(activity).apply { id = spec.wrapper }
        wrapper.addView(author)
        val captionWrapper = FrameLayout(activity).apply {
            id = spec.wrapper; visibility = View.GONE; addView(caption)
        }
        slot.addView(wrapper); slot.addView(captionWrapper)
        val cell = FrameLayout(activity).apply { addView(outer) }
        cell.addView(BoundaryRecyclerView(activity).apply {
            addView(FrameLayout(activity).apply { id = spec.author })
        })
        val resolved = PublishMetadataRow.resolve4833CellContent(cell, spec)
        assertNotNull(resolved)
        assertSame(author, resolved?.author)
        assertSame(title, resolved?.nickname)
        assertSame(native, resolved?.nativeTime)
        assertSame(slot, PublishMetadataRow.runtimeSlot(author, spec))
        assertSame(slot, PublishMetadataRow.runtimeSlot(caption, spec))
        activity.setContentView(cell)
        val chain = generateSequence<View>(author) { it.parent as? View }.joinToString(">") {
            "${it.id}:${it.visibility}:${it.javaClass.simpleName}"
        }
        val host = PublishMetadataRow.resolveAuthorHost(author, spec)
        assertNotNull("host resolution failed: ${PublishMetadataRow.rejectionSummary(author, spec)} chain=$chain", host)
        assertSame(slot, host?.parent)
        assertTrue(PublishMetadataRow.isAuthorFallback(host!!))
        assertEquals(1, slot.indexOfChild(host))
        assertEquals("creator", title.text.toString())
        outer.id = 0x7f0a09d5
        assertNull(PublishMetadataRow.runtimeSlot(author, spec))
        outer.id = spec.outer
        wrapper.removeView(author); slot.addView(author)
        assertNull("direct jz7 without the verified gl_ wrapper must not mount",
            PublishMetadataRow.runtimeSlot(author, spec))
    }

    @Test fun exact4833EmptyCaptionSharesGlWrapperWithAuthor() {
        val spec = PublishMetadataLayoutSpec.EXACT_4833
        val outer = vertical(spec.outer)
        val slot = vertical(spec.slot)
        val authorWrapper = LinearLayout(activity).apply { id = spec.wrapper }
        outer.addView(slot); slot.addView(authorWrapper)
        val author = FrameLayout(activity).apply { id = spec.author }
        val strip = horizontal(spec.strip)
        val title = TextView(activity).apply { id = spec.nickname; text = "creator" }
        val native = TextView(activity).apply { id = spec.nativeTime; text = "native" }
        strip.addView(title); strip.addView(native); author.addView(strip)
        authorWrapper.addView(author)
        val caption = vertical(spec.caption).apply {
            addView(TextView(activity).apply { id = spec.description; text = "" })
        }
        // Runtime confirmed two sibling gl_ instances: 08Z3 contains jz7;
        // the separately inflated 05Xf contains blc and is GONE.
        val captionWrapper = FrameLayout(activity).apply { id = spec.wrapper; visibility = View.GONE }
        captionWrapper.addView(caption); slot.addView(captionWrapper)
        activity.setContentView(outer)
        assertNotNull(PublishMetadataRow.runtimeSlot(author, spec))
        val host = PublishMetadataRow.resolveAuthorHost(author, spec)
        assertNotNull("author sibling gl_ host rejected", host)
        assertSame(slot, host?.parent)
        assertEquals(slot.indexOfChild(authorWrapper) + 1, slot.indexOfChild(host))
    }

    @Test fun exact4833AuthorFallbackDoesNotBypassHiddenHost() {
        val spec = PublishMetadataLayoutSpec.EXACT_4833
        val root = FrameLayout(activity)
        val dir = vertical(spec.outer)
        val n1c = vertical(spec.slot)
        val gl = LinearLayout(activity).apply { id = spec.wrapper }
        root.addView(dir); dir.addView(n1c); n1c.addView(gl)
        val author = FrameLayout(activity).apply { id = spec.author }
        val strip = horizontal(spec.strip)
        val title = TextView(activity).apply { id = spec.nickname; text = "creator" }
        val native = TextView(activity).apply { id = spec.nativeTime; text = "native" }
        strip.addView(title); strip.addView(native); author.addView(strip)
        gl.addView(author)
        activity.setContentView(root)
        assertNotNull(PublishMetadataRow.resolveAuthorHost(author, spec))
        gl.visibility = View.GONE
        assertNull(PublishMetadataRow.resolveAuthorHost(author, spec))
    }

    @Test fun exact4833PhotoAcceptsNativeTimeOnlyInVerifiedAuthorWrapper() {
        val spec = PublishMetadataLayoutSpec.EXACT_4833
        val outer = vertical(spec.outer)
        val slot = vertical(spec.slot)
        val wrapper = horizontal(spec.wrapper)
        val author = FrameLayout(activity).apply { id = spec.author }
        val strip = horizontal(spec.strip)
        val title = TextView(activity).apply { id = spec.nickname; text = "photo creator" }
        val native = TextView(activity).apply { id = spec.nativeTime; text = "11 minutes ago" }
        val caption = vertical(spec.caption).apply {
            visibility = View.GONE
            addView(TextView(activity).apply { id = spec.description; text = "" })
        }
        val captionWrapper = FrameLayout(activity).apply { id = spec.wrapper; visibility = View.GONE }
        strip.addView(title); author.addView(strip)
        wrapper.addView(author); wrapper.addView(native)
        captionWrapper.addView(caption)
        slot.addView(wrapper); slot.addView(captionWrapper); outer.addView(slot)
        val cell = FrameLayout(activity).apply { addView(outer) }
        activity.setContentView(cell)

        val content = PublishMetadataRow.resolve4833CellContent(cell, spec)
        assertNotNull(content)
        assertSame(native, content?.nativeTime)
        assertSame(slot, PublishMetadataRow.exact4833PhotoSlot(author, native, spec))
        assertTrue("verified photo author remains bound when its blank caption is a sibling",
            PublishMetadataHook.exactPhotoOwnerMatches(cell, author, native, spec))
        assertFalse("an unrelated cell must not claim the verified photo author",
            PublishMetadataHook.exactPhotoOwnerMatches(FrameLayout(activity), author, native, spec))
        assertSame(slot, PublishMetadataRow.runtimeSlot(author, spec))
        val host = PublishMetadataRow.resolveAuthorHost(author, spec)
        assertNotNull(host)
        assertSame(wrapper.parent, host?.parent)
        assertSame(wrapper, native.parent)

        val foreignWrapper = horizontal(spec.wrapper)
        (native.parent as ViewGroup).removeView(native)
        foreignWrapper.addView(native)
        assertNull(PublishMetadataRow.exact4833PhotoSlot(author, native, spec))
    }

    @Test fun exactCaptionMountRemountUpdateAndClearUseNewDescription() {
        val caption = vertical(exact.caption)
        val old = TextView(activity).apply { id = exact.description; text = "old caption"; alpha = 0.42f }
        caption.addView(old); activity.setContentView(caption)
        val owner = Any()
        val row = PublishMetadataHook.ensureForOwner(owner, caption, config, 1700000000, "JP", layout = exact)
        assertSame(caption, PublishMetadataRow.resolveContainer(old, exact))
        assertSame(row.row, caption.getChildAt(1)); assertSame(exact, row.layout)
        assertTrue(row.row.contentDescription.toString().contains("(JP) Japan"))
        caption.removeView(old)
        val fresh = TextView(activity).apply { id = exact.description; text = "fresh caption"; textSize = 23f; alpha = 0.63f }
        val tail = View(activity)
        caption.addView(fresh); caption.addView(tail)
        repeat(3) {
            assertSame(row, PublishMetadataHook.ensureForOwner(owner, caption, config, 1800000000, "UA", layout = exact))
            caption.viewTreeObserver.dispatchOnPreDraw()
            assertSame(row.row, caption.getChildAt(caption.indexOfChild(fresh) + 1))
            assertTrue(caption.indexOfChild(row.row) < caption.indexOfChild(tail))
            assertEquals(1, generated(caption))
        }
        assertEquals(fresh.textSize, (row.row.getChildAt(0) as TextView).textSize, 0f)
        assertEquals(1800000000L to "UA", row.snapshot())
        assertSame(row, PublishMetadataHook.ensureForOwner(owner, caption, config, null, null, layout = exact))
        assertEquals(null to null, row.snapshot()); assertEquals(View.GONE, row.row.visibility)
        assertNull(row.row.contentDescription); assertEquals(0, row.row.layoutParams.height)
        assertEquals("fresh caption", fresh.text.toString()); assertEquals(0.63f, fresh.alpha, 0f)
        assertEquals(0.42f, old.alpha, 0f)
        PublishMetadataHook.disposeRows(); assertNull(row.row.parent)
        assertEquals(2, caption.childCount); assertSame(fresh, caption.getChildAt(0))
    }

    @Test fun legacyDefaultsAcceptOnlyLegacyAndExplicit4813IsRequired() {
        val old = vertical(legacy.caption); old.addView(TextView(activity).apply { id = legacy.description })
        val fresh = vertical(exact.caption); fresh.addView(TextView(activity).apply { id = exact.description })
        assertSame(old, PublishMetadataRow.resolveContainer(old))
        assertNull(PublishMetadataRow.resolveContainer(fresh)); assertNull(PublishMetadataRow.resolveContainer(old, exact))
        val defaultRow = PublishMetadataRow(old)
        try { defaultRow.configure(config); defaultRow.bind(1700000000); assertSame(old, defaultRow.row.parent) }
        finally { defaultRow.close() }
        assertThrows(IllegalArgumentException::class.java) { PublishMetadataRow(fresh) }
        assertThrows(IllegalArgumentException::class.java) { PublishMetadataRow(old, layout = exact) }
        assertThrows(IllegalArgumentException::class.java) { PublishMetadataHook.ensureForOwner(Any(), fresh, config, 1700000000, null) }
        val explicit = PublishMetadataRow(fresh, layout = exact)
        try { explicit.configure(config); explicit.bind(1800000000); assertSame(fresh, explicit.row.parent) }
        finally { explicit.close() }
        val legacyShape = Shape(legacy)
        assertSame(legacyShape.slot, PublishMetadataRow.runtimeSlot(legacyShape.author))
        assertNull(PublishMetadataRow.runtimeSlot(legacyShape.author, exact))
        val newShape = Shape()
        assertNull(PublishMetadataRow.runtimeSlot(newShape.author))
        assertSame(newShape.slot, PublishMetadataRow.runtimeSlot(newShape.author, exact))
    }

    @Test fun exactNormalAndCarrierSlotsMountOnlyAfterVerifiedAuthorBlock() {
        for (carrierMode in listOf(false, true)) for (moved in listOf(false, true)) {
            if (moved && !carrierMode) continue
            PublishMetadataHook.disposeRows()
            val s = Shape(carrierMode = carrierMode)
            if (moved) s.moveNative()
            val nativeParent = s.native.parent; val nativeParams = s.native.layoutParams
            assertSame(s.slot, PublishMetadataRow.runtimeSlot(s.author, exact))
            assertSame(s.slot, PublishMetadataRow.runtimeSlot(s.caption, exact))
            assertSame(s.native, PublishMetadataRow.resolveNativeTime(s.slot, exact))
            assertTrue(PublishMetadataRow.sharesLocalTree(s.native, s.caption, exact))
            if (moved) assertSame(s.slot, PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, s.native, s.strip, exact))
            val host = PublishMetadataRow.resolveAuthorHost(s.author, exact)!!
            assertSame(s.slot, host.parent); assertTrue(PublishMetadataRow.isAuthorFallback(host))
            assertSame(host, PublishMetadataRow.resolveAuthorHost(s.author, exact))
            assertEquals(s.slot.indexOfChild(if (carrierMode) s.carrier else s.wrapper) + 1, s.slot.indexOfChild(host))
            val owner = Any()
            val row = PublishMetadataHook.ensureAuthorForOwner(owner, host, config, 1700000000, "JP", "slot-$carrierMode-$moved", exact)!!
            repeat(3) { assertSame(row, PublishMetadataHook.ensureAuthorForOwner(owner, host, config, 1700000000, "JP", "slot-$carrierMode-$moved", exact)) }
            assertSame(host, row.row.parent); assertEquals(1, host.childCount)
            assertSame(nativeParent, s.native.parent); assertSame(nativeParams, s.native.layoutParams)
            assertEquals("host creator", s.title.text.toString()); assertEquals(View.VISIBLE, s.native.visibility)
            s.descWrapper.visibility = View.VISIBLE
            assertSame(s.caption, PublishMetadataRow.resolveContainer(s.slot, exact))
            assertNull(PublishMetadataRow.resolveAuthorHost(s.author, exact))
        }
    }

    @Test fun reparentedAuthorRequiresTheSameOwnerFieldsAndCarrier() {
        val s = Shape(carrierMode = true); s.moveNative()
        assertSame(s.slot, PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, s.native, s.strip, exact))
        val foreign = Shape(carrierMode = true); foreign.moveNative()
        assertNull(PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, foreign.title, s.native, s.strip, exact))
        assertNull(PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, foreign.native, s.strip, exact))
        assertNull(PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, s.native, foreign.strip, exact))
        assertNull(PublishMetadataRow.reparentedAuthorSlot(s.author, foreign.wrapper, s.title, s.native, s.strip, exact))
        assertFalse(PublishMetadataRow.sharesLocalTree(s.native, foreign.caption, exact))
        assertNull(PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, s.native, s.strip))
        s.carrier.id = legacy.carrier
        assertNull(PublishMetadataRow.reparentedAuthorSlot(s.author, s.wrapper, s.title, s.native, s.strip, exact))
        assertNull(PublishMetadataRow.resolveAuthorHost(s.author, exact)); assertEquals(0, generated(s.slot))
    }

    @Test fun exactRuntimeRejectsMixedIdsWrongTypesDuplicatesAndListBoundaries() {
        for (fault in listOf("old-caption", "old-native", "old-wrapper", "old-slot", "old-outer", "old-author", "old-strip", "old-title",
            "wrong-title", "wrong-native", "wrong-caption", "duplicate-native", "duplicate-author", "duplicate-caption", "list", "window")) {
            val s = Shape()
            when (fault) {
                "old-caption" -> { s.caption.id = legacy.caption; s.descWrapper.visibility = View.VISIBLE }
                "old-native" -> s.native.id = legacy.nativeTime
                "old-wrapper" -> s.wrapper.id = legacy.wrapper
                "old-slot" -> s.slot.id = legacy.slot
                "old-outer" -> s.outer.id = legacy.outer
                "old-author" -> s.author.id = legacy.author
                "old-strip" -> s.strip.id = legacy.strip
                "old-title" -> s.title.id = legacy.nickname
                "wrong-title" -> { s.strip.removeView(s.title); s.strip.addView(FrameLayout(activity).apply { id = exact.nickname }) }
                "wrong-native" -> { s.strip.removeView(s.native); s.strip.addView(FrameLayout(activity).apply { id = exact.nativeTime }) }
                "wrong-caption" -> { s.descWrapper.removeView(s.caption); s.descWrapper.addView(FrameLayout(activity).apply { id = exact.caption }) }
                "duplicate-native" -> s.strip.addView(TextView(activity).apply { id = exact.nativeTime })
                "duplicate-author" -> s.slot.addView(FrameLayout(activity).apply { id = exact.author })
                "duplicate-caption" -> s.slot.addView(vertical(exact.caption))
                "list" -> s.slot.addView(BoundaryRecyclerView(activity))
                "window" -> s.slot.addView(FrameLayout(activity).apply { id = android.R.id.content })
            }
            val before = s.slot.childCount
            if (fault != "old-caption") assertNull(fault, PublishMetadataRow.runtimeSlot(s.author, exact))
            // A legacy caption is unknown, not a caption candidate for the 48.1.3 layout.
            if (fault in setOf("old-caption", "wrong-title", "wrong-native", "wrong-caption", "duplicate-native", "duplicate-author", "duplicate-caption", "list", "window"))
                assertNull(fault, PublishMetadataRow.resolveContainer(s.slot, exact))
            if (fault != "old-caption") assertNull(fault, PublishMetadataRow.resolveAuthorHost(s.author, exact))
            assertEquals(fault, before, s.slot.childCount); assertEquals(0, generated(s.slot))
            assertEquals("host creator", s.title.text.toString()); assertEquals("native relative time", s.native.text.toString())
        }
    }
    @Test fun renderPlacement4813KeepsNullCaptionGuardAndNeverWritesNickname() {
        val caption = vertical(exact.caption)
        val nickname = TextView(activity).apply { id = exact.nickname; text = "creator" }
        val owner = Any()
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, nickname, "guard", null, config, 1700000000, "JP", exact))
        assertEquals(0, caption.childCount)
        assertFalse(PublishMetadataHook.renderPlacement(owner, null, nickname, "guard", false, config, 1700000000, "JP", exact))
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, nickname, "guard", false, config, 1700000000, "JP", exact))
        assertEquals(1, generated(caption)); assertEquals("creator", nickname.text.toString())
    }

    @Test fun repeatedNarrowWideReflowUsesPublicSingleLineSetterForBothGenerations() {
        for (ids in listOf(legacy, exact)) {
            val caption = vertical(ids.caption)
            val description = TextView(activity).apply {
                id = ids.description; text = "host caption"; textSize = 18f
                maxLines = 2; alpha = 0.61f
            }
            caption.addView(description); activity.setContentView(caption)
            val row = PublishMetadataRow(caption, layout = ids)
            try {
                row.configure(config); row.bind(1700000000, "JP")
                val time = row.row.getChildAt(0) as TextView
                val region = row.row.getChildAt(1) as TextView
                val formatted = checkNotNull(PublishMetadataRow.format(1700000000))
                val width = maxOf(4096, kotlin.math.ceil(time.paint.measureText(formatted).toDouble()).toInt() * 4)
                for (available in listOf(0, width, 0, width)) {
                    row.row.measure(View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    val single = available > 0
                    assertEquals(if (single) 1 else Int.MAX_VALUE, time.maxLines)
                    assertEquals(single, time.transformationMethod is android.text.method.SingleLineTransformationMethod)
                    assertTrue(time.text.toString().startsWith(formatted))
                    assertNull(time.ellipsize); assertNull(region.ellipsize)
                    if (!single) {
                        assertEquals(formatted, time.text.toString())
                        assertEquals(View.VISIBLE, region.visibility)
                        assertEquals(Int.MAX_VALUE, region.maxLines)
                        assertTrue(region.text.toString().contains("(JP) Japan"))
                    }
                    assertEquals("host caption", description.text.toString())
                    assertEquals(2, description.maxLines); assertEquals(0.61f, description.alpha, 0f)
                    assertSame(caption, row.row.parent)
                }
            } finally { row.close() }
            assertEquals(1, caption.childCount); assertSame(description, caption.getChildAt(0))
        }
    }
}
