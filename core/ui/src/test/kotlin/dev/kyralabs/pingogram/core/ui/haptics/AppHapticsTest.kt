package dev.kyralabs.pingogram.core.ui.haptics

import android.content.Context
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.theme.PingogramDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Where the app's touch vibrations come from: the theme gives them to everything in it, other windows too. */
@RunWith(RobolectricTestRunner::class)
class AppHapticsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `a dialog and a theme inside the theme have the app's, where Compose's own is the dialog's`() {
        lateinit var app: AppHaptics
        lateinit var ofDialog: AppHaptics
        lateinit var ofDarkTheme: AppHaptics
        lateinit var compose: HapticFeedback
        lateinit var composeOfDialog: HapticFeedback
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                app = LocalAppHaptics.current
                compose = LocalHapticFeedback.current
                PingogramDarkTheme { ofDarkTheme = LocalAppHaptics.current }
                Dialog(onDismissRequest = {}) {
                    ofDialog = LocalAppHaptics.current
                    composeOfDialog = LocalHapticFeedback.current
                }
            }
        }
        composeRule.waitForIdle()

        assertSame(app, ofDarkTheme)
        assertSame(app, ofDialog)
        // Why the app has one of its own; once this fails, Compose's reaches the windows too.
        assertNotSame(compose, composeOfDialog)
    }

    @Test
    @OptIn(ExperimentalMaterial3Api::class)
    fun `Compose's own long press goes through the app's in its window, in a sheet and in a dialog that asks`() {
        val haptics = RecordingHaptics()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppHaptics provides haptics) {
                PingogramTheme(dynamicColor = false) {
                    ToHold("window")
                    PingogramBottomSheet(onDismissRequest = {}) { ToHold("sheet") }
                    Dialog(onDismissRequest = {}) { WindowHaptics { ToHold("dialog") } }
                }
            }
        }

        listOf("window", "sheet", "dialog").forEach(::hold)

        assertEquals(List(3) { HapticFeedbackType.LongPress }, haptics.played)
    }

    @Test
    fun `with Touch vibration off nothing vibrates, and turned on it does, also for a gesture that began before`() {
        val phone = RecordingHaptics()
        var isOn by mutableStateOf(false)
        lateinit var haptics: AppHaptics
        composeRule.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides phone) {
                PingogramTheme(dynamicColor = false, touchVibration = isOn) {
                    haptics = LocalAppHaptics.current
                    ToHold("window")
                }
            }
        }
        val heldOnTo = haptics

        playAll(heldOnTo)
        assertFalse(heldOnTo.isOn)
        assertEquals(emptyList<Any>(), phone.played)

        isOn = true
        composeRule.waitForIdle()
        playAll(heldOnTo)
        assertTrue(heldOnTo.isOn)
        assertEquals(
            listOf(
                HapticFeedbackType.Confirm,
                HapticFeedbackType.GestureThresholdActivate,
                HapticFeedbackType.LongPress,
            ),
            phone.played,
        )
    }

    /** One of Android's effects, one of the app's own (this phone's motor can't play it), and one of Compose's. */
    private fun playAll(haptics: AppHaptics) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        haptics.perform(AppHapticEffect.Threshold)
        hold("window")
    }

    @Composable
    private fun ToHold(tag: String) =
        Box(Modifier.size(48.dp).testTag(tag).combinedClickable(onLongClick = {}, onClick = {}))

    private fun hold(tag: String) {
        composeRule.onNodeWithTag(tag).performTouchInput { longClick() }
        composeRule.waitForIdle()
    }

    @Test
    fun `the theme's vibrates, without a theme nothing does`() {
        val vibrator = shadowOf(context.getSystemService(Vibrator::class.java))
        val primitives = listOf(PRIMITIVE_LOW_TICK, PRIMITIVE_CLICK)
        vibrator.setHasAmplitudeControl(true)
        vibrator.setSupportedPrimitives(primitives)
        primitives.forEach { vibrator.setPrimitiveDurations(it, 12) }
        lateinit var themed: AppHaptics
        lateinit var bare: AppHaptics
        composeRule.setContent {
            bare = LocalAppHaptics.current
            PingogramTheme(dynamicColor = false) { themed = LocalAppHaptics.current }
        }

        bare.perform(AppHapticEffect.Step)
        assertEquals(0, vibrator.primitiveSegmentsInPrimitiveEffects.size)

        themed.perform(AppHapticEffect.Step)
        assertEquals(1, vibrator.primitiveSegmentsInPrimitiveEffects.size)
    }
}
