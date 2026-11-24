package io.github.meiyongai.toki.hook

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/** A chat-local control. The caller owns its lifecycle and the send action. */
internal class StreakFloatingButton(
    private val container: FrameLayout,
    label: String,
    private val readPosition: () -> Pair<Float, Float>?,
    private val writePosition: (Float, Float) -> Unit,
    send: () -> Unit,
    configure: () -> Unit,
) : TextView(container.context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var position = readPosition() ?: (0.96f to 0.38f)
    private var dragged = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0f
    private var startY = 0f
    private val relayout = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (!dragged) placeFromPosition()
    }

    init {
        text = "🔥"
        contentDescription = label
        textSize = 23f
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(39, 39, 43))
            setStroke(dp(1), Color.rgb(99, 99, 103))
        }
        elevation = dp(6).toFloat()
        setOnClickListener { send() }
        setOnLongClickListener { configure(); true }
        container.addView(this, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.LEFT))
        container.addOnLayoutChangeListener(relayout)
        addOnLayoutChangeListener(relayout)
    }

    fun remove() {
        removeOnLayoutChangeListener(relayout)
        container.removeOnLayoutChangeListener(relayout)
        container.removeView(this)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
    private fun horizontalRange(): Float = (container.width - width).coerceAtLeast(0).toFloat()
    private fun verticalRange(): Float = (container.height - height).coerceAtLeast(0).toFloat()

    private fun placeFromPosition() {
        translationX = position.first.coerceIn(0f, 1f) * horizontalRange()
        translationY = position.second.coerceIn(0f, 1f) * verticalRange()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragged = false
                downX = event.rawX
                downY = event.rawY
                startX = translationX
                startY = translationY
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragged && !isPressed) return super.onTouchEvent(event)
                if (!dragged && (abs(dx) > slop || abs(dy) > slop)) {
                    dragged = true
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                }
                if (dragged) {
                    translationX = (startX + dx).coerceIn(0f, horizontalRange())
                    translationY = (startY + dy).coerceIn(0f, verticalRange())
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (dragged) {
                    dragged = false
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        position = (translationX / horizontalRange().coerceAtLeast(1f)) to
                            (translationY / verticalRange().coerceAtLeast(1f))
                        writePosition(position.first, position.second)
                    } else {
                        placeFromPosition()
                    }
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
