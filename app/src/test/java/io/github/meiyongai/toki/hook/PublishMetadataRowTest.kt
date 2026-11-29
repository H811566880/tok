package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.FrameLayout
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PublishMetadataRowTest {
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun combinedStyleDoesNotChangeHostDescription() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = android.widget.TextView(activity).apply { id = 2131370170; text = "host description"; setTextColor(android.graphics.Color.MAGENTA) }
        root.addView(description)
        activity.setContentView(root)
        val controller = PublishMetadataRow(root)
        controller.bind(1700000000, "JP")
        fun config(rainbow: Boolean, opacity: String) = ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_rainbow" to rainbow, "publish_time_color" to "#448AFF", "publish_metadata_opacity" to opacity))
        controller.configure(config(true, "38"))
        val metadata = controller.row.getChildAt(0) as android.widget.TextView
        assertEquals(android.widget.LinearLayout.VERTICAL, controller.row.orientation)
        assertEquals(2, controller.row.childCount)
        // Exercise the attached window hierarchy with a realistic viewport. fitLines
        // deliberately keeps the labels separate until layout supplies a row width.
        val decor = activity.window.decorView
        repeat(2) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 1080, 1920)
            decor.viewTreeObserver.dispatchOnPreDraw()
        }
        assertTrue(controller.row.isAttachedToWindow)
        assertTrue(controller.row.width > 0)
        assertEquals(1, metadata.maxLines)
        assertNull(metadata.ellipsize)
        assertTrue(metadata.text.toString().contains(" · "))
        assertEquals(View.GONE, controller.row.getChildAt(1).visibility)
        assertTrue((metadata.text as android.text.Spanned).getSpans(0, metadata.length(), android.text.style.ForegroundColorSpan::class.java).isNotEmpty())
        assertEquals(0.38f, controller.row.alpha, 0f)
        assertEquals(android.graphics.Color.MAGENTA, description.currentTextColor)
        assertEquals("host description", description.text.toString())
        controller.configure(config(false, "81"))
        assertEquals(android.graphics.Color.parseColor("#448AFF"), metadata.currentTextColor)
        assertEquals(0.81f, controller.row.alpha, 0f)
        assertEquals(android.graphics.Color.MAGENTA, description.currentTextColor)
        assertFalse(ConfigSchema.booleanDefault("publish_metadata_rainbow"))
        ConfigSchema.validate(mapOf("publish_metadata_rainbow" to true))
        controller.close()
        assertEquals(1f, description.alpha, 0f)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun wideLayoutKeepsTimestampFlagAndLocalizedCountryOnOneLine() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val caption = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; id = 2131368691 }
        caption.addView(android.widget.TextView(activity).apply { id = 2131370170; text = "caption" })
        activity.setContentView(caption)
        val controller = PublishMetadataRow(caption)
        controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_locale" to "zh-Hans")))
        controller.bind(1700000000, "UA")
        controller.row.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        controller.row.layout(0, 0, 600, controller.row.measuredHeight)
        val time = controller.row.getChildAt(0) as android.widget.TextView
        val region = controller.row.getChildAt(1) as android.widget.TextView
        assertTrue(time.text.toString().contains("🇺🇦 乌克兰"))
        assertEquals(View.GONE, region.visibility)
        assertEquals(1, time.lineCount)
        assertEquals(1, time.maxLines)
        assertEquals(0, time.layout.getEllipsisCount(0))
        controller.close()
    }
    @Test fun reuseDisableAndDestructionRestoreHost() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL; alpha = 0f }
        val block = FrameLayout(activity)
        block.addView(View(activity).apply { id = 2131370170 })
        root.addView(block)
        activity.setContentView(root)
        val row = PublishMetadataRow(root)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_opacity" to "62")))
        row.bind(1700000000)
        assertEquals(2, root.childCount)
        assertEquals(0.62f, row.row.alpha, 0f)
        assertEquals(0f, root.alpha, 0f)
        assertTrue(root.getChildAt(1).contentDescription.toString().contains("2023"))
        row.bind(1700000000, "JP")
        assertTrue(root.getChildAt(1).contentDescription.toString().contains("🇯🇵 Japan"))
        assertEquals(2, row.row.childCount)
        assertTrue(row.row.getChildAt(0) is android.widget.TextView)
        assertEquals(android.widget.LinearLayout.VERTICAL, row.row.orientation)
        assertEquals("🇵🇭 菲律宾", PublishMetadataRow.formatRegion("PH", "zh-Hans"))
        assertEquals("🇧🇷 Brasil", PublishMetadataRow.formatRegion("BR", "pt-BR"))
        assertNull(PublishMetadataRow.formatRegion("", "zh-Hans"))
        assertNull(PublishMetadataRow.formatRegion("USA", "en"))
        row.bind(null, null)
        assertNull(root.getChildAt(1).contentDescription)
        assertEquals(0, root.getChildAt(1).layoutParams.height)
        row.bind(1800000000)
        row.configure(null)
        assertNull(root.getChildAt(1).contentDescription)
        row.close(); row.close()
        assertEquals(1, root.childCount)
        assertSame(block, root.getChildAt(0))
    }
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun narrowCaptionWrapsFullCountryAndNeverFadesLikesCommentsOrShare() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val scene = LinearLayout(activity)
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = android.widget.TextView(activity).apply { id = 2131370170; text = "caption" }
        caption.addView(description)
        scene.addView(caption)
        val likes = View(activity).apply { alpha = 0.91f }
        val comments = View(activity).apply { alpha = 0.82f }
        val share = View(activity).apply { alpha = 0.73f }
        listOf(likes, comments, share).forEach { scene.addView(it) }
        activity.setContentView(scene)
        val controller = PublishMetadataRow(caption)
        controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_locale" to "zh-Hans", "publish_metadata_opacity" to "38")))
        controller.bind(1700000000, "UA")
        val metadata = controller.row.getChildAt(0) as android.widget.TextView
        controller.row.measure(View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        controller.row.layout(0, 0, 80, controller.row.measuredHeight)
        val regionLine = controller.row.getChildAt(1) as android.widget.TextView
        // Explicitly lay out children in this detached-row fixture: parent layout callbacks
        // cannot run until it participates in a window, but TextView lineCount needs layout.
        metadata.measure(View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        metadata.layout(0, 0, 80, metadata.measuredHeight)
        regionLine.measure(View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        regionLine.layout(0, metadata.measuredHeight, 80, metadata.measuredHeight + regionLine.measuredHeight)
        assertEquals(PublishMetadataRow.format(1700000000), metadata.text.toString())
        assertEquals(1, metadata.lineCount)
        assertEquals("🇺🇦 乌克兰", regionLine.text.toString())
        assertEquals(1, regionLine.lineCount)
        assertEquals(1, metadata.maxLines)
        assertEquals(Int.MAX_VALUE, regionLine.maxLines)
        assertNull(regionLine.ellipsize)
        assertEquals(0, metadata.layout.getEllipsisCount(0))
        for (line in 0 until regionLine.lineCount) assertEquals(0, regionLine.layout.getEllipsisCount(line))
        assertEquals(0.38f, description.alpha, 0f)
        assertEquals(0.91f, likes.alpha, 0f)
        assertEquals(0.82f, comments.alpha, 0f)
        assertEquals(0.73f, share.alpha, 0f)
        assertEquals(1f, scene.alpha, 0f)
        controller.close()
        assertEquals(1f, description.alpha, 0f)
    }
    @Test fun spacerFollowsActualDescriptionNotAssumedIndexDuringRelayout() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val author = View(activity)
        val description = android.widget.TextView(activity).apply { id = 2131370170; text = "description" }
        val footer = View(activity)
        caption.addView(author); caption.addView(description); caption.addView(footer)
        activity.setContentView(caption)
        val controller = PublishMetadataRow(caption)
        controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true)))
        controller.bind(1700000000, "UA")
        val spacer = caption.getChildAt(2)
        assertSame(description, caption.getChildAt(1))
        assertSame(footer, caption.getChildAt(3))
        for (height in listOf(400, 640, 320)) {
            caption.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            caption.layout(0, 0, 320, height)
            caption.viewTreeObserver.dispatchOnPreDraw()
            assertSame(spacer, caption.getChildAt(caption.indexOfChild(description) + 1))
            assertTrue(spacer.top >= description.bottom)
            assertEquals(spacer.top, controller.row.top)
        }
        controller.close()
    }
    @Test fun nativeTimestampVisibilityIsScopedAndRestoredWhenDisabled() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = android.widget.TextView(activity).apply { id = 2131370170; text = "caption" }
        val nativeTime = android.widget.TextView(activity).apply { id = 98765; text = "2h ago" }
        val unrelated = android.widget.TextView(activity).apply { id = 98766; text = "comment time" }
        caption.addView(description); caption.addView(nativeTime); caption.addView(unrelated)
        activity.setContentView(caption)
        val row = PublishMetadataRow(caption)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true)))
        row.setNativeRelativeTimes(listOf(nativeTime))
        assertEquals(View.GONE, nativeTime.visibility)
        assertEquals(View.VISIBLE, unrelated.visibility)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to false)))
        assertEquals(View.VISIBLE, nativeTime.visibility)
        assertEquals(View.VISIBLE, unrelated.visibility)
        row.close()
    }
    @Test fun noCaptionRootIsResolvedAndMetadataAppendsAfterAuthor() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val author = android.widget.TextView(activity).apply { text = "author" }
        root.addView(author)
        activity.setContentView(root)
        assertSame(root, PublishMetadataRow.resolveContainer(root))
        assertSame(root, PublishMetadataRow.resolveContainer(author))
        val controller = PublishMetadataRow(root)
        controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true)))
        controller.bind(1700000000, "JP")
        assertSame(author, root.getChildAt(0))
        assertSame(controller.row, root.getChildAt(1))
        assertEquals(View.VISIBLE, controller.row.visibility)
        assertTrue(controller.row.contentDescription.toString().contains("2023"))
        repeat(5) { root.viewTreeObserver.dispatchOnPreDraw() }
        assertEquals(2, root.childCount)
        assertSame(controller.row, root.getChildAt(1))
        controller.close()
    }
    @Test fun emptyVerifiedRootDoesNotAnchorToItselfOrAcceptActivityRoot() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val outer = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.setContentView(outer)
        assertNull(PublishMetadataRow.resolveContainer(outer))
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        outer.addView(root)
        val controller = PublishMetadataRow(root)
        controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true)))
        controller.bind(1700000000)
        repeat(5) { root.viewTreeObserver.dispatchOnPreDraw() }
        assertEquals(1, root.childCount)
        assertSame(controller.row, root.getChildAt(0))
        controller.close()
    }
    @Test fun captionRemountAndLikePlaceholderRelayoutKeepOneInFlowRow() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val old = android.widget.TextView(activity).apply { id = 2131370170; text = "before" }
        root.addView(old)
        activity.setContentView(root)
        val controller = PublishMetadataRow(root)
        controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true)))
        controller.bind(1700000000)
        // Like/reuse replaces the caption subtree and inserts a quick-comment placeholder.
        root.removeView(old)
        val fresh = android.widget.TextView(activity).apply { id = 2131370170; text = "after"; textSize = 19f }
        root.addView(fresh)
        val placeholder = View(activity)
        root.addView(placeholder)
        repeat(5) {
            root.viewTreeObserver.dispatchOnPreDraw()
            controller.bind(1700000000)
            assertSame(controller.row, root.getChildAt(root.indexOfChild(fresh) + 1))
            assertTrue(root.indexOfChild(controller.row) < root.indexOfChild(placeholder))
            assertEquals(3, root.childCount)
        }
        assertEquals(fresh.textSize, (controller.row.getChildAt(0) as android.widget.TextView).textSize, 0f)
        root.removeView(fresh)
        root.viewTreeObserver.dispatchOnPreDraw()
        assertSame(controller.row, root.getChildAt(root.childCount - 1))
        assertEquals(View.VISIBLE, controller.row.visibility)
        controller.close()
    }
    @Test fun descAndCellOwnersShareOneRowAndLatestBindWinsUntilContainerDisposal() {
        PublishMetadataHook.disposeRows()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = android.widget.TextView(activity).apply { id = 2131370170; text = "caption" }
        root.addView(description)
        activity.setContentView(root)
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_opacity" to "62"))
        val descOwner = Any(); val cellOwner = Any()
        val desc = PublishMetadataHook.ensureForOwner(descOwner, root, config, 1700000000, "JP")
        val cell = PublishMetadataHook.ensureForOwner(cellOwner, root, config, 1800000000, "UA")
        assertSame(desc, cell)
        assertEquals(2, root.childCount)
        assertTrue(cell.row.contentDescription.toString().contains(PublishMetadataRow.format(1800000000)!!))
        assertTrue(cell.row.contentDescription.toString().contains("🇺🇦"))
        // Late onViewCreated must not blank a timestamp already provided by cell bind.
        assertSame(cell, PublishMetadataHook.ensureForOwner(descOwner, root, config, null, null, update = false))
        assertTrue(cell.row.contentDescription.toString().contains("🇺🇦"))
        PublishMetadataHook.releaseOwner(descOwner)
        assertSame(root, cell.row.parent)
        PublishMetadataHook.releaseOwner(cellOwner)
        assertSame(root, cell.row.parent)
        // Recycled content updates the existing child rather than creating a second one.
        assertSame(cell, PublishMetadataHook.ensureForOwner(cellOwner, root, config, 1900000000, "BR"))
        repeat(5) {
            root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            root.layout(0, 0, 600, root.measuredHeight)
            root.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(2, root.childCount)
            assertSame(cell.row, root.getChildAt(1))
            assertTrue(cell.row.top >= description.bottom)
            assertEquals(0f, cell.row.translationY, 0f)
        }
        // Real content detach owns row lifecycle, not either individual owner.
        activity.setContentView(View(activity))
        assertNull(cell.row.parent)
        assertEquals(1f, description.alpha, 0f)
        assertEquals(1, root.childCount)
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
    }
    @Test fun captionlessCellAndGeneratedChildRecoveryNeverDuplicateMetadata() {
        PublishMetadataHook.disposeRows()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val hostTag = Any(); root.tag = hostTag
        activity.setContentView(root)
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        // Simulate a child already present before registry discovery.
        val existing = PublishMetadataRow(root)
        val duplicate = PublishMetadataRow(root)
        val row = PublishMetadataHook.ensureForOwner(Any(), root, config, 1700000000, "JP")
        assertSame(existing, row)
        assertNull(duplicate.row.parent)
        assertSame(hostTag, root.tag)
        assertSame(root, PublishMetadataRow.resolveContainer(root))
        assertEquals(1, root.childCount)
        assertEquals(View.VISIBLE, row.row.visibility)
        assertTrue(row.row.contentDescription.toString().contains(PublishMetadataRow.format(1700000000)!!))
        repeat(5) { root.viewTreeObserver.dispatchOnPreDraw(); assertEquals(1, root.childCount) }
        PublishMetadataHook.disposeRows()
        assertEquals(0, root.childCount)
        assertSame(hostTag, root.tag)
        assertFalse(row.owns(root))
    }
    @Test fun authorThenDescriptionForSameVideoRetiresFallbackAndLeavesOneRow() {
        PublishMetadataHook.disposeRows()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val scene = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val authorParent = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val author = android.widget.TextView(activity).apply { text = "creator" }
        authorParent.addView(author); scene.addView(authorParent)
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        caption.addView(android.widget.TextView(activity).apply { id = 2131370170; text = "caption" })
        scene.addView(caption); activity.setContentView(scene)
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        val aid = "verified-aweme-1"
        val authorOwner = Any(); val descriptionOwner = Any()
        val fallback = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        PublishMetadataRow.markAuthorFallback(fallback); authorParent.addView(fallback)
        val first = PublishMetadataHook.ensureAuthorForOwner(authorOwner, fallback, config, 1700000000, "JP", aid)!!
        assertSame(fallback, first.row.parent)
        val shared = PublishMetadataHook.ensureForOwner(descriptionOwner, caption, config, null, null, update = false, videoAid = aid)
        assertEquals(1700000000L to "JP", shared.snapshot())
        assertEquals(View.VISIBLE, shared.row.visibility)
        assertTrue(shared.row.contentDescription.toString().contains("🇯🇵"))
        assertNotSame(first, shared)
        assertNull(first.row.parent)
        assertNull(fallback.parent)
        assertSame(caption, shared.row.parent)
        assertTrue(PublishMetadataHook.hasDescriptionRow(aid))
        assertFalse(PublishMetadataHook.shouldUseAuthorFallback(aid, false))
        assertEquals(1, (0 until caption.childCount).count { caption.getChildAt(it).tag is PublishMetadataRow })
        assertSame(shared, PublishMetadataHook.ensureForOwner(descriptionOwner, caption, config, null, null, videoAid = aid))
        assertEquals(null to null, shared.snapshot())
        assertEquals(View.GONE, shared.row.visibility)
        assertNull(shared.row.contentDescription)
        PublishMetadataHook.disposeRows()
    }

    @Test fun descriptionFirstNeverCreatesSecondAuthorRowAndBlankCaptionUsesSingleFallback() {
        PublishMetadataHook.disposeRows()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val scene = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val authorParent = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        authorParent.addView(android.widget.TextView(activity).apply { text = "creator" }); scene.addView(authorParent)
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        caption.addView(android.widget.TextView(activity).apply { id = 2131370170; text = "" }); scene.addView(caption)
        activity.setContentView(scene)
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        val aid = "verified-aweme-2"
        val desc = PublishMetadataHook.ensureForOwner(Any(), caption, config, 1700000000, null, videoAid = aid)
        assertFalse(PublishMetadataHook.shouldUseAuthorFallback(aid, false))
        assertNull(PublishMetadataHook.ensureAuthorForOwner(Any(), LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; PublishMetadataRow.markAuthorFallback(this)
        }, config, 1700000000, null, aid))
        assertSame(caption, desc.row.parent)
        assertEquals(1, (0 until caption.childCount).count { caption.getChildAt(it).tag is PublishMetadataRow })
        assertTrue(PublishMetadataHook.shouldUseAuthorFallback("verified-aweme-blank", false))
        assertFalse(PublishMetadataHook.shouldUseAuthorFallback("verified-aweme-captioned", true))
        PublishMetadataHook.disposeRows()
    }

    @Test fun authorOnlyFallbackStaysPopulatedUntilItsContainerDetaches() {
        PublishMetadataHook.disposeRows()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val parent = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val author = android.widget.TextView(activity).apply { id = 2131400082; text = "creator" }
        parent.addView(author); activity.setContentView(parent)
        val host = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        PublishMetadataRow.markAuthorFallback(host); parent.addView(host)
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        val owner = Any(); val aid = "author-only"
        val row = PublishMetadataHook.ensureAuthorForOwner(owner, host, config, 1700000000, "JP", aid)!!
        repeat(5) {
            assertSame(row, PublishMetadataHook.ensureAuthorForOwner(owner, host, config, 1700000000, "JP", aid))
            assertEquals(1, host.childCount)
            assertEquals(View.VISIBLE, row.row.visibility)
            assertEquals(1700000000L to "JP", row.snapshot())
        }
        assertNull(PublishMetadataRow.resolveContainer(author))
        assertTrue(row.row.contentDescription.toString().contains(PublishMetadataRow.format(1700000000)!!))
        assertTrue(row.row.contentDescription.toString().contains("🇯🇵"))
        assertEquals(2, parent.childCount)
        PublishMetadataHook.disposeRows()
        assertEquals(1, parent.childCount)
        assertSame(author, parent.getChildAt(0))
        assertNull(host.parent)
    }

    @Test fun adjacentMountedVideoDoesNotBorrowAnotherCaption() {
        PublishMetadataHook.disposeRows()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val scene = LinearLayout(activity)
        val first = LinearLayout(activity)
        val second = LinearLayout(activity)
        scene.addView(first); scene.addView(second); activity.setContentView(scene)
        fun author(parent: LinearLayout) = android.widget.TextView(activity).apply {
            id = 2131400082; text = "same creator"; parent.addView(this)
        }
        author(first)
        val otherAuthor = author(second)
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        first.addView(caption)
        assertSame(caption, PublishMetadataRow.resolveContainer(caption))
        assertNull(PublishMetadataRow.resolveContainer(otherAuthor))
        val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        val row = PublishMetadataHook.ensureForOwner(Any(), caption, config, 1700000000, "JP", videoAid = "first-video")
        val host = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        PublishMetadataRow.markAuthorFallback(host); second.addView(host)
        val fallback = PublishMetadataHook.ensureAuthorForOwner(Any(), host, config, 1800000000, "UA", "second-video")!!
        assertEquals(1700000000L to "JP", row.snapshot())
        assertEquals(1800000000L to "UA", fallback.snapshot())
        assertEquals(View.VISIBLE, row.row.visibility)
        assertEquals(View.VISIBLE, fallback.row.visibility)
        assertSame(caption, row.row.parent)
        assertSame(host, fallback.row.parent)
        PublishMetadataHook.disposeRows()
    }

    @Test fun timestampsAndSchemaRejectInvalidInputs() {
        assertNull(PublishMetadataRow.format(null))
        assertNull(PublishMetadataRow.format(0))
        assertNull(PublishMetadataRow.format(Long.MAX_VALUE))
        assertFalse(ConfigSchema.booleanDefault("publish_metadata_enabled"))
        for (bad in listOf("#80FFFFFF", "blue", "#ZZZZZZ")) {
            assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("publish_time_color" to bad)) }
        }
        assertThrows(IllegalArgumentException::class.java) { ConfigSchema.validate(mapOf("publish_metadata_opacity" to "101")) }
        val requested = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        assertFalse(HostFeaturePlan(ConfigSnapshot(emptyMap())).apply(requested).boolean("publish_metadata_enabled"))
        assertTrue("PublishMetadataHook" in HostFeaturePlan(requested).adaptedFeatures)
        assertTrue(HostSymbol.VIDEO_CELL in HostFeaturePlan(requested).symbols)
    }
}

