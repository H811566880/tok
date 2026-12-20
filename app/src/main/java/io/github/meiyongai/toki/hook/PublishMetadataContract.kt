package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.TextView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolve one complete ABI before registering any callbacks; never mix generations. */
internal object PublishMetadataContract {
    internal data class Members(
        val nativeTimeField: Field,
        val nicknameField: Field,
        val authorStripField: Field,
        val authorBind: Method,
        val authorUpdate: Method,
        val authorCreate: Method,
        val authorRoot: Method,
        val descContent: Method?,
        val authorContent: Method?,
        val create: Method,
        val bind: Method,
        val rebind: Method,
        val destroy: Method,
        val hostDestroy: Method,
        val model: Method,
        val videoId: Method,
        val caption: Method,
        val timestamp: Method,
        val author: Method,
        val region: Method,
        val ownerRoot: Method?,
    )

    internal data class Abi(val nativeTime: String, val nickname: String, val strip: String,
                            val typedBind: String, val update: String, val root: String)
    @JvmField internal val legacyAbi = Abi("LLJLL", "LLJLILLLLZIIL", "LLJZIJLIL", "Rr", "U1", "bo")
    @JvmField internal val exact4804Abi = Abi("LLLIIIL", "LLLIIIIL", "LLLILZ", "Or", "X1", "Un")
    // 48.1.3 onViewCreated binds LLL to the whole horizontal 0x7f0a700c strip.
    // LLJZIJLIL now holds the dot separator (0x7f0a82f1), not that strip.
    @JvmField internal val exact4813Abi = Abi("LLJLL", "LLJLILLLLZIIL", "LLL", "Ws", "Y1", "Yn")
    // 48.2.1 DEX retains these three fields, but renames both callbacks and container delegate.
    @JvmField internal val exact4821Abi = Abi("LLJLL", "LLJLILLLLZIIL", "LLL", "Mt", "X1", "Un")

    // 48.2.3 onViewCreated binds the author strip to LLLF; LLL is a different container.
    @JvmField internal val exact4823Abi = Abi("LLJLL", "LLJLILLLLZIIL", "LLLF", "tt", "d2", "Zn")

    internal fun resolve(loader: ClassLoader, desc: Class<*>, authorAssem: Class<*>, identity: String? = null): Members {
        // No HostSymbols identity accessor is required: every member of one ABI must match.
        if (HostSymbols.is4833(identity))
            return exact4833(loader, desc, authorAssem).also(::validate)
        if (HostSymbols.is482x(identity))
            return exactModern(loader, desc, authorAssem, exact4823Abi).also(::validate)
        val legacyAttempt = runCatching { legacy(loader, desc, authorAssem).also(::validate) }
        if (legacyAttempt.isSuccess) return legacyAttempt.getOrThrow()
        val exact4804Attempt = runCatching { exact4804(loader, desc, authorAssem).also(::validate) }
        if (exact4804Attempt.isSuccess) return exact4804Attempt.getOrThrow()
        val exact4813Attempt = runCatching { exactModern(loader, desc, authorAssem, exact4813Abi).also(::validate) }
        if (exact4813Attempt.isSuccess) return exact4813Attempt.getOrThrow()
        return exactModern(loader, desc, authorAssem, exact4821Abi).also(::validate)
    }

    private fun validate(m: Members) {
        listOf(m.nativeTimeField, m.nicknameField, m.authorStripField).forEach {
            check(!Modifier.isStatic(it.modifiers)) { "Static metadata field: $it" }
            it.isAccessible = true
        }
        val callbacks = listOf(m.authorBind, m.authorUpdate, m.authorCreate, m.create,
            m.bind, m.rebind, m.destroy, m.hostDestroy)
        callbacks.forEach { check(it.returnType == Void.TYPE) { "Non-void callback: $it" } }
        (callbacks + listOfNotNull(m.authorRoot, m.authorContent, m.descContent, m.ownerRoot,
            m.model, m.videoId, m.caption, m.timestamp, m.author, m.region)).forEach {
            check(!Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
                !Modifier.isNative(it.modifiers)) { "Not a concrete instance member: $it" }
            it.isAccessible = true
        }
    }

    private fun method(owner: Class<*>, name: String, result: Class<*>, vararg args: Class<*>): Method =
        owner.getDeclaredMethod(name, *args).apply {
            check(returnType == result && Modifier.isPublic(modifiers)) { "Wrong typed method: $this" }
            check(!Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers) &&
                !Modifier.isNative(modifiers)) { "Not concrete: $this" }
        }
    private fun field(owner: Class<*>, name: String, expected: Class<*>): Field =
        owner.getDeclaredField(name).apply {
            check(type == expected && Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers)) {
                "Wrong field ABI: $this"
            }
        }

    private fun inheritedContent(loader: ClassLoader, owner: Class<*>): Method {
        val base = loader.loadClass("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent")
        val slot = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUISlotAssem")
        val ui = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUIAssem")
        check(owner.superclass == base && base.superclass == slot && ui.isAssignableFrom(slot))
        val content = owner.getMethod("getContentView")
        val container = owner.getMethod("getContainerView")
        check(content.declaringClass == slot && container.declaringClass == ui)
        listOf(content, container).forEach {
            check(it.returnType == View::class.java && Modifier.isPublic(it.modifiers) &&
                !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
                !Modifier.isNative(it.modifiers)) { "Wrong inherited view getter: $it" }
        }
        return content
    }

    private fun legacy(loader: ClassLoader, desc: Class<*>, authorAssem: Class<*>): Members {
        // LLJLL/2131400082 is the native postTimeView, not the nickname title.
        val nativeTimeField = authorAssem.getDeclaredField("LLJLL").apply {
            check(android.widget.TextView::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val nicknameField = authorAssem.getDeclaredField("LLJLILLLLZIIL").apply {
            check(android.widget.TextView::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val authorStripField = authorAssem.getDeclaredField("LLJZIJLIL").apply {
            check(View::class.java.isAssignableFrom(type)); isAccessible = true
        }
        val authorBind = authorAssem.getDeclaredMethod("Rr", loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val authorUpdate = authorAssem.getDeclaredMethod("U1", Any::class.java)
        val authorCreate = authorAssem.getDeclaredMethod("onViewCreated", View::class.java)
        val authorRoot = authorAssem.getDeclaredMethod("bo").apply { check(View::class.java.isAssignableFrom(returnType)); isAccessible = true }
        // bo() is getContainerView(), not the slot content (48.0.2 DEX).
        val descContent = runCatching { desc.getMethod("getContentView") }.getOrNull()?.apply {
            check(View::class.java.isAssignableFrom(returnType)); isAccessible = true
        }
        val authorContent = runCatching { authorAssem.getMethod("getContentView") }.getOrNull()?.apply {
            check(View::class.java.isAssignableFrom(returnType)); isAccessible = true
        }
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val create = desc.getDeclaredMethod("onViewCreated", View::class.java)
        val bind = desc.getDeclaredMethod("U1", Any::class.java)
        val rebind = desc.getDeclaredMethod("Rr", params)
        val destroy = desc.getDeclaredMethod("onDestroyView")
        val hostDestroy = desc.getDeclaredMethod("onHostDestroy")
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val videoId = aweme.getMethod("getAid").apply { check(returnType == String::class.java) }
        val caption = aweme.getMethod("getDesc").apply { check(returnType == String::class.java) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = runCatching { desc.getDeclaredMethod("bo") }.getOrNull()?.takeIf { View::class.java.isAssignableFrom(it.returnType) }
        return Members(nativeTimeField, nicknameField, authorStripField, authorBind, authorUpdate, authorCreate, authorRoot, descContent, authorContent, create, bind, rebind, destroy, hostDestroy, model, videoId, caption, timestamp, author, region, ownerRoot)
    }

    private fun exact4804(loader: ClassLoader, desc: Class<*>, authorAssem: Class<*>): Members {
        val tux = loader.loadClass("com.bytedance.tux.input.TuxTextView")
        check(TextView::class.java.isAssignableFrom(tux))
        val nativeTimeField = field(authorAssem, exact4804Abi.nativeTime, tux)
        val nicknameField = field(authorAssem, exact4804Abi.nickname, tux)
        val authorStripField = field(authorAssem, exact4804Abi.strip, View::class.java)
        val authorBind = method(authorAssem, exact4804Abi.typedBind, Void.TYPE, loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val authorUpdate = method(authorAssem, exact4804Abi.update, Void.TYPE, Any::class.java)
        val authorCreate = method(authorAssem, "onViewCreated", Void.TYPE, View::class.java)
        val authorRoot = method(authorAssem, exact4804Abi.root, View::class.java)
        val descContent = inheritedContent(loader, desc)
        val authorContent = inheritedContent(loader, authorAssem)
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val create = method(desc, "onViewCreated", Void.TYPE, View::class.java)
        val bind = method(desc, exact4804Abi.update, Void.TYPE, Any::class.java)
        val rebind = method(desc, exact4804Abi.typedBind, Void.TYPE, params)
        val destroy = method(desc, "onDestroyView", Void.TYPE)
        val hostDestroy = method(desc, "onHostDestroy", Void.TYPE)
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val videoId = aweme.getMethod("getAid").apply { check(returnType == String::class.java) }
        val caption = aweme.getMethod("getDesc").apply { check(returnType == String::class.java) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = method(desc, exact4804Abi.root, View::class.java)
        val user = loader.loadClass("com.ss.android.ugc.aweme.profile.model.User")
        check(author.returnType == user)
        return Members(nativeTimeField, nicknameField, authorStripField, authorBind, authorUpdate, authorCreate, authorRoot, descContent, authorContent, create, bind, rebind, destroy, hostDestroy, model, videoId, caption, timestamp, author, region, ownerRoot)
    }

    /** Resolve a whole pinned generation; shared hierarchy does not permit mixing callbacks. */
    private fun exactModern(loader: ClassLoader, desc: Class<*>, authorAssem: Class<*>, abi: Abi): Members {
        val slot = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUISlotAssem")
        val ui = loader.loadClass("com.bytedance.assem.arch.reused.ReusedUIAssem")
        check(slot.superclass == ui) { "Wrong metadata slot hierarchy" }
        val tux = loader.loadClass("com.bytedance.tux.input.TuxTextView")
        check(TextView::class.java.isAssignableFrom(tux))
        val nativeTimeField = authorAssem.getDeclaredField(abi.nativeTime).apply {
            check(TextView::class.java.isAssignableFrom(type) && !Modifier.isStatic(modifiers))
            isAccessible = true
        }
        val nicknameField = field(authorAssem, abi.nickname, tux)
        val authorStripField = field(authorAssem, abi.strip, View::class.java)
        val authorBind = method(authorAssem, abi.typedBind, Void.TYPE, loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams"))
        val authorUpdate = method(authorAssem, abi.update, Void.TYPE, Any::class.java)
        val authorCreate = method(authorAssem, "onViewCreated", Void.TYPE, View::class.java)
        val authorRoot = method(authorAssem, abi.root, View::class.java)
        val descContent = inheritedContent(loader, desc)
        val authorContent = inheritedContent(loader, authorAssem)
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val create = method(desc, "onViewCreated", Void.TYPE, View::class.java)
        val bind = method(desc, abi.update, Void.TYPE, Any::class.java)
        val rebind = method(desc, abi.typedBind, Void.TYPE, params)
        val destroy = method(desc, "onDestroyView", Void.TYPE)
        val hostDestroy = method(desc, "onHostDestroy", Void.TYPE)
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val videoId = aweme.getMethod("getAid").apply { check(returnType == String::class.java) }
        val caption = aweme.getMethod("getDesc").apply { check(returnType == String::class.java) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType != Void.TYPE) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = method(desc, abi.root, View::class.java)
        val user = loader.loadClass("com.ss.android.ugc.aweme.profile.model.User")
        check(author.returnType == user)
        return Members(nativeTimeField, nicknameField, authorStripField, authorBind, authorUpdate, authorCreate, authorRoot, descContent, authorContent, create, bind, rebind, destroy, hostDestroy, model, videoId, caption, timestamp, author, region, ownerRoot)
    }
}
    private fun exact4833(loader: ClassLoader, desc: Class<*>, authorAssem: Class<*>): Members {
        val tux = loader.loadClass("com.bytedance.tux.input.TuxTextView")
        check(TextView::class.java.isAssignableFrom(tux))
        val time = authorAssem.getDeclaredField("LLJZIJLIL").apply {
            check(type == tux && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        val nickname = field(authorAssem, "LLL", tux)
        val strip = authorAssem.getDeclaredField("LLLFF").apply {
            check(type.name == "android.widget.FrameLayout" && !Modifier.isStatic(modifiers)); isAccessible = true
        }
        val params = loader.loadClass("com.ss.android.ugc.aweme.feed.model.VideoItemParams")
        val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
        val user = loader.loadClass("com.ss.android.ugc.aweme.profile.model.User")
        val authorBind = method(authorAssem, "pu", Void.TYPE, params)
        val authorUpdate = authorAssem.getDeclaredMethod("onViewCreated", View::class.java)
        val authorRoot = method(authorAssem, "Kn", View::class.java)
        val descContent = inheritedContent(loader, desc)
        val authorContent = inheritedContent(loader, authorAssem)
        val create = method(desc, "onViewCreated", Void.TYPE, View::class.java)
        val bind = method(desc, "c2", Void.TYPE, Any::class.java)
        val rebind = method(desc, "pu", Void.TYPE, params)
        val destroy = method(desc, "onDestroyView", Void.TYPE)
        val hostDestroy = method(desc, "onHostDestroy", Void.TYPE)
        val model = params.getMethod("getAweme").apply { check(returnType == aweme) }
        val videoId = aweme.getMethod("getAid").apply { check(returnType == String::class.java) }
        val caption = aweme.getMethod("getDesc").apply { check(returnType == String::class.java) }
        val timestamp = aweme.getMethod("getCreateTime").apply { check(returnType == Long::class.javaPrimitiveType) }
        val author = aweme.getMethod("getAuthor").apply { check(returnType == user) }
        val region = author.returnType.getMethod("getRegion").apply { check(returnType == String::class.java) }
        val ownerRoot = method(desc, "Kn", View::class.java)
        return Members(time, nickname, strip, authorBind, authorUpdate, authorUpdate, authorRoot,
            descContent, authorContent, create, bind, rebind, destroy, hostDestroy, model, videoId,
            caption, timestamp, author, region, ownerRoot)
    }

}
