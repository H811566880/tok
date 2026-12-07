package io.github.meiyongai.toki.hook

import android.app.Application
import android.view.View
import android.widget.ImageView
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 35])
class LayoutLiveMountIdentityTest {
    private val rows = mutableListOf<String>()
    private val p = LayoutLiveMountDiagnostics.Probe({ _, text -> rows += text }, { true })
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private fun q(owner: Any, view: View, matched: Boolean = true): LayoutLiveMountDiagnostics.Ticket? {
        val t = p.q2Enter(); p.owner(t, owner); p.returned(t, view); p.matched(t, matched); p.succeeded(t); p.q2Exit(t)
        return t
    }
    private fun setter(view: View, tag: String = "live"): String {
        val t = p.setterEnter { if (it == 1) tag else view }; p.setterExit(t, false)
        return rows.last { "event=SETTER_ENTER" in it }
    }
    @Test fun ld13OnlySameReturnedViewWithOriginalMatchedPredicateProvesHistoricalFieldIdentity() {
        val owner = Any(); val image = ImageView(app)
        val t = q(owner, image)
        val row = setter(image)
        assertTrue(row.contains("relation=HISTORICAL_MATCH q2=${t!!.enter}"))
        assertTrue(setter(ImageView(app)).contains("relation=UNSEEN q2=0"))
    }
    @Test fun ld13SetterWithoutQ2AndUnseenWrapperCannotInventOwnerOrHide() {
        val owner = Any(); val child = ImageView(app); val wrapper = android.widget.FrameLayout(app)
        wrapper.addView(child)
        assertTrue(setter(wrapper).contains("relation=UNSEEN q2=0"))
        q(owner, child)
        assertTrue(setter(wrapper).contains("relation=UNSEEN q2=0"))
        assertEquals(View.VISIBLE, wrapper.visibility); assertEquals(View.VISIBLE, child.visibility)
    }
    @Test fun ld13LeftAndRightArgumentsStayUnclassifiedAndNeverGrantHideOwnership() {
        val left = ImageView(app); val right = ImageView(app); val a = Any(); val b = Any()
        left.layoutParams = android.widget.FrameLayout.LayoutParams(1, 1, 8388627)
        right.layoutParams = android.widget.FrameLayout.LayoutParams(1, 1, 8388629)
        q(a, left, false); q(b, right, false)
        assertTrue(setter(left).contains("relation=RETURN_ONLY"))
        assertTrue(setter(right).contains("relation=RETURN_ONLY"))
        assertEquals(View.VISIBLE, left.visibility); assertEquals(View.VISIBLE, right.visibility)
    }
    @Test fun ld13OtherBusinessDoesNotReadViewArgument() {
        var viewReads = 0
        val t = p.setterEnter { if (it == 1) "liveicon" else { viewReads++; error("view") } }
        p.setterExit(t, false)
        assertEquals(0, viewReads); assertTrue(rows.isEmpty())
    }
    @Test fun ld13SameOwnerReentryInvalidatesOldViewEvidence() {
        val owner = Any(); val old = ImageView(app); val next = ImageView(app)
        val outer = p.q2Enter(); p.owner(outer, owner); p.returned(outer, old)
        q(owner, next)
        p.matched(outer, true); p.succeeded(outer); p.q2Exit(outer)
        assertTrue(setter(old).contains("relation=UNSEEN"))
        assertTrue(setter(next).contains("relation=HISTORICAL_MATCH"))
    }
    @Test fun ld13SharedViewReentryUsesOnlyLatestObservedTicket() {
        val a = Any(); val b = Any(); val view = ImageView(app)
        val first = q(a, view); val second = q(b, view, false)
        assertFalse(first!!.valid)
        assertTrue(setter(view).contains("relation=RETURN_ONLY q2=${second!!.enter}"))
    }
    @Test fun ld13OffMainNeverStoresOrCorrelatesIdentity() {
        val out = mutableListOf<String>(); val other = LayoutLiveMountDiagnostics.Probe({ _, text -> out += text }, { false })
        val owner = Any(); val image = ImageView(app)
        val q = other.q2Enter(); other.owner(q, owner); other.returned(q, image); other.matched(q, true)
        other.succeeded(q); other.q2Exit(q)
        val t = other.setterEnter { if (it == 1) "live" else image }; other.setterExit(t, false)
        assertEquals(0, other.snapshot()[2]); assertTrue(out.last().contains("relation=OFF_MAIN q2=0"))
    }
    @Test fun ld13PendingOrFailedQ2IsNotPromotedToFieldEvidence() {
        val owner = Any(); val image = ImageView(app)
        val t = p.q2Enter(); p.owner(t, owner); p.returned(t, image); p.matched(t, true)
        assertTrue(setter(image).contains("relation=PENDING"))
        p.q2Exit(t)
        assertTrue(setter(image).contains("relation=RETURN_ONLY"))
    }
    @Test fun ld13WeakRecordsAreExactlyEightAndClearedOwnerCannotCorrelate() {
        val owners = List(8) { Any() }; val images = List(8) { ImageView(app) }
        repeat(6) { q(owners[it], images[it]) }
        val f = p.javaClass.getDeclaredField("records").apply { isAccessible = true }
        val records = f.get(p) as Array<*>
        assertEquals(8, records.size)
        val record = records.first { it != null }!!
        val weakOwner = record.javaClass.getDeclaredField("owner").apply { isAccessible = true }.get(record) as WeakReference<*>
        weakOwner.clear()
        assertTrue(setter(images[0]).contains("relation=UNSEEN"))
        val ticket = record.javaClass.getDeclaredField("ticket").apply { isAccessible = true }.get(record)!!
        assertTrue(ticket.javaClass.declaredFields.none { View::class.java.isAssignableFrom(it.type) })
    }
    private class Hostile : ImageView(RuntimeEnvironment.getApplication()) {
        var reads = 0
        override fun getVisibility(): Int { reads++; return super.getVisibility() }
        override fun getTag(): Any = error("tag getter forbidden")
        override fun getLayoutParams(): android.view.ViewGroup.LayoutParams = error("layout getter forbidden")
        override fun toString(): String = error("host tostring forbidden")
    }
    @Test fun ld13ObservationsNeverReadVisibilityTagLayoutOrArbitraryToString() {
        val owner = object { override fun toString(): String = error("owner tostring forbidden") }
        val view = Hostile(); val before = view.reads; q(owner, view)
        assertTrue(setter(view).contains("relation=HISTORICAL_MATCH")); assertEquals(before, view.reads)
        assertTrue(rows.none { "forbidden" in it || "https://" in it })
    }
}
