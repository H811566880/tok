package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import java.lang.reflect.InvocationTargetException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Typed host-shaped fixtures exercising the production Contract.resolve path. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35])
class VideoLabelAreaBindingTest {
    interface Holder
    class Callback
    class PhotoModeImageInfo
    class RoomFeedCellStruct
    class Video

    open class Base(val context: Context) {
        @JvmField var LLJLILLLLZIIL: Manager? = null
        @JvmField var containerValue: View? = null
        open fun getContainerView(): View = containerValue!!
    }

    class Owner(context: Context) : Base(context) {
        @JvmField var LLLIIII: Maker? = null
        @JvmField var vmValue: VM = VM(Item())
        @JvmField var secondVM: VM? = null
        @JvmField var vmReads = 0
        @JvmField var throwDownstream = false
        @JvmField var lifecycleAction: (() -> Unit)? = null
        fun bt(): VM { vmReads++; return if (vmReads > 1) secondVM ?: vmValue else vmValue }
        private fun downstream() { lifecycleAction?.invoke(); if (throwDownstream) error("fixture downstream") }
        fun onViewCreated(view: View) { containerValue = view; downstream() }
        fun t4(index: Int, item: Item) { downstream() }
        fun unBind() { downstream() }
        fun onDestroyView() { downstream() }
        fun onHostDestroy() { downstream() }
    }

    open class LegacyBase(context: Context) : FrameLayout(context)
    class Legacy(context: Context) : LegacyBase(context), Holder
    open class Server { @JvmField var LLJJJ: FrameLayout? = null }
    open class Maker { @JvmField var LL: FrameLayout? = null }
    class Request(@JvmField var LIZ: Item)
    class Manager {
        @JvmField var LIZ: View? = null
        @JvmField var LIZIZ: Holder? = null
        @JvmField var LIZJ: Holder? = null
        @JvmField var LIZLLL: Server? = null
        @JvmField var LJ: Maker? = null
        @JvmField var LJIIIIZZ: Item? = null
        @JvmField var LJIIJJI: Request? = null
        @JvmField var LJIIL = false
        @JvmField var throwDownstream = false
        @JvmField var bindAction: (() -> Unit)? = null
        fun LJIIIZ(request: Request, callback: Callback): Int {
            bindAction?.invoke()
            if (throwDownstream) error("fixture manager downstream")
            return 1
        }
    }
    class VM(@JvmField var itemValue: Item) {
        @JvmField var secondItem: Item? = null
        @JvmField var reads = 0
        fun getAweme(): Item {
            reads++
            return if (reads > 1) secondItem ?: itemValue else itemValue
        }
    }
    class Item {
        @JvmField var awemeTypeValue = 0
        @JvmField var storyValue = false
        @JvmField var storyNormalValue = false
        @JvmField var storyTypeValue = 0
        @JvmField var photoValue: PhotoModeImageInfo? = null
        @JvmField var imagesValue: List<Any>? = null
        @JvmField var roomValue: RoomFeedCellStruct? = null
        @JvmField var liveIdValue = 0L
        @JvmField var translatedValue = false
        @JvmField var videoValue: Video? = Video()
        @JvmField var videoReads = 0
        @JvmField var throwAt: String? = null
        @JvmField var onGetter: ((String) -> Unit)? = null
        private fun check(name: String) { onGetter?.invoke(name); if (throwAt == name) error("fixture getter: $name") }

        fun getAwemeType(): Int { check("awemeType"); return awemeTypeValue }
        fun getIsTikTokStory(): Boolean { check("story"); return storyValue }
        fun getIsStoryToNormal(): Boolean { check("storyNormal"); return storyNormalValue }
        fun getStoryType(): Int { check("storyType"); return storyTypeValue }
        fun getPhotoModeImageInfo(): PhotoModeImageInfo? { check("photo"); return photoValue }
        fun getImageInfos(): List<Any>? { check("images"); return imagesValue }
        fun getRoomFeedCellStruct(): RoomFeedCellStruct? { check("room"); return roomValue }
        fun getLiveId(): Long { check("liveId"); return liveIdValue }
        fun getIsPlayingTranslatedVideo(): Boolean { check("translated"); return translatedValue }
        fun getVideo(): Video? { videoReads++; check("video"); return videoValue }
    }

    /** Public API for parent Hook-init integration tests; all objects remain mutable fixtures. */
    class Host(context: Context) {
        val root = FrameLayout(context)
        val owner = Owner(context)
        val manager = Manager()
        val item = Item()
        val request = Request(item)
        val legacy = Legacy(context)
        val serverFrame = FrameLayout(context)
        val makerFrame = FrameLayout(context)
        val server = Server().also { it.LLJJJ = serverFrame }
        val maker = Maker().also { it.LL = makerFrame }
        val vm = VM(item)
        val callback = FrameLayout(context)
        init { reset() }
        fun reset() {
            legacy.id=VideoLabelAreaController.LEGACY_ID; serverFrame.id=VideoLabelAreaController.SERVER_ID
            root.removeAllViews()
            root.addView(legacy); root.addView(serverFrame); root.addView(makerFrame)
            owner.containerValue = root; owner.LLJLILLLLZIIL = manager; owner.LLLIIII = maker
            owner.vmValue = vm; owner.secondVM = null; owner.vmReads = 0
            manager.LIZ = root; manager.LIZIZ = legacy; manager.LIZJ = legacy
            manager.LIZLLL = server; manager.LJ = maker; manager.LJIIIIZZ = item
            manager.LJIIJJI = request; manager.LJIIL = false
            vm.itemValue = item; vm.secondItem = null; vm.reads = 0
            item.awemeTypeValue = 0; item.storyValue = false; item.storyNormalValue = false
            item.storyTypeValue = 0; item.photoValue = null; item.imagesValue = null
            item.roomValue = null; item.liveIdValue = 0L; item.translatedValue = false
            item.videoValue = Video(); item.videoReads = 0; item.throwAt = null
        }
        fun throwDownstream(enabled: Boolean) { owner.throwDownstream = enabled; manager.throwDownstream = enabled }

        /** Aliases every host binary name to a typed nested fixture Class. */
        fun loader(): ClassLoader {
            val aliases = mapOf(
                "com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagAssem" to Owner::class.java,
                "com.ss.android.ugc.aweme.fcpanchor.access.BaseFeedMultiTagAssem" to Base::class.java,
                "X.0FHP" to Manager::class.java, "X.0FP6" to Legacy::class.java,
                "X.0FP5" to LegacyBase::class.java, "X.0FgJ" to Server::class.java,
                "X.0HNs" to Maker::class.java, "X.0DIV" to Request::class.java,
                "X.0COR" to Callback::class.java, "X.0ECb" to Holder::class.java,
                "com.ss.android.ugc.aweme.feed.model.Aweme" to Item::class.java,
                "com.ss.android.ugc.aweme.fcpanchor.access.VideoFeedMultiTagVM" to VM::class.java,
                "com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo" to PhotoModeImageInfo::class.java,
                "com.ss.android.ugc.aweme.feed.model.live.RoomFeedCellStruct" to RoomFeedCellStruct::class.java,
                "com.ss.android.ugc.aweme.feed.model.Video" to Video::class.java
            )
            return object : ClassLoader(Host::class.java.classLoader) {
                override fun loadClass(name: String, resolve: Boolean): Class<*> =
                    aliases[name] ?: super.loadClass(name, resolve)
            }
        }
    }

    private fun contract(host: Host) = VideoLabelAreaContract(host.loader())
    private fun resolve(host: Host, callback: View = host.root, expected: Any? = host.request) =
        contract(host).resolve(host.owner, callback, expected)

    @Test fun ordinaryVideoResolvesWithExactHostIdentities() {
        val host = Host(org.robolectric.RuntimeEnvironment.getApplication<Application>())
        val binding = resolve(host)
        assertNotNull("production resolve rejected the ordinary fixture", binding)
        assertSame(host.owner, binding!!.owner); assertSame(host.root, binding.callback)
        assertSame(host.root, binding.container); assertSame(host.manager, binding.manager)
        assertSame(host.root, binding.managerRoot); assertSame(host.vm, binding.vm)
        assertSame(host.item, binding.currentItem); assertSame(host.request, binding.request)
        assertSame(host.item, binding.requestItem); assertSame(host.item, binding.managerItem)
        assertSame(host.legacy, binding.legacy); assertSame(host.serverFrame, binding.server)
        assertSame(host.makerFrame, binding.maker); assertTrue(binding.ordinary); assertTrue(binding.valid)
    }

    @Test fun callbackContainerAndManagerRootMustBeSameView() {
        run { val h=Host(org.robolectric.RuntimeEnvironment.getApplication<Application>()); assertNull(resolve(h, FrameLayout(h.root.context))) }
        run { val h=Host(org.robolectric.RuntimeEnvironment.getApplication<Application>()); h.owner.containerValue=FrameLayout(h.root.context); assertNull(resolve(h)) }
        run { val h=Host(org.robolectric.RuntimeEnvironment.getApplication<Application>()); h.manager.LIZ=FrameLayout(h.root.context); assertNull(resolve(h)) }
    }

    private fun host() = Host(org.robolectric.RuntimeEnvironment.getApplication<Application>())
    @Test fun currentRequestAndManagerItemRequireReferentialIdentity() {
        run { val h=host(); h.request.LIZ=Item(); assertNull(resolve(h)) }
        run { val h=host(); h.manager.LJIIIIZZ=Item(); assertNull(resolve(h)) }
        run { val h=host(); h.vm.itemValue=Item(); assertNull(resolve(h)) }
        val h=host(); assertNull(resolve(h, expected=Request(h.item)))
        assertNotNull(resolve(h, expected=h.request))
    }

    @Test fun missingDisposedAndSplitHolderBindingsFailClosed() {
        val changes: List<(Host) -> Unit> = listOf(
            { it.owner.LLJLILLLLZIIL=null }, { it.manager.LJIIL=true },
            { it.manager.LJIIJJI=null }, { it.manager.LIZIZ=null },
            { it.manager.LIZJ=object:Holder{} }, { it.owner.LLLIIII=Maker() },
            { it.manager.LIZLLL=Server() }, { it.manager.LJ=Maker() },
            { it.server.LLJJJ=object:FrameLayout(it.root.context){} },
            { it.maker.LL=object:FrameLayout(it.root.context){} },
            { it.root.removeView(it.legacy) }, { it.root.removeView(it.serverFrame) },
            { it.root.removeView(it.makerFrame) }
        )

        changes.forEachIndexed { index, change ->
            val h=host(); change(h); assertNull("mutation $index",resolve(h))
        }
        val h=host()
        assertNull(contract(h).resolve(Any(),h.root,h.request))
        h.owner.containerValue=object:FrameLayout(h.root.context){}
        h.manager.LIZ=h.owner.containerValue
        assertNull(resolve(h,h.owner.containerValue!!))
    }
    @Test fun lazyVmAndItemChangesAreRejectedBySecondRead() {
        run { val h=host(); h.owner.secondVM=VM(h.item); assertNull(resolve(h)) }
        run { val h=host(); h.vm.secondItem=Item(); assertNull(resolve(h)) }
        run { val h=host(); assertNotNull(resolve(h)); assertEquals(2,h.owner.vmReads); assertEquals(2,h.vm.reads) }
    }

    @Test fun everyMutableBindingIdentityIsRecheckedAfterGetters() {
        val changes: List<(Host) -> Unit> = listOf(
            { it.owner.LLJLILLLLZIIL=Manager() }, { it.owner.vmValue=VM(it.item) },
            { it.owner.containerValue=FrameLayout(it.root.context) },
            { it.manager.LIZ=FrameLayout(it.root.context) }, { it.manager.LJIIL=true },
            { it.manager.LJIIJJI=Request(it.item) }, { it.vm.itemValue=Item() },
            { it.request.LIZ=Item() }, { it.manager.LJIIIIZZ=Item() },
            { it.manager.LIZIZ=Legacy(it.root.context) },
            { it.manager.LIZJ=Legacy(it.root.context) },
            { it.manager.LIZLLL=Server() }, { it.manager.LJ=Maker() },
            { it.owner.LLLIIII=Maker() },

            { it.server.LLJJJ=FrameLayout(it.root.context) },
            { it.maker.LL=FrameLayout(it.root.context) }
        )
        changes.forEachIndexed { index, change ->
            val h=host(); var fired=false
            h.item.onGetter={ name -> if(name=="video" && !fired) { fired=true; change(h) } }
            assertNull("double-read identity $index",resolve(h)); assertTrue(fired)
        }
    }
    @Test fun nonordinaryItemsRejectBeforeVideoAccessor() {
        val changes: List<(Item) -> Unit> = listOf(
            { it.awemeTypeValue=1 }, { it.storyValue=true },
            { it.storyNormalValue=true }, { it.storyTypeValue=1 },
            { it.photoValue=PhotoModeImageInfo() }, { it.imagesValue=listOf(Any()) },

            { it.roomValue=RoomFeedCellStruct() }, { it.liveIdValue=1L },
            { it.translatedValue=true }
        )
        changes.forEachIndexed { index, change ->
            val h=host(); change(h.item)
            assertNull("ordinary gate $index",resolve(h)); assertEquals(0,h.item.videoReads)
        }
        run { val h=host(); h.item.imagesValue=emptyList(); assertNotNull(resolve(h)); assertEquals(1,h.item.videoReads) }
        run { val h=host(); h.item.videoValue=null; assertNull(resolve(h)); assertEquals(1,h.item.videoReads) }
    }
    @Test fun translatedGateSkipsThrowingVideoGetterAndGetterFailuresPropagate() {
        run { val h=host(); h.item.translatedValue=true; h.item.throwAt="video"
            assertNull(resolve(h)); assertEquals(0,h.item.videoReads) }

        listOf("awemeType","story","storyNormal","storyType","photo","images","room","liveId","translated","video").forEach { getter ->
            val h=host(); h.item.throwAt=getter
            try { resolve(h); fail("getter $getter must propagate into adapter safety") }
            catch (e:InvocationTargetException) { assertTrue(e.cause is IllegalStateException) }
        }
    }
}
