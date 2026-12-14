package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.TextView
import io.github.meiyongai.toki.model.LayoutOpacityRegion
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
// Full-width replacement tests must run inside a matching physical test display.
@Config(sdk = [35], qualifiers = "w1080dp-h1920dp-mdpi")
class PublishMetadataRowTest {
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun clockReservationCompactsOnlyWhenNecessaryAndRestoresFlagAndName() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        activity.setContentView(root)
        val row = PublishMetadataRow(root)
        row.bind(1700000000, "JP")
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true,
            "publish_metadata_locale" to "en", "publish_metadata_rainbow" to true)))
        frame(activity)
        val text = row.clockAnchor
        val full = text.text.toString()
        assertTrue(full.contains("Japan"))
        val token = Any()
        row.reserveClock(token, android.text.Layout.getDesiredWidth(text.text, text.paint).toInt() - 2)
        frame(activity)
        assertTrue(text.text.toString().contains("(JP)"))
        assertFalse(text.text.toString().contains("Japan"))
        assertJapaneseFlagUsesOneUnbrokenRainbowSpan(text.text)
        row.reserveClock(token, 1); frame(activity)
        assertFalse(row.clockReady())
        row.releaseClock(token); frame(activity)
        assertEquals(full, text.text.toString())
        row.close()
    }

    private fun transition(view: View) = View::class.java.getMethod("getTransitionAlpha").invoke(view) as Float
    private fun frame(activity: Activity, width: Int = 1080) {
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, width, 1920)
            decor.viewTreeObserver.dispatchOnPreDraw()
        }
    }
    // Inject the real gate, exercise the production bridge, then restore other tests' state.
    private fun withLeftGate(percent: Float, action: (LayoutOpacityGate) -> Unit) {
        val field = LayoutCleanupHook::class.java.getDeclaredField("opacity").apply { isAccessible = true }
        val saved = field.get(null); val gate = LayoutOpacityGate()
        val bridgeField = LayoutCleanupHook::class.java.getDeclaredField("metadataOpacity").apply { isAccessible = true }
        val bridge = bridgeField.get(null) as LayoutMetadataOpacityBindings
        val bridgeGate = LayoutMetadataOpacityBindings::class.java.getDeclaredField("gate").apply { isAccessible = true }
        val savedBridgeGate = bridgeGate.get(bridge) as? LayoutOpacityGate
        assertNull("metadata bridge must not retain an active runtime between tests", savedBridgeGate)
        field.set(null, gate); bridge.attach(gate)
        try {
            gate.configureRegions(LayoutOpacityRegion.entries.associateWith { if (it == LayoutOpacityRegion.LEFT) percent else 1f })
            action(gate)
        } finally { bridge.close(); gate.close(); field.set(null, saved) }
    }

    private fun assertJapaneseFlagUsesOneUnbrokenRainbowSpan(text: CharSequence) {
        val flag = RegionIconSpan.PLACEHOLDER
        val start = text.toString().indexOf(flag)
        assertTrue("JP region must end in the Canvas icon placeholder", start >= 0)
        val spanned = text as android.text.Spanned
        assertEquals("JP", spanned.getSpans(start, start + flag.length, RegionIconSpan::class.java).single().countryCode)
        val spans = spanned.getSpans(start, start + flag.length, android.text.style.ForegroundColorSpan::class.java).filter {
            spanned.getSpanStart(it) <= start && spanned.getSpanEnd(it) >= start + flag.length
        }
        assertEquals("the complete replacement must share one color span", 1, spans.size)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun combinedStyleDoesNotChangeHostDescription() {
        withLeftGate(0.38f) { gate ->
            val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
            val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
            val description = TextView(activity).apply {
                id = 2131370170; text = "host description"; setTextColor(android.graphics.Color.MAGENTA); alpha = 0.72f
            }
            root.addView(description); activity.setContentView(root)
            LayoutCleanupHook.bindMetadataOpacity(root)
            val controller = PublishMetadataRow(root)
            controller.row.alpha = 0.83f
            controller.bind(1700000000, "JP")
            fun config(rainbow: Boolean, enabled: Boolean = true) = ConfigSnapshot(mapOf(
                "publish_metadata_enabled" to enabled, "publish_metadata_rainbow" to rainbow,
                "publish_time_color" to "#448AFF", "publish_metadata_opacity" to "38"))
            controller.configure(config(true)); frame(activity)
            val metadata = controller.row.getChildAt(0) as TextView
            assertEquals(LinearLayout.VERTICAL, controller.row.orientation); assertEquals(2, controller.row.childCount)
            assertTrue(controller.row.isAttachedToWindow); assertTrue(controller.row.width > 0)
            assertNull(metadata.ellipsize); assertTrue(metadata.text.toString().contains(" · "))
            assertEquals(View.GONE, controller.row.getChildAt(1).visibility)
            assertTrue((metadata.text as android.text.Spanned).getSpans(0, metadata.length(),
                android.text.style.ForegroundColorSpan::class.java).isNotEmpty())
            assertJapaneseFlagUsesOneUnbrokenRainbowSpan(metadata.text)
            assertEquals("host alpha is never an opacity implementation detail", 0.72f, description.alpha, 0f)
            assertEquals(0.83f, controller.row.alpha, 0f)
            assertEquals("one LEFT factor at the common ancestor", 0.38f, transition(root), 0.001f)
            assertEquals("no nested LEFT double attenuation", 1f, transition(controller.row), 0.001f)
            assertEquals(android.graphics.Color.MAGENTA, description.currentTextColor)
            assertEquals("host description", description.text.toString())
            controller.configure(config(false))
            assertEquals(android.graphics.Color.parseColor("#448AFF"), metadata.currentTextColor)
            gate.configureRegions(LayoutOpacityRegion.entries.associateWith { if (it == LayoutOpacityRegion.LEFT) 0.81f else 1f })
            assertEquals(0.81f, transition(root), 0.001f); assertEquals(1f, transition(controller.row), 0.001f)
            assertEquals(0.72f, description.alpha, 0f); assertEquals(0.83f, controller.row.alpha, 0f)
            controller.configure(config(false, enabled = false))
            assertEquals("metadata off must not reset the LEFT region", 0.81f, transition(root), 0.001f)
            assertFalse(ConfigSchema.booleanDefault("publish_metadata_rainbow"))
            ConfigSchema.validate(mapOf("publish_metadata_rainbow" to true))
            description.alpha = 0.49f; controller.row.alpha = 0.67f
            controller.close()
            assertEquals("close preserves the host's latest alpha", 0.49f, description.alpha, 0f)
            assertEquals(0.67f, controller.row.alpha, 0f)
            assertEquals(0.81f, transition(root), 0.001f)
            LayoutCleanupHook.bindMetadataOpacity(root, false)
            activity.finish()
        }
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
        assertTrue(time.text.toString().contains("（UA）乌克兰 \uFFFC"))
        assertEquals(View.GONE, region.visibility)
        assertEquals(1, time.lineCount)
        assertEquals("wide row retains one-line time", 1, time.maxLines)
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
        assertEquals("Row must not write View.alpha", 1f, row.row.alpha, 0f)
        assertEquals(0f, root.alpha, 0f)
        assertTrue(root.getChildAt(1).contentDescription.toString().contains("2023"))
        row.bind(1700000000, "JP")
        assertTrue(root.getChildAt(1).contentDescription.toString().contains("(JP) Japan"))
        assertEquals(2, row.row.childCount)
        assertTrue(row.row.getChildAt(0) is android.widget.TextView)
        assertEquals(android.widget.LinearLayout.VERTICAL, row.row.orientation)
        assertEquals("（PH）菲律宾", PublishMetadataRow.formatRegion("PH", "zh-Hans"))
        assertEquals("(BR) Brasil", PublishMetadataRow.formatRegion("BR", "pt-BR"))
        assertNull(PublishMetadataRow.formatRegion("", "zh-Hans"))
        assertNull(PublishMetadataRow.formatRegion("USA", "en"))
        block.alpha = 0.37f
        row.bind(null, null)
        assertEquals(0.37f, block.alpha, 0f)
        assertNull(root.getChildAt(1).contentDescription)
        assertEquals(0, root.getChildAt(1).layoutParams.height)
        row.bind(1800000000)
        row.configure(null)
        assertNull(root.getChildAt(1).contentDescription)
        row.close(); row.close()
        assertEquals(1, root.childCount)
        assertSame(block, root.getChildAt(0))
        assertEquals("dispose must preserve host latest alpha", 0.37f, block.alpha, 0f)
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
        val completeRegion = RegionIconSpan.decorate(activity, PublishMetadataRow.formatRegion("UA", "zh-Hans")!!)
        val regionTextWidth = android.text.Layout.getDesiredWidth(completeRegion, regionLine.paint)
        val availableTextWidth = 80 - regionLine.compoundPaddingLeft - regionLine.compoundPaddingRight
        // Allow the entire country name/flag to wrap only when the complete string
        // genuinely exceeds the available width; never use truncation as an escape.
        assertTrue("narrow fixture should not fit the complete region on one line", regionTextWidth > availableTextWidth)
        // Explicitly lay out children in this detached-row fixture: parent layout callbacks
        // cannot run until it participates in a window, but TextView lineCount needs layout.
        metadata.measure(View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        metadata.layout(0, 0, 80, metadata.measuredHeight)
        regionLine.measure(View.MeasureSpec.makeMeasureSpec(80, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        regionLine.layout(0, metadata.measuredHeight, 80, metadata.measuredHeight + regionLine.measuredHeight)
        assertEquals(PublishMetadataRow.format(1700000000), metadata.text.toString())
        assertTrue(metadata.lineCount >= 1)
        assertEquals(completeRegion.toString(), regionLine.text.toString())
        assertTrue(regionLine.lineCount >= 1)
        assertEquals(regionLine.length(), regionLine.layout.getLineEnd(regionLine.lineCount - 1))
        assertTrue(metadata.maxLines > 1)
        assertEquals(Int.MAX_VALUE, regionLine.maxLines)
        assertNull(regionLine.ellipsize)
        for (line in 0 until metadata.lineCount) assertEquals(0, metadata.layout.getEllipsisCount(line))
        assertEquals(metadata.length(), metadata.layout.getLineEnd(metadata.lineCount - 1))
        for (line in 0 until regionLine.lineCount) assertEquals(0, regionLine.layout.getEllipsisCount(line))
        assertEquals("Row must not rewrite description alpha", 1f, description.alpha, 0f)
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
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun nativeTimestampVisibilityIsScopedAndRestoredWhenDisabled() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val description = TextView(activity).apply { id = 2131370170; text = "caption" }
        val nativeTime = TextView(activity).apply { id = 2131400082; text = "2h ago" }
        val unrelated = TextView(activity).apply { id = 98766; text = "comment time" }
        caption.addView(description); caption.addView(nativeTime); caption.addView(unrelated)
        activity.setContentView(caption)
        val row = PublishMetadataRow(caption)
        val enabled = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
        row.configure(enabled); row.setNativeRelativeTimes(listOf(nativeTime))
        assertEquals("enabled without a timestamp is not a replacement", View.VISIBLE, nativeTime.visibility)
        assertFalse(row.hasVisibleTime()); assertEquals(View.VISIBLE, unrelated.visibility)
        row.bind(1700000000, "UA"); row.setNativeRelativeTimes(listOf(nativeTime))
        assertEquals("nonempty timestamp before layout is not visible evidence", View.VISIBLE, nativeTime.visibility)
        frame(activity); assertTrue(row.hasVisibleTime())
        row.setNativeRelativeTimes(listOf(nativeTime))
        assertEquals(View.GONE, nativeTime.visibility); assertEquals(View.VISIBLE, unrelated.visibility)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to false)))
        assertEquals(View.VISIBLE, nativeTime.visibility); assertEquals(View.VISIBLE, unrelated.visibility)
        row.configure(enabled); frame(activity); row.setNativeRelativeTimes(listOf(nativeTime))
        assertEquals(View.GONE, nativeTime.visibility)
        row.configure(null); assertEquals(View.VISIBLE, nativeTime.visibility)
        row.configure(enabled); row.bind(0); assertFalse(row.hasVisibleTime())
        assertEquals(View.VISIBLE, nativeTime.visibility)
        row.close(); assertEquals(View.VISIBLE, nativeTime.visibility); activity.finish()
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
        assertTrue(cell.row.contentDescription.toString().contains("(UA) Ukraine"))
        // Late onViewCreated must not blank a timestamp already provided by cell bind.
        assertSame(cell, PublishMetadataHook.ensureForOwner(descOwner, root, config, null, null, update = false))
        assertTrue(cell.row.contentDescription.toString().contains("(UA) Ukraine"))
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
        assertTrue(shared.row.contentDescription.toString().contains("(JP) Japan"))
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
        assertTrue(row.row.contentDescription.toString().contains("(JP) Japan"))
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

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun visibleTimeRequiresAttachedShownCompleteLayoutAndPositiveAncestorAlpha() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        caption.addView(TextView(activity).apply { id = 2131370170; text = "" })
        activity.setContentView(caption)
        val row = PublishMetadataRow(caption)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true)))
        row.bind(1700000000, "UA")
        assertFalse("a nonempty label is not a measured replacement", row.hasVisibleTime())
        frame(activity); assertTrue(row.hasVisibleTime())
        row.row.alpha = 0f; assertFalse(row.hasVisibleTime()); row.row.alpha = 1f
        caption.alpha = 0f; assertFalse(row.hasVisibleTime()); caption.alpha = 1f
        val setter = View::class.java.getMethod("setTransitionAlpha", Float::class.javaPrimitiveType)
        setter.invoke(caption, 0f); assertFalse(row.hasVisibleTime()); setter.invoke(caption, 1f)
        row.row.visibility = View.INVISIBLE; assertFalse(row.hasVisibleTime()); row.row.visibility = View.VISIBLE
        val label = row.row.getChildAt(0) as TextView
        label.layout(0, 0, label.width, 1)
        assertFalse("vertically clipped timestamp is not a full replacement", row.hasVisibleTime())
        label.requestLayout(); frame(activity); assertTrue(row.hasVisibleTime())
        for (time in listOf<Long?>(null, 0, -1, 253402300800L, Long.MAX_VALUE)) {
            row.bind(time, "UA"); frame(activity); assertFalse(row.hasVisibleTime())
        }
        row.bind(1700000000, "UA"); frame(activity); assertTrue(row.hasVisibleTime())
        activity.setContentView(View(activity)); assertFalse(row.hasVisibleTime())
        row.close(); assertFalse(row.hasVisibleTime()); activity.finish()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun narrowInformationRowWrapsTheEntireTimestampRatherThanClaimingClippedVisibility() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        caption.addView(TextView(activity).apply { id = 2131370170; text = "" })
        activity.setContentView(caption)
        val row = PublishMetadataRow(caption)
        row.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_locale" to "en")))
        row.bind(1700000000, "UA")
        frame(activity, 80)
        val time = row.row.getChildAt(0) as TextView
        val layout = time.layout
        assertEquals(PublishMetadataRow.format(1700000000), time.text.toString())
        assertTrue("time may wrap; it must not be silently cut after one line", layout.lineCount > 1)
        assertEquals(time.length(), layout.getLineEnd(layout.lineCount - 1))
        for (line in 0 until layout.lineCount) {
            assertEquals(0, layout.getEllipsisCount(line))
            assertTrue(layout.getLineWidth(line) <= time.width + 0.5f)
        }
        assertNull(time.ellipsize); assertTrue(time.height >= layout.height)
        assertTrue(row.hasVisibleTime()); row.close(); activity.finish()
    }

    private inner class RuntimeShape(val activity: Activity) {
        val outer = LinearLayout(activity).apply { id = 2131364361; orientation = LinearLayout.VERTICAL }
        val slot = LinearLayout(activity).apply { id = 2131377535; orientation = LinearLayout.VERTICAL }
        val wrapper = LinearLayout(activity).apply { id = 2131368686; orientation = LinearLayout.HORIZONTAL }
        val author = FrameLayout(activity).apply { id = 2131373344 }
        val strip = LinearLayout(activity).apply { id = 0x7f0a70ad; orientation = LinearLayout.HORIZONTAL }
        val title = TextView(activity).apply { id = 2131397052; text = "host creator" }
        val native = TextView(activity).apply { id = 2131400082; text = "native relative time" }
        val descWrapper = FrameLayout(activity).apply { id = 2131368686; visibility = View.GONE }
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        init {
            strip.addView(title); strip.addView(native); author.addView(strip)
            wrapper.addView(author, LinearLayout.LayoutParams(-2, -2)); slot.addView(wrapper)
            descWrapper.addView(caption); slot.addView(descWrapper); outer.addView(slot)
            activity.setContentView(outer)
        }
    }
    @Test fun verifiedRuntimeWrapperPromotesOnlyToLkrAfterTheAuthorWrapper() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val shape = RuntimeShape(activity)
        val authorParams = shape.author.layoutParams; val wrapperParams = shape.wrapper.layoutParams
        val host = PublishMetadataRow.resolveAuthorHost(shape.author) ?: throw AssertionError("expected a verified runtime author host")
        assertSame(shape.slot, host.parent)
        assertEquals(shape.slot.indexOfChild(shape.wrapper) + 1, shape.slot.indexOfChild(host))
        assertSame(host, PublishMetadataRow.resolveAuthorHost(shape.author))
        assertTrue(PublishMetadataRow.isAuthorFallback(host)); assertEquals(LinearLayout.VERTICAL, host.orientation)
        assertSame(authorParams, shape.author.layoutParams); assertSame(wrapperParams, shape.wrapper.layoutParams)
        assertEquals(View.GONE, shape.descWrapper.visibility); assertEquals("host creator", shape.title.text.toString())
        shape.descWrapper.visibility = View.VISIBLE
        assertNull(PublishMetadataRow.resolveAuthorHost(shape.author))
        (host.parent as android.view.ViewGroup).removeView(host); activity.finish()
    }
    @Test fun runtimePromotionRejectsNearMissResourcesDirectionsBoundariesAndMultipleVideos() {
        for (mutation in listOf("wrapper-id", "slot-id", "outer-id", "slot-horizontal", "outer-horizontal",
                "frame-wrapper", "constraint-like-wrapper", "foreign-desc-wrapper", "second-author", "second-native", "second-caption", "list-boundary", "window-boundary", "hidden-author")) {
            val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
            val shape = RuntimeShape(activity)
            when (mutation) {
                "wrapper-id" -> shape.wrapper.id = View.NO_ID
                "slot-id" -> shape.slot.id = View.NO_ID
                "outer-id" -> shape.outer.id = View.NO_ID
                "slot-horizontal" -> shape.slot.orientation = LinearLayout.HORIZONTAL
                "outer-horizontal" -> shape.outer.orientation = LinearLayout.HORIZONTAL
                "frame-wrapper", "constraint-like-wrapper" -> {
                    shape.wrapper.removeView(shape.author); shape.slot.removeView(shape.wrapper)
                    val unknown = if (mutation == "frame-wrapper") FrameLayout(activity)
                        else android.widget.RelativeLayout(activity)
                    unknown.id = 2131368686; unknown.addView(shape.author); shape.slot.addView(unknown, 0)
                }
                "foreign-desc-wrapper" -> shape.descWrapper.id = View.NO_ID
                "second-author" -> shape.slot.addView(FrameLayout(activity).apply { id = 2131373344 })
                "second-native" -> shape.strip.addView(TextView(activity).apply { id = 2131400082 })
                "second-caption" -> shape.slot.addView(LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL })
                "list-boundary" -> shape.slot.addView(android.widget.FrameLayout(activity).apply { id = android.R.id.content })
                "window-boundary" -> shape.slot.id = android.R.id.content
                "hidden-author" -> shape.wrapper.visibility = View.GONE
            }
            val before = shape.slot.childCount
            assertNull("reject $mutation", PublishMetadataRow.resolveAuthorHost(shape.author))
            assertEquals("no generated host for $mutation", before, shape.slot.childCount)
            assertEquals("host creator", shape.title.text.toString())
            assertEquals(View.GONE, shape.descWrapper.visibility); activity.finish()
        }
    }

    @Test fun runtimeSlotIdentitySurvivesMissingDescriptionButRejectsWrongAuthorStrip() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val shape = RuntimeShape(activity)
        shape.slot.removeView(shape.descWrapper)
        assertSame(shape.slot, PublishMetadataRow.runtimeSlot(shape.author))
        val host = PublishMetadataRow.resolveAuthorHost(shape.author)!!
        assertSame(shape.slot, host.parent)
        shape.strip.orientation = LinearLayout.VERTICAL
        assertNull(PublishMetadataRow.runtimeSlot(shape.author))
        assertNull(PublishMetadataRow.resolveAuthorHost(shape.author))
        activity.finish()
    }


    @Test fun realSlotSiblingsAndReusedCaptionTitleKeepBothPlacements() {
        for (textTitle in listOf(false, true)) {
            val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
            val shape = RuntimeShape(activity)
            repeat(8) { shape.slot.addView(FrameLayout(activity).apply {
                id = 2131368686; visibility = View.GONE
            }, 0) }
            shape.slot.addView(FrameLayout(activity).apply { id = 2131368686 })
            val content = FrameLayout(activity)
            content.addView((if (textTitle) TextView(activity) else FrameLayout(activity)).apply { id = 2131397052; visibility = View.GONE })
            content.addView(TextView(activity).apply { id = 2131370170; text = "caption" })
            shape.caption.addView(content)
            assertSame(shape.caption, PublishMetadataRow.resolveContainer(shape.caption))
            assertSame(shape.slot, PublishMetadataRow.runtimeSlot(shape.author))
            assertSame(shape.slot, PublishMetadataRow.runtimeSlot(shape.caption))
            val host = PublishMetadataRow.resolveAuthorHost(shape.author)!!
            assertSame(shape.slot, host.parent)
            assertEquals(shape.slot.indexOfChild(shape.wrapper) + 1, shape.slot.indexOfChild(host))
            assertSame(shape.native, PublishMetadataRow.resolveNativeTime(shape.slot))
            shape.descWrapper.visibility = View.VISIBLE
            assertSame(shape.caption, PublishMetadataRow.resolveContainer(shape.slot))
            assertNull(PublishMetadataRow.resolveAuthorHost(shape.author))
            // Outer siblings are outside the verified slot and must not poison it.
            shape.outer.addView(FrameLayout(activity).apply { id = android.R.id.content })
            assertSame(shape.slot, PublishMetadataRow.runtimeSlot(shape.author))
            activity.finish()
        }
    }

    @Test fun scopedCaptionTitleDoesNotRelaxWrongAuthorTypeOrSiblingAmbiguity() {
        for (bad in listOf("title", "native", "caption", "author", "boundary", "budget")) {
            val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
            val shape = RuntimeShape(activity)
            when (bad) {
                "title" -> { shape.strip.removeView(shape.title); shape.strip.addView(FrameLayout(activity).apply { id = 2131397052 }) }
                "native" -> shape.slot.addView(TextView(activity).apply { id = 2131400082 })
                "caption" -> shape.slot.addView(LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL })
                "author" -> shape.slot.addView(FrameLayout(activity).apply { id = 2131373344 })
                "boundary" -> shape.slot.addView(FrameLayout(activity).apply { id = android.R.id.content })
                "budget" -> repeat(257) { shape.slot.addView(View(activity)) }
            }
            assertNull(bad, PublishMetadataRow.runtimeSlot(shape.author))
            assertNull(bad, PublishMetadataRow.resolveAuthorHost(shape.author))
            activity.finish()
        }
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

    @Test fun sameTextAndBoundsWithWrongCountryOrBitmapIdentityAreRepaired() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        root.addView(TextView(activity).apply { id = 2131370170; text = "caption 🇭🇰" })
        activity.setContentView(root)
        val controller = PublishMetadataRow(root)
        try {
            controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_locale" to "en")))
            controller.bind(1700000000, "CN"); frame(activity)
            val labels = (0 until controller.row.childCount).map { controller.row.getChildAt(it) as TextView }
            val label = labels.single { it.visibility == View.VISIBLE && (it.text as? android.text.Spanned)?.getSpans(0, it.length(), RegionIconSpan::class.java)?.isNotEmpty() == true }
            val original = (label.text as android.text.Spanned).getSpans(0, label.length(), RegionIconSpan::class.java).single()
            for (wrongCode in listOf("JP", "CN")) {
                val text = android.text.SpannableString(label.text)
                val old = text.getSpans(0, text.length, RegionIconSpan::class.java).single()
                val start = text.getSpanStart(old); val end = text.getSpanEnd(old)
                text.removeSpan(old)
                val impostor = RegionIconSpan(wrongCode, RegionFlagAssets().bitmap(activity, "JP")!!)
                text.setSpan(impostor, start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                label.text = text
                controller.bind(1700000000, "CN"); frame(activity)
                val repaired = (label.text as android.text.Spanned).getSpans(0, label.length(), RegionIconSpan::class.java).single()
                assertEquals("CN", repaired.countryCode); assertNotSame(impostor, repaired)
                assertSame(original.bitmap, repaired.bitmap)
            }
            assertEquals("caption 🇭🇰", (root.getChildAt(0) as TextView).text.toString())
        } finally { controller.close(); activity.finish() }
    }
    @Test fun cnToHkWithSameIconRangeCannotReuseThePreviousCountryPixels() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        root.addView(TextView(activity).apply { id = 2131370170; text = "caption 🇨🇳 🇭🇰" })
        activity.setContentView(root)
        val controller = PublishMetadataRow(root)
        fun label() = (0 until controller.row.childCount).map { controller.row.getChildAt(it) as TextView }
            .single { it.visibility == View.VISIBLE && (it.text as? android.text.Spanned)
                ?.getSpans(0, it.length(), RegionIconSpan::class.java)?.isNotEmpty() == true }
        try {
            controller.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to true, "publish_metadata_locale" to "en")))
            controller.bind(1700000000, "CN"); frame(activity)
            val cnText = label().text as android.text.Spanned
            val cn = cnText.getSpans(0, cnText.length, RegionIconSpan::class.java).single()
            controller.bind(1700000000, "HK"); frame(activity)
            val hkLabel = label()
            val hkText = hkLabel.text as android.text.Spanned
            val hk = hkText.getSpans(0, hkText.length, RegionIconSpan::class.java).single()
            assertFalse(cn.bitmap.sameAs(hk.bitmap))
            // Host copy has current HK characters/range but a stale CN artwork span.
            val stale = android.text.SpannableString(hkText)
            val start = stale.getSpanStart(hk); val end = stale.getSpanEnd(hk)
            stale.removeSpan(hk)
            stale.setSpan(cn, start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            hkLabel.text = stale
            controller.bind(1700000000, "HK"); frame(activity)
            val repairedText = label().text as android.text.Spanned
            val repaired = repairedText.getSpans(0, repairedText.length, RegionIconSpan::class.java).single()
            assertEquals(stale.toString(), repairedText.toString())
            assertEquals(start, repairedText.getSpanStart(repaired)); assertEquals(end, repairedText.getSpanEnd(repaired))
            assertEquals("HK", repaired.countryCode); assertSame(hk.bitmap, repaired.bitmap)
            assertNotSame(cn.bitmap, repaired.bitmap)
        } finally { controller.close(); activity.finish() }
    }
    @Test fun regionFormattingRejectsUnicodeCaseExpansionBeforeAsciiNormalization() {
        for (raw in listOf("ß", "uſ", "ıo", "ｃｎ", "１２", "Sß", "🇨🇳")) {
            assertNull(raw, PublishMetadataRow.formatRegion(raw, "en"))
            assertNull(raw, PublishMetadataRow.formatRegion(raw, "zh-CN"))
        }
        assertTrue(PublishMetadataRow.formatRegion(" cn ", "en")!!.startsWith("(CN)"))
        assertTrue(PublishMetadataRow.formatRegion("ZZ", "en")!!.startsWith("(ZZ)"))
    }
}
