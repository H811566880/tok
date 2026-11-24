package io.github.meiyongai.toki.ui.screen

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.model.AuthorLocationDisplayMode
import io.github.meiyongai.toki.provider.ConfigClient

@Composable
internal fun AuthorLocationDisplayModeSetting() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val systemLocales = Resources.getSystem().configuration.locales
    val strings = remember(context, configuration, systemLocales) {
        context.createConfigurationContext(Configuration(configuration).apply {
            setLocales(systemLocales)
        }).resources
    }
    var mode by remember {
        mutableStateOf(AuthorLocationDisplayMode.fromStored(ConfigClient.getString(context, AuthorLocationDisplayMode.KEY)))
    }
    var expanded by remember { mutableStateOf(false) }

    fun label(option: AuthorLocationDisplayMode): String = strings.getString(when (option) {
        AuthorLocationDisplayMode.CODE_FLAG -> R.string.author_region_code_flag
        AuthorLocationDisplayMode.ONLY_FLAG -> R.string.author_region_only_flag
    })

    Column {
        Text(strings.getString(R.string.author_region_display_mode), style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(label(mode))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (option in AuthorLocationDisplayMode.entries) {
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        onClick = {
                            ConfigClient.putString(context, AuthorLocationDisplayMode.KEY, option.name)
                            mode = option
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
