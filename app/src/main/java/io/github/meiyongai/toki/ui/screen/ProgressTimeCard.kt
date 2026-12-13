package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.hook.ProgressTimeStyle
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch
import kotlin.math.roundToInt

@Composable
internal fun ProgressTimeCard(shape: Shape) {
    val context = LocalContext.current
    var snapshot by remember(context) { mutableStateOf(ConfigClient.snapshot()) }
    DisposableEffect(context) {
        val subscription = ConfigClient.addStateListener { if (it != null) snapshot = it }
        onDispose { subscription.close() }
    }
    val enabled = snapshot.boolean("progress_time_enabled")
    val saved = remember(snapshot) { ProgressTimeStyle.from(snapshot) }
    var style by remember(saved) { mutableStateOf(saved) }
    var hex by remember(saved.color) { mutableStateOf(saved.color.removePrefix("#")) }
    fun choose(value: String) {
        hex = value.removePrefix("#")
        if (hex.length == 6) {
            style = style.copy(color = "#$hex")
            ConfigClient.putString(context, "progress_time_color", style.color)
        }
    }
    var dpi by remember(snapshot.string("tiktok_dpi_percent")) {
        mutableIntStateOf(snapshot.string("tiktok_dpi_percent")?.toIntOrNull() ?: 100)
    }
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TimeSlider("TikTok DPI", "tiktok_dpi_percent", dpi, 75..125, "%") { dpi = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.restart_tiktok), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = dpi != 100, onClick = {
                    dpi = 100
                    ConfigClient.putString(context, "tiktok_dpi_percent", "100")
                }) { Text(stringResource(R.string.language_system)) }
            }
            HorizontalDivider()
            CompactPreferenceSwitch(title = stringResource(R.string.progress_time),
                summary = stringResource(R.string.progress_time_help), checked = enabled,
                onCheckedChange = { ConfigClient.putBoolean(context, "progress_time_enabled", it) })
            if (enabled) {
                BoxWithConstraints(Modifier.fillMaxWidth().height(126.dp).background(Color(0xFF25262B), MaterialTheme.shapes.small)) {
                    val available = maxWidth
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).fillMaxWidth().height(2.dp).background(Color.Gray))
                    Text("00:12 / 01:35", style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                        fontSize = style.size.sp, maxLines = 1,
                        color = Color(android.graphics.Color.parseColor(style.color)).copy(alpha = style.alpha / 100f),
                        modifier = Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(
                            x = minOf(200.dp, (available - (style.size * 6.5f).dp).coerceAtLeast(0.dp)) * (style.left / 200f),
                            y = (10f + style.bottom * 0.325f).dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (color in listOf("FFFFFF", "000000", "FFDD55", "FF6688", "60E9BC", "68BDFF", "CC99FF")) {
                        Box(Modifier.size(36.dp).clickable { choose(color) }.padding(5.dp)
                            .background(Color(android.graphics.Color.parseColor("#$color")), CircleShape))
                    }
                }
                OutlinedTextField(value = hex, onValueChange = { input ->
                    val value = input.removePrefix("#").uppercase()
                    if (value.length <= 6 && value.all { it in "0123456789ABCDEF" }) choose(value)
                }, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.progress_time_color)) },
                    prefix = { Text("#") }, singleLine = true, isError = hex.length != 6)
                TimeSlider(stringResource(R.string.progress_time_size), "progress_time_size", style.size, 8..32, "sp") { style = style.copy(size = it) }
                TimeSlider(stringResource(R.string.progress_time_alpha), "progress_time_alpha", style.alpha, 0..100, "%") { style = style.copy(alpha = it) }
                TimeSlider(stringResource(R.string.progress_time_left), "progress_time_left", style.left, 0..200, "dp") { style = style.copy(left = it) }
                TimeSlider(stringResource(R.string.progress_time_bottom), "progress_time_bottom", style.bottom, 0..200, "dp") { style = style.copy(bottom = it) }
            }
        }
    }
}

@Composable
private fun TimeSlider(title: String, key: String, value: Int, range: IntRange, unit: String, change: (Int) -> Unit) {
    val context = LocalContext.current
    var current by remember(key, value) { mutableIntStateOf(value) }
    fun update(next: Int) {
        current = next.coerceIn(range)
        change(current)
    }
    fun save() { ConfigClient.putString(context, key, current.toString()) }
    Text("$title  $value $unit", style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(enabled = value > range.first, onClick = { update(current - 1); save() }) {
            Text("−", fontSize = 22.sp)
        }
        Slider(modifier = Modifier.weight(1f), value = value.toFloat(),
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChange = { update(it.roundToInt()) }, onValueChangeFinished = { save() })
        FilledTonalIconButton(enabled = value < range.last, onClick = { update(current + 1); save() }) {
            Text("+", fontSize = 22.sp)
        }
    }
}
