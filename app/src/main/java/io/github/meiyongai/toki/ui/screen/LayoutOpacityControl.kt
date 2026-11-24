package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import kotlin.math.roundToInt

/** 显示分区或控件的不透明度，松手时统一保存。Callers: LayoutCleanupSection。 */
@Composable
internal fun LayoutOpacityControl(key: String, enabledKey: String, title: String) {
    val context = LocalContext.current
    val opacity = stringResource(R.string.layout_opacity)
    var percent by remember(key) {
        mutableFloatStateOf(
            if (ConfigClient.getBoolean(context, enabledKey)) {
                checkNotNull(ConfigClient.getString(context, key, "100")).toFloat()
            } else 100f
        )
    }
    Column {
        Text("$opacity · ${percent.roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = percent,
            onValueChange = { percent = it },
            modifier = Modifier.semantics { contentDescription = "$title · $opacity" },
            valueRange = 0f..100f,
            onValueChangeFinished = {
                ConfigClient.putLayoutOpacity(context, key, enabledKey, percent.roundToInt())
            }
        )
    }
}
