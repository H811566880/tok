package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.provider.ConfigClient
import kotlin.math.roundToInt

/**
 * 分区滑块与百分比；松手保存，避免拖动时连续写入配置。
 * @param group 当前分区。
 * @return Unit。
 * Callers: LayoutCleanupSection。
 */
@Composable
internal fun LayoutOpacityControl(group: LayoutGroup) {
    LayoutOpacitySlider(group.opacityKey, group.opacityEnabledKey,
        stringResource(if (group == LayoutGroup.SIDE) R.string.layout_opacity else group.title)) {
        context, percent -> ConfigClient.putLayoutOpacity(context, group, percent)
    }
}

@Composable
private fun LayoutOpacitySlider(valueKey: String, enabledKey: String, title: String,
    save: (android.content.Context, Int) -> Unit) {
    val context = LocalContext.current
    val imported by ConfigClient.importedRevision.collectAsState()
    var percent by remember(valueKey, imported) {
        ConfigClient.init(context)
        mutableFloatStateOf(if (ConfigClient.getBoolean(enabledKey))
            checkNotNull(ConfigClient.getString(valueKey, "100")).toFloat() else 100f)
    }
    DisposableEffect(context, valueKey, enabledKey) {
        val subscription = ConfigClient.addStateListener { snapshot ->
            percent = if (snapshot?.boolean(enabledKey) == true)
                checkNotNull(snapshot.string(valueKey, "100")).toFloat() else 100f
        }
        onDispose { subscription.close() }
    }
    Column {
        Text("$title · ${percent.roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(modifier = Modifier.testTag("opacity:$valueKey"), value = percent, onValueChange = { percent = it }, valueRange = 0f..100f,
            onValueChangeFinished = { save(context, percent.roundToInt()) })
    }
}
