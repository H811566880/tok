package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Rect
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsSeekBar
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Only installed on the verified feed pager. No overlay or Activity-wide interception. */
internal object QuadrantGestureHook {
    private const val FEATURE = "QuadrantGestureHook"
    private val comments = WeakHashMap<View, WeakReference<Any>>()
    private val sessions = WeakHashMap<ViewGroup, Session>()
    private var settings = QuadrantSettings()
    private var replay = false
    private lateinit var current: java.lang.reflect.Method
    private lateinit var select: java.lang.reflect.Method
    private lateinit var idle: java.lang.reflect.Method

    private lateinit var messages: ModuleResources

    internal fun text(context: Context, id: Int, vararg args: Any): String =
        messages.getString(context, id, ConfigClient.getString("publish_metadata_locale", "system"), *args)

    fun init(module: XposedModule, loader: ClassLoader) {
        check(HostSymbols.currentIdentity() == HostSymbols.HOST_4823_IDENTITY)
        messages = ModuleResources(module.moduleApplicationInfo, checkNotNull(javaClass.classLoader))
        val pager = loader.loadClass("com.ss.android.ugc.aweme.common.widget.VerticalViewPager")
        current = pager.getMethod("getCurrentItem")
        select = pager.getMethod("setCurrentItem", Int::class.javaPrimitiveType)
        idle = pager.getMethod("getScrollState")
        val comment = InteractionCountContract.resolve4823(loader,
            loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"),
            InteractionCountContract.specs4823.single { it.name == "comment" })
        val model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams").getMethod("getAweme")
        module.trackHook(FEATURE, comment.bind, false).intercept { chain ->
            val result = chain.proceed()
            runCatching {
                val root = comment.root.invoke(chain.thisObject) as? View ?: return@runCatching
                comments.remove(root)
                val item = model.invoke(chain.args.firstOrNull()) ?: return@runCatching
                comments[root] = WeakReference(item)
            }.onFailure { HookRuntime.count(FEATURE, "评论入口绑定失败") }
            result
        }
        module.trackHook(FEATURE, pager.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java), false).intercept { chain ->
            val view = chain.thisObject as ViewGroup
            val e = chain.args[0] as MotionEvent
            val consumed = !replay && settings.enabled && sessions.getOrPut(view) { Session(view) }.touch(view, e)
            if (consumed) true else chain.proceed()
        }
        HookRuntime.subscribe(FEATURE) { config -> update(config?.quadrantSettings() ?: QuadrantSettings()) }
        HookRuntime.onDispose(FEATURE) { update(QuadrantSettings()); comments.clear() }
    }

    private fun update(next: QuadrantSettings) {
        if (next == settings) return
        settings = next
        sessions.values.forEach { it.reset() }
        sessions.clear()
        if (!next.enabled) AutoCleanModeHook.resetGestures()
    }

    private fun controls(v: View, x: Int, y: Int, width: Int, height: Int, bounds: Rect, holdComment: Boolean, customDouble: Boolean): Boolean {
        if (v.visibility != View.VISIBLE || v.alpha <= 0f || !v.getGlobalVisibleRect(bounds) || !bounds.contains(x, y)) return false
        if (v is AbsSeekBar || ProgressBarHook.ownsInteractionView(v) || comments.containsKey(v)) return true
        val interactive = when {
            holdComment -> false
            customDouble -> v.hasOnClickListeners()
            else -> v.isClickable || v.isLongClickable
        }
        if (interactive && (v.width < width * .8f || v.height < height * .6f)) return true
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            if (controls(v.getChildAt(i), x, y, width, height, bounds, holdComment, customDouble)) return true
        }
        return false
    }

    private fun commentTarget(pager: ViewGroup): View? {
        val holder = AutoCleanModeHook.gestureCell(pager) ?: return null
        val post = runCatching { holder.javaClass.getMethod("getAweme").invoke(holder) }.getOrNull() ?: return null
        val bounds = Rect()
        val root = comments.keys.singleOrNull { v ->
            if (comments[v]?.get() !== post) return@singleOrNull false
            var parent = v.parent
            while (parent is View && parent !== pager) parent = parent.parent
            parent === pager && v.isShown && v.getGlobalVisibleRect(bounds)
        } ?: return null
        fun button(v: View): View? {
            if (!v.isEnabled || !v.isShown) return null
            if (v.hasOnClickListeners()) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) button(v.getChildAt(i))?.let { return it }
            return null
        }
        return button(root)
    }

    private class Session(pager: ViewGroup) {
        val ref = WeakReference(pager)
        private val config = ViewConfiguration.get(pager.context)
        private var cell = WeakReference<Any>(null)
        private var down: MotionEvent? = null
        private var pending: MotionEvent? = null
        private var slot = -1
        private var second = false
        private var doubleAction = 'N'
        private var claimed = false
        private val single = Runnable { flush() }
        private val hold = Runnable {
            val v = ref.get() ?: return@Runnable
            val start = down ?: return@Runnable
            if (!valid(v)) return@Runnable reset()
            val action = settings.slots[slot]
            if (action == 'N') {
                // Keep both quick taps private. Hand a genuine native hold back with its original downTime.
                send(v, start, MotionEvent.ACTION_DOWN, start.downTime)
                reset()
            } else fire(v, action)
        }

        private fun valid(v: ViewGroup) = v.isShown && v.hasWindowFocus() && cell.get() != null &&
            AutoCleanModeHook.gestureCell(v) === cell.get() && idle.invoke(v) == 0

        private fun send(v: ViewGroup, e: MotionEvent, action: Int, time: Long) {
            val copy = if (action == MotionEvent.ACTION_DOWN && time == e.downTime) MotionEvent.obtain(e)
                else MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, e.x, e.y, e.metaState)
            replay = true
            try { v.dispatchTouchEvent(copy) } finally { replay = false; copy.recycle() }
        }

        private fun tap(v: ViewGroup, e: MotionEvent) {
            val now = SystemClock.uptimeMillis()
            send(v, e, MotionEvent.ACTION_DOWN, now)
            send(v, e, MotionEvent.ACTION_UP, now)
        }

        private fun flush() {
            val e = pending ?: return
            pending = null
            val v = ref.get()
            v?.removeCallbacks(single)
            try { if (v != null && valid(v)) tap(v, e) } finally { e.recycle() }
        }

        fun reset() {
            ref.get()?.let { it.removeCallbacks(hold); it.removeCallbacks(single) }
            down?.recycle(); down = null
            pending?.recycle(); pending = null
            second = false
            claimed = false
            cell.clear()
        }

        private fun fire(v: ViewGroup, action: Char) {
            val e = down ?: return
            HookRuntime.count(FEATURE, "触发手势:$action")
            claimed = true
            v.removeCallbacks(hold)
            runCatching {
                when (action) {
                    'O' -> if (commentTarget(v)?.performClick() != true) {
                        HookRuntime.count(FEATURE, "当前作品评论入口未命中")
                        android.widget.Toast.makeText(v.context, text(v.context, R.string.gm_comments), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    'C' -> AutoCleanModeHook.toggleClean(v)
                    'P' -> tap(v, e)
                    'A', 'B' -> {
                        val index = current.invoke(v) as Int
                        if (action == 'B' || index > 0) select.invoke(v, if (action == 'B') index + 1 else index - 1)
                    }
                    'S', 'M' -> {
                        val activity = generateSequence(v.context) { (it as? android.content.ContextWrapper)?.baseContext }
                            .take(16).filterIsInstance<android.app.Activity>().firstOrNull()
                            ?: v.rootView.findFocus()?.context as? android.app.Activity
                        if (activity == null || activity.isFinishing || activity.isDestroyed) {
                            android.widget.Toast.makeText(v.context, text(v.context, R.string.gm_page), android.widget.Toast.LENGTH_SHORT).show()
                        } else if (action == 'S') SettingsEntry4823.open(activity)
                        else GestureMedia.show(activity, cell.get())
                    }
                    'D' -> Unit
                }
            }.onFailure { HookRuntime.failure(FEATURE, it, "手势执行失败") }
        }

        fun touch(v: ViewGroup, e: MotionEvent): Boolean {
            val action = e.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                if (down != null) reset()
                val index = settings.slot(e.x, e.y, v.width, v.height)
                val active = AutoCleanModeHook.gestureCell(v)
                val previous = pending
                val match = previous != null && slot == index && active === cell.get() &&
                    e.eventTime - previous.eventTime in 0..ViewConfiguration.getDoubleTapTimeout().toLong() &&
                    near(previous, e, config.scaledDoubleTapSlop)
                if (!match) flush()
                reset()
                if (active == null || index < 0 || idle.invoke(v) != 0 || !v.hasWindowFocus() ||
                    settings.slots.substring(index, index + 2) == "NN" ||
                    controls(v, e.rawX.toInt(), e.rawY.toInt(), v.width, v.height, Rect(), settings.slots[index] == 'O', settings.slots[index + 1] != 'N')) return false
                cell = WeakReference(active)
                slot = index
                second = match
                down = MotionEvent.obtain(e)
                doubleAction = settings.slots[index + 1]
                v.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            val start = down ?: return false
            if (claimed) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) reset()
                return true
            }
            if (action == MotionEvent.ACTION_CANCEL || !valid(v)) { reset(); return true }
            if (e.pointerCount != 1 || !near(start, e, config.scaledTouchSlop)) {
                send(v, start, MotionEvent.ACTION_DOWN, start.downTime)
                reset()
                return false
            }
            if (action != MotionEvent.ACTION_UP) return true
            v.removeCallbacks(hold)
            if (second) {
                fire(v, doubleAction)
                reset()
            } else if (doubleAction != 'N' && e.eventTime - start.eventTime < ViewConfiguration.getLongPressTimeout()) {
                pending = MotionEvent.obtain(e)
                start.recycle(); down = null
                v.postDelayed(single, ViewConfiguration.getDoubleTapTimeout().toLong())
            } else {
                tap(v, start)
                reset()
            }
            return true
        }
    }

    internal fun near(a: MotionEvent, b: MotionEvent, radius: Int): Boolean {
        val x = a.x - b.x
        val y = a.y - b.y
        return x * x + y * y <= radius * radius
    }
}
