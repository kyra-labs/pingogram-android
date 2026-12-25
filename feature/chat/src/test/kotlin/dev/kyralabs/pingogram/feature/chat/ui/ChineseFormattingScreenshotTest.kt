package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.ADA
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.bubble
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData.content
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of formatting in a script Google Sans Flex does not draw (`docs/DESIGN_SYSTEM.md` §3.2, Fallbacks): a
 * conversation with one sentence as normal, bold, italic and code messages, in English and then in Chinese, light and
 * dark. The Chinese is the system's font, of which Robolectric has the regular weight alone, as a phone may.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChineseFormattingScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(variant: ScreenshotVariant) {
        composeRule.setContent {
            ScreenshotTheme(variant) { ChatScreen(state = STATE, onEvent = {}, onBack = {}) }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, variant.goldenName))
    }

    private companion object {
        const val ENGLISH = "The night train leaves at nine"
        const val CHINESE = "夜班火车九点出发"

        /** Normal, bold, italic and code, the oldest first. */
        val FORMATS = listOf(null, TextEntityType.Bold, TextEntityType.Italic, TextEntityType.Code)

        val STATE =
            ChatUiState(
                header = ChatPreviewData.privateChat.header,
                composer = ChatPreviewData.canWrite,
                content = content(*(messages(CHINESE, isOutgoing = true) + messages(ENGLISH, isOutgoing = false))),
            )

        /** [text] once in each of [FORMATS], as a group of bubbles, the newest first. */
        fun messages(
            text: String,
            isOutgoing: Boolean,
        ): Array<ChatItem> =
            FORMATS
                .mapIndexed { index, format ->
                    bubble(
                        id = index + if (isOutgoing) FORMATS.size + 1L else 1L,
                        text = text,
                        entities = listOfNotNull(format?.let { TextEntity(0, text.length, it) }),
                        time = if (isOutgoing) "9:46 AM" else "9:45 AM",
                        isOutgoing = isOutgoing,
                        sender = UiText.Plain(if (isOutgoing) "You" else "Ada"),
                        senderId = if (isOutgoing) 0 else ADA,
                        status = OutgoingStatus.Read.takeIf { isOutgoing },
                        position =
                            when (index) {
                                0 -> GroupPosition.First
                                FORMATS.lastIndex -> GroupPosition.Last
                                else -> GroupPosition.Middle
                            },
                    )
                }.reversed()
                .toTypedArray()
    }
}
