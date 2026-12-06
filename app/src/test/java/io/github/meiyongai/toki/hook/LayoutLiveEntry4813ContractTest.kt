package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
class LayoutLiveEntry4813ContractTest {
    class WrongReturn {
        @JvmField var LLJJJIL: ImageView? = null
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        fun q2(context: Context): ImageView? = LLJJJIL
        fun onDestroyView() {}
    }
    class WrongField {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: View? = null
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() {}
    }
    class StaticCreate {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: ImageView? = null
        fun onDestroyView() {}
        companion object { @JvmStatic fun q2(context: Context): View? = null }
    }
    class StaticDestroy {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: ImageView? = null
        fun q2(context: Context): View? = LLJJJIL
        companion object { @JvmStatic fun onDestroyView() {} }
    }
    class StaticField {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView() {}
        companion object { @JvmField var LLJJJIL: ImageView? = null }
    }
    abstract class AbstractCreate {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: ImageView? = null
        abstract fun q2(context: Context): View?
        fun onDestroyView() {}
    }
    abstract class AbstractDestroy {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: ImageView? = null
        fun q2(context: Context): View? = LLJJJIL
        abstract fun onDestroyView()
    }
    class WrongDestroy {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: ImageView? = null
        fun q2(context: Context): View? = LLJJJIL
        fun onDestroyView(): Any? = null
    }
    class WrongArgs {
        @JvmField var LLJJJ = LayoutLiveEntry4813.START_CENTER_VERTICAL
        fun getTag(): String = "live"
        @JvmField var LLJJJIL: ImageView? = null
        fun q2(): View? = LLJJJIL
        fun onDestroyView() {}
    }
    @Test fun rejectsEveryWrongStaticAbstractOrDescriptorShape() {
        for (type in listOf(WrongReturn::class.java, WrongField::class.java, StaticCreate::class.java,
            StaticDestroy::class.java, StaticField::class.java, AbstractCreate::class.java,
            AbstractDestroy::class.java, WrongDestroy::class.java, WrongArgs::class.java)) {
            assertThrows("must reject ${type.name}", Exception::class.java) {
                LayoutLiveEntry4813.contract(HostSymbols.HOST_4813_IDENTITY) { type }
            }
        }
    }
    @Test fun exactContractPreservesFieldAndNullIdentity() {
        val contract = LayoutLiveEntry4813.contract(HostSymbols.HOST_4813_IDENTITY) {
            LayoutLiveEntry4813InstallTest.Generator::class.java
        }!!
        val owner = LayoutLiveEntry4813InstallTest.Generator()
        assertNull(contract.create.invoke(owner, RuntimeEnvironment.getApplication<Application>()))
        val image = ImageView(RuntimeEnvironment.getApplication<Application>())
        owner.LLJJJIL = image
        assertSame(image, contract.image.get(owner))
        assertSame(image, contract.create.invoke(owner, RuntimeEnvironment.getApplication<Application>()))
    }
}
