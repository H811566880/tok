package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.hook.QuadrantSettings
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch

private val corners = listOf(R.string.quadrant_top_left, R.string.quadrant_top_right,
    R.string.quadrant_bottom_left, R.string.quadrant_bottom_right)
private val nineRegions = listOf(
    R.string.quadrant_top_left, R.string.quadrant_top_middle, R.string.quadrant_top_right,
    R.string.quadrant_middle_left, R.string.quadrant_center, R.string.quadrant_middle_right,
    R.string.quadrant_bottom_left, R.string.quadrant_bottom_middle, R.string.quadrant_bottom_right
)
private val actions = linkedMapOf(
    'N' to R.string.quadrant_native, 'O' to R.string.quadrant_comments,
    'C' to R.string.quadrant_clean, 'D' to R.string.quadrant_disable,
    'P' to R.string.quadrant_play, 'A' to R.string.quadrant_previous,
    'B' to R.string.quadrant_next,
    'S' to R.string.gesture_settings, 'M' to R.string.gesture_download
)

/** 宫格按屏幕物理方位排列，订阅管理端配置以同步导入及恢复默认值。 */
@Composable
internal fun QuadrantGestureCard() {
    val context = LocalContext.current
    var settings by remember(context) {
        ConfigClient.init(context)
        mutableStateOf(ConfigClient.snapshot().quadrantSettings())
    }
    DisposableEffect(context) {
        val subscription = ConfigClient.addStateListener { snapshot ->
            settings = snapshot?.quadrantSettings() ?: QuadrantSettings()
        }
        onDispose { subscription.close() }
    }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactPreferenceSwitch(
                title = stringResource(R.string.quadrant_title),
                summary = stringResource(R.string.quadrant_summary),
                checked = settings.enabled,
                onCheckedChange = { ConfigClient.putBoolean(context, ConfigSchema.QUADRANT_ENABLED, it) }
            )
            if (settings.enabled) {
                val slots = settings.slots
                val nine = slots.length == 18
                val side = if (nine) 3 else 2
                val regions = if (nine) nineRegions else corners
                val slotKey = if (nine) ConfigSchema.NINE_SLOTS else ConfigSchema.QUADRANT_SLOTS
                val defaults = if (nine) ConfigSchema.nineDefaults else QuadrantSettings().slots
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (useNine in listOf(false, true)) {
                        FilterChip(selected = nine == useNine, onClick = {
                            if (nine != useNine) ConfigClient.putBoolean(context, ConfigSchema.QUADRANT_NINE, useNine)
                        }, label = {
                            Text(stringResource(if (useNine) R.string.quadrant_nine else R.string.quadrant_four))
                        })
                    }
                }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                repeat(side) { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(side) { column ->
                            val region = row * side + (if (rtl) side - 1 - column else column)
                            Surface(modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Column(Modifier.padding(8.dp)) {
                                    Text(stringResource(regions[region]), style = MaterialTheme.typography.titleSmall)
                                    repeat(2) { gesture ->
                                        val slot = region * 2 + gesture
                                        key(side, slot) {
                                            GestureMenu(gesture, slots[slot]) { action ->
                                                val next = slots.replaceRange(slot, slot + 1, action.toString())
                                                ConfigClient.putString(context, slotKey, next)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { ConfigClient.putString(context, slotKey, null) },
                    enabled = slots != defaults) {
                    Text(stringResource(R.string.quadrant_reset))
                }
            }
        }
    }
}

@Composable
private fun GestureMenu(gesture: Int, action: Char, onSelect: (Char) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Text(stringResource(if (gesture == 0) R.string.quadrant_hold else R.string.quadrant_double),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(actions.getValue(action)))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { (code, label) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                    expanded = false
                    if (code != action) onSelect(code)
                })
            }
        }
    }
}
