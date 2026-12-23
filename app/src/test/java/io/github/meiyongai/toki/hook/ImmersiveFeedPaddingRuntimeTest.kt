package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Looper
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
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

/** Drives the actual feed-padding callbacks rather than testing a disconnected policy helper. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [35])
class ImmersiveFeedPaddingRuntimeTest {
    class Padding(val left: Int, val top: Int, val right: Int, val bottom: Int)
    class Feed(private val contentBottom: Int) {
        fun content() = Padding(1, 2, 3, contentBottom)
        fun viewport() = Padding(4, 5, 6, 48)
    }
    class Bottom { fun Ts(): ViewGroup = throw UnsupportedOperationException() }

    private val feature = "ImmersiveFullScreenHook"
    private val callbacks = linkedMapOf<Executable, XposedInterface.Hooker>()
    private lateinit var prefs: SharedPreferences
    private var revision = 1L
    private var nativeResult: Any? = null
    private var nativeCalls = 0
    private var nativeBottom = 48

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
    private fun proxy(type: Class<*>, action: (Method, Array<out Any?>?) -> Any?): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.name in setOf("setExceptionMode", "setPriority")) self else action(method, args)
        }

    @Before fun setup() {
        resetRuntime()
        HookRuntime.start("feed-padding-runtime") { _, _ -> }
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("feed-padding-runtime", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, revision)
            .putBoolean(ImmersiveFullScreenHook.KEY_IMMERSIVE_FULL_SCREEN, true)
            .putBoolean(ImmersiveFullScreenHook.KEY_HIDE_NAVIGATION_BAR, true)
            .putBoolean(GlassBottomBarHook.KEY_GLASS_BAR_ENABLED, true).commit())
        assertTrue(ConfigClient.initHost({ prefs }) {})
        val framework = proxy(XposedInterface::class.java) { method, args ->
            when (method.name) {
                "log" -> null
                "hook" -> {
                    val point = args!![0] as Executable
                    proxy(method.returnType) { option, options ->
                        when (option.name) {
                            "intercept" -> {
                                callbacks[point] = options!![0] as XposedInterface.Hooker
                                proxy(option.returnType) { handle, _ ->
                                    when (handle.name) {
                                        "unhook" -> { callbacks.remove(point); null }
                                        else -> throw AssertionError(handle.name)
                                    }
                                }
                            }
                            else -> throw AssertionError(option.name)
                        }
                    }
                }
                else -> throw AssertionError(method.name)
            }
        } as XposedInterface
        val module = object : XposedModule() {}.apply { attachFramework(framework) {} }
        val views = ImmersiveFullScreenHook.ViewContract(Feed::class.java, Padding::class.java,
            Bottom::class.java, listOf("content", "viewport"))
        ImmersiveFullScreenHook.installFeedPadding(module, views)
        assertEquals(setOf("content", "viewport"), callbacks.keys.map { it.name }.toSet())
    }

    private fun configure(immersive: Boolean, hide: Boolean, glass: Boolean) {
        assertTrue(prefs.edit().putLong(ConfigStore.REVISION, ++revision)
            .putBoolean(ImmersiveFullScreenHook.KEY_IMMERSIVE_FULL_SCREEN, immersive)
            .putBoolean(ImmersiveFullScreenHook.KEY_HIDE_NAVIGATION_BAR, hide)
            .putBoolean(GlassBottomBarHook.KEY_GLASS_BAR_ENABLED, glass).commit())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun invoke(name: String): Any? {
        val point = callbacks.keys.single { it.name == name } as Method
        val receiver = Feed(nativeBottom)
        nativeResult = null
        nativeCalls = 0
        val chain = proxy(XposedInterface.Chain::class.java) { method, args ->
            when (method.name) {
                "getExecutable" -> point
                "getThisObject" -> receiver
                "getArgs" -> emptyList<Any>()
                "proceed" -> {
                    nativeCalls++
                    val actual = if (args.isNullOrEmpty()) emptyArray() else args[0] as Array<out Any?>
                    point.invoke(receiver, *actual).also { nativeResult = it }
                }
                else -> throw AssertionError(method.name)
            }
        } as XposedInterface.Chain
        return callbacks.getValue(point).intercept(chain)
    }

    private fun assertZero(value: Any?) {
        val padding = value as Padding
        assertEquals(listOf(0, 0, 0, 0), listOf(padding.left, padding.top, padding.right, padding.bottom))
    }

    @Test fun hiddenGestureRestoresOnlyNativeContentClearanceAndKeepsVideoViewportAtZero() {
        val content = invoke("content")
        assertSame("content must retain the host's metadata and seek-bar clearance", nativeResult, content)
        assertEquals(1, nativeCalls)
        assertEquals(48, (content as Padding).bottom)
        assertZero(invoke("viewport"))
        assertEquals(0, nativeCalls)
    }

    @Test fun paddingRolesFollowEveryToggleWithoutCachingNativeValues() {
        val initialContent = invoke("content")
        assertSame(nativeResult, initialContent)
        assertEquals(48, (initialContent as Padding).bottom)
        configure(immersive = true, hide = false, glass = true)
        nativeBottom = 52
        assertZero(invoke("content")); assertZero(invoke("viewport"))
        configure(immersive = true, hide = true, glass = false)
        nativeBottom = 56
        assertZero(invoke("content")); assertZero(invoke("viewport"))
        configure(immersive = true, hide = true, glass = true)
        nativeBottom = 60
        val restored = invoke("content")
        assertSame(nativeResult, restored)
        assertEquals(60, (restored as Padding).bottom); assertZero(invoke("viewport"))
        configure(immersive = false, hide = true, glass = true)
        nativeBottom = 64
        assertEquals(64, (invoke("content") as Padding).bottom)
        assertEquals(48, (invoke("viewport") as Padding).bottom)
    }

    @After fun teardown() = resetRuntime()

    private fun resetRuntime() {
        shadowOf(Looper.getMainLooper()).idle()
        val resources = field(HookRuntime::class.java, "resources").get(null) as MutableMap<*, *>
        resources.values.toList().forEach { owned ->
            (owned as List<*>).toList().asReversed().forEach { (it as AutoCloseable).close() }
        }
        for (name in listOf("resources", "handles", "scopes"))
            (field(HookRuntime::class.java, name).get(null) as MutableMap<*, *>).clear()
        (field(HookRuntime::class.java, "features").get(null) as Bundle).remove(feature)
        val listener = field(ConfigClient::class.java, "preferenceListener").get(null) as SharedPreferences.OnSharedPreferenceChangeListener
        val store = field(ConfigClient::class.java, "store").get(null)
        (field(ConfigStore::class.java, "remote").get(store) as? SharedPreferences)?.unregisterOnSharedPreferenceChangeListener(listener)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache")) field(ConfigClient::class.java, name).set(null, null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
        callbacks.clear()
    }
}
