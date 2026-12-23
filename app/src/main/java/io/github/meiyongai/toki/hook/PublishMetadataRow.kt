package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Immutable layout generation, selected only after the complete reflection contract resolves. */
internal data class PublishMetadataLayoutSpec(
    val caption: Int, val description: Int, val nativeTime: Int, val nickname: Int,
    val author: Int, val strip: Int, val wrapper: Int, val carrier: Int,
    val slot: Int, val outer: Int, val titleCarrier: Int = 0, val nativeCarrier: Int = 0
) {
    companion object {
        val LEGACY = PublishMetadataLayoutSpec(2131368691, 2131370170, 2131400082, 2131397052,
            0x7f0a2d20, 0x7f0a70ad, 2131368686, 2131368689, 2131377535, 2131364361)
        // Pinned 48.1.3 b6p/b71 XML, 06Gd constructor and 0FqJ reparent body.
        val EXACT_4813 = PublishMetadataLayoutSpec(0x7f0a1a91, 0x7f0a2057, 0x7f0a94ae, 0x7f0a88ee,
            0x7f0a2ccc, 0x7f0a700c, 0x7f0a1a8c, 0x7f0a1a8f, 0x7f0a3d1b, 0x7f0a09d8)
        // Pinned bl0/bko roots plus the local gg9/mxl/dcb runtime slot from mount logs.
        val EXACT_4823 = PublishMetadataLayoutSpec(0x7f0a1a56, 0x7f0a2047, 0x7f0a9424, 0x7f0a8875,
            0x7f0a2ca3, 0x7f0a6fd2, 0x7f0a1a51, 0, 0x7f0a3ce9, 0x7f0a09b5, 0x7f0a1a54)
        // Pinned 48.3.3 blc/blo XML: LLJZ is id/title and LLLI is the horizontal author row.
        // blo root jz7 (InteractConstraintLayout) is wrapped by the dynamic gl_ (05Xf)
        // container before the vertical n1c/dir slot. The same gl_ also owns the
        // desc and multi-tag roots; the runtime wrapper 08Z3 extends 068n (LinearLayout).
        val EXACT_4833 = PublishMetadataLayoutSpec(0x7f0a1a43, 0x7f0a2017, 0x7f0a93c1, 0x7f0a8835,
            0x7f0a2c4c, 0x7f0a6fa0, 0x7f0a1a3e, 0, 0x7f0a3ca7, 0x7f0a09d6,
            nativeCarrier = 0x7f0a1a41)
        fun forMembers(m: PublishMetadataContract.Members, identity: String?): PublishMetadataLayoutSpec = forAbi(
            identity, m.authorBind.name, m.authorUpdate.name, m.authorRoot.name, m.nativeTimeField.name,
            m.nicknameField.name, m.authorStripField.name)
        internal fun forAbi(identity: String?, bind: String, update: String, root: String, nativeTime: String,
                            nickname: String, strip: String): PublishMetadataLayoutSpec = when {
            HostSymbols.is4833(identity) && bind == "pu" && update == "c2" && root == "Kn" &&
                nativeTime == "LLJZIJLIL" && nickname == "LLJZ" && strip == "LLLI" -> EXACT_4833
            HostSymbols.is482x(identity) && bind == "tt" && update == "d2" && root == "Zn" -> EXACT_4823
            identity == HostSymbols.HOST_4813_IDENTITY && bind == "Ws" && update == "Y1" && root == "Yn" && nativeTime == "LLJLL" &&
                nickname == "LLJLILLLLZIIL" && strip == "LLL" -> EXACT_4813
            else -> LEGACY
        }
    }
}

/** In-flow metadata anchored to the verified description subtree, independent of side controls. */
internal class PublishMetadataRow internal constructor(private val container: LinearLayout, private val authorFallback: Boolean = false, internal val layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY) : AutoCloseable {
    internal fun owns(candidate: LinearLayout) = !closed && container === candidate
    internal val row = object : LinearLayout(container.context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            // Resolve wrapping/content BEFORE child measurement. Doing this in an
            // onLayout listener invalidates TextView.layout after layout already ran.
            val width = if (View.MeasureSpec.getMode(widthMeasureSpec) == View.MeasureSpec.UNSPECIFIED) 0
                else View.MeasureSpec.getSize(widthMeasureSpec)
            fitLines(width)
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }.apply { orientation = LinearLayout.VERTICAL }
    private val spacer: View = row
    private val time = TextView(container.context).apply { setSingleLine(true); maxLines = 1; ellipsize = null }
    // TextView.isSingleLine() was not public before API 29. This private label is
    // only changed here, so retain its setter state rather than calling that getter.
    private var timeSingleLine = true
    private val regionText = TextView(container.context).apply { maxLines = Int.MAX_VALUE; isSingleLine = false; ellipsize = null }
    private val timeSpectrum = PublishMetadataSpectrum(time)
    private val regionSpectrum = PublishMetadataSpectrum(regionText)
    private val description: View? get() = if (authorFallback) null else container.findViewById(layout.description)
    // Compatibility for explicitly verified targets; production binds the exact host field in Hook.
    private val nativeTimes = java.util.WeakHashMap<View, java.lang.ref.WeakReference<NativeTimestampVisibility>>()
    internal fun setNativeRelativeTimes(views: List<View>) {
        restoreNativeTimes()
        val replacement = java.lang.ref.WeakReference(this)
        for (view in views) if (view is TextView && view.id == layout.nativeTime && view !== description && view.parent === container) {
            val controller = NativeTimestampVisibility(view) { replacement.get()?.hasVisibleTime() == true }
            nativeTimes[view] = java.lang.ref.WeakReference(controller)
            controller.setSuppressed(true)
        }
    }
    private fun restoreNativeTimes() {
        nativeTimes.values.toList().forEach { it.get()?.close() }; nativeTimes.clear()
    }
    private var seconds: Long? = null
    private var creatorRegion: String? = null
    private var workRegion = false
    private var config: ConfigSnapshot? = null
    private var closed = false
    private val draw = ViewTreeObserver.OnPreDrawListener { position(); true }
    private val relayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> position() }
    private val scroll = ViewTreeObserver.OnScrollChangedListener { position() }
    private fun anchorBlock(): View? {
        // Re-resolve after host remounts: a cached description may belong to an old parent.
        val desc = description
        if (desc != null) return generateSequence(desc) { it.parent as? View }
            .firstOrNull { it.parent === container }
        // A caption-less VideoDescAssem is valid. Its exact content root is the anchor,
        // not a child of itself. Append after host content, excluding our own row.
        return (container.childCount - 1 downTo 0).map { container.getChildAt(it) }
            .firstOrNull { it !== spacer }
    }
    private fun anchorSpacer() {
        val block = anchorBlock()
        // Compare predecessor rather than raw indices: removing the row before an anchor
        // shifts the anchor index. Never detach/re-add on an ordinary like/layout pass.
        val current = container.indexOfChild(spacer)
        val desired = if (block == null) 0 else container.indexOfChild(block) + 1
        if (current >= 0 && current == desired) return
        val params = spacer.layoutParams ?: LinearLayout.LayoutParams(-1, -2)
        (spacer.parent as? ViewGroup)?.removeView(spacer)
        container.addView(spacer, if (block == null) 0 else container.indexOfChild(block) + 1, params)
    }
    private val attach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { container.viewTreeObserver.addOnPreDrawListener(draw); container.viewTreeObserver.addOnScrollChangedListener(scroll); render() }
        override fun onViewDetachedFromWindow(v: View) { container.viewTreeObserver.removeOnPreDrawListener(draw); container.viewTreeObserver.removeOnScrollChangedListener(scroll) }
    }
    init {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { "Metadata views require main thread" }
        require(container.orientation == LinearLayout.VERTICAL && (if (authorFallback) container.getTag(0x7f0f7a11) === authorFallbackTag else container.id == layout.caption))
        row.tag = this // Only our generated child is tagged; no host tag/resource key collision.
        row.addView(time, LinearLayout.LayoutParams(-1, -2)); row.addView(regionText, LinearLayout.LayoutParams(-1, -2))
        row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        anchorSpacer()
        // Register only after insertion: an existing LEFT ancestor already owns the multiplier.
        // Registering this detached row first would temporarily multiply LEFT twice.
        LayoutCleanupHook.bindMetadataOpacity(row)
        container.addOnLayoutChangeListener(relayout); container.addOnAttachStateChangeListener(attach)
        if (container.isAttachedToWindow) { container.viewTreeObserver.addOnPreDrawListener(draw); container.viewTreeObserver.addOnScrollChangedListener(scroll) }
    }
    internal fun snapshot(): Pair<Long?, String?> = seconds to creatorRegion
    internal fun publicationSnapshot(): Pair<Long?, CurrentWorkRegion.Selection?> =
        seconds to creatorRegion?.let { CurrentWorkRegion.Selection(it, workRegion) }
    fun bind(value: Long?, authorRegion: String? = null) {
        seconds = value; creatorRegion = authorRegion?.trim()?.takeIf { it.isNotEmpty() }
        workRegion = false; render()
    }
    internal fun bindPublication(value: Long?, region: CurrentWorkRegion.Selection?) {
        seconds = value; creatorRegion = region?.code?.trim()?.takeIf { it.isNotEmpty() }
        workRegion = region?.workRegion == true && creatorRegion != null; render()
    }
    fun configure(value: ConfigSnapshot?) { config = value; render() }
    private fun render() {
        if (closed) return
        val c = config; val text = format(seconds)
        if (c == null || !c.boolean("publish_metadata_enabled") || text == null) {
            timeSpectrum.setEnabled(false); regionSpectrum.setEnabled(false)
            restoreNativeTimes(); spacer.visibility = View.GONE; spacer.layoutParams = LinearLayout.LayoutParams(-1, 0)
            spacer.contentDescription = null; return
        }
        spacer.visibility = View.VISIBLE; spacer.layoutParams = LinearLayout.LayoutParams(-1, -2)
        // Match the actual caption TextView pixel size (already includes device fontScale).
        val sizePx = (description as? TextView)?.textSize ?: time.textSize
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        regionText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        val region = creatorRegion?.let { formatPublicationRegion(it, c.string("publish_metadata_locale", "system"), workRegion) }
        val color = Color.parseColor(c.string("publish_time_color", "#80DEEA"))
        time.setTextColor(color); regionText.setTextColor(color)
        fitLines()
        spacer.contentDescription = listOfNotNull(text, region).joinToString("  ·  "); position()
    }
    private fun fitLines(rowWidth: Int = row.width) {
        val timeText = format(seconds) ?: return
        val region = creatorRegion?.let { formatRegion(it, config?.string("publish_metadata_locale", "system")) }
        val sizePx = (description as? TextView)?.textSize ?: time.textSize
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        regionText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        val available = (rowWidth - row.paddingLeft - row.paddingRight - time.compoundPaddingLeft - time.compoundPaddingRight).coerceAtLeast(0)
        val decorated = region?.let { RegionIconSpan.decorate(container.context, it) }
        val joined = android.text.SpannableStringBuilder(timeText).apply {
            if (decorated != null) append("  ·  ").append(decorated)
        }
        val combined = decorated != null && available > 0 && android.text.Layout.getDesiredWidth(joined, time.paint) <= available
        val single = available > 0 && time.paint.measureText(timeText) <= available
        // Only our own labels wrap. The host nickname and its constraints are never changed.
        if (timeSingleLine != single) {
            time.setSingleLine(single)
            timeSingleLine = single
        }
        val max = if (single) 1 else Int.MAX_VALUE
        if (time.maxLines != max) time.maxLines = max
        time.ellipsize = null
        val content: CharSequence = if (combined) joined else timeText
        regionText.visibility = if (decorated == null || combined) View.GONE else View.VISIBLE
        applyRainbow(content, decorated ?: "")
    }
    /** Conservative rendering proof for OUR time, never a guess based on native date text. */
    internal fun hasVisibleTime(): Boolean {
        if (closed || config?.boolean("publish_metadata_enabled") != true) return false
        val expected = format(seconds) ?: return false
        if (!time.text.toString().startsWith(expected) || !time.isAttachedToWindow || !time.isShown) return false
        val transition = transitionAlphaGetter ?: return false
        for (view in generateSequence<View>(time) { it.parent as? View }) {
            if (view.visibility != View.VISIBLE || view.width <= 0 || view.height <= 0 ||
                !view.alpha.isFinite() || view.alpha <= 0f || view.scaleX != 1f || view.scaleY != 1f || view.rotation != 0f) return false
            val alpha = runCatching { (transition.invoke(view) as Number).toFloat() }.getOrNull() ?: return false
            if (!alpha.isFinite() || alpha <= 0f) return false
            view.clipBounds?.let { clip ->
                val bounds = android.graphics.Rect(0, 0, time.width, time.height)
                if (view is ViewGroup) view.offsetDescendantRectToMyCoords(time, bounds)
                if (!clip.contains(bounds)) return false
            }
        }
        if (time.isLayoutRequested || time.scrollX != 0 || time.scrollY != 0) return false
        val layout = time.layout ?: return false
        if (layout.text.toString() != time.text.toString() || layout.lineCount <= 0) return false
        val width = time.width - time.compoundPaddingLeft - time.compoundPaddingRight
        val height = time.height - time.compoundPaddingTop - time.compoundPaddingBottom
        if (width <= 0 || height <= 0 || layout.getLineEnd(layout.lineCount - 1) < time.length() ||
            layout.getLineBottom(layout.lineCount - 1) > height) return false
        for (line in 0 until layout.lineCount) if (layout.getEllipsisCount(line) != 0 ||
            layout.getLineLeft(line) < -0.5f || layout.getLineRight(line) > width + 0.5f) return false
        val visible = android.graphics.Rect()
        return time.getLocalVisibleRect(visible) && visible.left <= 0 && visible.top <= 0 &&
            visible.right >= time.width && visible.bottom >= time.height
    }
    private var timeStyle: Pair<String, Boolean>? = null
    private var regionStyle: Pair<String, Boolean>? = null
    private fun applyRainbow(timeContent: CharSequence, regionContent: CharSequence) {
        val c=config; val color=Color.parseColor(c?.string("publish_time_color","#80DEEA") ?: "#80DEEA")
        val enabled = c?.boolean("publish_metadata_rainbow") == true
        fun style(label: TextView, content: CharSequence, previous: Pair<String, Boolean>?, spectrum: PublishMetadataSpectrum): Pair<String, Boolean> {
            val key = content.toString() to enabled
            if (previous != key || label.text.toString() != key.first || (enabled && label.text !is android.text.Spanned) || !hasRegionIcon(label.text, content))
                label.text = spectrum.decorate(content, enabled)
            label.setTextColor(color)
            return key
        }
        timeStyle = style(time, timeContent, timeStyle, timeSpectrum)
        regionStyle = style(regionText, regionContent, regionStyle, regionSpectrum)
        timeSpectrum.setEnabled(enabled && spacer.visibility == View.VISIBLE)
        regionSpectrum.setEnabled(enabled && spacer.visibility == View.VISIBLE)
    }
    private fun hasRegionIcon(actual: CharSequence, expected: CharSequence): Boolean {
        fun icons(value: CharSequence): List<RegionIconSpan> = (value as? android.text.Spanned)
            ?.getSpans(0, value.length, RegionIconSpan::class.java)?.toList() ?: emptyList()
        val one = icons(actual); val two = icons(expected)
        if (one.size != two.size) return false
        return one.indices.all { i ->
            val a = actual as android.text.Spanned; val b = expected as android.text.Spanned
            a.getSpanStart(one[i]) == b.getSpanStart(two[i]) && a.getSpanEnd(one[i]) == b.getSpanEnd(two[i]) &&
                one[i].sameArtwork(two[i])
        }
    }
    private fun position() { if (!closed && config?.boolean("publish_metadata_enabled") == true && format(seconds)!=null) anchorSpacer() }
    override fun close() = close(false)
    internal fun closeAfterDetach() = close(authorFallback)
    private fun close(deferRemoval: Boolean) {
        if (closed) return
        closed = true
        timeSpectrum.close(); regionSpectrum.close()
        container.removeOnAttachStateChangeListener(attach); container.removeOnLayoutChangeListener(relayout)
        container.viewTreeObserver.removeOnScrollChangedListener(scroll); container.viewTreeObserver.removeOnPreDrawListener(draw)
        restoreNativeTimes()
        LayoutCleanupHook.bindMetadataOpacity(row, false)
        row.tag = null; seconds = null; creatorRegion = null; workRegion = false; config = null
        row.visibility = View.GONE; row.contentDescription = null
        time.text = null; regionText.text = null
        if (deferRemoval) {
            // Android still iterates both this container and its ancestors children.
            // Queue only weak identities, never the controller or the detached tree.
            val oldRow = java.lang.ref.WeakReference<View>(row)
            val oldHost = java.lang.ref.WeakReference(container)
            val removeHost = authorFallback
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Companion.removeRetiredViews(oldRow.get(), oldHost.get(), removeHost)
            }
        } else removeRetiredViews(row, container, authorFallback)
    }
    companion object {
        private fun removeRetiredViews(row: View?, host: LinearLayout?, removeHost: Boolean) {
            if (host == null) return
            if (row != null && row.parent === host) host.removeView(row)
            // A reattach/rebind may already have reused this generated host. Never
            // remove its new row, or remove the host while it owns any children.
            if (removeHost && host.childCount == 0) (host.parent as? ViewGroup)?.removeView(host)
        }
        private val authorFallbackTag = Any()
        internal fun isMetadataRow(view: View) = (view.tag as? PublishMetadataRow)?.row === view
        private val transitionAlphaGetter = runCatching { View::class.java.getMethod("getTransitionAlpha") }.getOrNull()
        internal fun isAuthorFallback(container: LinearLayout) = container.getTag(0x7f0f7a11) === authorFallbackTag
        internal fun markAuthorFallback(container: LinearLayout) { container.setTag(0x7f0f7a11, authorFallbackTag) }
        internal fun createAuthorFallback(container: LinearLayout, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY) = PublishMetadataRow(container, true, layout)
        private fun boundary(view: View) = view.id == android.R.id.content || view.javaClass.name.let {
            it.contains("RecyclerView") || it.contains("ViewPager") || it.contains("DecorView")
        }
        private class LocalTree {
            var blocked = false
            var reason = "ok"
            var visited = 0
            fun reject(value: String) { blocked = true; if (reason == "ok") reason = value }
            val captions = mutableListOf<LinearLayout>()
            val native = mutableListOf<TextView>()
            val titles = mutableListOf<TextView>()
            val authors = mutableListOf<View>()
        }
        // Do not even descend into list/window boundaries. Exact IDs never justify a global search.
        private fun inspect(view: View, layout: PublishMetadataLayoutSpec, nodeLimit: Int = 256, depthLimit: Int = 16): LocalTree = LocalTree().also { result ->
            var visited = 0
            fun walk(v: View, depth: Int = 0, inCaption: Boolean = false) {
                if (result.blocked) return
                result.visited = ++visited
                if (visited > nodeLimit || depth > depthLimit) { result.reject(if (visited > nodeLimit) "node-budget" else "depth-budget"); return }
                if (boundary(v)) { result.reject("boundary"); return }
                when (v.id) {
                    layout.caption -> if (v is LinearLayout && v.orientation == LinearLayout.VERTICAL) result.captions += v else result.reject("wrong-type-${v.id}")
                    layout.nativeTime -> if (v is TextView) result.native += v else result.reject("wrong-type-${v.id}")
                    // The description has its own recycled title ID (08lI), not the author nickname.
                    layout.nickname -> if (!inCaption) { if (v is TextView) result.titles += v else result.reject("wrong-type-${v.id}") }
                    layout.author -> result.authors += v
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1, inCaption || v.id == layout.caption)
            }
            walk(view)
        }
        private fun localAncestors(view: View?) = generateSequence(view) { it.parent as? View }
            .take(5).takeWhile { !boundary(it) }
        private fun contains(ancestor: View, descendant: View) = generateSequence(descendant) { it.parent as? View }.any { it === ancestor }
        private fun ambiguous(tree: LocalTree) = tree.blocked || tree.native.size > 1 || tree.captions.size > 1 || tree.authors.size > 1 ||
            tree.titles.count { title -> tree.captions.none { contains(it, title) } } > 1
        internal data class Cell4823Content(val caption: LinearLayout?, val author: ViewGroup,
                                            val nickname: TextView, val nativeTime: TextView?)
        private data class Runtime4823Path(
            val slot: LinearLayout,
            val outer: LinearLayout,
            val author: ViewGroup,
            val wrapper: LinearLayout,
            val titleCarrier: LinearLayout,
            val strip: LinearLayout,
            val nickname: TextView,
            val nativeTime: TextView,
            val migrated: Boolean,
        ) {
            val placementAnchor: View get() = if (migrated) titleCarrier else wrapper
        }
        /** Exact local 48.2.3 proof; a migrated timestamp must be the DEX-owned field. */
        private fun runtime4823Path(
            view: View?, layout: PublishMetadataLayoutSpec,
            expectedNative: TextView? = null, expectedNickname: TextView? = null,
            expectedStrip: View? = null, expectedContainer: View? = null,
        ): Runtime4823Path? {
            if (layout != PublishMetadataLayoutSpec.EXACT_4823 || view == null) return null
            for (candidate in localAncestors(view)) {
                val slot = (candidate as? LinearLayout)?.takeIf { it.id == layout.slot } ?: continue
                if (slot.orientation != LinearLayout.VERTICAL) return null
                val outer = slot.parent as? LinearLayout ?: return null
                if (outer.id != layout.outer || outer.orientation != LinearLayout.VERTICAL) return null
                val tree = inspect(slot, layout)
                if (ambiguous(tree)) return null
                val author = tree.authors.singleOrNull() as? ViewGroup ?: return null
                val nickname = tree.titles.singleOrNull() ?: return null
                val native = tree.native.singleOrNull() ?: return null
                val wrapper = author.parent as? LinearLayout ?: return null
                if (wrapper.id != layout.wrapper || wrapper.orientation != LinearLayout.HORIZONTAL) return null
                val strip = author.findViewById<View>(layout.strip) as? LinearLayout ?: return null
                if (strip.parent !== author || strip.orientation != LinearLayout.HORIZONTAL || !contains(strip, nickname)) return null
                if (expectedNative != null && expectedNative !== native) return null
                if (expectedNickname != null && expectedNickname !== nickname) return null
                if (expectedStrip != null && expectedStrip !== strip) return null
                if (expectedContainer != null && expectedContainer !== outer) return null
                val migrated = !contains(strip, native)
                val titleCarrier = if (migrated) {
                    val carrier = wrapper.parent as? LinearLayout ?: return null
                    if (layout.titleCarrier == 0 || carrier.id != layout.titleCarrier ||
                        carrier.orientation != LinearLayout.HORIZONTAL || carrier.parent !== slot ||
                        native.parent !== carrier) return null
                    carrier
                } else {
                    if (wrapper.parent !== slot) return null
                    wrapper
                }
                if (tree.captions.any {
                        val parent = it.parent as? ViewGroup
                        parent?.id != layout.wrapper || parent.parent !== slot
                    }) return null
                if (!contains(slot, view)) return null
                return Runtime4823Path(slot, outer, author, wrapper, titleCarrier, strip, nickname, native, migrated)
            }
            return null
        }
        /** Require exact Assem fields and Zn()/getContainerView() before accepting DEX migration. */
        internal fun migratedAuthorSlot4823(
            author: View?, ownerContainer: View?, nickname: TextView?, native: TextView?, strip: View?,
            layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.EXACT_4823,
        ): LinearLayout? {
            if (layout != PublishMetadataLayoutSpec.EXACT_4823 || author?.id != layout.author ||
                ownerContainer?.id != layout.outer || nickname == null || native == null || strip == null) return null
            val path = runtime4823Path(author, layout, native, nickname, strip, ownerContainer) ?: return null
            return path.slot.takeIf { path.migrated && path.outer === ownerContainer &&
                path.titleCarrier.id == layout.titleCarrier && path.nativeTime.parent === path.titleCarrier }
        }
        /** Only the current, identity-verified VIDEO_CELL root may use this larger local budget.
         * bko.xml and bl0.xml provide the semantic roots. Photo posts contain a nested
         * media ViewPager inside the same cell; it is content, not a neighboring-cell
         * boundary, so skip that subtree while still validating all metadata siblings. */
        private fun inspect4823Cell(view: View, layout: PublishMetadataLayoutSpec): LocalTree = LocalTree().also { result ->
            var visited = 0
            fun walk(v: View, depth: Int = 0, inCaption: Boolean = false) {
                if (result.blocked) return
                if (v !== view && v.javaClass.name.let { it.contains("RecyclerView") || it.contains("ViewPager") }) return
                result.visited = ++visited
                if (visited > 4096 || depth > 32) {
                    result.reject(if (visited > 4096) "cell-node-budget" else "cell-depth-budget"); return
                }
                if (v.id == android.R.id.content || v.javaClass.name.contains("DecorView")) {
                    result.reject("boundary"); return
                }
                when (v.id) {
                    layout.caption -> if (v is LinearLayout && v.orientation == LinearLayout.VERTICAL) result.captions += v else result.reject("wrong-type-${v.id}")
                    layout.nativeTime -> if (v is TextView) result.native += v else result.reject("wrong-type-${v.id}")
                    layout.nickname -> if (!inCaption) { if (v is TextView) result.titles += v else result.reject("wrong-type-${v.id}") }
                    layout.author -> result.authors += v
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1, inCaption || v.id == layout.caption)
            }
            if (boundary(view)) result.reject("root-boundary") else walk(view)
        }
        internal fun resolve4823CellContent(view: View?, layout: PublishMetadataLayoutSpec): Cell4823Content? {
            if (layout != PublishMetadataLayoutSpec.EXACT_4823 || view == null) return null
            val tree = inspect4823Cell(view, layout)
            if (ambiguous(tree)) return null
            val author = tree.authors.singleOrNull() as? ViewGroup ?: return null
            val nickname = tree.titles.singleOrNull() ?: return null
            val native = tree.native.singleOrNull() ?: return null
            if (!contains(author, nickname)) return null
            val authorPath = runtime4823Path(author, layout, native, nickname)
            if (!contains(author, native) && authorPath?.let { it.migrated && it.author === author && it.nativeTime === native } != true)
                return null
            val caption = tree.captions.singleOrNull()
            if (caption != null && (contains(author, caption) || contains(caption, author))) return null
            return Cell4823Content(caption, author, nickname, native)
        }
        internal fun resolve4833CellContent(view: View?, layout: PublishMetadataLayoutSpec): Cell4823Content? {
            if (layout != PublishMetadataLayoutSpec.EXACT_4833 || view == null) return null
            val tree = inspect4823Cell(view, layout)
            if (ambiguous(tree)) return null
            val author = tree.authors.singleOrNull() as? ViewGroup ?: return null
            val nickname = tree.titles.singleOrNull() ?: return null
            val native = tree.native.singleOrNull()
            if (!contains(author, nickname)) return null
            if (native == null) {
                if (exact4833PhotoSlot(author, native = null, layout = layout) == null) return null
            } else if (!contains(author, native) && exact4833PhotoSlot(author, native, layout) == null) return null
            val caption = tree.captions.singleOrNull()
            if (caption != null && (contains(author, caption) || contains(caption, author))) return null
            return Cell4823Content(caption, author, nickname, native)
        }
        /** Bounded structural diagnostics only; never include content, aid or account data. */
        internal fun rejectionSummary(view: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): String = localAncestors(view).joinToString(";") { root ->
            val tree = inspect(root, layout)
            "${root.id}:${if (tree.blocked) tree.reason else if (ambiguous(tree)) "ambiguous" else "ok"}:n${tree.visited}:c${tree.captions.size}:a${tree.authors.size}:t${tree.titles.size}:r${tree.native.size}"
        }
        /** Exact b5t.xml VERTICAL content root; blank/GONE caption text is not a mount gate. */
        internal fun resolveContainer(view: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): LinearLayout? {
            if (view?.id == layout.caption) return (view as? LinearLayout)?.takeIf {
                it.orientation == LinearLayout.VERTICAL && !boundary(it)
            }
            for (candidate in localAncestors(view)) {
                val tree = inspect(candidate, layout)
                if (ambiguous(tree)) return null
                tree.captions.singleOrNull()?.let { return it }
            }
            return null
        }
        internal fun resolveNativeTime(view: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): TextView? {
            if (view?.id == layout.author) view.findViewById<View>(layout.nativeTime)?.let { return it as? TextView }
            if (layout == PublishMetadataLayoutSpec.EXACT_4823)
                return runtime4823Path(view, layout)?.nativeTime
            for (candidate in localAncestors(view)) {
                val tree = inspect(candidate, layout)
                if (ambiguous(tree)) return null
                tree.native.singleOrNull()?.let { return it }
            }
            return null
        }
        internal fun sharesLocalTree(one: View, other: View, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): Boolean {
            for (candidate in localAncestors(one)) {
                // Preserve the same exact author/description proof when native-time
                // suppression revisits the larger 48.2.3 cell-local subtree.
                resolve4823CellContent(candidate, layout)?.let { content ->
                    if (content.nativeTime === one && content.caption === other) return true
                }
                val tree = inspect(candidate, layout)
                if (ambiguous(tree)) return false
                if (contains(candidate, other)) return true
            }
            // The extra f4o carrier puts the sibling caption one level beyond the
            // ordinary five-ancestor path while native time is still in v5x.
            // Only the already-verified local runtime slot can bridge that gap.
            val slot = runtimeSlot(other, layout) ?: return false
            val tree = inspect(slot, layout)
            val author = tree.authors.singleOrNull() ?: return false
            val wrapper = author.parent as? LinearLayout ?: return false
            val carrier = authorCarrier(author, slot, layout) ?: return false
            return carrier !== wrapper && tree.native.singleOrNull() === one &&
                (other === slot || tree.captions.singleOrNull() === other)
        }
        /** b65 root cannot host a free child: require its runtime-verified DIRECT vertical parent. */
        internal fun canHostDescription(container: LinearLayout): Boolean {
            for (view in generateSequence<View>(container) { it.parent as? View }) {
                if (view.visibility != View.VISIBLE || (view.isLaidOut && view.width <= 0)) return false
                val lp = view.layoutParams
                val weighted = (lp as? LinearLayout.LayoutParams)?.weight?.let { it > 0f } == true
                if (lp != null && (lp.width == 0 || lp.height == 0) && !weighted) return false
            }
            return true
        }
        /** Exact 48.0.2 0EDq reparent witness; no page/cell-wide native lookup. */
        internal fun reparentedAuthorSlot(author: View?, container: View?, title: TextView?, native: TextView?, strip: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): LinearLayout? {
            if (author !is ViewGroup || author.id != layout.author || title == null || native == null) return null
            if (title.id != layout.nickname || native.id != layout.nativeTime) return null
            val row = strip as? LinearLayout ?: return null
            if (row.id != layout.strip || row.orientation != LinearLayout.HORIZONTAL || row.parent !== author || !contains(row, title)) return null
            val wrapper = author.parent as? LinearLayout ?: return null
            if (wrapper !== container || wrapper.id != layout.wrapper || wrapper.orientation != LinearLayout.HORIZONTAL) return null
            val carrier = wrapper.parent as? LinearLayout ?: return null
            if (carrier.id != layout.carrier || carrier.orientation != LinearLayout.HORIZONTAL || native.parent !== carrier) return null
            val slot = carrier.parent as? LinearLayout ?: return null
            if (slot.id != layout.slot || slot.orientation != LinearLayout.VERTICAL) return null
            val outer = slot.parent as? LinearLayout ?: return null
            if (outer.id != layout.outer || outer.orientation != LinearLayout.VERTICAL) return null
            val local = inspect(carrier, layout)
            if (ambiguous(local) || local.authors.singleOrNull() !== author || local.native.singleOrNull() !== native ||
                local.titles.singleOrNull() !== title || local.captions.isNotEmpty()) return null
            return slot
        }
        private fun authorCarrier(author: View, slot: LinearLayout, layout: PublishMetadataLayoutSpec): View? {
            if (layout == PublishMetadataLayoutSpec.EXACT_4823)
                return runtime4823Path(author, layout)?.takeIf { it.slot === slot }?.placementAnchor
            val wrapper = author.parent as? LinearLayout ?: return null
            if (wrapper.id != layout.wrapper || wrapper.orientation != LinearLayout.HORIZONTAL) return null
            if (wrapper.parent === slot) return wrapper
            val carrier = wrapper.parent as? LinearLayout ?: return null
            return carrier.takeIf { it.id == layout.carrier && it.orientation == LinearLayout.HORIZONTAL && it.parent === slot }
        }
        /** Runtime jz7 → its own gl_ (05Xf/FrameLayout) → n1c → dir. */
        private fun authorPlacement(author: View, slot: LinearLayout, layout: PublishMetadataLayoutSpec): View? {
            if (layout == PublishMetadataLayoutSpec.EXACT_4833) {
                val wrapper = author.parent as? ViewGroup ?: return null
                if (wrapper.id != layout.wrapper) return null
                if (wrapper.parent === slot) return wrapper
                val carrier = wrapper.parent as? ViewGroup ?: return null
                return carrier.takeIf { layout.nativeCarrier != 0 && it.id == layout.nativeCarrier && it.parent === slot }
            }
            return authorCarrier(author, slot, layout)
        }
        // Runtime path: n1c (067o) → dir (067a) → gl_ (05Xf).
        // n1c is the mounted slot, dir is its exact vertical wrapper, and gl_
        // owns the author/description children inside dir.
        private fun runtime4833Slot(view: View, layout: PublishMetadataLayoutSpec): LinearLayout? {
            if (layout != PublishMetadataLayoutSpec.EXACT_4833 || view.parent == null) return null
            for (candidate in localAncestors(view)) {
                val slot = (candidate as? LinearLayout)?.takeIf { it.id == layout.slot } ?: continue
                if (slot.orientation != LinearLayout.VERTICAL) return null
                val outer = slot.parent as? LinearLayout ?: return null
                if (outer.id != layout.outer || outer.orientation != LinearLayout.VERTICAL || outer.parent == null) return null
                val tree = inspect(slot, layout)
                if (ambiguous(tree)) return null
                val author = tree.authors.singleOrNull() as? ViewGroup ?: return null
                val nickname = tree.titles.singleOrNull() ?: return null
                val native = tree.native.singleOrNull()
                val authorWrapper = author.parent as? ViewGroup ?: return null
                if (authorWrapper.id != layout.wrapper) return null
                val carrier = authorWrapper.parent as? ViewGroup ?: return null
                if (carrier !== slot && (layout.nativeCarrier == 0 || carrier.id != layout.nativeCarrier || carrier.parent !== slot)) return null
                val strip = author.findViewById<View>(layout.strip) as? LinearLayout ?: return null
                if (strip.parent !== author || strip.orientation != LinearLayout.HORIZONTAL ||
                    !contains(strip, nickname)) return null
                if (native == null) {
                    if (exact4833PhotoSlot(author, native = null, layout = layout) !== slot) return null
                } else if (!contains(strip, native) && exact4833PhotoSlot(author, native, layout) !== slot) return null
                val captionWrappers = tree.captions.map { caption ->
                    generateSequence<View>(caption) { it.parent as? View }
                        .takeWhile { it !== authorWrapper && it !== slot }
                        .firstOrNull { it.id == layout.wrapper }
                }
                if (captionWrappers.any { it == null || it.parent !is ViewGroup }) return null
                return slot
            }
            return null
        }
        /** Exact 48.3.3 author wrapper and optional observed enclosing native carrier. */
        internal fun exact4833PhotoSlot(author: View, native: View?, layout: PublishMetadataLayoutSpec): LinearLayout? {
            if (layout != PublishMetadataLayoutSpec.EXACT_4833 || author.id != layout.author ||
                native != null && native.id != layout.nativeTime) return null
            val wrapper = author.parent as? ViewGroup ?: return null
            if (wrapper.id != layout.wrapper) return null
            val carrier = wrapper.parent as? ViewGroup ?: return null
            val direct = carrier is LinearLayout && carrier.id == layout.slot
            if (!direct && (layout.nativeCarrier == 0 || carrier.id != layout.nativeCarrier)) return null
            val slot = if (direct) carrier as LinearLayout else carrier.parent as? LinearLayout ?: return null
            if (slot.id != layout.slot || slot.orientation != LinearLayout.VERTICAL) return null
            if (native != null && native.parent !== wrapper && native.parent !== carrier) return null
            if (native != null && !direct && native.parent !== carrier) return null
            val outer = slot.parent as? LinearLayout ?: return null
            if (outer.id != layout.outer || outer.orientation != LinearLayout.VERTICAL || outer.parent == null) return null
            return slot
        }
        /** Exact 48.2.3 author wrapper in the measured local vertical slot.
         * The author itself is a ConstraintLayout; only add a sibling AFTER its wrapper. */
        private fun runtime4823Slot(view: View, layout: PublishMetadataLayoutSpec): LinearLayout? {
            for (candidate in localAncestors(view)) {
                val slot = (candidate as? LinearLayout)?.takeIf { it.id == layout.slot } ?: continue
                if (slot.orientation != LinearLayout.VERTICAL) return null
                val outer = slot.parent as? LinearLayout ?: return null
                if (outer.id != layout.outer || outer.orientation != LinearLayout.VERTICAL) return null
                val tree = inspect(slot, layout)
                if (ambiguous(tree)) return null
                val author = tree.authors.singleOrNull() as? ViewGroup ?: return null
                val nickname = tree.titles.singleOrNull() ?: return null
                val native = tree.native.singleOrNull() ?: return null
                val strip = author.findViewById<View>(layout.strip) as? LinearLayout ?: return null
                if (strip.parent !== author || strip.orientation != LinearLayout.HORIZONTAL || !contains(strip, nickname)) return null
                val path = runtime4823Path(author, layout, native, nickname, strip) ?: return null
                if (path.slot !== slot || path.author !== author || path.nativeTime !== native) return null
                if (tree.captions.any {
                    val parent = it.parent as? ViewGroup
                    parent?.id != layout.wrapper || parent.parent !== slot
                }) return null
                return slot
            }
            return null
        }
        /** The measured local slot; never promote through an unknown ancestor. */
        internal fun runtimeSlot(view: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): LinearLayout? {
            if (view == null) return null
            if (layout == PublishMetadataLayoutSpec.EXACT_4833) return runtime4833Slot(view, layout)
            if (layout == PublishMetadataLayoutSpec.EXACT_4823) return runtime4823Slot(view, layout)
            val initial = inspect(view, layout)
            if (ambiguous(initial)) return null
            val anchor = initial.authors.singleOrNull() ?: view
            for (candidate in localAncestors(anchor)) {
                val slot = (candidate as? LinearLayout)?.takeIf { it.id == layout.slot } ?: continue
                if (slot.orientation != LinearLayout.VERTICAL) return null
                val outer = slot.parent as? LinearLayout ?: return null
                if (outer.id != layout.outer || outer.orientation != LinearLayout.VERTICAL) return null
                // Validate only this slot; outer is a shape witness, not a search root.
                val tree = inspect(slot, layout)
                if (ambiguous(tree)) return null
                val author = tree.authors.singleOrNull() ?: return null
                val wrapper = author.parent as? LinearLayout ?: return null
                val carrier = authorCarrier(author, slot, layout) ?: return null
                val title = tree.titles.singleOrNull() ?: return null
                val native = tree.native.singleOrNull() ?: return null
                val strip = (author as? ViewGroup)?.findViewById<View>(layout.strip) as? LinearLayout ?: return null
                if (strip.orientation != LinearLayout.HORIZONTAL || !contains(strip, title)) return null
                if (!contains(strip, native) && (carrier === wrapper || native.parent !== carrier)) return null
                // Real lkr contains other ordinary f4l components, including GONE ones.
                // inspect(slot, layout) still rejects boundaries, duplicate semantic roots and wrong
                // exact types in those siblings; only the actual caption needs this wrapper.
                if (tree.captions.any {
                    val parent = it.parent as? ViewGroup
                    parent == null || parent.id != layout.wrapper || parent.parent !== slot
                }) return null
                return slot
            }
            return null
        }
        internal fun resolveAuthorHost(view: View?, layout: PublishMetadataLayoutSpec = PublishMetadataLayoutSpec.LEGACY): LinearLayout? {
            runtimeSlot(view, layout)?.let { slot ->
                val tree = inspect(slot, layout)
                if (tree.captions.any(::canHostDescription)) return null
                val author = tree.authors.single()
                if (generateSequence(author) { it.parent as? View }.any { it.visibility != View.VISIBLE }) return null
                val anchor = authorPlacement(author, slot, layout) ?: return null
                val hosts = (0 until slot.childCount).mapNotNull { slot.getChildAt(it) as? LinearLayout }.filter(::isAuthorFallback)
                if (hosts.size > 1) return null
                val host = hosts.singleOrNull() ?: LinearLayout(slot.context).apply {
                    orientation = LinearLayout.VERTICAL; markAuthorFallback(this)
                }
                val index = slot.indexOfChild(anchor) + 1
                if (host.parent == null) slot.addView(host, index, LinearLayout.LayoutParams(-1, -2))
                else if (slot.indexOfChild(host) != index) return null
                return host
            }
            for (candidate in localAncestors(view)) {
                val tree = inspect(candidate, layout)
                if (ambiguous(tree) || tree.captions.any(::canHostDescription)) return null
                val author = tree.authors.singleOrNull() ?: continue
                val parent = (author.parent as? LinearLayout)?.takeIf { it.orientation == LinearLayout.VERTICAL && !boundary(it) } ?: return null
                val local = inspect(parent, layout)
                if (ambiguous(local) || local.authors.singleOrNull() !== author || local.native.size != 1 ||
                    local.titles.count { contains(author, it) } != 1 || local.captions.any(::canHostDescription)) return null
                // Respect host hide/clear-screen policy; a sibling fallback must not bypass it.
                if (generateSequence(author) { it.parent as? View }.any { it.visibility != View.VISIBLE }) return null
                val block = (author as? ViewGroup)?.findViewById<View>(layout.strip) as? LinearLayout ?: return null
                if (block.orientation != LinearLayout.HORIZONTAL || !contains(block, local.titles.single { contains(author, it) }) || !contains(block, local.native.single())) return null
                val hosts = (0 until parent.childCount).mapNotNull { parent.getChildAt(it) as? LinearLayout }.filter(::isAuthorFallback)
                if (hosts.size > 1) return null
                val host = hosts.singleOrNull() ?: LinearLayout(parent.context).apply {
                    orientation = LinearLayout.VERTICAL; markAuthorFallback(this)
                }
                val afterAuthor = parent.indexOfChild(author) + 1
                if (host.parent == null) parent.addView(host, afterAuthor, LinearLayout.LayoutParams(-1, -2))
                else if (parent.indexOfChild(host) != afterAuthor) return null
                return host
            }
            return null
        }

        internal val NATIVE_RELATIVE_TIME_IDS: Set<Int> = emptySet()
        internal fun formatRegion(rawRegion:String, languageTag:String?):String? { val raw=rawRegion.trim(); if(!raw.matches(Regex("[A-Za-z]{2}"))) return null; val code=raw.uppercase(Locale.ROOT)
            val locale=if(languageTag.isNullOrBlank()||languageTag=="system") Locale.getDefault() else runCatching{Locale.forLanguageTag(languageTag)}.getOrDefault(Locale.getDefault())
            val name=Locale("",code).getDisplayCountry(locale).takeIf{it.isNotBlank()}?:code; return if(locale.language=="zh") "（$code）$name" else "($code) $name" }
        /** Keep the country prefix first for real-flag decoration; distinguish work from author data. */
        internal fun formatPublicationRegion(raw: String, tag: String?, work: Boolean): String? {
            val formatted = formatRegion(raw, tag) ?: return null
            if (!work) return formatted
            val locale = if (tag.isNullOrBlank() || tag == "system") Locale.getDefault() else Locale.forLanguageTag(tag)
            return formatted + if (locale.language == "zh") " · 作品地区" else " · Work region"
        }
        fun format(seconds:Long?):String? { if(seconds==null||seconds<=0||seconds>253402300799L)return null
            return SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(Date(seconds*1000)) }
    }
}
