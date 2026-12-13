package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Small reflection fixtures; real instructions and inherited owners live in the APK test. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35])
class PublishMetadata4813ContractTest {
    class Creator(val region: String?)
    class Item(val aid: String?, val desc: String?, val createTime: Long, val author: Creator?)
    class Params(val aweme: Item?)
    class Tux(context: Context) : TextView(context)
    open class UI { fun getContainerView(): View? = null }
    open class Slot : UI() { fun getContentView(): View? = null }
    open class Base : Slot()
    class Author : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class Desc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class Author4823 : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLLF: View? = null
        fun tt(item: Params?) = Unit
        fun d2(item: Any?) = Unit
        fun Zn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class Desc4823 : Base() {
        fun tt(item: Params?) = Unit
        fun d2(item: Any?) = Unit
        fun Zn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    // Deliberately no getContentView(): the legacy absent-getter path is supported.
    class OldAuthor {
        @JvmField var LLJLL: TextView? = null
        @JvmField var LLJLILLLLZIIL: TextView? = null
        @JvmField var LLJZIJLIL: View? = null
        fun Rr(item: Params?) = Unit
        fun U1(item: Any?) = Unit
        fun bo(): View? = null
        fun onViewCreated(view: View) = Unit
    }
    class OldDesc {
        fun Rr(item: Params?) = Unit
        fun U1(item: Any?) = Unit
        fun bo(): View? = null
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    private fun loader(overrides: Map<String, Class<*>> = emptyMap()) = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String): Class<*> = overrides[name] ?: when (name) {
            "com.ss.android.ugc.aweme.feed.model.Aweme" -> Item::class.java
            "com.ss.android.ugc.aweme.feed.model.VideoItemParams" -> Params::class.java
            "com.ss.android.ugc.aweme.profile.model.User" -> Creator::class.java
            "com.bytedance.tux.input.TuxTextView" -> Tux::class.java
            "com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" -> Base::class.java
            "com.bytedance.assem.arch.reused.ReusedUISlotAssem" -> Slot::class.java
            "com.bytedance.assem.arch.reused.ReusedUIAssem" -> UI::class.java
            else -> super.loadClass(name)
        }
    }
    private fun rejected(author: Class<*> = Author::class.java, desc: Class<*> = Desc::class.java,
                         overrides: Map<String, Class<*>> = emptyMap()) {
        assertTrue(runCatching { PublishMetadataContract.resolve(loader(overrides), desc, author) }.isFailure)
    }
    @Test fun exact4823IdentitySelectsItsOwnAbiWithoutChangingOldIdentityFallbacks() {
        val m = PublishMetadataContract.resolve(loader(), Desc4823::class.java, Author4823::class.java,
            HostSymbols.HOST_4823_IDENTITY)
        assertEquals(PublishMetadataContract.Abi("LLJLL", "LLJLILLLLZIIL", "LLLF", "tt", "d2", "Zn"),
            PublishMetadataContract.exact4823Abi)
        assertEquals("tt", m.authorBind.name); assertEquals("tt", m.rebind.name)
        assertEquals("d2", m.authorUpdate.name); assertEquals("d2", m.bind.name)
        assertEquals("Zn", m.authorRoot.name); assertEquals("Zn", m.ownerRoot?.name)
        assertEquals(Slot::class.java, m.authorContent?.declaringClass)
    }

    @Test fun exact4823AbiIsRejectedForOtherOrUnknownHostIdentities() {
        for (identity in listOf(null, HostSymbols.HOST_4813_IDENTITY, HostSymbols.HOST_4821_IDENTITY, "unknown")) {
            assertTrue("4823-only callback ABI must not resolve for identity=$identity", runCatching {
                PublishMetadataContract.resolve(loader(), Desc4823::class.java, Author4823::class.java, identity)
            }.isFailure)
        }
    }
    @Test fun complete4813AbiResolvesWholeStripAndSeparateInheritedRoots() {
        val m = PublishMetadataContract.resolve(loader(), Desc::class.java, Author::class.java)
        assertEquals(PublishMetadataContract.Abi("LLJLL", "LLJLILLLLZIIL", "LLL", "Ws", "Y1", "Yn"), PublishMetadataContract.exact4813Abi)
        assertEquals("LLJLL", m.nativeTimeField.name)
        assertEquals("LLJLILLLLZIIL", m.nicknameField.name)
        assertEquals("LLL", m.authorStripField.name)
        assertNotEquals("LLJZIJLIL", m.authorStripField.name)
        assertEquals("Ws", m.authorBind.name); assertEquals("Ws", m.rebind.name)
        assertEquals("Y1", m.authorUpdate.name); assertEquals("Y1", m.bind.name)
        assertEquals("Yn", m.authorRoot.name); assertEquals("Yn", m.ownerRoot?.name)
        assertEquals(Slot::class.java, m.authorContent?.declaringClass)
        assertEquals(Slot::class.java, m.descContent?.declaringClass)
        assertEquals(UI::class.java, Desc::class.java.getMethod("getContainerView").declaringClass)
        assertEquals(Tux::class.java, m.nativeTimeField.type)
        assertEquals(Tux::class.java, m.nicknameField.type)
        assertEquals(View::class.java, m.authorStripField.type)
        assertEquals(Params::class.java, m.rebind.parameterTypes.single())
        assertEquals(Any::class.java, m.bind.parameterTypes.single())
        assertEquals(listOf("onViewCreated", "onDestroyView", "onHostDestroy"), listOf(m.create.name, m.destroy.name, m.hostDestroy.name))
        assertEquals(Item::class.java, m.model.returnType)
        assertEquals(Creator::class.java, m.author.returnType)
        assertEquals(Long::class.javaPrimitiveType, m.timestamp.returnType)
    }
    @Test fun exact4813NeverBorrowsLegacyOr4804FieldsCallbacksOrModels() {
        rejected(OldAuthor::class.java, Desc::class.java)
        rejected(Author::class.java, OldDesc::class.java)
        rejected(author = Mixed4804Author::class.java)
        rejected(desc = Mixed4804Desc::class.java)
        rejected(overrides = mapOf("com.bytedance.tux.input.TuxTextView" to TextView::class.java))
        rejected(overrides = mapOf("com.ss.android.ugc.aweme.profile.model.User" to Any::class.java))
        rejected(overrides = mapOf("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" to Slot::class.java))
        rejected(overrides = mapOf("com.bytedance.assem.arch.reused.ReusedUISlotAssem" to Base::class.java))
    }
    @Test fun exact4813MissingWrongPrivateAndStaticFieldsAreRejected() {
        listOf(MissingTimeAuthor::class.java, MissingNicknameAuthor::class.java, MissingStripAuthor::class.java,
            WrongTimeAuthor::class.java, WrongNicknameAuthor::class.java, WrongStripAuthor::class.java,
            PrivateTimeAuthor::class.java, PrivateNicknameAuthor::class.java, PrivateStripAuthor::class.java,
            StaticTimeAuthor::class.java, StaticNicknameAuthor::class.java, StaticStripAuthor::class.java).forEach { rejected(author = it) }
    }
    @Test fun exact4813RejectsAbstractPrivateStaticNativeWrongAndMissingCallbacks() {
        listOf(StaticUpdateAuthor::class.java, PrivateUpdateAuthor::class.java, AbstractUpdateAuthor::class.java,
            NativeUpdateAuthor::class.java, WrongReturnAuthor::class.java, WrongParamsAuthor::class.java,
            MissingTypedAuthor::class.java, StaticTypedAuthor::class.java, PrivateTypedAuthor::class.java,
            AbstractRootAuthor::class.java, StaticRootAuthor::class.java, PrivateRootAuthor::class.java,
            MissingCreateAuthor::class.java).forEach { rejected(author = it) }
        listOf(StaticUpdateDesc::class.java, PrivateUpdateDesc::class.java, AbstractUpdateDesc::class.java,
            NativeUpdateDesc::class.java, WrongReturnDesc::class.java, WrongParamsDesc::class.java,
            MissingDestroyDesc::class.java, MissingHostDestroyDesc::class.java,
            StaticDestroyDesc::class.java, PrivateDestroyDesc::class.java,
            AbstractDestroyDesc::class.java, MissingCreateDesc::class.java).forEach { rejected(desc = it) }
    }
    @Test fun exact4813ModelReadsCurrentCallbackParamsAndNeverCachesAuthorState() {
        val members = PublishMetadataContract.resolve(loader(), Desc::class.java, Author::class.java)
        assertEquals(Params::class.java, members.model.declaringClass)
        assertEquals(Item::class.java, members.author.declaringClass)
        assertEquals(Creator::class.java, members.region.declaringClass)
        val first = Item("one", "first", 11L, Creator("JP"))
        val second = Item("two", "second", 22L, Creator("GB"))
        listOf(first, second, first).forEach { current ->
            val model = members.model.invoke(Params(current))
            assertTrue(model === current)
            assertEquals(current.aid, members.videoId.invoke(model))
            assertEquals(current.createTime, members.timestamp.invoke(model))
            assertEquals(current.author?.region, members.region.invoke(members.author.invoke(model)))
        }
        assertNull(members.model.invoke(Params(null)))
    }
    @Test fun legacyAnd4804AbisRemainFrozenAlongside4813() {
        assertEquals(PublishMetadataContract.Abi("LLJLL", "LLJLILLLLZIIL", "LLJZIJLIL", "Rr", "U1", "bo"), PublishMetadataContract.legacyAbi)
        assertEquals(PublishMetadataContract.Abi("LLLIIIL", "LLLIIIIL", "LLLILZ", "Or", "X1", "Un"), PublishMetadataContract.exact4804Abi)
        val m = PublishMetadataContract.resolve(loader(), OldDesc::class.java, OldAuthor::class.java)
        assertEquals("Rr", m.authorBind.name); assertEquals("U1", m.bind.name)
        assertNull(m.authorContent); assertNull(m.descContent)
    }

    class MissingTimeAuthor : Base() {

        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class WrongTimeAuthor : Base() {
        @JvmField var LLJLL: TextView? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class PrivateTimeAuthor : Base() {
        private var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class StaticTimeAuthor : Base() {
        companion object { @JvmField var LLJLL: Tux? = null }
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class MissingNicknameAuthor : Base() {
        @JvmField var LLJLL: Tux? = null

        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class WrongNicknameAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: TextView? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class PrivateNicknameAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        private var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class StaticNicknameAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        companion object { @JvmField var LLJLILLLLZIIL: Tux? = null }
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class MissingStripAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null

        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class WrongStripAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: Int? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class PrivateStripAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        private var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class StaticStripAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        companion object { @JvmField var LLL: View? = null }
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class StaticUpdateAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        companion object { @JvmStatic fun Y1(item: Any?) = Unit }
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class PrivateUpdateAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        private fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    abstract class AbstractUpdateAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        abstract fun Y1(item: Any?)
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class NativeUpdateAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        external fun Y1(item: Any?)
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class WrongReturnAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = 7
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class WrongParamsAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Any?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class MissingCreateAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()

    }
    class StaticUpdateDesc : Base() {
        fun Ws(item: Params?) = Unit
        companion object { @JvmStatic fun Y1(item: Any?) = Unit }
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class PrivateUpdateDesc : Base() {
        fun Ws(item: Params?) = Unit
        private fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    abstract class AbstractUpdateDesc : Base() {
        fun Ws(item: Params?) = Unit
        abstract fun Y1(item: Any?)
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class NativeUpdateDesc : Base() {
        fun Ws(item: Params?) = Unit
        external fun Y1(item: Any?)
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class WrongReturnDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = 7
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class WrongParamsDesc : Base() {
        fun Ws(item: Any?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class MissingCreateDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()

        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class MissingTypedAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip

        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class StaticTypedAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        companion object { @JvmStatic fun Ws(item: Params?) = Unit }
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class PrivateTypedAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        private fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    abstract class AbstractRootAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        abstract fun Yn(): View?
        fun onViewCreated(view: View) = Unit
    }
    class StaticRootAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        companion object { @JvmStatic fun Yn(): View? = null }
        fun onViewCreated(view: View) = Unit
    }
    class PrivateRootAuthor : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        private fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class Mixed4804Author : Base() {
        @JvmField var LLJLL: Tux? = null
        @JvmField var LLJLILLLLZIIL: Tux? = null
        @JvmField var LLL: View? = null
        @JvmField var LLJZIJLIL: View? = null // dot separator, deliberately not the strip
        fun Or(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class Mixed4804Desc : Base() {
        fun Ws(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class MissingDestroyDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit

        fun onHostDestroy() = Unit
    }
    class MissingHostDestroyDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit

    }
    class StaticDestroyDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        companion object { @JvmStatic fun onDestroyView() = Unit }
        fun onHostDestroy() = Unit
    }
    class PrivateDestroyDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        private fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    abstract class AbstractDestroyDesc : Base() {
        fun Ws(item: Params?) = Unit
        fun Y1(item: Any?) = Unit
        fun Yn(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        abstract fun onDestroyView()
        fun onHostDestroy() = Unit
    }
}
