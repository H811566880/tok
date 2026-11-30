package io.github.meiyongai.toki.hook

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], packageName = "io.github.meiyongai.toki")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionFlagAssetsContractTest {
    private val own: Context get() = RuntimeEnvironment.getApplication()
    private val examples = listOf("CN", "HK", "MO", "AT", "BE", "BD", "BB", "BA", "AZ", "AX", "AU", "PH", "BY", "JP")
    private fun bytes(code: String) = own.assets.open("toki-flags/$code.png").use { it.readBytes() }
    private fun hash(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private fun zip(entries: Map<String, ByteArray>): File = File.createTempFile("module-flags-", ".apk").also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (name, data) -> out.putNextEntry(ZipEntry(name)); out.write(data); out.closeEntry() }
        }
    }
    private fun host(onAssets: () -> Unit = {}): Context = object : ContextWrapper(own) {
        override fun getPackageName() = "com.zhiliaoapp.musically"
        override fun getAssets(): android.content.res.AssetManager { onAssets(); return own.assets }
    }
    @Test fun all259RegionalPairsAreOfflineDistinctPngsAndExamplesKeepTransparentPadding() {
        val files = own.assets.list("toki-flags")!!.filter { it.matches(Regex("[A-Z]{2}\\.png")) }
        assertEquals(259, files.size)
        val source = RegionFlagAssets()
        val hashes = mutableMapOf<String, String>()
        files.forEach { file ->
            val code = file.removeSuffix(".png")
            val data = bytes(code)
            assertEquals(code, RegionFlagAssets.normalize(code.lowercase(java.util.Locale.ROOT)))
            assertEquals(listOf(137,80,78,71,13,10,26,10), data.take(8).map { it.toInt() and 255 })
            val bitmap = checkNotNull(source.bitmap(own, code)) { code }
            assertEquals(72, bitmap.width); assertEquals(72, bitmap.height)
            hashes[code] = hash(data)
        }
        assertEquals(examples.size, examples.map { hashes.getValue(it) }.toSet().size)
        examples.forEach { code ->
            val bitmap = source.bitmap(own, code)!!
            assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            assertTrue((0 until 72).any { y -> (0 until 72).any { x -> Color.alpha(bitmap.getPixel(x, y)) == 255 } })
        }
    }
    @Config(sdk = [28, 35])
    @Test fun moduleZipWinsOverHostAssetsAndClosesZipWithoutKeepingAnActivity() {
        // The host exposes a CN asset, but module CN deliberately contains JP pixels.
        val file = zip(mapOf("assets/toki-flags/CN.png" to bytes("JP")))
        try {
            var reads = 0
            val loader = RegionFlagAssets(file.path)
            val bitmap = checkNotNull(loader.bitmap(host { reads++ }, "cn"))
            assertTrue(bitmap.sameAs(RegionFlagAssets().bitmap(own, "JP")!!))
            assertFalse(bitmap.sameAs(RegionFlagAssets().bitmap(own, "CN")!!))
            assertSame(bitmap, loader.bitmap(host { reads++ }, "CN"))
            assertEquals("host AssetManager must never be read", 0, reads)
            assertTrue(file.delete())
            assertTrue("live spans keep pixels after ZIP closes", bitmap.getPixel(36, 36) != 0)
        } finally { file.delete() }
    }
    @Test fun missingCorruptIllegalAndUninitializedHostFailClosedWithoutHostOrNetworkFallback() {
        val file = zip(mapOf("assets/toki-flags/JP.png" to byteArrayOf(1,2,3)))
        try {
            val context = host { fail("must not inspect host assets") }
            val loader = RegionFlagAssets(file.path)
            val warmedOwn = RegionFlagAssets()
            assertNotNull(warmedOwn.bitmap(own, "CN"))
            assertNull(warmedOwn.bitmap(context, "CN"))
            for (code in listOf("CN", "JP", "ZZ", "AA", "../CN", "C1", "USA", "ß", "🇨🇳", "")) {
                assertNull(loader.bitmap(context, code))
                val region = "($code) Region"
                val text = RegionIconSpan.decorate(context, region, loader)
                assertEquals(region, text.toString()); assertFalse(text.contains(RegionIconSpan.PLACEHOLDER))
            }
            assertNull(RegionFlagAssets().bitmap(context, "CN"))
            assertNull(RegionFlagAssets(file.path + ".missing").bitmap(own, "CN"))
        } finally { file.delete() }
    }
    @Test fun boundedCacheEvictionKeepsLiveBitmapAndNeverNegativeCachesOrCrossesSources() {
        val loader = RegionFlagAssets()
        val live = loader.bitmap(own, "CN")!!
        own.assets.list("toki-flags")!!.filter { it.matches(Regex("[A-Z]{2}\\.png"))  && it != "CN.png" }.sorted().take(40).forEach {
            assertNotNull(loader.bitmap(own, it.removeSuffix(".png")))
        }
        assertNotSame(live, loader.bitmap(own, "CN"))
        assertFalse(live.isRecycled)
        val empty = zip(emptyMap())
        try {
            val retry = RegionFlagAssets(empty.path)
            assertNull(retry.bitmap(host(), "CN"))
            ZipOutputStream(empty.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("assets/toki-flags/CN.png")); out.write(bytes("CN")); out.closeEntry()
            }
            assertNotNull(retry.bitmap(host(), "CN"))
            val other = zip(mapOf("assets/toki-flags/CN.png" to bytes("JP")))
            try {
                assertFalse(retry.bitmap(host(), "CN")!!.sameAs(RegionFlagAssets(other.path).bitmap(host(), "CN")!!))
            } finally { other.delete() }
        } finally { empty.delete() }
    }

    @Test fun manifestPinsEveryAssetByteAndAllSourceRegionalPairsWithoutNetwork() {
        val manifest = org.json.JSONObject(own.assets.open("toki-flags/manifest.json").bufferedReader().use { it.readText() })
        assertEquals("b6b55fef1e8636b540a6d016a4729ca8cdf2e60b", manifest.getString("source_commit"))
        assertTrue(manifest.getBoolean("offline")); assertEquals(259, manifest.getInt("png_count"))
        val flags = manifest.getJSONObject("flags")
        assertEquals(259, flags.length())
        val actualCodes = own.assets.list("toki-flags")!!.filter { it.matches(Regex("[A-Z]{2}\\.png")) }.map { it.removeSuffix(".png") }.toSet()
        assertEquals(actualCodes, flags.keys().asSequence().toSet())
        actualCodes.forEach { code ->
            val entry = flags.getJSONObject(code)
            val data = bytes(code)
            assertEquals(data.size, entry.getInt("bytes")); assertEquals(hash(data), entry.getString("sha256"))
            assertEquals("toki-flags/$code.png", entry.getString("asset_path"))
            assertEquals(72, entry.getInt("width")); assertEquals(72, entry.getInt("height"))
            val pair = code.map { Integer.toHexString(0x1F1E6 + it.code - 'A'.code) }.joinToString("-")
            assertEquals("assets/72x72/$pair.png", entry.getString("source"))
        }
    }

    @Test @Config(sdk = [28, 35])
    fun publicationInstallInitializesModuleApplicationInfoSourceDirBeforeResolvingHostClasses() {
        val file = zip(mapOf("assets/toki-flags/CN.png" to bytes("CN")))
        val field = RegionFlagAssets::class.java.getDeclaredField("runtime").apply { isAccessible = true }
        val saved = field.get(null)
        val info = android.content.pm.ApplicationInfo().apply {
            packageName = RegionFlagAssets.MODULE_PACKAGE; sourceDir = file.path
        }
        var metadataReads = 0
        val framework = java.lang.reflect.Proxy.newProxyInstance(
            io.github.libxposed.api.XposedInterface::class.java.classLoader,
            arrayOf(io.github.libxposed.api.XposedInterface::class.java)) { _, method, _ ->
            when (method.name) {
                "getModuleApplicationInfo" -> { metadataReads++; info }
                else -> throw AssertionError("unexpected framework call: " + method.name)
            }
        } as io.github.libxposed.api.XposedInterface
        val module = TokiModule().apply { attachFramework(framework) {} }
        val loader = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String): Class<*> {
                assertEquals("module metadata must initialize before hook resolution", 1, metadataReads)
                assertNotNull(RegionFlagAssets.load(host { fail("host assets") }, "CN"))
                throw ClassNotFoundException("stop after resource boundary")
            }
        }
        try {
            val install = TokiModule::class.java.getDeclaredMethod("installHost", String::class.java, ClassLoader::class.java)
                .apply { isAccessible = true }
            val error = assertThrows(java.lang.reflect.InvocationTargetException::class.java) {
                install.invoke(module, "PublishMetadataHook", loader)
            }
            assertTrue(error.cause is ClassNotFoundException)
            assertEquals(1, metadataReads)
            assertTrue(RegionFlagAssets.load(host { fail("host assets") }, "CN")!!
                .sameAs(RegionFlagAssets().bitmap(own, "CN")!!))
        } finally { field.set(null, saved); file.delete() }
    }
    @Test fun unknownWhitelistedCodeBoundaryAndInvalidImageSizesFailClosed() {
        val tiny = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val output = java.io.ByteArrayOutputStream()
        assertTrue(tiny.compress(Bitmap.CompressFormat.PNG, 100, output))
        val file = zip(mapOf("assets/toki-flags/ZZ.png" to bytes("CN"),
            "assets/toki-flags/JP.png" to output.toByteArray(),
            "assets/toki-flags/CN.png" to ByteArray(131073)))
        try {
            val loader = RegionFlagAssets(file.path)
            for (code in listOf("ZZ", "AA", "JP", "CN")) {
                assertNull(loader.bitmap(host { fail("host assets") }, code))
                val text = "($code) Region"
                assertEquals(text, RegionIconSpan.decorate(host(), text, loader).toString())
            }
            assertEquals("CN", RegionFlagAssets.normalize(" cn "))
            assertNull(RegionFlagAssets.normalize("ZZ")); assertNull(RegionFlagAssets.normalize("../CN"))
        } finally { file.delete() }
    }
}
