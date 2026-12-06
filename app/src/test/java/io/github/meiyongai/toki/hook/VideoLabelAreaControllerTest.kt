package io.github.meiyongai.toki.hook

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SDK 28/35 windows; host() manually models shared-gate interception, not a hook. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 35])
class VideoLabelAreaControllerTest {
  private class HolderA
  private class HolderB
  private class HolderC
  private class ThrowingEqualityOwner {
    var equalityCalls = 0
    override fun equals(other: Any?): Boolean {
      equalityCalls++
      throw AssertionError("host equals must not run")
    }
    override fun hashCode(): Int {
      equalityCalls++
      throw AssertionError("host hashCode must not run")
    }
  }
  private class EqualOwner {
    var equalityCalls = 0
    override fun equals(other: Any?): Boolean {
      equalityCalls++
      return other is EqualOwner
    }
    override fun hashCode(): Int { equalityCalls++; return 7 }
  }
  private class MutableHashOwner {
    var hash = 1
    var equalityCalls = 0
    override fun equals(other: Any?): Boolean { equalityCalls++; return this === other }
    override fun hashCode(): Int { equalityCalls++; return hash }
  }
  private class Fixture {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().visible()
    val context = activity.get()
    val parent = FrameLayout(context)
    val gate = CleanViewGate()
    val controller = VideoLabelAreaController(gate)
    init { context.setContentView(parent); check(parent.isAttachedToWindow) }
    fun root(): FrameLayout = FrameLayout(context).also { root ->
      root.alpha = 0.43f
      parent.addView(root, FrameLayout.LayoutParams(240, 96))
      root.addView(FrameLayout(context).apply { id = VideoLabelAreaController.LEGACY_ID })
      root.addView(FrameLayout(context).apply { id = VideoLabelAreaController.SERVER_ID })
      root.addView(FrameLayout(context))
      check(root.isAttachedToWindow)
    }
    fun bind(owner: Any = Any(), root: FrameLayout = root()): VideoLabelAreaController.Binding {
      val item = Any()
      return VideoLabelAreaController.Binding(owner, root, root, Any(), root, Any(),
        item, Any(), item, item, root.getChildAt(0), root.getChildAt(1), root.getChildAt(2), true)
    }
    fun host(root: View, value: Int) { root.visibility = gate.visibility(root, value) }
    fun close() { controller.close(); activity.pause().stop().destroy() }
  }
  private fun fixture(block: (Fixture) -> Unit) {
    val f = Fixture()
    try { block(f) } finally { f.close() }
  }
  private fun rejected(change: (Fixture, VideoLabelAreaController.Binding) -> VideoLabelAreaController.Binding) {
    fixture { f ->
      f.controller.configure(true)
      val b = change(f, f.bind())
      assertFalse(f.controller.update(b.owner, b))
      assertNull(f.controller.ownerForRoot(b.container))
      assertEquals(View.VISIBLE, b.container.visibility)
    }
  }
  @Test fun threeIndependentHolderShapesAndOnlyExclusiveRootIsClaimed() = fixture { f ->
    f.controller.configure(true)
    listOf(HolderA(), HolderB(), HolderC()).forEach { owner ->
      val b = f.bind(owner)
      assertTrue(f.controller.update(owner, b))
      assertSame(owner, f.controller.ownerForRoot(b.container))
      assertEquals(View.GONE, b.container.visibility)
      assertEquals(View.VISIBLE, b.legacy.visibility)
      assertEquals(View.VISIBLE, b.server.visibility)
      assertEquals(View.VISIBLE, b.maker.visibility)
    }
    assertEquals(View.VISIBLE, f.parent.visibility)
  }
  @Test fun defaultOffAndReenableNeverResurrectsBindings() = fixture { f ->
    val b = f.bind()
    assertFalse(f.controller.update(b.owner, b))
    assertNull(f.controller.token(b.owner))
    assertEquals(View.VISIBLE, b.container.visibility)
    f.controller.configure(true)
    assertTrue(f.controller.update(b.owner, b))
    val token = f.controller.token(b.owner)!!
    f.controller.configure(false)
    f.controller.configure(false)
    assertEquals(View.VISIBLE, b.container.visibility)
    assertNull(f.controller.ownerForRoot(b.container))
    assertFalse(f.controller.update(b.owner, token, b))
    f.controller.configure(true)
    assertFalse(f.controller.update(b.owner, token, b))
    assertEquals(View.VISIBLE, b.container.visibility)
    assertTrue(f.controller.update(b.owner, b))
  }
  @Test fun callbackRootClassAndParentContractsFailClosed() {
    rejected { f, b -> b.copy(callback = View(f.context)) }
    rejected { f, b -> b.copy(managerRoot = View(f.context)) }
    rejected { _, b -> b.copy(container = b.legacy) }
    rejected { f, b ->
      val subclass = object : FrameLayout(f.context) {}
      f.parent.addView(subclass)
      b.copy(callback = subclass, container = subclass, managerRoot = subclass)
    }
    rejected { f, b -> f.parent.removeView(b.container); b }
    rejected { _, b -> b.container.id = android.R.id.content; b }
  }
  @Test fun extraSharedChildrenAndWrongOrDuplicateLabelIdsFailClosed() {
    rejected { f, b -> (b.container as FrameLayout).addView(View(f.context)); b }
    rejected { _, b -> b.legacy.id = View.NO_ID; b }
    rejected { _, b -> b.server.id = VideoLabelAreaController.LEGACY_ID; b }
    rejected { _, b -> b.maker.id = 9; b }
    rejected { _, b -> b.copy(maker = b.server) }
    rejected { f, b -> f.parent.addView(View(f.context)).let { b.copy(legacy = f.parent.getChildAt(1)) } }
    listOf(VideoLabelAreaController.LEGACY_ID, VideoLabelAreaController.SERVER_ID).forEach { id ->
      rejected { f, b -> (b.maker as FrameLayout).addView(View(f.context).apply { this.id = id }); b }
    }
  }
  @Test fun itemIdentityOrdinaryAndValidAreRequired() {
    rejected { _, b -> b.copy(requestItem = Any()) }
    rejected { _, b -> b.copy(managerItem = Any()) }
    listOf("Story", "photo", "live").forEach { _ -> rejected { _, b -> b.copy(ordinary = false) } }
    rejected { _, b -> b.copy(valid = false) }
  }
  @Test fun boundedTreeRejectsKnownAndAdapterBoundaries() {
    listOf(android.R.id.content, 2131397052, 2131400082, 2131368691, 12345).forEach { id ->
      rejected { f, b ->
        (b.maker as FrameLayout).addView(View(f.context).apply { this.id = id })
        b.copy(boundaryIds = setOf(12345))
      }
    }
    rejected { f, b ->
      repeat(65) { (b.maker as FrameLayout).addView(View(f.context)) }; b
    }
    rejected { f, b ->
      var group = b.maker as FrameLayout
      repeat(9) { FrameLayout(f.context).let { group.addView(it); group = it } }; b
    }
  }
  @Test fun reuseTokensCannotReleaseOrOverwriteNewGenerations() = fixture { f ->
    f.controller.configure(true)
    val b = f.bind()
    assertTrue(f.controller.update(b.owner, b))
    val old = f.controller.token(b.owner)!!
    f.controller.beforeReuse(b.owner)
    f.controller.beforeReuse(b.owner)
    assertFalse(f.controller.isCurrent(b.owner, old))
    assertFalse(f.controller.update(b.owner, old, b))
    assertEquals(View.VISIBLE, b.container.visibility)
    val fresh = f.bind(b.owner)
    assertTrue(f.controller.update(b.owner, fresh))
    assertFalse(f.controller.update(b.owner, old, null))
    assertFalse(f.controller.update(b.owner, old, b))
    assertSame(b.owner, f.controller.ownerForRoot(fresh.container))
    assertEquals(View.GONE, fresh.container.visibility)
    val now = f.controller.token(b.owner)!!
    assertTrue(f.controller.update(b.owner, now, fresh))
    assertFalse(f.controller.isCurrent(b.owner, now))
    f.controller.close()
    f.controller.close()
    f.controller.configure(true)
    assertFalse(f.controller.update(b.owner, fresh))
    assertFalse(f.controller.update(b.owner, now, fresh))
    assertEquals(View.VISIBLE, fresh.container.visibility)
  }
  @Test fun detachInvalidatesAndDoesNotAutomaticallyReclaim() = fixture { f ->
    f.controller.configure(true)
    val b = f.bind()
    assertTrue(f.controller.update(b.owner, b))
    val token = f.controller.token(b.owner)!!
    f.parent.removeView(b.container)
    assertEquals(View.VISIBLE, b.container.visibility)
    assertNull(f.controller.ownerForRoot(b.container))
    f.parent.addView(b.container)
    assertFalse(f.controller.update(b.owner, token, b))
    assertEquals(View.VISIBLE, b.container.visibility)
    assertTrue(f.controller.update(b.owner, b))
    f.controller.detach(b.owner)
    f.controller.detach(b.owner)
    assertEquals(View.VISIBLE, b.container.visibility)
  }
  @Test fun releasePreservesLatestNativeIntentCoownersAndOtherProperties() = fixture { f ->
    f.controller.configure(true)
    listOf(View.VISIBLE, View.INVISIBLE, View.GONE).forEach { intent ->
      val b = f.bind()
      val root = b.container
      val params = root.layoutParams
      assertTrue(f.controller.update(b.owner, b))
      assertEquals(0.43f, root.alpha, 0f)
      assertSame(params, root.layoutParams)
      val other = CleanViewGate.Owner(true)
      f.gate.bind(other, root)
      f.host(root, intent)
      root.alpha = 0.72f
      assertEquals(View.GONE, root.visibility)
      f.controller.release(b.owner)
      f.controller.release(b.owner)
      assertEquals(if (intent == View.VISIBLE) View.INVISIBLE else intent, root.visibility)
      f.gate.unbind(other, root)
      assertEquals(intent, root.visibility)
      assertEquals(0.72f, root.alpha, 0f)
      assertSame(params, root.layoutParams)
      assertEquals(240, params.width)
      assertEquals(96, params.height)
    }
  }
  @Test fun capacityCollisionAndRevalidationRelease() = fixture { f ->
    f.controller.configure(true)
    val bindings = List(129) { f.bind() }
    bindings.take(128).forEach { assertTrue(f.controller.update(it.owner, it)) }
    val last = bindings.last()
    assertFalse(f.controller.update(last.owner, last))
    val first = bindings.first()
    val stranger = Any()
    assertFalse(f.controller.update(stranger, first.copy(owner = stranger)))
    (first.maker as FrameLayout).addView(View(f.context).apply { id = 2131397052 })
    assertFalse(f.controller.update(first.owner, first))
    assertEquals(View.VISIBLE, first.container.visibility)
    assertNull(f.controller.ownerForRoot(first.container))
    assertTrue(f.controller.update(last.owner, last))
    assertFalse(f.controller.update(last.owner, null))
    assertEquals(View.VISIBLE, last.container.visibility)
  }
  @Test fun configureOffReleasesClearedUnqueuedOwnerAndPreservesCoowner() =
    releaseClearedUnqueuedOwner(close = false)

  @Test fun closeReleasesClearedUnqueuedOwnerAndPreservesCoowner() =
    releaseClearedUnqueuedOwner(close = true)

  @Test fun throwingEqualityOwnersNeverEnterHostEqualityAcrossLifecycle() {
    repeat(3) { operation -> fixture { f ->
      f.controller.configure(true)
      val owner = ThrowingEqualityOwner()
      val stranger = ThrowingEqualityOwner()
      val b = f.bind(owner)
      val root = b.container
      assertTrue(f.controller.update(owner, b))
      val token = f.controller.token(owner)!!
      assertTrue(f.controller.isCurrent(owner, token))
      assertSame(owner, f.controller.ownerForRoot(root))
      f.controller.release(stranger)
      f.controller.beforeReuse(stranger)
      f.controller.detach(stranger)
      assertEquals(View.GONE, root.visibility)
      assertTrue(f.controller.isCurrent(owner, token))
      f.host(root, View.INVISIBLE)
      when (operation) {
        0 -> f.controller.release(owner)
        1 -> f.controller.beforeReuse(owner)
        else -> f.controller.detach(owner)
      }
      // Assert before any read API can reap or unclaim.
      assertEquals(View.INVISIBLE, root.visibility)
      assertFalse(f.controller.isCurrent(owner, token))
      assertFalse(f.controller.update(owner, token, b))
      assertNull(f.controller.ownerForRoot(root))
      assertTrue(f.controller.update(owner, b))
      val fresh = f.controller.token(owner)!!
      assertFalse(f.controller.update(owner, token, null))
      assertEquals(View.GONE, root.visibility)
      assertTrue(f.controller.isCurrent(owner, fresh))
      f.controller.close()
      assertEquals(View.INVISIBLE, root.visibility)
      assertEquals(0, owner.equalityCalls)
      assertEquals(0, stranger.equalityCalls)
    } }
  }

  @Test fun equalCollidingOwnersReleaseOnlyExactOwnerForEveryLifecycleExit() {
    repeat(3) { operation -> fixture { f ->
      f.controller.configure(true)
      val first = EqualOwner()
      val second = EqualOwner()
      val stranger = EqualOwner()
      val a = f.bind(first)
      val b = f.bind(second)
      assertTrue(f.controller.update(first, a))
      assertTrue(f.controller.update(second, b))
      val old = f.controller.token(first)!!
      val survivor = f.controller.token(second)!!
      f.host(a.container, View.INVISIBLE)
      f.host(b.container, View.VISIBLE)
      f.controller.release(stranger)
      f.controller.beforeReuse(stranger)
      f.controller.detach(stranger)
      assertEquals(View.GONE, a.container.visibility)
      assertEquals(View.GONE, b.container.visibility)
      assertFalse(f.controller.update(stranger, a.copy(owner = stranger)))
      assertEquals(View.GONE, a.container.visibility)
      assertEquals(View.GONE, b.container.visibility)
      when (operation) {
        0 -> f.controller.release(first)
        1 -> f.controller.beforeReuse(first)
        else -> f.controller.detach(first)
      }
      assertEquals(View.INVISIBLE, a.container.visibility)
      assertEquals(View.GONE, b.container.visibility)
      assertFalse(f.controller.isCurrent(first, old))
      assertTrue(f.controller.isCurrent(second, survivor))
      assertSame(second, f.controller.ownerForRoot(b.container))
      assertFalse(f.controller.update(first, old, a))
      assertEquals(View.INVISIBLE, a.container.visibility)
      assertTrue(f.controller.update(first, a))
      assertFalse(f.controller.update(first, old, null))
      assertEquals(View.GONE, a.container.visibility)
      f.controller.release(second)
      assertEquals(View.VISIBLE, b.container.visibility)
      assertEquals(View.GONE, a.container.visibility)
      f.controller.release(first)
      assertEquals(View.INVISIBLE, a.container.visibility)
      assertEquals(0, first.equalityCalls)
      assertEquals(0, second.equalityCalls)
      assertEquals(0, stranger.equalityCalls)
    } }
  }

  @Test fun mutableHashOwnersRestoreLatestIntentAndCoownersOnExactLifecycleExit() {
    repeat(3) { operation ->
      listOf(false, true).forEach { coowned ->
        listOf(View.VISIBLE, View.INVISIBLE, View.GONE).forEach { intent -> fixture { f ->
          f.controller.configure(true)
          val owner = MutableHashOwner()
          val b = f.bind(owner)
          val root = b.container
          assertTrue(f.controller.update(owner, b))
          val old = f.controller.token(owner)!!
          val other = CleanViewGate.Owner(true)
          if (coowned) f.gate.bind(other, root)
          f.host(root, if (intent == View.VISIBLE) View.INVISIBLE else View.VISIBLE)
          f.host(root, intent)
          owner.hash = 100 + operation
          assertEquals(View.GONE, root.visibility)
          when (operation) {
            0 -> f.controller.release(owner)
            1 -> f.controller.beforeReuse(owner)
            else -> f.controller.detach(owner)
          }
          // No lookup/release helper may clean up before this assertion.
          assertEquals(if (coowned && intent == View.VISIBLE) View.INVISIBLE else intent,
            root.visibility)
          assertFalse(f.controller.isCurrent(owner, old))
          assertFalse(f.controller.update(owner, old, b))
          assertNull(f.controller.ownerForRoot(root))
          if (coowned) {
            f.host(root, View.VISIBLE)
            assertEquals(View.INVISIBLE, root.visibility)
            f.host(root, intent)
            f.gate.unbind(other, root)
            assertEquals(intent, root.visibility)
          }
          assertTrue(f.controller.update(owner, b))
          val fresh = f.controller.token(owner)!!
          owner.hash++
          assertFalse(f.controller.update(owner, old, null))
          assertEquals(View.GONE, root.visibility)
          assertTrue(f.controller.isCurrent(owner, fresh))
          f.controller.release(owner)
          assertEquals(intent, root.visibility)
          assertEquals(0, owner.equalityCalls)
        } }
      }
    }
  }

  @Test fun bothWeakIndexesIgnoreHostEqualityAndRemoveOnlyEnqueuedIdentityKeys() = fixture { f ->
    listOf("states", "roots").forEach { fieldName ->
      val index = VideoLabelAreaController::class.java.getDeclaredField(fieldName)
        .apply { isAccessible = true }.get(f.controller)
      val type = index.javaClass
      val set = type.getDeclaredMethod("set", Any::class.java, Any::class.java)
        .apply { isAccessible = true }
      val get = type.getDeclaredMethod("get", Any::class.java).apply { isAccessible = true }
      val contains = type.getDeclaredMethod("containsKey", Any::class.java)
        .apply { isAccessible = true }
      val remove = type.getDeclaredMethod("remove", Any::class.java)
        .apply { isAccessible = true }
      val entries = type.getDeclaredField("entries").apply { isAccessible = true }
        .get(index) as Map<*, *>
      val first = EqualOwner()
      val second = EqualOwner()
      val stranger = EqualOwner()
      val one = Any()
      val two = Any()
      set.invoke(index, first, one)
      set.invoke(index, second, two)
      assertSame(one, get.invoke(index, first))
      assertSame(two, get.invoke(index, second))
      assertEquals(true, contains.invoke(index, first))
      assertEquals(false, contains.invoke(index, stranger))
      assertNull(remove.invoke(index, stranger))
      assertEquals(2, entries.size)
      assertSame(one, remove.invoke(index, first))
      assertSame(two, get.invoke(index, second))
      assertSame(two, remove.invoke(index, second))
      val throwing = ThrowingEqualityOwner()
      set.invoke(index, throwing, one)
      assertSame(one, get.invoke(index, throwing))
      assertSame(one, remove.invoke(index, throwing))
      val mutable = MutableHashOwner()
      set.invoke(index, mutable, one)
      mutable.hash++
      assertSame(one, get.invoke(index, mutable))
      val stale = entries.keys.single() as java.lang.ref.Reference<*>
      assertSame(mutable, stale.get())
      stale.clear()
      set.invoke(index, mutable, two)
      assertEquals(2, entries.size) // Cleared, not yet enqueued: both weak wrappers exist.
      assertTrue(stale.enqueue())
      assertSame(two, get.invoke(index, mutable))
      assertEquals(1, entries.size) // Old queue delivery must not remove the new key.
      mutable.hash++
      assertSame(two, remove.invoke(index, mutable))
      assertTrue(entries.isEmpty())
      assertEquals(0, first.equalityCalls)
      assertEquals(0, second.equalityCalls)
      assertEquals(0, stranger.equalityCalls)
      assertEquals(0, throwing.equalityCalls)
      assertEquals(0, mutable.equalityCalls)
    }
  }

  @Test fun queuedOwnerRefReleasesOnlyItsStateBeforeAnyRootLookup() = fixture { f ->
    f.controller.configure(true)
    val a = f.bind(ThrowingEqualityOwner())
    val b = f.bind(ThrowingEqualityOwner())
    assertTrue(f.controller.update(a.owner, a))
    assertTrue(f.controller.update(b.owner, b))
    f.host(a.container, View.INVISIBLE)
    f.host(b.container, View.VISIBLE)
    val rootsIndex = VideoLabelAreaController::class.java.getDeclaredField("roots")
      .apply { isAccessible = true }.get(f.controller)
    val entries = rootsIndex.javaClass.getDeclaredField("entries")
      .apply { isAccessible = true }.get(rootsIndex) as Map<*, *>
    val entry = entries.entries.single {
      (it.key as java.lang.ref.Reference<*>).get() === a.container
    }
    val ref = entry.value as java.lang.ref.Reference<*>
    ref.clear()
    assertTrue(ref.enqueue())
    assertEquals(View.GONE, a.container.visibility)
    f.controller.configure(true) // Same config still reaps OwnerRef -> State.
    assertEquals(View.INVISIBLE, a.container.visibility)
    assertEquals(View.GONE, b.container.visibility)
    assertSame(b.owner, f.controller.ownerForRoot(b.container))
    f.controller.configure(false)
    assertEquals(View.INVISIBLE, a.container.visibility)
    assertEquals(View.VISIBLE, b.container.visibility)
    assertEquals(0, (a.owner as ThrowingEqualityOwner).equalityCalls)
    assertEquals(0, (b.owner as ThrowingEqualityOwner).equalityCalls)
  }

  private fun releaseClearedUnqueuedOwner(close: Boolean) {
    listOf(false, true).forEach { coowned ->
      listOf(View.VISIBLE, View.INVISIBLE, View.GONE).forEach { intent ->
        fixture { f ->
          f.controller.configure(true)
          val root = f.root()
          val binding = f.bind(root = root)
          assertTrue(f.controller.update(binding.owner, binding))
          val other = CleanViewGate.Owner(true)
          if (coowned) f.gate.bind(other, root)
          f.host(root, if (intent == View.VISIBLE) View.INVISIBLE else View.VISIBLE)
          f.host(root, intent)
          val type = VideoLabelAreaController::class.java
          val statesIndex = type.getDeclaredField("states").apply { isAccessible = true }
            .get(f.controller)
          val rootsIndex = type.getDeclaredField("roots").apply { isAccessible = true }
            .get(f.controller)
          val states = statesIndex.javaClass.getDeclaredField("entries")
            .apply { isAccessible = true }.get(statesIndex) as MutableMap<*, *>
          val roots = rootsIndex.javaClass.getDeclaredField("entries")
            .apply { isAccessible = true }.get(rootsIndex) as Map<*, *>
          val rootKey = roots.keys.single() as java.lang.ref.Reference<*>
          assertSame(root, rootKey.get())
          val ref = roots.values.single() as java.lang.ref.Reference<*>
          val queue = type.getDeclaredField("queue").apply { isAccessible = true }
            .get(f.controller) as java.lang.ref.ReferenceQueue<*>
          // Model a weak-key index dropping its key before OwnerRef delivery.
          ref.clear()
          states.clear()
          assertNull(ref.get())
          assertNull(queue.poll()) // clear(), deliberately no enqueue() or GC timing.
          assertSame(ref, roots.values.single())
          assertSame(root, rootKey.get())
          assertTrue(root.isAttachedToWindow)
          assertEquals(View.GONE, root.visibility)
          if (close) f.controller.close() else f.controller.configure(false)
          // No ownerForRoot(): it would itself release this dead owner and mask CTRL-001.
          assertEquals(if (coowned && intent == View.VISIBLE) View.INVISIBLE else intent,
            root.visibility)
          assertTrue(states.isEmpty())
          assertTrue(roots.isEmpty())
          assertNull(queue.poll())
          assertTrue(root.isAttachedToWindow)
          if (coowned) {
            f.host(root, View.VISIBLE)
            assertEquals(View.INVISIBLE, root.visibility)
            f.host(root, intent)
            f.gate.unbind(other, root)
            assertEquals(intent, root.visibility)
          }
        }
      }
    }
  }
}
