package io.github.meiyongai.toki.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.util.LSPosedStatusHelper

/** Task-local sheet. Preferences never leave the module's own writer process. */
class HostSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host = callingPackage
        if (host == null || host !in setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")) {
            finish()
            return
        }
        ConfigClient.init(applicationContext)
        LSPosedStatusHelper.init()
        setContent {
            LocalizedTokiApp {
                TokiAppTheme {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Surface(Modifier.fillMaxWidth().fillMaxHeight(.93f),
                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
                            MainAppScreen(hostPackage = host, onHostRestarted = { finish() })
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isFinishing) {
            val prefs = getSharedPreferences("host_settings_entry", MODE_PRIVATE)
            if (!prefs.getBoolean("opened", false)) {
                LauncherIconController.setIconHidden(this, true)
                prefs.edit().putBoolean("opened", true).apply()
            }
        }
    }
}
