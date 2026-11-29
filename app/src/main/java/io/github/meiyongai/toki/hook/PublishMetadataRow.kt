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

/** In-flow metadata anchored to the verified description subtree, independent of side controls. */
internal class PublishMetadataRow internal constructor(private val container: LinearLayout, private val authorFallback: Boolean = false) : AutoCloseable {
    internal fun owns(candidate: LinearLayout) = !closed && container === candidate
    internal val row = LinearLayout(container.context).apply { orientation = LinearLayout.VERTICAL }
    private val spacer: View = row
    private val time = TextView(container.context).apply { setSingleLine(true); maxLines = 1; ellipsize = null }
    private val regionText = TextView(container.context).apply { maxLines = Int.MAX_VALUE; isSingleLine = false; ellipsize = null }
    private val description: View? get() = if (authorFallback) null else container.findViewById(2131370170)
    private val nativeTimes = linkedMapOf<View, Int>()
    internal fun setNativeRelativeTimes(views: List<View>) {
        restoreNativeTimes()
        if (config?.boolean("publish_metadata_enabled") != true) return
        for (view in views) if (view !== description && view !is ViewGroup && view is TextView && view.parent === container) {
            nativeTimes[view] = view.visibility; view.visibility = View.GONE
        }
    }
    private fun findNativeRelativeTimes(): List<View> {
        val result = mutableListOf<View>()
        fun walk(v: View) { if (v !== description && v.id in NATIVE_RELATIVE_TIME_IDS && v is TextView) result += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(container); return result
    }
    private fun restoreNativeTimes() { nativeTimes.forEach { (v, visibility) -> if (v.visibility == View.GONE) v.visibility = visibility }; nativeTimes.clear() }
    private var seconds: Long? = null
    private var creatorRegion: String? = null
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
        require(container.orientation == LinearLayout.VERTICAL && (if (authorFallback) container.getTag(0x7f0f7a11) === authorFallbackTag else container.id == 2131368691))
        row.tag = this // Only our generated child is tagged; no host tag/resource key collision.
        row.addView(time, LinearLayout.LayoutParams(-1, -2)); row.addView(regionText, LinearLayout.LayoutParams(-1, -2))
        row.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitLines() }
        row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        anchorSpacer(); container.addOnLayoutChangeListener(relayout); container.addOnAttachStateChangeListener(attach)
        if (container.isAttachedToWindow) { container.viewTreeObserver.addOnPreDrawListener(draw); container.viewTreeObserver.addOnScrollChangedListener(scroll) }
    }
    internal fun snapshot(): Pair<Long?, String?> = seconds to creatorRegion
    fun bind(value: Long?, authorRegion: String? = null) { seconds = value; creatorRegion = authorRegion?.trim()?.takeIf { it.isNotEmpty() }; render() }
    fun configure(value: ConfigSnapshot?) { config = value; render() }
    private fun render() {
        if (closed) return
        val c = config; val text = format(seconds)
        if (c == null || !c.boolean("publish_metadata_enabled") || text == null) {
            restoreNativeTimes(); spacer.visibility = View.GONE; spacer.layoutParams = LinearLayout.LayoutParams(-1, 0)
            spacer.contentDescription = null; if (!authorFallback) description?.alpha = 1f; return
        }
        setNativeRelativeTimes(findNativeRelativeTimes())
        spacer.visibility = View.VISIBLE; spacer.layoutParams = LinearLayout.LayoutParams(-1, -2)
        // Match the actual caption TextView pixel size (already includes device fontScale).
        val sizePx = (description as? TextView)?.textSize ?: time.textSize
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        regionText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        val region = creatorRegion?.let { formatRegion(it, c.string("publish_metadata_locale", "system")) }
        time.text = text; regionText.text = region.orEmpty()
        val color = Color.parseColor(c.string("publish_time_color", "#80DEEA"))
        time.setTextColor(color); regionText.setTextColor(color)
        fitLines()
        val opacity = c.string("publish_metadata_opacity", "100")!!.toInt().coerceIn(0,100) / 100f
        row.alpha = opacity; if (!authorFallback) description?.alpha = opacity
        spacer.contentDescription = listOfNotNull(text, region).joinToString("  ·  "); position()
    }
    private fun fitLines() {
        val timeText = format(seconds) ?: return
        time.text = timeText
        val region = creatorRegion?.let { formatRegion(it, config?.string("publish_metadata_locale", "system")) }
        val sizePx = (description as? TextView)?.textSize ?: time.textSize
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx); regionText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sizePx)
        if (region.isNullOrBlank()) { regionText.visibility = View.GONE; applyRainbow(); return }
        regionText.visibility = View.VISIBLE
        val available = row.width - row.paddingLeft - row.paddingRight
        if (available > 0 && time.paint.measureText("$timeText  ·  $region") <= available) {
            time.text = "$timeText  ·  $region"; regionText.visibility = View.GONE
        } else { time.maxLines = 1; time.isSingleLine = true; time.ellipsize = null
            regionText.text = region; regionText.maxLines = Int.MAX_VALUE; regionText.isSingleLine = false; regionText.ellipsize = null }
        applyRainbow()
    }
    private fun applyRainbow() {
        val colors = intArrayOf(Color.RED,0xFFFF9800.toInt(),Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,0xFFE040FB.toInt())
        fun rainbow(text: CharSequence): CharSequence = android.text.SpannableString(text).apply { var start=0; var i=0
            while (start < length) { val end=start+Character.charCount(Character.codePointAt(this,start)); setSpan(android.text.style.ForegroundColorSpan(colors[i++%colors.size]),start,end,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); start=end } }
        val c=config; val color=Color.parseColor(c?.string("publish_time_color","#80DEEA") ?: "#80DEEA")
        if (c?.boolean("publish_metadata_rainbow") == true) { time.text=rainbow(time.text); if (regionText.visibility==View.VISIBLE) regionText.text=rainbow(regionText.text) }
        else { time.setTextColor(color); regionText.setTextColor(color) }
    }
    private fun position() { if (!closed && config?.boolean("publish_metadata_enabled") == true && format(seconds)!=null) anchorSpacer() }
    override fun close() { if (closed) return; closed=true; container.removeOnAttachStateChangeListener(attach); container.removeOnLayoutChangeListener(relayout)
        container.viewTreeObserver.removeOnScrollChangedListener(scroll); container.viewTreeObserver.removeOnPreDrawListener(draw); restoreNativeTimes(); container.removeView(spacer)
        if (!authorFallback) description?.alpha=1f; row.tag=null; seconds=null; creatorRegion=null; config=null
        // This host was generated by us. Retiring the fallback must leave no empty row.
        if (authorFallback) (container.parent as? ViewGroup)?.removeView(container)
    }
    companion object {
        private val authorFallbackTag = Any()
        internal fun isAuthorFallback(container: LinearLayout) = container.getTag(0x7f0f7a11) === authorFallbackTag
        internal fun markAuthorFallback(container: LinearLayout) { container.setTag(0x7f0f7a11, authorFallbackTag) }
        internal fun createAuthorFallback(container: LinearLayout) = PublishMetadataRow(container, true)
        /** Exact resource from 48.0.2 b5t.xml; absence of caption text is not a gate. */
        internal fun resolveContainer(view: View?): LinearLayout? {
            for (candidate in generateSequence(view) { it.parent as? View }.take(5)) {
                if (candidate.id == android.R.id.content || candidate.javaClass.name.let {
                    it.contains("RecyclerView") || it.contains("ViewPager") || it.contains("DecorView")
                }) return null
                var authors = 0; var captions = 0
                fun count(v: View) {
                    if (v.id == 2131400082) authors++
                    if (v.id == 2131368691) captions++
                    if (v is ViewGroup) for (i in 0 until v.childCount) count(v.getChildAt(i))
                }
                count(candidate)
                if (authors > 1 || captions > 1) return null
                val exact = candidate.findViewById<View>(2131368691) as? LinearLayout
                if (exact?.orientation == LinearLayout.VERTICAL) return exact
            }
            return null
        }

        internal val NATIVE_RELATIVE_TIME_IDS: Set<Int> = emptySet()
        internal fun formatRegion(rawRegion:String, languageTag:String?):String? { val code=rawRegion.trim().uppercase(Locale.ROOT); if(!code.matches(Regex("[A-Z]{2}"))) return null
            val locale=if(languageTag.isNullOrBlank()||languageTag=="system") Locale.getDefault() else runCatching{Locale.forLanguageTag(languageTag)}.getOrDefault(Locale.getDefault())
            val flag=String(Character.toChars(0x1F1E6+code[0].code-'A'.code))+String(Character.toChars(0x1F1E6+code[1].code-'A'.code))
            val name=Locale("",code).getDisplayCountry(locale).takeIf{it.isNotBlank()}?:code; return "$flag $name" }
        fun format(seconds:Long?):String? { if(seconds==null||seconds<=0||seconds>253402300799L)return null
            return SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(Date(seconds*1000)) }
    }
}
