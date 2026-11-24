package io.github.meiyongai.toki.hook

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import io.github.libxposed.api.XposedModule
import io.github.meiyongai.toki.provider.ConfigClient
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object DmTranslateHook {
    const val FEATURE = "DmTranslateHook"
    const val KEY = "dm_manual_translate_enabled"
    private const val TEXT = "com.ss.android.ugc.aweme.im.sdk.chat.ui.text.content."
    private const val SKELETON = "com.ss.android.ugc.aweme.im.sdk.chat.messagelist.skeleton.cell."

    fun init(module: XposedModule, loader: ClassLoader) {
        val cell = loader.loadClass(TEXT + "TextTranslateReceiveCell")
        val slot = loader.loadClass(cell.name + "\$createAssemAttached2Cell\$1")
        val receive = loader.loadClass(TEXT + "TextTranslateReceiveAssem")
        val skeletonCell = loader.loadClass(SKELETON + "IMSkeletonLayoutPowerCell")
        val skeletonSlot = loader.loadClass(SKELETON + "IMSkeletonLayoutReusedUISlotAssem")
        val model = loader.loadClass("X.0ANq")
        val textItem = loader.loadClass("X.0hqi")
        val wrapper = loader.loadClass("X.0hlk")
        val data = loader.loadClass("X.0hIA")
        val action = loader.loadClass("X.1BgE")
        val actionId = loader.loadClass("X.0hjj")
        val nativeId = actionId.getField("TRANSLATE").get(null)
        val id = action.getField("LIZIZ")
        val callback = action.getField("LJII")
        val invoke = callback.type.getMethod("invoke", Any::class.java)
        val actions = slot.getDeclaredMethod("Rq", model).apply { check(returnType == List::class.java) }
        val cellField = slot.getField("LLLILZLLLI").apply { check(type == cell) }
        val item = cell.getMethod("getItem")
        val wrapperField = textItem.getField("LL").apply { check(type == wrapper) }
        val dataField = wrapper.getField("LIZ").apply { check(type == data) }
        val messageField = data.getField("LIZ").apply { check(type == model) }
        val recalled = model.getMethod("isRecalled")
        val children = slot.getMethod("getChildren")
        val column = receive.getMethod("Mq").apply { check(returnType == LinearLayout::class.java) }
        val bind = skeletonCell.getDeclaredMethod("onBindItemView", loader.loadClass("X.04gX"), List::class.java)
        val unbind = skeletonCell.getDeclaredMethod("unBind")
        val destroy = skeletonCell.getDeclaredMethod("onDestroy")
        val createSlot = cell.getDeclaredMethod("O5")
        val slots = WeakHashMap<Any, WeakReference<Any>>()
        val buttons = WeakHashMap<Any, WeakReference<Button>>()
        val main = Handler(Looper.getMainLooper())
        var supportedVersion: Boolean? = null

        fun enabled() = ConfigClient.isReady && ConfigClient.snapshot().boolean(KEY)
        fun remove(owner: Any?) {
            val button = buttons.remove(owner)?.get() ?: return
            button.setOnClickListener(null)
            (button.parent as? LinearLayout)?.removeView(button)
        }
        fun currentMessage(owner: Any): Any? {
            val current = item.invoke(owner)?.takeIf(textItem::isInstance) ?: return null
            return messageField.get(dataField.get(wrapperField.get(current)))?.takeUnless { recalled.invoke(it) == true }
        }
        fun nativeCallback(ownerSlot: Any, message: Any): Any? {
            val options = actions.invoke(ownerSlot, message) as? List<*> ?: return null
            val translate = options.firstOrNull { action.isInstance(it) && id.get(it) === nativeId } ?: return null
            return callback.get(translate)
        }
        fun render(owner: Any) {
            remove(owner)
            if (!enabled()) return
            val ownerSlot = slots[owner]?.get() ?: return
            val child = (children.invoke(ownerSlot) as? List<*>)?.firstOrNull(receive::isInstance) ?: return
            val parent = column.invoke(child) as? LinearLayout ?: return
            if (parent.orientation != LinearLayout.VERTICAL) return
            val supported = supportedVersion ?: (@Suppress("DEPRECATION")
                (parent.context.packageManager.getPackageInfo(parent.context.packageName, 0).versionName == "47.8.3"))
                .also { supportedVersion = it }
            if (!supported) return
            val message = currentMessage(owner) ?: return
            if (nativeCallback(ownerSlot, message) == null) return

            // The row owns the button. Keep only weak identity tokens and rebuild the native action on tap.
            val ownerRef = WeakReference(owner)
            val messageRef = WeakReference(message)
            val button = Button(parent.context, null, android.R.attr.borderlessButtonStyle).apply {
                val label = resources.getString(0x7f112c1a) // Native Translate menu label in 47.8.3.
                text = label
                isAllCaps = false
                minimumHeight = (48 * resources.displayMetrics.density).toInt()
                minHeight = minimumHeight
            }
            button.setOnClickListener {
                val currentOwner = ownerRef.get() ?: return@setOnClickListener
                if (buttons[currentOwner]?.get() !== button || !button.isShown || !button.isAttachedToWindow || !enabled()) {
                    return@setOnClickListener
                }
                // Swallow host reflection failures without logging DM contents or exception payloads.
                runCatching {
                    val current = currentMessage(currentOwner) ?: return@runCatching
                    if (current !== messageRef.get()) return@runCatching
                    val currentSlot = slots[currentOwner]?.get() ?: return@runCatching
                    val native = nativeCallback(currentSlot, current) ?: return@runCatching
                    invoke.invoke(native, button)
                }
            }
            buttons[owner] = WeakReference(button)
            parent.addView(button, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.START })
        }

        HookRuntime.onDispose(FEATURE) {
            main.post {
                buttons.keys.toList().forEach(::remove)
                slots.clear()
            }
        }
        HookRuntime.subscribe(FEATURE) {
            main.post { slots.keys.toList().forEach { owner -> runCatching { render(owner) } } }
        }
        module.trackHook(FEATURE, createSlot, requiresConfiguration = false).intercept { chain ->
            val result = chain.proceed()
            val owner = chain.thisObject
            if (owner != null && slot.isInstance(result)) slots[owner] = WeakReference(checkNotNull(result))
            result
        }
        module.trackHook(FEATURE, bind, requiresConfiguration = false).intercept { chain ->
            val owner = chain.thisObject?.takeIf(cell::isInstance)
            if (owner != null) remove(owner)
            val result = chain.proceed()
            if (owner != null) runCatching { render(owner) }
            result
        }
        module.trackHook(FEATURE, unbind, requiresConfiguration = false).intercept { chain ->
            if (cell.isInstance(chain.thisObject)) remove(chain.thisObject)
            chain.proceed()
        }
        module.trackHook(FEATURE, destroy, requiresConfiguration = false).intercept { chain ->
            if (cell.isInstance(chain.thisObject)) {
                remove(chain.thisObject)
                slots.remove(chain.thisObject)
            }
            chain.proceed()
        }
    }
}
