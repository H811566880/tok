package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.instruction.WideLiteralInstruction
import org.jf.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Opt-in, read-only inventory. Candidates are evidence and never become runtime fallbacks. */
class Host4821ProbeTest {
    @Test fun inventoryFailedFeatureContracts() {
        if (System.getenv("TOKI_PROBE_HOST_4821") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.1.apk")
        assertTrue(Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        val identity = HostDexIndex.identity(paths)
        assertEquals("5fe0a883c6fff3a8f1b6d0dbcd6cf77de610e32fbdc07966a308b2d1059aaaa4", identity)
        val report = StringBuilder("HOST_PROBE version=48.2.1 identity=$identity\n")
        val rules = checkNotNull(javaClass.getResourceAsStream("/toki-host-rules.tsv")).bufferedReader().use { it.readText() }
        val found = HostDexIndex.scan(paths, rules)
        found.stringPropertyNames().sorted().forEach { report.appendLine("CATALOG $it=${found.getProperty(it)}") }
        // The exact 48.1.3 catalog surfaces all known candidate types and exposes their 48.2.1 miss.
        val candidateTypes = found.stringPropertyNames().mapNotNull { key ->
            if (key.startsWith("error.")) null
            else found.getProperty(key).split(',').map { it.substringBefore('#') }
        }.flatten().toSet()
        val suffixes = listOf(
            "/VideoDiggAssem;", "/VideoCommentAssem;", "/VideoFavoriteAssem;", "/VideoShareAssem;",
            "/VideoAuthorInfoRelationAssem;", "/VideoDescAssem;", "/BaseCellSlotComponent;",
            "/ReusedUISlotAssem;", "/ReusedUIAssem;", "/MainTabStrip;", "/BottomTabAssemBase;",
            "/ScreenAdaptionResult;", "/FeedCellAdaptionComponentV2;", "/VideoAdaptionResult;",
            "/MultiContainerThresholdResultOperator;", "/TextTranslateAssem;", "/CaptionKevaServiceImpl;",
            "/IMTranslationServiceImpl;", "/AutoScrollComponent;", "/PhotoNumIndicatorAssem;"
        )
        val needles = listOf("getAutoScrollAbility enterFrom=", "homepage_series", "search_result",
            "comment_translation", "translate_reverse", "auto_translate", "comment_translate", "MainTabStrip")
        val selected = linkedMapOf<String, ClassDef>()
        HostDexIndex.visit(paths) { type ->
            val exact = type.type.removePrefix("L").removeSuffix(";") in candidateTypes ||
                suffixes.any { type.type.endsWith(it) }
            val stringHit = type.methods.any { method -> method.implementation?.instructions?.any { instruction ->
                val value = ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                value != null && needles.any { value.contains(it, ignoreCase = true) }
            } == true }
            if (exact || stringHit) selected[type.type] = type
        }
        // Include helper return types, superclass contracts and direct fields for one precise layer.
        val helpers = selected.values.flatMap { type ->
            listOfNotNull(type.superclass) + type.fields.map { it.type } + type.methods.map { it.returnType }
        }.filter { it.startsWith("LX/") || it.contains("ReusedUI") }.toSet() - selected.keys
        HostDexIndex.visit(paths) { if (it.type in helpers) selected[it.type] = it }
        val linked = HostDexIndex.linked(paths, selected.mapValues { HostDexIndex.dependencies(it.value) })
        selected.values.sortedBy { it.type }.forEach { type ->
            report.appendLine("CLASS ${type.type} super=${type.superclass} flags=${type.accessFlags} interfaces=${type.interfaces}")
            report.appendLine("FINGERPRINT ${HostDexIndex.shape(type)}\t${HostDexIndex.literals(type)}\t${linked[type.type]}")
            type.fields.forEach { report.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}") }
            type.methods.forEach { method ->
                report.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString("")}):${method.returnType} flags=${method.accessFlags}")
                method.implementation?.instructions?.forEachIndexed { index, instruction ->
                    report.appendLine("  OP[$index] ${instruction.opcode} ref=${(instruction as? ReferenceInstruction)?.reference} literal=${(instruction as? WideLiteralInstruction)?.wideLiteral}")
                }
            }
        }
        val output = Path.of("build/reports/tests/host-4821-probe.txt")
        Files.createDirectories(output.parent)
        Files.writeString(output, report)
        println("HOST_PROBE classes=${selected.size} report=$output")
    }
}
