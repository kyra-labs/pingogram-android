package dev.kyralabs.pingogram.feature.calls.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.testing.assertStacked
import dev.kyralabs.pingogram.core.testing.withTexts
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.calls.R
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The two buttons of a call's and a group call's question for the microphone stand one above the other where their
 * labels don't fit side by side, at the normal font size.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MicrophoneButtonsTest {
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
    fun `answering a call has Continue above Decline`() =
        assertStacks(primary = R.string.call_continue, secondary = R.string.call_decline) {
            CallScreen(CallPreviewStates.microphone.copy(isAnswering = true), {}, {}, {}, {})
        }

    @Test
    fun `a call Android no longer asks for has Open settings above Not now`() =
        assertStacks(primary = R.string.call_open_settings, secondary = R.string.call_not_now) {
            CallScreen(CallPreviewStates.microphone.copy(canAsk = false), {}, {}, {}, {})
        }

    @Test
    fun `a group call has Continue above Not now`() =
        assertStacks(primary = R.string.call_continue, secondary = R.string.call_not_now) {
            GroupCallScreen(GroupCallPreviewStates.microphone, {}, {}, {}, {})
        }

    /** Shows [content] with labels of the test's own for the two buttons, too long for one line. */
    private fun assertStacks(
        primary: Int,
        secondary: Int,
        content: @Composable () -> Unit,
    ) {
        val texts = mapOf(primary to LONG_PRIMARY, secondary to LONG_SECONDARY)
        composeRule.setContent {
            CompositionLocalProvider(LocalResources provides composeRule.activity.resources.withTexts(texts)) {
                PingogramTheme(dynamicColor = false) { content() }
            }
        }

        composeRule.assertStacked(LONG_PRIMARY, LONG_SECONDARY)
    }

    private companion object {
        const val LONG_PRIMARY = "Go on with the call now, and let the others hear me as soon as I join"
        const val LONG_SECONDARY = "Leave it as it is for today, and ask me about it again next week"
    }
}
