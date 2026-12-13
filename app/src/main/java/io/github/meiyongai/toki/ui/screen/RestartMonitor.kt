package io.github.meiyongai.toki.ui.screen

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import io.github.meiyongai.toki.ui.HostRestartResult

/** 仅保存各宿主最近一次快捷重启的结果，不保存命令和输出。 */
internal object RestartMonitor {
    private fun boot(context: Context) = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    fun track(context: Context, host: String, execute: () -> HostRestartResult): HostRestartResult {
        val prefs = context.getSharedPreferences("restart_status", Context.MODE_PRIVATE)
        val start = SystemClock.elapsedRealtime()
        val boot = boot(context)
        prefs.edit().putLong(host, start).putInt("boot:$host", boot).remove("ok:$host").apply()
        val result = try {
            execute()
        } catch (error: RuntimeException) {
            prefs.edit().putBoolean("ok:$host", false).apply()
            throw error
        }
        prefs.edit().putBoolean("ok:$host", result.success).apply()
        return result
    }

    fun read(context: Context, report: HookProcessReport): HookVisualState {
        val host = report.process
        val prefs = context.getSharedPreferences("restart_status", Context.MODE_PRIVATE)
        if (!prefs.contains("ok:$host")) return HookVisualState.PENDING
        val boot = boot(context)
        if (boot < 0 || prefs.getInt("boot:$host", -1) != boot) return HookVisualState.PENDING
        return evaluate(prefs.getBoolean("ok:$host", false), prefs.getLong(host, -1), report.started)
    }

    fun evaluate(success: Boolean, attempt: Long, started: Long?): HookVisualState = when {
        !success -> HookVisualState.ISSUE
        started == null || attempt < 0 || started - attempt !in 1L..60_000L -> HookVisualState.PENDING
        else -> HookVisualState.NORMAL
    }
}
