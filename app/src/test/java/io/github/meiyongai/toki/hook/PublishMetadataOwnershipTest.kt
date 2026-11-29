package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PublishMetadataOwnershipTest {
    private val config = ConfigSnapshot(mapOf("publish_metadata_enabled" to true))
    @Before fun reset() { PublishMetadataHook.disposeRows() }
    @After fun cleanup() { PublishMetadataHook.disposeRows() }
    private class Scene {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val author = TextView(activity).apply { id = 2131400082; text = "native author" }
        val caption = LinearLayout(activity).apply { id = 2131368691; orientation = LinearLayout.VERTICAL }
        val text = TextView(activity).apply { id = 2131370170; text = "native caption" }
        val nativeTime = TextView(activity).apply { text = "2h ago" }
        init { root.addView(author); caption.addView(text); caption.addView(nativeTime); activity.setContentView(root) }
        fun fallback() = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; PublishMetadataRow.markAuthorFallback(this)
            root.addView(this, root.indexOfChild(author)+1)
        }
        fun mountCaption() { if (caption.parent == null) root.addView(caption) }
        fun rows(view: View = root): List<View> = buildList {
            if (view.tag is PublishMetadataRow) add(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) addAll(rows(view.getChildAt(i)))
        }
    }
    @Test fun sameVideoDescThenAuthorAndCellProduceExactlyOneRow() {
        val s=Scene(); s.mountCaption()
        val desc=Any(); val author=Any(); val cell=Any()
        val row=PublishMetadataHook.ensureForOwner(desc,s.caption,config,1700000000,"JP")
        val host=s.fallback()
        assertSame(row,PublishMetadataHook.ensureAuthorForOwner(author,host,config,1700000000,"JP"))
        assertNull(host.parent)
        assertSame(row,PublishMetadataHook.ensureForOwner(cell,s.caption,config,1700000000,"JP"))
        assertEquals(listOf(row.row),s.rows())
        assertEquals("native author",s.author.text.toString())
        assertEquals("native caption",s.text.text.toString())
        assertEquals(View.VISIBLE,s.nativeTime.visibility) // Unknown native ID is deliberately untouched.
        PublishMetadataHook.releaseOwner(author); PublishMetadataHook.releaseOwner(desc)
        assertEquals(listOf(row.row),s.rows())
    }
    @Test fun authorFirstIsPromotedAndRemovedWhenCaptionArrivesWithoutLosingData() {
        val s=Scene(); val host=s.fallback(); val owner=Any()
        val fallback=PublishMetadataHook.ensureAuthorForOwner(owner,host,config,1700000000,"UA")
        assertEquals(listOf(fallback.row),s.rows())
        s.mountCaption()
        val row=PublishMetadataHook.ensureForOwner(Any(),s.caption,config,null,null,update=false)
        assertNull(fallback.row.parent); assertNull(host.parent)
        assertEquals(listOf(row.row),s.rows())
        assertTrue(row.row.contentDescription.toString().contains(PublishMetadataRow.format(1700000000)!!))
        assertTrue(row.row.contentDescription.toString().contains("🇺🇦"))
        // A late author view-created callback cannot create another row or erase the bound model.
        val late=s.fallback()
        assertSame(row,PublishMetadataHook.ensureAuthorForOwner(Any(),late,config,null,null,update=false))
        assertEquals(listOf(row.row),s.rows()); assertNull(late.parent)
    }
    @Test fun noCaptionRepeatedAuthorBindsAndConfigChangesKeepOneRow() {
        val s=Scene(); val host=s.fallback()
        val first=PublishMetadataHook.ensureAuthorForOwner(Any(),host,config,1700000000,"JP")
        repeat(5) {
            val second=s.fallback()
            val row=PublishMetadataHook.ensureAuthorForOwner(Any(),second,config,1800000000,"BR")
            assertEquals(1,s.rows().size)
            assertTrue(row.row.contentDescription.toString().contains("🇧🇷"))
        }
        assertNull(first.row.parent)
        PublishMetadataRows.configure(ConfigSnapshot(mapOf("publish_metadata_enabled" to false)))
        assertEquals(View.GONE,s.rows().single().visibility)
        PublishMetadataRows.configure(config)
        assertEquals(View.VISIBLE,s.rows().single().visibility)
        PublishMetadataHook.disposeRows()
        assertTrue(s.rows().isEmpty()); assertEquals(1,s.root.childCount)
        assertSame(s.author,s.root.getChildAt(0))
    }
    @Test fun captionRemovalRemountAndVideoRecyclingNeverLeaveDuplicateRows() {
        val s=Scene();s.mountCaption(); val owner=Any()
        val before=PublishMetadataHook.ensureForOwner(owner,s.caption,config,1700000000,"JP")
        s.root.removeView(s.caption)
        assertNull(before.row.parent)
        val host=s.fallback()
        val fallback=PublishMetadataHook.ensureAuthorForOwner(Any(),host,config,1800000000,"BR")
        assertEquals(listOf(fallback.row),s.rows())
        s.mountCaption()
        val after=PublishMetadataHook.ensureForOwner(owner,s.caption,config,1900000000,"UA")
        assertNull(host.parent);assertNull(fallback.row.parent)
        assertEquals(listOf(after.row),s.rows())
        assertTrue(after.row.contentDescription.toString().contains(PublishMetadataRow.format(1900000000)!!))
        assertTrue(after.row.contentDescription.toString().contains("🇺🇦"))
        PublishMetadataHook.releaseOwner(owner)
        assertEquals(1,s.rows().size)
        s.activity.setContentView(View(s.activity))
        assertNull(after.row.parent)
    }
    @Test fun adjacentVideosWithIdenticalTimesHaveIndependentRows() {
        val s=Scene();s.mountCaption()
        val other=LinearLayout(s.activity).apply { orientation=LinearLayout.VERTICAL }
        val otherAuthor=TextView(s.activity).apply { id=2131400082; text="other author" }
        val otherCaption=LinearLayout(s.activity).apply { id=2131368691; orientation=LinearLayout.VERTICAL }
        other.addView(otherAuthor);other.addView(otherCaption);s.root.addView(other)
        val a=PublishMetadataHook.ensureForOwner(Any(),s.caption,config,1700000000,"JP")
        val b=PublishMetadataHook.ensureForOwner(Any(),otherCaption,config,1700000000,"JP")
        assertNotSame(a,b);assertEquals(2,s.rows().size)
        assertSame(s.caption,a.row.parent);assertSame(otherCaption,b.row.parent)
    }
}
