package dev.kyralabs.pingogram.feature.settings.ui.stickers.create

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** New sticker set's tiles under the finger (`docs/DESIGN_SYSTEM.md` §5): a long press opens the menu and is felt once. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class StickerTilesHapticsTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a long press on a tile opens its menu and vibrates once`() {
        val haptics = RecordingHaptics()
        val events = mutableListOf<NewStickerSetEvent>()
        val state = NewStickerSetPreviewData.stickers.copy(stickers = persistentListOf(CAT))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    Column { StickersStep(state, onEvent = { events += it }) }
                }
            }
        }

        composeRule.onNodeWithContentDescription(CAT.emoji, substring = true).performTouchInput { longClick() }

        assertEquals(listOf(NewStickerSetEvent.OpenMenu(0)), events)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics.played)
    }

    private companion object {
        val CAT = NewStickerSetPreviewData.stickers.stickers.first()
    }
}
