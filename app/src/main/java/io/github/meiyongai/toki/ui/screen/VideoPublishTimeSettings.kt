package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.model.VideoPublishTime
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.ui.component.SwitchPreferenceItem
import kotlin.math.roundToInt

@Composable
internal fun VideoPublishTimeSettings() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ConfigClient.getBoolean(context, VideoPublishTime.ENABLED)) }
    var editing by remember { mutableStateOf(false) }
    SwitchPreferenceItem(
        title = stringResource(R.string.feature_video_publish_time),
        summary = stringResource(R.string.feature_video_publish_time_summary),
        checked = enabled,
        shape = RoundedCornerShape(16.dp),
        onCheckedChange = {
            enabled = it
            ConfigClient.putBoolean(context, VideoPublishTime.ENABLED, it)
        }
    )
    if (enabled) {
        TextButton(onClick = { editing = true }) { Text(stringResource(R.string.video_publish_time_style)) }
    }
    if (!enabled || !editing) return

    val stored = remember { ConfigClient.getString(context, VideoPublishTime.COLOR) }
    var rainbow by remember { mutableStateOf(stored == VideoPublishTime.RAINBOW) }
    var color by remember { mutableStateOf(stored?.takeIf(VideoPublishTime::isSolidColor) ?: VideoPublishTime.DEFAULT_COLOR) }
    var size by remember { mutableStateOf(VideoPublishTime.size(ConfigClient.getString(context, VideoPublishTime.SIZE)).toFloat()) }
    val valid = VideoPublishTime.isSolidColor(color.trim())
    val sizes = VideoPublishTime.sizes
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text(stringResource(R.string.video_publish_time_style)) },
        text = {
            Column {
                SwitchPreferenceItem(
                    title = stringResource(R.string.video_publish_time_rainbow),
                    checked = rainbow,
                    onCheckedChange = { rainbow = it },
                    shape = RoundedCornerShape(12.dp)
                )
                if (!rainbow) {
                    OutlinedTextField(
                        value = color,
                        onValueChange = { color = it },
                        label = { Text(stringResource(R.string.video_publish_time_color)) },
                        isError = !valid,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    stringResource(R.string.video_publish_time_size, size.roundToInt()),
                    modifier = Modifier.padding(top = 12.dp)
                )
                Slider(
                    value = size,
                    onValueChange = { size = it },
                    valueRange = sizes.first.toFloat()..sizes.last.toFloat(),
                    steps = sizes.last - sizes.first - 1
                )
            }
        },
        confirmButton = {
            TextButton(enabled = rainbow || valid, onClick = {
                ConfigClient.putStrings(context, mapOf(
                    VideoPublishTime.COLOR to if (rainbow) VideoPublishTime.RAINBOW else color.trim(),
                    VideoPublishTime.SIZE to size.roundToInt().toString()
                ))
                editing = false
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { editing = false }) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}
