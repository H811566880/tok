package io.github.meiyongai.toki.ui.screen

import androidx.compose.ui.viewinterop.AndroidView
import android.widget.TextView
import io.github.meiyongai.toki.hook.RegionIconSpan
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
import androidx.compose.ui.platform.testTag
import kotlin.math.roundToInt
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
    var opacity by remember { mutableFloatStateOf(LayoutOpacityRegion.LEFT.percent(ConfigClient.snapshot()).toFloat()) }
    var previewOpacity by remember { mutableFloatStateOf(LayoutOpacityRegion.LEFT.factor(ConfigClient.snapshot())) }
    DisposableEffect(context) {
        val subscription = ConfigClient.addStateListener { snapshot ->
            enabled = snapshot?.boolean("publish_metadata_enabled") == true
            time = snapshot?.string("publish_time_color", "#80DEEA") ?: "#80DEEA"
            rainbow = snapshot?.boolean("publish_metadata_rainbow") == true
            opacity = LayoutOpacityRegion.LEFT.percent(snapshot).toFloat()
            previewOpacity = LayoutOpacityRegion.LEFT.factor(snapshot)
        }
        onDispose { subscription.close() }
    }
    var choosing by remember { mutableStateOf(false) }
    fun choose() { choosing = true }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactPreferenceSwitch(title = if (zh) "显示发布信息" else "Publication metadata", checked = enabled,
                onCheckedChange = { enabled = it; ConfigClient.putBoolean(context, "publish_metadata_enabled", it) })
            if (enabled) {
                Text(if (zh) "首次开启需重启宿主。模块生成的时间与地区合并显示，时间与国名可选颜色与炫彩字，真实国旗始终保留原色；下方透明度共用于昵称、文案和模块时间与地区，不影响原生灰色时间或右侧控件。" else "Restart the host after first enabling. Module-generated timestamp and country names share color and rainbow styling; real flags always retain their original colors. The slider adjusts nickname, description and module timestamp/region, excluding native gray time and right-side controls.")
                SwatchChoice(if (zh) "模块时间与地区颜色" else "Module timestamp and region color", time) { choose() }
                CompactPreferenceSwitch(title = if (zh) "炫彩字" else "Rainbow text", checked = rainbow, onCheckedChange = { rainbow = it; ConfigClient.putBoolean(context, "publish_metadata_rainbow", it) })
                Text(if (zh) "昵称、文案与模块时间、地区共用透明度：${opacity.roundToInt()}%" else "Nickname, description and module timestamp/region opacity: ${opacity.roundToInt()}%")
                Slider(modifier = Modifier.testTag("opacity:publish_metadata_opacity"), value = opacity,
                    onValueChange = {
                        opacity = it
                        previewOpacity = it / 100f
                    }, valueRange = 0f..100f,
                    onValueChangeFinished = { ConfigClient.putString(context, "publish_metadata_opacity", opacity.roundToInt().toString()) })
                Text(if (zh) "昵称、文案与模块生成的时间、地区共用透明度；独立于“视频页面”总透明度，不与其相乘。原生灰色时间及点赞、评论、收藏、分享等控件仍跟随视频页面总透明度。颜色与炫彩字仅影响模块时间与国名；国旗保持原色并跟随透明度。" else "Nickname, description and module-generated timestamp/region share opacity, independently of Video page global opacity; the two are not multiplied. Native gray time, likes, comments, favorites and share still follow Video page global opacity. Color and rainbow styling affect only module timestamp and country names; flags keep their original colors and follow opacity.")
                Text(if (zh) "预览（示例时间）" else "Preview (example time)")
                Column(Modifier.testTag("publish-metadata-preview").semantics {
                    contentDescription = "Preview opacity: ${(previewOpacity * 100).roundToInt()}%"
                }.alpha(previewOpacity)) {
                    AndroidView(factory = { TextView(it).apply { textSize = 16f } }, update = { label ->
                        label.setTextColor(android.graphics.Color.parseColor(time))
                        label.text = android.text.SpannableStringBuilder("2026-11-28 12:30  ·  ")
                            .append(RegionIconSpan.decorate(label.context, if (zh) "（PH）菲律宾" else "(PH) Philippines"))
                            .let { text ->
                                if (rainbow) {
                                    val colors = intArrayOf(0xFFFF0000.toInt(), 0xFFFF9800.toInt(), 0xFFFFFF00.toInt(),
                                        0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFE040FB.toInt())
                                    for (i in 0 until text.length) text.setSpan(android.text.style.ForegroundColorSpan(colors[i % colors.size]),
                                        i, i + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                }
                                text
                            }
                    })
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
