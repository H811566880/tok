package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.Color
import android.text.SpannableString
import android.text.SpannedString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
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
    private fun config(enabled: Boolean = true, rainbow: Boolean = false, locale: String = "system") = ConfigSnapshot(mapOf(
        "publish_metadata_enabled" to enabled,
        "publish_metadata_rainbow" to rainbow,
        "publish_time_color" to "#448AFF",
        "publish_metadata_opacity" to "38",
        "publish_metadata_locale" to locale
    ))
    private fun label(name: CharSequence = "creator") = TextView(activity).apply {
        id = 2131400082; text = name
    }
    private fun controller(label: TextView) = AuthorTimestamp(label).also { controllers += it }
    private fun inline(label: TextView, aid: String, seconds: Long? = first) =
        PublishMetadataHook.ensureInlineAuthor(label, aid, config(), seconds).also { controllers += it }
    private fun assertInline(label: TextView, name: String, seconds: Long = first, region: String? = null) {
        val time = PublishMetadataRow.format(seconds)!!
        assertEquals(name + " · " + time + (region?.let { "  ·  $it" } ?: ""), label.text.toString())
        assertEquals(1, Regex(Regex.escape(time)).findAll(label.text).count())
        region?.let { assertEquals(1, Regex(Regex.escape(it)).findAll(label.text).count()) }
    }
    private fun mount(label: TextView): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL; addView(label); activity.setContentView(this)
    }
    @Test fun exact4823BlankCaptionFallbackRequiresPinnedAuthorAndNicknameRoots() {
        val layout = PublishMetadataLayoutSpec.EXACT_4823
        val root = LinearLayout(activity).apply { id = layout.author; orientation = LinearLayout.VERTICAL }
        val nickname = TextView(activity).apply { id = layout.nickname; text = "creator" }
        root.addView(nickname)
        val containerRoot = FrameLayout(activity).apply { id = 0x7f0a3cf1; addView(root) }
        assertSame(nickname, PublishMetadataHook.exact4823InlineFallback(root, nickname, layout))
        assertNull("Zn() returns a different container; only validated author getContentView is allowed",
            PublishMetadataHook.exact4823InlineFallback(containerRoot, nickname, layout))
        assertNull(PublishMetadataHook.exact4823InlineFallback(root, nickname,
            PublishMetadataLayoutSpec.LEGACY))
        assertNull(PublishMetadataHook.exact4823InlineFallback(root, label(), layout))
        val decoy = TextView(activity).apply { id = layout.nickname }
        assertNull(PublishMetadataHook.exact4823InlineFallback(root, decoy, layout))
        assertNull(PublishMetadataHook.exact4823InlineFallback(LinearLayout(activity), nickname, layout))
    }

    @Test fun exact4823InlineFallbackRendersTheExpectedMetadataWithoutMutatingHostStyle() {
        val original = SpannableString("creator").apply {
            setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val root = LinearLayout(activity).apply { id = PublishMetadataLayoutSpec.EXACT_4823.author; orientation = LinearLayout.VERTICAL }
        val nickname = TextView(activity).apply { id = PublishMetadataLayoutSpec.EXACT_4823.nickname; text = original }
        root.addView(nickname); activity.setContentView(root)
        val target = PublishMetadataHook.exact4823InlineFallback(root, nickname, PublishMetadataLayoutSpec.EXACT_4823)!!
        val controller = inline(target, "blank-story")
        assertTrue(nickname.text.toString().startsWith("creator · ${PublishMetadataRow.format(first)}"))
        assertEquals("creator", (nickname.text as Spanned).subSequence(0, 7).toString())
        controller.close()
        assertEquals("creator", nickname.text.toString())
        assertEquals(1, (nickname.text as Spanned).getSpans(0, 7, StyleSpan::class.java).size)
    }

    @Test fun exact4833BlankCaptionFallbackUsesOnlyTheValidatedAuthorNickname() {
        val layout = PublishMetadataLayoutSpec.EXACT_4833
        val root = LinearLayout(activity).apply { id = layout.author; orientation = LinearLayout.VERTICAL }
        val nickname = TextView(activity).apply { id = layout.nickname; text = "creator" }
        root.addView(nickname)
        assertSame(nickname, PublishMetadataHook.exact4833InlineFallback(root, nickname, layout))
        assertNull(PublishMetadataHook.exact4833InlineFallback(root, nickname,
            PublishMetadataLayoutSpec.EXACT_4823))
        assertNull(PublishMetadataHook.exact4833InlineFallback(root, label(), layout))
        val decoy = TextView(activity).apply { id = layout.nickname }
        assertNull(PublishMetadataHook.exact4833InlineFallback(root, decoy, layout))
        assertNull(PublishMetadataHook.exact4833InlineFallback(FrameLayout(activity), nickname, layout))

        activity.setContentView(root)
        val controller = PublishMetadataHook.ensureInlineAuthorForOwner(Any(), nickname,
            "blank-4833", config(), first).also { controllers += it }
        assertInline(nickname, "creator")
        controller.close()
        assertEquals("creator", nickname.text.toString())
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
    private fun assertSpan(text: CharSequence, span: Any, start: Int, end: Int, flags: Int) {
        val actual = text as Spanned
        assertTrue(actual.getSpans(0, actual.length, Any::class.java).any { it === span })
        assertEquals(start, actual.getSpanStart(span))
        assertEquals(end, actual.getSpanEnd(span))
        assertEquals(flags, actual.getSpanFlags(span))
    }
    private fun assertNoModuleStyles(text: CharSequence, vararg hostSpans: Any) {
        val actual = text as Spanned
        val styles = actual.getSpans(0, actual.length, RelativeSizeSpan::class.java).toList() +
            actual.getSpans(0, actual.length, ForegroundColorSpan::class.java).toList() +
            actual.getSpans(0, actual.length, RegionIconSpan::class.java).toList()
        styles.forEach { style -> assertTrue(hostSpans.any { it === style }) }
    }
    @Test fun sameCharactersWithNewHostSpansSurviveRebindDisableAndClose() {
        val name = "[🇯🇵JP] creator"
        val label = label(name)
        val author = controller(label)
        author.configure(config()); author.bind(first)
        val flags = listOf(Spanned.SPAN_INCLUSIVE_INCLUSIVE, Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
            Spanned.SPAN_INCLUSIVE_EXCLUSIVE, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val spans = flags.map { StyleSpan(android.graphics.Typeface.BOLD) }
        val color = ForegroundColorSpan(Color.MAGENTA)
        val size = RelativeSizeSpan(1.25f)
        val restyled = SpannableString(label.text).apply {
            spans.forEachIndexed { i, span -> setSpan(span, 1, name.length, flags[i]) }
            setSpan(color, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSpan(size, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        // Characters and the private suffix mark are unchanged, only host styles are new.
        assertEquals(label.text.toString(), restyled.toString())
        label.text = restyled
        fun assertHostSpans() {
            spans.forEachIndexed { i, span -> assertSpan(label.text, span, 1, name.length, flags[i]) }
            assertSpan(label.text, color, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertSpan(label.text, size, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        assertInline(label, name); assertHostSpans()
        author.bind(second); assertInline(label, name, second); assertHostSpans()
        author.configure(config(false))
        assertEquals(name, label.text.toString()); assertHostSpans()
        assertNoModuleStyles(label.text, color, size)
        author.configure(config()); assertInline(label, name, second)
        val newest = StyleSpan(android.graphics.Typeface.ITALIC)
        label.text = SpannableString(label.text).apply {
            removeSpan(spans[0])
            setSpan(newest, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        assertEquals(-1, (label.text as Spanned).getSpanStart(spans[0]))
        assertSpan(label.text, newest, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        author.close()
        assertEquals(name, label.text.toString())
        assertEquals(-1, (label.text as Spanned).getSpanStart(spans[0]))
        assertSpan(label.text, newest, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        assertNoModuleStyles(label.text, color, size)
    }
    @Test fun copiedSuffixStylesCannotLeakIntoRestoredNickname() {
        val name = "[🇺🇦UA] creator"
        val label = label(name)
        val author = controller(label)
        author.configure(config()); author.bind(first)
        val restyled = SpannableString(label.text)
        // Host processing can widen copied spans. Only module-owned objects may be removed.
        restyled.getSpans(name.length, restyled.length, RelativeSizeSpan::class.java).forEach {
            restyled.setSpan(it, 0, restyled.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        restyled.getSpans(name.length, restyled.length, ForegroundColorSpan::class.java).forEach {
            restyled.setSpan(it, 0, restyled.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        val hostColor = ForegroundColorSpan(Color.MAGENTA)
        val hostSize = RelativeSizeSpan(1.2f)
        restyled.setSpan(hostColor, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        restyled.setSpan(hostSize, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        label.text = restyled
        assertInline(label, name)
        val rendered = label.text as Spanned
        rendered.getSpans(0, rendered.length, ForegroundColorSpan::class.java).filter { it !== hostColor }.forEach {
            assertTrue(rendered.getSpanStart(it) >= name.length)
            assertEquals(38 * 255 / 100, Color.alpha(it.foregroundColor))
            assertEquals(Color.parseColor("#448AFF") and 0xFFFFFF, it.foregroundColor and 0xFFFFFF)
        }
        rendered.getSpans(0, rendered.length, RelativeSizeSpan::class.java).filter { it !== hostSize }.forEach {
            assertTrue(rendered.getSpanStart(it) >= name.length)
            assertEquals(0.8f, it.sizeChange, 0f)
        }
        author.configure(null)
        assertEquals(name, label.text.toString()); assertNoModuleStyles(label.text, hostColor, hostSize)
        assertSpan(label.text, hostColor, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        assertSpan(label.text, hostSize, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        author.configure(config()); author.close()
        assertNoModuleStyles(label.text, hostColor, hostSize)
        assertSpan(label.text, hostColor, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        assertSpan(label.text, hostSize, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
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
    @Test fun bindOnceDetachReattachRestoresLatestNameAndTimeWithoutHelperRebind() {
        val author = label("creator")
        val parent = mount(author)
        assertTrue(author.isAttachedToWindow)
        val bound = inline(author, "aid")
        repeat(4) { index ->
            parent.removeView(author)
            assertFalse(author.isAttachedToWindow)
            assertFalse(author.text.toString().contains(" · "))
            assertNoModuleStyles(author.text)
            val name = "[🇺🇦UA] detached$index"
            val span = StyleSpan(android.graphics.Typeface.BOLD)
            author.text = SpannableString(name).apply {
                setSpan(span, 1, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
            val seconds = if (index % 2 == 0) second else first
            bound.bind(seconds); bound.configure(config(rainbow = index % 2 == 0))
            assertEquals(name, author.text.toString())
            // No ensureInlineAuthor()/inline() call: real reattachment must resume the binding.
            parent.addView(author)
            assertTrue(author.isAttachedToWindow)
            assertInline(author, name, seconds)
            assertEquals(1, Regex(" · ").findAll(author.text).count())
            assertSpan(author.text, span, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            author.text = "$name attached"
            assertInline(author, "$name attached", seconds)
            assertEquals(1, parent.childCount)
            assertSame(author, parent.getChildAt(0))
        }
    }
    @Test fun disabledWhileDetachedStaysOffOnAttachUntilExplicitlyReenabled() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        for (disabled in listOf(config(false), null)) {
            parent.removeView(author)
            author.text = "latest detached name"
            bound.bind(second); bound.configure(disabled)
            assertEquals("latest detached name", author.text.toString())
            parent.addView(author)
            assertEquals("latest detached name", author.text.toString())
            author.text = "still disabled"
            assertEquals("still disabled", author.text.toString())
            bound.configure(config()); assertInline(author, "still disabled", second)
        }
    }
    @Test fun configReenabledDuringDetachWaitsForAttachAndUsesLatestHostSpans() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        parent.removeView(author)
        bound.configure(config(false)); bound.bind(second)
        val name = "[🇯🇵JP] latest"
        val firstSpan = StyleSpan(android.graphics.Typeface.BOLD)
        author.text = SpannableString(name).apply {
            setSpan(firstSpan, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        bound.configure(config(rainbow = true))
        assertEquals(name, author.text.toString())
        val latestSpan = ForegroundColorSpan(Color.MAGENTA)
        author.text = SpannableString(name).apply {
            setSpan(latestSpan, 0, length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        bound.configure(config()); assertEquals(name, author.text.toString())
        parent.addView(author)
        assertInline(author, name, second)
        assertSpan(author.text, latestSpan, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        assertEquals(-1, (author.text as Spanned).getSpanStart(firstSpan))
        bound.close()
        assertEquals(name, author.text.toString())
        assertSpan(author.text, latestSpan, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        assertNoModuleStyles(author.text, latestSpan)
    }
    @Test fun detachedConfigBindAndHostRenameDoNotCauseWatcherWrites() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        parent.removeView(author)
        val snapshots = mutableListOf<CharSequence>()
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) { snapshots += SpannedString(s ?: "") }
        }
        author.addTextChangedListener(watcher)
        try {
            author.text = "host update while detached"
            assertEquals(1, snapshots.size)
            repeat(4) { bound.bind(second); bound.configure(config(it % 2 == 0)) }
            assertEquals(1, snapshots.size)
            assertEquals("host update while detached", author.text.toString())
            bound.configure(config()); assertEquals(1, snapshots.size)
        } finally { author.removeTextChangedListener(watcher) }
        parent.addView(author)
        assertInline(author, "host update while detached", second)
    }
    @Test fun bindingBeforeFirstAttachDefersRenderingButStandaloneControllerStillWorks() {
        val author = label("before mount")
        assertFalse(author.isAttachedToWindow)
        val bound = inline(author, "aid")
        assertEquals("before mount", author.text.toString())
        author.text = "latest before mount"
        bound.bind(second); bound.configure(config())
        assertEquals("latest before mount", author.text.toString())
        val parent = mount(author)
        assertInline(author, "latest before mount", second)
        assertEquals(1, parent.childCount)
        val standalone = label("standalone")
        controller(standalone).apply { configure(config()); bind(first) }
        assertFalse(standalone.isAttachedToWindow)
        assertInline(standalone, "standalone")
    }
    @Test fun releaseWhileDetachedPreservesLatestSpansAndCannotResurrect() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        parent.removeView(author)
        val name = "[🇯🇵JP] released"
        val span = ForegroundColorSpan(Color.MAGENTA)
        author.text = SpannableString(name).apply {
            setSpan(span, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        PublishMetadataHook.releaseInline("aid"); PublishMetadataHook.releaseInline("aid")
        assertEquals(name, author.text.toString())
        assertSpan(author.text, span, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        bound.bind(second); bound.configure(config())
        repeat(3) {
            parent.addView(author)
            assertEquals(name, author.text.toString()); assertNoModuleStyles(author.text, span)
            parent.removeView(author)
        }
        author.text = "host after release"; parent.addView(author)
        assertEquals("host after release", author.text.toString())
        assertEquals(1, parent.childCount)
    }
    @Test fun closeWhileDetachedKeepsLatestNameAndNeverResumesClosedController() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        parent.removeView(author)
        val name = "latest before close"
        val span = StyleSpan(android.graphics.Typeface.ITALIC)
        author.text = SpannableString(name).apply {
            setSpan(span, 0, length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        bound.close(); bound.close(); bound.configure(config()); bound.bind(second)
        parent.addView(author)
        assertEquals(name, author.text.toString())
        assertSpan(author.text, span, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        assertNoModuleStyles(author.text)
        author.text = "after closed attach"
        assertEquals("after closed attach", author.text.toString())
    }
    @Test fun disposeWhileDetachedCannotResurrectOrOverwriteLatestHostText() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        parent.removeView(author)
        val name = "latest before dispose"
        val span = RelativeSizeSpan(1.2f)
        author.text = SpannableString(name).apply {
            setSpan(span, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
        assertEquals(name, author.text.toString())
        assertSpan(author.text, span, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        bound.bind(second); bound.configure(config())
        parent.addView(author)
        assertEquals(name, author.text.toString()); assertNoModuleStyles(author.text, span)
        author.text = "disposed host update"
        assertEquals("disposed host update", author.text.toString())
    }
    @Test fun newAidBoundWhileDetachedResumesOnlyNewestBindingAndLatestHostText() {
        val author = label("first creator")
        val parent = mount(author)
        val old = inline(author, "old", first)
        parent.removeView(author)
        author.text = "second creator"
        val fresh = inline(author, "new", second)
        assertNotSame(old, fresh)
        assertEquals("second creator", author.text.toString())
        old.bind(first); old.configure(config())
        PublishMetadataHook.releaseInline("old")
        val name = "[🇺🇦UA] latest creator"
        val span = StyleSpan(android.graphics.Typeface.BOLD)
        author.text = SpannableString(name).apply {
            setSpan(span, 1, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        parent.addView(author)
        assertInline(author, name, second)
        assertSpan(author.text, span, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        assertFalse(author.text.toString().contains(PublishMetadataRow.format(first)!!))
        PublishMetadataHook.releaseInline("old"); assertInline(author, name, second)
        PublishMetadataHook.releaseInline("new"); assertEquals(name, author.text.toString())
    }
    @Test fun sameAidMigrationWhileDetachedCannotReviveOldLabelOrReleaseNewOne() {
        val oldLabel = label("old creator")
        val parent = mount(oldLabel)
        val old = inline(oldLabel, "same-aid", first)
        parent.removeView(oldLabel)
        oldLabel.text = "latest old name"
        val freshLabel = label("new creator")
        val fresh = inline(freshLabel, "same-aid", second)
        assertNotSame(old, fresh)
        assertEquals("new creator", freshLabel.text.toString())
        old.bind(first); old.configure(config())
        parent.addView(oldLabel); parent.addView(freshLabel)
        assertEquals("latest old name", oldLabel.text.toString())
        assertInline(freshLabel, "new creator", second)
        repeat(3) {
            parent.removeView(oldLabel); parent.addView(oldLabel)
            assertEquals("latest old name", oldLabel.text.toString())
            assertInline(freshLabel, "new creator", second)
        }
        PublishMetadataHook.releaseInline("same-aid")
        assertEquals("new creator", freshLabel.text.toString())
        assertEquals(2, parent.childCount)
    }
    @Test fun captionedTransitionWhileDetachedRetiresInlineBindingWithoutRevival() {
        val author = label("creator")
        val parent = mount(author)
        val bound = inline(author, "aid")
        parent.removeView(author); author.text = "captioned creator"
        val caption = caption("native caption"); parent.addView(caption)
        assertTrue(PublishMetadataHook.renderPlacement(Any(), caption, author, "aid", true,
            config(), second, "JP"))
        assertTrue(PublishMetadataHook.hasDescriptionRow("aid"))
        bound.bind(first); bound.configure(config())
        parent.addView(author)
        assertEquals("captioned creator", author.text.toString())
        assertEquals("native caption", (caption.getChildAt(0) as TextView).text.toString())
        assertEquals(2, caption.childCount)
        assertEquals(2, parent.childCount)
    }
    @Test fun descriptionPromotesDetachedInlineAndRepeatedOldAttachesNeverDuplicateTime() {
        val author = label("[🇯🇵JP] creator")
        val parent = mount(author)
        val caption = caption("native caption"); parent.addView(caption)
        val owner = Any()
        repeat(4) {
            val bound = inline(author, "aid", first)
            assertInline(author, "[🇯🇵JP] creator")
            assertEquals(1, caption.childCount)
            parent.removeView(author)
            val row = PublishMetadataHook.ensureForOwner(owner, caption, config(), second, "JP", videoAid = "aid")
            assertEquals(2, caption.childCount)
            assertTrue(PublishMetadataHook.hasDescriptionRow("aid"))
            bound.bind(first); bound.configure(config())
            repeat(2) {
                parent.addView(author)
                assertEquals("[🇯🇵JP] creator", author.text.toString())
                assertSame(caption, row.row.parent)
                assertEquals(2, caption.childCount)
                parent.removeView(author)
            }
            parent.addView(author)
            val fresh = inline(author, "aid", first)
            assertNotSame(bound, fresh)
            assertNull(row.row.parent)
            assertEquals(1, caption.childCount)
            assertInline(author, "[🇯🇵JP] creator")
            assertEquals(1, Regex(" · ").findAll(author.text).count())
            assertEquals("native caption", (caption.getChildAt(0) as TextView).text.toString())
        }
        assertEquals(2, parent.childCount)
    }
    @Test fun inlineRegistryDoesNotStronglyRetainViewOwnedAttachmentListener() {
        val author = label("creator")
        val parent = mount(author)
        inline(author, "aid")
        parent.removeView(author)
        val registryField = PublishMetadataHook::class.java.getDeclaredField("inlineAuthors").apply { isAccessible = true }
        val registry = registryField.get(PublishMetadataHook) as java.util.WeakHashMap<*, *>
        val entry = registry[author]!!
        val fields = entry.javaClass.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        // Deterministic graph guard: no registry-held listener may capture controller -> label.
        assertEquals(setOf("controller", "aid"), fields.map { it.name }.toSet())
        val controllerField = fields.single { it.name == "controller" }.apply { isAccessible = true }
        assertTrue(controllerField.get(entry) is java.lang.ref.WeakReference<*>)
        parent.addView(author); assertInline(author, "creator")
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
        val name = "[🇯🇵JP] creator"
        val bold = StyleSpan(android.graphics.Typeface.BOLD)
        val color = ForegroundColorSpan(Color.MAGENTA)
        val size = RelativeSizeSpan(1.25f)
        val author = label(SpannableString(name).apply {
            setSpan(bold, 1, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSpan(color, 0, length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            setSpan(size, 0, length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        })
        author.setTextColor(Color.MAGENTA); author.alpha = 0.73f
        author.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 27f)
        author.setSingleLine(true); author.ellipsize = android.text.TextUtils.TruncateAt.END
        val lp = LinearLayout.LayoutParams(217, 83).apply {
            setMargins(3, 5, 7, 11); weight = 0.2f; gravity = android.view.Gravity.START
        }
        author.layoutParams = lp
        val hostText = author.text
        val typeface = author.typeface
        val hostTag = Any(); author.tag = hostTag
        var clicks = 0; author.setOnClickListener { clicks++ }
        val parent = mount(author)
        fun assertNativeAuthor() {
            assertEquals(name, author.text.toString()); assertSame(hostText, author.text)
            assertSpan(author.text, bold, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertSpan(author.text, color, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            assertSpan(author.text, size, 0, name.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
            assertEquals(3, (author.text as Spanned).getSpans(0, name.length, Any::class.java).size)
            assertNoModuleStyles(author.text, color, size)
            assertEquals(Color.MAGENTA, author.currentTextColor)
            assertEquals(0.73f, author.alpha, 0f); assertEquals(27f, author.textSize, 0f)
            assertSame(typeface, author.typeface); assertSame(hostTag, author.tag)
            assertTrue(author.isSingleLine); assertEquals(1, author.maxLines)
            assertEquals(android.text.TextUtils.TruncateAt.END, author.ellipsize)
            assertSame(lp, author.layoutParams)
            assertEquals(217, lp.width); assertEquals(83, lp.height)
            assertEquals(listOf(3, 5, 7, 11), listOf(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin))
            assertEquals(0.2f, lp.weight, 0f); assertEquals(android.view.Gravity.START, lp.gravity)
            assertSame(parent, author.parent); assertSame(author, parent.getChildAt(0))
            val before = clicks; assertTrue(author.performClick()); assertEquals(before + 1, clicks)
        }
        val caption = caption(""); parent.addView(caption)
        val description = caption.getChildAt(0) as TextView
        val descriptionLp = description.layoutParams
        val owner = Any()
        fun assertMetadata(row: LinearLayout, seconds: Long, region: String) {
            assertSame(caption, row.parent); assertSame(row, caption.getChildAt(1))
            assertEquals(2, caption.childCount); assertEquals(View.VISIBLE, row.visibility)
            assertTrue(PublishMetadataHook.hasDescriptionRow("blank"))
            val time = PublishMetadataRow.format(seconds)!!
            val visibleText = (0 until row.childCount).mapNotNull {
                (row.getChildAt(it) as? TextView)?.takeIf { label -> label.visibility == View.VISIBLE }
            }.joinToString("  ·  ") { it.text.toString() }
            assertEquals("$time  ·  $region", visibleText)
            assertEquals(1, Regex(Regex.escape(time)).findAll(visibleText).count())
            assertEquals(1, Regex(Regex.escape(region)).findAll(visibleText).count())
            assertEquals("$time  ·  ${region.removeSuffix(" \uFFFC")}", row.contentDescription.toString())
        }
        var originalRow: LinearLayout? = null
        // The exact description root owns metadata even when the caption is blank.
        repeat(8) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "blank", false,
                config(locale = "en"), first, "JP"))
            val row = caption.getChildAt(1) as LinearLayout
            if (originalRow == null) originalRow = row
            assertSame(originalRow, row); assertMetadata(row, first, "(JP) Japan \uFFFC")
            assertNativeAuthor()
            assertSame(description, caption.getChildAt(0)); assertSame(descriptionLp, description.layoutParams)
            assertEquals("", description.text.toString()); assertEquals(2, parent.childCount)
        }
        val row = originalRow!!
        for (disabled in listOf(config(false, locale = "en"), null)) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "blank", false,
                disabled, second, "US"))
            assertSame(row, caption.getChildAt(1)); assertSame(caption, row.parent)
            assertEquals(View.GONE, row.visibility); assertNull(row.contentDescription)
            assertEquals(0, row.layoutParams.height); assertEquals(2, caption.childCount)
            assertNativeAuthor()
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "blank", false,
                config(locale = "en"), second, "US"))
            assertMetadata(row, second, "(US) United States \uFFFC"); assertNativeAuthor()
            assertFalse(row.contentDescription.toString().contains(PublishMetadataRow.format(first)!!))
        }
        for (invalid in listOf<Long?>(null, 0L, -1L, Long.MIN_VALUE, 253402300800L, Long.MAX_VALUE)) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "blank", false,
                config(locale = "en"), invalid, "JP"))
            assertSame(row, caption.getChildAt(1)); assertEquals(View.GONE, row.visibility)
            assertNull(row.contentDescription); assertEquals(0, row.layoutParams.height)
            assertEquals(2, caption.childCount); assertNativeAuthor()
        }
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "blank", false,
            config(locale = "en"), first, "JP"))
        assertMetadata(row, first, "(JP) Japan \uFFFC")
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
        assertNull(row.parent); assertFalse(PublishMetadataHook.hasDescriptionRow("blank"))
        assertEquals(1, caption.childCount); assertSame(description, caption.getChildAt(0))
        assertEquals("", description.text.toString()); assertEquals(2, parent.childCount)
        assertNativeAuthor()
    }
    @Test fun realPlacementCaptionedBlankCaptionedPreservesNativeCaptionAndAuthor() {
        val name = "[🇯🇵JP] creator"
        val bold = StyleSpan(android.graphics.Typeface.BOLD)
        val color = ForegroundColorSpan(Color.MAGENTA)
        val size = RelativeSizeSpan(1.25f)
        val author = label(SpannableString(name).apply {
            setSpan(bold, 1, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSpan(color, 0, length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            setSpan(size, 0, length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        })
        author.setTextColor(Color.MAGENTA); author.alpha = 0.73f
        author.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 27f)
        author.setSingleLine(true); author.ellipsize = android.text.TextUtils.TruncateAt.END
        val lp = LinearLayout.LayoutParams(217, 83).apply {
            setMargins(3, 5, 7, 11); weight = 0.2f; gravity = android.view.Gravity.START
        }
        author.layoutParams = lp
        val hostText = author.text
        val typeface = author.typeface
        val hostTag = Any(); author.tag = hostTag
        var clicks = 0; author.setOnClickListener { clicks++ }
        val parent = mount(author)
        fun assertNativeAuthor() {
            assertEquals(name, author.text.toString()); assertSame(hostText, author.text)
            assertSpan(author.text, bold, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertSpan(author.text, color, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            assertSpan(author.text, size, 0, name.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
            assertEquals(3, (author.text as Spanned).getSpans(0, name.length, Any::class.java).size)
            assertNoModuleStyles(author.text, color, size)
            assertEquals(Color.MAGENTA, author.currentTextColor)
            assertEquals(0.73f, author.alpha, 0f); assertEquals(27f, author.textSize, 0f)
            assertSame(typeface, author.typeface); assertSame(hostTag, author.tag)
            assertTrue(author.isSingleLine); assertEquals(1, author.maxLines)
            assertEquals(android.text.TextUtils.TruncateAt.END, author.ellipsize)
            assertSame(lp, author.layoutParams)
            assertEquals(217, lp.width); assertEquals(83, lp.height)
            assertEquals(listOf(3, 5, 7, 11), listOf(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin))
            assertEquals(0.2f, lp.weight, 0f); assertEquals(android.view.Gravity.START, lp.gravity)
            assertSame(parent, author.parent); assertSame(author, parent.getChildAt(0))
            val before = clicks; assertTrue(author.performClick()); assertEquals(before + 1, clicks)
        }
        val caption = caption(); parent.addView(caption)
        val description = caption.getChildAt(0) as TextView
        description.setTextColor(Color.MAGENTA)
        val hostSpan = StyleSpan(android.graphics.Typeface.ITALIC)
        description.text = SpannableString("native caption").apply {
            setSpan(hostSpan, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        val descriptionText = description.text
        val descriptionLp = description.layoutParams
        fun assertNativeCaption() {
            assertSame(description, caption.getChildAt(0)); assertSame(descriptionText, description.text)
            assertEquals("native caption", description.text.toString())
            assertEquals(Color.MAGENTA, description.currentTextColor); assertEquals(1f, description.alpha, 0f)
            assertSame(descriptionLp, description.layoutParams)
            assertSpan(description.text, hostSpan, 0, "native caption".length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        val owner = Any()
        fun assertMetadata(row: LinearLayout, seconds: Long, region: String) {
            assertSame(caption, row.parent); assertSame(row, caption.getChildAt(1))
            assertEquals(2, caption.childCount); assertEquals(View.VISIBLE, row.visibility)
            assertTrue(PublishMetadataHook.hasDescriptionRow("aid"))
            val time = PublishMetadataRow.format(seconds)!!
            val visibleText = (0 until row.childCount).mapNotNull {
                (row.getChildAt(it) as? TextView)?.takeIf { label -> label.visibility == View.VISIBLE }
            }.joinToString("  ·  ") { it.text.toString() }
            assertEquals("$time  ·  $region", visibleText)
            assertEquals(1, Regex(Regex.escape(time)).findAll(visibleText).count())
            assertEquals(1, Regex(Regex.escape(region)).findAll(visibleText).count())
            assertEquals("$time  ·  ${region.removeSuffix(" \uFFFC")}", row.contentDescription.toString())
        }
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", true,
            config(locale = "en"), first, "JP"))
        val originalRow = caption.getChildAt(1) as LinearLayout
        assertMetadata(originalRow, first, "(JP) Japan \uFFFC"); assertNativeAuthor(); assertNativeCaption()
        repeat(5) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", true,
                config(locale = "en"), first, "JP"))
            assertMetadata(originalRow, first, "(JP) Japan \uFFFC"); assertNativeAuthor(); assertNativeCaption()
        }
        // Callback emptiness must neither unmount the row nor write into host text.
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", false,
            config(locale = "en"), second, "JP"))
        assertMetadata(originalRow, second, "(JP) Japan \uFFFC"); assertNativeAuthor(); assertNativeCaption()
        assertFalse(originalRow.contentDescription.toString().contains(PublishMetadataRow.format(first)!!))
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", true,
            config(locale = "en"), second, "JP"))
        assertMetadata(originalRow, second, "(JP) Japan \uFFFC"); assertNativeAuthor(); assertNativeCaption()
        author.text = "captioned rename"
        assertEquals("captioned rename", author.text.toString())
        assertTrue(PublishMetadataHook.renderPlacement(owner, caption, author, "aid", false,
            config(locale = "en"), second, "JP"))
        assertEquals("captioned rename", author.text.toString()); assertSame(lp, author.layoutParams)
        assertMetadata(originalRow, second, "(JP) Japan \uFFFC"); assertNativeCaption()
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
        assertNull(originalRow.parent); assertFalse(PublishMetadataHook.hasDescriptionRow("aid"))
        assertEquals(1, caption.childCount); assertNativeCaption()
        assertEquals("captioned rename", author.text.toString())
        assertSame(lp, author.layoutParams); assertEquals(2, parent.childCount)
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
        val name = "[🇯🇵JP] creator"
        val bold = StyleSpan(android.graphics.Typeface.BOLD)
        val color = ForegroundColorSpan(Color.MAGENTA)
        val size = RelativeSizeSpan(1.25f)
        val author = label(SpannableString(name).apply {
            setSpan(bold, 1, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSpan(color, 0, length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            setSpan(size, 0, length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        })
        author.setTextColor(Color.MAGENTA); author.alpha = 0.73f
        author.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 27f)
        author.setSingleLine(true); author.ellipsize = android.text.TextUtils.TruncateAt.END
        val lp = LinearLayout.LayoutParams(217, 83).apply {
            setMargins(3, 5, 7, 11); weight = 0.2f; gravity = android.view.Gravity.START
        }
        author.layoutParams = lp
        val hostText = author.text
        val typeface = author.typeface
        val hostTag = Any(); author.tag = hostTag
        var clicks = 0; author.setOnClickListener { clicks++ }
        val parent = mount(author)
        fun assertNativeAuthor() {
            assertEquals(name, author.text.toString()); assertSame(hostText, author.text)
            assertSpan(author.text, bold, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertSpan(author.text, color, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            assertSpan(author.text, size, 0, name.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
            assertEquals(3, (author.text as Spanned).getSpans(0, name.length, Any::class.java).size)
            assertNoModuleStyles(author.text, color, size)
            assertEquals(Color.MAGENTA, author.currentTextColor)
            assertEquals(0.73f, author.alpha, 0f); assertEquals(27f, author.textSize, 0f)
            assertSame(typeface, author.typeface); assertSame(hostTag, author.tag)
            assertTrue(author.isSingleLine); assertEquals(1, author.maxLines)
            assertEquals(android.text.TextUtils.TruncateAt.END, author.ellipsize)
            assertSame(lp, author.layoutParams)
            assertEquals(217, lp.width); assertEquals(83, lp.height)
            assertEquals(listOf(3, 5, 7, 11), listOf(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin))
            assertEquals(0.2f, lp.weight, 0f); assertEquals(android.view.Gravity.START, lp.gravity)
            assertSame(parent, author.parent); assertSame(author, parent.getChildAt(0))
            val before = clicks; assertTrue(author.performClick()); assertEquals(before + 1, clicks)
        }
        val caption = caption(""); parent.addView(caption)
        val description = caption.getChildAt(0) as TextView
        val owner = Any()
        fun assertMetadata(row: LinearLayout, seconds: Long, region: String) {
            assertSame(caption, row.parent); assertSame(row, caption.getChildAt(1))
            assertEquals(2, caption.childCount); assertEquals(View.VISIBLE, row.visibility)
            assertTrue(PublishMetadataHook.hasDescriptionRow("blank"))
            val time = PublishMetadataRow.format(seconds)!!
            val visibleText = (0 until row.childCount).mapNotNull {
                (row.getChildAt(it) as? TextView)?.takeIf { label -> label.visibility == View.VISIBLE }
            }.joinToString("  ·  ") { it.text.toString() }
            assertEquals("$time  ·  $region", visibleText)
            assertEquals(1, Regex(Regex.escape(time)).findAll(visibleText).count())
            assertEquals(1, Regex(Regex.escape(region)).findAll(visibleText).count())
            assertEquals("$time  ·  ${region.removeSuffix(" \uFFFC")}", row.contentDescription.toString())
        }
        var originalRow: LinearLayout? = null
        // Missing nickname is not missing placement: an exact caption still owns the row.
        val regions = listOf(Triple("en", "JP", "(JP) Japan \uFFFC"), Triple("en", "US", "(US) United States \uFFFC"),
            Triple("zh-CN", "JP", "（JP）日本 \uFFFC"), Triple("zh-CN", "US", "（US）美国 \uFFFC"))
        for (hasCaption in listOf(false, true)) for ((locale, raw, expected) in regions) {
            assertTrue(PublishMetadataHook.renderPlacement(owner, caption, null, "blank", hasCaption,
                config(locale = locale), first, raw))
            val row = caption.getChildAt(1) as LinearLayout
            if (originalRow == null) originalRow = row
            assertSame(originalRow, row); assertMetadata(row, first, expected); assertNativeAuthor()
            assertSame(description, caption.getChildAt(0)); assertEquals("", description.text.toString())
        }
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
        assertNull(originalRow!!.parent); assertFalse(PublishMetadataHook.hasDescriptionRow("blank"))
        assertEquals(1, caption.childCount); assertNativeAuthor()
        val nativeTime = TextView(activity).apply { id = 2131400082; text = "2 days ago" }
        parent.addView(nativeTime)
        val nativeText = nativeTime.text; val nativeLp = nativeTime.layoutParams
        // No exact caption means retry. Neither a nickname nor native time is a safe fallback.
        for (candidate in listOf<TextView?>(null, author)) for (hasCaption in listOf(false, true)) {
            repeat(3) {
                assertFalse(PublishMetadataHook.renderPlacement(owner, null, candidate, "missing", hasCaption,
                    config(locale = "en"), second, "US"))
                assertFalse(PublishMetadataHook.hasDescriptionRow("missing")); assertNativeAuthor()
                assertEquals(1, caption.childCount); assertSame(description, caption.getChildAt(0))
                assertEquals(3, parent.childCount); assertSame(caption, parent.getChildAt(1))
                assertSame(nativeTime, parent.getChildAt(2)); assertSame(nativeText, nativeTime.text)
                assertSame(nativeLp, nativeTime.layoutParams); assertEquals(View.VISIBLE, nativeTime.visibility)
                assertEquals("2 days ago", nativeTime.text.toString())
            }
        }
        PublishMetadataHook.disposeRows(); PublishMetadataHook.disposeRows()
        assertNativeAuthor(); assertEquals(1, caption.childCount); assertEquals(3, parent.childCount)
        assertEquals("2 days ago", nativeTime.text.toString()); assertEquals(View.VISIBLE, nativeTime.visibility)
    }
    @Test fun localizedRegionsFollowTimestampWithoutChangingAuthorPrefix() {
        val name = "[🇺🇸US] pinkvibe"
        val label = label(name)
        val author = controller(label)
        val cases = listOf(Triple("en", "JP", "(JP) Japan \uFFFC"),
            Triple("en", "us", "(US) United States \uFFFC"),
            Triple("en", "BY", "(BY) Belarus \uFFFC"),
            Triple("zh-CN", "JP", "（JP）日本 \uFFFC"), Triple("zh-CN", "us", "（US）美国 \uFFFC"))
        for ((locale, raw, expected) in cases) {
            author.configure(config(locale = locale))
            repeat(4) {
                author.bind(first, raw)
                assertInline(label, name, region = expected)
            }
        }
    }
    @Test fun sameAidLatestRegionAndMissingOrInvalidRegionsNeverKeepStaleSuffix() {
        val label = label("[🇺🇸US] creator")
        mount(label)
        val config = config(locale = "en")
        val bound = PublishMetadataHook.ensureInlineAuthor(label, "aid", config, first, "JP")
        assertInline(label, "[🇺🇸US] creator", region = "(JP) Japan \uFFFC")
        for (raw in listOf(" us ", null, "", "  ", "USA", "12", "🇯🇵", "JP extra")) {
            bound.bind(first, "JP")
            assertInline(label, "[🇺🇸US] creator", region = "(JP) Japan \uFFFC")
            assertSame(bound, PublishMetadataHook.ensureInlineAuthor(label, "aid", config, second, raw))
            assertInline(label, "[🇺🇸US] creator", second,
                if (raw == " us ") "(US) United States \uFFFC" else null)
        }
        bound.bind(first, "JP")
        assertInline(label, "[🇺🇸US] creator", region = "(JP) Japan \uFFFC")
        bound.bind(second)
        assertInline(label, "[🇺🇸US] creator", second)
        bound.bind(second, "JP")
        assertSame(bound, PublishMetadataHook.ensureInlineAuthor(label, "aid", config, first))
        assertInline(label, "[🇺🇸US] creator")
    }
    @Test fun localeReconfigureRelocalizesBoundRegionWithoutRebinding() {
        val label = label()
        val author = controller(label)
        author.configure(config(locale = "en")); author.bind(first, "us")
        assertInline(label, "creator", region = "(US) United States \uFFFC")
        author.configure(config(locale = "zh-CN"))
        assertInline(label, "creator", region = "（US）美国 \uFFFC")
        author.configure(config(locale = "en"))
        assertInline(label, "creator", region = "(US) United States \uFFFC")
    }
    @Test fun validRegionNeverRendersWithoutValidTimestamp() {
        val label = label("[🇺🇸US] creator")
        val author = controller(label)
        author.configure(config(locale = "en"))
        for (invalid in listOf<Long?>(null, 0L, -1L, Long.MIN_VALUE, 253402300800L, Long.MAX_VALUE)) {
            author.bind(first, "JP")
            assertInline(label, "[🇺🇸US] creator", region = "(JP) Japan \uFFFC")
            author.bind(invalid, "JP")
            assertEquals("[🇺🇸US] creator", label.text.toString())
            assertNoModuleStyles(label.text)
        }
        author.bind(second, "us")
        assertInline(label, "[🇺🇸US] creator", second, "(US) United States \uFFFC")
    }
    @Test fun regionWatcherRewritesPreserveHostSpansAndSuffixStyling() {
        val name = "[🇺🇸US] creator"
        val label = label(name)
        label.setTextColor(Color.MAGENTA); label.alpha = 0.73f
        val author = controller(label)
        author.configure(config(locale = "en")); author.bind(first, "JP")
        val bold = StyleSpan(android.graphics.Typeface.BOLD)
        val color = ForegroundColorSpan(Color.MAGENTA)
        val size = RelativeSizeSpan(1.25f)
        label.text = SpannableString(label.text).apply {
            setSpan(bold, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSpan(color, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            setSpan(size, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        fun assertHost() {
            assertSpan(label.text, bold, 1, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertSpan(label.text, color, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertSpan(label.text, size, 0, name.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        }
        for (rainbow in listOf(false, true, false)) {
            label.text = label.text.toString()
            author.configure(config(rainbow = rainbow, locale = "en"))
            author.bind(second, "us")
            assertInline(label, name, second, "(US) United States \uFFFC"); assertHost()
            assertEquals(Color.MAGENTA, label.currentTextColor)
            assertEquals(0.73f, label.alpha, 0f)
            val text = label.text as Spanned
            val suffixSize = text.getSpans(0, text.length, RelativeSizeSpan::class.java).single { it !== size }
            assertEquals(0.8f, suffixSize.sizeChange, 0f)
            assertSpan(text, suffixSize, name.length, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val colors = text.getSpans(0, text.length, ForegroundColorSpan::class.java).filter { it !== color }
            assertEquals(text.length - name.length, colors.sumOf { text.getSpanEnd(it) - text.getSpanStart(it) })
            val flag = RegionIconSpan.PLACEHOLDER
            val flagStart = text.toString().indexOf(flag, name.length)
            assertTrue("US suffix must contain the Canvas icon", flagStart >= name.length)
            assertEquals("Canvas icon occupies one object replacement code unit", 1, flag.length)
            val flagSpans = colors.filter { text.getSpanStart(it) == flagStart && text.getSpanEnd(it) == flagStart + flag.length }
            assertEquals("one ForegroundColorSpan must cover the exact Canvas icon", 1, flagSpans.size)
            colors.forEach {
                assertTrue(text.getSpanStart(it) >= name.length)
                assertEquals(38 * 255 / 100, Color.alpha(it.foregroundColor))
                if (!rainbow) assertEquals(Color.parseColor("#448AFF") and 0xFFFFFF, it.foregroundColor and 0xFFFFFF)
            }
        }
        author.configure(null)
        assertEquals(name, label.text.toString()); assertHost(); assertNoModuleStyles(label.text, color, size)
        author.configure(config(locale = "en"))
        assertInline(label, name, second, "(US) United States \uFFFC"); assertHost()
        val renamed = "[🇺🇦UA] latest"
        label.text = SpannableString(renamed).apply {
            setSpan(color, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        assertInline(label, renamed, second, "(US) United States \uFFFC")
        author.close()
        assertEquals(renamed, label.text.toString()); assertNoModuleStyles(label.text, color)
        assertSpan(label.text, color, 0, renamed.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
    @Test fun regionDetachReattachAndDisableReenableNeverDuplicateSuffix() {
        val label = label("[🇺🇸US] creator")
        val parent = mount(label)
        val bound = PublishMetadataHook.ensureInlineAuthor(label, "aid", config(locale = "en"), first, "JP")
        assertInline(label, "[🇺🇸US] creator", region = "(JP) Japan \uFFFC")
        repeat(3) { index ->
            parent.removeView(label)
            assertEquals(if (index == 0) "[🇺🇸US] creator" else "[🇺🇸US] detached${index - 1}", label.text.toString())
            assertNoModuleStyles(label.text)
            val name = "[🇺🇸US] detached$index"
            val span = StyleSpan(android.graphics.Typeface.BOLD)
            label.text = SpannableString(name).apply { setSpan(span, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
            bound.bind(second, " us "); bound.configure(config(false, locale = "zh-CN"))
            parent.addView(label)
            assertEquals(name, label.text.toString()); assertNoModuleStyles(label.text)
            bound.configure(config(locale = "zh-CN"))
            assertInline(label, name, second, "（US）美国 \uFFFC")
            assertSpan(label.text, span, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            parent.removeView(label)
            bound.configure(config(locale = "en"))
            assertEquals(name, label.text.toString()); assertNoModuleStyles(label.text)
            parent.addView(label)
            assertInline(label, name, second, "(US) United States \uFFFC")
            bound.configure(null); assertEquals(name, label.text.toString()); assertNoModuleStyles(label.text)
            bound.configure(config(locale = "en"))
            assertInline(label, name, second, "(US) United States \uFFFC")
            assertSpan(label.text, span, 0, name.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            assertEquals(1, parent.childCount); assertSame(label, parent.getChildAt(0))
        }
        PublishMetadataHook.releaseInline("aid")
        assertEquals("[🇺🇸US] detached2", label.text.toString())
        bound.bind(first, "JP"); bound.configure(config(locale = "en"))
        assertEquals("[🇺🇸US] detached2", label.text.toString()); assertNoModuleStyles(label.text)
    }
    @Test fun visibleTimeRequiresAttachedShownEnabledValidMarkedSuffix() {
        val label = label()
        val author = controller(label)
        author.configure(config(locale = "en")); author.bind(first, "JP")
        assertFalse(author.hasVisibleTime())
        val parent = mount(label)
        assertTrue(author.hasVisibleTime())
        label.visibility = View.INVISIBLE
        assertFalse(author.hasVisibleTime())
        label.visibility = View.VISIBLE
        parent.visibility = View.GONE
        assertFalse(author.hasVisibleTime())
        parent.visibility = View.VISIBLE
        assertTrue(author.hasVisibleTime())
        author.configure(config(false)); assertFalse(author.hasVisibleTime())
        author.configure(config()); author.bind(null, "JP"); assertFalse(author.hasVisibleTime())
        author.bind(first, "JP"); assertTrue(author.hasVisibleTime())
        val text = label.text as android.text.Spannable
        val suffix = text.getSpans(0, text.length, Any::class.java).single {
            it.javaClass.enclosingClass == AuthorTimestamp::class.java && it.javaClass.simpleName == "Suffix"
        }
        text.removeSpan(suffix)
        assertFalse(author.hasVisibleTime()) // Same characters/config/time are not an owned suffix.
        text.setSpan(suffix, "creator".length, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        assertTrue(author.hasVisibleTime())
        parent.removeView(label); assertFalse(author.hasVisibleTime())
        parent.addView(label); assertTrue(author.hasVisibleTime())
        author.close(); assertFalse(author.hasVisibleTime())
    }

    @Test fun expandedModuleIconNeverConsumesNicknameOrHostReplacementOnRebindDisableAndClose() {
        val name = "creator \uFFFC 🇵🇭"
        for (action in listOf("rebind", "disable", "close")) {
            val hostIcon = RegionIconSpan("PH", checkNotNull(RegionFlagAssets().bitmap(activity, "PH")))
            val hostText = SpannableString(name).apply {
                setSpan(hostIcon, 8, 9, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
            val label = label(hostText)
            val author = controller(label)
            author.configure(config(locale = "en")); author.bind(first, "PH")
            fun assertHost() {
                assertTrue(label.text.toString().startsWith(name))
                assertSpan(label.text, hostIcon, 8, 9, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
            val expanded = android.text.SpannableStringBuilder(label.text)
            val owned = expanded.getSpans(name.length, expanded.length, RegionIconSpan::class.java)
                .single { it !== hostIcon }
            expanded.setSpan(owned, 0, expanded.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            label.text = expanded
            assertHost()
            // Mutate the live span without a text event, so each lifecycle action
            // itself must clean an owned icon whose host-expanded bounds hit the name.
            val live = label.text as android.text.Spannable
            val liveOwned = live.getSpans(name.length, live.length, RegionIconSpan::class.java).single { it !== hostIcon }
            live.setSpan(liveOwned, 0, live.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            when (action) {
                "rebind" -> author.bind(second, "BY")
                "disable" -> author.configure(config(enabled = false))
                "close" -> author.close()
            }
            assertHost()
            val text = label.text as Spanned
            assertEquals(-1, text.getSpanStart(owned))
            assertEquals(-1, text.getSpanStart(liveOwned))
            val remaining = text.getSpans(0, text.length, RegionIconSpan::class.java)
            assertEquals(if (action == "rebind") 2 else 1, remaining.size)
            if (action == "rebind") assertTrue(text.toString().endsWith("(BY) Belarus \uFFFC"))
            else assertEquals(name, text.toString())
            author.close(); assertEquals(name, label.text.toString()); assertHost()
        }
    }

    @Test fun actualCountryBitmapSuffixOwnsNoNicknameSpansAcrossCountryChangesAndCleanup() {
        val name = "creator 🇨🇳 🇭🇰 🇲🇴"
        val label = label(name)
        val author = controller(label)
        author.configure(config(rainbow = true, locale = "en"))
        for (code in listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU")) {
            author.bind(first, code)
            val text = label.text as Spanned
            val icon = text.getSpans(0, text.length, RegionIconSpan::class.java).single()
            assertEquals(code, icon.countryCode)
            assertTrue(icon.bitmap.sameAs(RegionFlagAssets().bitmap(activity, code)!!))
            assertTrue(text.getSpanStart(icon) >= name.length)
            assertEquals(text.length, text.getSpanEnd(icon))
            assertEquals(0, text.getSpans(0, name.length, RegionIconSpan::class.java).size)
            assertTrue(text.toString().startsWith(name + " · "))
            val color = text.getSpans(text.length - 1, text.length, ForegroundColorSpan::class.java).single()
            assertEquals(38 * 255 / 100, Color.alpha(color.foregroundColor))
        }
        author.configure(config(false))
        assertEquals(name, label.text.toString()); assertNoModuleStyles(label.text)
        author.configure(config(locale = "zh-CN")); author.bind(second, "MO")
        assertEquals("MO", (label.text as Spanned).getSpans(0, label.length(), RegionIconSpan::class.java).single().countryCode)
        author.close(); assertEquals(name, label.text.toString()); assertNoModuleStyles(label.text)
    }
}
