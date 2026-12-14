package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

class Host4824CatalogTest {
    @Test fun complete4824Catalog() {
        assertFalse(HostSymbols.is482x(HostSymbols.HOST_4821_IDENTITY))
        assertFalse(HostSymbols.is482x("48.2.4"))
        assertTrue(HostSymbols.is482x(HostSymbols.HOST_4824_IDENTITY))
        if (System.getenv("TOKI_VERIFY_4824") != "1") return
        fun scan(version: String, identity: String): Map<String, String> {
            val paths = listOf("../validation/feed/tiktok-global-$version.apk")
            assertEquals(identity, HostDexIndex.identity(paths))
            val found = HostDexIndex.scan(paths, HostSymbols.finalRulesForIdentity(identity))
            val issues = HostSymbol.entries.filter { found.getProperty(it.name).isNullOrBlank() }
                .associate { it.name to found.getProperty("error.${it.name}", "missing") }
            println("$version unresolved: $issues")
            assertTrue("$version unresolved: $issues", issues.isEmpty())
            return found.stringPropertyNames().filter { it.startsWith("member.") }.associateWith { found.getProperty(it) }
        }
        val current = scan("48.2.4", HostSymbols.HOST_4824_IDENTITY)
        if (System.getenv("TOKI_VERIFY_4823") == "1") {
            val previous = scan("48.2.3", HostSymbols.HOST_4823_IDENTITY)
            val changed = (previous.keys + current.keys).filter { previous[it] != current[it] }
                .associateWith { previous[it] to current[it] }
            assertTrue("Review changed member signatures: $changed", changed.isEmpty())
        }
    }
}
