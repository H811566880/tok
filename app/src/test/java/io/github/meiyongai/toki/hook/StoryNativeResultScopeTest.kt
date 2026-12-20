package io.github.meiyongai.toki.hook

import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryNativeResultScopeTest {
    open class StoryDetail
    class StorySubclass : StoryDetail()
    class FeedDetail

    @Test fun exactStoryReceiverIsNativeOnlyInsideNestedAdaptation() {
        val scope = ImmersiveFullScreenHook.StoryNativeResultScope()
        val owner = StoryDetail()
        assertFalse(scope.isNative)
        scope.withStory(owner, StoryDetail::class.java) {
            assertTrue(scope.isNative)
            scope.withStory(owner, StoryDetail::class.java) {
                assertTrue(scope.isNative)
            }
            assertTrue(scope.isNative)
        }
        assertFalse(scope.isNative)
    }

    @Test fun feedAndLookalikeSubclassNeverEnterStoryScope() {
        val scope = ImmersiveFullScreenHook.StoryNativeResultScope()
        for (owner in listOf(FeedDetail(), StorySubclass(), null)) {
            scope.withStory(owner, StoryDetail::class.java) {
                assertFalse(scope.isNative)
            }
        }
        assertFalse(scope.isNative)
    }

    @Test fun nativeFailureRestoresFeedAndOtherThreadsStayIndependent() {
        val scope = ImmersiveFullScreenHook.StoryNativeResultScope()
        val owner = StoryDetail()
        val otherThread = AtomicBoolean(true)
        try {
            scope.withStory(owner, StoryDetail::class.java) {
                val thread = Thread { otherThread.set(scope.isNative) }
                thread.start(); thread.join()
                assertFalse(otherThread.get())
                throw IllegalStateException("native adaptation")
            }
        } catch (_: IllegalStateException) {
            // The scope must still be restored.
        }
        assertFalse(scope.isNative)
        scope.withStory(FeedDetail(), StoryDetail::class.java) {
            assertFalse(scope.isNative)
        }
    }
}
