package dev.kyralabs.pingogram.feature.calls.ui.comments

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.calls.R
import dev.kyralabs.pingogram.feature.calls.ui.COMPACT
import dev.kyralabs.pingogram.feature.calls.ui.GroupCallPreviewStates
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A voice chat's comments under the finger: a long press opens a comment's menu and is felt once. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class GroupCallCommentsHapticsTest {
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
    fun `a long press on a comment opens its menu and vibrates once`() {
        val haptics = RecordingHaptics()
        val state = mutableStateOf<GroupCallCommentsUiState>(GroupCallPreviewStates.comments)
        val announcement = mutableStateOf<CommentAnnouncement?>(null)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    GroupCallCommentsPane(state, announcement, onEvent = {})
                }
            }
        }

        // The user's own comment: who may do nothing with a comment gets no menu.
        composeRule.onNodeWithContentDescription("Thanks!", substring = true).performTouchInput { longClick() }

        val delete = composeRule.activity.getString(R.string.group_call_comment_delete)
        composeRule.onNodeWithText(delete).assertIsDisplayed()
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics.played)
    }
}
