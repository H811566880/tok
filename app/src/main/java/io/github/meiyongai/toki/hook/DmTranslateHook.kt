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
        val exact4833 = HostSymbols.is4833(HostSymbols.planIdentity())
        val bind = if (exact4833) {
            val state = HostClassNames.load(classLoader, "LX/12xn;")
            // Keep the pinned bu(..., Z) ABI as a contract witness, but scope the
            // actual render call. bu() subscribes and calls tu(); tu() contains
            // all three gates and is the only caller of Fu() in this render path.
            bindOwner.getDeclaredMethod(bindName, state, booleanType).apply {
                check(!Modifier.isStatic(modifiers) && returnType == Void.TYPE)
            }
            bindOwner.getDeclaredMethod("tu", state).apply {
                check(!Modifier.isStatic(modifiers) && returnType == Void.TYPE)
            }
        } else bindOwner.declaredMethods.single {
            it.name == bindName && it.parameterCount == 2 &&
                it.parameterTypes[1] == booleanType && it.returnType == Void.TYPE &&
                !Modifier.isStatic(it.modifiers)
        }
        bind.isAccessible = true
        attach(bind) { chain -> policy.bind { chain.proceed() } }
        if (exact4833) {
            val auto = declared(HostClassNames.load(classLoader, "LX/0GOz;"), "LJI").apply {
                check(!Modifier.isStatic(modifiers) && returnType == booleanType)
            }
            attach(auto) { chain -> policy.gate { chain.proceed() } }
            val message = HostClassNames.load(classLoader, "LX/0Doh;")
            // 12nU.LIZJ is a native thread/root-message suppression guard: true
            // branches to eu(), not Fu(). Preserve it rather than forcing it on.
            val messageSelf = declared(HostClassNames.load(classLoader, "LX/0H2k;"), "LJFF", message).apply {
                check(Modifier.isStatic(modifiers) && returnType == booleanType)
            }
            attach(messageSelf) { chain -> policy.self { chain.proceed() } }
        }
        log("私信翻译绑定范围挂载完成：", bindOwner, bind)

        if (!exact4833) {
            val selfOwner = HostSymbols.resolve(classLoader, HostSymbol.DM_SELF_CHECK)
            val selfName = HostSymbols.member(HostSymbol.DM_SELF_CHECK, "self")
            val self = selfOwner.declaredMethods.single {
                it.name == selfName && it.parameterCount == 1 && it.returnType == booleanType &&
                    Modifier.isStatic(it.modifiers)
            }
            attach(self) { chain -> policy.self { chain.proceed() } }
            log("私信翻译范围判定挂载完成：", selfOwner, self)
        }
    }
}
