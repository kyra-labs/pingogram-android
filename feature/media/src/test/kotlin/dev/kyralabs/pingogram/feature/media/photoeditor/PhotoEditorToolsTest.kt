package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Choosing a ratio or a mode ticks, as a choice in a connected button group does (`docs/DESIGN_SYSTEM.md` §5). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditorToolsTest {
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

    private val events = mutableListOf<PhotoEditorEvent>()
    private val performed = mutableListOf<HapticFeedbackType>()

    @Test
    fun `choosing a ratio ticks`() {
        show()

        composeRule.onNodeWithContentDescription("Ratio Square").performClick()

        assertEquals(listOf(PhotoEditorEvent.ChooseRatio(CropRatio.Square)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), performed)
    }

    @Test
    fun `switching to Draw ticks`() {
        show()

        composeRule.onNodeWithText("Draw").performClick()

        assertEquals(listOf(PhotoEditorEvent.ChooseMode(EditorMode.Draw)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), performed)
    }

    private fun show() {
        val haptics =
            object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                    performed += hapticFeedbackType
                }
            }
        val state = PhotoEditorUiState(sourceAspect = 1.5f)
        composeRule.setContent {
            PingogramTheme {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    Column {
                        CropOptions(state, events::add, enabled = true)
                        Row { ModeToggles(state, events::add, vertical = false) }
                    }
                }
            }
        }
    }
}
