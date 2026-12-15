package io.github.meiyongai.toki.hook

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import io.github.libxposed.api.XposedModule
import java.util.WeakHashMap

internal class CompletionGate {
    private var pending: Any? = null

    fun schedule(item: Any, post: (Runnable) -> Unit, advance: () -> Unit) {
        if (pending === item) return
        pending = item
        post(Runnable {
            if (pending === item) {
                pending = null
                advance()
            }
        })
    }

    fun clear() { pending = null }
}

internal class LiveDwell {
    val completions = CompletionGate()
    private var item: Any? = null
    private var since = 0L
    fun due(current: Any?, now: Long): Boolean {
        if (item !== current) {
            item = current
            since = now
        }
        if (current == null || now - since < 10_000L) return false
        since = now
        return true
    }
}

/** Following and Friends can run without an assembled AutoScrollComponent. */
internal class SocialScroll(loader: ClassLoader, abi: AutoScrollAbi, private val allowed: (Any) -> Boolean) {
    private val panel = loader.loadClass("com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel")
    private val cell = loader.loadClass("com.ss.android.ugc.aweme.feed.adapter.VideoViewCell")
    private val fragment = panel.getMethod("getFragment")
    private val cellFragment = cell.getMethod("getFragment")
    private val event = panel.getMethod("getEventType")
    private val pager = panel.getDeclaredMethod(abi.pager).apply {
        check(returnType.name == "com.ss.android.ugc.aweme.common.widget.VerticalViewPager")
        isAccessible = true
    }
    private val position = pager.returnType.getMethod("getCurrentItem")
    private val scrolling = pager.returnType.getMethod("getScrollState")
    private val select = pager.returnType.getMethod("setCurrentItemWithDefaultVelocity", Int::class.javaPrimitiveType)
    private val current = panel.getDeclaredMethod(abi.current).apply {
        check(returnType.name == "com.ss.android.ugc.aweme.feed.model.Aweme")
        isAccessible = true
    }
    private val aid = current.returnType.getMethod("getAid")
    private val type = current.returnType.getMethod("getAwemeType")
    private val replay = current.returnType.getMethod("isLiveReplay")
    private val main = Handler(Looper.getMainLooper())
    private val resumed = WeakHashMap<Any, LiveDwell>()
    private var enabled = false
    private val bounds = Rect()

    private data class Card(val view: View, val index: Int, val item: Any)

    private fun card(source: Any): Card? {
        if (!enabled || source !in resumed) return null
        val view = pager.invoke(source) as? View ?: return null
        if (!view.hasWindowFocus() || !view.isShown || scrolling.invoke(view) != 0 ||
            !view.getGlobalVisibleRect(bounds) || bounds.width() <= view.width / 2 ||
            bounds.height() <= view.height / 2) return null
        val owner = fragment.invoke(source) ?: return null
        if (!allowed(owner)) return null
        return Card(view, position.invoke(view) as Int, current.invoke(source) ?: return null)
    }

    private fun guarded(action: () -> Unit) {
        try { action() } catch (e: Exception) {
            HookRuntime.failure("AutoScrollHook", e, "关注或好友页翻页失败")
        }
    }

    private fun advance(card: Card) {
        select.invoke(card.view, card.index + 1)
    }

    private fun completed(holder: Any, id: String) {
        val owner = cellFragment.invoke(holder) ?: return
        val source = resumed.keys.firstOrNull { fragment.invoke(it) === owner } ?: return
        val before = card(source) ?: return
        if (aid.invoke(before.item) != id || type.invoke(before.item) == 101) return
        // Run after native completion dispatch, before a fixed delay can expose the replay.
        val session = resumed[source] ?: return
        session.completions.schedule(before.item, { main.post(it) }) { guarded {
            if (resumed[source] !== session) return@guarded
            val after = card(source) ?: return@guarded
            if (after.view === before.view && after.index == before.index && after.item === before.item &&
                aid.invoke(after.item) == id) {
                advance(after)
                HookRuntime.count("AutoScrollHook", "社交页播完翻页请求")
            }
        } }
    }

    private val observeLive = object : Runnable {
        override fun run() {
            if (!enabled) return
            var following = false
            for ((source, dwell) in resumed.entries.toList()) guarded {
                if (event.invoke(source) != "homepage_follow") return@guarded
                following = true
                val active = card(source)
                val live = active?.item?.takeIf { type.invoke(it) == 101 && replay.invoke(it) != true }
                if (dwell.due(live, SystemClock.uptimeMillis()) && active != null) advance(active)
            }
            if (following && enabled) main.postDelayed(this, 500L)
        }
    }

    private fun refresh() {
        main.removeCallbacks(observeLive)
        if (enabled) main.post(observeLive)
    }

    fun install(module: XposedModule) {
        HookRuntime.onDispose("AutoScrollHook") {
            enabled = false
            main.removeCallbacksAndMessages(null)
            resumed.clear()
        }
        HookRuntime.subscribe("AutoScrollHook") { snapshot ->
            enabled = snapshot?.boolean(AutoScrollHook.KEY_AUTO_SCROLL_UNLOCK) == true
            if (!enabled) {
                main.removeCallbacksAndMessages(null)
                resumed.values.forEach { it.completions.clear(); it.due(null, 0L) }
            }
            refresh()
        }
        module.trackHook("AutoScrollHook", panel.getDeclaredMethod("onResume")).intercept { chain ->
            val result = chain.proceed()
            val source = checkNotNull(chain.thisObject)
            guarded {
                if (event.invoke(source) in listOf("homepage_follow", "homepage_friends")) {
                    resumed[source] = LiveDwell()
                    refresh()
                }
            }
            result
        }
        for (name in listOf("onPause", "onDestroyView")) {
            module.trackHook("AutoScrollHook", panel.getDeclaredMethod(name)).intercept { chain ->
                resumed.remove(chain.thisObject)
                chain.proceed()
            }
        }
        module.trackHook("AutoScrollHook", cell.getDeclaredMethod("onPlayCompleted", String::class.java)).intercept { chain ->
            val holder = checkNotNull(chain.thisObject)
            val id = chain.args[0] as? String
            if (enabled && !id.isNullOrEmpty() && Looper.myLooper() == Looper.getMainLooper()) {
                guarded { completed(holder, id) }
            }
            chain.proceed()
        }
    }
}
