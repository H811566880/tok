package io.github.meiyongai.toki.hook

import android.app.Activity
import android.content.ContextWrapper
import android.view.View
import java.lang.reflect.Modifier

/** Scopes a replacement to the render view passed by the feed's video submission. */
internal class ImmersiveVideoSurface(loader: ClassLoader, feed: Class<*>) {
    private val base = requireNotNull(feed.superclass)
    private val aweme = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
    private val model = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Video")
    private val ability = loader.loadClass("com.ss.android.ugc.aweme.feed.assem.ability.IVideoCellAbility")
    private val result = loader.loadClass("com.ss.android.ugc.aweme.videoadaption.adaptionparams.VideoAdaptionResult")
    private val boundAweme = base.uniqueInstance(aweme)
    private val cellAbility = base.uniqueInstance(ability)
    private val getView = ability.getMethod("getVideoView").also { check(it.returnType == View::class.java) }
    private val isPhotoMode = loader.loadClass("com.ss.android.ugc.aweme.feed.model.AwemeExtKt")
        .getMethod("isPhotoMode", aweme).also {
            check(Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType)
        }
    private val getVideo = aweme.getMethod("getVideo").also { check(it.returnType == model) }
    private val videoWidth = model.getMethod("getWidth").also { check(it.returnType == Int::class.javaPrimitiveType) }
    private val videoHeight = model.getMethod("getHeight").also { check(it.returnType == Int::class.javaPrimitiveType) }
    private val getOperator = result.getMethod("getResultOperator")
    private val copy = result.getMethod("copy", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        java.lang.Float::class.java, java.lang.Float::class.java, getOperator.returnType).also {
        check(it.returnType == result && !Modifier.isStatic(it.modifiers))
    }

    // 47.8.3: the base submit invokes getVideoView(), then passes that view to this layout writer.
    // It also calls the writer for overlays, which must keep their original result.
    val submit = feed.uniqueInstance(Void.TYPE, result, String::class.java).also {
        check(base.getDeclaredMethod(it.name, result, String::class.java).returnType == Void.TYPE)
    }
    val write = loader.loadClass("X.08ev").declaredMethods.single {
        Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
            it.parameterTypes.contentEquals(arrayOf(View::class.java, result, Function0::class.java))
    }.apply { isAccessible = true }

    data class Target(val view: View, val decor: View, val width: Int, val height: Int)
    val current = ThreadLocal<Target?>()

    fun target(cell: Any, mainActivity: Class<*>): Target? {
        val item = boundAweme.invoke(cell) ?: return null
        if (isPhotoMode.invoke(null, item) == true) return null
        val video = getVideo.invoke(item) ?: return null
        val cellViews = cellAbility.invoke(cell) ?: return null
        val view = getView.invoke(cellViews) as? View ?: return null
        if (!view.isAttachedToWindow) return null
        val activity = activityOf(view) ?: return null
        if (!mainActivity.isInstance(activity) || activity.isInMultiWindowMode || activity.isInPictureInPictureMode) return null
        val decor = activity.window.peekDecorView() ?: return null
        if (view.rootView !== decor) return null
        return Target(view, decor, videoWidth.invoke(video) as Int, videoHeight.invoke(video) as Int)
    }

    /** The result is private to the render writer; the host keeps its operator and overlay geometry. */
    fun fit(original: Any, target: Target, smart: Boolean): Any? {
        val size = VideoFillGeometry.calculate(target.width, target.height, target.decor.width,
            target.decor.height, allowCrop = smart) ?: return null
        return copy.invoke(original, size.width, size.height, 0f, 0f, getOperator.invoke(original))
    }

    private fun Class<*>.uniqueInstance(returnType: Class<*>, vararg params: Class<*>) = declaredMethods.single {
        !Modifier.isStatic(it.modifiers) && it.returnType == returnType && it.parameterTypes.contentEquals(params)
    }.apply { isAccessible = true }

    companion object {
        fun activityOf(view: View): Activity? {
            var context = view.context
            while (context is ContextWrapper) {
                if (context is Activity) return context
                val base = context.baseContext ?: return null
                if (base === context) return null
                context = base
            }
            return null
        }
    }
}
