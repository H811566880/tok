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

    @Test fun unverifiedAbilitiesAreExplicitlyNotInstalledYet() {
        val disabled = setOf("CommentTranslateHook", "VideoTranslateHook", "DmTranslateHook", "PublishMetadataHook")
        val plan = HostFeaturePlan(ConfigSnapshot(mapOf(
            "comment_translate_enabled" to true, "video_translate_enabled" to true,
            "dm_translate_enabled" to true, "publish_metadata_enabled" to true
        )), HostSymbols.HOST_4833_IDENTITY)
        assertTrue(disabled.none { it in plan.features })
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
}
