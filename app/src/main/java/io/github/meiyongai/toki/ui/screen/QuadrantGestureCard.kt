package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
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
    'F' to R.string.gesture_favorite, 'H' to R.string.gesture_share,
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
                var fourSelection by rememberSaveable { mutableIntStateOf(0) }
                var nineSelection by rememberSaveable { mutableIntStateOf(4) }
                val selected = if (nine) nineSelection else fourSelection
                val colors = MaterialTheme.colorScheme
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHighest) {
                    Row(Modifier.fillMaxWidth().padding(4.dp).height(IntrinsicSize.Min)) {
                        for (useNine in listOf(false, true)) {
                            val active = nine == useNine
                            Surface(selected = active, onClick = {
                                if (!active) ConfigClient.putBoolean(context, ConfigSchema.QUADRANT_NINE, useNine)
                            }, modifier = Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.medium,
                                color = if (active) colors.surface else colors.surfaceContainerHighest,
                                contentColor = if (active) colors.primary else colors.onSurfaceVariant) {
                                CenteredLabel(stringResource(if (useNine) R.string.quadrant_nine else R.string.quadrant_four))
                            }
                        }
                    }
                }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                repeat(side) { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(side) { column ->
                            val region = row * side + (if (rtl) side - 1 - column else column)
                            val active = selected == region
                            Surface(selected = active, onClick = {
                                if (nine) nineSelection = region else fourSelection = region
                            }, modifier = Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.medium,
                                color = if (active) colors.primary else colors.surface,
                                contentColor = if (active) colors.onPrimary else colors.onSurface) {
                                CenteredLabel(stringResource(regions[region]))
                            }
                        }
                    }
                }
                Surface(shape = MaterialTheme.shapes.medium, color = colors.surface) {
                    Column(Modifier.fillMaxWidth()) {
                        repeat(2) { gesture ->
                            if (gesture == 1) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                            val slot = selected * 2 + gesture
                            key(side, slot) {
                                GestureMenu(gesture, slots[slot]) { action ->
                                    ConfigClient.putString(context, slotKey, slots.replaceRange(slot, slot + 1, action.toString()))
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { ConfigClient.putString(context, slotKey, null) },
                    modifier = Modifier.align(Alignment.CenterHorizontally), enabled = slots != defaults) {
                    Text(stringResource(R.string.quadrant_reset), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun GestureMenu(gesture: Int, action: Char, onSelect: (Char) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(if (gesture == 0) R.string.quadrant_hold else R.string.quadrant_double)
    Surface(onClick = { expanded = true }, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(actions.getValue(action)), Modifier.weight(2f), textAlign = TextAlign.End,
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (expanded) {
        AlertDialog(onDismissRequest = { expanded = false }, title = { Text(label) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    items(actions.size) { index ->
                        val code = actions.keys.elementAt(index)
                        Surface(selected = action == code, onClick = {
                            expanded = false
                            if (code != action) onSelect(code)
                        }, shape = MaterialTheme.shapes.medium,
                            color = if (action == code) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(actions.getValue(code)), Modifier.weight(1f))
                                RadioButton(selected = action == code, onClick = null)
                            }
                        }
                    }
                }
            }, confirmButton = {}, dismissButton = {
                TextButton(onClick = { expanded = false }) { Text(stringResource(R.string.common_cancel)) }
            })
    }
}

@Composable
private fun CenteredLabel(label: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(6.dp), contentAlignment = Alignment.Center) {
        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
    }
}
