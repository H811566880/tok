package io.github.meiyongai.toki.hook
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Test
class CloudMappingProbeTest {
    @Test fun mappings() {
        for (v in listOf("1","3","4")) {
            if (System.getenv("TOKI_VERIFY_482$v") != "1") continue
            val paths = listOf("../validation/feed/tiktok-global-48.2.$v.apk")
            HostDexIndex.visit(paths) { c ->
                val candidates = setOf("LX/0Mod;","LX/0PvP;","LX/0lK6;","LX/04dr;","LX/068L;","LX/068M;","LX/1Ql1;","LX/0Nos;")
                if (c.type in candidates || c.type in setOf("LX/04hc;","LX/078B;","LX/0HoW;","LX/0KGn;")) c.methods.filter { it.name in setOf("invoke","LJI","<init>") }.forEach { m ->
                    val refs = m.implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }.orEmpty()
                    println("PROBE DETAIL $v ${c.type} ${m.name} ${m.parameterTypes} ${refs.take(12)}")
                }
                if (v == "4") c.methods.filter { it.parameterTypes.singleOrNull()?.toString()?.endsWith("/IMContact;") == true && it.returnType == "Z" && it.accessFlags and 8 != 0 }.forEach { m ->
                    val refs = m.implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }.orEmpty()
                    if (refs.any { it.contains("isSelf") } || m.name == "LJII") println("PROBE CONTACT ${c.type} ${m.name} ${refs.take(7)}")
                }
                val bind = c.type.endsWith("/TextTranslateAssem;")
                if (v in listOf("3", "4") && (bind || c.type.endsWith("/I18nPlayerController;") || c.type.endsWith("/BaseListFragmentPanel;"))) {
                    for (m in c.methods) {
                        val refs = m.implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }.orEmpty()
                        if (bind && (m.name in listOf("lt","pt","Ft") || refs.any { it.contains(";->pt(") || it.contains(";->Ft(") })) println("PROBE BIND $v $m ${refs.filter { it.contains("TextTranslateAssem;->") }}")
                        if (!bind && (m.name.contains("duration",true) || m.name == "getCurrentPosition" || refs.any { it.contains("->getDuration(") } || (m.returnType == "J" && m.parameterTypes.isEmpty()))) println("PROBE CLOCK $v $m ${refs.filter { it.contains("->") }.take(12)}")
                    }
                }
                val decl = "Lkotlin/jvm/functions/Function1;" in c.interfaces
                val gate = c.type in setOf("LX/0786;", "LX/04hV;", "LX/04Qj;") || (v == "1" && c.type.startsWith("LX/0") && c.methods.any { it.name == "LIZ" && it.returnType == "Z" && it.parameterTypes.isEmpty() } && HostDexIndex.shape(c).startsWith("0a2d2d1047c9"))
                if (bind || decl || gate) for (m in c.methods) {
                    if (decl && m.name != "invoke") continue
                    val refs = m.implementation?.instructions?.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }.orEmpty()
                    if (bind && m.name in setOf("It","Pt","pt","Ft")) println("PROBE $v ${m.name} ${refs.filter { it.endsWith(")Z") }}")
                    if (decl && refs.any { it.endsWith("/AutoScrollComponent;") }) println("PROBE $v declaration ${c.type} ${m.parameterTypes}")
                    if (gate && (c.type in setOf("LX/0786;","LX/04hV;","LX/04Qj;") || refs.any { it.contains("translat",true) || it.contains("caption",true) })) println("PROBE $v gate ${c.type} ${m.name} ${refs.take(14)}")
                }
            }
        }
    }
}
