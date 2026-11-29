package io.github.meiyongai.toki.hook

import android.view.View
import android.widget.FrameLayout
import io.github.meiyongai.toki.model.LayoutGroup
import io.github.meiyongai.toki.model.LayoutOpacityRegion
import io.github.meiyongai.toki.model.LayoutElement
import io.github.meiyongai.toki.provider.ConfigSchema
import io.github.meiyongai.toki.provider.ConfigSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 验证透明度与原生动画、嵌套控件及功能安装契约。 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class LayoutOpacityGateTest {
    /** 获取真实过渡属性。@param view 控件。@return Float。Callers: 本类测试。 */
    private fun transition(view: View) = View::class.java.getMethod("getTransitionAlpha").invoke(view) as Float
    /** 创建分区配置。@param percent 视频页乘数。@return 完整配置。Callers: 本类测试。 */
    private fun factors(percent: Float) = LayoutGroup.entries.associateWith { if (it == LayoutGroup.SIDE) percent else 1f }

    /** 宿主淡入不会被配置刷新重置，隐藏也不被解除。无参数、无返回。Callers: JUnit。 */
    @Test fun nativeAnimationAndVisibilityRemainIndependent() {
        val view = View(RuntimeEnvironment.getApplication())
        val gate = LayoutOpacityGate()
        gate.bind(view, LayoutGroup.SIDE)
        gate.configure(factors(0.4f))
        for (alpha in listOf(0f, 0.3f, 0.8f, 1f)) {
            view.alpha = alpha
            gate.configure(factors(0.4f))
            assertEquals(alpha, view.alpha, 0.001f)
            assertEquals(0.4f, transition(view), 0.001f)
        }
        view.visibility = View.GONE
        gate.configure(factors(1f))
        assertEquals(View.GONE, view.visibility)
        assertEquals(1f, transition(view), 0.001f)
    }

    /** 原生过渡动画的最新值在关闭功能时恢复。无参数、无返回。Callers: JUnit。 */
    @Test fun transitionUpdatesAndDisposalPreserveNativeIntent() {
        val view = View(RuntimeEnvironment.getApplication())
        val gate = LayoutOpacityGate()
        gate.bind(view, LayoutGroup.SIDE)
        gate.configure(factors(0.5f))
        gate.setter.invoke(view, gate.alpha(view, 0.6f))
        assertEquals(0.3f, transition(view), 0.001f)
        gate.configure(factors(0f))
        assertEquals(0f, transition(view), 0.001f)
        gate.close()
        assertEquals(0.6f, transition(view), 0.001f)
    }

    /** 头像和关注按钮等嵌套目标只衰减一次，并支持不同注册顺序。无参数、无返回。Callers: JUnit。 */
    @Test fun nestedControlsAndRebindingDoNotMultiplyTwice() {
        val context = RuntimeEnvironment.getApplication()
        val parent = FrameLayout(context)
        val child = View(context)
        parent.addView(child)
        val gate = LayoutOpacityGate()
        gate.configure(factors(0.5f))
        gate.bind(child, LayoutGroup.SIDE)
        assertEquals(0.5f, transition(child), 0.001f)
        gate.bind(parent, LayoutGroup.SIDE)
        assertEquals(0.5f, transition(parent), 0.001f)
        assertEquals(1f, transition(child), 0.001f)
        parent.removeView(child)
        gate.bind(child, LayoutGroup.SIDE)
        assertEquals(0.5f, transition(child), 0.001f)
        gate.bind(child, LayoutGroup.TOP)
        assertEquals(1f, transition(child), 0.001f)
    }

    /** 单独调节透明度也能安装布局功能；非法配置不得进入运行时。无参数、无返回。Callers: JUnit。 */
    @Test fun opacityAloneActivatesLayoutAndValidatesRange() {
        for (group in LayoutGroup.entries) {
            val config = mapOf(group.opacityKey to "50", group.opacityEnabledKey to true)
            ConfigSchema.validate(config)
            val snapshot = ConfigSnapshot(config)
            assertTrue(snapshot.hasEnabledFeatures())
            assertTrue("LayoutCleanupHook" in HostFeaturePlan(snapshot).features)
            for (invalid in listOf("-1", "101", "NaN", "50.5")) {
                assertThrows(IllegalArgumentException::class.java) {
                    ConfigSchema.validate(mapOf(group.opacityKey to invalid))
                }
            }
        }
    }

    /** Four actual View branches share a feed parent without ever fading that parent. */
    @Test fun fourDifferentValuesAndSingleRegionUpdatesAreIsolated() {
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val views = LayoutOpacityRegion.entries.associateWith { View(context).also(root::addView) }
        val gate = LayoutOpacityGate()
        val factors = LayoutOpacityRegion.entries.zip(listOf(0.21f, 0.43f, 0.65f, 0.87f)).toMap()
        views.forEach { (region, view) -> gate.bindRegion(view, region) }
        gate.configureRegions(factors)
        factors.forEach { (region, factor) -> assertEquals(factor, transition(views.getValue(region)), 0.001f) }
        assertEquals(1f, transition(root), 0.001f)
        for (changed in LayoutOpacityRegion.entries) {
            gate.configureRegions(factors + (changed to 0f))
            views.forEach { (region, view) ->
                assertEquals(if (region == changed) 0f else factors.getValue(region), transition(view), 0.001f)
            }
            gate.configureRegions(factors + (changed to 1f))
            assertEquals(1f, transition(views.getValue(changed)), 0.001f)
        }
        gate.close()
        views.values.forEach { assertEquals(1f, transition(it), 0.001f) }
    }

    @Test fun globalAndLeftComposeOnceWhileRightRemainsIndependent() {
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val left = FrameLayout(context).also(root::addView)
        val row = View(context).also(left::addView)
        val right = View(context).also(root::addView)
        val snapshot = ConfigSnapshot(mapOf("layout_opacity_side" to "50", "layout_opacity_side_enabled" to true,
            "publish_metadata_opacity" to "80", "layout_opacity_left_enabled" to true))
        val gate = LayoutOpacityGate()
        gate.bindRegion(row, LayoutOpacityRegion.LEFT)
        gate.bindRegion(left, LayoutOpacityRegion.LEFT)
        gate.bindRegion(right, LayoutOpacityRegion.RIGHT)
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { it.factor(snapshot) })
        assertEquals(0.8f, transition(left), 0.001f)
        assertEquals(1f, transition(row), 0.001f)
        assertEquals(0.5f, transition(right), 0.001f)
        assertEquals(1f, transition(root), 0.001f)
        val zeroLeft = ConfigSnapshot(snapshot.configuration() + ("publish_metadata_opacity" to "0"))
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { it.factor(zeroLeft) })
        assertEquals(0f, transition(left), 0.001f)
        assertEquals(0.5f, transition(right), 0.001f)
        assertEquals(1f, transition(root), 0.001f)
    }

    @Test fun mixedParentIsRestoredRegardlessOfRegistrationOrder() {
        val context = RuntimeEnvironment.getApplication()
        for (parentFirst in listOf(false, true)) {
            val root = FrameLayout(context)
            val left = View(context).also(root::addView)
            val right = View(context).also(root::addView)
            val gate = LayoutOpacityGate()
            gate.configureRegions(LayoutOpacityRegion.entries.associateWith {
                if (it == LayoutOpacityRegion.LEFT) 0f else 0.87f
            })
            if (parentFirst) gate.bindRegion(root, LayoutOpacityRegion.LEFT)
            gate.bindRegion(left, LayoutOpacityRegion.LEFT)
            gate.bindRegion(right, LayoutOpacityRegion.RIGHT)
            if (!parentFirst) gate.bindRegion(root, LayoutOpacityRegion.LEFT)
            assertEquals(1f, transition(root), 0.001f)
            assertEquals(0f, transition(left), 0.001f)
            assertEquals(0.87f, transition(right), 0.001f)
            gate.bindRegion(root, LayoutOpacityRegion.RIGHT, Any())
            assertEquals(1f, transition(root), 0.001f)
            gate.close()
        }
    }

    @Test fun hundredUnbindAndNullRestoreLatestNativeTransitionNotOne() {
        val view = android.widget.TextView(RuntimeEnvironment.getApplication()).apply {
            text = "host text"; alpha = 0.73f; visibility = View.INVISIBLE
        }
        var clicks = 0
        view.setOnClickListener { clicks++ }
        val gate = LayoutOpacityGate()
        gate.setter.invoke(view, 0.62f)
        gate.bindRegion(view, LayoutOpacityRegion.LEFT)
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { 0.21f })
        assertEquals(0.62f * 0.21f, transition(view), 0.001f)
        gate.setter.invoke(view, gate.alpha(view, 0.38f))
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { it.factor(null) })
        assertEquals(0.38f, transition(view), 0.001f)
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { 0f })
        gate.bindRegion(view, null)
        assertEquals(0.38f, transition(view), 0.001f)
        assertEquals(0.73f, view.alpha, 0.001f)
        assertEquals(View.INVISIBLE, view.visibility)
        assertEquals("host text", view.text.toString())
        view.performClick(); assertEquals(1, clicks)
    }

    @Test fun metadataPendingRowsDeduplicateAndOffKeepsOtherLeftClaims() {
        val context = RuntimeEnvironment.getApplication()
        val left = FrameLayout(context)
        val row = View(context).also(left::addView)
        val other = View(context)
        val metadata = LayoutMetadataOpacityBindings()
        metadata.bind(row, true) // The row exists before LayoutCleanupHook.init.
        val gate = LayoutOpacityGate()
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { 0.65f })
        gate.bindRegion(left, LayoutOpacityRegion.LEFT)
        gate.bindRegion(other, LayoutOpacityRegion.LEFT)
        metadata.attach(gate)
        assertEquals(0.65f, transition(left), 0.001f)
        assertEquals(1f, transition(row), 0.001f)
        metadata.bind(row, false)
        assertEquals(0.65f, transition(left), 0.001f)
        assertEquals(0.65f, transition(other), 0.001f)
        metadata.bind(other, true)
        metadata.bind(other, false) // Same View also has an independent native LEFT claim.
        assertEquals(0.65f, transition(other), 0.001f)
        metadata.close(); gate.close()
        assertEquals(1f, transition(left), 0.001f)
        assertEquals(1f, transition(other), 0.001f)
    }

    @Test fun metadataPendingCanBeCancelledAndDisposePreservesNativeIntent() {
        val view = View(RuntimeEnvironment.getApplication())
        val gate = LayoutOpacityGate()
        gate.setter.invoke(view, 0.72f)
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { 0.5f })
        val metadata = LayoutMetadataOpacityBindings()
        metadata.bind(view, true); metadata.bind(view, false); metadata.attach(gate)
        assertEquals(0.72f, transition(view), 0.001f)
        metadata.bind(view, true)
        gate.setter.invoke(view, gate.alpha(view, 0.34f))
        assertEquals(0.17f, transition(view), 0.001f)
        metadata.close()
        assertEquals(0.34f, transition(view), 0.001f)
        gate.close()
        assertEquals(0.34f, transition(view), 0.001f)
    }

    @Test fun hideFoldersAndExplicitRegionCompatibilityStayIndependent() {
        val left = setOf(LayoutElement.AUTHOR, LayoutElement.DESCRIPTION)
        left.forEach {
            assertEquals(LayoutGroup.SIDE, it.group)
            assertEquals(LayoutOpacityRegion.LEFT, it.opacityRegion)
        }
        listOf(LayoutElement.AVATAR, LayoutElement.FOLLOW, LayoutElement.LIKE, LayoutElement.COMMENT,
            LayoutElement.FAVORITE, LayoutElement.SHARE, LayoutElement.MUSIC,
            LayoutElement.MUSIC_TITLE, LayoutElement.TAGS, LayoutElement.SEARCH_LABEL).forEach {
            assertEquals(LayoutGroup.SIDE, it.group)
            assertEquals(LayoutOpacityRegion.RIGHT, it.opacityRegion)
        }
        assertEquals(LayoutElement.REWARDS, LayoutElement.toolbar("coin"))
        assertEquals(LayoutOpacityRegion.RIGHT, LayoutElement.REWARDS.opacityRegion)
    }

    @Test fun productionTargetResolutionRejectsSharedFeedRootAndSelectsExactLeftSlots() {
        val context = RuntimeEnvironment.getApplication()
        val window = FrameLayout(context)
        val feed = FrameLayout(context).also(window::addView)
        val caption = android.widget.LinearLayout(context).apply { id = 2131368691; orientation = android.widget.LinearLayout.VERTICAL }.also(feed::addView)
        val right = FrameLayout(context).also(feed::addView)
        val resolver = LayoutCleanupHook::class.java.getDeclaredMethod("opacityTarget", View::class.java, LayoutElement::class.java).apply { isAccessible = true }
        assertNull(resolver.invoke(LayoutCleanupHook, feed, LayoutElement.LIKE))
        assertSame(caption, resolver.invoke(LayoutCleanupHook, feed, LayoutElement.DESCRIPTION))
        assertSame(right, resolver.invoke(LayoutCleanupHook, right, LayoutElement.LIKE))
        val author = android.widget.TextView(context).apply { id = 2131397052 }.also(feed::addView)
        assertSame(author, resolver.invoke(LayoutCleanupHook, feed, LayoutElement.AUTHOR))
        feed.removeView(author)
        val wrongType = FrameLayout(context).apply { id = 2131397052 }.also(feed::addView)
        assertNull("nickname ID must resolve to TextView", resolver.invoke(LayoutCleanupHook, feed, LayoutElement.AUTHOR))
        feed.removeView(wrongType); feed.addView(author)
        val gate = LayoutOpacityGate()
        gate.bindRegion(caption, LayoutOpacityRegion.LEFT)
        gate.bindRegion(right, LayoutOpacityRegion.RIGHT)
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { if (it == LayoutOpacityRegion.LEFT) 0f else 0.87f })
        assertEquals(1f, transition(feed), 0.001f)
        assertEquals(0f, transition(caption), 0.001f)
        assertEquals(0.87f, transition(right), 0.001f)
    }

    @Test fun nicknameCaptionAndGeneratedRowsUseMetadataFactorAtGlobalZero() {
        val context = RuntimeEnvironment.getApplication()
        val root = FrameLayout(context)
        val nickname = android.widget.TextView(context).also(root::addView)
        val caption = FrameLayout(context).also(root::addView)
        val nested = View(context).also(caption::addView)
        val standalone = View(context).also(root::addView)
        val nativeTime = android.widget.TextView(context).also(root::addView)
        val right = View(context).also(root::addView)
        val gate = LayoutOpacityGate()
        gate.bindRegion(nickname, LayoutElement.AUTHOR.opacityRegion)
        gate.bindRegion(caption, LayoutElement.DESCRIPTION.opacityRegion)
        gate.bindRegion(nested, LayoutOpacityRegion.LEFT)
        gate.bindRegion(standalone, LayoutOpacityRegion.LEFT)
        gate.bindRegion(nativeTime, LayoutOpacityRegion.RIGHT)
        gate.bindRegion(right, LayoutOpacityRegion.RIGHT)
        val snapshot = ConfigSnapshot(mapOf("layout_opacity_side_enabled" to true,
            "layout_opacity_side" to "0", "publish_metadata_opacity" to "38"))
        gate.configureRegions(LayoutOpacityRegion.entries.associateWith { it.factor(snapshot) })
        assertEquals(0.38f, transition(nickname), 0.001f)
        assertEquals(0.38f, transition(caption) * transition(nested), 0.001f)
        assertEquals(0.38f, transition(standalone), 0.001f)
        assertEquals(0f, transition(nativeTime), 0f)
        assertEquals(0f, transition(right), 0f)
        assertEquals(1f, transition(root), 0f)
        gate.close()
        for (view in listOf(nickname, caption, nested, standalone, nativeTime, right)) assertEquals(1f, transition(view), 0f)
    }

    @Test fun fixedMetadataBridgeAcceptsPendingAndOnlyRunsOnMainThread() {
        val view = View(RuntimeEnvironment.getApplication())
        LayoutCleanupHook.bindMetadataOpacity(view)
        assertEquals(1f, transition(view), 0.001f)
        LayoutCleanupHook.bindMetadataOpacity(view, false)
        var error: Throwable? = null
        Thread { try { LayoutCleanupHook.bindMetadataOpacity(view) } catch (failure: Throwable) { error = failure } }.apply { start(); join() }
        assertTrue(error is IllegalStateException)
        LayoutCleanupHook.bindMetadataOpacity(view, false)
    }
}
