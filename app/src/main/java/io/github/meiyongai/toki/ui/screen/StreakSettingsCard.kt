package io.github.meiyongai.toki.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.ui.component.CompactPreferenceSwitch

/** Uses the same validated configuration as the host; composition never writes defaults. */
@Composable
internal fun StreakSettingsCard() {
    val context = LocalContext.current
    var enabled by remember(context) { mutableStateOf(ConfigClient.getBoolean(context, "streak_enabled")) }
    DisposableEffect(context) {
        val subscription = ConfigClient.addStateListener { snapshot ->
            enabled = snapshot?.boolean("streak_enabled") == true
        }
        onDispose { subscription.close() }
    }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            CompactPreferenceSwitch(
                title = context.getString(R.string.feature_streak),
                summary = context.getString(R.string.feature_streak_summary),
                checked = enabled,
                onCheckedChange = { ConfigClient.putBoolean(context, "streak_enabled", it) }
            )
        }
    }
}
