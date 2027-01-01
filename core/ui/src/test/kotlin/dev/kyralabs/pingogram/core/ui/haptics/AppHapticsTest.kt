package dev.kyralabs.pingogram.core.ui.haptics

import android.content.Context
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.window.Dialog
import dev.kyralabs.pingogram.core.ui.component.ComponentActivityRegistration
import dev.kyralabs.pingogram.core.ui.theme.PingogramDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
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
