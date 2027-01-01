package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What the finger feels as it turns "Touch vibration" on and off, with the theme's own player, which the switch
 * silences: one tick each way, and none that the finger didn't ask for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class TouchVibrationSwitchTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** What reaches the phone. */
    private val phone = RecordingHaptics()

    private val events = mutableListOf<AppearanceEvent>()

    /** The saved setting as the page shows it, and as the theme plays by it: each reads it for itself. */
    private var onPage by mutableStateOf(true)
    private var inTheme by mutableStateOf(true)

    private val row
        get() =
            composeRule.onNode(
                hasText(RuntimeEnvironment.getApplication().getString(R.string.settings_touch_vibration)) and
                    isToggleable(),
            )

    private fun setScreen(isOn: Boolean) {
        save(isOn)
        composeRule.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides phone) {
                PingogramTheme(dynamicColor = false, touchVibration = inTheme) {
                    AppearanceScreen(
                        state = AppearanceUiState.Content(AppearanceSettings(touchVibration = onPage)),
                        onEvent = { events += it },
                        onBack = {},
                        pages = AppearancePages({}, {}, {}),
                    )
                }
            }
        }
        row.performScrollTo()
    }

    private fun save(isOn: Boolean) {
        onPage = isOn
        inTheme = isOn
    }

    private fun tap() {
        row.performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `turned on it ticks once, as soon as it is on`() {
        setScreen(isOn = false)

        tap()
        assertEquals(listOf(AppearanceEvent.SetTouchVibration(true)), events)
        assertEquals(emptyList<Any>(), phone.played)

        save(true)
        row.assertIsOn()
        composeRule.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.ToggleOn), phone.played)
    }

    @Test
    fun `turned off it ticks once, at the tap`() {
        setScreen(isOn = true)

        tap()
        assertEquals(listOf(AppearanceEvent.SetTouchVibration(false)), events)
        assertEquals(listOf(HapticFeedbackType.ToggleOff), phone.played)

        save(false)
        row.assertIsOff()
        composeRule.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.ToggleOff), phone.played)
    }

    @Test
    fun `turned on again and again it ticks each time`() {
        setScreen(isOn = false)

        repeat(2) {
            tap()
            save(true)
            composeRule.waitForIdle()
            tap()
            save(false)
            composeRule.waitForIdle()
        }

        val onAndOff = listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff)
        assertEquals(onAndOff + onAndOff, phone.played)
    }

    @Test
    fun `the tick waits for the theme where the page hears of the setting first`() {
        setScreen(isOn = false)
        tap()

        onPage = true
        row.assertIsOn()
        composeRule.waitForIdle()
        assertEquals(emptyList<Any>(), phone.played)

        inTheme = true
        composeRule.waitForIdle()
        assertEquals(listOf(HapticFeedbackType.ToggleOn), phone.played)
    }

    @Test
    fun `turned on while the theme still plays it ticks at the tap alone`() {
        setScreen(isOn = true)
        onPage = false
        row.assertIsOff()

        tap()
        onPage = true
        row.assertIsOn()
        inTheme = false
        composeRule.waitForIdle()
        inTheme = true
        composeRule.waitForIdle()

        assertEquals(listOf(HapticFeedbackType.ToggleOn), phone.played)
    }

    @Test
    fun `a page that opens with it on, or sees it come on from elsewhere, doesn't tick`() {
        setScreen(isOn = true)
        composeRule.waitForIdle()

        save(false)
        composeRule.waitForIdle()
        save(true)
        row.assertIsOn()
        composeRule.waitForIdle()

        assertEquals(emptyList<Any>(), phone.played)
    }
}
