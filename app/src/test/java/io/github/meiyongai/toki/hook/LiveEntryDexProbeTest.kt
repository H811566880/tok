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
        val probeLive = System.getenv("TOKI_PROBE_LIVE_DEX") == "1"
        val probeEffect4821 = System.getenv("TOKI_PROBE_EFFECT_LABEL_4821") == "1"
        val probeEffect4823 = System.getenv("TOKI_PROBE_EFFECT_LABEL_4823") == "1"
        val probeEffectCompat = System.getenv("TOKI_PROBE_EFFECT_LABEL_COMPAT") == "1"
        if (!probeLive && !probeEffect4821 && !probeEffect4823 && !probeEffectCompat) {
            assertTrue("probe is opt-in", true)
            return
        }
        val samples = buildList {
            if (probeLive) {
                add("48.0.2" to Path.of("../validation/feed/tiktok-global-48.0.2.apk"))
                add("48.0.4" to Path.of("../validation/feed/tiktok-global-48.0.4.apk"))
                add("48.1.3" to Path.of("../validation/feed/tiktok-global-48.1.3.apk"))
            }
            if (probeEffect4821) {
                add("48.2.1" to Path.of("../validation/feed/tiktok-global-48.2.1.apk"))
            }
            if (probeEffect4823) {
                add("48.2.3" to Path.of("../validation/feed/tiktok-global-48.2.3.apk"))
            }
            if (probeEffectCompat) {
                add("48.0.2" to Path.of("../validation/feed/tiktok-global-48.0.2.apk"))
                add("48.0.4" to Path.of("../validation/feed/tiktok-global-48.0.4.apk"))
                add("48.1.3" to Path.of("../validation/feed/tiktok-global-48.1.3.apk"))
            }
        }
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
            val effectTerms = listOf("chic cheek", "beauty effect", "videoeffect", "特效")
            var effectCandidateCount = 0
            HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                if (effectCandidateCount < 250) type.methods.forEach methodLoop@{ method ->
                    val strings = method.implementation?.instructions?.asSequence()?.mapNotNull { instruction ->
                        ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                    }?.filter { value -> effectTerms.any { value.contains(it, ignoreCase = true) } }
                        ?.take(4)?.toList().orEmpty()
                    if (strings.isEmpty()) return@methodLoop
                    effectCandidateCount++
                    report.appendLine("EFFECT_CANDIDATE ${type.type} super=${type.superclass} interfaces=${type.interfaces.joinToString()}")
                    report.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString()}):${method.returnType} flags=${method.accessFlags} strings=${strings.joinToString(" | ")}")
                    type.fields.filter { it.type.contains("View") || it.name.contains("LL") }.forEach {
                        report.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}")
                    }
                }
            }
            report.appendLine("EFFECT_CANDIDATE_COUNT $effectCandidateCount")
            if (version == "48.2.1" || version == "48.2.3" || probeEffectCompat || probeLive) {
                val videoTagType = "Lcom/ss/android/ugc/aweme/feed/model/VideoTag;"
                var consumerCount = 0
                HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                    type.methods.forEach methodLoop@{ method ->
                        val instructions = method.implementation?.instructions?.toList().orEmpty()
                        val relevantIndexes = instructions.indices.filter { index ->
                            val reference = (instructions[index] as? ReferenceInstruction)?.reference
                            (reference is org.jf.dexlib2.iface.reference.FieldReference &&
                                reference.definingClass == videoTagType && reference.name == "EFFECT") ||
                                (reference is org.jf.dexlib2.iface.reference.MethodReference &&
                                    reference.definingClass == videoTagType && reference.name == "getTag")
                        }
                        if (relevantIndexes.isEmpty()) return@methodLoop
                        consumerCount++
                        report.appendLine("VIDEO_TAG_REFERENCE_CANDIDATE ${type.type}->${method.name}(${method.parameterTypes.joinToString()}):${method.returnType}")
                        relevantIndexes.forEach { index ->
                            report.appendLine("  VIDEO_TAG_REF ${instructions[index].opcode} ${(instructions[index] as? ReferenceInstruction)?.reference}")
                            val from = (index - 8).coerceAtLeast(0)
                            val to = (index + 8).coerceAtMost(instructions.lastIndex)
                            for (contextIndex in from..to) {
                                val instruction = instructions[contextIndex]
                                report.appendLine("  REF_CONTEXT[$contextIndex] ${instruction.opcode} ${(instruction as? ReferenceInstruction)?.reference} ${(instruction as? org.jf.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral}")
                            }
                        }
                    }
                }
                report.appendLine("VIDEO_TAG_CONSUMER_COUNT $consumerCount")

                // Include whole container owners and both label renderers so the probe can
                // distinguish an inner text/layout from the complete visible effect chip.
                val feedLabelTypes = setOf(
                    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/VideoTagContainer;",
                    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagTrigger;",
                    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/horiontag/tag/FeedSocialTextViewTagAssem;",
                    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/FcpBottomTagContainerAssem;",
                    "Lcom/ss/android/ugc/feed/platform/cell/interact/info/bottomlabel/FeedBottomLabelLayout;",
                    "LX/0NCY;",
                    "LX/0NDD;",
                    "Lcom/ss/android/ugc/aweme/feed/model/AwemeTextLabelModel;",
                    "Lcom/bytedance/ies/ugc/aweme/rich/model/feed/model/AwemeTextLabelModel;"
                )
                var feedLabelMethodCount = 0
                HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                    val targetType = type.type in feedLabelTypes
                    type.methods.forEach methodLoop@{ method ->
                        val instructions = method.implementation?.instructions?.toList().orEmpty()
                        val modelReference = instructions.any { instruction ->
                            val reference = (instruction as? ReferenceInstruction)?.reference
                            reference?.toString()?.contains("AwemeTextLabelModel") == true ||
                                reference?.toString()?.contains("FeedSocialTextViewTagAssem") == true
                        }
                        if (!targetType && !modelReference) return@methodLoop
                        feedLabelMethodCount++
                        report.appendLine("FEED_LABEL_METHOD ${type.type}->${method.name}(${method.parameterTypes.joinToString()}):${method.returnType}")
                        if (targetType || instructions.any { instruction ->
                                val reference = (instruction as? ReferenceInstruction)?.reference
                                reference?.toString()?.contains("AwemeTextLabelModel") == true
                            }) {
                            instructions.forEachIndexed { index, instruction ->
                                val reference = (instruction as? ReferenceInstruction)?.reference
                                val literal = (instruction as? org.jf.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral
                                report.appendLine("  FEED_OP[$index] ${instruction.opcode} reference=$reference literal=$literal")
                            }
                        }
                    }
                    if (targetType) {
                        report.appendLine("FEED_LABEL_TYPE ${type.type} super=${type.superclass} interfaces=${type.interfaces.joinToString()}")
                        type.fields.forEach { report.appendLine(" FEED_FIELD ${it.name}:${it.type}") }
                    }
                }
                report.appendLine("FEED_LABEL_METHOD_COUNT $feedLabelMethodCount")

                // Follow labelType writes/setters and their nearby constants to locate a
                // versioned discriminator mapping; do not infer it from text or enum names.
                var labelTypeWriteCount = 0
                HostDexIndex.visit(listOf(apk.toAbsolutePath().toString())) { type ->
                    if (type.type.contains("AwemeTextLabelModel") || type.fields.any { it.name == "labelType" }) {
                        type.methods.forEach methodLoop@{ method ->
                            val instructions = method.implementation?.instructions?.toList().orEmpty()
                            val relevant = instructions.indices.filter { index ->
                                val reference = (instructions[index] as? ReferenceInstruction)?.reference
                                (reference is org.jf.dexlib2.iface.reference.FieldReference && reference.name == "labelType") ||
                                    (reference is org.jf.dexlib2.iface.reference.MethodReference && reference.name == "setLabelType")
                            }
                            if (relevant.isEmpty()) return@methodLoop
                            labelTypeWriteCount++
                            report.appendLine("LABEL_TYPE_WRITE ${type.type}->${method.name}(${method.parameterTypes.joinToString()}):${method.returnType}")
                            relevant.forEach { index ->
                                val from = (index - 5).coerceAtLeast(0)
                                val to = (index + 5).coerceAtMost(instructions.lastIndex)
                                for (contextIndex in from..to) {
                                    val instruction = instructions[contextIndex]
                                    val reference = (instruction as? ReferenceInstruction)?.reference
                                    val literal = (instruction as? org.jf.dexlib2.iface.instruction.WideLiteralInstruction)?.wideLiteral
                                    report.appendLine("  LABEL_TYPE_OP[$contextIndex] ${instruction.opcode} reference=$reference literal=$literal")
                                }
                            }
                        }
                    }
                }
                report.appendLine("LABEL_TYPE_WRITE_COUNT $labelTypeWriteCount")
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
