package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSpeed
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The playback speed chip ([SpeedChip]): a single button with a 48 dp touch target that takes no more room
 * in the layout than the chip itself, and changes the speed once per tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SpeedChipTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var changes = 0

    private val haptics = RecordingHaptics()

    private var neighbourTaps = 0

    @Test
    fun `the chip is a 48 dp touch target and one button, and takes no more room than the chip`() {
        setChip()

        composeRule
            .onNodeWithContentDescription(normalSpeed())
            .assertTouchHeightIsEqualTo(MIN_TOUCH_TARGET)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule
            .onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(CHIP)), useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.assertAccessible()
        val height = composeRule.onNodeWithTag(CHIP, useUnmergedTree = true).getUnclippedBoundsInRoot().height
        assertTrue("$height", height <= CHIP_HEIGHT)
    }

    @Test
    fun `a tap changes the speed once, with one tick`() {
        setChip()

        composeRule.onNodeWithContentDescription(normalSpeed()).performClick()

        assertEquals(1, changes)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
    }

    @Test
    fun `a tap just above the chip changes the speed rather than reaching the control above it`() {
        setChip()

        composeRule.onNodeWithTag(CHIP, useUnmergedTree = true).performTouchInput {
            click(Offset(centerX, -JUST_ABOVE.toPx()))
        }

        assertEquals(1, changes)
        assertEquals(0, neighbourTaps)
    }

    private fun setChip() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                // A control right above the chip, as the waveform above it in a voice message: a tap in the chip's
                // target, outside the chip, must reach the chip rather than this neighbour.
                Column(Modifier.padding(MIN_TOUCH_TARGET)) {
                    Box(
                        Modifier
                            .size(MIN_TOUCH_TARGET)
                            .clickable { neighbourTaps++ }
                            .semantics { contentDescription = NEIGHBOUR },
                    )
                    Box(Modifier.testTag(CHIP)) {
                        CompositionLocalProvider(*haptics.provided()) {
                            SpeedChip(
                                visible = true,
                                speed = PlaybackSpeed.Normal,
                                onChange = { changes++ },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun normalSpeed(): String = RuntimeEnvironment.getApplication().getString(R.string.content_speed_normal)

    private companion object {
        const val CHIP = "chip"

        const val NEIGHBOUR = "Waveform"

        /** Material's minimum touch target. */
        val MIN_TOUCH_TARGET = 48.dp

        /** The height of Material's suggestion chip. */
        val CHIP_HEIGHT = 32.dp

        /** Inside the 48 dp target, outside the 32 dp chip: (48 - 32) / 2 = 8 dp above and below it. */
        val JUST_ABOVE = 6.dp
    }
}
