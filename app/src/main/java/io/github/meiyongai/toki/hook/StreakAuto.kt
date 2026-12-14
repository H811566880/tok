package io.github.meiyongai.toki.hook

import android.app.AlertDialog
import android.app.Application
import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.Toast
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigSchema
import java.time.LocalTime
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import io.github.meiyongai.toki.provider.StreakBridgeProvider

internal object StreakAuto {
    @Volatile private var active: Session? = null
    fun attach(app: Application) {
        if (active != null) return
        val session = Session(app)
        active = session
        HookRuntime.onDispose("StreakStickerHook") {
            active = null
            session.worker.shutdownNow()
        }
        session.worker.scheduleWithFixedDelay({ runCatching { session.tick() } }, 15, 60, TimeUnit.SECONDS)
    }

    fun settings(anchor: View): Boolean {
        val session = active ?: return false
        session.configure(anchor)
        return true
    }

    private class Session(val app: Application) {
        val worker = Executors.newSingleThreadScheduledExecutor()
        private val host by lazy { StreakHost4823(app, app.classLoader) }
        private val prefs by lazy { app.getSharedPreferences("toki_auto_streak_v1", Context.MODE_PRIVATE) }
        private fun enabled() = active === this && ConfigClient.isReady && ConfigClient.getBoolean(ConfigSchema.STREAK_STICKER)
        private fun selected(uid: String) = prefs.getStringSet("peers:$uid", emptySet()).orEmpty().toSet()
        private fun time(uid: String) = LocalTime.ofSecondOfDay(prefs.getInt("minute:$uid", 540) * 60L)

        fun tick() {
            if (!enabled()) return
            val uid = host.account()?.takeIf { it.isNotBlank() } ?: return
            val request = bridge("consume_sync_request")
            if (request?.getBoolean("requested") == true) {
                val friends = host.friends(uid)
                val rows = JSONArray()
                friends.forEach { (id, name) -> rows.put(JSONObject().put("id", id).put("name", name)) }
                bridge("publish_friends", Bundle().apply { putString("account", uid); putString("friends", rows.toString()) })
            }
            val state = bridge("read_state")
            val moduleConfigured = state?.getString("account") == uid
            val at = if (moduleConfigured) {
                val minute = state?.getInt("minute", 540) ?: 540
                if (minute !in 0..1439) return
                LocalTime.ofSecondOfDay(minute * 60L)
            } else {
                if (!prefs.contains("configured")) return
                time(uid)
            }
            if (LocalTime.now().isBefore(at)) return
            val gate = StreakDailyGate(app, at)
            val moduleSelected = if (moduleConfigured) {
                runCatching { JSONArray(state?.getString("selected") ?: "[]") }.getOrNull()
                    ?.let { array -> (0 until array.length()).map { array.optString(it) } }?.toSet().orEmpty()
            } else emptySet()
            val selectedPeers = if (moduleConfigured) moduleSelected else selected(uid)
            val pending = selectedPeers.filterNot { gate.hasClaim(uid, it) }
            if (pending.isEmpty()) return
            val friends = host.friends(uid)
            val pool by lazy { host.favorites(uid).values.toList() }
            for (peer in pending) {
                if (peer !in friends || peer == uid) continue
                if (!enabled() || host.account() != uid) return
                val sticker = streakChoice({ pool }, { host.defaultSticker(uid) }) ?: continue
                val stillSelected = if (moduleConfigured) peer in (runCatching {
                    val current = bridge("read_state")
                    val arr = JSONArray(current?.getString("selected") ?: "[]")
                    (0 until arr.length()).map { arr.optString(it) }.toSet()
                }.getOrDefault(emptySet())) else peer in selected(uid)
                if (!enabled() || uid != host.account() || !stillSelected) return
                runCatching { host.send(uid, peer, sticker) { enabled() && gate.tryAcquire(uid, peer) } }
            }
        }

        private fun bridge(method: String, extras: Bundle? = null): Bundle? = runCatching {
            app.contentResolver.call(StreakBridgeProvider.AUTHORITY, method, null, extras)?.takeIf { it.getBoolean("ok") }
        }.getOrNull()

        fun configure(view: View) {
            val context = view.context
            fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            toast("正在读取好友…")
            worker.execute {
                val uid = runCatching { host.account() }.getOrNull()
                if (uid.isNullOrBlank()) {
                    view.post { toast("暂时无法确认当前账号，请稍后重试") }
                    return@execute
                }
                val friends = runCatching { host.friends(uid) }.getOrDefault(emptyMap())
                val ids = friends.keys.sortedBy { friends[it] }
                val chosen = selected(uid).intersect(ids.toSet()).toMutableSet()
                val current = time(uid)
                view.post {
                    if (!view.isAttachedToWindow || !view.hasWindowFocus() || active !== this) return@post
                    fun save(peers: Set<String>, minute: Int) {
                        worker.execute {
                            val ok = runCatching {
                                enabled() && host.account() == uid && prefs.edit().putBoolean("configured", true)
                                    .putStringSet("peers:$uid", peers).putInt("minute:$uid", minute).commit()
                            }.getOrDefault(false)
                            view.post { toast(when {
                                !ok -> "未保存，请检查当前账号"
                                peers.isEmpty() -> "已关闭当前账号自动续火"
                                else -> "已为 ${peers.size} 位好友开启自动续火"
                            }) }
                        }
                    }
                    val builder = AlertDialog.Builder(context).setTitle("每日续火 · $current")
                        .setNeutralButton("关闭自动续火") { _, _ -> save(emptySet(), current.toSecondOfDay() / 60) }
                        .setNegativeButton("取消", null)
                    if (ids.isEmpty()) builder.setMessage("暂无可选好友，请打开私信列表后重试。")
                    else builder.setMultiChoiceItems(ids.map { "${friends[it]} · $it" }.toTypedArray(),
                        BooleanArray(ids.size) { ids[it] in chosen }) { _, i, checked ->
                            if (checked) chosen.add(ids[i]) else chosen.remove(ids[i])
                        }.setPositiveButton("设置时间") { _, _ ->
                            if (chosen.isEmpty()) toast("请先选择好友")
                            else TimePickerDialog(context, { _, hour, minute ->
                                val at = LocalTime.of(hour, minute)
                                AlertDialog.Builder(context).setTitle("每天 $at 自动续火")
                                    .setMessage("给选中的 ${chosen.size} 位好友各随机发送一张收藏贴纸，读取失败或为空时使用默认贴纸。当天已过设定时间会尝试补发，需 TikTok 正在运行。")
                                    .setNegativeButton("取消", null)
                                    .setPositiveButton("开启") { _, _ -> save(chosen.toSet(), hour * 60 + minute) }.show()
                            }, current.hour, current.minute, true).show()
                        }
                    builder.show()
                }
            }
        }
    }
}
