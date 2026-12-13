package io.github.meiyongai.toki.hook
import org.junit.Test
import java.io.File
class FiveCatalogTest {
    @Test fun verifyEveryCatalog() {
        val issues = mutableListOf<String>()
        for ((version, identity) in mapOf("48.0.2" to HostSymbols.HOST_4802_IDENTITY,"48.0.4" to HostSymbols.HOST_4804_IDENTITY,
            "48.1.3" to HostSymbols.HOST_4813_IDENTITY,"48.2.1" to HostSymbols.HOST_4821_IDENTITY,"48.2.3" to HostSymbols.HOST_4823_IDENTITY)) {
            val paths = listOf(File("../validation/feed/tiktok-global-$version.apk").absolutePath)
            check(HostDexIndex.identity(paths) == identity)
            val found = HostDexIndex.scan(paths, HostSymbols.finalRulesForIdentity(identity))
            val missing = HostSymbol.entries.filter { found.getProperty(it.name)==null || found.getProperty("error.${it.name}")!=null }
            if (missing.isNotEmpty()) issues += "$version=$missing"
        }
        check(issues.isEmpty()) { issues.joinToString(" | ") }
    }
}
