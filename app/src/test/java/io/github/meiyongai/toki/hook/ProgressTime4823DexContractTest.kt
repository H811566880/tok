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
        var panel: org.jf.dexlib2.iface.ClassDef? = null
        HostDexIndex.visit(paths) { if (it.type == panelType) panel = it }
        assertNotNull("expected the panel contract used by ProgressTimeOverlay.Source", panel)
        val playerField = panel!!.fields.single { it.name == "LLLLLLZ" }
        var player: org.jf.dexlib2.iface.ClassDef? = null
        HostDexIndex.visit(paths) { if (it.type == playerField.type) player = it }
        assertNotNull("active player field type ${playerField.type} must be in the APK", player)
        val methods = player!!.methods.associateBy { it.name }
        assertEquals("()J", methods["getCurrentPosition"]?.let { "(${it.parameterTypes.joinToString("")})${it.returnType}" })
        assertEquals("()J", methods["getDuration"]?.let { "(${it.parameterTypes.joinToString("")})${it.returnType}" })
    }
}
