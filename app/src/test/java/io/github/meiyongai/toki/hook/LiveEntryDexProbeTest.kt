package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Read-only candidate inventory from pinned APK DEX; output is evidence, not an adapter contract. */
class LiveEntryDexProbeTest {
    @Test fun inventoryLiveGeneratorCandidatesAcrossSupportedHosts() {
        if (System.getenv("TOKI_PROBE_LIVE_DEX") != "1") {
            assertTrue("probe is opt-in", true)
            return
        }
        val samples = listOf(
            "48.0.2" to Path.of("../validation/feed/tiktok-global-48.0.2.apk"),
            "48.0.4" to Path.of("../validation/feed/tiktok-global-48.0.4.apk"),
            "48.1.3" to Path.of("../validation/feed/tiktok-global-48.1.3.apk"),
        )
        val report = StringBuilder()
        samples.forEach { (version, apk) ->
            assertTrue("Missing pinned $version sample", Files.isRegularFile(apk))
            report.appendLine("TOKI_LIVE_DEX_PROBE_BEGIN version=$version identity=${HostDexIndex.identity(listOf(apk.toAbsolutePath().toString()))}")
            val candidates = mutableListOf<ClassDef>()
            HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                val hasLiveString = type.methods.any { method ->
                    method.implementation?.instructions?.any { instruction ->
                        ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string == "live"
                    } == true
                }
                val hasViewField = type.fields.any { it.type == "Landroid/widget/ImageView;" || it.type == "Landroid/view/View;" }
                val toolbarName = type.type.contains("toolbar", ignoreCase = true) || type.type.contains("liveicon", ignoreCase = true)
                if (toolbarName || (hasLiveString && hasViewField)) candidates += type
            }
            // Inventory exact effect-label candidates without assuming that a generic tag
            // container is safe to hide. Keep class/method/field evidence for a narrow adapter.
            val effectTerms = listOf("effect", "特效", "chic cheek", "beauty effect", "videoeffect")
            HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                val matchingMethods = type.methods.mapNotNull { method ->
                    val instructions = method.implementation?.instructions?.toList().orEmpty()
                    val strings = instructions.mapNotNull { instruction ->
                        ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                    }
                    val haystack = type.type + " " + method.name + " " + strings.joinToString(" ")
                    val match = effectTerms.any { haystack.contains(it, ignoreCase = true) }
                    if (match) method to instructions else null
                }
                if (matchingMethods.isNotEmpty()) {
                    report.appendLine("EFFECT_CANDIDATE ${type.type} super=${type.superclass} interfaces=${type.interfaces.joinToString()}")
                    type.fields.filter { it.type.contains("View") || it.name.contains("LL") }.forEach {
                        report.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}")
                    }
                    matchingMethods.forEach { (method, instructions) ->
                        report.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString()}):${method.returnType} flags=${method.accessFlags}")
                        instructions.forEach { instruction ->
                            val reference = (instruction as? ReferenceInstruction)?.reference
                            val literal = (instruction as? org.jf.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral
                            report.appendLine("  OP ${instruction.opcode} reference=$reference literal=$literal")
                        }
                    }
                }
            }
            // Capture the consumer chain as well: a generator body alone does not prove
            // which toolbar implementation a device actually mounts.
            val generator = "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;"
            HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                type.methods.forEach { method ->
                    val instructions = method.implementation?.instructions?.toList().orEmpty()
                    val referencesGenerator = instructions.any {
                        (it as? ReferenceInstruction)?.reference?.toString()?.contains(generator) == true
                    }
                    val toolbar = type.type.startsWith("Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/")
                    if (referencesGenerator || toolbar && !type.type.contains("LiveIconGenerator")) {
                        report.appendLine("CONSUMER ${type.type}->${method.name}(${method.parameterTypes.joinToString()}):${method.returnType}")
                        instructions.forEach { instruction ->
                            val reference = (instruction as? ReferenceInstruction)?.reference
                            val literal = (instruction as? org.jf.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral
                            report.appendLine("  OP ${instruction.opcode} reference=$reference literal=$literal")
                        }
                    }
                }
            }
            candidates.sortedBy { it.type }.forEach { type ->
                report.appendLine("CLASS ${type.type} super=${type.superclass} interfaces=${type.interfaces.joinToString()}")
                type.fields.sortedBy { it.name }.forEach { field ->
                    if (field.type.contains("View") || field.name.contains("LL"))
                        report.appendLine(" FIELD ${field.name}:${field.type} flags=${field.accessFlags}")
                }
                type.methods.sortedBy { it.name + it.parameterTypes.joinToString() }.forEach { method ->
                    val literalLive = method.implementation?.instructions?.any { instruction ->
                        ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string == "live"
                    } == true
                    val exactGenerator = type.type == "Lcom/bytedance/tiktok/homepage/mainfragment/toolbar/LiveIconGenerator;"
                    if (exactGenerator || literalLive || method.returnType == "Landroid/view/View;" || method.name.contains("tag", ignoreCase = true))
                        report.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString()}):${method.returnType} flags=${method.accessFlags} literalLive=$literalLive")
                    if (exactGenerator) method.implementation?.instructions?.forEach { instruction ->
                        val reference = (instruction as? ReferenceInstruction)?.reference
                        val literal = (instruction as? org.jf.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral
                        report.appendLine("  OP ${instruction.opcode} reference=$reference literal=$literal")
                    }
                }
            }
            report.appendLine("TOKI_LIVE_DEX_PROBE_END version=$version candidates=${candidates.size}")
        }
        val output = Path.of("build/reports/tests/live-dex-probe.txt")
        Files.createDirectories(output.parent)
        Files.writeString(output, report.toString())
        assertTrue("Probe report is empty", report.isNotEmpty())
    }
}
