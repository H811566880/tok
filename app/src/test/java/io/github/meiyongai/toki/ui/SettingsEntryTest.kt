package io.github.meiyongai.toki.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28, 35])
class SettingsEntryTest {
    @Test fun noLauncherEvenWhenIncludingDisabledComponents() {
        val app = RuntimeEnvironment.getApplication()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(app.packageName)
        assertTrue(app.packageManager.queryIntentActivities(launcher, PackageManager.MATCH_DISABLED_COMPONENTS).isEmpty())
    }

    @Test fun moduleAndEmbeddedSettingsRemainAvailable() {
        val app = RuntimeEnvironment.getApplication()
        val pm = app.packageManager
        val settings = Intent(Intent.ACTION_MAIN).addCategory("de.robv.android.xposed.category.MODULE_SETTINGS")
            .setPackage(app.packageName)
        val main = pm.queryIntentActivities(settings, 0).single().activityInfo
        assertEquals(MainActivity::class.java.name, main.name)
        assertTrue(main.enabled && main.exported)
        val embedded = pm.getActivityInfo(ComponentName(app, HostSettingsActivity::class.java), 0)
        assertTrue(embedded.enabled && embedded.exported)
    }
}
