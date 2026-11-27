package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.R
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
internal fun FeedPublishTimeFormatDialog(
    initialFormat: String,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val strings = LocalContext.current.resources
    var value by remember(initialFormat) { mutableStateOf(initialFormat) }
    val valid = value.isNotBlank() && value.length <= 64 && runCatching {
        SimpleDateFormat(value, Locale.ROOT)
    }.isSuccess && value.any { it in "yYMLdDEecahHKkmsSzZXx" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.getString(R.string.feature_feed_publish_time_format)) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.getString(R.string.feature_feed_publish_time_format)) },
                    placeholder = { Text("yyyy-MM-dd HH:mm:ss") },
                    isError = !valid
                )
                Text(strings.getString(R.string.feature_feed_publish_time_format_hint), Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { Button(onClick = { onSaved(value.trim()) }, enabled = valid) { Text(strings.getString(R.string.common_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.getString(R.string.common_cancel)) } }
    )
}

@Composable
internal fun FeedPublishTimeColorDialog(
    initialColor: String,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val strings = LocalContext.current.resources
    var value by remember(initialColor) { mutableStateOf(initialColor) }
    val valid = Regex("#[0-9a-fA-F]{6}").matches(value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.getString(R.string.feature_feed_publish_time_color)) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.getString(R.string.feature_feed_publish_time_color)) },
                    placeholder = { Text("#FF3B5C") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
                    isError = !valid
                )
                Text(strings.getString(if (valid) R.string.feature_feed_publish_time_color_hint else R.string.feature_feed_publish_time_color_invalid), Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { Button(onClick = { onSaved(value.uppercase(Locale.ROOT)) }, enabled = valid) { Text(strings.getString(R.string.common_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.getString(R.string.common_cancel)) } }
    )
}
