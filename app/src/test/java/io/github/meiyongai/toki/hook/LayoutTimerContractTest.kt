package io.github.meiyongai.toki.hook

import android.content.Context
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test

class LayoutTimerContractTest {
    class Legacy { fun LJIIJ(context: Context, group: ViewGroup) {} }
    class Current {
        fun LJIIIZ(context: Context, group: ViewGroup) {}
        fun LJIIJ(): Any = Any()
    }
    class Ambiguous {
        fun first(context: Context, group: ViewGroup) {}
        fun second(context: Context, group: ViewGroup) {}
    }
    class Wrong { fun candidate(context: Context, group: ViewGroup): Boolean = true }

    @Test fun retainsLegacyBindingAndAccepts4802Rename() {
        assertEquals("LJIIJ", LayoutTimerContract.bindMethod(Legacy::class.java).name)
        assertEquals("LJIIIZ", LayoutTimerContract.bindMethod(Current::class.java).name)
    }
    @Test fun rejectsAmbiguityRatherThanHookingArbitraryMethod() {
        assertThrows(IllegalArgumentException::class.java) { LayoutTimerContract.bindMethod(Ambiguous::class.java) }
    }
    @Test fun rejectsChangedReturnContract() {
        assertThrows(NoSuchElementException::class.java) { LayoutTimerContract.bindMethod(Wrong::class.java) }
    }
}
