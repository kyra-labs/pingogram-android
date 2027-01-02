package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A pinned chat in the hand (`docs/DESIGN_SYSTEM.md` §5 "Carried rows"), between its place and the next one: lifted,
 * with the gap open around it. The finger stays down.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedMovesScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun liftedLight() = capture("liftedLight", ScreenshotVariant.Light)

    @Test
    fun liftedDark() = capture("liftedDark", ScreenshotVariant.Dark)

    @Test
    fun liftedCompactRowsLight() =
        capture("liftedCompactRowsLight", ScreenshotVariant.Light, ChatSwipes(compact = true))

    @Test
    fun liftedFontScale200Light() =
        capture("liftedFontScale200Light", ScreenshotVariant.Light, fontScale = FONT_SCALE_200)

    @Test
    fun liftedMediumContrastLight() =
        capture("liftedMediumContrastLight", ScreenshotVariant.Light, contrast = MEDIUM_CONTRAST)

    @Test
    fun liftedMediumContrastDark() =
        capture("liftedMediumContrastDark", ScreenshotVariant.Dark, contrast = MEDIUM_CONTRAST)

    @Test
    fun liftedHighContrastLight() =
        capture("liftedHighContrastLight", ScreenshotVariant.Light, contrast = HIGH_CONTRAST)

    @Test
    fun liftedHighContrastDark() = capture("liftedHighContrastDark", ScreenshotVariant.Dark, contrast = HIGH_CONTRAST)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        variant: ScreenshotVariant,
        swipes: ChatSwipes = ChatSwipes(),
        fontScale: Float = 1f,
        contrast: Float = 0f,
    ) {
        setSystemContrast(contrast)
        val items =
            ChatListPreviewData.items.mapIndexed { index, item -> item.copy(isPinned = index < PINNED) }
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(
                    LocalChatSwipes provides swipes,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    ChatListScreen(
                        state = ChatListUiState(content = ChatListContent.Content(items.toImmutableList(), PINNED)),
                        onEvent = {},
                    )
                }
            }
        }
        composeRule
            .onNode(hasContentDescription("Ada Lovelace,", substring = true) and hasClickAction())
            .performTouchInput {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 1)
                move()
                repeat(STEPS) { moveBy(Offset(0f, height * WAY / STEPS)) }
            }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val PINNED = 4
        const val STEPS = 8

        /** Less than half of a row, so the chat still has its own place. */
        const val WAY = 0.4f
    }
}
