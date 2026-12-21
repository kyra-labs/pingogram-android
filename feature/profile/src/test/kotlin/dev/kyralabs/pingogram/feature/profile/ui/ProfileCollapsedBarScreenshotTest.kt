package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.component.CallStarter
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.feature.profile.R
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Goldens of the profile's collapsed top bar (`docs/DESIGN_SYSTEM.md` §6, "Profile header"): back, the name, "Call"
 * and "More options" as tonal circles, without a profile color and on a tinted header, in every look the audit asks
 * for; and its buttons pass the accessibility checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfileCollapsedBarScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun amoled() = capture(ScreenshotVariant.Amoled)

    @Test
    fun highContrast() = capture(ScreenshotVariant.HighContrast)

    @Test
    fun rtl() = capture(ScreenshotVariant.Rtl)

    @Test
    fun tintedLight() = capture(ScreenshotVariant.Light, "tintedLight", PROFILE_COLOR)

    @Test
    fun tintedDark() = capture(ScreenshotVariant.Dark, "tintedDark", PROFILE_COLOR)

    @Test
    fun `the collapsed bar's call and more options are named buttons with room to touch`() {
        setCollapsed(ScreenshotVariant.Light)
        val app = RuntimeEnvironment.getApplication()

        composeRule.onNodeWithContentDescription(app.getString(R.string.profile_action_call)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(app.getString(R.string.profile_more_options)).assertIsDisplayed()
        composeRule.assertAccessible()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        profileColor: Int = NO_COLOR,
    ) {
        setCollapsed(variant, profileColor)
        captureScreenRoboImage(
            "src/test/snapshots/dev.kyralabs.pingogram.feature.profile.ui.ProfileCollapsedBarScreenshotTest.$name.png",
        )
    }

    /** The profile of a user who can be called, scrolled until its bar collapsed, where "Call" shows. */
    private fun setCollapsed(
        variant: ScreenshotVariant,
        profileColor: Int = NO_COLOR,
    ) {
        val content = ProfilePreviewData.content
        val state =
            content.copy(
                header = content.header.copy(profileColor = profileColor),
                actions = content.actions.copy(callUserId = content.header.userId),
            )
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalCallStarter provides VoiceCalls) {
                    ProfileScreen(
                        gridState = rememberLazyGridState(),
                        state = state,
                        media = ProfilePreviewData.media,
                        onEvent = {},
                        onMediaEvent = {},
                        onBack = {},
                        mediaActions = SharedMediaActions({ _, _ -> }, { _, _ -> }, {}),
                        onEditContact = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag(PROFILE_GRID_TEST_TAG).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
    }

    /** Every user can get a voice call, none a video call, so "Call" calls at once. */
    private object VoiceCalls : CallStarter {
        override fun call(userId: Long) = Unit

        override fun videoCall(userId: Long) = Unit

        override fun canVideoCall(userId: Long): Flow<Boolean> = flowOf(false)
    }

    private companion object {
        /** A profile color whose hue tints the header. */
        const val PROFILE_COLOR = 7

        /** No profile color: a transparent header. */
        const val NO_COLOR = -1
    }
}
