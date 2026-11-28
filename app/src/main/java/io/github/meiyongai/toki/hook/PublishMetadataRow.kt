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

/** Reserves a row after the verified description block; renders outside faded ancestors. */
internal class PublishMetadataRow(private val container: LinearLayout) : AutoCloseable {
    internal fun owns(candidate: LinearLayout): Boolean = container === candidate
    private val spacer = View(container.context)
    internal val row = LinearLayout(container.context).apply { orientation = LinearLayout.HORIZONTAL }
    private val time = TextView(container.context).apply {
        textSize = 12f
        setSingleLine(false)
        maxLines = Int.MAX_VALUE
        ellipsize = null
        setHorizontallyScrolling(false)
    }
    private val description = requireNotNull(container.findViewById<View>(2131370170))
    private val originalDescriptionAlpha = description.alpha

    private var overlayHost: ViewGroup? = null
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
            val params = spacer.layoutParams ?: LinearLayout.LayoutParams(-1, 0)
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
            spacer.layoutParams = LinearLayout.LayoutParams(-1, 0)
            spacer.contentDescription = null
            description.alpha = originalDescriptionAlpha
            removeOverlay(); return
        }
        val region = creatorRegion?.let { formatRegion(it, c.string("publish_metadata_locale", "system")) }
        time.text = if (region.isNullOrBlank()) text else "$text  ·  $region"
        // Resolve ISO profile region into a flag and a country name in the selected Toki UI language.
        val baseColor = Color.parseColor(c.string("publish_time_color", "#80DEEA"))
        if (c.boolean("publish_metadata_rainbow")) {
            val colors = intArrayOf(Color.RED, 0xFFFF9800.toInt(), Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, 0xFFE040FB.toInt())
            time.text = android.text.SpannableString(time.text).apply {
                var start = 0
                var codePointIndex = 0
                while (start < length) {
                    val end = start + Character.charCount(Character.codePointAt(this, start))
                    setSpan(android.text.style.ForegroundColorSpan(colors[codePointIndex % colors.size]), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    start = end
                    codePointIndex++
                }
            }
        } else time.setTextColor(baseColor)
        val pairOpacity = c.string("publish_metadata_opacity", "100")!!.toInt().coerceIn(0, 100) / 100f
        row.alpha = pairOpacity
        // Dedicated description + metadata pair. Never touch the container or SIDE controls.
        description.alpha = originalDescriptionAlpha * pairOpacity
        spacer.contentDescription = time.text
        position()
    }
    private fun removeOverlay() { overlayHost?.overlay?.remove(row); overlayHost = null }
    private fun position() {
        if (closed || config?.boolean("publish_metadata_enabled") != true || format(seconds) == null || !container.isAttachedToWindow) return
        anchorSpacer()
        var ancestor: View? = container
        while (ancestor != null) {
            if (ancestor.visibility != View.VISIBLE) { removeOverlay(); return }
            ancestor = ancestor.parent as? View
        }
        val host = container.rootView as? ViewGroup ?: return
        val availableWidth = container.width - container.paddingLeft - container.paddingRight
        if (availableWidth <= 0) return
        val rect = android.graphics.Rect()
        if (!container.getGlobalVisibleRect(rect)) { removeOverlay(); return }
        row.measure(View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        if (spacer.layoutParams.height != row.measuredHeight) spacer.layoutParams = LinearLayout.LayoutParams(-1, row.measuredHeight)
        if (overlayHost !== host) { removeOverlay(); host.overlay.add(row); overlayHost = host }
        val a = IntArray(2); val b = IntArray(2)
        spacer.getLocationOnScreen(a); host.getLocationOnScreen(b)
        row.layout(a[0]-b[0], a[1]-b[1], a[0]-b[0]+availableWidth, a[1]-b[1]+row.measuredHeight)
    }
    override fun close() {
        if (closed) return
        closed = true
        container.removeOnAttachStateChangeListener(attach)
        container.removeOnLayoutChangeListener(relayout)
        container.viewTreeObserver.removeOnScrollChangedListener(scroll)
        container.viewTreeObserver.removeOnPreDrawListener(draw)
        removeOverlay(); container.removeView(spacer)
        description.alpha = originalDescriptionAlpha
        seconds = null; creatorRegion = null; config = null
    }
    companion object {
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
