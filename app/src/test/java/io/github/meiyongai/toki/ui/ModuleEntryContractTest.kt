package io.github.meiyongai.toki.ui

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 验证正式版基线的无桌面入口约束及独立的 LSPosed 设置入口。 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28, 35])
class ModuleEntryContractTest {
    @Test
    fun moduleSettingsRemainExportedWithoutLauncherEntry() {
        val context = RuntimeEnvironment.getApplication()
        val settings = Intent(Intent.ACTION_MAIN)
            .addCategory("de.robv.android.xposed.category.MODULE_SETTINGS")
            .setPackage(context.packageName)
        val matches = context.packageManager.queryIntentActivities(settings, 0)
        assertEquals(1, matches.size)
        val activity = matches.single().activityInfo
        assertEquals(MainActivity::class.java.name, activity.name)
        assertTrue(activity.enabled)
        assertTrue(activity.exported)

        val launcher = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
        assertTrue(context.packageManager.queryIntentActivities(launcher, 0).isEmpty())
        assertNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        val televisionLauncher = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            .setPackage(context.packageName)
        assertTrue(context.packageManager.queryIntentActivities(televisionLauncher, 0).isEmpty())
        assertTrue(context.applicationInfo.icon != 0)
        assertEquals("TokX", context.applicationInfo.loadLabel(context.packageManager).toString())
    }
}
