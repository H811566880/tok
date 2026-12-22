package io.github.meiyongai.toki.hook

import android.app.Activity
import android.graphics.Insets
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28, 30, 35])
class BottomSafeAreaTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun input(navigationBottom: Int = 48, imeBottom: Int = 0): WindowInsets {
        if (Build.VERSION.SDK_INT < 29) {
            return ReflectionHelpers.callConstructor(
                WindowInsets::class.java,
                ReflectionHelpers.ClassParameter.from(Rect::class.java, Rect(0, 24, 0, imeBottom)),
            ).also {
                ReflectionHelpers.setField(it, "mStableInsets", Rect(0, 24, 0, navigationBottom))
                ReflectionHelpers.setField(it, "mStableInsetsConsumed", false)
            }
        }
        val builder = WindowInsets.Builder()
            .setSystemWindowInsets(Insets.of(0, 24, 0, imeBottom))
            .setStableInsets(Insets.of(0, 24, 0, navigationBottom))
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setInsets(WindowInsets.Type.navigationBars(), Insets.NONE)
                .setInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigationBottom))
                .setVisible(WindowInsets.Type.navigationBars(), false)
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeBottom))
                .setVisible(WindowInsets.Type.ime(), imeBottom > 0)
        }
        return builder.build()
    }

    @Test fun hiddenNavigationLiftsBarOnlyAndRestoresHostTranslation() {
        val bar = FrameLayout(context)
        bar.layoutParams = FrameLayout.LayoutParams(300, 100)
        var enabled = true
        val safeArea = BottomSafeArea(bar, { enabled }, { input() })
        val reserve = 48 + (24 * context.resources.displayMetrics.density).toInt()

        safeArea.applyNow()
        assertEquals(-reserve.toFloat(), bar.translationY, 0f)
        assertEquals(reserve, safeArea.appliedOffset)
        assertEquals(300, bar.layoutParams.width)
        assertEquals(100, bar.layoutParams.height)

        // 宿主自身动画或滚动改变 translationY 时，安全抬高量仍只叠加一次。
        bar.translationY = 7f
        safeArea.applyNow()
        assertEquals(7f - reserve, bar.translationY, 0f)

        enabled = false
        safeArea.refresh()
        assertEquals(7f, bar.translationY, 0f)
        assertEquals(0, safeArea.appliedOffset)
    }

    @Test fun keyboardUsesHostPositionWithoutExtraLift() {
        val bar = FrameLayout(context)
        var insets = input(imeBottom = 300)
        val safeArea = BottomSafeArea(bar, { true }, { insets })
        val reserve = 48 + (24 * context.resources.displayMetrics.density).toInt()

        safeArea.applyNow()
        assertEquals(0f, bar.translationY, 0f)
        assertEquals(0, safeArea.appliedOffset)

        insets = input()
        safeArea.applyNow()
        assertEquals(-reserve.toFloat(), bar.translationY, 0f)

        insets = input(imeBottom = 300)
        safeArea.applyNow()
        assertEquals(0f, bar.translationY, 0f)
    }

    @Test fun bottomControlsClearTheWholeCapsuleAndRestoreForKeyboard() {
        val control = FrameLayout(context)
        var insets = input()
        val safeArea = BottomSafeArea(control, { true }, { insets }, additionalClearance = { 120 })
        val reserve = 48 + (24 * context.resources.displayMetrics.density).toInt() + 120

        safeArea.applyNow()
        assertEquals(-reserve.toFloat(), control.translationY, 0f)

        insets = input(imeBottom = 300)
        safeArea.applyNow()
        assertEquals(0f, control.translationY, 0f)

        insets = input()
        safeArea.applyNow()
        assertEquals(-reserve.toFloat(), control.translationY, 0f)
        safeArea.close()
        assertEquals(0f, control.translationY, 0f)
    }

    @Test fun visibleNavigationControlsClearOnlyTheCapsule() {
        val control = FrameLayout(context)
        var insets: WindowInsets? = input()
        var hidden = false
        val safeArea = BottomSafeArea(
            control,
            { true },
            { insets },
            additionalClearance = { 120 },
            systemClearance = { hidden },
        )

        safeArea.applyNow()
        assertEquals(-120f, control.translationY, 0f)
        assertEquals(120, safeArea.appliedOffset)

        insets = null
        safeArea.applyNow()
        assertEquals(-120f, control.translationY, 0f)

        insets = input()
        hidden = true
        safeArea.applyNow()
        val hiddenReserve = 48 + (24 * context.resources.displayMetrics.density).toInt() + 120
        assertEquals(-hiddenReserve.toFloat(), control.translationY, 0f)

        hidden = false
        safeArea.applyNow()
        assertEquals(-120f, control.translationY, 0f)

        safeArea.close()
        assertEquals(0f, control.translationY, 0f)
    }

    @Test fun closeAndDetachRestoreHostPosition() {
        val bar = FrameLayout(context)
        val safeArea = BottomSafeArea(bar, { true }, { input() })

        safeArea.applyNow()
        safeArea.onViewDetachedFromWindow(bar)
        assertEquals(0f, bar.translationY, 0f)

        safeArea.applyNow()
        safeArea.close()
        assertEquals(0f, bar.translationY, 0f)
    }

    @Test fun safeBottomUsesStableNavigationOrMinimumWhenHidden() {
        assertEquals(48, BottomSafeArea.safeBottomInset(input(), context))

        val minimum = (12 * context.resources.displayMetrics.density).toInt()
        assertEquals(minimum, BottomSafeArea.safeBottomInset(input(navigationBottom = 0), context))
    }

    @Test fun controlClearsActualCapsuleTopWithoutOverLifting() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val root = FrameLayout(activity)
        val control = FrameLayout(activity)
        root.addView(control, FrameLayout.LayoutParams(100, 100))
        activity.setContentView(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 400, 800)
        var limit: Int? = 400
        var insets = input()
        val safeArea = BottomSafeArea(
            control,
            { true },
            { insets },
            bottomLimit = { limit },
            // Mirrors getLocationOnScreen: the current position already contains our translation.
            screenBottom = { (600 + control.translationY).toInt() },
        )
        try {
            safeArea.applyNow()
            assertEquals(-200f, control.translationY, 0f)
            assertEquals(200, safeArea.appliedOffset)

            // Stable while the capsule stays put.
            safeArea.applyNow()
            assertEquals(-200f, control.translationY, 0f)

            // The host replaced our translated value: the old 200px offset is no
            // longer present in screenBottom and must not be added a second time.
            control.translationY = 10f
            safeArea.applyNow()
            assertEquals(-200f, control.translationY, 0f)
            assertEquals(210, safeArea.appliedOffset)
            safeArea.applyNow()
            assertEquals(-200f, control.translationY, 0f)

            // A lower capsule needs only the distance from the host position to the new top.
            limit = 450
            safeArea.applyNow()
            assertEquals(-150f, control.translationY, 0f)
            safeArea.applyNow()
            assertEquals(-150f, control.translationY, 0f)

            // Already clear: never lift or clip text unnecessarily.
            limit = 700
            safeArea.applyNow()
            assertEquals(10f, control.translationY, 0f)
            assertEquals(0, safeArea.appliedOffset)

            limit = 400
            insets = input(imeBottom = 300)
            safeArea.applyNow()
            assertEquals(10f, control.translationY, 0f)

            insets = input()
            limit = null
            safeArea.applyNow()
            assertEquals(10f, control.translationY, 0f)
        } finally {
            safeArea.close()
            controller.pause().stop().destroy()
        }
    }

    @Test fun sharedLimitPreservesSpacingBetweenProgressAndMetadata() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup().visible()
        val activity = controller.get()
        val root = FrameLayout(activity)
        val progress = FrameLayout(activity)
        val metadata = FrameLayout(activity)
        root.addView(progress, FrameLayout.LayoutParams(100, 20))
        root.addView(metadata, FrameLayout.LayoutParams(100, 40))
        activity.setContentView(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 400, 800)
        val capsuleTop = 400
        lateinit var progressArea: BottomSafeArea
        lateinit var metadataArea: BottomSafeArea
        fun limit(ownerBottom: Int): Int {
            val hostBottoms = listOf(progressArea.hostScreenBottom(), metadataArea.hostScreenBottom())
            val sharedOffset = (hostBottoms.max() - capsuleTop).coerceAtLeast(0)
            return ownerBottom - sharedOffset
        }
        progressArea = BottomSafeArea(
            progress, { true }, { input() },
            bottomLimit = ::limit,
            screenBottom = { (600 + progress.translationY).toInt() },
        )
        metadataArea = BottomSafeArea(
            metadata, { true }, { input() },
            bottomLimit = ::limit,
            screenBottom = { (560 + metadata.translationY).toInt() },
        )
        try {
            progressArea.applyNow()
            metadataArea.applyNow()
            // preDraw 会逐个刷新控件；第二轮仍必须共用 200px，不能累积或漂移。
            progressArea.applyNow()
            metadataArea.applyNow()
            assertEquals(-200f, progress.translationY, 0f)
            assertEquals(-200f, metadata.translationY, 0f)
            assertEquals(40, (600 + progress.translationY).toInt() -
                (560 + metadata.translationY).toInt())

            // 宿主覆盖两个 translation 后，旧偏移不能再次进入共享距离。
            progress.translationY = 10f
            metadata.translationY = 10f
            progressArea.applyNow()
            metadataArea.applyNow()
            progressArea.applyNow()
            metadataArea.applyNow()
            assertEquals(-200f, progress.translationY, 0f)
            assertEquals(-200f, metadata.translationY, 0f)
            assertEquals(210, progressArea.appliedOffset)
            assertEquals(210, metadataArea.appliedOffset)
            assertEquals(40, (600 + progress.translationY).toInt() -
                (560 + metadata.translationY).toInt())
        } finally {
            progressArea.close()
            metadataArea.close()
            controller.pause().stop().destroy()
        }
    }
}
