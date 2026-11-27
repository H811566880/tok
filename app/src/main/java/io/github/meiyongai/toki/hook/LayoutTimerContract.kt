package io.github.meiyongai.toki.hook

import android.content.Context
import android.view.ViewGroup
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** 原版计时挂件绑定在新版被重命名；参数及返回类型必须唯一匹配。 */
internal object LayoutTimerContract {
    fun bindMethod(type: Class<*>): Method = type.declaredMethods.single {
        !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
            it.parameterTypes.contentEquals(arrayOf(Context::class.java, ViewGroup::class.java))
    }.apply { isAccessible = true }
}
