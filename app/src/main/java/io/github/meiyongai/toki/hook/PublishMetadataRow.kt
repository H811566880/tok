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

/** Real in-flow metadata block after the caption: reserves its own space, never overlays host slots. */
internal class PublishMetadataRow(private val container: LinearLayout) : AutoCloseable {
    internal fun owns(candidate: LinearLayout): Boolean = container === candidate
    internal val row = LinearLayout(container.context).apply { orientation = LinearLayout.VERTICAL }
    private val spacer: View = row
    private val time = TextView(container.context).apply {
        textSize = 12f
        setSingleLine(true)
        maxLines = 1
        ellipsize = null
    }
    private val regionText = TextView(container.context).apply {
        textSize = 12f
        setSingleLine(true)
        maxLines = 1
        ellipsize = null
    }
    private var renderedRegion: String? = null
    private var baseTimeText: String = ""
    private var rainbowEnabled = false
    private var metadataColor = Color.WHITE
    private val description = requireNotNull(container.findViewById<View>(2131370170))
    private val originalDescriptionAlpha = description.alpha
    private val nativeTimes = linkedMapOf<View, Int>()
    internal fun setNativeRelativeTimes(views: List<View>) {
        restoreNativeTimes()
        if (config?.boolean("publish_metadata_enabled") != true) return
        for (view in views) if (view !== description && view !is ViewGroup && view is TextView &&
            view.parent === container && view !== time && view.id != 2131370170) {
            nativeTimes[view] = view.visibility
            view.visibility = View.GONE
        }
    }
    private fun findNativeRelativeTimes(): List<View> {
        val candidates = mutableListOf<View>()
        fun walk(v: View) {
            if (v !== description && v.id in NATIVE_RELATIVE_TIME_IDS && v is TextView) candidates += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(container)
        return candidates
    }
    private fun restoreNativeTimes() {
        nativeTimes.forEach { (view, visibility) -> if (view.visibility == View.GONE) view.visibility = visibility }
        nativeTimes.clear()
    }

    private var seconds: Long? = null
    private var creatorRegion: String? = null
    private var config: ConfigSnapshot? = null
    private var closed = false
    private val draw = ViewTreeObserver.OnPreDrawListener { position(); true }
    private val relayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> position() }
    private val scroll = ViewTreeObserver.OnScrollChangedListener { position() }
    private fun descriptionBlock(): View = generateSequence(description) { it.parent as? View }
        .first { it.parent === container }
    private fun anchorSpacer() {
        val desired = container.indexOfChild(descriptionBlock()) + 1
        val current = container.indexOfChild(spacer)
        if (current != desired) {
            val params = spacer.layoutParams ?: LinearLayout.LayoutParams(-1, -2)
            if (current >= 0) container.removeView(spacer)
            container.addView(spacer, container.indexOfChild(descriptionBlock()) + 1, params)
        }
    }
    private val attach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { container.viewTreeObserver.addOnPreDrawListener(draw); container.viewTreeObserver.addOnScrollChangedListener(scroll); render() }
        override fun onViewDetachedFromWindow(v: View) { container.viewTreeObserver.removeOnPreDrawListener(draw); container.viewTreeObserver.removeOnScrollChangedListener(scroll); removeOverlay() }
    }
    init {
        require(container.orientation == LinearLayout.VERTICAL)
        require(container.findViewById<View>(2131370170) != null)
        row.addView(time, LinearLayout.LayoutParams(-1, -2))
        row.addView(regionText, LinearLayout.LayoutParams(-1, -2))
        row.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitLines() }
        row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        anchorSpacer()
        container.addOnLayoutChangeListener(relayout)
        container.addOnAttachStateChangeListener(attach)
        if (container.isAttachedToWindow) { container.viewTreeObserver.addOnPreDrawListener(draw); container.viewTreeObserver.addOnScrollChangedListener(scroll) }
    }
    fun bind(value: Long?, authorRegion: String? = null) { seconds = value; creatorRegion = authorRegion?.trim()?.takeIf { it.isNotEmpty() }; render() }
    fun configure(value: ConfigSnapshot?) { config = value; render() }
    private fun render() {
        if (closed) return
        val c = config
        val text = format(seconds)
        if (c == null || !c.boolean("publish_metadata_enabled") || text == null) {
            restoreNativeTimes()
            spacer.visibility = View.GONE
            spacer.layoutParams = LinearLayout.LayoutParams(-1, 0)
            spacer.contentDescription = null
            description.alpha = originalDescriptionAlpha
            removeOverlay(); return
        }
        setNativeRelativeTimes(findNativeRelativeTimes())
        spacer.visibility = View.VISIBLE
        spacer.layoutParams = LinearLayout.LayoutParams(-1, -2)
        val region = creatorRegion?.let { formatRegion(it, c.string("publish_metadata_locale", "system")) }
        time.text = text
        baseTimeText = text
        renderedRegion = region
        regionText.text = region.orEmpty()
        metadataColor = Color.parseColor(c.string("publish_time_color", "#80DEEA"))
        rainbowEnabled = c.boolean("publish_metadata_rainbow")
        time.setTextColor(metadataColor)
        regionText.setTextColor(metadataColor)
        fitLines()
        val pairOpacity = c.string("publish_metadata_opacity", "100")!!.toInt().coerceIn(0, 100) / 100f
        row.alpha = pairOpacity
        // Dedicated description + metadata pair. Never touch the container or SIDE controls.
        description.alpha = originalDescriptionAlpha * pairOpacity
        spacer.contentDescription = listOfNotNull(time.text?.toString(), region).joinToString("  ·  ")
        position()
    }
    private fun fitLines() {
        val region = renderedRegion
        time.text = baseTimeText
        time.textSize = 12f
        regionText.textSize = 12f
        if (region.isNullOrBlank()) { regionText.visibility = View.GONE; applyRainbow(); return }
        regionText.visibility = View.VISIBLE
        val available = row.width - row.paddingLeft - row.paddingRight
        if (available <= 0) {
            // Unmeasured row: retain the legacy combined presentation, but preserve the
            // fallback decision for its first real layout pass.
            time.text = "$baseTimeText  ·  $region"
            regionText.visibility = View.GONE
            applyRainbow()
            return
        }
        var size = 12f
        while (size > 9f) {
            time.textSize = size; regionText.textSize = size
            if (time.paint.measureText(time.text.toString() + "  ·  " + region) <= available) break
            size -= 0.5f
        }
        if (time.paint.measureText(time.text.toString() + "  ·  " + region) <= available) {
            time.text = "$baseTimeText  ·  $region"
            time.maxLines = 1; time.isSingleLine = true
            regionText.visibility = View.GONE
        } else setFallbackLines(region)
        applyRainbow()
    }
    private fun setFallbackLines(region: String) {
        time.text = baseTimeText
        time.maxLines = 1; time.isSingleLine = true; time.ellipsize = null
        regionText.text = region
        regionText.maxLines = Int.MAX_VALUE; regionText.isSingleLine = false
        regionText.ellipsize = null
    }
    private fun applyRainbow() {
        val colors = intArrayOf(Color.RED, 0xFFFF9800.toInt(), Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, 0xFFE040FB.toInt())
        fun rainbow(text: CharSequence): CharSequence = android.text.SpannableString(text).apply {
            var start = 0; var index = 0
            while (start < length) {
                val cp = Character.codePointAt(this, start)
                val end = start + Character.charCount(cp)
                setSpan(android.text.style.ForegroundColorSpan(colors[index++ % colors.size]), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                start = end
            }
        }
        if (rainbowEnabled) {
            time.text = rainbow(time.text)
            if (regionText.visibility == View.VISIBLE) regionText.text = rainbow(regionText.text)
        } else {
            time.setTextColor(metadataColor)
            regionText.setTextColor(metadataColor)
        }
    }
    private fun removeOverlay() { /* No overlay: host and metadata participate in one layout pass. */ }
    private fun position() {
        if (closed || config?.boolean("publish_metadata_enabled") != true || format(seconds) == null) return
        // The actual row replaces the old spacer in the layout. Caption/like relayout moves it
        // atomically with its siblings, so it cannot paint across or steal another host slot.
        anchorSpacer()
    }
    override fun close() {
        if (closed) return
        closed = true
        container.removeOnAttachStateChangeListener(attach)
        container.removeOnLayoutChangeListener(relayout)
        container.viewTreeObserver.removeOnScrollChangedListener(scroll)
        container.viewTreeObserver.removeOnPreDrawListener(draw)
        restoreNativeTimes()
        removeOverlay(); container.removeView(spacer)
        description.alpha = originalDescriptionAlpha
        seconds = null; creatorRegion = null; config = null
    }
    companion object {
        // Verified caption subtree resource IDs for native relative publish-time labels only.
        internal val NATIVE_RELATIVE_TIME_IDS: Set<Int> = emptySet()
        internal fun formatRegion(rawRegion: String, languageTag: String?): String? {
            val code = rawRegion.trim().uppercase(Locale.ROOT)
            if (!code.matches(Regex("[A-Z]{2}"))) return null
            val displayLocale = if (languageTag.isNullOrBlank() || languageTag == "system") Locale.getDefault()
                else runCatching { Locale.forLanguageTag(languageTag) }.getOrDefault(Locale.getDefault())
            val flag = String(Character.toChars(0x1F1E6 + code[0].code - 'A'.code)) +
                String(Character.toChars(0x1F1E6 + code[1].code - 'A'.code))
            val name = Locale("", code).getDisplayCountry(displayLocale).takeIf { it.isNotBlank() } ?: code
            return "$flag $name"
        }
        fun format(seconds: Long?): String? {
            if (seconds == null || seconds <= 0 || seconds > 253402300799L) return null
            return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(seconds * 1000))
        }
    }
}
