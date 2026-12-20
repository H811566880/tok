package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

/** Exact identity and feature-contract projection for the pinned global APK. */
class Host4833IdentityTest {
    @Test fun panelMethodPinsOnlyVerifiedNativeRoutes() {
        assertEquals("CU2", QuadrantGestureHook.panelMethod(HostSymbols.HOST_4833_IDENTITY))
        assertEquals(2, QuadrantGestureHook.panelJumpType(HostSymbols.HOST_4833_IDENTITY))
        assertNull(QuadrantGestureHook.panelJumpType(HostSymbols.HOST_4824_IDENTITY))
        var jump: Int? = null
        assertTrue(QuadrantGestureHook.openCommentsWithRoute({ jump = it }, 2) { fail("legacy route must not run"); false })
        assertEquals(2, jump)
        var legacyCalled = false
        assertTrue(QuadrantGestureHook.openCommentsWithRoute(null, null) { legacyCalled = true; true })
        assertTrue(legacyCalled)
    }

    @Test fun pinned4833GestureOwnersExposeExecutedBindAndVerifiedCommentRoute() {
        val spec = InteractionCountContract.specs4833.single { it.name == "comment" }
        assertTrue(spec.erased)
        assertEquals("c2", spec.bindName)
        assertEquals(2, QuadrantGestureHook.panelJumpType(HostSymbols.HOST_4833_IDENTITY))
        val calls = mutableListOf<Int>()
        assertTrue(QuadrantGestureHook.openCommentsWithRoute({ calls += it }, 2))
        assertEquals(listOf(2), calls)
    }

    @Test fun identityIsSupportedButHasIndependentLayoutAbi() {
        assertEquals("4c3f253697742af824d18b6f9fd4b1f065bfb211c24c8a30e5b06bb1e20d5fb6", HostSymbols.HOST_4833_IDENTITY)
        assertTrue(HostSymbols.isSupportedHost(HostSymbols.HOST_4833_IDENTITY))
        assertFalse(HostSymbols.is482x(HostSymbols.HOST_4833_IDENTITY))
        assertEquals("CU2", QuadrantGestureHook.panelMethod(HostSymbols.HOST_4833_IDENTITY))
        assertEquals(2, QuadrantGestureHook.panelJumpType(HostSymbols.HOST_4833_IDENTITY))
        assertNull(QuadrantGestureHook.panelJumpType(HostSymbols.HOST_4824_IDENTITY))
        assertFalse(HostSymbols.isSupportedHost("unknown-musically-build"))
        assertEquals(listOf("like", "comment", "favorite", "share"),
            InteractionCountContract.specsForHost(HostSymbols.HOST_4833_IDENTITY).map { it.name })
        assertTrue(InteractionCountContract.specsForHost("unknown-musically-build").isEmpty())
    }

    @Test fun pinned4833ProgressClockUsesVerifiedPlayerCallChain() {
        val abi = checkNotNull(ProgressClockAbi.forIdentity(HostSymbols.HOST_4833_IDENTITY))
        assertEquals(listOf("LIZLLL", "LJJIJIL", "LJJ", "lp", "LLLJIL", "LLLLLZL"),
            listOf(abi.current, abi.panel, abi.position, abi.duration, abi.postDuration, abi.activePlayer))
        assertNull(ProgressClockAbi.forIdentity("unknown-musically-build"))
    }

    @Test fun dexDescriptorsProduceVerifiedRuntimeBinaryNames() {
        assertEquals("X.0L3n", HostClassNames.binaryName("LX/0L3n;"))
        assertEquals("X.12xn", HostClassNames.binaryName("LX/12xn;"))
        assertEquals("X.1D2r", HostClassNames.binaryName(EffectVideoTagContract.OWNER_4833))
        assertEquals("com.ss.android.ugc.aweme.feed.model.Aweme",
            HostClassNames.binaryName("Lcom/ss/android/ugc/aweme/feed/model/Aweme;"))
        assertThrows(IllegalArgumentException::class.java) { HostClassNames.binaryName("X.12xn") }
    }
}
