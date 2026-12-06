package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.FrameLayout
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Exact 48.1.3 fields only. Runtime identity checks close the static root/item gaps. */
internal class VideoLabelAreaContract(loader: ClassLoader) {
    val ownerType = loader.loadClass("com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagAssem")
    private val base = loader.loadClass("com.ss.android.ugc.aweme.fcpanchor.access.BaseFeedMultiTagAssem")
    val managerType = loader.loadClass("X.0FHP")
    private val legacyType = loader.loadClass("X.0FP6")
    private val legacyBase = loader.loadClass("X.0FP5")
    private val serverType = loader.loadClass("X.0FgJ")
    private val makerType = loader.loadClass("X.0HNs")
    private val requestType = loader.loadClass("X.0DIV")
    private val callbackType = loader.loadClass("X.0COR")
    private val itemType = loader.loadClass("com.ss.android.ugc.aweme.feed.model.Aweme")
    private val vmType = loader.loadClass("com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagVM")
    private fun method(t: Class<*>, n: String, r: Class<*>, vararg p: Class<*>) = exactMethod(t, n, r, *p)
    private fun field(t: Class<*>, n: String, r: Class<*>) = exactField(t, n, r)
    val created = method(ownerType, "onViewCreated", Void.TYPE, View::class.java)
    val bind = method(managerType, "LJIIIZ", Int::class.javaPrimitiveType!!, requestType, callbackType)
    val reuse = method(ownerType, "t4", Void.TYPE, Int::class.javaPrimitiveType!!, itemType)
    val unbind = method(ownerType, "unBind", Void.TYPE)
    val destroyView = method(ownerType, "onDestroyView", Void.TYPE)
    val destroyHost = method(ownerType, "onHostDestroy", Void.TYPE)
    private val ownerManager = field(base, "LLJLILLLLZIIL", managerType)
    private val ownerMaker = field(ownerType, "LLLIIII", makerType)
    private val ownerVm = method(ownerType, "bt", vmType)
    // The public inherited accessor is checked, not a guessed framework field.
    private val container = ownerType.getMethod("getContainerView").apply {
        check(parameterCount == 0 && returnType == View::class.java &&
            Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers) &&
            !Modifier.isAbstract(modifiers)); isAccessible = true
    }
    private val vmItem = method(vmType, "getAweme", itemType)
    private val managerRoot = field(managerType, "LIZ", View::class.java)
    private val holder = loader.loadClass("X.0ECb")
    private val managerLegacy = field(managerType, "LIZIZ", holder)
    private val managerDefault = field(managerType, "LIZJ", holder)
    private val managerServer = field(managerType, "LIZLLL", serverType)
    private val managerMaker = field(managerType, "LJ", makerType)
    private val managerItem = field(managerType, "LJIIIIZZ", itemType)
    private val managerRequest = field(managerType, "LJIIJJI", requestType)
    private val disposed = field(managerType, "LJIIL", Boolean::class.javaPrimitiveType!!)
    private val serverFrame = field(serverType, "LLJJJ", FrameLayout::class.java)
    private val makerFrame = field(makerType, "LL", FrameLayout::class.java)
    private val requestItem = field(requestType, "LIZ", itemType)
    private val awemeType = method(itemType, "getAwemeType", Int::class.javaPrimitiveType!!)
    private val story = method(itemType, "getIsTikTokStory", Boolean::class.javaPrimitiveType!!)
    private val storyNormal = method(itemType, "getIsStoryToNormal", Boolean::class.javaPrimitiveType!!)
    private val storyType = method(itemType, "getStoryType", Int::class.javaPrimitiveType!!)
    private val photo = method(itemType, "getPhotoModeImageInfo",
        loader.loadClass("com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo"))
    private val images = method(itemType, "getImageInfos", List::class.java)
    private val room = method(itemType, "getRoomFeedCellStruct",
        loader.loadClass("com.ss.android.ugc.aweme.feed.model.live.RoomFeedCellStruct"))
    private val liveId = method(itemType, "getLiveId", Long::class.javaPrimitiveType!!)
    private val translated = method(itemType, "getIsPlayingTranslatedVideo", Boolean::class.javaPrimitiveType!!)
    private val video = method(itemType, "getVideo",
        loader.loadClass("com.ss.android.ugc.aweme.feed.model.Video"))

    init {
        check(ownerType.superclass == base && holder.isInterface)
        check(legacyType.superclass == legacyBase && legacyBase.superclass == FrameLayout::class.java &&
            FrameLayout::class.java.isAssignableFrom(legacyType) && holder.isAssignableFrom(legacyType))
    }
    fun isOwner(value: Any?): Boolean = value?.javaClass == ownerType
    fun isManager(value: Any?): Boolean = value?.javaClass == managerType
    /** These are event-registration hints, never authority for claiming a view. */
    fun manager(owner: Any): Any? = if (isOwner(owner)) ownerManager.get(owner)
        ?.takeIf { isManager(it) } else null

    private fun ordinary(item: Any): Boolean {
        if (item.javaClass != itemType || awemeType.invoke(item) != 0 ||
            story.invoke(item) != false || storyNormal.invoke(item) != false ||
            storyType.invoke(item) != 0 || photo.invoke(item) != null) return false
        val imageList = images.invoke(item)
        if (imageList != null && (imageList !is List<*> || imageList.isNotEmpty())) return false
        if (room.invoke(item) != null || liveId.invoke(item) != 0L ||
            translated.invoke(item) != false) return false
        // The translated guard must precede this potentially translated accessor.
        return video.invoke(item) != null
    }

    /** Throws only into the adapter's module-only safety boundary. Never logs host values. */
    fun resolve(owner: Any, callback: View, expectedRequest: Any? = null): VideoLabelAreaController.Binding? {
        if (!isOwner(owner)) return null
        val manager = manager(owner) ?: return null
        if (disposed.getBoolean(manager)) return null
        val root = container.invoke(owner) as? View ?: return null
        if (root !== callback || managerRoot.get(manager) !== root || root.javaClass != FrameLayout::class.java) return null
        val request = managerRequest.get(manager)?.takeIf { it.javaClass == requestType } ?: return null
        if (expectedRequest != null && expectedRequest !== request) return null
        val vm = ownerVm.invoke(owner)?.takeIf { it.javaClass == vmType } ?: return null
        val item = vmItem.invoke(vm)?.takeIf { it.javaClass == itemType } ?: return null
        val requestedItem = requestItem.get(request) ?: return null
        val managedItem = managerItem.get(manager) ?: return null
        if (item !== requestedItem || item !== managedItem || !ordinary(item)) return null
        val legacy = managerLegacy.get(manager)?.takeIf { it.javaClass == legacyType } as? View ?: return null
        if (managerDefault.get(manager) !== legacy) return null
        val server = managerServer.get(manager)?.takeIf { it.javaClass == serverType } ?: return null
        val maker = managerMaker.get(manager)?.takeIf { it.javaClass == makerType } ?: return null
        if (ownerMaker.get(owner) !== maker) return null
        val serverView = serverFrame.get(server) as? FrameLayout ?: return null
        val makerView = makerFrame.get(maker) as? FrameLayout ?: return null
        if (serverView.javaClass != FrameLayout::class.java || makerView.javaClass != FrameLayout::class.java ||
            legacy.parent !== root || serverView.parent !== root || makerView.parent !== root) return null
        // Recheck mutable/lazy sources after all getter calls. Two bt() results must be identical.
        if (ownerManager.get(owner) !== manager || ownerVm.invoke(owner) !== vm ||
            container.invoke(owner) !== root || managerRoot.get(manager) !== root ||
            disposed.getBoolean(manager) || managerRequest.get(manager) !== request ||
            vmItem.invoke(vm) !== item || requestItem.get(request) !== item || managerItem.get(manager) !== item ||
            managerLegacy.get(manager) !== legacy || managerDefault.get(manager) !== legacy ||
            managerServer.get(manager) !== server || managerMaker.get(manager) !== maker ||
            ownerMaker.get(owner) !== maker || serverFrame.get(server) !== serverView || makerFrame.get(maker) !== makerView) return null
        return VideoLabelAreaController.Binding(owner, callback, root, manager, root, vm, item,
            request, requestedItem, managedItem, legacy, serverView, makerView, ordinary = true,
            boundaryIds = BOUNDARY_IDS)
    }

    companion object {
        private val BOUNDARY_IDS = setOf(2131397052, 2131400082, 2131368691, 0x7f0a2d20, android.R.id.content)
        internal fun exactMethod(t: Class<*>, n: String, r: Class<*>, vararg p: Class<*>): Method =
            t.getDeclaredMethod(n, *p).apply {
                check(!Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers) && returnType == r)
                isAccessible = true
            }
        internal fun exactField(t: Class<*>, n: String, r: Class<*>): Field =
            t.getDeclaredField(n).apply {
                check(!Modifier.isStatic(modifiers) && type == r); isAccessible = true
            }
    }
}
