package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.TextView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Only DEX-proven names are accepted; never select an arbitrary one-argument method. */
internal object InteractionCountContract {
    data class Spec(val name: String, val className: String, val counter: String,
        val bindName: String = "U1", val erased: Boolean = true,
        val textAccessor: String, val textField: String? = null)
    val specs = listOf(
        Spec("like", "com.ss.android.ugc.aweme.feed.assem.digg.VideoDiggAssem", "getDiggCount", textAccessor = "bs", textField = "LJFF"),
        Spec("comment", "com.ss.android.ugc.aweme.feed.assem.videocomment.VideoCommentAssem", "getCommentCount", textAccessor = "bs"),
        Spec("favorite", "com.ss.android.ugc.aweme.feed.favorite.VideoFavoriteAssem", "getCollectCount", textAccessor = "Yr", textField = "LJI"),
        Spec("share", "com.ss.android.ugc.aweme.feed.assem.share.VideoShareAssem", "getShareCount", textAccessor = "js", textField = "LJI")
    )
    data class Resolved(val bind: Method, val root: Method, val text: Method, val field: Field?, val viewCreated: Method) {
        fun label(owner: Any): TextView? {
            val value = text.invoke(owner) ?: return null
            return (if (field == null) value else field.get(value)) as? TextView
        }
    }
    fun method(type: Class<*>, name: String, vararg parameters: Class<*>): Method {
        var current: Class<*>? = type
        while (current != null) {
            val candidate = current.declaredMethods.singleOrNull {
                it.name == name && it.parameterTypes.contentEquals(parameters) && !Modifier.isStatic(it.modifiers)
            }
            if (candidate != null) return candidate.apply { isAccessible = true }
            current = current.superclass
        }
        throw NoSuchMethodException("${type.name}#$name${parameters.map { it.name }}")
    }
    fun resolve(type: Class<*>, params: Class<*>, spec: Spec): Resolved {
        // U1(Object) casts to VideoItemParams in all four 48.0.2 bodies; comment has NO Rr override.
        val bind = method(type, spec.bindName, if (spec.erased) Any::class.java else params)
        require(bind.returnType == Void.TYPE && !Modifier.isAbstract(bind.modifiers)) { "Invalid bind contract" }
        val root = listOf("bo", "getContainerView").firstNotNullOfOrNull { name ->
            try { method(type, name).takeIf { View::class.java.isAssignableFrom(it.returnType) && !Modifier.isAbstract(it.modifiers) } }
            catch (_: NoSuchMethodException) { null }
        } ?: throw NoSuchMethodException("${type.name}: bo/getContainerView():View")
        val text = method(type, spec.textAccessor)
        val field = spec.textField?.let { name ->
            text.returnType.getDeclaredField(name).apply {
                require(!Modifier.isStatic(modifiers) && TextView::class.java.isAssignableFrom(this.type)) { "Invalid count field" }
                isAccessible = true
            }
        }
        require(field != null || TextView::class.java.isAssignableFrom(text.returnType)) { "Invalid count accessor" }
        val created = method(type, "onViewCreated", View::class.java)
        require(created.returnType == Void.TYPE && !Modifier.isAbstract(created.modifiers)) { "Invalid view lifecycle contract" }
        return Resolved(bind, root, text, field, created)
    }

    /** One missing component must not roll back already installed independent controls. */
    fun <T> independently(items: List<T>, install: (T) -> Unit, failed: (T, Throwable) -> Unit): Int {
        var installed = 0
        for (item in items) {
            try { install(item); installed++ }
            catch (error: Exception) { failed(item, error) }
            catch (error: LinkageError) { failed(item, error) }
        }
        return installed
    }
}
