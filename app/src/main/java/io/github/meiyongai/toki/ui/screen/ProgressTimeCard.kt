package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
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
            TextButton(modifier = Modifier.align(Alignment.End), enabled = dpi != 100, onClick = {
                dpi = 100
                ConfigClient.putString(context, "tiktok_dpi_percent", "100")
            }) { Text(stringResource(R.string.language_system)) }
            HorizontalDivider()
            CompactPreferenceSwitch(title = stringResource(R.string.progress_time),
                summary = stringResource(R.string.progress_time_help), checked = enabled,
                onCheckedChange = { ConfigClient.putBoolean(context, "progress_time_enabled", it) })
            if (enabled) {
                PlaybackPreview(style)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    for (color in listOf("FFFFFF", "000000", "FFDD55", "FF6688", "60E9BC", "68BDFF", "CC99FF")) {
                        val selected = style.color.equals("#$color", ignoreCase = true)
                        val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                        Box(Modifier.weight(1f).height(44.dp).selectable(selected, role = Role.RadioButton,
                            onClick = { choose(color) }), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(32.dp).border(2.dp, ring, CircleShape).padding(4.dp)
                                .background(Color(android.graphics.Color.parseColor("#$color")), CircleShape))
                        }
                    }
                }
                OutlinedTextField(value = hex, onValueChange = { input ->
                    val value = input.removePrefix("#").uppercase()
                    if (value.length <= 6 && value.all { it in "0123456789ABCDEF" }) choose(value)
                }, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.progress_time_color)) },
                    prefix = { Text("#") }, singleLine = true, isError = hex.length != 6)
                TimeSlider(stringResource(R.string.progress_time_size), "progress_time_size", style.size, 8..32, "sp") { style = style.copy(size = it) }
                TimeSlider(stringResource(R.string.progress_time_alpha), "progress_time_alpha", style.alpha, 0..100, "%") { style = style.copy(alpha = it) }
                TimeSlider(stringResource(R.string.progress_time_left), "progress_time_left", style.left, -200..200, "dp") { style = style.copy(left = it) }
                TimeSlider(stringResource(R.string.progress_time_bottom), "progress_time_bottom", style.bottom, -200..200, "dp") { style = style.copy(bottom = it) }
            }
        }
    }
}

@Composable
private fun PlaybackPreview(style: ProgressTimeStyle) {
    val ink = Color(android.graphics.Color.parseColor(style.color))
    val dark = ink.luminance() > 0.18f
    val background = if (dark) Color(0xFF25262B) else Color(0xFFF1F1F5)
    val track = if (dark) Color.White else Color(0xFF262733)
    Box(Modifier.fillMaxWidth().background(background, MaterialTheme.shapes.medium)
        .padding(horizontal = 14.dp, vertical = 12.dp)) {
        // Compress offsets into the available space without reserving a full video viewport.
        Box(Modifier.fillMaxWidth().drawBehind {
            val start = Offset(0f, 2.dp.toPx())
            val played = Offset(size.width * 12f / 95f, start.y)
            drawLine(track.copy(alpha = 0.26f), start, Offset(size.width, start.y), 2.dp.toPx(), StrokeCap.Round)
            drawLine(track, start, played, 2.dp.toPx(), StrokeCap.Round)
            drawCircle(track, 3.dp.toPx(), played)
        }.padding(top = 8.dp)) {
            Text("00:12 / 01:35", maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr,
                    fontFeatureSettings = "tnum", lineHeight = (style.size + 4).sp),
                fontSize = style.size.sp, color = ink.copy(alpha = style.alpha / 100f),
                modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft)
                    .absoluteOffset(x = (style.left * 0.05f).dp, y = (style.bottom * 0.03f).dp))
        }
    }
}

@Composable
private fun TimeSlider(title: String, key: String, value: Int, range: IntRange, unit: String, change: (Int) -> Unit) {
    val context = LocalContext.current
    // Keep the last drag sample across recompositions until the gesture commits.
    var pending by remember(key) { mutableStateOf<Int?>(null) }
    fun update(next: Int) {
        val bounded = next.coerceIn(range)
        pending = bounded
        change(bounded)
    }
    fun save() {
        val last = pending ?: return
        pending = null
        ConfigClient.putString(context, key, last.toString())
    }
    Text("$title  $value $unit", style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(enabled = value > range.first, onClick = { update(value - 1); save() }) {
            Text("−", fontSize = 22.sp)
        }
        Slider(modifier = Modifier.weight(1f), value = value.toFloat(),
            steps = if (key == "progress_time_size") range.last - range.first - 1 else 0,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChange = { update(it.roundToInt()) }, onValueChangeFinished = { save() })
        FilledTonalIconButton(enabled = value < range.last, onClick = { update(value + 1); save() }) {
            Text("+", fontSize = 22.sp)
        }
    }
}
