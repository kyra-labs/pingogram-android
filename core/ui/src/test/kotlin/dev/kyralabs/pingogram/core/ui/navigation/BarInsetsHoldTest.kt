package dev.kyralabs.pingogram.core.ui.navigation

import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.DisplayCutoutCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [BarInsetsHold] between a host and its child: while an overlay shows, and until the bars are shown again with their
 * animation ended, the child gets the status, navigation and caption bars as shown and every other inset as it is;
 * otherwise it gets the very insets the window sends.
 */
@RunWith(RobolectricTestRunner::class)
class BarInsetsHoldTest {
    private val host = FrameLayout(ApplicationProvider.getApplicationContext())
    private val child = View(host.context)
    private val applied = mutableListOf<WindowInsets>()
    private val progressed = mutableListOf<WindowInsets>()
    private val hold = BarInsetsHold(host)

    init {
        host.addView(child)
        child.setOnApplyWindowInsetsListener { _, insets -> insets.also { applied += it } }
        child.setWindowInsetsAnimationCallback(
            object : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(
                    insets: WindowInsets,
                    runningAnimations: List<WindowInsetsAnimation>,
                ): WindowInsets = insets.also { progressed += it }
            },
        )
    }

    @Test
    fun `with no overlay, and after one, the child gets the very insets the window sends`() {
        val hidden = insets(barsShown = false)
        host.dispatchApplyWindowInsets(hidden)
        hold.overlaid = true
        hold.overlaid = false
        val shown = insets(barsShown = true)
        host.dispatchApplyWindowInsets(shown)
        val animation = WindowInsetsAnimation(Type.ime(), null, DURATION)
        host.dispatchWindowInsetsAnimationPrepare(animation)
        host.dispatchWindowInsetsAnimationProgress(hidden, listOf(animation))

        assertSame(hidden, applied[0])
        assertSame(shown, applied[1])
        assertSame(hidden, progressed.single())
    }

    @Test
    fun `while an overlay hides the bars, they stay shown and every other inset passes through`() {
        hold.overlaid = true
        val hidden = insets(barsShown = false, ime = IME)
        host.dispatchApplyWindowInsets(hidden)
        val animation = WindowInsetsAnimation(Type.systemBars(), null, DURATION)
        host.dispatchWindowInsetsAnimationPrepare(animation)
        host.dispatchWindowInsetsAnimationProgress(hidden, listOf(animation))

        for (insets in listOf(applied.single(), progressed.single())) {
            val got = WindowInsetsCompat.toWindowInsetsCompat(insets)
            val sent = WindowInsetsCompat.toWindowInsetsCompat(hidden)
            assertBarsShown(got)
            for (type in PASSED_TYPES) {
                assertEquals(sent.getInsets(type), got.getInsets(type))
                assertEquals(sent.isVisible(type), got.isVisible(type))
            }
            assertEquals(sent.displayCutout, got.displayCutout)
        }
    }

    @Test
    fun `an overlay closing while the bars are hidden holds them until they are shown and their animation ended`() {
        hold.overlaid = true
        host.dispatchApplyWindowInsets(insets(barsShown = false))
        hold.overlaid = false
        host.dispatchApplyWindowInsets(insets(barsShown = false))
        // The viewer leaves and shows the bars: they animate in.
        val animation = WindowInsetsAnimation(Type.systemBars(), null, DURATION)
        host.dispatchWindowInsetsAnimationPrepare(animation)
        host.dispatchApplyWindowInsets(insets(barsShown = true))
        host.dispatchWindowInsetsAnimationProgress(insets(barsShown = false), listOf(animation))
        host.dispatchWindowInsetsAnimationEnd(animation)
        val after = insets(barsShown = false)
        host.dispatchApplyWindowInsets(after)

        applied.dropLast(1).forEach { assertBarsShown(WindowInsetsCompat.toWindowInsetsCompat(it)) }
        assertBarsShown(WindowInsetsCompat.toWindowInsetsCompat(progressed.single()))
        assertSame(after, applied.last())
    }

    @Test
    fun `an IME animation does not keep the hold once the overlay closed with the bars shown`() {
        hold.overlaid = true
        val ime = WindowInsetsAnimation(Type.ime(), null, DURATION)
        host.dispatchWindowInsetsAnimationPrepare(ime)
        host.dispatchApplyWindowInsets(insets(barsShown = true, ime = IME))
        hold.overlaid = false
        val hidden = insets(barsShown = false)
        host.dispatchApplyWindowInsets(hidden)

        assertSame(hidden, applied.last())
    }

    private fun assertBarsShown(insets: WindowInsetsCompat) {
        assertEquals(STATUS_BAR, insets.getInsets(Type.statusBars()))
        assertEquals(NAVIGATION_BAR, insets.getInsets(Type.navigationBars()))
        assertTrue(insets.isVisible(Type.statusBars()))
        assertTrue(insets.isVisible(Type.navigationBars()))
    }

    private companion object {
        const val DURATION = 250L
        const val IME = 600
        val STATUS_BAR = Insets.of(0, 63, 0, 0)
        val NAVIGATION_BAR = Insets.of(0, 0, 0, 48)
        val GESTURES = Insets.of(30, 0, 30, 0)
        val PASSED_TYPES =
            listOf(
                Type.ime(),
                Type.displayCutout(),
                Type.systemGestures(),
                Type.mandatorySystemGestures(),
                Type.tappableElement(),
            )

        /** A phone's insets with the bars [barsShown] or hidden, and the keyboard [ime] pixels tall. */
        fun insets(
            barsShown: Boolean,
            ime: Int = 0,
        ): WindowInsets =
            checkNotNull(
                WindowInsetsCompat
                    .Builder()
                    .setInsets(Type.statusBars(), if (barsShown) STATUS_BAR else Insets.NONE)
                    .setInsetsIgnoringVisibility(Type.statusBars(), STATUS_BAR)
                    .setVisible(Type.statusBars(), barsShown)
                    .setInsets(Type.navigationBars(), if (barsShown) NAVIGATION_BAR else Insets.NONE)
                    .setInsetsIgnoringVisibility(Type.navigationBars(), NAVIGATION_BAR)
                    .setVisible(Type.navigationBars(), barsShown)
                    .setInsets(Type.tappableElement(), if (barsShown) NAVIGATION_BAR else Insets.NONE)
                    .setInsets(Type.ime(), Insets.of(0, 0, 0, ime))
                    .setVisible(Type.ime(), ime > 0)
                    .setInsets(Type.systemGestures(), GESTURES)
                    .setInsets(Type.mandatorySystemGestures(), NAVIGATION_BAR)
                    .setDisplayCutout(DisplayCutoutCompat(Rect(0, STATUS_BAR.top, 0, 0), null))
                    .build()
                    .toWindowInsets(),
            )
    }
}
