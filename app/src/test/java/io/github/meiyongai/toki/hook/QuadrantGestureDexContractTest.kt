package io.github.meiyongai.toki.hook

import java.nio.file.Path
import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadrantGestureDexContractTest {
    @Test fun gestures4802() = verify("48.0.2", HostSymbols.HOST_4802_IDENTITY, "U1", "hs", "OS2")
    @Test fun gestures4804() = verify("48.0.4", HostSymbols.HOST_4804_IDENTITY, "X1", "ls", "WS2")
    @Test fun gestures4813() = verify("48.1.3", HostSymbols.HOST_4813_IDENTITY, "Y1", "mt", "tU2")
    @Test fun gestures4821() = verify("48.2.1", HostSymbols.HOST_4821_IDENTITY, "X1", "gu", "bT2")
    @Test fun gestures4823() = verify("48.2.3", HostSymbols.HOST_4823_IDENTITY, "d2", "Yt", "mT2")
    @Test fun gestures4824() = verify("48.2.4", HostSymbols.HOST_4824_IDENTITY, "d2", "Yt", "mT2")

    private fun verify(version: String, identity: String, bind: String, panel: String, caller: String) {
        val specs = InteractionCountContract.specsForHost(identity)
        assertEquals(listOf("like", "comment", "favorite", "share"), specs.map { it.name })
        assertTrue(specs.all { it.erased && it.bindName == bind })
        assertEquals(panel, QuadrantGestureHook.panelMethod(identity))
        if (System.getenv("TOKI_VERIFY_${version.replace(".", "")}") != "1") return

        val paths = listOf(Path.of("../validation/feed/tiktok-global-$version.apk").toAbsolutePath().toString())
        assertEquals(identity, HostDexIndex.identity(paths))
        val pager = "Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;"
        val params = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"
        val base = "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;"
        val slot = "Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;"
        val ui = "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;"
        val view = "Landroid/view/View;"
        val owners = specs.associate { it.name to "L${it.className.replace('.', '/')};" }
        val targets = setOf(pager, params, base, slot, ui) + owners.values
        val types = mutableMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { if (it.type in targets) types[it.type] = it }
        assertEquals(targets, types.keys)
        fun method(owner: String, name: String, args: String, result: String) =
            types.getValue(owner).methods.single {
                it.name == name && it.parameterTypes.joinToString("") == args && it.returnType == result &&
                    it.accessFlags and 8 == 0 && it.implementation != null
            }
        method(pager, "dispatchTouchEvent", "Landroid/view/MotionEvent;", "Z")
        method(pager, "getCurrentItem", "", "I")
        method(pager, "getScrollState", "", "I")
        method(pager, "setCurrentItem", "I", "V")
        method(params, "getAweme", "", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;")
        assertEquals(slot, types.getValue(base).superclass)
        assertEquals(ui, types.getValue(slot).superclass)
        method(slot, "getContentView", "", view)
        method(ui, "getContainerView", "", view)
        for (owner in owners.values) {
            assertEquals(base, types.getValue(owner).superclass)
            method(owner, bind, "Ljava/lang/Object;", "V")
        }
        val comment = owners.getValue("comment")
        method(comment, "unBind", "", "V")
        method(comment, panel, "${view}Ljava/lang/String;", "V")
        val calls = checkNotNull(method(comment, caller, "I", "V").implementation).instructions
            .mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
        assertTrue(calls.any { it.name == "getContainerView" && it.returnType == view })
        assertTrue(calls.any { it.definingClass == comment && it.name == panel &&
            it.parameterTypes.joinToString("") == "${view}Ljava/lang/String;" && it.returnType == "V" })
    }
}
