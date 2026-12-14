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
        // ClassDef retains its entire DEX buffer. Keep only names between passes.
        var fieldType: String? = null
        HostDexIndex.visit(paths) { cls ->
            if (cls.type == panelType) fieldType = cls.fields.single { it.name == "LLLLLLZ" }.type
        }
        val player = checkNotNull(fieldType) { "Missing active player field on $panelType" }
        val pending = mutableSetOf(player)
        val visited = mutableSetOf<String>()
        val abi = checkNotNull(ProgressClockAbi.forIdentity(HostSymbols.HOST_4823_IDENTITY))
        val missing = mutableSetOf("getCurrentPosition", abi.duration)
        assertEquals(2, missing.size)
        while (pending.isNotEmpty() && missing.isNotEmpty()) {
            val level = pending.toSet()
            pending.clear()
            visited.addAll(level)
            HostDexIndex.visit(paths) { cls ->
                if (cls.type in level) {
                    cls.methods.forEach { method ->
                        if (method.name in missing && method.parameterTypes.isEmpty() && method.returnType == "J") {
                            assertEquals("$method must be public and non-static", 1, method.accessFlags and 9)
                            if (method.name == abi.duration) {
                                val target = "->${abi.postDuration}(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)J"
                                assertTrue("$method must call $target", method.implementation?.instructions?.any {
                                    (it as? org.jf.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString()?.endsWith(target) == true
                                } == true)
                            }
                            missing.remove(method.name)
                        }
                    }
                    cls.superclass?.let { pending.add(it) }
                    pending.addAll(cls.interfaces)
                }
            }
            pending.removeAll(visited)
        }
        assertTrue("$player missing public no-argument methods $missing", missing.isEmpty())
    }
}
