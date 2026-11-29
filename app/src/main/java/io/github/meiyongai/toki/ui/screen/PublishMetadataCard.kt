package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch

private val metadataPalette = listOf("#80DEEA", "#FFD180", "#FFFFFF", "#000000", "#FF5252", "#FF4081", "#E040FB", "#7C4DFF", "#536DFE", "#448AFF", "#40C4FF", "#18FFFF", "#64FFDA", "#69F0AE", "#B2FF59", "#EEFF41", "#FFFF00", "#FFD740", "#FFAB40", "#FF6E40")

@Composable
internal fun PublishMetadataCard() {
    val context = LocalContext.current
    val zh = context.resources.configuration.locales[0].language == "zh"
    var enabled by remember { mutableStateOf(ConfigClient.getBoolean(context, "publish_metadata_enabled")) }
    var time by remember { mutableStateOf(ConfigClient.getString(context, "publish_time_color", "#80DEEA")!!) }
    var rainbow by remember { mutableStateOf(ConfigClient.getBoolean(context, "publish_metadata_rainbow")) }
    var previewOpacity by remember { mutableFloatStateOf(LayoutOpacityRegion.LEFT.factor(ConfigClient.snapshot())) }
    DisposableEffect(context) {
        val subscription = ConfigClient.addStateListener { previewOpacity = LayoutOpacityRegion.LEFT.factor(it) }
        onDispose { subscription.close() }
    }
    var choosing by remember { mutableStateOf(false) }
    fun choose() { choosing = true }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactPreferenceSwitch(title = if (zh) "显示发布信息" else "Publication metadata", checked = enabled,
                onCheckedChange = { enabled = it; ConfigClient.putBoolean(context, "publish_metadata_enabled", it) })
            if (enabled) {
                Text(if (zh) "首次开启需重启宿主。时间与地区合并显示，颜色可选炫彩字。透明度随左侧文案，前往“视频页面”统一设置。" else "Restart the host after first enabling. Timestamp and region share one style. Their opacity follows the left-side text; configure it in Video page.")
                SwatchChoice(if (zh) "时间与地区颜色" else "Timestamp and region color", time) { choose() }
                CompactPreferenceSwitch(title = if (zh) "炫彩字" else "Rainbow text", checked = rainbow, onCheckedChange = { rainbow = it; ConfigClient.putBoolean(context, "publish_metadata_rainbow", it) })
                Text(if (zh) "预览（示例时间）" else "Preview (example time)")
                Column(Modifier.alpha(previewOpacity)) {
                    Text("2026-11-28 12:30  ·  " + if (zh) "🇵🇭 菲律宾" else "🇵🇭 Philippines", color = Color(android.graphics.Color.parseColor(time)))
                }
            }
        }
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(if (zh) "选择颜色" else "Choose color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                metadataPalette.chunked(5).forEach { colors ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        colors.forEach { hex ->
                            Box(
                                Modifier.size(40.dp).clip(CircleShape)
                                    .background(Color(android.graphics.Color.parseColor(hex)))
                                    .clickable {
                                        time = hex
                                        ConfigClient.putString(context, "publish_time_color", hex)
                                        choosing = false
                                    }.semantics { contentDescription = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (time.equals(hex, true))
                                    Text("✓", color = if (hex == "#000000") Color.White else Color.Black)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { choosing = false }) { Text(if (zh) "取消" else "Cancel") }
        }
    )
}

@Composable
private fun SwatchChoice(label: String, hex: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(hex))))
        Column { Text(label); Text(hex, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
