package io.github.meiyongai.toki.hook
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Test
class CloudMappingProbeTest {
    @Test fun mappings() {
        for (v in listOf("1","3","4")) {
            if (System.getenv("TOKI_VERIFY_482$v") != "1") continue
            val paths = listOf("../validation/feed/tiktok-global-48.2.$v.apk")
            HostDexIndex.visit(paths) { c ->
                val bind = c.type.endsWith("/TextTranslateAssem;")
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
