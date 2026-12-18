package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Opt-in, read-only inventory of failed feature contracts against the exact 48.3.2 APK. */
class Host4832ProbeTest {
    @Test fun inventoryFailedFeatureContracts() {
        if (System.getenv("TOKI_PROBE_HOST_4832") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.3.2.apk")
        assertTrue("probe requires the exact 48.3.2 APK", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        val identity = HostDexIndex.identity(paths)
        val rules = checkNotNull(javaClass.getResourceAsStream("/toki-host-rules.tsv"))
            .bufferedReader().use { it.readText() }
        val found = HostDexIndex.scan(paths, rules)
        val previousRules = checkNotNull(javaClass.getResourceAsStream("/toki-host-rules-4824.tsv"))
            .bufferedReader().use { it.readText() }
        val previous = HostDexIndex.scan(paths, previousRules)
        fun catalog(label: String, result: java.util.Properties) =
            result.stringPropertyNames().sorted().joinToString(separator = "") {
                "$label $it=${result.getProperty(it)}\n"
            }
        val catalogs = catalog("CURRENT_4832", found) + catalog("PREVIOUS_4824_RULES_ON_4832", previous)
        val owners = (found.stringPropertyNames() + previous.stringPropertyNames()).flatMap { key ->
            val source = if (found.getProperty(key) != null) found else previous
            if (key.startsWith("error.")) emptyList()
            else source.getProperty(key).split(',').map { it.substringBefore('#') }
        }
            .toSet()
        val suffixes = listOf(
            "/VideoDiggAssem;", "/VideoCommentAssem;", "/VideoFavoriteAssem;", "/VideoShareAssem;",
            "/VideoAuthorInfoRelationAssem;", "/VideoDescAssem;", "/BaseCellSlotComponent;",
            "/ReusedUISlotAssem;", "/ReusedUIAssem;", "/TextTranslateAssem;",
            "/CaptionKevaServiceImpl;", "/IMTranslationServiceImpl;", "/AutoScrollComponent;",
            "/PhotoNumIndicatorAssem;", "/InteractionAreaCommonAbility;", "/VideoDescVM;"
        )
        val needles = listOf(
            "comment_translation", "translate_reverse", "auto_translate", "comment_translate",
            "getAutoScrollAbility enterFrom=", "homepage_series", "search_result",
            "key_is_dm_translation_toggle_on", "B2C_AUTO_TRANSLATION"
        )
        val selected = linkedSetOf<String>()
        HostDexIndex.visit(paths) { type ->
            if (type.type.removePrefix("L").removeSuffix(";") in owners ||
                suffixes.any(type.type::endsWith) ||
                type.methods.any { method -> method.implementation?.instructions?.any { instruction ->
                    val reference = (instruction as? ReferenceInstruction)?.reference?.toString().orEmpty()
                    needles.any { reference.contains(it, ignoreCase = true) }
                } == true }) selected += type.type
        }
        val output = Path.of("build/reports/tests/host-4832-probe.txt")
        Files.createDirectories(output.parent)
        Files.newBufferedWriter(output).use { writer ->
            writer.appendLine("HOST_PROBE version=48.3.2 identity=$identity classes=${selected.size}")
            writer.append(catalogs)
            HostDexIndex.visit(paths) { type ->
                if (type.type !in selected) return@visit
                writer.appendLine("CLASS ${type.type} super=${type.superclass} flags=${type.accessFlags} interfaces=${type.interfaces}")
                writer.appendLine("FINGERPRINT ${HostDexIndex.shape(type)}\t${HostDexIndex.literals(type)}")
                type.fields.forEach { writer.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}") }
                type.methods.forEach { method ->
                    writer.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString("")}):${method.returnType} flags=${method.accessFlags}")
                    method.implementation?.instructions?.forEachIndexed { index, instruction ->
                        writer.appendLine("  OP[$index] ${instruction.opcode} ref=${(instruction as? ReferenceInstruction)?.reference}")
                    }
                }
            }
        }
        println("HOST_PROBE version=48.3.2 identity=$identity classes=${selected.size} report=$output")
    }
}
