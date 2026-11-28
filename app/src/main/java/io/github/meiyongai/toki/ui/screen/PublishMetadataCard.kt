package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch

@Composable
internal fun PublishMetadataCard() {
    val context = LocalContext.current
    val zh = context.resources.configuration.locales[0].language == "zh"
    var enabled by remember { mutableStateOf(ConfigClient.getBoolean(context, "publish_metadata_enabled")) }
    var time by remember { mutableStateOf(ConfigClient.getString(context, "publish_time_color", "#80DEEA")!!) }
    var place by remember { mutableStateOf(ConfigClient.getString(context, "publish_location_color", "#FFD180")!!) }
    var opacity by remember { mutableStateOf(ConfigClient.getString(context, "publish_metadata_opacity", "100")!!.toFloat()) }
    val valid = { s: String -> s.matches(Regex("#[0-9a-fA-F]{6}")) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactPreferenceSwitch(title = if (zh) "显示发布信息" else "Publication metadata", checked = enabled,
                onCheckedChange = { enabled = it; ConfigClient.putBoolean(context, "publish_metadata_enabled", it) })
            if (enabled) {
                Text(if (zh) "首次开启需重启宿主。时间按本地时区显示；当前版本未提供已验证的发布地点。" else "Restart the host after first enabling. Time uses the local timezone; publication location is unavailable.")
                OutlinedTextField(value = time, onValueChange = { time = it; if (valid(it)) ConfigClient.putString(context, "publish_time_color", it) },
                    label = { Text(if (zh) "时间颜色 #RRGGBB" else "Time color #RRGGBB") }, isError = !valid(time), singleLine = true)
                OutlinedTextField(value = place, onValueChange = { place = it; if (valid(it)) ConfigClient.putString(context, "publish_location_color", it) },
                    label = { Text(if (zh) "地点颜色 #RRGGBB" else "Location color #RRGGBB") }, isError = !valid(place), singleLine = true)
                Text((if (zh) "发布信息不透明度：" else "Metadata opacity: ") + "${opacity.toInt()}%")
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0f..100f,
                    onValueChangeFinished = { ConfigClient.putString(context, "publish_metadata_opacity", opacity.toInt().toString()) })
                Text(if (zh) "预览（示例时间）" else "Preview (example time)")
                Column(Modifier.alpha(opacity / 100f)) {
                    Text("2026-11-28 12:30", color = Color(android.graphics.Color.parseColor(if (valid(time)) time else "#80DEEA")))
                    Text(if (zh) "发布地点不可用" else "Publication location unavailable", color = Color(android.graphics.Color.parseColor(if (valid(place)) place else "#FFD180")))
                }
            }
        }
    }
}
