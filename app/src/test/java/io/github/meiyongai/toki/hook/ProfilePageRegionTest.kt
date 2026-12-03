package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pure model/identity tests; no host APK discovery, views, or account-wide cache. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
class ProfilePageRegionTest {
    class Creator(var region: String?, var uid: String = "fixture-author")
    class Aweme(var aid: String?, var author: Creator?)
    class Params(var aweme: Aweme?)
    class OtherParams(val aweme: Aweme?)

    private fun helper() = requireNotNull(ProfilePageRegion.create(Params::class.java, Aweme::class.java))
    private fun capture(item: Params?, value: Aweme?) = helper().capture(item, value)

    @Test fun acceptsDirectAwemeAndExactParamsAndPreservesRawIso2() {
        val author = Creator(" jp "); val value = Aweme("video-1", author); val params = Params(value)
        assertEquals(" jp ", capture(null, value)?.read())
        assertEquals(" jp ", capture(params, value)?.read())
        assertNull(capture(Params(Aweme("video-1", author)), value))
        assertNull(helper().capture(OtherParams(value), value))
    }

    @Test fun lateRegionFillAndTemporaryInvalidValuesAreReadFresh() {
        val author = Creator(null); val value = Aweme("v", author); val binding = capture(null, value)!!
        assertNull(binding.read())
        author.region = "  "
        assertNull(binding.read())
        author.region = "USA"
        assertNull(binding.read())
        author.region = " lt "
        assertEquals(" lt ", binding.read())
        author.region = "ua"
        assertEquals("ua", binding.read())
    }

    @Test fun separateBindingsNeverBorrowEachOthersRegion() {
        val first = Aweme("a", Creator("LT")); val second = Aweme("b", Creator("UA"))
        val one = capture(null, first)!!; val two = capture(null, second)!!
        assertEquals("LT", one.read()); assertEquals("UA", two.read())
        first.author!!.region = "JP"
        assertEquals("JP", one.read()); assertEquals("UA", two.read())
    }

    @Test fun aidMutationPermanentlyRevokesEvenAfterRestoration() {
        val value = Aweme("a", Creator("LT")); val binding = capture(null, value)!!
        value.aid = "b"
        assertNull(binding.read())
        value.aid = "a"; value.author!!.region = "UA"
        assertNull(binding.read())
    }

    @Test fun uidMutationPermanentlyRevokesEvenAfterRestoration() {
        val author = Creator("LT"); val value = Aweme("a", author); val binding = capture(null, value)!!
        author.uid = "other"
        assertNull(binding.read())
        author.uid = "fixture-author"; author.region = "UA"
        assertNull(binding.read())
    }

    @Test fun replacingAuthorWithSameUidPermanentlyRevokes() {
        val original = Creator("LT"); val value = Aweme("a", original); val binding = capture(null, value)!!
        value.author = Creator("UA", original.uid)
        assertNull(binding.read())
        value.author = original; original.region = "JP"
        assertNull(binding.read())
    }

    @Test fun paramsSwitchAndRestorePermanentlyRevokes() {
        val first = Aweme("a", Creator("LT")); val params = Params(first); val binding = capture(params, first)!!
        params.aweme = Aweme("a", Creator("UA"))
        assertNull(binding.read())
        params.aweme = first; first.author!!.region = "JP"
        assertNull(binding.read())
    }

    @Test fun nullAuthorAndMissingIdentifiersFailClosedAtCapture() {
        assertNull(capture(null, Aweme("a", null)))
        assertNull(capture(null, Aweme(null, Creator("LT"))))
        assertNull(capture(null, Aweme(" ", Creator("LT"))))
        assertNull(capture(null, Aweme("a", Creator("LT", " "))))
        assertNull(capture(null, null))
    }

    @Test fun supplementRunsOnlyForBlankAndReceivesExactValueAndCapturedUid() {
        val author = Creator(" "); val value = Aweme("a", author); val binding = capture(null, value)!!
        var seen: Pair<Any, String>? = null
        assertEquals("CA", binding.read { actual, uid -> seen = actual to uid; "CA" })
        assertSame(value, seen!!.first); assertEquals("fixture-author", seen!!.second)
        author.region = "LT"
        assertEquals("LT", binding.read { _, _ -> fail("nonblank direct region must win"); "US" })
        author.region = ""
        assertNull(binding.read { _, _ -> "not-a-country" })
    }

    @Test fun supplementIdentityChangeRevokesBinding() {
        val author = Creator(""); val value = Aweme("a", author); val binding = capture(null, value)!!
        assertNull(binding.read { _, _ -> value.author = Creator("UA"); "LT" })
        value.author = author; author.region = "JP"
        assertNull(binding.read())
    }

    @Test fun captureAndReadNeverMutateHostModels() {
        val author = Creator("LT"); val value = Aweme("a", author); val params = Params(value)
        val before = listOf(params.aweme, value.aid, value.author, author.uid, author.region)
        assertEquals("LT", capture(params, value)!!.read())
        assertEquals(before, listOf(params.aweme, value.aid, value.author, author.uid, author.region))
    }
}
