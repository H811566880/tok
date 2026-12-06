package io.github.meiyongai.toki.hook

import android.app.Application
import android.content.pm.ApplicationInfo
import java.io.File
import java.io.IOException
import java.lang.reflect.Modifier
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
class LayoutLiveEntryIdentityPublicationTest {
    private fun field(name: String) = HostSymbols::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun host(root: File, name: String): ApplicationInfo {
        val apk = File(root, "$name.apk")
        ZipOutputStream(apk.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("classes.dex")); zip.write(ByteArray(32) { name.first().code.toByte() }); zip.closeEntry()
        }
        return ApplicationInfo().apply {
            sourceDir = apk.absolutePath
            dataDir = File(root, "$name-data").apply { check(mkdirs()) }.absolutePath
        }
    }
    private fun cache(host: ApplicationInfo) {
        val identity = HostDexIndex.identity(listOf(host.sourceDir))
        val rules = HostSymbols.finalRulesForIdentity(identity)
        val properties = Properties().apply {
            setProperty("cache.key", HostDexIndex.digest("${HostSymbols.INDEX_FORMAT}\n$identity\n" + HostDexIndex.digest(rules)))
            setProperty("cache.format", HostSymbols.INDEX_FORMAT)
            setProperty("cache.symbols", HostSymbol.COMMENT_TRANSLATION.name)
            setProperty("error.${HostSymbol.COMMENT_TRANSLATION.name}", "candidate count=0")
        }
        val file = HostSymbols.storageFile(File(host.dataDir))
        file.outputStream().use { properties.store(it, "identity fixture") }
    }
    @Test fun initializeClearsBeforeAnyFailureAndRepublishesOnlyAfterSuccessfulPrepare() {
        assertTrue(Modifier.isVolatile(field("verifiedIdentity").modifiers))
        val oldIdentity = field("verifiedIdentity").get(null)
        val oldResolved = field("resolved").get(null)
        val root = java.nio.file.Files.createTempDirectory(RuntimeEnvironment.getApplication<Application>().cacheDir.toPath(), "live-identity").toFile()
        val required = setOf(HostSymbol.COMMENT_TRANSLATION)
        HookRuntime.start("live-identity") { _, _ -> }
        try {
            val a = host(root, "a"); cache(a)
            field("verifiedIdentity").set(null, HostSymbols.HOST_4813_IDENTITY)
            assertThrows(IllegalArgumentException::class.java) { HostSymbols.initialize(a, false, emptySet()) }
            assertNull(HostSymbols.currentIdentity())
            assertTrue(HostSymbols.initialize(a, false, required))
            assertEquals(HostDexIndex.identity(listOf(a.sourceDir)), HostSymbols.currentIdentity())
            assertNotEquals(HostSymbols.HOST_4813_IDENTITY, HostSymbols.currentIdentity())
            val pending = host(root, "p")
            assertFalse(HostSymbols.initialize(pending, false, required))
            assertNull("not prepared must not retain previous identity", HostSymbols.currentIdentity())
            cache(pending)
            val original = IOException("fail after cache validation but before publication")
            HookRuntime.start("live-identity") { _, message ->
                if (message.startsWith("缓存已验证 pid=")) { assertNull(HostSymbols.currentIdentity()); throw original }
            }
            assertSame(original, assertThrows(IOException::class.java) { HostSymbols.initialize(pending, false, required) })
            assertNull(HostSymbols.currentIdentity())
            HookRuntime.start("live-identity") { _, _ -> }
            assertTrue(HostSymbols.initialize(pending, false, required))
            assertEquals(HostDexIndex.identity(listOf(pending.sourceDir)), HostSymbols.currentIdentity())
            assertTrue(HostSymbols.initialize(a, false, required))
            assertEquals(HostDexIndex.identity(listOf(a.sourceDir)), HostSymbols.currentIdentity())
        } finally {
            HookRuntime.start("live-identity") { _, _ -> }
            field("verifiedIdentity").set(null, oldIdentity)
            field("resolved").set(null, oldResolved)
            root.deleteRecursively()
        }
    }
}
