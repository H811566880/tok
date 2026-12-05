package io.github.meiyongai.toki.hook

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
class ProfileWorkRegionModelTest {
    class Creator(var region: String?, var uid: String = "author")
    class Aweme(var aid: String?, var author: Creator?, var region: String?, var city: String? = null)
    class Params(var aweme: Aweme?)
    class MissingRegion(var aid: String?, var author: Creator?)
    class MissingParams(var aweme: MissingRegion?)
    class WrongType(val region: Int)
    class StaticRegion { companion object { @JvmStatic fun getRegion(): String = "JP" } }
    abstract class AbstractRegion { abstract fun getRegion(): String }
    open class ParentRegion { fun getRegion(): String = "JP" }
    class InheritedRegion : ParentRegion()
    class RacingAweme(var aid: String?, var author: Creator?) {
        var callback: (() -> Unit)? = null
        fun getRegion(): String { callback?.invoke(); return "LT" }
    }
    class RacingParams(var aweme: RacingAweme?)
    class ThrowingRegion { fun getRegion(): String = error("fixture getter") }

    private fun binding(value: Aweme, params: Params? = null) =
        requireNotNull(ProfilePageRegion.create(Params::class.java, Aweme::class.java)).capture(params, value)!!
    private fun work(raw: String) = CurrentWorkRegion.Selection(raw, true)
    private fun source(value: Aweme) = binding(value).readPublication()

    @Test fun directAuthorStillWinsWithoutNormalizingItsRawCode() {
        val value = Aweme("a", Creator(" jp "), "LT")
        val witness = binding(value)
        assertEquals(CurrentWorkRegion.Selection(" jp "), witness.readPublication { _, _ -> fail("author wins"); "CA" })
        assertEquals(" jp ", witness.read())
        value.region = "UA"
        assertEquals(CurrentWorkRegion.Selection(" jp "), witness.readPublication())
    }
    @Test fun blankAuthorReadsOnlyTheCurrentWorkAndLabelsItsSource() {
        val value = Aweme("a", Creator(" "), " lt ", "810000")
        assertEquals(work("LT"), source(value))
        assertNull(binding(value).read())
        assertEquals(" lt ", value.region); assertEquals("810000", value.city)
    }
    @Test fun exactAuthorSupplementRemainsAheadOfWork() {
        val value = Aweme("a", Creator(null), "LT")
        assertEquals(CurrentWorkRegion.Selection(" ca "), binding(value).readPublication { actual, uid ->
            assertSame(value, actual); assertEquals("author", uid); " ca "
        })
    }
    @Test fun blankOrInvalidSupplementDoesNotInventACountry() {
        val value = Aweme("a", Creator(null), "LT")
        assertEquals(work("LT"), binding(value).readPublication { _, _ -> "USA" })
        assertEquals(work("LT"), binding(value).readPublication { _, _ -> " " })
        value.region = null
        assertNull(binding(value).readPublication { _, _ -> "J1" })
    }
    @Test fun nonblankMalformedAuthorKeepsLegacyFailClosedPolicy() {
        val value = Aweme("a", Creator("USA"), "LT")
        assertNull(binding(value).readPublication { _, _ -> fail("nonblank author never supplements"); "CA" })
        value.author!!.region = "J1"
        assertNull(source(value))
    }
    @Test fun currentWorkIsReadFreshAndEmptyOrMalformedClearsIt() {
        val value = Aweme("a", Creator(null), null); val witness = binding(value)
        for (raw in listOf(null, " ", "USA", "J1", "810000", "ZZ", "ß", "ｊｐ")) {
            value.region = raw; assertNull("reject $raw", witness.readPublication())
        }
        value.region = "lt"; assertEquals(work("LT"), witness.readPublication())
        value.region = "ua"; assertEquals(work("UA"), witness.readPublication())
        value.region = null; assertNull(witness.readPublication())
        value.region = "JP"; assertEquals(work("JP"), witness.readPublication())
    }
    @Test fun sameCodeSourceTransitionsAreNotEqual() {
        val value = Aweme("a", Creator("LT"), "LT"); val witness = binding(value)
        val author = witness.readPublication(); assertEquals(CurrentWorkRegion.Selection("LT"), author)
        value.author!!.region = null
        val publication = witness.readPublication(); assertEquals(work("LT"), publication); assertNotEquals(author, publication)
        value.author!!.region = "LT"; assertEquals(author, witness.readPublication())
    }
    @Test fun twoWorksWithSameAuthorNeverBorrowEachOther() {
        val first = Aweme("a", Creator(null), "LT"); val second = Aweme("b", Creator(null), "UA")
        val one = binding(first); val two = binding(second)
        assertEquals(work("LT"), one.readPublication()); assertEquals(work("UA"), two.readPublication())
        second.region = null; assertNull(two.readPublication()); assertEquals(work("LT"), one.readPublication())
    }
    @Test fun paramsObjectSwitchPermanentlyRevokesEvenAfterRestoring() {
        val value = Aweme("a", Creator(null), "LT"); val params = Params(value); val witness = binding(value, params)
        assertEquals(work("LT"), witness.readPublication())
        params.aweme = Aweme("a", value.author, "UA"); assertNull(witness.readPublication())
        params.aweme = value; assertNull(witness.readPublication()); assertNull(witness.read())
    }
    @Test fun aidMutationPermanentlyRevokesWorkRead() {
        val value = Aweme("a", Creator(null), "LT"); val witness = binding(value)
        value.aid = "b"; assertNull(witness.readPublication())
        value.aid = "a"; assertNull(witness.readPublication())
    }
    @Test fun authorReplacementWithSameUidPermanentlyRevokes() {
        val original = Creator(null); val value = Aweme("a", original, "LT"); val witness = binding(value)
        value.author = Creator(null); assertNull(witness.readPublication())
        value.author = original; assertNull(witness.readPublication())
    }
    @Test fun uidMutationPermanentlyRevokesEvenIfValueReturns() {
        val author = Creator(null); val value = Aweme("a", author, "LT"); val witness = binding(value)
        author.uid = "other"; assertNull(witness.readPublication())
        author.uid = "author"; assertNull(witness.readPublication())
    }
    @Test fun missingIdentityStillRejectsWorkRegion() {
        val helper = ProfilePageRegion.create(Params::class.java, Aweme::class.java)!!
        assertNull(helper.capture(null, Aweme("a", null, "LT")))
        assertNull(helper.capture(null, Aweme("", Creator(null), "LT")))
        assertNull(helper.capture(null, Aweme("a", Creator(null, " "), "LT")))
    }
    @Test fun supplementIdentityRaceCannotFallThroughIntoWork() {
        val value = Aweme("a", Creator(null), "LT"); val original = value.author; val witness = binding(value)
        assertNull(witness.readPublication { _, _ -> value.author = Creator(null); null })
        value.author = original; assertNull(witness.readPublication())
    }
    @Test fun workGetterIdentityRaceRejectsItsReturnedCountry() {
        val value = RacingAweme("a", Creator(null)); val params = RacingParams(value)
        val helper = ProfilePageRegion.create(RacingParams::class.java, RacingAweme::class.java)!!
        val witness = helper.capture(params, value)!!
        value.callback = { value.aid = "changed" }
        assertNull(witness.readPublication())
        value.callback = null; value.aid = "a"; assertNull(witness.readPublication())
    }
    @Test fun absentOptionalGetterDoesNotBreakEstablishedAuthorReader() {
        val author = Creator("JP"); val value = MissingRegion("a", author)
        val helper = ProfilePageRegion.create(MissingParams::class.java, MissingRegion::class.java)!!
        assertNull(CurrentWorkRegion.create(MissingRegion::class.java))
        assertEquals(CurrentWorkRegion.Selection("JP"), helper.capture(null, value)!!.readPublication())
        author.region = null; assertNull(helper.capture(null, value)!!.readPublication())
    }
    @Test fun wrongStaticAbstractAndInheritedGetterAbisFailClosed() {
        assertNull(CurrentWorkRegion.create(WrongType::class.java))
        assertNull(CurrentWorkRegion.create(StaticRegion::class.java))
        assertNull(CurrentWorkRegion.create(AbstractRegion::class.java))
        assertNull(CurrentWorkRegion.create(InheritedRegion::class.java))
    }
    @Test fun getterFailureDoesNotEscapeOrReadOtherObjectTypes() {
        val helper = CurrentWorkRegion.create(ThrowingRegion::class.java)!!
        assertNull(helper.read(ThrowingRegion())); assertNull(helper.read(Any()))
    }
    @Test fun cityNeverActsAsRegionAndUnknownWorkCodeIsNotRendered() {
        val value = Aweme("a", Creator(null), null, "JP")
        assertNull(source(value)); value.region = "ZZ"; assertNull(source(value))
        value.author!!.region = "ZZ"; assertEquals(CurrentWorkRegion.Selection("ZZ"), source(value))
    }
    @Test fun allReadsPreserveHostModelsAndCallbackIdentity() {
        val value = Aweme("a", Creator(null), "LT", "city"); val params = Params(value)
        val before = listOf(value.aid, value.author, value.author!!.uid, value.author!!.region, value.region, value.city, params.aweme)
        val witness = binding(value, params); repeat(3) { assertEquals(work("LT"), witness.readPublication()) }
        assertEquals(before, listOf(value.aid, value.author, value.author!!.uid, value.author!!.region, value.region, value.city, params.aweme))
    }
}
