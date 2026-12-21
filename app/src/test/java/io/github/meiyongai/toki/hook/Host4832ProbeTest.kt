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
        assertTrue("probe must use the exact 48.3.2 DEX identity", identity == HostSymbols.HOST_4832_IDENTITY)
        val rules = HostSymbols.finalRulesForIdentity(identity)
        val found = HostDexIndex.scan(paths, rules)
        assertTrue("48.3.2 auto-scroll context must resolve; scan=$found", found.getProperty("AUTO_SCROLL_CONTEXT") == "X.07Bq")
        assertTrue("48.3.2 registration provider must resolve", found.getProperty("AUTO_SCROLL_REGISTER") == "X.07Dl")
        assertTrue("48.3.2 registration callback must resolve", found.getProperty("AUTO_SCROLL_REGISTRATION") == "X.07N0")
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
        val translationMarkers = listOf(
            "comment_translation", "comment_translate", "translate_reverse",
            "key_is_dm_translation_toggle_on", "B2C_AUTO_TRANSLATION"
        )
        val autoScrollContexts = setOf("homepage_hot", "homepage_series", "paid_series_detail_page",
            "general_search", "search_result")
        val menuMarkers = listOf("getTabTitleView", "getIconData")
        // Keep the lazy auto-scroll assembly ABI in the cloud report even when the
        // obfuscated helper classes do not contain a human-readable marker. These
        // are evidence targets only; no production mapping is inferred here.
        val autoScrollAbiTypes = setOf(
            "LX/02mp;", "LX/02p5;", "LX/02p6;", "LX/06q7;",
            "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;",
            "Lcom/ss/android/ugc/aweme/feed/panel/IBaseListFragmentPanel;",
            "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
            "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IDefaultAutoScrollAbility;",
            "Lcom/ss/android/ugc/feed/platform/panel/autoscroll/AutoScrollComponent;"
        )
        val selected = linkedSetOf<String>()
        val candidateRows = mutableListOf<String>()
        HostDexIndex.visit(paths) { type ->
            val evidenceMethods = type.methods.mapNotNull { method ->
                val instructions = method.implementation?.instructions?.toList().orEmpty()
                val refs = instructions.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
                val strings = instructions.mapNotNull { instruction ->
                    val reference = (instruction as? ReferenceInstruction)?.reference
                    (reference as? org.jf.dexlib2.iface.reference.StringReference)?.string
                }
                val signature = "(${method.parameterTypes.joinToString("")})${method.returnType}"
                val gateHits = if (signature == "(Ljava/lang/String;)Z") strings.filter { it in autoScrollContexts } else emptyList()
                val markers = (refs + strings).filter { value ->
                    translationMarkers.any { value.contains(it, ignoreCase = true) } ||
                        value.contains("getAutoScrollAbility enterFrom=", ignoreCase = true) ||
                        menuMarkers.any { value.contains(it) }
                }
                val hits = (gateHits + markers).distinct()
                if (hits.isEmpty()) null else method to hits
            }
            val ownerName = type.type.removePrefix("L").removeSuffix(";")
                .replace('/', '.')
            val knownOwner = ownerName in owners ||
                suffixes.any(type.type::endsWith) ||
                type.type in autoScrollAbiTypes ||
                listOf("VideoAuthorInfoRelationAssem", "VideoDescAssem", "LiveIconGenerator").any(type.type::contains)
            if (knownOwner || evidenceMethods.isNotEmpty()) selected += type.type
            evidenceMethods.forEach { (method, hits) ->
                candidateRows += "CONTRACT_CANDIDATE owner=${type.type} method=${method.name}(${method.parameterTypes.joinToString("")})${method.returnType} flags=${method.accessFlags} hits=${hits.joinToString("|")}"
            }
        }
        val output = Path.of("build/reports/tests/host-4832-probe.txt")
        Files.createDirectories(output.parent)
        Files.newBufferedWriter(output).use { writer ->
            writer.appendLine("HOST_PROBE version=48.3.2 identity=$identity classes=${selected.size}")
            writer.append(catalogs)
            candidateRows.sorted().forEach(writer::appendLine)
            HostDexIndex.visit(paths) { type ->
                if (type.type !in selected) return@visit
                writer.appendLine("CLASS ${type.type} super=${type.superclass} flags=${type.accessFlags} interfaces=${type.interfaces}")
                writer.appendLine("FINGERPRINT ${HostDexIndex.shape(type)}\t${HostDexIndex.literals(type)}")
                type.fields.forEach { writer.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}") }
                type.methods.forEach { method ->
                    writer.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString("")}):${method.returnType} flags=${method.accessFlags}")
                    method.implementation?.instructions?.forEachIndexed { index, instruction ->
                        val literal = when (instruction) {
                            is org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction -> " literal=${instruction.narrowLiteral}"
                            is org.jf.dexlib2.iface.instruction.WideLiteralInstruction -> " literal=${instruction.wideLiteral}"
                            else -> ""
                        }
                        writer.appendLine("  OP[$index] ${instruction.opcode} ref=${(instruction as? ReferenceInstruction)?.reference}$literal")
                    }
                }
            }
        }
        println("HOST_PROBE version=48.3.2 identity=$identity classes=${selected.size} report=$output")
    }
}
