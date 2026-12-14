package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Verifies the photo-post clock's active-player duration source against the pinned host DEX. */
class ProgressTime4823DexContractTest {
    @Test fun activePlayerExposesProgressAndDurationInPinned4823Dex() {
        if (System.getenv("TOKI_VERIFY_4823") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.3.apk")
        assertTrue("requires the exact pinned TikTok 48.2.3 APK", Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4823_IDENTITY, HostDexIndex.identity(paths))
        val panelType = "Lcom/ss/android/ugc/aweme/feed/panel/BaseListFragmentPanel;"
        val classes = mutableMapOf<String, org.jf.dexlib2.iface.ClassDef>()
        HostDexIndex.visit(paths) { classes[it.type] = it }
        val panel = classes[panelType]
        assertNotNull("expected the panel contract used by ProgressTimeOverlay.Source", panel)
        val playerField = panel!!.fields.single { it.name == "LLLLLLZ" }
        val player = classes[playerField.type]
        assertNotNull("active player field type ${playerField.type} must be in the APK", player)

        // The obfuscated concrete player may inherit its API from an interface or superclass.
        fun exposes(type: String, methodName: String, visited: MutableSet<String> = mutableSetOf()): Boolean {
            if (!visited.add(type)) return false
            val definition = classes[type] ?: return false
            if (definition.methods.any {
                    it.name == methodName && it.parameterTypes.isEmpty() && it.returnType == "J"
                }) return true
            return (definition.superclass?.let { exposes(it, methodName, visited) } == true) ||
                definition.interfaces.any { exposes(it, methodName, visited) }
        }
        assertTrue("active player must expose getCurrentPosition(): long", exposes(playerField.type, "getCurrentPosition"))
        assertTrue("active player must expose getDuration(): long", exposes(playerField.type, "getDuration"))
    }
}
