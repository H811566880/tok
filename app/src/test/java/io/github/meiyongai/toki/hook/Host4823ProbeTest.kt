package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Opt-in, read-only inventory for TikTok 48.2.3; candidates are evidence, never runtime fallbacks. */
class Host4823ProbeTest {
    @Test fun inventoryFeatureContracts() {
        val version = System.getenv("TOKI_PROBE_VERSION") ?: "48.2.3"
        val probeKey = "TOKI_PROBE_HOST_${version.replace(".", "")}" 
        if (System.getenv(probeKey) != "1") return
        val paths = if (version == "48.3.3") {
            val directory = Path.of("../validation/feed/4833")
            require(Files.isDirectory(directory)) { "probe requires extracted 48.3.3 APK splits" }
            Files.list(directory).use { stream -> stream.filter { it.fileName.toString().endsWith(".apk") }.sorted().map { it.toAbsolutePath().toString() }.toList() }
        } else {
            val apk = Path.of("../validation/feed/tiktok-global-$version.apk")
            require(Files.isRegularFile(apk)) { "probe requires pinned $version APK" }
            listOf(apk.toAbsolutePath().toString())
        }
        require(paths.isNotEmpty()) { "probe requires at least one host APK" }
        val identity = HostDexIndex.identity(paths)
        if (version == "48.3.3") assertTrue("uploaded sample identity must match the confirmed host", identity == "c970a5e07f50fdbb2d2b1de65531de9d5f5af513335de50b733b437a125dbb91")
        val legacyRules = checkNotNull(javaClass.getResourceAsStream("/toki-host-rules.tsv"))
            .bufferedReader().use { it.readText() }
        val legacyFound = HostDexIndex.scan(paths, legacyRules)
        val found = HostDexIndex.scan(paths, HostSymbols.finalRulesForIdentity(identity))
        val candidateTypes = (legacyFound.stringPropertyNames() + found.stringPropertyNames()).mapNotNull { key ->
            val source = if (legacyFound.getProperty(key) != null) legacyFound else found
            if (key.startsWith("error.")) null
            else source.getProperty(key).split(',').map { it.substringBefore('#') }
        }.flatten().toSet()
        val catalog = found.stringPropertyNames().sorted().joinToString(separator = "") {
            "CATALOG $it=${found.getProperty(it)}\n"
        }
        val legacyCatalog = legacyFound.stringPropertyNames().sorted().joinToString(separator = "") {
            "LEGACY $it=${legacyFound.getProperty(it)}\n"
        }
        val suffixes = listOf(
            "/VideoDiggAssem;", "/VideoCommentAssem;", "/VideoFavoriteAssem;", "/VideoShareAssem;",
            "/VideoAuthorInfoRelationAssem;", "/VideoDescAssem;", "/BaseCellSlotComponent;",
            "/ReusedUISlotAssem;", "/ReusedUIAssem;", "/MainTabStrip;", "/BottomTabAssemBase;",
            "/ScreenAdaptionResult;", "/FeedCellAdaptionComponentV2;", "/VideoAdaptionResult;",
            "/MultiContainerThresholdResultOperator;", "/TextTranslateAssem;", "/CaptionKevaServiceImpl;",
            "/IMTranslationServiceImpl;", "/AutoScrollComponent;", "/PhotoNumIndicatorAssem;",
            "/InteractionAreaCommonAbility;", "/VideoDescVM;", "/06kC;", "/0786;", "/0DWB;"
        )
        val needles = listOf(
            "comment_translation", "translate_reverse", "auto_translate", "comment_translate",
            "getAutoScrollAbility enterFrom=", "homepage_series", "search_result",
            "key_is_dm_translation_toggle_on", "B2C_AUTO_TRANSLATION"
        )
        val selectedTypes = linkedSetOf<String>()
        val interactionOwners = setOf(
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;"
        )
        // Always inventory the four semantic owners even when legacy matching has no hit.
        // This is probe output only: it must not be used as a runtime rule without review.
        selectedTypes += interactionOwners
        // Auto-scroll registration candidates were found by semantic scan, but their
        // short owners were not previously emitted as full class bodies. Capture them
        // explicitly on the next exact-host probe so registration declarations and
        // call sites can be reviewed without guessing an ABI.
        selectedTypes += setOf("LX/07ES;", "LX/07Nh;")
        val interactionEvidence = mutableListOf<String>()
        // Record additional shape candidates so the next review can close bind/root/text
        // contracts without guessing short names. These are evidence only, never runtime rules.
        val interactionShapeEvidence = mutableListOf<String>()
        // Record only direct semantic evidence for interaction counters: exact model getters,
        // lifecycle bind hooks, and view-count reads from each owner. Generic short names are
        // deliberately not guessed to be accessors because they collide across unrelated types.
        val interactionCountGetters = setOf("getDiggCount", "getCommentCount", "getCollectCount", "getShareCount")
        HostDexIndex.visit(paths) { type ->
            if (type.type !in interactionOwners) return@visit
            type.methods.forEach { method ->
                val instructions = method.implementation?.instructions?.toList().orEmpty()
                val refs = instructions.mapNotNull { (it as? ReferenceInstruction)?.reference }
                val countRefs = refs.filterIsInstance<org.jf.dexlib2.iface.reference.MethodReference>()
                    .filter { it.definingClass == "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;" && it.name in interactionCountGetters }
                val countViewReads = refs.filterIsInstance<org.jf.dexlib2.iface.reference.MethodReference>()
                    .filter { it.name == "findViewById" || it.name == "getText" || it.name == "setText" }
                val shapeRefs = refs.filterIsInstance<org.jf.dexlib2.iface.reference.MethodReference>()
                    .filter {
                        it.name == "getContainerView" || it.name == "findViewById" ||
                            it.name == "getContentView" || it.name == "setText" ||
                            it.definingClass == "Landroid/widget/TextView;" ||
                            it.definingClass == "Lcom/bytedance/tux/input/TuxTextView;"
                    }
                val shapeMethod = method.returnType == "Landroid/view/View;" ||
                    method.returnType == "Landroid/widget/TextView;" ||
                    method.returnType == "Lcom/bytedance/tux/input/TuxTextView;" ||
                    method.parameterTypes.any { it == "Ljava/lang/Object;" || it.contains("VideoItemParams") } ||
                    shapeRefs.isNotEmpty()
                if (shapeMethod) {
                    interactionShapeEvidence += "INTERACTION_SHAPE owner=${type.type} method=${method.name} params=${method.parameterTypes.joinToString("")} return=${method.returnType} refs=${shapeRefs.joinToString("|")}"
                }
                if (countRefs.isNotEmpty() || method.name in setOf("pu", "onViewCreated", "unBind", "onUpdateShareCountEvent\$common_feed_release")) {
                    interactionEvidence += "INTERACTION_METHOD ${type.type}->${method.name}(${method.parameterTypes.joinToString("")}):${method.returnType} countGetters=${countRefs.joinToString("|")} viewRefs=${countViewReads.joinToString("|")}"
                    instructions.forEachIndexed { index, instruction ->
                        val reference = (instruction as? ReferenceInstruction)?.reference
                        if (reference != null && (reference.toString().contains("AwemeStatistics") || reference.toString().contains("findViewById") || reference.toString().contains("setText") || reference.toString().contains("getText")))
                            interactionEvidence += "  INTERACTION_OP[$index] ${instruction.opcode} ref=$reference"
                    }
                }
                // Capture the exact host view IDs and helper field/getter shapes in the
                // candidate interaction callbacks; this is diagnostic evidence only.
                if (type.type in interactionOwners && (countRefs.isNotEmpty() || method.name in setOf("c2", "Fu", "Eu", "onUpdateShareCountEvent\$common_feed_release"))) {
                    instructions.forEachIndexed { index, instruction ->
                        val literal = (instruction as? NarrowLiteralInstruction)?.narrowLiteral
                        if (literal != null) interactionEvidence += "  INTERACTION_LITERAL ${type.type}->${method.name}[$index]=$literal"
                        val reference = (instruction as? ReferenceInstruction)?.reference
                        if (reference is org.jf.dexlib2.iface.reference.FieldReference ||
                            reference is org.jf.dexlib2.iface.reference.MethodReference &&
                            (reference.name.startsWith("get") || reference.name == "setText" || reference.name == "findViewById")) {
                            interactionEvidence += "  INTERACTION_REF ${type.type}->${method.name}[$index] ${instruction.opcode} $reference"
                        }
                    }
                    // Preserve a small data-flow window around each lookup so the next
                    // ABI review can associate ID constants, view casts, and helper writes.
                    instructions.forEachIndexed { index, instruction ->
                        val reference = (instruction as? ReferenceInstruction)?.reference as? org.jf.dexlib2.iface.reference.MethodReference
                        if (reference?.name == "findViewById") {
                            val from = (index - 3).coerceAtLeast(0)
                            val to = (index + 4).coerceAtMost(instructions.lastIndex)
                            val window = (from..to).joinToString(";") { at ->
                                val op = instructions[at]
                                val literal = (op as? NarrowLiteralInstruction)?.narrowLiteral?.let { " lit=$it" }.orEmpty()
                                val ref = (op as? ReferenceInstruction)?.reference?.toString()?.let { " ref=$it" }.orEmpty()
                                "$at:${op.opcode}$literal$ref"
                            }
                            interactionEvidence += "  INTERACTION_FIND_WINDOW ${type.type}->${method.name}[$index] $window"
                        }
                    }
                }
            }
        }
        // Find exact DEX call sites for the obfuscated registration candidates. Emit
        // the full method bodies of callers, not just callee declarations, so evidence
        // can establish whether these helpers participate in an auto-scroll chain.
        val autoScrollRegistrationOwners = setOf("LX/07ES;", "LX/07Nh;")
        val registrationCallSites = mutableListOf<String>()
        HostDexIndex.visit(paths) { type ->
            type.methods.forEach { method ->
                val instructions = method.implementation?.instructions?.toList().orEmpty()
                if (instructions.any { instruction ->
                    val reference = (instruction as? ReferenceInstruction)?.reference as? org.jf.dexlib2.iface.reference.MethodReference
                    reference?.definingClass in autoScrollRegistrationOwners
                }) {
                    selectedTypes += type.type
                    registrationCallSites += "AUTO_SCROLL_REGISTRATION_CALLER ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
                }
            }
        }
        HostDexIndex.visit(paths) { type ->
            if (type.type.removePrefix("L").removeSuffix(";") in candidateTypes ||
                suffixes.any { type.type.endsWith(it) } ||
                type.type in setOf(
                    "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;",
                    "Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;",
                    "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;",
                    "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;",
                    "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;",
                    "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
                ) || type.methods.any { method -> method.implementation?.instructions?.any { instruction ->
                    val value = ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                    value != null && needles.any { value.contains(it, ignoreCase = true) }
                } == true }) selectedTypes += type.type
        }
        val specialCandidates = mutableListOf<String>()
        // Resolve the DM translation payload through its typed DEX uses.  The service
        // class proves toggle behavior, but not the UI/model bind callback used by the
        // hook, so collect every exact payload producer/consumer as read-only evidence.
        val dmTranslationData = "Lcom/ss/android/ugc/aweme/IMTranslationData;"
        val dmTranslationDataMethods = mutableListOf<String>()
        HostDexIndex.visit(paths) { type ->
            type.methods.forEach { method ->
                val instructions = method.implementation?.instructions?.toList().orEmpty()
                val refs = instructions.mapNotNull { (it as? ReferenceInstruction)?.reference }
                val typedUse = method.returnType == dmTranslationData ||
                    method.parameterTypes.any { it == dmTranslationData } ||
                    refs.any { reference ->
                        reference.toString().contains(dmTranslationData) ||
                            reference is StringReference && reference.string == "im_translation_data_key"
                    }
                if (typedUse) {
                    selectedTypes += type.type
                    dmTranslationDataMethods += "DM_TRANSLATION_DATA_METHOD ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
                }
            }
        }
        val photoOwner = "L" + checkNotNull(found.getProperty("PHOTO_LAYOUT")).replace('.', '/') + ";"
        val photoName = checkNotNull(found.getProperty("member.PHOTO_LAYOUT.plan")).substringBefore('(')
        HostDexIndex.visit(paths) { type ->
            if (type.type == photoOwner) {
                type.methods.filter { it.name == photoName && it.parameterTypes.firstOrNull() == "Lcom/ss/android/ugc/aweme/ui/layout/FeedContentLayoutInfo;" }
                    .forEach { method ->
                        selectedTypes += method.returnType
                        specialCandidates += "PHOTO_LAYOUT_RETURN ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
                    }
            }
        }
        HostDexIndex.visit(paths) { type ->
            val methods = type.methods.toList()
            val names = methods.map { it.name + "(" + it.parameterTypes.joinToString("") + ")" + it.returnType }.toSet()
            if ("LIZJ()Z" in names && "LIZ(Z)Z" in names && "LIZIZ()Z" in names) {
                specialCandidates += "COMMENT_GATE_CANDIDATE ${type.type}"
            }
            methods.filter { (it.accessFlags and 8) != 0 && it.returnType == "Z" && it.parameterTypes.size == 1 }
                .filter { method -> method.implementation?.instructions?.any { ins ->
                    val ref = (ins as? ReferenceInstruction)?.reference?.toString() ?: ""
                    ref.contains("getUid()Ljava/lang/String;") || ref.contains("getCurUserId()Ljava/lang/String;") ||
                        ref.contains("getCurrentUserID()Ljava/lang/String;")
                } == true }
                .forEach { method ->
                    specialCandidates += "DM_SELF_CANDIDATE ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"
                    // Emit the full body only for the contact self-check shape used by the
                    // DM feature; broad UID candidates are numerous and remain summary-only.
                    if (method.parameterTypes.singleOrNull() == "Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;") {
                        selectedTypes += type.type
                    }
                }
            methods.filter { (it.accessFlags and 8) != 0 && it.returnType == "F" &&
                it.parameterTypes.size == 3 && it.parameterTypes[0] == "Ljava/util/List;" &&
                it.parameterTypes[1] == "I" && it.parameterTypes[2].startsWith("LX/") }
                .forEach { method ->
                    val code = method.implementation?.instructions?.toList().orEmpty()
                    val refs = code.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
                    val relevant = refs.filter { it.contains("Iterator;") || it.contains("Float;") ||
                        it.contains("Iterable;") || it.startsWith("LX/") && it.endsWith("(I)I") }
                    specialCandidates += "AREA_RESOLVER_CANDIDATE ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType} refs=${relevant.joinToString("|")}"
                }
            methods.filter { (it.accessFlags and 8) != 0 && it.returnType == "F" && it.parameterTypes.size == 3 }
                .filter { it.parameterTypes.firstOrNull() == "Ljava/util/List;" && it.parameterTypes.getOrNull(1) == "I" }
                .forEach { method -> specialCandidates += "AREA_FLOAT_THIRDPARTY ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}" }
            if (type.type == "LX/09cg;") {
                type.methods.forEach { method ->
                    specialCandidates += "AREA_CONTEXT_METHOD ${type.type}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType} flags=${method.accessFlags}"
                }
            }
            if (type.type == "LX/0786;") specialCandidates += "REVERSE_OWNER ${type.type} methods=" +
                methods.filter { it.name == "LIZ" && it.returnType == "Z" && it.parameterTypes.isEmpty() }
                    .joinToString { "${it.name}()${it.returnType}:flags=${it.accessFlags}" }
        }
        val output = Path.of("build/reports/tests/host-${version.replace(".", "")}-probe.txt")
        Files.createDirectories(output.parent)
        Files.newBufferedWriter(output).use { writer ->
            writer.appendLine("HOST_PROBE version=$version identity=$identity candidates=${selectedTypes.size} splits=${paths.size}")
            // Keep the probe report machine-readable: these are evidence buckets only,
            // never runtime fallbacks.  A missing bucket is an explicit adaptation gap.
            val evidence = mapOf(
                "translation" to listOf("COMMENT_TRANSLATION", "TRANSLATION_REVERSE"),
                "dm" to listOf("DM_TRANSLATE", "DM_AUTO_TRANSLATE", "DM_TRANSLATE_BIND", "DM_SELF_CHECK"),
                "auto_scroll" to listOf("AUTO_SCROLL_CONTEXT", "AUTO_SCROLL_REGISTRATION", "AUTO_SCROLL_PLAYBACK"),
                "layout" to listOf("PHOTO_LAYOUT", "LAYOUT_TOP_TABS", "LAYOUT_BOTTOM_ITEM", "LAYOUT_TOOLBAR"),
            )
            evidence.forEach { (bucket, symbols) ->
                val present = symbols.filter { found.getProperty(it) != null }
                writer.appendLine("EVIDENCE bucket=$bucket present=${present.joinToString(",")} missing=${(symbols - present.toSet()).joinToString(",")}")
            }
            writer.append(catalog)
            writer.append(legacyCatalog)
            specialCandidates.forEach(writer::appendLine)
            dmTranslationDataMethods.forEach(writer::appendLine)
            registrationCallSites.forEach(writer::appendLine)
            interactionShapeEvidence.forEach(writer::appendLine)
            interactionEvidence.forEach(writer::appendLine)
            HostDexIndex.visit(paths) { type ->
                if (type.type !in selectedTypes) return@visit
                writer.appendLine("CLASS ${type.type} super=${type.superclass} flags=${type.accessFlags} interfaces=${type.interfaces}")
                writer.appendLine("FINGERPRINT ${HostDexIndex.shape(type)}\t${HostDexIndex.literals(type)}")
                type.fields.forEach { writer.appendLine(" FIELD ${it.name}:${it.type} flags=${it.accessFlags}") }
                type.methods.forEach { method ->
                    writer.appendLine(" METHOD ${method.name}(${method.parameterTypes.joinToString("")}):${method.returnType} flags=${method.accessFlags}")
                    method.implementation?.instructions?.forEachIndexed { index, instruction ->
                        val literal = (instruction as? NarrowLiteralInstruction)?.narrowLiteral?.let { " literal=$it" }.orEmpty()
                        writer.appendLine("  OP[$index] ${instruction.opcode} ref=${(instruction as? ReferenceInstruction)?.reference}$literal")
                    }
                }
            }
        }
        println("HOST_PROBE $version identity=$identity classes=${selectedTypes.size} report=$output")
    }
}
