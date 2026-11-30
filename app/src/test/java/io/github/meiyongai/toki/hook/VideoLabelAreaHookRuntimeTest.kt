package io.github.meiyongai.toki.hook

import android.app.Application
import android.app.AppComponentFactory
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModuleInterface
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Executes captured production registrations and callbacks against a narrow host fixture. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class VideoLabelAreaHookRuntimeTest {
    private val callbacks = mutableMapOf<Method, XposedInterface.Hooker>()
    open class ReusedUISlotAssem {
        private var content: View? = null
        fun getContentView(): View? = content
        fun installContent(value: View?) { content = value }
    }
    open class BaseFeedMultiTagAssem : ReusedUISlotAssem()
    class VideoItemParams
    class Holder(context: Context) : FrameLayout(context)
    class Owner : BaseFeedMultiTagAssem() {
        fun contentLayoutId(): Int = VideoLabelAreaContract.LAYOUT_ID
        fun onViewCreated(view: View) { installContent(view) }
        fun U1(item: Any) { Vr(item as VideoItemParams) }
        fun Vr(item: VideoItemParams) = Unit
        fun unBind() = installContent(null)
        fun onDestroyView() = installContent(null)
        fun onHostDestroy() = installContent(null)
    }
    private val hostLoader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = when (name) {
            VideoLabelAreaContract.OWNER -> Owner::class.java
            VideoLabelAreaContract.SLOT_BASE -> ReusedUISlotAssem::class.java
            VideoLabelAreaContract.HOLDER -> Holder::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> VideoItemParams::class.java
            else -> super.loadClass(name)
        }
    }

    @Before @After fun reset() {
        shadowOf(Looper.getMainLooper()).idle()
        val field = HookRuntime::class.java.getDeclaredField("resources").apply { isAccessible = true }
        val resources = field.get(null) as MutableMap<*, *>
        resources.values.toList().forEach { (it as List<*>).asReversed().forEach { item -> (item as AutoCloseable).close() } }
        for (name in listOf("resources", "handles", "scopes"))
            HookRuntime::class.java.getDeclaredField(name).apply { isAccessible = true }.get(null).let { (it as MutableMap<*, *>).clear() }
        for (name in listOf("listeners", "stateListeners"))
            ConfigClient::class.java.getDeclaredField(name).apply { isAccessible = true }.get(null).let { (it as MutableCollection<*>).clear() }
        for (name in listOf("initialized", "host")) ConfigClient::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache"))
            ConfigClient::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, null)
        val store = ConfigClient::class.java.getDeclaredField("store").apply { isAccessible = true }.get(null)
        for (name in listOf("current", "syncError", "local", "remote")) ConfigStore::class.java.getDeclaredField(name).apply { isAccessible = true }.set(store, null)
        for (name in listOf("isReady", "host")) ConfigStore::class.java.getDeclaredField(name).apply { isAccessible = true }.set(store, false)
        callbacks.clear()
    }

    private fun fixture(enabled: Boolean): Pair<TokiModule, android.content.SharedPreferences> {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("video-label-runtime", Context.MODE_PRIVATE)
        prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, 1)
            .putBoolean(VideoLabelAreaHook.KEY, enabled).commit()
        val framework = Proxy.newProxyInstance(XposedInterface::class.java.classLoader,
            arrayOf(XposedInterface::class.java)) { _, method, args ->
            when (method.name) {
                "getRemotePreferences" -> prefs
                "log" -> null
                "hook" -> {
                    val executable = args!![0] as Executable
                    Proxy.newProxyInstance(method.returnType.classLoader, arrayOf(method.returnType)) { builder, option, values ->
                        when {
                            option.name == "intercept" -> {
                                if (executable is Method) callbacks[executable] = values!![0] as XposedInterface.Hooker
                                Proxy.newProxyInstance(option.returnType.classLoader, arrayOf(option.returnType)) { _, handle, _ ->
                                    when (handle.name) { "unhook" -> null; "getExecutable" -> executable; else -> throw AssertionError(handle.name) }
                                }
                            }
                            option.returnType.isInstance(builder) -> builder
                            else -> throw AssertionError(option.name)
                        }
                    }
                }
                else -> throw AssertionError(method.name)
            }
        } as XposedInterface
        val module = TokiModule().apply {
            attachFramework(framework) {}
            onModuleLoaded(object : XposedModuleInterface.ModuleLoadedParam {
                override fun isSystemServer() = false
                override fun getProcessName() = TokiModule.PKG_TIKTOK_GLOBAL
            })
            onPackageReady(object : XposedModuleInterface.PackageReadyParam {
                override fun getPackageName() = TokiModule.PKG_TIKTOK_GLOBAL
                override fun isFirstPackage() = true
                override fun getApplicationInfo(): ApplicationInfo = throw AssertionError("direct host hook must not scan")
                override fun getDefaultClassLoader() = hostLoader
                override fun getClassLoader() = hostLoader
                override fun getAppComponentFactory(): AppComponentFactory = throw AssertionError()
            })
        }
        return module to prefs
    }

    private fun invoke(owner: Any, name: String, vararg args: Any) {
        val method = owner.javaClass.declaredMethods.single { it.name == name }
        val hook = checkNotNull(callbacks[method]) { "missing production callback $method" }
        val chain = Proxy.newProxyInstance(XposedInterface.Chain::class.java.classLoader,
            arrayOf(XposedInterface.Chain::class.java)) { _, member, _ ->
            when (member.name) {
                "getThisObject" -> owner
                "getArgs" -> args.toList()
                "proceed" -> method.invoke(owner, *args)
                else -> throw AssertionError(member.name)
            }
        } as XposedInterface.Chain
        hook.intercept(chain)
    }

    private fun layout(context: Context): FrameLayout = FrameLayout(context).apply {
        addView(Holder(context).apply { id = VideoLabelAreaContract.LABEL_HOLDER_ID }, FrameLayout.LayoutParams(10, 10))
        addView(FrameLayout(context).apply { id = VideoLabelAreaContract.ROUTE_HOLDER_ID }, FrameLayout.LayoutParams(10, 10))
    }

    private fun setHostVisibility(view: View, requested: Int) {
        val method = View::class.java.getMethod("setVisibility", Int::class.javaPrimitiveType)
        val hook = checkNotNull(callbacks[method]) { "shared HostViewVisibility hook wasn't acquired" }
        val routed = Proxy.newProxyInstance(XposedInterface.Chain::class.java.classLoader,
            arrayOf(XposedInterface.Chain::class.java)) { _, member, args ->
            when (member.name) {
                "getThisObject" -> view
                "getArgs" -> arrayOf(requested)
                "proceed" -> { view.visibility = if (args != null && args.isNotEmpty() && args[0] is Array<*>) ((args[0] as Array<*>)[0] as Int) else requested; null }
                else -> throw AssertionError(member.name)
            }
        } as XposedInterface.Chain
        hook.intercept(routed)
    }

    @Test fun initCapturesRealLifecycleAndVisibilityHooksAndConfigSubscription() {
        val (_, prefs) = fixture(true)
        val owner = Owner()
        val root = layout(RuntimeEnvironment.getApplication())
        invoke(owner, "onViewCreated", root)
        shadowOf(Looper.getMainLooper()).idle()
        val target = root.getChildAt(0)
        assertEquals(View.GONE, target.visibility)
        setHostVisibility(target, View.VISIBLE)
        assertEquals(View.GONE, target.visibility)

        prefs.edit().putLong(ConfigStore.REVISION, 2).putBoolean(VideoLabelAreaHook.KEY, false).commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, target.visibility)
        prefs.edit().putLong(ConfigStore.REVISION, 3).putBoolean(VideoLabelAreaHook.KEY, true).commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.GONE, target.visibility)
        invoke(owner, "unBind")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, target.visibility)
        assertTrue(callbacks.containsKey(View::class.java.getMethod("setVisibility", Int::class.javaPrimitiveType)))
    }

    @Test fun failClosedStructureAndProtectedIdsLeaveEveryViewUntouched() {
        fixture(true)
        val owner = Owner()
        val valid = layout(RuntimeEnvironment.getApplication())
        owner.onViewCreated(valid)
        val contract = VideoLabelAreaContract.resolve(hostLoader)
        val target = valid.getChildAt(0)
        assertSame(target, contract.labelTarget(owner))
        val protected = layout(RuntimeEnvironment.getApplication()).apply {
            (getChildAt(0) as FrameLayout).addView(View(context).apply { id = 0x7f0a2d20 })
        }
        owner.onViewCreated(protected)
        assertNull(contract.labelTarget(owner))
        val malformed = FrameLayout(RuntimeEnvironment.getApplication()).apply {
            addView(View(context).apply { id = VideoLabelAreaContract.LABEL_HOLDER_ID })
            addView(FrameLayout(context).apply { id = VideoLabelAreaContract.ROUTE_HOLDER_ID })
        }
        owner.onViewCreated(malformed)
        assertNull(contract.labelTarget(owner))
        assertEquals(View.VISIBLE, target.visibility)
    }

    @Test fun directFeatureIsIndependentAndStartupDisabledRequiresRestart() {
        val off = ConfigClient.snapshot().configuration().toMutableMap()
        val requestedOn = io.github.meiyongai.toki.provider.ConfigSnapshot(off + (VideoLabelAreaHook.KEY to true), 2)
        val startupOff = HostFeaturePlan(io.github.meiyongai.toki.provider.ConfigSnapshot(off + (VideoLabelAreaHook.KEY to false), 1))
        assertFalse(startupOff.directHostFeatures.contains("VideoLabelAreaHook"))
        assertTrue(startupOff.requiresRestart("VideoLabelAreaHook", requestedOn))
        val startupOn = HostFeaturePlan(requestedOn)
        assertTrue(startupOn.directHostFeatures.contains("VideoLabelAreaHook"))
        assertFalse(startupOn.requiresScan)
        assertFalse(startupOn.apply(io.github.meiyongai.toki.provider.ConfigSnapshot(off + (VideoLabelAreaHook.KEY to false), 3)).boolean(VideoLabelAreaHook.KEY))
    }
}
