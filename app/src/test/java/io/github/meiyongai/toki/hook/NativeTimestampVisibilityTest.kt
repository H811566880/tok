package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NativeTimestampVisibilityTest {
    private lateinit var activity: Activity
    private val activities = mutableListOf<Activity>()
    private val controllers = mutableListOf<NativeTimestampVisibility>()

    @Before fun setUp() { activity = newActivity() }
    @After fun tearDown() {
        controllers.forEach { it.close() }
        activities.forEach { it.finish() }
    }
    private fun newActivity(): Activity =
        Robolectric.buildActivity(Activity::class.java).setup().visible().get().also { activities += it }
    private fun controller(view: View, predicate: () -> Boolean = { true }) =
        NativeTimestampVisibility(view, predicate).also { controllers += it }
    private fun mount(view: View, host: Activity = activity): LinearLayout =
        LinearLayout(host).apply { addView(view); host.setContentView(this) }
    private fun preDraw(view: View) {
        assertFalse(view.viewTreeObserver.dispatchOnPreDraw())
    }

    @Test fun originalVisibilitySurvivesRepeatedSuppressionDisableAndClose() {
        for (original in listOf(View.VISIBLE, View.INVISIBLE, View.GONE)) {
            val view = View(activity).apply { visibility = original }
            val owner = controller(view)
            owner.setSuppressed(false)
            assertEquals(original, view.visibility)
            repeat(3) {
                owner.setSuppressed(true); owner.setSuppressed(true)
                assertEquals(View.GONE, view.visibility)
                owner.setSuppressed(false); owner.setSuppressed(false)
                assertEquals(original, view.visibility)
            }
            owner.setSuppressed(true)
            owner.close(); owner.close()
            assertEquals(original, view.visibility)
            owner.setSuppressed(true)
            assertEquals(original, view.visibility)
        }
    }

    @Test fun preDrawHidesLateHostRewritesAndRestoresLatestObservedPolicy() {
        for (latest in listOf(View.VISIBLE, View.INVISIBLE)) {
            val view = View(activity)
            mount(view)
            val owner = controller(view)
            owner.setSuppressed(true)
            for (native in listOf(View.INVISIBLE, View.VISIBLE, latest)) {
                view.visibility = native
                preDraw(view)
                assertEquals(View.GONE, view.visibility)
            }
            repeat(3) { preDraw(view); owner.setSuppressed(true) }
            owner.setSuppressed(false)
            assertEquals(latest, view.visibility)
            view.visibility = if (latest == View.VISIBLE) View.INVISIBLE else View.VISIBLE
            preDraw(view)
            assertNotEquals(View.GONE, view.visibility)
            owner.setSuppressed(true)
            view.visibility = latest
            preDraw(view)
            owner.close()
            assertEquals(latest, view.visibility)
        }
    }

    @Test fun pendingNativeRewriteWinsWhenDisabledOrClosedBeforePreDraw() {
        for (native in listOf(View.VISIBLE, View.INVISIBLE)) {
            for (close in listOf(false, true)) {
                val view = View(activity).apply {
                    visibility = if (native == View.VISIBLE) View.INVISIBLE else View.VISIBLE
                }
                mount(view)
                val owner = controller(view)
                owner.setSuppressed(true)
                view.visibility = native
                if (close) owner.close() else owner.setSuppressed(false)
                assertEquals(native, view.visibility)
                preDraw(view)
                assertEquals(native, view.visibility)
            }
        }
    }

    @Test fun detachReattachUsesCurrentTreeAndCloseCannotResuppress() {
        val view = View(activity)
        val owner = controller(view)
        owner.setSuppressed(true) // Detached views are also suppressed immediately.
        assertEquals(View.GONE, view.visibility)
        val firstParent = mount(view)
        val firstObserver = view.viewTreeObserver
        firstParent.removeView(view)
        assertFalse(view.isAttachedToWindow)
        assertEquals(View.GONE, view.visibility)
        view.visibility = View.INVISIBLE
        assertTrue(firstObserver.isAlive)
        assertFalse(firstObserver.dispatchOnPreDraw())
        assertEquals(View.INVISIBLE, view.visibility) // Old tree listener was removed.
        val secondParent = mount(view, newActivity())
        assertTrue(view.isAttachedToWindow)
        assertNotSame(firstObserver, view.viewTreeObserver)
        assertEquals(View.GONE, view.visibility)
        view.visibility = View.VISIBLE
        preDraw(view)
        assertEquals(View.GONE, view.visibility)
        secondParent.removeView(view)
        owner.close(); owner.close()
        assertEquals(View.VISIBLE, view.visibility)
        secondParent.addView(view)
        owner.setSuppressed(true)
        view.visibility = View.INVISIBLE
        preDraw(view)
        assertEquals(View.INVISIBLE, view.visibility)
    }

    @Test fun predicateTracksActualRenderingWithoutAnotherSuppressionRequest() {
        var rendering = false
        val view = View(activity)
        mount(view)
        val owner = controller(view) { rendering }
        owner.setSuppressed(true)
        assertEquals(View.VISIBLE, view.visibility)
        rendering = true
        preDraw(view)
        assertEquals(View.GONE, view.visibility)
        view.visibility = View.INVISIBLE
        preDraw(view)
        assertEquals(View.GONE, view.visibility)
        rendering = false
        preDraw(view)
        assertEquals(View.INVISIBLE, view.visibility)
        view.visibility = View.GONE // Host policy while replacement is absent.
        rendering = true
        preDraw(view)
        rendering = false
        preDraw(view)
        assertEquals(View.GONE, view.visibility)
        view.visibility = View.VISIBLE
        rendering = true
        preDraw(view)
        owner.setSuppressed(false)
        assertEquals(View.VISIBLE, view.visibility)
        preDraw(view) // True predicate alone must not re-enable suppression.
        assertEquals(View.VISIBLE, view.visibility)
        val detached = View(activity)
        val detachedOwner = controller(detached) { rendering }
        rendering = false
        detachedOwner.setSuppressed(true)
        assertEquals(View.VISIBLE, detached.visibility)
        rendering = true
        detachedOwner.setSuppressed(true)
        assertEquals(View.GONE, detached.visibility)
        rendering = false
        detachedOwner.setSuppressed(true)
        assertEquals(View.VISIBLE, detached.visibility)
    }

    @Test fun exactTargetOnlyLeavesTextDatesPropertiesClickAndHierarchyUntouched() {
        val native = TextView(activity).apply {
            id = 2131400082; text = "11-20"; alpha = 0.63f; maxWidth = 217
        }
        val author = TextView(activity).apply {
            id = 2131397052; text = "[🇸🇨SC] Asya ·2026-11-20 11:27"
        }
        val caption = TextView(activity).apply { text = "2026-11-20 trip ·11-20" }
        val tag = Any()
        native.tag = tag
        var clicks = 0
        native.setOnClickListener { clicks++ }
        val text = native.text
        val nickname = author.text
        val description = caption.text
        val parent = mount(native).apply { addView(author); addView(caption) }
        val owner = controller(native)
        fun assertUntouched() {
            assertSame(text, native.text)
            assertSame(nickname, author.text)
            assertSame(description, caption.text)
            assertEquals("11-20", native.text.toString())
            assertEquals(0.63f, native.alpha, 0f)
            assertEquals(217, native.maxWidth)
            assertSame(tag, native.tag)
            assertTrue(native.isClickable)
            assertTrue(native.performClick())
            assertEquals(3, parent.childCount)
            listOf(native, author, caption).forEachIndexed { index, child ->
                assertSame(parent, child.parent)
                assertSame(child, parent.getChildAt(index))
            }
            assertEquals(View.VISIBLE, author.visibility)
            assertEquals(View.VISIBLE, caption.visibility)
        }
        owner.setSuppressed(true); assertUntouched()
        preDraw(native); assertUntouched()
        owner.setSuppressed(false); assertUntouched()
        owner.setSuppressed(true); owner.close(); assertUntouched()
        assertEquals(4, clicks)
        assertEquals(View.VISIBLE, native.visibility)
    }

    @Test fun twoViewsHaveIndependentNativePolicyAndListenerLifetimes() {
        val one = View(activity)
        val two = View(activity).apply { visibility = View.INVISIBLE }
        val parent = mount(one).apply { addView(two) }
        val first = controller(one)
        val second = controller(two)
        first.setSuppressed(true); second.setSuppressed(true)
        assertEquals(View.GONE, one.visibility)
        assertEquals(View.GONE, two.visibility)
        first.setSuppressed(false)
        assertEquals(View.VISIBLE, one.visibility)
        assertEquals(View.GONE, two.visibility)
        one.visibility = View.INVISIBLE
        two.visibility = View.VISIBLE
        preDraw(two)
        assertEquals(View.INVISIBLE, one.visibility)
        assertEquals(View.GONE, two.visibility)
        first.close()
        assertEquals(View.GONE, two.visibility)
        second.close()
        assertEquals(View.VISIBLE, two.visibility)
        parent.removeView(one); parent.removeView(two)
        parent.addView(one); parent.addView(two)
        preDraw(two)
        assertEquals(View.INVISIBLE, one.visibility)
        assertEquals(View.VISIBLE, two.visibility)
    }
}
