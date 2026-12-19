package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test

/** Exact routing tests for the independently supported 48.3.3 musically host. */
class Host4833IdentityTest {
    @Test fun pinnedIdentityIsSupportedWithoutWideningThe482xLayoutContract() {
        assertEquals("4c3f253697742af824d18b6f9fd4b1f065bfb211c24c8a30e5b06bb1e20d5fb6", HostSymbols.HOST_4833_IDENTITY)
        assertTrue(HostSymbols.isSupportedHost(HostSymbols.HOST_4833_IDENTITY))
        assertFalse(HostSymbols.is482x(HostSymbols.HOST_4833_IDENTITY))
        assertFalse(HostSymbols.isSupportedHost("unknown-musically-build"))
    }

    @Test fun interactionSpecsAreIdentitySpecificAndComplete() {
        assertEquals(listOf("like", "comment", "favorite", "share"),
            InteractionCountContract.specsForHost(HostSymbols.HOST_4833_IDENTITY).map { it.name })
        assertTrue(InteractionCountContract.specsForHost("unknown-musically-build").isEmpty())
        val rules = HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4833_IDENTITY)
        assertTrue(rules.contains("COMMENT_TRANSLATION\t")) // base rules retained; no 48.2 exact profile projection
    }
}
