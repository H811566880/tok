package io.github.meiyongai.toki.ui.screen

import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.meiyongai.toki.R
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch

@Composable
internal fun InteractionCountsCard() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ConfigClient.getBoolean(context, "interaction_counts_enabled")) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            CompactPreferenceSwitch(title = stringResource(R.string.status_feature_interaction_counts), checked = enabled,
                onCheckedChange = { enabled = it; ConfigClient.putBoolean(context, "interaction_counts_enabled", it) })
        }
    }
}
