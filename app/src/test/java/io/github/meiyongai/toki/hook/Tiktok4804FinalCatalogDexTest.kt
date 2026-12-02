package io.github.meiyongai.toki.hook

import android.content.pm.ApplicationInfo
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Exact preflight that runs inside the complete release regression when opt-in is enabled. */
class Tiktok4804FinalCatalogDexTest {
    @Test fun full4804CatalogScansUniquelyAndFinalProfileRemainsFailClosed() {
        if (System.getenv("TOKI_VERIFY_4804") != "1") {
            assertEquals(HostSymbols.HOST_4804_IDENTITY, HostSymbols.HOST_4804_IDENTITY)
            assertEquals(9, java.io.File("src/main/resources/toki-host-profiles").listFiles()!!.count { it.extension == "properties" })
            return
        }
        val apk = Path.of("../validation/feed/tiktok-global-48.0.4.apk")
        assertTrue(Files.isRegularFile(apk))
        // Hash the 489 MB APK in bounded memory even after the Robolectric suites.
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(apk).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        assertEquals("596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09", sha)
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4804_IDENTITY, HostDexIndex.identity(paths))
        val rules = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4804_IDENTITY)
        assertEquals(HostSymbols.rulesForIdentity(HostSymbols.HOST_4804_IDENTITY) +
            javaClass.getResourceAsStream("/toki-host-rules-4804-translation.tsv")!!.bufferedReader().use { it.readText() }, rules)
        // Verify every production symbol, including dependencies not enabled in the device log.
        val required = HostSymbol.entries.toSet()
        val found = HostDexIndex.scan(paths, HostSymbols.selectRules(rules, required))
        println("TOKI_4804_FULL_CATALOG_BEGIN")
        found.stringPropertyNames().sorted().forEach { println("$it=${found.getProperty(it)}") }
        println("TOKI_4804_FULL_CATALOG_END")
        val errors = required.mapNotNull { symbol ->
            found.getProperty("error.${symbol.name}")?.let { "${symbol.name}: $it" }
                ?: if (found.getProperty(symbol.name).isNullOrBlank()) "${symbol.name}: missing owner" else null
        }
        assertEquals("Complete production catalog has unresolved dependencies: $errors", emptyList<String>(), errors)
        assertNull("unverified code set must not receive a bundled profile", HostBundledProfiles.load(HostSymbols.HOST_4804_IDENTITY, rules))
        assertEquals(9, java.io.File("src/main/resources/toki-host-profiles").listFiles()!!.count { it.extension == "properties" })
        val legacy = HostDexIndex.scan(paths, javaClass.getResourceAsStream("/toki-host-rules.tsv")!!.bufferedReader().use { it.readText() })
        setOf(HostSymbol.COMMENT_TRANSLATION,HostSymbol.TRANSLATION_REVERSE,HostSymbol.DM_TRANSLATE,
            HostSymbol.DM_AUTO_TRANSLATE,HostSymbol.DM_TRANSLATE_BIND,HostSymbol.DM_SELF_CHECK).forEach {
            assertNotNull("Legacy-only rules cannot silently accept new host ${it.name}", legacy.getProperty("error.${it.name}"))
        }
    }
}
