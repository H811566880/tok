package io.github.meiyongai.toki.hook.streak

import android.content.Context
import android.os.Looper
import io.github.meiyongai.toki.provider.ConfigClient
import java.security.MessageDigest

/** Selection only: safe session bootstrap; never changes a current preset/position or claims. */
internal class StreakPresetRepository(
    private val host: Context, private val loader: ClassLoader,
    private val openBinding: () -> StreakHostPorts.AccountBinding? = { StreakHostPorts.openAccount(host, loader) }
) : AutoCloseable {
    data class View(val code: String, val owner: String? = null, val selectedId: String? = null,
        val selectedLabel: String? = null, val favorites: List<StreakHostPorts.Favorite> = emptyList())
    private var binding: StreakHostPorts.AccountBinding? = null
    private fun worker() { check(Looper.myLooper() != Looper.getMainLooper()) }
    private fun enabled() = ConfigClient.isReady && ConfigClient.snapshot().boolean("streak_enabled")
    private fun current(): StreakHostPorts.AccountBinding? {
        binding?.let { if (it.current()) return it; it.close() }
        binding = null
        return (try { openBinding() } catch (_: Exception) { null })?.also { binding = it }
    }
    private fun owner(b: StreakHostPorts.AccountBinding): String = digest(
        "${b.session.account}\u0000${b.session.epoch}\u0000${b.session.loginSession}\u0000${ConfigClient.revision}".toByteArray())
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
    fun query(): View {
        worker()
        if (!ConfigClient.isReady) return View("config_unavailable")
        val b = current() ?: return View("account_unavailable")
        val identity = owner(b)
        val favorites = try { b.favorites().take(40) } catch (_: StreakHostPorts.FavoriteReadChanged) {
            return View("account_changed")
        } catch (_: Exception) {
            return View(if (!b.current() || !ConfigClient.isReady || identity != owner(b)) "account_changed" else "favorites_unavailable")
        }
        // Never bind a stale session's Generation after a favorite read changed owner.
        if (!b.current() || !ConfigClient.isReady || identity != owner(b)) return View("account_changed")
        // Safe bootstrap only: bind preserves a same-session preset/position and never opens claims.
        val id = try { synchronized(b.gate()) {
            if (!b.current() || !ConfigClient.isReady || identity != owner(b)) return View("account_changed")
            val storage = HostStreakStorage.open(host) ?: return View("storage_unavailable")
            if (!b.current() || !ConfigClient.isReady || identity != owner(b)) return View("account_changed")
            val generation = StreakRuntime.Generation(host).bind(b.session)
            if (!b.current() || identity != owner(b)) return View("account_changed")
            val snapshot = storage.bind(b.session.account, generation)
            if (snapshot.status != HostStreakStorage.Status.READY) return View("storage_unavailable")
            snapshot.stickerId
        } } catch (_: Exception) { return View("storage_unavailable") }
        if (!b.current() || !ConfigClient.isReady || identity != owner(b)) return View("account_changed")
        return View("ok", identity, id, favorites.firstOrNull { it.id == id }?.label ?: id, favorites)
    }
    fun select(id: String, expectedOwner: String, active: () -> Boolean = { true }): String =
        mutate(expectedOwner, id, active)
    fun clear(expectedOwner: String, active: () -> Boolean = { true }): String =
        mutate(expectedOwner, null, active)
    private fun mutate(expected: String, id: String?, active: () -> Boolean): String {
        worker()
        if (!ConfigClient.isReady) return "config_unavailable"
        if (!enabled()) return "feature_off"
        val b = current() ?: return "account_unavailable"
        fun valid() = active() && enabled() && b.current() && owner(b) == expected
        if (!valid()) return "account_changed"
        val favorite = if (id == null) null else (try { b.favorites().singleOrNull { it.id == id } }
            catch (_: StreakHostPorts.FavoriteReadChanged) { return "account_changed" }
            catch (_: StreakHostPorts.FavoriteReadUnavailable) {
                return if (valid()) "favorites_unavailable" else "account_changed"
            }
            catch (_: Exception) { null } ?: return if (valid()) "favorite_unavailable" else "account_changed")
        if (!valid()) return "account_changed"
        val storage = HostStreakStorage.open(host) ?: return "storage_unavailable"
        return try { synchronized(b.gate()) {
            if (!valid()) return "account_changed"
            val generation = StreakRuntime.Generation(host).bind(b.session)
            if (!valid() || generation < 0) return "account_changed"
            if (storage.bind(b.session.account, generation).status != HostStreakStorage.Status.READY || !valid()) return "storage_unavailable"
            val status = if (favorite == null) storage.clearSticker(b.session.account, generation)
                else storage.selectSticker(b.session.account, generation, favorite.id, favorite.payload)
            if (status != HostStreakStorage.Status.READY || !valid()) return "selection_unknown"
            val saved = storage.snapshot(b.session.account, generation)
            if (!valid() || saved.status != HostStreakStorage.Status.READY || saved.stickerId != favorite?.id || saved.payload != favorite?.payload)
                "selection_unknown" else "ok"
        } } catch (_: Exception) { "selection_unknown" }
    }
    override fun close() { binding?.close(); binding = null }
}

internal fun settingsErrorCode(error: Throwable): String = when (error) {
    is SecurityException -> "denied"
    is IllegalArgumentException -> "invalid_request"
    else -> "unavailable"
}
