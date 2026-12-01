package io.github.meiyongai.toki.provider

import android.content.*
import android.os.*
import androidx.core.content.ContextCompat
import io.github.meiyongai.toki.hook.streak.StreakPresetRepository
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.UUID
import java.util.concurrent.*
import java.util.concurrent.atomic.*
import kotlin.coroutines.resume

/** Selection-only signed IPC. No payload is accepted, no host is launched, no mutation retried. */
object StreakSettingsBridge {
    internal const val ACTION = "io.github.meiyongai.toki.REQUEST_STREAK_SETTINGS"
    internal const val HOST = "com.zhiliaoapp.musically"
    private const val MAX_FAVORITES = 40
    private val main = Handler(Looper.getMainLooper())
    data class Favorite(val id: String, val label: String)
    data class Result(val code: String, val token: String? = null, val selectedId: String? = null,
        val selectedLabel: String? = null, val favorites: List<Favorite> = emptyList())
    internal interface Backend : AutoCloseable {
        fun query(): StreakPresetRepository.View
        fun select(id: String, owner: String, active: () -> Boolean): String
        fun clear(owner: String, active: () -> Boolean): String
    }
    @JvmStatic fun registerHost(context: Context, loader: ClassLoader, onSelectionChanged: () -> Unit): AutoCloseable {
        val repository = StreakPresetRepository(context.applicationContext ?: context, loader)
        return register(context, object : Backend {
            override fun query() = repository.query()
            override fun select(id: String, owner: String, active: () -> Boolean) = repository.select(id, owner, active)
            override fun clear(owner: String, active: () -> Boolean) = repository.clear(owner, active)
            override fun close() = repository.close()
        }, onSelectionChanged)
    }
    internal fun register(context: Context, backend: Backend, changed: () -> Unit): AutoCloseable {
        val app = context.applicationContext ?: context
        require(app.packageName == HOST)
        val live = AtomicBoolean(true)
        val executor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, SynchronousQueue(),
            ThreadFactory { r -> Thread(r, "toki-streak-settings-host").apply { isDaemon = true } })
        val token = AtomicReference<Pair<String, String>?>(null)
        val configEpoch = AtomicLong()
        val subscription = ConfigClient.addStateListener { configEpoch.incrementAndGet(); token.set(null) }
        val pendingReply = AtomicReference<((String) -> Unit)?>(null)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!isOrderedBroadcast || intent.action != ACTION || !live.get()) return
                val extras: Bundle
                val command: String?
                try {
                    extras = intent.extras ?: Bundle()
                    command = extras.get("command") as? String
                    for (key in listOf("token", "id"))
                        if (extras.containsKey(key) && extras.get(key) !is String) throw IllegalArgumentException()
                } catch (_: Exception) {
                    setResultExtras(Bundle().apply { putString("code", "invalid_request") }); return
                }
                val keys = when (command) {
                    "query" -> setOf("command")
                    "select" -> setOf("command", "token", "id")
                    "clear" -> setOf("command", "token")
                    else -> emptySet()
                }
                if (keys.isEmpty() || extras.keySet() != keys) {
                    setResultExtras(Bundle().apply { putString("code", "invalid_request") }); return
                }
                val pending = goAsync()
                val done = AtomicBoolean()
                val deadline = SystemClock.uptimeMillis() + 3500
                val epoch = configEpoch.get()
                fun active() = live.get() && !done.get() && SystemClock.uptimeMillis() < deadline && configEpoch.get() == epoch
                lateinit var timeout: Runnable
                fun finish(reply: Bundle) {
                    if (!done.compareAndSet(false, true)) return
                    main.removeCallbacks(timeout)
                    try { pending.setResultExtras(reply) } finally { pending.finish() }
                }
                val abort: (String) -> Unit = { code -> finish(Bundle().apply { putString("code", code) }) }
                timeout = Runnable { token.set(null); abort(if (command == "query") "timeout" else "selection_unknown") }
                main.postDelayed(timeout, 3500)
                try { executor.execute {
                    pendingReply.set(abort)
                    try {
                        val reply = Bundle()
                        if (!active()) { abort("unavailable"); return@execute }
                        if (command == "query") {
                            token.set(null)
                            val view = backend.query()
                            if (!active()) { abort("account_changed"); return@execute }
                            reply.putString("code", view.code)
                            if (view.code == "ok" && view.owner != null) {
                                val fresh = UUID.randomUUID().toString()
                                token.set(fresh to view.owner); reply.putString("token", fresh)
                            }
                            reply.putString("selected_id", view.selectedId?.take(1024))
                            reply.putString("selected_label", view.selectedLabel?.take(120))
                            val favorites = view.favorites.take(MAX_FAVORITES)
                            reply.putStringArrayList("favorite_ids", ArrayList(favorites.map { it.id.take(1024) }))
                            reply.putStringArrayList("favorite_labels", ArrayList(favorites.map { it.label.take(120) }))
                        } else {
                            val saved = token.getAndSet(null)
                            val supplied = extras.getString("token")
                            val id = extras.getString("id")
                            val code = if (saved == null || supplied != saved.first || supplied?.length != 36 ||
                                (command == "select" && (id == null || id.length !in 1..1024))) "invalid_request"
                            else if (!ConfigClient.isReady) "config_unavailable"
                            else if (!ConfigClient.snapshot().boolean("streak_enabled")) "feature_off"
                            else if (!active()) "account_changed"
                            else if (command == "select") backend.select(id!!, saved.second, ::active)
                            else backend.clear(saved.second, ::active)
                            reply.putString("code", code)
                            if (code == "ok" && active()) main.post { if (live.get()) changed() }
                        }
                        if (active()) finish(reply)
                    } catch (_: Exception) { abort(if (command == "query") "unavailable" else "selection_unknown") }
                    finally {
                        pendingReply.compareAndSet(abort, null)
                        if (!live.get()) backend.close()
                    }
                } } catch (_: RejectedExecutionException) { abort("busy") }
            }
        }
        try {
            ContextCompat.registerReceiver(app, receiver, IntentFilter(ACTION), HookDiagnostics.PERMISSION, null,
                ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) { subscription.close(); executor.shutdown(); backend.close(); throw e }
        return AutoCloseable {
            if (live.compareAndSet(true, false)) {
                token.set(null); subscription.close()
                try { app.unregisterReceiver(receiver) } catch (_: Exception) { }
                pendingReply.getAndSet(null)?.invoke("selection_unknown")
                executor.shutdownNow()
                backend.close()
            }
        }
    }
    internal interface Client {
        suspend fun query(context: Context): Result
        suspend fun select(context: Context, token: String, id: String): Result
        suspend fun clear(context: Context, token: String): Result
    }
    internal val client: Client = object : Client {
        override suspend fun query(context: Context) = StreakSettingsBridge.query(context)
        override suspend fun select(context: Context, token: String, id: String) = StreakSettingsBridge.select(context, token, id)
        override suspend fun clear(context: Context, token: String) = StreakSettingsBridge.clear(context, token)
    }
    suspend fun query(context: Context): Result = request(context, "query", null, null)
    suspend fun select(context: Context, token: String, id: String): Result = request(context, "select", token, id)
    suspend fun clear(context: Context, token: String): Result = request(context, "clear", token, null)
    private suspend fun request(context: Context, command: String, token: String?, id: String?): Result =
        suspendCancellableCoroutine { continuation ->
            val completed = AtomicBoolean()
            val timeout = Runnable {
                if (completed.compareAndSet(false, true) && continuation.isActive)
                    continuation.resume(Result(if (command == "query") "timeout" else "selection_unknown"))
            }
            main.postDelayed(timeout, 4500)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (!completed.compareAndSet(false, true)) return
                    main.removeCallbacks(timeout)
                    if (!continuation.isActive) return
                    try {
                        val b = getResultExtras(false) ?: Bundle()
                        require(b.keySet().all { key -> when (key) {
                            "favorite_ids", "favorite_labels" -> (b.get(key) as? ArrayList<*>)?.all { it is String } == true
                            else -> b.get(key) == null || b.get(key) is String
                        } })
                        val code = b.getString("code")?.take(32) ?: "host_not_running"
                        val ids = b.getStringArrayList("favorite_ids") ?: arrayListOf()
                        val labels = b.getStringArrayList("favorite_labels") ?: arrayListOf()
                        val favorites = if (ids.size == labels.size && ids.size <= MAX_FAVORITES)
                            ids.indices.map { Favorite(ids[it].take(1024), labels[it].take(120)) } else emptyList()
                        continuation.resume(Result(code, b.getString("token")?.take(36), b.getString("selected_id")?.take(1024),
                            b.getString("selected_label")?.take(120), favorites))
                    } catch (_: Exception) { if (continuation.isActive) continuation.resume(Result("unavailable")) }
                }
            }
            // Cancellation stops observation, NOT a dispatched mutation. The next screen must query.
            continuation.invokeOnCancellation { completed.set(true); main.removeCallbacks(timeout) }
            try {
                val extras = Bundle().apply {
                    putString("command", command); token?.let { putString("token", it) }; id?.let { putString("id", it) }
                }
                // Permission belongs on registerReceiver: the original TikTok UID does not hold our signature permission.
                context.sendOrderedBroadcast(Intent(ACTION).setPackage(HOST).addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY or Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtras(extras), null, receiver, main, 0, null, null)
            } catch (_: Exception) {
                main.removeCallbacks(timeout)
                if (completed.compareAndSet(false, true) && continuation.isActive)
                    continuation.resume(Result(if (command == "query") "host_not_running" else "selection_unknown"))
            }
        }
}
