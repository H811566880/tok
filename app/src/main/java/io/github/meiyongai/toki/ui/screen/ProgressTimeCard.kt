package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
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
    var picking by remember { mutableStateOf(false) }
    var dpi by remember(snapshot.string("tiktok_dpi_percent")) {
        mutableIntStateOf(snapshot.string("tiktok_dpi_percent")?.toIntOrNull() ?: 100)
    }
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TimeSlider("TikTok DPI", "tiktok_dpi_percent", dpi, 75..125, "%", reset = {
                dpi = 100
                ConfigClient.putString(context, "tiktok_dpi_percent", "100")
            }) { dpi = it }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            CompactPreferenceSwitch(title = stringResource(R.string.progress_time),
                summary = stringResource(R.string.progress_time_help), checked = enabled,
                onCheckedChange = { ConfigClient.putBoolean(context, "progress_time_enabled", it) })
            if (enabled) PlaybackPreview(style)
            val opacity = stringResource(R.string.progress_time_alpha)
            TimeSlider("${stringResource(R.string.status_feature_progress)} · $opacity", "progress_bar_alpha", style.barAlpha, 0..100, "%") {
                style = style.copy(barAlpha = it)
            }
            if (enabled) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { picking = true }
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.progress_time_color), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Box(Modifier.size(20.dp).background(Color(android.graphics.Color.parseColor(style.color)), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    Text(style.color, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("▾", color = MaterialTheme.colorScheme.primary)
                }
                if (picking) TimePalette(style, dismiss = { picking = false }) { value ->
                    picking = false
                    style = style.copy(color = value)
                    ConfigClient.putString(context, "progress_time_color", value)
                }
                TimeSlider(stringResource(R.string.progress_time_size), "progress_time_size", style.size, 8..32, "sp") { style = style.copy(size = it) }
                TimeSlider("${stringResource(R.string.progress_time)} · $opacity", "progress_time_alpha", style.alpha, 0..100, "%") { style = style.copy(alpha = it) }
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
    val track = (if (dark) Color.White else Color(0xFF262733)).copy(alpha = style.barAlpha / 100f)
    Box(Modifier.fillMaxWidth().background(background, MaterialTheme.shapes.medium)
        .padding(horizontal = 14.dp, vertical = 12.dp)) {
        // Compress offsets into the available space without reserving a full video viewport.
        Box(Modifier.fillMaxWidth().drawBehind {
            val start = Offset(0f, 2.dp.toPx())
            val played = Offset(size.width * 12f / 95f, start.y)
            drawLine(track.copy(alpha = track.alpha * 0.26f), start, Offset(size.width, start.y), 2.dp.toPx(), StrokeCap.Round)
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
private fun TimePalette(style: ProgressTimeStyle, dismiss: () -> Unit, save: (String) -> Unit) {
    val initial = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.parseColor(style.color), it) } }
    var hue by remember { mutableFloatStateOf(initial[0]) }
    var saturation by remember { mutableFloatStateOf(initial[1]) }
    var brightness by remember { mutableFloatStateOf(initial[2]) }
    var hex by remember { mutableStateOf(style.color.removePrefix("#")) }
    val current = Color.hsv(hue, saturation, brightness)
    fun syncHex() {
        hex = (Color.hsv(hue, saturation, brightness).toArgb() and 0xffffff).toString(16).padStart(6, '0').uppercase()
    }
    val rainbow = remember { Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.progress_time_color)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaybackPreview(style.copy(color = if (hex.length == 6) "#$hex" else style.color))
                Box(Modifier.fillMaxWidth().height(150.dp)
                    .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))), MaterialTheme.shapes.small)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)), MaterialTheme.shapes.small)
                    .pickAt { x, y -> saturation = x; brightness = 1f - y; syncHex() }
                    .paletteMarker(saturation, 1f - brightness, current))
                Box(Modifier.fillMaxWidth().height(40.dp).pickAt { x, _ -> hue = x * 360f; syncHex() }
                    .padding(vertical = 11.dp).background(rainbow, CircleShape)
                    .paletteMarker(hue / 360f, 0.5f, Color.hsv(hue, 1f, 1f)))
                OutlinedTextField(value = hex, onValueChange = { input ->
                    val next = input.removePrefix("#").uppercase()
                    if (next.length <= 6 && next.all { it in "0123456789ABCDEF" }) {
                        hex = next
                        if (next.length == 6) {
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(android.graphics.Color.parseColor("#$next"), hsv)
                            if (hsv[1] > 0f) hue = hsv[0]
                            saturation = hsv[1]
                            brightness = hsv[2]
                        }
                    }
                }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("HEX") },
                    prefix = { Text("#") }, leadingIcon = { Box(Modifier.size(24.dp).background(current, CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) }, isError = hex.length != 6)
            }
        }, confirmButton = {
            TextButton(enabled = hex.length == 6, onClick = { save("#$hex") }) { Text(stringResource(android.R.string.ok)) }
        }, dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(android.R.string.cancel)) } })
}

private fun Modifier.pickAt(update: (Float, Float) -> Unit) = pointerInput(Unit) {
    fun select(point: Offset, bounds: IntSize) {
        update((point.x / bounds.width.coerceAtLeast(1)).coerceIn(0f, 1f),
            (point.y / bounds.height.coerceAtLeast(1)).coerceIn(0f, 1f))
    }
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        select(down.position, size)
        drag(down.id) { change ->
            change.consume()
            select(change.position, size)
        }
    }
}

private fun Modifier.paletteMarker(x: Float, y: Float, color: Color) = drawBehind {
    val point = Offset(size.width * x, size.height * y)
    drawCircle(Color.Black.copy(alpha = 0.45f), 11.dp.toPx(), point)
    drawCircle(color, 9.dp.toPx(), point)
    drawCircle(Color.White, 9.dp.toPx(), point, style = Stroke(2.dp.toPx()))
}

@Composable
private fun TimeSlider(title: String, key: String, value: Int, range: IntRange, unit: String, reset: (() -> Unit)? = null, change: (Int) -> Unit) {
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("$title · $value$unit", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (reset != null) {
            TextButton(enabled = value != 100, onClick = reset, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(stringResource(R.string.language_system))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = value > range.first, onClick = { update(value - 1); save() }) {
            Text("−", fontSize = 20.sp)
        }
        Slider(modifier = Modifier.weight(1f), value = value.toFloat(),
            steps = if (key == "progress_time_size") range.last - range.first - 1 else 0,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChange = { update(it.roundToInt()) }, onValueChangeFinished = { save() })
        IconButton(enabled = value < range.last, onClick = { update(value + 1); save() }) {
            Text("+", fontSize = 20.sp)
        }
    }
}
