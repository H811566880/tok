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
@Config(application = Application::class, sdk = [35])
class PublishMetadataContractTest {
    class Creator(val region: String?)
    class Item(val aid: String?, val desc: String?, val createTime: Long, val author: Creator?)
    class Params(val aweme: Item?)
    class Tux(context: Context) : TextView(context)
    open class UI { fun getContainerView(): View? = null }
    open class Slot : UI() { fun getContentView(): View? = null }
    open class Base : Slot()
    class Author : Base() {
        @JvmField var LLLIIIL: Tux? = null
        @JvmField var LLLIIIIL: Tux? = null
        @JvmField var LLLILZ: View? = null
        @JvmField var LLJZIJLIL: Int? = 1
        fun Or(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    class Desc : Base() {
        fun Or(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun Un(): View? = getContainerView()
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
    @Test fun completeNewAbiResolvesExactTypedMembersAndDistinctInheritedGetters() {
        val m = PublishMetadataContract.resolve(loader(), Desc::class.java, Author::class.java)
        assertEquals("LLLIIIL", m.nativeTimeField.name)
        assertEquals("LLLIIIIL", m.nicknameField.name)
        assertEquals("LLLILZ", m.authorStripField.name)
        assertEquals("Or", m.authorBind.name); assertEquals("Or", m.rebind.name)
        assertEquals("X1", m.authorUpdate.name); assertEquals("X1", m.bind.name)
        assertEquals("Un", m.authorRoot.name); assertEquals("Un", m.ownerRoot?.name)
        assertEquals(Slot::class.java, m.authorContent?.declaringClass)
        assertEquals(Slot::class.java, m.descContent?.declaringClass)
        assertEquals(Tux::class.java, m.nativeTimeField.type)
        assertEquals(View::class.java, m.authorStripField.type)
    }
    @Test fun completeLegacyStillAllowsAbsentInheritedContentGetter() {
        val m = PublishMetadataContract.resolve(loader(), OldDesc::class.java, OldAuthor::class.java)
        assertEquals("LLJLL", m.nativeTimeField.name)
        assertEquals("Rr", m.authorBind.name); assertEquals("U1", m.bind.name)
        assertNull(m.authorContent); assertNull(m.descContent)
    }
    @Test fun mixedGenerationsAreNeverCombined() {
        rejected(OldAuthor::class.java, Desc::class.java)
        rejected(Author::class.java, OldDesc::class.java)
    }
    @Test fun wrongExactTextFieldTypeIsRejectedEvenThoughTextViewCompatible() {
        rejected(overrides = mapOf("com.bytedance.tux.input.TuxTextView" to TextView::class.java))
    }
    @Test fun wrongModelAndHierarchyAreRejected() {
        rejected(overrides = mapOf("com.ss.android.ugc.aweme.profile.model.User" to Any::class.java))
        rejected(overrides = mapOf("com.ss.android.ugc.feed.platform.cell.BaseCellSlotComponent" to Slot::class.java))
        rejected(overrides = mapOf("com.bytedance.assem.arch.reused.ReusedUISlotAssem" to Base::class.java))
    }

    class StaticAuthor : Base() {
        @JvmField var LLLIIIL: Tux? = null
        @JvmField var LLLIIIIL: Tux? = null
        @JvmField var LLLILZ: View? = null
        fun Or(item: Params?) = Unit
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        companion object { @JvmStatic fun X1(item: Any?) = Unit }
    }
    abstract class AbstractDesc : Base() {
        fun Or(item: Params?) = Unit
        abstract fun X1(item: Any?)
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class WrongReturnDesc : Base() {
        fun Or(item: Params?) = Unit
        fun X1(item: Any?) = 7
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class WrongParamsDesc : Base() {
        fun Or(item: Any?) = Unit
        fun X1(item: Any?) = Unit
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
        fun onHostDestroy() = Unit
    }
    class MissingDestroyDesc : Base() {
        fun Or(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
        fun onDestroyView() = Unit
    }
    class WrongStripAuthor : Base() {
        @JvmField var LLLIIIL: Tux? = null
        @JvmField var LLLIIIIL: Tux? = null
        @JvmField var LLLILZ: Int? = 1
        fun Or(item: Params?) = Unit
        fun X1(item: Any?) = Unit
        fun Un(): View? = getContainerView()
        fun onViewCreated(view: View) = Unit
    }
    @Test fun staticAbstractWrongReturnWrongParametersAndMissingDestroyAreRejected() {
        rejected(author = StaticAuthor::class.java)
        rejected(desc = AbstractDesc::class.java)
        rejected(desc = WrongReturnDesc::class.java)
        rejected(desc = WrongParamsDesc::class.java)
        rejected(desc = MissingDestroyDesc::class.java)
        rejected(author = WrongStripAuthor::class.java)
    }
}
