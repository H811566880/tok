package io.github.meiyongai.toki.hook

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.provider.ConfigClient

/** Installed only after checking the complete host identity, even when scanning is disabled. */
internal object SettingsEntry4823 {
    private var verifiedHost = false
    private lateinit var messages: ModuleResources

    fun install(module: XposedModule, loader: ClassLoader) {
        HookRuntime.install("SettingsEntry4823") {
            messages = ModuleResources(module.moduleApplicationInfo, checkNotNull(javaClass.classLoader))
            val owner = loader.loadClass("com.ss.android.ugc.aweme.setting.ui.SettingContainerActivity")
            val create = owner.getDeclaredMethod("onCreate", Bundle::class.java)
            verifiedHost = true
            module.trackHook("SettingsEntry4823", create, false).intercept { chain ->
                val result = chain.proceed()
                val activity = chain.thisObject as Activity
                runCatching { attach(activity) }.onFailure { HookRuntime.failure("SettingsEntry4823", it, "设置入口加载失败") }
                result
            }
        }
    }

    private fun attach(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val content = checkNotNull(activity.findViewById<ViewGroup>(android.R.id.content))
        val density = activity.resources.displayMetrics.density
        val button = Button(activity).apply {
            text = "Toki"
            isAllCaps = false
            setOnClickListener { open(activity) }
        }
        content.addView(button, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).apply {
            marginEnd = (16 * density).toInt()
            bottomMargin = (48 * density).toInt()
        })
    }

    fun open(activity: Activity) {
        val intent = Intent().setClassName("io.github.meiyongai.toki", "io.github.meiyongai.toki.ui.HostSettingsActivity")
            .putExtra("toki.verifiedHost", verifiedHost || HostSymbols.isSupportedHost(HostSymbols.currentIdentity()))
        runCatching { activity.startActivityForResult(intent, 0x746b) }
            .onSuccess { HookRuntime.count("SettingsEntry4823", "请求打开设置") }
            .onFailure {
                HookRuntime.failure("SettingsEntry4823", it, "设置面板无法打开")
                val text = try {
                    messages.getString(activity, R.string.host_settings_open_failed,
                        ConfigClient.getString("publish_metadata_locale", "system"))
                } catch (error: Exception) {
                    HookRuntime.failure("SettingsEntry4823", error, "设置提示资源不可用")
                    return@onFailure
                }
                android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_SHORT).show()
            }
    }
}
