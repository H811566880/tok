package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Exact legacy catalog verification against the pinned 48.0.2 build. */
class Tiktok4802LegacyCatalogDexTest {
    @Test fun full4802CatalogScansAgainstPinnedIdentity() {
        if (System.getenv("TOKI_VERIFY_4802") != "1") {
            assertEquals(64, HostSymbols.HOST_4802_IDENTITY.length)
            return
        }
        val apk = Path.of("../validation/feed/tiktok-global-48.0.2.apk")
        assertTrue(Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        val identity = HostDexIndex.identity(paths)
        assertEquals(HostSymbols.HOST_4802_IDENTITY, identity)
        val rules = HostSymbols.finalRulesForIdentity(identity)
        assertEquals(javaClass.getResourceAsStream("/toki-host-rules.tsv")!!.bufferedReader().use { it.readText() }, rules)
        val required = HostSymbol.entries.toSet()
        val found = HostDexIndex.scan(paths, HostSymbols.selectRules(rules, required))
        println("TOKI_4802_FULL_CATALOG_BEGIN")
        found.stringPropertyNames().sorted().forEach { println("$it=${found.getProperty(it)}") }
        println("TOKI_4802_FULL_CATALOG_END")
        val errors = required.mapNotNull { symbol ->
            found.getProperty("error.${symbol.name}")?.let { "${symbol.name}: $it" }
                ?: if (found.getProperty(symbol.name).isNullOrBlank()) "${symbol.name}: missing owner" else null
        }
        assertEquals("Complete production catalog has unresolved dependencies: $errors", emptyList<String>(), errors)
        assertNull("unverified code set must not receive a bundled profile", HostBundledProfiles.load(identity, rules))
    }
}
