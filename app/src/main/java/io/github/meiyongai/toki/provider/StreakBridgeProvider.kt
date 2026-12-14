package io.github.meiyongai.toki.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/** Narrow bridge for the supported TikTok host to publish its friend list and read the streak schedule. */
class StreakBridgeProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = requireNotNull(context)
        val own = Binder.getCallingUid() == android.os.Process.myUid()
        val host = isSupportedCaller(ctx)
        if (!own && !host) return Bundle().apply { putBoolean("ok", false) }
        if ((method == "publish_friends" || method == "consume_sync_request") && !host)
            return Bundle().apply { putBoolean("ok", false) }
        if ((method == "request_sync" || method == "save_schedule") && !own)
            return Bundle().apply { putBoolean("ok", false) }
        if (method == "read_state" && !own && !host)
            return Bundle().apply { putBoolean("ok", false) }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when (method) {
            "publish_friends" -> {
                val account = extras?.getString("account")?.takeIf(::validId)
                    ?: return Bundle().apply { putBoolean("ok", false) }
                val friends = extras.getString("friends")?.let { runCatching { JSONArray(it) }.getOrNull() }
                    ?: return Bundle().apply { putBoolean("ok", false) }
                if (friends.length() > 5000) return Bundle().apply { putBoolean("ok", false) }
                val clean = JSONArray()
                for (i in 0 until friends.length()) {
                    val item = friends.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (!validId(id) || id == account) continue
                    val name = item.optString("name").filterNot(Char::isISOControl).take(100)
                    clean.put(JSONObject().put("id", id).put("name", name.ifBlank { id }))
                }
                val accountChanged = prefs.getString("account", null) != account
                val editor = prefs.edit().putString("account", account).putString("friends", clean.toString())
                    .putLong("updated", System.currentTimeMillis())
                if (accountChanged) editor.putString("selected", "[]").putInt("minute", 540)
                val ok = editor.commit()
                Bundle().apply { putBoolean("ok", ok) }
            }
            "publish_stickers" -> {
                if (!host) return Bundle().apply { putBoolean("ok", false) }
                val account = extras?.getString("account")?.takeIf(::validId)
                    ?: return Bundle().apply { putBoolean("ok", false) }
                val stickers = extras.getString("stickers")?.let { runCatching { JSONArray(it) }.getOrNull() }
                    ?: return Bundle().apply { putBoolean("ok", false) }
                if (stickers.length() > 500) return Bundle().apply { putBoolean("ok", false) }
                val clean = JSONArray()
                for (i in 0 until stickers.length()) {
                    val id = stickers.optString(i)
                    if (id.length in 1..40) clean.put(id)
                }
                val old = prefs.getString("stickers_account", null)
                val editor = prefs.edit().putString("stickers_account", account).putString("stickers", clean.toString())
                if (old != account) editor.remove("sticker")
                Bundle().apply { putBoolean("ok", editor.commit()) }
            }
            "read_state" -> Bundle().apply {
                putBoolean("ok", true)
                putString("account", prefs.getString("account", null))
                putString("friends", prefs.getString("friends", "[]"))
                putString("selected", prefs.getString("selected", "[]"))
                putInt("minute", prefs.getInt("minute", 540))
                putLong("updated", prefs.getLong("updated", 0L))
                putBoolean("sync_requested", prefs.getBoolean("sync_requested", false))
                putString("stickers", prefs.getString("stickers", "[]"))
                putString("sticker", prefs.getString("sticker", ""))
            }
            "request_sync" -> {
                val ok = prefs.edit().putBoolean("sync_requested", true).commit()
                Bundle().apply { putBoolean("ok", ok) }
            }
            "consume_sync_request" -> {
                val requested = prefs.getBoolean("sync_requested", false)
                val ok = if (requested) prefs.edit().putBoolean("sync_requested", false).commit() else true
                Bundle().apply { putBoolean("ok", ok); putBoolean("requested", requested) }
            }
            "save_schedule" -> {
                val account = extras?.getString("account")
                val savedAccount = prefs.getString("account", null)
                val minute = extras?.getInt("minute", -1) ?: -1
                val selected = extras?.getString("selected")?.let { runCatching { JSONArray(it) }.getOrNull() }
                    ?: return Bundle().apply { putBoolean("ok", false) }
                if (account.isNullOrBlank() || account != savedAccount || minute !in 0..1439 || selected.length() > 300)
                    return Bundle().apply { putBoolean("ok", false) }
                val known = runCatching { JSONArray(prefs.getString("friends", "[]") ?: "[]") }.getOrNull()
                    ?: return Bundle().apply { putBoolean("ok", false) }
                val allowed = (0 until known.length()).mapNotNull { known.optJSONObject(it)?.optString("id") }.toSet()
                val clean = JSONArray()
                for (i in 0 until selected.length()) {
                    val id = selected.optString(i)
                    if (id in allowed && id != account) clean.put(id)
                }
                val ok = prefs.edit().putString("selected", clean.toString()).putInt("minute", minute).commit()
                Bundle().apply { putBoolean("ok", ok); putInt("count", clean.length()) }
            }
            "save_sticker" -> {
                val account = extras?.getString("account")
                val id = extras?.getString("sticker") ?: ""
                val known = JSONArray(prefs.getString("stickers", "[]") ?: "[]")
                val allowed = (0 until known.length()).map { known.optString(it) }.toSet()
                if (account.isNullOrBlank() || account != prefs.getString("account", null) || (id.isNotEmpty() && id !in allowed))
                    return Bundle().apply { putBoolean("ok", false) }
                Bundle().apply { putBoolean("ok", prefs.edit().putString("sticker", id).commit()) }
            }
            else -> Bundle().apply { putBoolean("ok", false) }
        }
    }

    private fun isSupportedCaller(ctx: Context): Boolean {
        val packages = ctx.packageManager.getPackagesForUid(Binder.getCallingUid())?.toSet().orEmpty()
        return packages.any { it == "com.zhiliaoapp.musically" || it == "com.ss.android.ugc.trill" }
    }

    private fun validId(id: String): Boolean = id.isNotEmpty() && id.length <= 20 && id.first() != '0' &&
        id.all { it in '0'..'9' } && id.toLongOrNull() != null

    companion object {
        const val AUTHORITY = "io.github.meiyongai.toki.streak"
        private const val PREFS = "streak_bridge"
    }
}
