package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.instruction.*
import org.jf.dexlib2.iface.reference.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Read-only cloud probe of the actual failing runtime contracts, including operands. */
class Runtime4821ProbeTest {
    @Test fun inventoryRuntimeAbiAndRuleCandidates() {
        if (System.getenv("TOKI_PROBE_HOST_4821") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.1.apk")
        assertTrue(Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        val identity = HostDexIndex.identity(paths)
        assertEquals(HostSymbols.HOST_4821_IDENTITY, identity)
        val rules = HostSymbols.finalRulesForIdentity(identity)
        val found = HostDexIndex.scan(paths, rules)
        val shapes = rules.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t')[1] }.toSet()
        val explicit = setOf("LX/04hV;", "LX/04ci;", "LX/04Qj;")
        val suffixes = listOf("/VideoAuthorInfoRelationAssem;", "/VideoDescAssem;", "/LiveIconGenerator;",
            "/BaseCellSlotComponent;", "/ReusedUIAssem;", "/ReusedUISlotAssem;", "/BottomTabAssemBase;",
            "/ScreenAdaptionResult;", "/FeedCellAdaptionComponentV2;", "/TextTranslateAssem;",
            "/IMTranslationServiceImpl;", "/TranslationServiceImpl;", "/AutoScrollComponent;",
            "/CommonPanelConfiguration;", "/RootPanelComponent;")
        val needles = listOf("comment_translation", "translate_reverse", "auto_translate", "comment_translate",
            "getAutoScrollAbility enterFrom=", "dm_translation", "translate_self", "feed_translation")
        val selected = linkedSetOf<String>()
        val references = linkedSetOf<String>()
        fun referenced(type: ClassDef): Set<String> = buildSet {
            type.superclass?.let(::add); addAll(type.interfaces)
            type.fields.forEach { add(it.type) }
            type.methods.forEach { method ->
                add(method.returnType); addAll(method.parameterTypes.map { it.toString() })
                method.implementation?.instructions?.forEach { instruction ->
                    when (val ref = (instruction as? ReferenceInstruction)?.reference) {
                        is TypeReference -> add(ref.type)
                        is MethodReference -> { add(ref.definingClass); add(ref.returnType); addAll(ref.parameterTypes.map { it.toString() }) }
                        is FieldReference -> { add(ref.definingClass); add(ref.type) }
                    }
                }
            }
        }
        HostDexIndex.visit(paths) { type ->
            if (type.type in explicit || suffixes.any { type.type.endsWith(it) } ||
                type.interfaces.any { it.endsWith("/ICaptionKevaService;") } ||
                HostDexIndex.shape(type) in shapes || type.methods.any { method ->
                    method.implementation?.instructions?.any { instruction ->
                        val ref = (instruction as? ReferenceInstruction)?.reference
                        (ref is StringReference && needles.any { ref.string.contains(it, true) }) ||
                            (ref is TypeReference && ref.type.endsWith("/AutoScrollComponent;"))
                    } == true
                }) {
                selected += type.type
                references += referenced(type)
            }
        }
        selected += found.stringPropertyNames().asSequence().filter { it !in setOf("error", "error.SYMBOL") && !it.startsWith("error.") && !it.startsWith("member.") }
            .mapNotNull { found.getProperty(it) }.map { "L${it.replace('.', '/')};" }.toList()
        selected += references.filter { it.startsWith("LX/") || it.startsWith("Lcom/") }
        val deps = linkedMapOf<String, Set<String>>()
        HostDexIndex.visit(paths) { type -> if (type.type in selected) deps[type.type] = HostDexIndex.dependencies(type) }
        val linked = HostDexIndex.linked(paths, deps)
        val bound = sortedMapOf<Int, MutableSet<String>>()
        HostDexIndex.visit(paths) { type ->
            if (!type.type.endsWith("/VideoAuthorInfoRelationAssem;")) return@visit
            type.methods.filter { it.name == "onViewCreated" }.forEach { method ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                code.forEachIndexed { index, instruction ->
                    val id = (instruction as? NarrowLiteralInstruction)?.narrowLiteral ?: return@forEachIndexed
                    if (id ushr 24 != 0x7f) return@forEachIndexed
                    val following = code.drop(index + 1).take(16)
                    if (following.none { (it as? ReferenceInstruction)?.reference?.toString()?.contains("findViewById") == true }) return@forEachIndexed
                    val fields = following.mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
                        .map { it.toString() }
                    bound.getOrPut(id) { sortedSetOf() }.addAll(fields)
                    if (fields.isEmpty()) bound.getOrPut(id) { sortedSetOf() }.add("${method.name}#$index")
                }
            }
        }
        val output = Path.of("build/reports/tests/runtime-4821-probe.txt")
        Files.createDirectories(output.parent)
        Files.newBufferedWriter(output).use { writer ->
            writer.appendLine("RUNTIME_PROBE identity=$identity selected=${selected.size}")
            bound.toSortedMap().forEach { (id, fields) ->
                val hex = id.toString(16).padStart(8, '0')
                writer.appendLine("AUTHOR_BIND id=0x$hex fields=${fields.sorted().joinToString(",")}")
            }
            found.stringPropertyNames().sorted().forEach { writer.appendLine("CATALOG $it=${found.getProperty(it)}") }
            HostDexIndex.visit(paths) { type ->
                if (type.type !in selected) return@visit
                writer.appendLine("CLASS ${type.type} super=${type.superclass} flags=${type.accessFlags} interfaces=${type.interfaces}")
                writer.appendLine("FINGERPRINT ${HostDexIndex.shape(type)}\t${HostDexIndex.literals(type)}\t${linked[type.type]}")
                type.fields.forEach { writer.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags} initial=${it.initialValue}") }
                type.methods.forEach { method ->
                    writer.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString("")}):${method.returnType} flags=${method.accessFlags}")
                    method.implementation?.instructions?.forEachIndexed { index, instruction ->
                        val registers = when (instruction) {
                            is FiveRegisterInstruction -> "count=${instruction.registerCount} C=${instruction.registerC} D=${instruction.registerD} E=${instruction.registerE} F=${instruction.registerF} G=${instruction.registerG}"
                            is RegisterRangeInstruction -> "count=${instruction.registerCount} start=${instruction.startRegister}"
                            is ThreeRegisterInstruction -> "A=${instruction.registerA} B=${instruction.registerB} C=${instruction.registerC}"
                            is TwoRegisterInstruction -> "A=${instruction.registerA} B=${instruction.registerB}"
                            is OneRegisterInstruction -> "A=${instruction.registerA}"
                            else -> ""
                        }
                        writer.appendLine("  OP[$index] ${instruction.opcode} $registers literal=${(instruction as? WideLiteralInstruction)?.wideLiteral} ref=${(instruction as? ReferenceInstruction)?.reference}")
                    }
                }
            }
        }
        println("RUNTIME_PROBE report=$output")
    }
}
