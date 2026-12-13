package io.github.meiyongai.toki.ui.screen

import androidx.compose.ui.viewinterop.AndroidView
import android.widget.TextView
import io.github.meiyongai.toki.hook.RegionIconSpan
import io.github.meiyongai.toki.hook.PublishMetadataSpectrum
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
import androidx.compose.ui.res.stringResource
import io.github.meiyongai.toki.R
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
            CompactPreferenceSwitch(title = stringResource(R.string.status_feature_publish_metadata), checked = enabled,
                onCheckedChange = { enabled = it; ConfigClient.putBoolean(context, "publish_metadata_enabled", it) })
            if (enabled) {
                var details by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.metadata_restart),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { details = !details }) {
                        Text(stringResource(if (details) R.string.metadata_hide else R.string.metadata_details),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (details) Text(
                    stringResource(R.string.metadata_opacity_help),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SwatchChoice(stringResource(R.string.metadata_color), time) { choose() }
                CompactPreferenceSwitch(title = stringResource(R.string.metadata_rainbow), checked = rainbow, onCheckedChange = { rainbow = it; ConfigClient.putBoolean(context, "publish_metadata_rainbow", it) })
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.metadata_opacity), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${opacity.roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(modifier = Modifier.testTag("opacity:publish_metadata_opacity"), value = opacity,
                    onValueChange = {
                        opacity = it
                        previewOpacity = it / 100f
                    }, valueRange = 0f..100f,
                    onValueChangeFinished = { ConfigClient.putString(context, "publish_metadata_opacity", opacity.roundToInt().toString()) })

                Text(stringResource(R.string.metadata_preview), style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                val description = stringResource(R.string.metadata_preview_opacity, (previewOpacity * 100).roundToInt())
                val region = java.util.Locale.forLanguageTag("und-PH").getDisplayCountry(context.resources.configuration.locales[0])
                Column(Modifier.testTag("publish-metadata-preview").semantics {
                    contentDescription = description
                }.alpha(previewOpacity)) {
                    var previewSpectrum by remember { mutableStateOf<PublishMetadataSpectrum?>(null) }
                    DisposableEffect(Unit) { onDispose { previewSpectrum?.close(); previewSpectrum = null } }
                    AndroidView(factory = { TextView(it).apply { textSize = 12f } }, update = { label ->
                        label.setTextColor(android.graphics.Color.parseColor(time))
                        label.text = android.text.SpannableStringBuilder("2026-11-28 12:30  ·  ")
                            .append(RegionIconSpan.decorate(label.context, "(PH) $region"))
                            .let { text ->
                                val spectrum = previewSpectrum ?: PublishMetadataSpectrum(label).also { previewSpectrum = it }
                                spectrum.decorate(text, rainbow)
                            }
                    })
                }
            }
        }
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(stringResource(R.string.metadata_choose_color)) },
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
            TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.common_cancel)) }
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
