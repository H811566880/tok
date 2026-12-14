package io.github.meiyongai.toki.hook

import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Verifies that the native DM emoji button still opens the host sticker panel on each enabled build. */
class StreakStickerDexContractTest {
    private data class Host(val version: String, val identity: String, val flag: String, val path: String)

    private val hosts = listOf(
        Host("48.0.4", HostSymbols.HOST_4804_IDENTITY, "TOKI_VERIFY_STREAK_4804", "../validation/feed/tiktok-global-48.0.4.apk"),
        Host("48.1.3", HostSymbols.HOST_4813_IDENTITY, "TOKI_VERIFY_STREAK_4813", "../validation/feed/tiktok-global-48.1.3.apk"),
        Host("48.2.3", HostSymbols.HOST_4823_IDENTITY, "TOKI_VERIFY_STREAK_4823", "../validation/feed/tiktok-global-48.2.3.apk"),
    )

    @Test fun exactHostsRetainTheNativeStickerPanelClickEntry() {
        val owner = "Lcom/ss/android/ugc/aweme/im/chatroom/input/components/stickerbtn/InputEmojiButtonUIAssem;"
        for (host in hosts) {
            if (System.getenv(host.flag) != "1") continue
            val apk = Path.of(host.path)
            assertTrue("${host.version}: exact pinned host APK is required", Files.isRegularFile(apk))
            val paths = listOf(apk.toAbsolutePath().toString())
            assertEquals("${host.version}: exact DEX identity", host.identity, HostDexIndex.identity(paths))
            val owners = mutableListOf<ClassDef>()
            HostDexIndex.visit(paths) { if (it.type == owner) owners += it }
            val component = owners.singleOrNull()
            assertNotNull("${host.version}: native DM sticker-button component", component)
            val method = component!!.methods.singleOrNull {
                it.name == "onViewCreated" && it.parameterTypes == listOf("Landroid/view/View;") && it.returnType == "V"
            }
            assertNotNull("${host.version}: onViewCreated(View)", method)
            val implementation = method!!.implementation
            assertNotNull("${host.version}: executable sticker-button setup", implementation)
            val calls = implementation!!.instructions.mapNotNull {
                (it as? ReferenceInstruction)?.reference?.toString()
            }
            assertTrue("${host.version}: component delegates base view setup", calls.any {
                it.contains("->onViewCreated(Landroid/view/View;)V")
            })
            assertTrue("${host.version}: emoji button is wired to an OnClickListener", calls.any {
                it.contains("->") && it.contains("Landroid/view/View\$OnClickListener;")
            })
        }
    }
}
