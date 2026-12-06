package io.github.meiyongai.toki.hook

import android.app.Application
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises production exact-member helpers, not invented host or APK method bodies. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28, 35])
class VideoLabelAreaExactReflectionTest {
    interface Holder
    open class Parent {
        @JvmField var inheritedField: View? = null
        fun inheritedGetter(): View? = null
    }
    class Fixture : Parent() {
        @JvmField var view: View? = null
        @JvmField var holder: Holder? = null
        @JvmField var disposed: Boolean = false
        private fun privateGetter(): View? = null
        fun getter(): View? = null
        fun overloaded(value: Int): View? = null
        fun overloaded(value: String): View? = null
        fun count(): Int = 0
        companion object {
            @JvmField var staticField: View? = null
            @JvmStatic fun staticGetter(): View? = null
        }
    }
    abstract class AbstractFixture { abstract fun getter(): View? }

    private fun reject(block: () -> Unit) {
        try { block(); fail("Expected exact-member rejection") }
        catch (_: ReflectiveOperationException) { }
        catch (_: IllegalStateException) { }
    }

    @Test fun acceptsOnlyDeclaredConcreteInstanceZeroArgumentGetter() {
        val method = VideoLabelAreaContract.exactMethod(Fixture::class.java, "getter", View::class.java)
        assertEquals(Fixture::class.java, method.declaringClass)
        assertEquals(View::class.java, method.returnType)
        assertEquals(0, method.parameterCount)
        assertNull(method.invoke(Fixture()))
        val privateMethod = VideoLabelAreaContract.exactMethod(Fixture::class.java, "privateGetter", View::class.java)
        assertNull(privateMethod.invoke(Fixture()))
    }
    @Test fun rejectsCovariantOrObjectReturnGuessInsteadOfExactReturn() {
        reject { VideoLabelAreaContract.exactMethod(Fixture::class.java, "getter", Any::class.java) }
        reject { VideoLabelAreaContract.exactMethod(Fixture::class.java, "count", Int::class.javaObjectType) }
        assertEquals(Int::class.javaPrimitiveType, VideoLabelAreaContract.exactMethod(
            Fixture::class.java, "count", Int::class.javaPrimitiveType!!).returnType)
    }
    @Test fun rejectsStaticAndAbstractGetters() {
        reject { VideoLabelAreaContract.exactMethod(Fixture::class.java, "staticGetter", View::class.java) }
        reject { VideoLabelAreaContract.exactMethod(AbstractFixture::class.java, "getter", View::class.java) }
    }
    @Test fun rejectsInheritedGetterRatherThanSearchingUnknownFramework() {
        reject { VideoLabelAreaContract.exactMethod(Fixture::class.java, "inheritedGetter", View::class.java) }
    }
    @Test fun argumentListMustMatchExactlyAndDoesNotSelectByArity() {
        reject { VideoLabelAreaContract.exactMethod(Fixture::class.java, "overloaded", View::class.java) }
        reject { VideoLabelAreaContract.exactMethod(Fixture::class.java, "overloaded", View::class.java, Long::class.javaPrimitiveType!!) }
        val exact = VideoLabelAreaContract.exactMethod(Fixture::class.java, "overloaded", View::class.java, Int::class.javaPrimitiveType!!)
        assertArrayEquals(arrayOf(Int::class.javaPrimitiveType!!), exact.parameterTypes)
    }
    @Test fun acceptsExactInstanceFieldIncludingPrimitiveDisposedFlag() {
        val field = VideoLabelAreaContract.exactField(Fixture::class.java, "view", View::class.java)
        assertEquals(Fixture::class.java, field.declaringClass)
        assertNull(field.get(Fixture()))
        val disposed = VideoLabelAreaContract.exactField(Fixture::class.java, "disposed", Boolean::class.javaPrimitiveType!!)
        assertFalse(disposed.getBoolean(Fixture()))
        reject { VideoLabelAreaContract.exactField(Fixture::class.java, "disposed", Boolean::class.javaObjectType) }
    }
    @Test fun holderInterfaceMustNeverBeReflectedOrCastAsView() {
        assertEquals(Holder::class.java, VideoLabelAreaContract.exactField(Fixture::class.java, "holder", Holder::class.java).type)
        reject { VideoLabelAreaContract.exactField(Fixture::class.java, "holder", View::class.java) }
        reject { VideoLabelAreaContract.exactField(Fixture::class.java, "view", Any::class.java) }
    }
    @Test fun rejectsStaticAndInheritedFieldGuesses() {
        reject { VideoLabelAreaContract.exactField(Fixture::class.java, "staticField", View::class.java) }
        reject { VideoLabelAreaContract.exactField(Fixture::class.java, "inheritedField", View::class.java) }
    }
}
