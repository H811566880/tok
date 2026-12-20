package io.github.meiyongai.toki.hook

import android.content.Context
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** 按原版 installHost 和 Lvc 16..19 恢复；只拦截读取与绑定范围，不增加 setter。 */
object DmTranslateHook {
    private const val TAG = "TokiDmTranslate"
    const val KEY_DM_TRANSLATE_ENABLED = DmTranslationPolicy.ENABLED
    const val KEY_DM_TRANSLATE_RECEIVED_ONLY = DmTranslationPolicy.RECEIVED_ONLY
    private val policy = DmTranslationPolicy { ConfigClient.getBoolean(it) }

    fun refreshConfig(context: Context) {
        val enabled = ConfigClient.getBoolean(context, KEY_DM_TRANSLATE_ENABLED)
        val receivedOnly = ConfigClient.getBoolean(context, KEY_DM_TRANSLATE_RECEIVED_ONLY)
        Log.i(TAG, "私信翻译配置同步: isEnabled=$enabled, receivedOnly=$receivedOnly")
    }

    fun init(module: XposedModule, classLoader: ClassLoader) {
        val booleanType = Boolean::class.javaPrimitiveType!!
        fun attach(method: Method, callback: (XposedInterface.Chain) -> Any?) {
            method.isAccessible = true
            module.trackHook("DmTranslateHook", method, true).intercept { chain -> callback(chain) }
        }
        fun declared(owner: Class<*>, name: String, vararg params: Class<*>): Method =
            owner.getDeclaredMethod(name, *params)
        fun log(prefix: String, owner: Class<*>, method: Method) {
            Log.i(TAG, "$prefix${owner.name}#${method.name}")
        }
        fun gate(symbol: HostSymbol, role: String, error: String, prefix: String) {
            val owner = HostSymbols.resolve(classLoader, symbol)
            val method = owner.getDeclaredMethod(HostSymbols.member(symbol, role))
            check(method.parameterCount == 0 && method.returnType == booleanType &&
                !Modifier.isStatic(method.modifiers)) { error + method }
            attach(method) { chain -> policy.gate { chain.proceed() } }
            log(prefix, owner, method)
        }
        gate(HostSymbol.DM_TRANSLATE, "toggle", "私信翻译开关读取契约不完整：",
            "私信自动翻译开关门控挂载完成：")
        gate(HostSymbol.DM_AUTO_TRANSLATE, "auto", "私信自动翻译门控读取契约不完整：",
            "私信自动翻译门控挂载完成：")

        val bindOwner = HostSymbols.resolve(classLoader, HostSymbol.DM_TRANSLATE_BIND)
        val bindName = HostSymbols.member(HostSymbol.DM_TRANSLATE_BIND, "bind")
        val bind = bindOwner.getDeclaredMethod(bindName,
            classLoader.loadClass("LX.12xn"), booleanType).apply {
            check(!Modifier.isStatic(modifiers) && returnType == Void.TYPE)
            isAccessible = true
        }
        // 48.3.3 passes the message translation state object directly.
        attach(bind) { chain -> policy.bind { chain.proceed() } }
        if (HostSymbols.is4833(HostSymbols.planIdentity())) {
            val callbacks = listOf(
                bindOwner.getDeclaredMethod("c2", Any::class.java),
                bindOwner.getDeclaredMethod("mq", Any::class.java, java.util.List::class.java)
            )
            for (callback in callbacks) {
                check(!Modifier.isStatic(callback.modifiers) && callback.returnType == Void.TYPE)
                attach(callback) { chain -> policy.bind { chain.proceed() } }
            }
            val auto = declared(classLoader.loadClass("LX.0GOz"), "LJI").apply {
                check(!Modifier.isStatic(modifiers) && returnType == booleanType)
            }
            attach(auto) { chain -> policy.gate { chain.proceed() } }
            val message = classLoader.loadClass("LX.0Doh")
            val available = declared(classLoader.loadClass("LX.12nU"),
                "LIZJ", message, booleanType).apply {
                check(Modifier.isStatic(modifiers) && returnType == booleanType)
            }
            attach(available) { chain -> policy.gate { chain.proceed() } }
            val messageSelf = declared(classLoader.loadClass("LX.0H2k"), "LJFF", message).apply {
                check(Modifier.isStatic(modifiers) && returnType == booleanType)
            }
            attach(messageSelf) { chain -> policy.self { chain.proceed() } }
        }
        log("私信翻译绑定范围挂载完成：", bindOwner, bind)

        val selfOwner = HostSymbols.resolve(classLoader, HostSymbol.DM_SELF_CHECK)
        val selfName = HostSymbols.member(HostSymbol.DM_SELF_CHECK, "self")
        val self = selfOwner.getDeclaredMethod(selfName,
            classLoader.loadClass("com.ss.android.ugc.aweme.im.contacts.api.model.IMContact")).apply {
            check(Modifier.isStatic(modifiers) && returnType == booleanType)
            isAccessible = true
        }
        attach(self) { chain -> policy.self { chain.proceed() } }
        log("私信翻译范围判定挂载完成：", selfOwner, self)
    }
}
