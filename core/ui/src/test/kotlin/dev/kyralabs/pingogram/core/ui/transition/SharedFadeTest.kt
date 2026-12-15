package dev.kyralabs.pingogram.core.ui.transition

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [SharedFade]: a photo's two sides leave the shared bounds' own fade out, which draws a side into a buffer for every
 * frame it is translucent; the bubble's side is drawn above the viewer's and fades in the draw phase ([fadedInDraw]),
 * without composing again (`docs/audit/m3-expressive-full-audit-2026-12.md`, MV-01).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SharedFadeTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `only different contents fade through the shared bounds, and the bubble's side is drawn above`() {
        val effects = tween<Float>()

        assertNotSame(EnterTransition.None, SharedFade.Crossfade.enter(effects))
        assertNotSame(ExitTransition.None, SharedFade.Crossfade.exit(effects))
        for (side in listOf(SharedFade.Above, SharedFade.Opaque)) {
            assertSame(side.name, EnterTransition.None, side.enter(effects))
            assertSame(side.name, ExitTransition.None, side.exit(effects))
        }
        assertTrue(SharedFade.Above.zIndexInOverlay > SharedFade.Opaque.zIndexInOverlay)
    }

    @Test
    fun `the bubble's side fades out and back in the draw phase, without composing again`() {
        val state = MutableTransitionState(EnterExitState.Visible)
        var compositions = 0
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val transition = rememberTransition(state, label = "side")
                val side = remember(transition) { sideOf(transition) }
                Box(Modifier.size(SIZE.dp).background(Color.White).testTag(TAG)) {
                    SideEffect { compositions++ }
                    Box(Modifier.fillMaxSize().fadedInDraw(side).background(Color.Red))
                }
            }
        }
        assertEquals(Color.Red, centre())
        composeRule.mainClock.autoAdvance = false

        state.targetState = EnterExitState.PostExit
        val out = List(FRAMES) { advanceAndRead() }
        state.targetState = EnterExitState.Visible
        val back = List(FRAMES) { advanceAndRead() }

        // White shows through more and more as it goes, and the red comes back as it returns.
        assertTrue("never translucent: $out", out.any { it.green in PARTLY })
        assertEquals(Color.White, out.last())
        assertTrue("never translucent: $back", back.any { it.green in PARTLY })
        assertEquals(Color.Red, back.last())
        // Once for each change of its target, never for a frame of the fade.
        assertTrue("composed $compositions times", compositions <= COMPOSITIONS)
    }

    /** A side that comes and goes with [visibility], as the bubble's follows the viewer's. */
    private fun sideOf(visibility: Transition<EnterExitState>): AnimatedVisibilityScope =
        object : AnimatedVisibilityScope {
            override val transition: Transition<EnterExitState> = visibility
        }

    private fun advanceAndRead(): Color {
        composeRule.mainClock.advanceTimeByFrame()
        return centre()
    }

    private fun centre(): Color {
        val pixels = composeRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2]
    }

    private companion object {
        const val TAG = "side"
        const val SIZE = 40

        /** Enough frames for the fast effects spring to settle. */
        const val FRAMES = 40

        /** The first composition and one for each of the two changes of the target. */
        const val COMPOSITIONS = 3
        val PARTLY = 0.1f..0.9f
    }
}
