package io.github.meiyongai.toki.ui.screen

import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch

@Composable
internal fun InteractionCountsCard() {
    val context = LocalContext.current
    val zh = context.resources.configuration.locales[0].language == "zh"
    var enabled by remember { mutableStateOf(ConfigClient.getBoolean(context, "interaction_counts_enabled")) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            CompactPreferenceSwitch(title = if (zh) "右侧互动数字" else "Exact right-side counts", checked = enabled,
                onCheckedChange = { enabled = it; ConfigClient.putBoolean(context, "interaction_counts_enabled", it) })
        }
    }
}
