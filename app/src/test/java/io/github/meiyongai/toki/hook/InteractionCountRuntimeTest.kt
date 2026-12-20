package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.app.AppComponentFactory
import android.os.Looper
import android.view.View
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModuleInterface
import io.github.meiyongai.toki.provider.*
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Mirrors DEX-asserted U1, accessor/helper and late onViewCreated contracts; executes production registration. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class InteractionCountRuntimeTest {
    private val hooks = mutableMapOf<Method, XposedInterface.Hooker>()
    class Stats(var likes: Long, var comments: Long, var favorites: Long, var shares: Long) {
        fun getDiggCount() = likes
        fun getCommentCount() = comments
        fun getCollectCount() = favorites
        fun getShareCount() = shares
    }
    class Aweme(val statistics: Stats)
    class Params(val aweme: Aweme)
    class Helper { @JvmField var LJFF: TextView? = null; @JvmField var LJI: TextView? = null }
    open class Control {
        val helper = Helper()
        var native: TextView? = null
        fun bo(): View = native ?: View(RuntimeEnvironment.getApplication())
        open fun U1(item: Any) { item as Params; native?.text = "15.4万" }
        open fun onViewCreated(view: View) { native = view as TextView; helper.LJFF = native; helper.LJI = native }
    }
    class Like : Control() { fun bs() = helper; override fun U1(item: Any) = super.U1(item); override fun onViewCreated(view: View) = super.onViewCreated(view) }
    class Comment : Control() { fun bs() = native; override fun U1(item: Any) = super.U1(item); override fun onViewCreated(view: View) = super.onViewCreated(view) }
    class Favorite : Control() { fun Yr() = helper; override fun U1(item: Any) = super.U1(item); override fun onViewCreated(view: View) = super.onViewCreated(view) }
    class Share : Control() { fun js() = helper; override fun U1(item: Any) = super.U1(item); override fun onViewCreated(view: View) = super.onViewCreated(view) }
    private val hostLoader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.aweme.feed.model.Aweme" -> Aweme::class.java
            "com.ss.android.ugc.aweme.feed.model.AwemeStatistics" -> Stats::class.java
            else -> InteractionCountContract.specs.indexOfFirst { it.className == name }.let {
                if (it < 0) super.loadClass(name) else listOf(Like::class.java, Comment::class.java, Favorite::class.java, Share::class.java)[it]
            }
        }
    }
    @Before @After fun reset() {
        shadowOf(Looper.getMainLooper()).idle()
        InteractionCountLabels.clear()
        fun field(c: Class<*>, n: String) = c.getDeclaredField(n).apply { isAccessible = true }
        val resources = field(HookRuntime::class.java, "resources").get(null) as MutableMap<*, *>
        resources.values.forEach { row -> (row as List<*>).asReversed().forEach { (it as AutoCloseable).close() } }
        for (n in listOf("resources", "handles", "scopes")) (field(HookRuntime::class.java,n).get(null) as MutableMap<*, *>).clear()
        for (n in listOf("listeners","stateListeners")) (field(ConfigClient::class.java,n).get(null) as MutableCollection<*>).clear()
        for (n in listOf("initialized","host")) field(ConfigClient::class.java,n).set(null,false)
        for (n in listOf("connectionChanged","hostSessionTransform","effectiveCache")) field(ConfigClient::class.java,n).set(null,null)
        val store = field(ConfigClient::class.java,"store").get(null)
        for (n in listOf("current","syncError","local","remote")) field(ConfigStore::class.java,n).set(store,null)
        for (n in listOf("isReady","host")) field(ConfigStore::class.java,n).set(store,false)
        hooks.clear()
        for (n in listOf("verifiedIdentity", "lastIdentity", "observedIdentity"))
            field(HostSymbols::class.java, n).set(null, null)
    }
    private fun invoke(owner: Control, name: String, vararg args: Any) {
        val method = owner.javaClass.declaredMethods.single { it.name == name }
        val hook = checkNotNull(hooks[method])
        val chain = Proxy.newProxyInstance(XposedInterface.Chain::class.java.classLoader, arrayOf(XposedInterface.Chain::class.java)) { _, m, _ ->
            when (m.name) {
                "getThisObject" -> owner
                "getArgs" -> args.toList()
                "proceed" -> method.invoke(owner, *args)
                else -> throw AssertionError(m.name)
            }
        } as XposedInterface.Chain
        hook.intercept(chain)
    }
    @Test fun realStartupGateAndInstalledCallbacksSurviveLateViewsHostWritesAndReenable() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("counts-runtime", Context.MODE_PRIVATE)
        prefs.edit().clear().putInt(ConfigStore.PROTOCOL,1).putLong(ConfigStore.REVISION,1).putBoolean("interaction_counts_enabled",true).commit()
        val framework = Proxy.newProxyInstance(XposedInterface::class.java.classLoader, arrayOf(XposedInterface::class.java)) { _, m, args ->
            when (m.name) {
                "getRemotePreferences" -> prefs
                "log" -> null
                "hook" -> {
                    val executable = args!![0] as Executable
                    Proxy.newProxyInstance(m.returnType.classLoader, arrayOf(m.returnType)) { builder, option, options ->
                        when {
                            option.name == "intercept" -> {
                                if (executable is Method) hooks[executable] = options!![0] as XposedInterface.Hooker
                                Proxy.newProxyInstance(option.returnType.classLoader, arrayOf(option.returnType)) { _, handle, _ ->
                                    when (handle.name) { "unhook" -> null; "getExecutable" -> executable; else -> throw AssertionError(handle.name) }
                                }
                            }
                            option.returnType.isInstance(builder) -> builder
                            else -> throw AssertionError(option.name)
                        }
                    }
                }
                else -> throw AssertionError(m.name)
            }
        } as XposedInterface
        val module = TokiModule().apply {
            attachFramework(framework) {}
            onModuleLoaded(object : XposedModuleInterface.ModuleLoadedParam {
                override fun isSystemServer() = false
                override fun getProcessName() = TokiModule.PKG_TIKTOK_GLOBAL
            })
        }
        module.onPackageReady(object : XposedModuleInterface.PackageReadyParam {
            override fun getPackageName() = TokiModule.PKG_TIKTOK_GLOBAL
            override fun isFirstPackage() = true
            override fun getApplicationInfo(): ApplicationInfo = throw AssertionError("counts must not scan APK")
            override fun getDefaultClassLoader() = hostLoader
            override fun getClassLoader() = hostLoader
            override fun getAppComponentFactory(): AppComponentFactory = throw AssertionError()
        })
        for (type in listOf(Like::class.java, Comment::class.java, Favorite::class.java, Share::class.java)) {
            assertTrue(type.name, hooks.containsKey(type.getDeclaredMethod("U1", Any::class.java)))
            assertTrue(type.name, hooks.containsKey(type.getDeclaredMethod("onViewCreated", View::class.java)))
        }
        val expected = listOf("154321", "2789", "45678", "13321")
        val changed = listOf("154329", "2792", "45689", "13327")
        val rebound = listOf("9876543210", "4567", "89123", "105432")
        for ((index, owner) in listOf(Like(), Comment(), Favorite(), Share()).withIndex()) {
            // Every model has four different counts: the wrong getter must fail visibly.
            val stats = Stats(154321L, 2789L, 45678L, 13321L)
            val params = Params(Aweme(stats))
            invoke(owner, "U1", params) // Bind arrives before native text field is initialized.
            val text = TextView(RuntimeEnvironment.getApplication()).apply { this.text = "15.4万" }
            invoke(owner, "onViewCreated", text)
            assertEquals(expected[index], text.text.toString())
            // Updating only unrelated counters must not change this control's raw value.
            if (index != 0) stats.likes = 999991L
            if (index != 1) stats.comments = 88882L
            if (index != 2) stats.favorites = 77773L
            if (index != 3) stats.shares = 66664L
            text.text = "20.0万"
            assertEquals(expected[index], text.text.toString())
            when (index) {
                0 -> stats.likes = 154329L
                1 -> stats.comments = 2792L
                2 -> stats.favorites = 45689L
                3 -> stats.shares = 13327L
            }
            text.text = "15.5万" // Late state observer must not win over the exact count.
            assertEquals(changed[index], text.text.toString())
            prefs.edit().putLong(ConfigStore.REVISION,index * 3L + 2).putBoolean("interaction_counts_enabled",false).commit()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("15.5万", text.text.toString())
            text.text = "15.6万"
            prefs.edit().putLong(ConfigStore.REVISION,index * 3L + 3).putBoolean("interaction_counts_enabled",true).commit()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(changed[index], text.text.toString())
            invoke(owner, "U1", Params(Aweme(Stats(9876543210L, 4567L, 89123L, 105432L))))
            assertEquals(rebound[index], text.text.toString())
            InteractionCountLabels.clear()
            assertEquals("15.4万", text.text.toString())
        }
    }
    @Test fun countsStartupGateRemainsExplicitAndDoesNotPiggybackOnMetadata() {
        fun config(enabled: Boolean) = ConfigSnapshot(mapOf("interaction_counts_enabled" to enabled), 1)
        val plan = HostFeaturePlan(config(true))
        assertTrue("InteractionCountHook" in plan.processIndependentFeatures)
        assertFalse("InteractionCountHook" in plan.directHostFeatures)
        assertFalse(plan.requiresScan)
        assertFalse(plan.apply(config(false)).boolean("interaction_counts_enabled"))
        assertTrue(plan.apply(config(true)).boolean("interaction_counts_enabled"))
        val off = HostFeaturePlan(config(false))
        assertFalse(off.apply(config(true)).boolean("interaction_counts_enabled"))
        assertTrue(off.requiresRestart("InteractionCountHook", config(true)))
    }
}
