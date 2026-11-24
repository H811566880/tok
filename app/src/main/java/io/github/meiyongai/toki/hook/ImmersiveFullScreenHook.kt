package io.github.meiyongai.toki.hook

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient

/** 扩展首页视频渲染视口，保留宿主控件与系统栏可见性。 */
object ImmersiveFullScreenHook {
    private const val TAG = "TokiImmersiveFullScreen"
    const val KEY_IMMERSIVE_FULL_SCREEN = "immersive_full_screen"
    const val KEY_VIDEO_FIT_MODE = "video_fit_mode"
    private const val FEED = "com.ss.android.ugc.feed.platform.cell.component.adaption.FeedCellAdaptionComponentV2"
    private const val BOTTOM = "com.ss.android.ugc.aweme.main.assems.mainfragment.BottomTabAssemBase"
    private const val MAIN_ACTIVITY = "com.ss.android.ugc.aweme.main.MainActivity"

    /** @return 当前会话的沉浸开关。无参数。Callers: init 中注册的 Hook。 */
    private fun enabled(): Boolean = ConfigClient.getBoolean(KEY_IMMERSIVE_FULL_SCREEN)

    /**
     * 完成全部契约检查后注册输入修正和首页底栏/窗口处理。
     * @param module 模块 Hook 上下文。
     * @param classLoader 宿主类加载器。
     * @return Unit。
     * Callers: TokiModule.installHost。
     */
    fun init(module: XposedModule, classLoader: ClassLoader) {
        val feed = HostSymbols.resolve(classLoader, HostSymbol.FEED_ADAPTION)
        check(feed.name == FEED) { "卡片布局输入所属类不符合契约" }
        val bottomView = classLoader.loadClass(BOTTOM).declaredMethods.single {
            it.parameterCount == 0 && it.returnType == ViewGroup::class.java &&
                !java.lang.reflect.Modifier.isStatic(it.modifiers)
        }.apply { isAccessible = true }
        val mainActivity = classLoader.loadClass(MAIN_ACTIVITY)
        check(Activity::class.java.isAssignableFrom(mainActivity)) { "首页窗口所属类型不符合契约" }
        val resume = Activity::class.java.getDeclaredMethod("onPostResume").apply { isAccessible = true }
        val photos = ImmersivePhotoLayout(HostSymbols.resolve(classLoader, HostSymbol.PHOTO_LAYOUT),
            HostSymbols.member(HostSymbol.PHOTO_LAYOUT, "plan"))
        val video = ImmersiveVideoSurface(classLoader, feed)
        val smart = ConfigClient.getString(KEY_VIDEO_FIT_MODE, "center") == "smart"

        module.trackHook("ImmersiveFullScreenHook", video.submit).intercept { chain ->
            val previous = video.current.get()
            val target = if (enabled() && chain.args[0] != null) {
                runCatching { video.target(chain.thisObject!!, mainActivity) }.getOrNull()
            } else null
            video.current.set(target)
            try {
                chain.proceed()
            } finally {
                if (previous == null) video.current.remove() else video.current.set(previous)
            }
        }
        module.trackHook("ImmersiveFullScreenHook", video.write).intercept { chain ->
            val target = video.current.get()
            val original = chain.args[1]
            val replacement = if (target != null && target.view === chain.args[0] && original != null) {
                runCatching { video.fit(original, target, smart) }.getOrNull()
            } else null
            if (replacement == null) chain.proceed() else {
                val args = chain.args.toTypedArray()
                args[1] = replacement
                chain.proceed(args)
            }
        }
        module.trackHook("ImmersiveFullScreenHook", photos.calculate).intercept { chain ->
            if (enabled() && (1..4).all { (chain.args[it] as Int) > 0 }) {
                photos.centered(chain.args[1] as Int, chain.args[2] as Int,
                    chain.args[3] as Int, chain.args[4] as Int)
            } else chain.proceed()
        }
        module.trackHook("ImmersiveFullScreenHook", bottomView).intercept { chain ->
            val view = chain.proceed() as? ViewGroup
            if (view != null && enabled() && mainActivity.isInstance(ImmersiveVideoSurface.activityOf(view))) {
                view.background = null
            }
            view
        }
        module.trackHook("ImmersiveFullScreenHook", resume).intercept { chain ->
            val result = chain.proceed()
            val activity = chain.thisObject as Activity
            if (mainActivity.isInstance(activity) && enabled() &&
                !activity.isInMultiWindowMode && !activity.isInPictureInPictureMode) applyEdgeToEdge(activity)
            result
        }
        Log.i(TAG, "沉浸视频渲染入口已注册：${video.submit.name} / ${video.write.declaringClass.name}.${video.write.name}")
    }

    /** @param context 宿主应用上下文。@return Unit。Callers: TokiModule.hookApplication。 */
    fun refreshConfig(context: Context) {
        ConfigClient.init(context)
    }

    /**
     * 允许首页内容绘制到系统栏区域，不隐藏系统栏、不修改其他 Activity。
     * @param activity 已确认的宿主首页 Activity。
     * @return Unit。
     * Callers: init 中注册的 onPostResume Hook。
     */
    private fun applyEdgeToEdge(activity: Activity) {
        val window = activity.window
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.setDecorFitsSystemWindows(false)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}
