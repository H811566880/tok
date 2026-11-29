package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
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
@Config(sdk = [35])
class AuthorTimestampTest {
    private lateinit var activity: Activity
    private val controllers = mutableListOf<AuthorTimestamp>()
    private val first = 1700000000L
    private val second = 1800000000L
    @Before fun setUp() {
        PublishMetadataHook.disposeRows()
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
    }
    @After fun tearDown() {
        PublishMetadataHook.disposeRows()
        controllers.forEach { it.close() }
        activity.finish()
    }
    private fun config(enabled: Boolean = true, rainbow: Boolean = false) = ConfigSnapshot(mapOf(
        "publish_metadata_enabled" to enabled,
        "publish_metadata_rainbow" to rainbow,
        "publish_time_color" to "#448AFF",
        "publish_metadata_opacity" to "38"
    ))
    private fun label(name: CharSequence = "creator") = TextView(activity).apply {
        id = 2131400082; text = name
    }
    private fun controller(label: TextView) = AuthorTimestamp(label).also { controllers += it }
    private fun inline(label: TextView, aid: String, seconds: Long? = first) =
        PublishMetadataHook.ensureInlineAuthor(label, aid, config(), seconds).also { controllers += it }
    private fun assertInline(label: TextView, name: String, seconds: Long = first) {
        assertEquals(name + " · " + PublishMetadataRow.format(seconds), label.text.toString())
    }
    private fun mount(label: TextView): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL; addView(label); activity.setContentView(this)
    }
    @Test fun repeatedBindsAppendExactlyOneTimestampToRealText() {
        val label = label("[🇯🇵JP] creator")
        val author = controller(label)
        author.configure(config())
        repeat(12) {
            author.bind(first)
            assertInline(label, "[🇯🇵JP] creator")
            assertEquals(1, Regex(" · ").findAll(label.text).count())
        }
        author.bind(second)
        assertInline(label, "[🇯🇵JP] creator", second)
        assertFalse(label.text.toString().contains(PublishMetadataRow.format(first)!!))
    }
    @Test fun bindBeforeConfigurationAlsoRendersOneSuffix() {
        val label = label()
        val author = controller(label)
        author.bind(first)
        assertEquals("creator", label.text.toString())
        author.configure(config())
        assertInline(label, "creator")
    }
    @Test fun hostRenameIsObservedImmediatelyAndCloseKeepsLatestName() {
        val label = label("old")
        val author = controller(label)
        author.configure(config()); author.bind(first)
        label.text = "[🇺🇦UA] renamed"
        assertInline(label, "[🇺🇦UA] renamed")
        author.bind(second)
        assertInline(label, "[🇺🇦UA] renamed", second)
        author.close(); author.close()
        assertEquals("[🇺🇦UA] renamed", label.text.toString())
        label.text = "after close"
        author.bind(first); author.configure(config())
        assertEquals("after close", label.text.toString())
    }
    @Test fun hostToStringResetNeverDuplicatesOrBecomesRestoredNickname() {
        val label = label("[🇯🇵JP] creator")
        val author = controller(label)
        author.configure(config()); author.bind(first)
        repeat(8) {
            label.text = label.text.toString()
            author.bind(first)
            assertInline(label, "[🇯🇵JP] creator")
        }
        author.bind(second)
        assertInline(label, "[🇯🇵JP] creator", second)
        author.close()
        assertEquals("[🇯🇵JP] creator", label.text.toString())
    }
    @Test fun controllerRecreationDoesNotAdoptAnotherMarkedSuffix() {
        val label = label("creator")
        val old = controller(label)
        old.configure(config()); old.bind(first); old.close()
        val fresh = controller(label)
        fresh.configure(config()); fresh.bind(second)
        assertInline(label, "creator", second)
    }
    @Test fun inclusiveHostSpansKeepExactBoundariesFlagsAndIdentity() {
        val name = "[🇯🇵JP] creator"
        val flags = listOf(Spanned.SPAN_INCLUSIVE_INCLUSIVE, Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
            Spanned.SPAN_INCLUSIVE_EXCLUSIVE, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val spans = flags.map { StyleSpan(android.graphics.Typeface.BOLD) }
        val text = SpannableString(name)
        spans.forEachIndexed { i, span -> text.setSpan(span, 1, name.length, flags[i]) }
        val label = label(text)
        val author = controller(label)
        author.configure(config()); author.bind(first)
        repeat(5) {
            author.bind(if (it % 2 == 0) first else second)
            val actual = label.text as Spanned
            spans.forEachIndexed { i, span ->
                assertEquals(1, actual.getSpanStart(span))
                assertEquals(name.length, actual.getSpanEnd(span))
                assertEquals(flags[i], actual.getSpanFlags(span))
                assertTrue(actual.getSpans(0, name.length, StyleSpan::class.java).any { it === span })
            }
        }
        author.close()
        assertEquals(name, label.text.toString())
        val restored = label.text as Spanned
        spans.forEachIndexed { i, span ->
            assertEquals(1, restored.getSpanStart(span))
            assertEquals(name.length, restored.getSpanEnd(span))
            assertEquals(flags[i], restored.getSpanFlags(span))
        }
    }
    @Test fun latestSpannedHostRenameSurvivesRebindDisableAndClose() {
        val label = label("old")
        val author = controller(label)
        author.configure(config()); author.bind(first)
        val name = "[🇺🇦UA] newest"
        val color = ForegroundColorSpan(Color.MAGENTA)
        label.text = SpannableString(name).apply {
            setSpan(color, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        assertInline(label, name)
        author.bind(second); author.configure(null)
        assertEquals(name, label.text.toString())
        author.configure(config()); assertInline(label, name, second)
        author.close()
        assertEquals(name, label.text.toString())
        val actual = label.text as Spanned
        assertEquals(0, actual.getSpanStart(color))
        assertEquals(name.length, actual.getSpanEnd(color))
    }
    @Test fun timestampStylingNeverChangesHostColorAlphaClickOrHierarchy() {
        val label = label("[🇯🇵JP] creator")
        label.setTextColor(Color.MAGENTA); label.alpha = 0.73f
        val hostTag = Any(); label.tag = hostTag
        var clicks = 0
        label.setOnClickListener { clicks++ }
        val parent = mount(label)
        val author = controller(label)
        author.configure(config()); author.bind(first)
        for (rainbow in listOf(false, true, false)) {
            author.configure(config(rainbow = rainbow))
            assertInline(label, "[🇯🇵JP] creator")
            assertEquals(Color.MAGENTA, label.currentTextColor)
            assertEquals(0.73f, label.alpha, 0f)
            assertTrue(label.performClick())
            assertSame(hostTag, label.tag)
            assertEquals(1, parent.childCount)
            assertSame(label, parent.getChildAt(0))
            val text = label.text as Spanned
            val colors = text.getSpans(0, text.length, ForegroundColorSpan::class.java)
            assertTrue(colors.isNotEmpty())
            colors.forEach { span ->
                assertTrue(text.getSpanStart(span) >= "[🇯🇵JP] creator".length)
                assertEquals(38 * 255 / 100, Color.alpha(span.foregroundColor))
            }
            text.getSpans(0, text.length, RelativeSizeSpan::class.java).forEach {
                assertTrue(text.getSpanStart(it) >= "[🇯🇵JP] creator".length)
                assertEquals(0.8f, it.sizeChange, 0f)
            }
        }
        assertEquals(3, clicks)
        author.close()
        assertEquals(Color.MAGENTA, label.currentTextColor)
        assertEquals(0.73f, label.alpha, 0f)
        assertTrue(label.performClick()); assertEquals(4, clicks)
    }
    @Test fun disableAndNullConfigRemoveOnlySuffixAndReenableLatestTime() {
        val label = label("[🇯🇵JP] creator")
        val author = controller(label)
        author.configure(config()); author.bind(first)
        for (disabled in listOf(config(false), null)) {
            author.configure(disabled)
            assertEquals("[🇯🇵JP] creator", label.text.toString())
            author.bind(second)
            assertEquals("[🇯🇵JP] creator", label.text.toString())
            author.configure(config())
            assertInline(label, "[🇯🇵JP] creator", second)
        }
        author.close()
        assertEquals("[🇯🇵JP] creator", label.text.toString())
    }
    @Test fun invalidTimesRemoveSuffixAndValidRebindRecovers() {
        val label = label()
        val author = controller(label)
        author.configure(config())
        for (invalid in listOf<Long?>(null, 0L, -1L, Long.MIN_VALUE, 253402300800L, Long.MAX_VALUE)) {
            author.bind(first); assertInline(label, "creator")
            author.bind(invalid)
            assertEquals("creator", label.text.toString())
            val actual = label.text as Spanned
            assertEquals(0, actual.getSpans(0, actual.length, RelativeSizeSpan::class.java).size)
        }
        author.bind(second); assertInline(label, "creator", second)
    }
    private fun caption(name: String = "host caption") = LinearLayout(activity).apply {
        id = 2131368691; orientation = LinearLayout.VERTICAL
        addView(TextView(activity).apply { id = 2131370170; text = name })
    }
    @Test fun inlineReplacesExistingDescriptionRowForSameAidWithoutGeneratedChild() {
        val author = label("[🇯🇵JP] creator")
        val parent = mount(author)
        val caption = caption("")
        parent.addView(caption)
        val hostDescription = caption.getChildAt(0)
        val row = PublishMetadataHook.ensureForOwner(Any(), caption, config(), first, "JP", videoAid = "aid")
        assertEquals(2, caption.childCount)
        val firstController = inline(author, "aid")
        assertNull(row.row.parent)
        assertFalse(PublishMetadataHook.hasDescriptionRow("aid"))
        repeat(8) {
            assertSame(firstController, inline(author, "aid"))
            assertInline(author, "[🇯🇵JP] creator")
            assertEquals(1, caption.childCount)
            assertSame(hostDescription, caption.getChildAt(0))
            assertEquals(2, parent.childCount)
        }
    }
    @Test fun authorFieldWatcherAndRepeatedRebindAreRemovedByReleaseInline() {
        val author = label("before")
        val parent = mount(author)
        val original = inline(author, "blank")
        repeat(8) {
            author.text = "[🇯🇵JP] name$it"
            assertInline(author, "[🇯🇵JP] name$it")
            assertSame(original, inline(author, "blank"))
        }
        PublishMetadataHook.releaseInline("blank")
        PublishMetadataHook.releaseInline("blank")
        assertEquals("[🇯🇵JP] name7", author.text.toString())
        author.text = "captioned creator"
        assertEquals("captioned creator", author.text.toString())
        original.bind(second); original.configure(config())
        assertEquals("captioned creator", author.text.toString())
        assertEquals(1, parent.childCount)
    }
    @Test fun sameLabelReuseRetiresOldAidWithoutClosingCurrentBinding() {
        val author = label("first creator")
        val parent = mount(author)
        val old = inline(author, "old", first)
        author.text = "second creator"
        val fresh = inline(author, "new", second)
        assertNotSame(old, fresh)
        assertInline(author, "second creator", second)
        PublishMetadataHook.releaseInline("old")
        assertInline(author, "second creator", second)
        old.bind(first); old.configure(config())
        assertInline(author, "second creator", second)
        PublishMetadataHook.releaseInline("new")
        assertEquals("second creator", author.text.toString())
        assertEquals(1, parent.childCount)
    }
    @Test fun detachRemovesSuffixAndWatcherThenReattachCanBindAgain() {
        val author = label("creator")
        val parent = mount(author)
        assertTrue(author.isAttachedToWindow)
        val old = inline(author, "aid")
        parent.removeView(author)
        assertFalse(author.isAttachedToWindow)
        assertEquals("creator", author.text.toString())
        author.text = "detached name"
        assertEquals("detached name", author.text.toString())
        old.bind(second)
        assertEquals("detached name", author.text.toString())
        parent.addView(author)
        val fresh = inline(author, "aid", second)
        assertNotSame(old, fresh)
        assertInline(author, "detached name", second)
        assertEquals(1, parent.childCount)
    }
    @Test fun twoDifferentAidScopesStayIndependentAndDisposeRestoresBoth() {
        val one = label("same creator")
        val two = label("same creator")
        val parent = mount(one); parent.addView(two)
        inline(one, "one", first); inline(two, "two", second)
        assertInline(one, "same creator", first)
        assertInline(two, "same creator", second)
        PublishMetadataHook.releaseInline("one")
        assertEquals("same creator", one.text.toString())
        assertInline(two, "same creator", second)
        inline(one, "one", first)
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
        assertEquals("same creator", one.text.toString())
        assertEquals("same creator", two.text.toString())
        one.text = "one latest"; two.text = "two latest"
        assertEquals("one latest", one.text.toString())
        assertEquals("two latest", two.text.toString())
        inline(two, "two", first)
        assertInline(two, "two latest")
        assertEquals(2, parent.childCount)
    }
    @Test fun sameAidMigratesToNewLabelAndDetachingOldLabelCannotReleaseNew() {
        val old = label("old creator"); val fresh = label("new creator")
        val parent = mount(old); parent.addView(fresh)
        inline(old, "same-aid", first)
        inline(fresh, "same-aid", second)
        assertEquals("old creator", old.text.toString())
        assertInline(fresh, "new creator", second)
        parent.removeView(old)
        assertInline(fresh, "new creator", second)
        PublishMetadataHook.releaseInline("same-aid")
        assertEquals("new creator", fresh.text.toString())
    }
    @Test fun realPlacementBlankCaptionUsesAuthorEvenWhenCaptionRootExists() {
        val author = label("[🇯🇵JP] creator")
        val parent = mount(author); val caption = caption(""); parent.addView(caption)
        val owner = Any()
        repeat(8) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "blank", false,
                config(), first, "JP"))
            assertInline(author, "[🇯🇵JP] creator")
            assertEquals(1, caption.childCount)
            assertEquals("", (caption.getChildAt(0) as TextView).text.toString())
            assertFalse(PublishMetadataHook.hasDescriptionRow("blank"))
            assertEquals(2, parent.childCount)
        }
    }
    @Test fun realPlacementCaptionedBlankCaptionedPreservesNativeCaptionAndAuthor() {
        val author = label("[🇯🇵JP] creator")
        val parent = mount(author); val caption = caption(); parent.addView(caption)
        val description = caption.getChildAt(0) as TextView
        description.setTextColor(Color.MAGENTA)
        val hostSpan = StyleSpan(android.graphics.Typeface.ITALIC)
        description.text = SpannableString("native caption").apply {
            setSpan(hostSpan, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        val owner = Any()
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", true,
            config(), first, "JP"))
        val originalRow = caption.getChildAt(1)
        assertEquals("[🇯🇵JP] creator", author.text.toString())
        assertTrue(PublishMetadataHook.hasDescriptionRow("aid"))
        repeat(5) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", true,
                config(), first, "JP"))
            assertSame(originalRow, caption.getChildAt(1))
            assertEquals(2, caption.childCount)
            assertEquals("[🇯🇵JP] creator", author.text.toString())
        }
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", false,
            config(), second, "JP"))
        assertNull(originalRow.parent)
        assertEquals(1, caption.childCount)
        assertInline(author, "[🇯🇵JP] creator", second)
        assertEquals("native caption", description.text.toString())
        assertEquals(Color.MAGENTA, description.currentTextColor)
        assertEquals(1f, description.alpha, 0f)
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", true,
            config(), second, "JP"))
        assertEquals("[🇯🇵JP] creator", author.text.toString())
        assertEquals(2, caption.childCount)
        assertSame(description, caption.getChildAt(0))
        assertEquals("native caption", description.text.toString())
        assertEquals(Color.MAGENTA, description.currentTextColor)
        val preserved = description.text as Spanned
        assertEquals(0, preserved.getSpanStart(hostSpan))
        assertEquals("native caption".length, preserved.getSpanEnd(hostSpan))
        assertEquals(Spanned.SPAN_INCLUSIVE_INCLUSIVE, preserved.getSpanFlags(hostSpan))
        author.text = "captioned rename"
        assertEquals("captioned rename", author.text.toString())
        assertEquals(2, parent.childCount)
    }
    @Test fun unknownCaptionAndMissingAidNeverTakeOverExistingPlacement() {
        val author = label("creator")
        val parent = mount(author); val caption = caption(); parent.addView(caption)
        val owner = Any()
        inline(author, "known")
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "known", null,
            config(), second, "UA"))
        assertInline(author, "creator", first)
        for (aid in listOf<String?>(null, "", " ")) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, aid, true,
                config(), second, "UA"))
            assertInline(author, "creator", first)
            assertEquals(1, caption.childCount)
        }
        PublishMetadataHook.releaseInline("known")
        val row = PublishMetadataHook.ensureForOwner(owner, caption, config(), first, "JP", videoAid = "known")
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "known", null,
            config(), second, "UA"))
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, null, false,
            config(), second, "UA"))
        assertSame(caption, row.row.parent)
        assertEquals(first to "JP", row.snapshot())
        assertEquals(2, caption.childCount)
        assertEquals("creator", author.text.toString())
    }
    @Test fun missingAuthorRequestsRetryWithoutCreatingPhysicalFallback() {
        val caption = caption("")
        activity.setContentView(caption)
        assertFalse(PublishMetadataHook.renderPlacement(Any(), caption, null, "blank", false,
            config(), first, "JP"))
        assertEquals(1, caption.childCount)
    }
}
