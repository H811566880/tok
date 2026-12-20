package io.github.meiyongai.toki.hook

import android.content.Context
import android.graphics.Rect
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import android.view.SurfaceView
import android.view.TextureView
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsSeekBar
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Only installed on the verified feed pager. No overlay or Activity-wide interception. */
internal object QuadrantGestureHook {
    private const val FEATURE = "QuadrantGestureHook"
    internal class CommentBinding(owner: Any, post: Any, val aid: String?) {
        val owner = WeakReference(owner)
        val post = WeakReference(post)
    }
    private val comments = WeakHashMap<View, CommentBinding>()
    private val buttons = mapOf('F' to WeakHashMap<View, CommentBinding>(), 'H' to WeakHashMap<View, CommentBinding>())
    private var openPanel: java.lang.reflect.Method? = null
    private var openPanelJump: java.lang.reflect.Method? = null
    private var openPanelJumpType: Int? = null
    private fun aid(post: Any) = runCatching {
        (post.javaClass.getMethod("getAid").invoke(post) as? String)?.takeIf { it.isNotBlank() && it != "0" }
    }.getOrNull()
    private val sessions = WeakHashMap<ViewGroup, Session>()
    private var settings = QuadrantSettings()
    private var replay = false
    private lateinit var current: java.lang.reflect.Method
    private lateinit var select: java.lang.reflect.Method
    private lateinit var idle: java.lang.reflect.Method

    private lateinit var messages: ModuleResources

    internal fun text(context: Context, id: Int, vararg args: Any): String =
        messages.getString(context, id, ConfigClient.getString("publish_metadata_locale", "system"), *args)

    internal fun panelMethod(identity: String?): String? = when (identity) {
        HostSymbols.HOST_4802_IDENTITY -> "hs"
        HostSymbols.HOST_4804_IDENTITY -> "ls"
        HostSymbols.HOST_4813_IDENTITY -> "mt"
        HostSymbols.HOST_4821_IDENTITY -> "gu"
        HostSymbols.HOST_4823_IDENTITY, HostSymbols.HOST_4824_IDENTITY -> "Yt"
        HostSymbols.HOST_4833_IDENTITY -> "CU2"
        else -> null
    }

    internal fun panelJumpType(identity: String?): Int? =
        if (identity == HostSymbols.HOST_4833_IDENTITY) 2 else null

    internal fun openCommentsWithRoute(route: ((Int) -> Unit)?, jumpType: Int?, legacy: (() -> Boolean)? = null): Boolean {
        if (route != null && jumpType != null) { route(jumpType); return true }
        return legacy?.invoke() ?: false
    }

    internal fun bindingMethod(type: Class<*>, spec: InteractionCountContract.Spec, params: Class<*>): java.lang.reflect.Method {
        val bind = if (spec.erased) type.getDeclaredMethod(spec.bindName, Any::class.java)
        else InteractionCountContract.method(type, spec.bindName, params)
        return bind.apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
            isAccessible = true
        }
    }

    fun init(module: XposedModule, loader: ClassLoader) {
        val identity = HostSymbols.currentIdentity()
        check(HostSymbols.isSupportedHost(identity))
        messages = ModuleResources(module.moduleApplicationInfo, checkNotNull(javaClass.classLoader))
        val pager = loader.loadClass("com.ss.android.ugc.aweme.common.widget.VerticalViewPager")
        current = pager.getMethod("getCurrentItem")
        select = pager.getMethod("setCurrentItem", Int::class.javaPrimitiveType)
        idle = pager.getMethod("getScrollState")
        openPanelJumpType = panelJumpType(identity)
        openPanelJump = null
        val controls = InteractionCountContract.specsForHost(identity).filter { it.name != "like" }
        InteractionCountContract.independently(controls, { spec ->
            val model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams").getMethod("getAweme")
            val type = loader.loadClass(spec.className)
            if (spec.name == "comment" && openPanelJumpType != null) {
                runCatching {
                    type.getDeclaredMethod(checkNotNull(panelMethod(identity)), Int::class.javaPrimitiveType).apply {
                        check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                        isAccessible = true
                    }
                }.onSuccess { openPanelJump = it }.onFailure {
                    openPanelJumpType = null
                    HookRuntime.event(FEATURE, "commentRoute=CU2 unavailable=${it.javaClass.simpleName}")
                }
            }
            val bind = bindingMethod(type, spec, model.returnType)
            val bindings = when (spec.name) {
                "comment" -> comments
                "favorite" -> buttons.getValue('F')
                "share" -> buttons.getValue('H')
                else -> error("Unknown gesture control")
            }
            val content = InteractionCountContract.method(type,
                if (spec.name == "comment") "getContainerView" else "getContentView")
            check(View::class.java.isAssignableFrom(content.returnType))
            if (spec.name == "comment") {
                // Tested even when the panel-open method cannot be resolved.
                openPanelJumpType?.let { HookRuntime.event(FEATURE, "commentRoute=CU2 jumpType=$it") }
                if (openPanelJumpType == null) {
                    openPanel = runCatching {
                        type.getDeclaredMethod(checkNotNull(panelMethod(identity)), View::class.java, String::class.java).apply {
                            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
                            isAccessible = true
                        }
                    }.getOrNull()
                }
                module.trackHook(FEATURE, type.getDeclaredMethod("unBind"), false).intercept { chain ->
                    comments.entries.removeAll { it.value.owner.get() === chain.thisObject }
                    chain.proceed()
                }
            }
            module.trackHook(FEATURE, bind, false).intercept { chain ->
                val owner = checkNotNull(chain.thisObject)
                bindings.entries.removeAll { it.value.owner.get() === owner }
                val result = chain.proceed()
                runCatching {
                    val button = content.invoke(owner) as? View ?: return@runCatching
                    bindings.remove(button)
                    val post = model.invoke(chain.args.firstOrNull()) ?: return@runCatching
                    bindings[button] = CommentBinding(owner, post, aid(post))
                }.onFailure { HookRuntime.count(FEATURE, "${spec.name} 入口绑定失败") }
                result
            }
        }, { spec, error -> HookRuntime.count(FEATURE, "${spec.name} 入口不可用:${error.javaClass.simpleName}") })
        module.trackHook(FEATURE, pager.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java), false).intercept { chain ->
            val view = chain.thisObject as ViewGroup
            val e = chain.args[0] as MotionEvent
            val consumed = !replay && settings.enabled && sessions.getOrPut(view) { Session(view, settings) }.touch(view, e)
            if (consumed) true else chain.proceed()
        }
        HookRuntime.subscribe(FEATURE) { config -> update(config?.quadrantSettings() ?: QuadrantSettings()) }
        HookRuntime.onDispose(FEATURE) { update(QuadrantSettings()); comments.clear(); buttons.values.forEach { it.clear() } }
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
            customDouble && (v is SurfaceView || v is TextureView) -> false
            holdComment && !customDouble -> false
            customDouble -> v.isEnabled && v.hasOnClickListeners() &&
                (v !is ViewGroup || (v.width < width * .8f && v.height < height * .6f) ||
                    !v.contentDescription.isNullOrBlank())
            else -> v.isClickable || v.isLongClickable
        }
        if (interactive && (v.width < width * .8f || v.height < height * .6f)) return true
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            if (controls(v.getChildAt(i), x, y, width, height, bounds, holdComment, customDouble)) return true
        }
        return false
    }

    internal fun commentRoot(pager: ViewGroup, post: Any, id: String?, bindings: Map<View, CommentBinding>): View? {
        val matches = bindings.filter { (view, binding) ->
            if (binding.owner.get() == null || (binding.post.get() !== post &&
                    (id.isNullOrBlank() || id == "0" || id != binding.aid))) return@filter false
            var parent = view.parent
            while (parent is View && parent !== pager) parent = parent.parent
            parent === pager
        }
        return matches.keys.singleOrNull() ?: matches.keys.singleOrNull { it.isShown && it.getGlobalVisibleRect(Rect()) }
    }

    private fun clickAction(pager: ViewGroup, action: Char): Boolean {
        val holder = AutoCleanModeHook.gestureCell(pager) ?: return false
        val post = holder.javaClass.getMethod("getAweme").invoke(holder) ?: return false
        val button = commentRoot(pager, post, aid(post), buttons.getValue(action)) ?: return false
        return button.isAttachedToWindow && button.isEnabled && button.hasOnClickListeners() && button.performClick()
    }

    private fun openComments(pager: ViewGroup): Boolean {
        val holder = AutoCleanModeHook.gestureCell(pager) ?: return false
        val post = holder.javaClass.getMethod("getAweme").invoke(holder) ?: return false
        val root = commentRoot(pager, post, aid(post), comments)
        if (root == null) {
            HookRuntime.event("TokiGesture", "comment=noUniqueBinding count=${comments.size}")
            return false
        }
        val owner = comments[root]?.owner?.get() ?: return false
        return openCommentsWithRoute(
            route = openPanelJump?.let { method -> { jump -> method.invoke(owner, jump) } },
            jumpType = openPanelJumpType,
            legacy = openPanel?.let { method -> { method.invoke(owner, root, null); true } }
        ).also { opened ->
            if (opened) HookRuntime.event(FEATURE, if (openPanelJump != null) "comment=nativeRequested route=CU2 jumpType=$openPanelJumpType"
                else "comment=nativeRequested route=legacy")
        }.takeIf { it } ?: run {
            fun button(v: View): View? {
                if (!v.isEnabled || !v.isShown) return null
                if (v.hasOnClickListeners()) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) button(v.getChildAt(i))?.let { return it }
                return null
            }
            button(root)?.performClick() == true
        }
    }

    internal class Session(
        pager: ViewGroup,
        private val settings: QuadrantSettings,
        private val currentCell: (ViewGroup) -> Any? = { AutoCleanModeHook.gestureCell(it) },
        private val ready: (ViewGroup) -> Boolean = { it.isShown && it.hasWindowFocus() && idle.invoke(it) == 0 },
        private val dispatchAction: ((Char) -> Unit)? = null,
        private val openCommentsAction: (() -> Boolean)? = null
    ) {
        val ref = WeakReference(pager)
        private val config = ViewConfiguration.get(pager.context)
        private var cell = WeakReference<Any>(null)
        private var down: MotionEvent? = null
        private class Tap(val down: MotionEvent, val up: MotionEvent) {
            fun recycle() { down.recycle(); up.recycle() }
        }
        private var pending: Tap? = null
        private val origin = IntArray(2)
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
                send(v, start)
                reset()
            } else fire(v, action)
        }

        private fun valid(v: ViewGroup) = ready(v) && cell.get() != null && currentCell(v) === cell.get()

        // Keep source, pointer data, downTime and the original spacing between taps.
        private fun send(v: ViewGroup, e: MotionEvent) {
            val copy = MotionEvent.obtain(e)
            replay = true
            try { v.dispatchTouchEvent(copy) } finally { replay = false; copy.recycle() }
        }

        private fun tap(v: ViewGroup, start: MotionEvent, end: MotionEvent) {
            send(v, start)
            send(v, end)
        }

        private fun flush() {
            val e = pending ?: return
            pending = null
            val v = ref.get()
            v?.removeCallbacks(single)
            try { if (v != null && valid(v)) tap(v, e.down, e.up) } finally { e.recycle() }
        }

        fun reset() {
            ref.get()?.let { it.removeCallbacks(hold); it.removeCallbacks(single) }
            down?.recycle(); down = null
            pending?.recycle(); pending = null
            second = false
            claimed = false
            cell.clear()
        }

        private fun fire(v: ViewGroup, action: Char, up: MotionEvent? = null) {
            val e = down ?: return
            HookRuntime.count(FEATURE, if (second) "双击:$action" else "长按:$action")
            HookRuntime.count(FEATURE, "触发手势:$action")
            claimed = true
            v.removeCallbacks(hold)
            dispatchAction?.let { it(action); return }
            runCatching {
                when (action) {
                    'F', 'H' -> if (!clickAction(v, action)) {
                        HookRuntime.count(FEATURE, "当前作品入口未命中:$action")
                        android.widget.Toast.makeText(v.context, text(v.context, R.string.gesture_button_missing), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    'O' -> if (!openComments(v)) {
                        HookRuntime.count(FEATURE, "当前作品评论入口未命中")
                        android.widget.Toast.makeText(v.context, text(v.context, R.string.gm_comments), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    'C' -> AutoCleanModeHook.toggleClean(v)
                    'P' -> if (up != null) tap(v, e, up) else {
                        val release = MotionEvent.obtain(e).apply { this.action = MotionEvent.ACTION_UP }
                        try { tap(v, e, release) } finally { release.recycle() }
                    }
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
                val hit = settings.slot(e.x, e.y, v.width, v.height)
                val active = currentCell(v)
                val previous = pending
                // The first tap owns the action, even at a grid boundary. A new post never inherits it.
                val match = previous != null && hit >= 0 && active != null && active === cell.get() &&
                    e.eventTime - previous.up.eventTime in 0..ViewConfiguration.getDoubleTapTimeout().toLong() &&
                    near(previous.down, e, config.scaledDoubleTapSlop)
                val index = if (match) slot else hit
                // getGlobalVisibleRect uses root coordinates, rawX/Y use screen coordinates.
                v.rootView.getLocationOnScreen(origin)
                val eligible = active != null && index >= 0 && ready(v) &&
                    (settings.slots[index] != 'N' || settings.slots[index + 1] != 'N') &&
                    !controls(v, (e.rawX - origin[0]).toInt(), (e.rawY - origin[1]).toInt(), v.width, v.height, Rect(),
                        settings.slots[index] in "OFH", settings.slots[index + 1] != 'N')
                if (!match || !eligible) flush()
                reset()
                if (!eligible || active == null) return false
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
            val slop = if (doubleAction == 'N') config.scaledTouchSlop else maxOf(config.scaledTouchSlop, (12 * v.resources.displayMetrics.density).toInt())
            if (e.pointerCount != 1 || !near(start, e, slop)) {
                send(v, start)
                reset()
                return false
            }
            if (action != MotionEvent.ACTION_UP) return true
            v.removeCallbacks(hold)
            if (second) {
                fire(v, doubleAction, e)
                reset()
            } else if (doubleAction != 'N' && e.eventTime - start.eventTime < ViewConfiguration.getLongPressTimeout()) {
                pending = Tap(start, MotionEvent.obtain(e))
                down = null
                v.postDelayed(single, ViewConfiguration.getDoubleTapTimeout().toLong())
            } else {
                tap(v, start, e)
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
