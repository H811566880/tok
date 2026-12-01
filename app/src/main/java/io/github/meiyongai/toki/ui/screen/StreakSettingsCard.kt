package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.StreakSettingsBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class PickerFence { var live = true; var serial = 0L }

/** Real module settings entry. Disposing/cancelling observation never rolls back host mutations. */
@Composable
internal fun StreakSettingsCard(client: StreakSettingsBridge.Client = StreakSettingsBridge.client) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var enabled by remember(context) { mutableStateOf(ConfigClient.getBoolean(context, "streak_enabled")) }
    var buttonEnabled by remember(context) { mutableStateOf(ConfigClient.getBoolean(context, "streak_button_enabled")) }
    val fence = remember(context, client) { PickerFence() }
    val scope = rememberCoroutineScope()
    var result by remember(context, client) { mutableStateOf<StreakSettingsBridge.Result?>(null) }
    var busy by remember(context, client) { mutableStateOf(false) }
    var showing by remember(context, client) { mutableStateOf(false) }
    var error by remember(context, client) { mutableStateOf<String?>(null) }
    DisposableEffect(context, client) {
        val subscription = ConfigClient.addStateListener { snapshot ->
            enabled = snapshot?.boolean("streak_enabled") == true
            buttonEnabled = snapshot?.boolean("streak_button_enabled")
                ?: ConfigSchema.booleanDefault("streak_button_enabled")
            fence.serial++; result = null; showing = false; busy = false; error = null
        }
        onDispose { fence.live = false; fence.serial++; subscription.close() }
    }
    fun request(command: String) {
        if (busy) return
        val previous = result
        if (command != "query" && (!enabled || previous?.code != "ok" || previous?.token == null)) return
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
                    showing = false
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
        if (busy || !enabled || result?.code != "ok") return
        val serial = ++fence.serial
        busy = true; error = null
        scope.launch {
            try {
                val saved = client.select(context, token, id)
                if (!fence.live || fence.serial != serial) return@launch
                result = null
                if (saved.code == "ok") {
                    showing = false
                    val fresh = client.query(context)
                    if (fence.live && fence.serial == serial) result = fresh
                } else error = saved.code
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (fence.live && fence.serial == serial) { result = null; error = "selection_unknown" } }
            finally { if (fence.live && fence.serial == serial) busy = false }
        }
    }
    // Read on entry/enabling and once after returning from TikTok; never poll or retry a mutation.
    LaunchedEffect(context, client, enabled) { if (enabled) request("query") }
    DisposableEffect(context, client, lifecycle) {
        var paused = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                paused = true
                fence.serial++; result = null; showing = false; busy = false; error = null
            } else if (event == Lifecycle.Event.ON_RESUME && paused) {
                paused = false
                if (enabled) request("query")
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val current = result?.takeIf { it.code == "ok" && it.selectedId != null }
    val currentLabel = current?.selectedLabel?.takeIf { it.isNotBlank() && it != current?.selectedId }
        ?: context.getString(R.string.streak_picker_saved)
    val code = error ?: result?.code
    val failed = enabled && !busy && code != null && code != "ok"
    val status = when {
        !enabled -> R.string.streak_picker_disabled
        busy -> R.string.streak_picker_loading
        failed -> pickerMessage(code!!)
        current != null -> R.string.streak_picker_status_saved
        result?.code == "ok" && result!!.favorites.isEmpty() -> R.string.streak_picker_empty
        result?.code == "ok" -> R.string.streak_picker_status_choose
        else -> R.string.streak_picker_unconfirmed
    }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StreakOptionSwitch(
                title = context.getString(R.string.feature_streak),
                checked = enabled,
                tag = "streak-master-switch",
                onCheckedChange = { ConfigClient.putBoolean(context, "streak_enabled", it) }
            )
            TextButton(
                onClick = { showing = true; request("query") },
                enabled = enabled && !busy,
                modifier = Modifier.fillMaxWidth().testTag("streak-picker-open")
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (current == null) context.getString(R.string.streak_picker_choose)
                        else context.getString(R.string.streak_picker_current, currentLabel),
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text("›", style = MaterialTheme.typography.titleLarge)
                }
            }
            StreakOptionSwitch(
                title = context.getString(R.string.streak_button_title),
                checked = buttonEnabled,
                tag = "streak-button-switch",
                onCheckedChange = { ConfigClient.putBoolean(context, "streak_button_enabled", it) }
            )
            Text(context.getString(R.string.streak_settings_rule), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(context.getString(status), style = MaterialTheme.typography.bodySmall,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(if (failed) "streak-picker-error" else "streak-picker-status")
                    .then(if (failed) Modifier.clickable { request("query") } else Modifier))
        }
    }
    if (showing) AlertDialog(
        onDismissRequest = { if (!busy) { showing = false; fence.serial++ } },
        title = { Text(context.getString(R.string.streak_picker_choose)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(context.getString(R.string.streak_picker_scope), style = MaterialTheme.typography.bodySmall)
                if (busy) Text(context.getString(R.string.streak_picker_loading))
                if (!busy && result?.code == "ok" && result!!.favorites.isEmpty())
                    Text(context.getString(R.string.streak_picker_empty))
                val dialogCode = error ?: result?.code
                if (!busy && dialogCode != null && dialogCode != "ok") {
                    Text(context.getString(pickerMessage(dialogCode)), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("streak-picker-dialog-error"))
                    TextButton(onClick = { request("query") }, modifier = Modifier.testTag("streak-picker-refresh")) {
                        Text(context.getString(R.string.streak_picker_refresh))
                    }
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(result?.takeIf { it.code == "ok" }?.favorites.orEmpty(), key = { _, it -> it.id }) { index, favorite ->
                        TextButton(onClick = { select(favorite.id) }, enabled = !busy && enabled && result?.token != null,
                            modifier = Modifier.fillMaxWidth().testTag("streak-picker-item-$index")) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(favorite.label.takeIf { it.isNotBlank() && it != favorite.id }
                                    ?: context.getString(R.string.streak_picker_sticker_number, index + 1))
                                if (favorite.id == result?.selectedId) Text(context.getString(R.string.streak_picker_selected),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (result?.selectedId != null) TextButton(onClick = { request("clear") },
                enabled = enabled && !busy && result?.code == "ok" && result?.token != null,
                modifier = Modifier.testTag("streak-picker-clear")) { Text(context.getString(R.string.streak_picker_clear)) }
        },
        confirmButton = { TextButton(onClick = { showing = false; fence.serial++ }, enabled = !busy) {
            Text(context.getString(R.string.streak_picker_cancel))
        } }
    )
}

/** Tagged real switches keep master and independent display preference testable. */
@Composable
private fun StreakOptionSwitch(
    title: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag))
    }
}

private fun pickerMessage(code: String): Int = when (code) {
    "host_not_running", "timeout" -> R.string.streak_picker_restart
    "account_unavailable", "account_changed" -> R.string.streak_picker_account
    "feature_off" -> R.string.streak_picker_disabled
    "config_unavailable" -> R.string.streak_picker_config
    "favorites_unavailable" -> R.string.streak_picker_favorites_error
    "favorite_unavailable" -> R.string.streak_picker_favorite_changed
    "storage_unavailable" -> R.string.streak_picker_storage_error
    "selection_unknown" -> R.string.streak_picker_unknown
    "busy" -> R.string.streak_picker_busy
    else -> R.string.streak_picker_error
}
