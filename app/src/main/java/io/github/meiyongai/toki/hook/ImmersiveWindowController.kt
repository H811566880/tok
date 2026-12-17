package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.Color
import android.graphics.Insets
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.WindowInsetsController
import android.view.WindowManager
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

@Suppress("DEPRECATION")
internal class ImmersiveWindowController(
    private val mainActivityClass: Class<out Activity>,
    private val policy: () -> Policy,
    private val navigation: (Window) -> Navigation? = { platformNavigation(it) },
    additionalActivityClasses: Set<Class<out Activity>> = emptySet()
) : AutoCloseable {
    data class Policy(val ready: Boolean, val immersive: Boolean, val hideNavigation: Boolean)
    interface Navigation {
        /** Verified REQUESTED visibility, never actual/transient visibility. */
        val visible: Boolean?
        var behavior: Int
        fun visibility(visible: Boolean)
    }
    private val bindings = WeakHashMap<Activity, Binding>()
    private val destroyed = WeakHashMap<Activity, Boolean>()
    private var closed = false
    private val allowed = additionalActivityClasses + mainActivityClass
    fun lifecycle(activity: Activity) {
        if (closed || activity.javaClass !in allowed || activity.isDestroyed || activity.isFinishing || destroyed.containsKey(activity)) return
        bindings.getOrPut(activity) { Binding(activity) }.sync(true)
    }
    fun destroy(activity: Activity) {
        if (activity.javaClass !in allowed) return
        destroyed[activity] = true
        bindings.remove(activity)?.dispose()
    }
    fun refresh() { if (!closed) bindings.values.toList().forEach { it.sync(false) } }
    override fun close() {
        if (closed) return
        closed = true
        bindings.values.toList().forEach { it.dispose() }
        bindings.clear(); destroyed.clear()
    }
    class Dispatch internal constructor(val insets: WindowInsets, private val finish: () -> Unit) : AutoCloseable {
        private var closed = false
        override fun close() { if (!closed) { closed = true; finish() } }
    }
    private fun root(view: View) = bindings.values.firstOrNull { it.root(view) }
    private fun bound(window: Window) = bindings.values.firstOrNull { it.window.get() === window }
    private fun controlled(controller: Any) = bindings.values.firstOrNull { it.window.get()?.insetsController === controller }
    fun dispatch(view: View, input: WindowInsets): Dispatch? = if (closed) null else root(view)?.dispatch(input)
    fun animation(view: View, animation: WindowInsetsAnimation, start: Boolean) {
        if (!closed && animation.typeMask and WindowInsets.Type.ime() != 0) root(view)?.animation(animation, start)
    }
    fun composeUi(view: View, value: Int): Int = if (closed) value else root(view)?.composeUi(value) ?: value
    fun windowWritten(window: Window, name: String, value: Any, mask: Int = -1) {
        bound(window)?.let { binding -> if (binding.externalWindow(name, value, mask)) binding.reassertWindow(name) }
    }
    fun decorFitsWritten(window: Window) { bound(window)?.externalFits() }
    fun behaviorWritten(controller: Any, value: Int) { controlled(controller)?.externalBehavior(value) }
    fun requested(controller: Any, types: Int, visible: Boolean) {
        val binding = controlled(controller) ?: return
        // Hosts often request the navigation bar again while rebuilding the feed UI.
        // Remember that request as the value to restore later, then keep the user's
        // immersive hide setting in force for the current window.
        if (binding.externalRequest(types, visible)) binding.sync(true)
    }
    /** Same-value host setters explicitly relinquish our lease too. */
    private class Value<T : Any>(private val wanted: T) {
        private var base: T? = null
        private var owned = false
        fun external(value: T) { base = value; owned = false }
        fun apply(current: T, write: (T) -> Unit) {
            if (owned && current != wanted) { base = current; owned = false }
            if (current != wanted) { base = current; owned = true; write(wanted) }
        }
        fun restore(current: T, write: (T) -> Unit) {
            if (owned && current == wanted) base?.let(write)
            base = null; owned = false
        }
    }
    private class Bits(private val mask: Int, private val wanted: Int) {
        private var base = 0
        private var owned = 0
        fun external(value: Int, written: Int = mask) {
            base = restoreBits(base, value, written and mask)
            owned = owned and written.inv()
        }
        fun apply(current: Int): Int {
            val lost = (current xor wanted) and owned
            external(current, lost)
            val changed = (current xor wanted) and mask
            base = restoreBits(base, current, changed)
            owned = owned or changed
            return restoreBits(current, wanted, mask)
        }
        fun restore(current: Int): Int {
            val stillOurs = owned and (current xor wanted).inv()
            val result = restoreBits(current, base, stillOurs)
            owned = 0; base = 0
            return result
        }
    }
    private class HideLease(var nativeVisible: Boolean, var nativeSticky: Boolean) {
        var applied = false
        var navigationOwned = false
        var suspended = false
    }
    private inner class Binding(owner: Activity) : View.OnAttachStateChangeListener {
        private val activity = WeakReference(owner)
        val window = WeakReference(owner.window)
        private val decor = WeakReference(owner.window.decorView)
        private val navColor = Value(Color.TRANSPARENT)
        private val divider = Value(Color.TRANSPARENT)
        private val navContrast = Value(false)
        private val statusColor = Value(Color.TRANSPARENT)
        private val statusContrast = Value(false)
        private val cutout = Value(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
        private val fitting = Value(false)
        private val behavior = Value(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE)
        private val windowFlags = Bits(WINDOW_MASK, WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        private val layoutFlags = Bits(LAYOUT_MASK, LAYOUT_MASK)
        private var active = false
        private var detached = false
        private var writing = 0
        private var depth = 0
        private var hide: HideLease? = null
        private var nav: Navigation? = null
        private var hostRequest: Boolean? = null
        private var statusRequest: Boolean? = null
        private var hostSticky = owner.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0
        private var hostUi = owner.window.decorView.systemUiVisibility
        private var hostFlags = owner.window.attributes.flags
        private var ime = false
        private var rawIme = false
        private var lastImmersiveDiagnostic = ""
        private var lastBottomTreeDiagnostic = ""
        private val animations = Collections.newSetFromMap(IdentityHashMap<WindowInsetsAnimation, Boolean>())
        init { decor.get()?.addOnAttachStateChangeListener(this) }
        private inline fun <T> write(block: () -> T): T {
            writing++
            try { return block() } finally { writing-- }
        }
        /** Window attrs may carry a stale copy of the shared controller behavior. */
        // Preserve host ownership too, even when our hide lease was relinquished.
        private inline fun preserveBehavior(w: Window, block: () -> Unit) {
            val target = if (Build.VERSION.SDK_INT >= 30) probe { w.insetsController } else null
            // Pending R controllers use -1 for an unspecified behavior; never write it back.
            val before = target?.let { probe { it.systemBarsBehavior } }?.takeIf { it >= 0 }
            try { block() } finally {
                if (target != null && before != null) {
                    val after = probe { target.systemBarsBehavior }?.takeIf { it >= 0 }
                    if (after != null && after != before) write {
                        probe { target.systemBarsBehavior = before }
                    }
                }
            }
        }
        fun root(view: View) = decor.get() === view && activity.get()?.javaClass?.let { activityClass -> allowed.contains(activityClass) } == true
        fun composeUi(value: Int): Int {
            if (writing != 0) return value
            val d = decor.get() ?: return value
            val changed = d.systemUiVisibility xor value
            hostUi = value
            hostSticky = value and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0
            layoutFlags.external(value)
            if (changed and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0) {
                hide?.let { it.nativeVisible = value and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0; it.navigationOwned = false }
            }
            return if (Build.VERSION.SDK_INT < 30 && hide?.applied == true && !ime &&
                value and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0) value or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY else value
        }
        fun externalWindow(name: String, value: Any, mask: Int): Boolean {
            if (writing != 0) return false
            when (name) {
                "setNavigationBarColor" -> navColor.external(value as Int)
                "setNavigationBarDividerColor" -> divider.external(value as Int)
                "setNavigationBarContrastEnforced" -> navContrast.external(value as Boolean)
                "setStatusBarColor" -> statusColor.external(value as Int)
                "setStatusBarContrastEnforced" -> statusContrast.external(value as Boolean)
                "setFlags" -> { windowFlags.external(value as Int, mask); hostFlags = restoreBits(hostFlags, value, mask) }
                "setAttributes" -> { val a = value as WindowManager.LayoutParams; windowFlags.external(a.flags); hostFlags = a.flags; cutout.external(a.layoutInDisplayCutoutMode) }
            }
            return name == "setNavigationBarColor" || name == "setNavigationBarContrastEnforced" ||
                name == "setNavigationBarDividerColor" || name == "setFlags" || name == "setAttributes"
        }
        fun externalFits() { if (writing == 0) window.get()?.let(::readFits)?.let(fitting::external) }
        fun reassertWindow(name: String) {
            val w = window.get() ?: return
            val p = policy()
            if (!active || closed || detached || !p.ready || !p.immersive) return
            when (name) {
                "setNavigationBarColor" -> write { navColor.apply(w.navigationBarColor) { w.navigationBarColor = it } }
                "setNavigationBarDividerColor" -> write { divider.apply(w.navigationBarDividerColor) { w.navigationBarDividerColor = it } }
                "setNavigationBarContrastEnforced" -> if (Build.VERSION.SDK_INT >= 29) write {
                    navContrast.apply(w.isNavigationBarContrastEnforced) { w.isNavigationBarContrastEnforced = it }
                }
                else -> sync(true)
            }
        }
        fun externalBehavior(value: Int) { if (writing == 0) behavior.external(value) }
        fun externalRequest(types: Int, visible: Boolean): Boolean {
            if (writing != 0) return false
            if (types and WindowInsets.Type.navigationBars() != 0) {
                hostRequest = visible
                hide?.let { it.nativeVisible = visible; it.navigationOwned = false }
            }
            if (types and WindowInsets.Type.statusBars() != 0) statusRequest = visible
            return types and WindowInsets.Type.navigationBars() != 0
        }
        fun animation(animation: WindowInsetsAnimation, start: Boolean) {
            val changed = if (start) animations.add(animation) else animations.remove(animation)
            if (!changed) return
            ime = animations.isNotEmpty() || rawIme
            sync(false); decor.get()?.requestApplyInsets()
        }
        fun sync(reassert: Boolean) {
            val a = activity.get() ?: return dispose()
            val w = window.get() ?: return dispose()
            val d = decor.get() ?: return dispose()
            val p = policy()
            if (closed || detached || a.isDestroyed || a.isFinishing || !p.ready || !p.immersive) { restore(); return }
            if (!active) {
                active = true; hostUi = d.systemUiVisibility; hostFlags = w.attributes.flags
                hostSticky = hostUi and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY != 0
                nav = navigation(w)
                if (Build.VERSION.SDK_INT >= 30) statusRequest = w.insetsController?.let { readRequested(it, false) }
                d.requestApplyInsets()
            }
            write {
                statusColor.apply(w.statusBarColor) { w.statusBarColor = it }
                if (Build.VERSION.SDK_INT >= 29) statusContrast.apply(w.isStatusBarContrastEnforced) { w.isStatusBarContrastEnforced = it }
                cutout.apply(w.attributes.layoutInDisplayCutoutMode) { mode ->
                    preserveBehavior(w) {
                        w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = mode }
                    }
                }
                navColor.apply(w.navigationBarColor) { w.navigationBarColor = it }
                divider.apply(w.navigationBarDividerColor) { w.navigationBarDividerColor = it }
                if (Build.VERSION.SDK_INT >= 29) navContrast.apply(w.isNavigationBarContrastEnforced) { w.isNavigationBarContrastEnforced = it }
                val flags = windowFlags.apply(w.attributes.flags)
                if (flags != w.attributes.flags) preserveBehavior(w) { w.setFlags(flags, WINDOW_MASK) }
                val ui = layoutFlags.apply(d.systemUiVisibility)
                if (ui != d.systemUiVisibility) d.systemUiVisibility = ui
                if (Build.VERSION.SDK_INT >= 30) readFits(w)?.let { current -> fitting.apply(current) { w.setDecorFitsSystemWindows(it) } }
            }
            if (!p.hideNavigation) { endHide(w, d); return }
            if (hide == null) {
                val requested = if (Build.VERSION.SDK_INT >= 30) {
                    nav = navigation(w)
                    nav?.visible ?: hostRequest
                } else d.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0
                if (requested == null) return
                hide = HideLease(requested, hostSticky)
            }
            val lease = hide ?: return
            if (ime) {
                if (!lease.suspended) { suspendHide(w, d, lease); lease.suspended = true }
            } else {
                lease.suspended = false
                if (!lease.applied || reassert) applyHide(w, d, lease)
            }
        }
        private fun statusHidden(w: Window, d: View): Boolean =
            hostFlags and WindowManager.LayoutParams.FLAG_FULLSCREEN != 0 ||
                d.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0 || statusRequest == false
        private fun applyHide(w: Window, d: View, lease: HideLease) {
            write {
                if (Build.VERSION.SDK_INT >= 30) {
                    val n = nav ?: return@write
                    behavior.apply(n.behavior) { n.behavior = it }
                    n.visibility(false)
                } else {
                    val wanted = d.systemUiVisibility or HIDE_MASK
                    if (wanted != d.systemUiVisibility) d.systemUiVisibility = wanted
                }
            }
            lease.applied = true; lease.navigationOwned = true
        }
        private fun restoreRequest(d: View, lease: HideLease) {
            if (!lease.navigationOwned) return
            if (Build.VERSION.SDK_INT >= 30) nav?.visibility(lease.nativeVisible)
            else {
                val bit = if (lease.nativeVisible) 0 else View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                d.systemUiVisibility = restoreBits(d.systemUiVisibility, bit, View.SYSTEM_UI_FLAG_HIDE_NAVIGATION)
            }
            lease.navigationOwned = false
        }
        private fun suspendHide(w: Window, d: View, lease: HideLease) {
            write {
                restoreRequest(d, lease)
                if (Build.VERSION.SDK_INT >= 30) nav?.let { n -> behavior.restore(n.behavior) { n.behavior = it } }
                else restoreSticky(w, d, lease)
            }
            lease.applied = false
        }
        private fun restoreSticky(w: Window, d: View, lease: HideLease) {
            val sticky = hostSticky || statusHidden(w, d)
            val ui = if (sticky) d.systemUiVisibility or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                else d.systemUiVisibility and View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv()
            if (ui != d.systemUiVisibility) d.systemUiVisibility = ui
        }
        private fun endHide(w: Window, d: View) {
            val lease = hide ?: return
            if (!lease.suspended) suspendHide(w, d, lease)
            hide = null
        }
        fun dispatch(input: WindowInsets): Dispatch? {
            if (depth != 0) return null
            depth++
            try {
                rawIme = imeActive(input); ime = rawIme || animations.isNotEmpty()
                sync(false)
                diagnoseImmersiveInsets(input)
                val output = if (active && !ime) navigationBottom(input) else input
                return Dispatch(output) { depth-- }
            } catch (error: Throwable) { depth--; throw error }
        }
        /** Record only changed geometry/window state; never inspect feed text or user content. */
        private fun diagnoseImmersiveInsets(input: WindowInsets) {
            if (!active || !policy().immersive) return
            val a = activity.get() ?: return
            val w = window.get() ?: return
            val d = decor.get() ?: return
            val location = IntArray(2)
            d.getLocationOnScreen(location)
            val contractBottom = ImmersiveFullScreenHook.diagnosticBottomIdentity()
            val navBottom = if (Build.VERSION.SDK_INT >= 30)
                input.getInsets(WindowInsets.Type.navigationBars()).bottom else input.systemWindowInsetBottom
            val navMaxBottom = if (Build.VERSION.SDK_INT >= 30)
                input.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom else input.stableInsetBottom
            val gestureBottom = if (Build.VERSION.SDK_INT >= 29) input.systemGestureInsets.bottom else -1
            val mandatoryBottom = if (Build.VERSION.SDK_INT >= 29) input.mandatorySystemGestureInsets.bottom else -1
            val tappableBottom = if (Build.VERSION.SDK_INT >= 29) input.tappableElementInsets.bottom else -1
            val navVisible = if (Build.VERSION.SDK_INT >= 30) input.isVisible(WindowInsets.Type.navigationBars()) else null
            val imeVisible = Build.VERSION.SDK_INT >= 30 && input.isVisible(WindowInsets.Type.ime())
            val signature = listOf(a.javaClass.name, location.contentToString(), "${d.width}x${d.height}",
                navBottom, navMaxBottom, gestureBottom, mandatoryBottom, tappableBottom, navVisible, imeVisible,
                ime, w.navigationBarColor, d.systemUiVisibility, Build.VERSION.SDK_INT, contractBottom).joinToString("|")
            if (signature != lastImmersiveDiagnostic) {
                lastImmersiveDiagnostic = signature
                HookRuntime.diagnosticEvent("ImmersiveFullScreenHook", "immersive-window-state activity=${a.javaClass.name} " +
                    "decor=${d.width}x${d.height}@${location.contentToString()} nav=$navBottom/$navMaxBottom " +
                    "gestures=$gestureBottom mandatory=$mandatoryBottom tappable=$tappableBottom " +
                    "navVisible=$navVisible imeVisible=$imeVisible ime=$ime " +
                    "navColor=${w.navigationBarColor} ui=0x${d.systemUiVisibility.toString(16)} api=${Build.VERSION.SDK_INT} " +
                    "bottomContract=$contractBottom")
            }
            val nodes = ArrayList<String>(48)
            val screenBottom = location[1] + d.height
            collectBottomViews(d, location[1] + d.height * 2 / 3, screenBottom, nodes)
            val tree = nodes.joinToString(";")
            val correlatedTree = if (tree.isNotEmpty()) {
                tree.replace("@${contractBottom},", "@${contractBottom}[bottom-contract],")
            } else tree
            if (correlatedTree.isNotEmpty() && correlatedTree != lastBottomTreeDiagnostic) {
                lastBottomTreeDiagnostic = correlatedTree
                HookRuntime.diagnosticEvent("ImmersiveFullScreenHook", "immersive-bottom-views activity=${a.javaClass.name} count=${nodes.size} nodes=$correlatedTree")
            }
        }
        /** Read only class, geometry and background metadata for the lower third; cap work and output. */
        private fun collectBottomViews(view: View, threshold: Int, screenBottom: Int, output: MutableList<String>) {
            if (output.size >= 48 || !view.isShown || view.height <= 0 || view.width <= 0) return
            val position = IntArray(2)
            view.getLocationOnScreen(position)
            val bottom = position[1] + view.height
            if (bottom <= threshold) return
            val background = view.background
            val color = (background as? ColorDrawable)?.color?.let { "#%08X".format(it) } ?: "-"
            val drawableAlpha = background?.alpha ?: -1
            val drawableFilter = background?.colorFilter?.javaClass?.simpleName ?: "none"
            val record = "${view.javaClass.name}@${System.identityHashCode(view)},${position[0]},${position[1]},${view.width},${view.height},vis=${view.visibility},shown=${view.isShown},alpha=${"%.2f".format(view.alpha)},ta=${"%.2f".format(transitionAlpha(view))},z=${"%.1f".format(view.z)},attached=${view.isAttachedToWindow},bg=${background?.javaClass?.simpleName ?: "none"}:$color:bgAlpha=$drawableAlpha:bgFilter=$drawableFilter"
            output.add(record)
            if (view is ViewGroup) {
                // Visit in-window lower children first; host child order can put offscreen feed cells ahead of the composer.
                val firstChild = (view.childCount - 128).coerceAtLeast(0)
                val children = (firstChild until view.childCount).map { index ->
                    val child = view.getChildAt(index)
                    val childPosition = IntArray(2)
                    child.getLocationOnScreen(childPosition)
                    Triple(child, childPosition[1], childPosition[1] + child.height)
                }.filter { (_, top, bottom) -> top < screenBottom && bottom > threshold }
                    .sortedByDescending { (_, top, _) -> top }
                for ((child, _, _) in children) {
                    collectBottomViews(child, threshold, screenBottom, output)
                    if (output.size >= 48) break
                }
            }
        }
        private fun transitionAlpha(view: View): Float = runCatching {
            (View::class.java.getMethod("getTransitionAlpha").invoke(view) as Number).toFloat()
        }.getOrDefault(view.alpha)
        fun restore() {
            if (!active) return
            val w = window.get(); val d = decor.get()
            if (w != null && d != null) write {
                try {
                    statusColor.restore(w.statusBarColor) { w.statusBarColor = it }
                    if (Build.VERSION.SDK_INT >= 29) statusContrast.restore(w.isStatusBarContrastEnforced) { w.isStatusBarContrastEnforced = it }
                    cutout.restore(w.attributes.layoutInDisplayCutoutMode) { mode ->
                        preserveBehavior(w) { w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = mode } }
                    }
                    navColor.restore(w.navigationBarColor) { w.navigationBarColor = it }
                    divider.restore(w.navigationBarDividerColor) { w.navigationBarDividerColor = it }
                    if (Build.VERSION.SDK_INT >= 29) navContrast.restore(w.isNavigationBarContrastEnforced) { w.isNavigationBarContrastEnforced = it }
                    val flags = windowFlags.restore(w.attributes.flags)
                    if (flags != w.attributes.flags) preserveBehavior(w) { w.setFlags(flags, WINDOW_MASK) }
                    val ui = layoutFlags.restore(d.systemUiVisibility)
                    if (ui != d.systemUiVisibility) d.systemUiVisibility = ui
                    if (Build.VERSION.SDK_INT >= 30) readFits(w)?.let { current -> fitting.restore(current) { w.setDecorFitsSystemWindows(it) } }
                } finally {
                    endHide(w, d)
                }
                d.requestApplyInsets()
            }
            active = false; hide = null; nav = null; hostRequest = null; statusRequest = null
        }
        fun dispose() { restore(); decor.get()?.removeOnAttachStateChangeListener(this); animations.clear() }
        override fun onViewAttachedToWindow(v: View) { detached = false; sync(true) }
        override fun onViewDetachedFromWindow(v: View) { detached = true; restore(); animations.clear(); ime = false; rawIme = false }
    }
    companion object {
        private const val WINDOW_MASK = WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
        private const val LAYOUT_MASK = View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        private const val HIDE_MASK = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        private fun restoreBits(current: Int, base: Int, mask: Int) = (current and mask.inv()) or (base and mask)
        private fun <T> probe(block: () -> T): T? = try { block() } catch (_: Exception) { null } catch (_: LinkageError) { null }
        private fun readFits(window: Window): Boolean? {
            var type: Class<*>? = window.javaClass
            while (type != null) {
                val at = type
                val field = probe { at.getDeclaredField("mDecorFitsSystemWindows") }
                if (field != null) return probe { check(field.type == Boolean::class.javaPrimitiveType); field.isAccessible = true; field.getBoolean(window) }
                type = at.superclass
            }
            return null
        }
        internal fun readRequested(controller: Any, navigation: Boolean = true): Boolean? = probe {
            if (Build.VERSION.SDK_INT >= 34) {
                val method = controller.javaClass.getMethod("getRequestedVisibleTypes")
                check(method.returnType == Int::class.javaPrimitiveType)
                method.isAccessible = true
                val mask = if (navigation) WindowInsets.Type.navigationBars() else WindowInsets.Type.statusBars()
                (method.invoke(controller) as Int) and mask != 0
            } else {
                check(Build.VERSION.SDK_INT in 30..33)
                // R-S-T isRequestedVisible takes an internal source index, NOT public Type bits.
                // The platform contract is status=0/navigation=1 on these bounded API levels.
                // No reflective read of blocked InsetsState constants is needed for this value.
                val type = if (navigation) 1 else 0
                val method = controller.javaClass.getMethod("isRequestedVisible", Int::class.javaPrimitiveType)
                check(method.returnType == Boolean::class.javaPrimitiveType)
                method.isAccessible = true
                method.invoke(controller, type) as Boolean
            }
        }
        private fun platformNavigation(w: Window): Navigation? {
            if (Build.VERSION.SDK_INT < 30 || w.insetsController == null) return null
            val target = WeakReference(w)
            return object : Navigation {
                override val visible: Boolean? get() = target.get()?.insetsController?.let { readRequested(it) }
                override var behavior: Int
                    get() = target.get()?.insetsController?.systemBarsBehavior ?: 0
                    set(value) { target.get()?.insetsController?.systemBarsBehavior = value }
                override fun visibility(visible: Boolean) {
                    val controller = target.get()?.insetsController ?: return
                    if (visible) controller.show(WindowInsets.Type.navigationBars()) else controller.hide(WindowInsets.Type.navigationBars())
                }
            }
        }
        private fun copyCompat(input: WindowInsets, output: WindowInsets): Boolean = probe {
            check(input !== output)
            for (name in listOf("mTypeInsetsMap", "mTypeMaxInsetsMap", "mTypeVisibilityMap")) {
                val field = WindowInsets::class.java.getDeclaredField(name).apply { isAccessible = true }
                check(field.get(input) !== field.get(output))
            }
            // Early R (6757853) used singular Inset; released R+ use Insets.
            for ((names, type) in listOf(
                listOf("mCompatInsetsTypes", "mCompatInsetTypes") to Int::class.javaPrimitiveType,
                listOf("mCompatIgnoreVisibility") to Boolean::class.javaPrimitiveType
            )) {
                val fields = names.mapNotNull { name ->
                    try { WindowInsets::class.java.getDeclaredField(name) }
                    catch (_: NoSuchFieldException) { null }
                }
                check(fields.size == 1)
                val field = fields.single()
                check(field.type == type && !java.lang.reflect.Modifier.isStatic(field.modifiers))
                field.isAccessible = true
                val value = field.get(input)
                field.set(output, value)
                check(field.get(output) == value && field.get(input) == value)
            }
            true
        } == true
        private fun imeActive(input: WindowInsets): Boolean =
            (Build.VERSION.SDK_INT >= 30 && (input.isVisible(WindowInsets.Type.ime()) ||
                input.getInsets(WindowInsets.Type.ime()).bottom > 0)) || input.systemWindowInsetBottom > input.stableInsetBottom
        /** Only the bottom navigation reservation, never top/cutout/IME/gesture payloads. */
        internal fun navigationBottom(input: WindowInsets): WindowInsets = probe { adjustedBottom(input) } ?: input
        private fun adjustedBottom(input: WindowInsets): WindowInsets {
            if (imeActive(input) || (input.displayCutout?.safeInsetBottom ?: 0) > 0) return input
            val output: WindowInsets
            if (Build.VERSION.SDK_INT >= 30) {
                val nav = WindowInsets.Type.navigationBars()
                val current = input.getInsets(nav); val maximum = input.getInsetsIgnoringVisibility(nav)
                if (current.bottom == 0 && maximum.bottom == 0) return input
                output = WindowInsets.Builder(input)
                    .setInsets(nav, Insets.of(current.left, current.top, current.right, 0))
                    .setInsetsIgnoringVisibility(nav, Insets.of(maximum.left, maximum.top, maximum.right, 0)).build()
                if (!copyCompat(input, output)) return input
                val protected = listOf(WindowInsets.Type.statusBars(), WindowInsets.Type.captionBar(),
                    WindowInsets.Type.ime(), WindowInsets.Type.displayCutout(), WindowInsets.Type.systemGestures(),
                    WindowInsets.Type.mandatorySystemGestures(), WindowInsets.Type.tappableElement())
                if (protected.any { input.getInsets(it) != output.getInsets(it) || input.isVisible(it) != output.isVisible(it) ||
                    (it != WindowInsets.Type.ime() && input.getInsetsIgnoringVisibility(it) != output.getInsetsIgnoringVisibility(it)) }) return input
                if (input.isVisible(nav) != output.isVisible(nav)) return input
            } else {
                if (input.systemWindowInsetBottom <= 0 || input.stableInsetBottom <= 0 ||
                    input.systemWindowInsetBottom != input.stableInsetBottom) return input
                output = if (Build.VERSION.SDK_INT >= 29) WindowInsets.Builder(input)
                    .setSystemWindowInsets(Insets.of(input.systemWindowInsetLeft, input.systemWindowInsetTop, input.systemWindowInsetRight, 0))
                    .setStableInsets(Insets.of(input.stableInsetLeft, input.stableInsetTop, input.stableInsetRight, 0)).build()
                else input.replaceSystemWindowInsets(input.systemWindowInsetLeft, input.systemWindowInsetTop, input.systemWindowInsetRight, 0)
            }
            if (input.systemWindowInsetTop != output.systemWindowInsetTop || input.systemWindowInsetLeft != output.systemWindowInsetLeft ||
                input.systemWindowInsetRight != output.systemWindowInsetRight || input.stableInsetTop != output.stableInsetTop ||
                input.stableInsetLeft != output.stableInsetLeft || input.stableInsetRight != output.stableInsetRight ||
                input.displayCutout != output.displayCutout || input.isRound != output.isRound) return input
            if (Build.VERSION.SDK_INT >= 29 && (input.systemGestureInsets != output.systemGestureInsets ||
                input.mandatorySystemGestureInsets != output.mandatorySystemGestureInsets || input.tappableElementInsets != output.tappableElementInsets)) return input
            return output
        }
    }
}
