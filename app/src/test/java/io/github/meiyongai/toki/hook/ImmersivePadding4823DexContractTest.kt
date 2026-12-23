package io.github.meiyongai.toki.hook

import java.nio.file.Files
import java.nio.file.Path
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.Opcode
import org.junit.Assert.*
import org.junit.Test

/** Pins the exact host relationship that lets content clearance proceed independently of the video viewport. */
class ImmersivePadding4823DexContractTest {
    @Test fun contentUsesResultPaddingWithoutCallingTheViewportInput() {
        if (System.getenv("TOKI_VERIFY_4823") != "1") return
        val apk = Path.of("../validation/feed/tiktok-global-48.2.3.apk")
        assertTrue(Files.isRegularFile(apk))
        val paths = listOf(apk.toAbsolutePath().toString())
        assertEquals(HostSymbols.HOST_4823_IDENTITY, HostDexIndex.identity(paths))
        val found = HostDexIndex.scan(paths, HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4823_IDENTITY))
        val contentName = found.getProperty("member.FEED_ADAPTION.paddingContent").substringBefore('(')
        val viewportName = found.getProperty("member.FEED_ADAPTION.paddingViewport").substringBefore('(')
        var verified = false
        HostDexIndex.visit(paths) { type ->
            if (type.type != "Lcom/ss/android/ugc/feed/platform/cell/component/adaption/FeedCellAdaptionComponentV2;") return@visit
            val content = type.methods.single { it.name == contentName }
            val instructions = content.implementation!!.instructions.toList()
            val references = instructions.mapNotNull {
                (it as? ReferenceInstruction)?.reference?.toString()
            }
            assertTrue(references.any { it.contains("CellAdaptionComponentV2;->W13()Lcom/ss/android/ugc/aweme/videoadaption/adaptionparams/VideoAdaptionResult;") })
            assertTrue(references.any { it.contains("ScreenAdaptionResult;->getBottomSpaceHeight()I") })
            assertTrue(references.any { it.contains("AdaptionPaddingValues;->getBottom()I") })
            assertTrue(references.any { it.contains("->getPaddingValues()Lcom/ss/android/ugc/aweme/videoadaption/adaptionparams/AdaptionPaddingValues;") })
            assertTrue(instructions.any { it.opcode == Opcode.SUB_INT_2ADDR })
            assertFalse("content must not inherit the zeroed video viewport",
                references.any { it.contains("FeedCellAdaptionComponentV2;->$viewportName()") })
            verified = true
        }
        assertTrue(verified)
    }
}
