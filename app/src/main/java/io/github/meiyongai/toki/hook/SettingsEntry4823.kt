package io.github.meiyongai.toki.hook

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import io.github.libxposed.api.XposedModule

/** Add a task-local panel entry only to the 48.2.3 settings container. */
internal object SettingsEntry4823 {
    fun install(module: XposedModule, loader: ClassLoader) {
        HookRuntime.install("SettingsEntry4823") {
            val owner = loader.loadClass("com.ss.android.ugc.aweme.setting.ui.SettingContainerActivity")
            val create = owner.getDeclaredMethod("onCreate", Bundle::class.java)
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
            .putExtra("toki.verified4823", HostSymbols.currentIdentity() == HostSymbols.HOST_4823_IDENTITY)
        runCatching { activity.startActivityForResult(intent, 0x746b) }
            .onSuccess { HookRuntime.count("SettingsEntry4823", "请求打开设置") }
            .onFailure {
                HookRuntime.failure("SettingsEntry4823", it, "设置面板无法打开")
                android.widget.Toast.makeText(activity, "无法打开 Toki 设置", android.widget.Toast.LENGTH_SHORT).show()
            }
    }
}
