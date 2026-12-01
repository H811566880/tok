package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.StreakSettingsBridge
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class PickerFence { var live = true; var serial = 0L }

/** Real module settings entry. Disposing/cancelling observation never rolls back host mutations. */
@Composable
internal fun StreakSettingsCard(client: StreakSettingsBridge.Client = StreakSettingsBridge.client) {
    val context = LocalContext.current
    var enabled by remember(context) { mutableStateOf(ConfigClient.getBoolean(context, "streak_enabled")) }
    val fence = remember(context, client) { PickerFence() }
    val scope = rememberCoroutineScope()
    var result by remember(context, client) { mutableStateOf<StreakSettingsBridge.Result?>(null) }
    var busy by remember(context, client) { mutableStateOf(false) }
    var showing by remember(context, client) { mutableStateOf(false) }
    var error by remember(context, client) { mutableStateOf<String?>(null) }
    DisposableEffect(context, client) {
        val subscription = ConfigClient.addStateListener { snapshot ->
            enabled = snapshot?.boolean("streak_enabled") == true
            fence.serial++; result = null; showing = false; busy = false; error = null
        }
        onDispose { fence.live = false; fence.serial++; subscription.close() }
    }
    fun request(command: String) {
        if (busy) return
        val previous = result
        if (command != "query" && previous?.token == null) return
        val serial = ++fence.serial
        busy = true; error = null
        scope.launch {
            try {
                val changed = when (command) {
                    "clear" -> client.clear(context, previous!!.token!!)
                    else -> client.query(context)
                }
                if (!fence.live || fence.serial != serial) return@launch
                result = null
                if (command == "clear" && changed.code == "ok") {
                    val fresh = client.query(context)
                    if (fence.live && fence.serial == serial) result = fresh
                } else { result = changed; if (changed.code != "ok") error = changed.code }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (fence.live && fence.serial == serial) { result = null; error = "selection_unknown" } }
            finally { if (fence.live && fence.serial == serial) busy = false }
        }
    }
    fun select(id: String) {
        val token = result?.token ?: return
        if (busy || !enabled) return
        val serial = ++fence.serial
        busy = true; error = null
        scope.launch {
            try {
                val saved = client.select(context, token, id)
                if (!fence.live || fence.serial != serial) return@launch
                showing = false; result = null
                if (saved.code == "ok") {
                    val fresh = client.query(context)
                    if (fence.live && fence.serial == serial) result = fresh
                } else error = saved.code
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (fence.live && fence.serial == serial) { result = null; error = "selection_unknown" } }
            finally { if (fence.live && fence.serial == serial) busy = false }
        }
    }
    LaunchedEffect(context, client) { request("query") }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            CompactPreferenceSwitch(
                title = context.getString(R.string.feature_streak),
                summary = context.getString(R.string.feature_streak_summary),
                checked = enabled,
                onCheckedChange = { ConfigClient.putBoolean(context, "streak_enabled", it) }
            )
            Text(context.getString(R.string.streak_picker_current,
                result?.selectedLabel ?: result?.selectedId ?: context.getString(if (result?.code == "ok") R.string.streak_picker_none else R.string.streak_picker_unconfirmed)))
            Text(context.getString(R.string.streak_picker_scope), style = MaterialTheme.typography.bodySmall)
            if (!enabled) Text(context.getString(R.string.streak_picker_disabled))
            if (busy) Text(context.getString(R.string.streak_picker_loading))
            val code = error ?: result?.code
            if (code != null && code != "ok") Text(context.getString(pickerMessage(code)),
                color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("streak-picker-error"))
            if (result?.code == "ok" && result!!.favorites.isEmpty()) Text(context.getString(R.string.streak_picker_empty))
            TextButton(onClick = { showing = true; request("query") }, enabled = enabled && !busy,
                modifier = Modifier.testTag("streak-picker-open")) { Text(context.getString(R.string.streak_picker_choose)) }
            Row {
                TextButton(onClick = { request("query") }, enabled = !busy,
                    modifier = Modifier.testTag("streak-picker-refresh")) { Text(context.getString(R.string.streak_picker_refresh)) }
                TextButton(onClick = { request("clear") }, enabled = enabled && !busy && result?.token != null && result?.selectedId != null,
                    modifier = Modifier.testTag("streak-picker-clear")) { Text(context.getString(R.string.streak_picker_clear)) }
            }
        }
    }
    if (showing) AlertDialog(
        onDismissRequest = { if (!busy) { showing = false; fence.serial++ } },
        title = { Text(context.getString(R.string.streak_picker_choose)) },
        text = {
            Column {
                if (busy) Text(context.getString(R.string.streak_picker_loading))
                if (result?.code == "ok" && result!!.favorites.isEmpty()) Text(context.getString(R.string.streak_picker_empty))
                val code = error ?: result?.code
                if (code != null && code != "ok") Text(context.getString(pickerMessage(code)))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(result?.favorites.orEmpty(), key = { it.id }) { favorite ->
                        TextButton(onClick = { select(favorite.id) }, enabled = !busy && enabled) {
                            Column {
                                Text(favorite.label)
                                Text(favorite.id, style = MaterialTheme.typography.bodySmall)
                                if (favorite.id == result?.selectedId) Text(context.getString(R.string.streak_picker_selected))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showing = false; fence.serial++ }, enabled = !busy) {
            Text(context.getString(R.string.streak_picker_cancel))
        } }
    )
}

private fun pickerMessage(code: String): Int = when (code) {
    "host_not_running", "timeout" -> R.string.streak_picker_restart
    "account_unavailable", "account_changed" -> R.string.streak_picker_account
    "feature_off" -> R.string.streak_picker_disabled
    "config_unavailable" -> R.string.streak_picker_config
    "favorites_unavailable", "favorite_unavailable" -> R.string.streak_picker_favorites_error
    "storage_unavailable" -> R.string.streak_picker_storage_error
    "selection_unknown" -> R.string.streak_picker_unknown
    "busy" -> R.string.streak_picker_busy
    else -> R.string.streak_picker_error
}
