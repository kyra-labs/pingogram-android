package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.ui.theme.WallpaperColorsTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.wallpaper.ConversationWallpaper
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.bot.ComposerBotButton
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ReplyPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SendAsPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.LocalConversationWallpaper
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of every strip in the composer's bar (`docs/DESIGN_SYSTEM.md` §6 Composer) on a phone 360 dp wide: a reply
 * (in a group with a bot, sending as a channel, where the bar is fullest), a reply that quotes, one to a message of
 * another chat, a text being edited and a photo being edited, whose strip offers "Replace". Each in light, dark,
 * AMOLED, high contrast, right to left, at 200% font, and over a wallpaper that colors the chat, light and dark.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = SMALL_WINDOW)
class ComposerStripScreenshotTest(
    private val strip: String,
) {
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
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @Test
    fun wallpaper() = capture(ScreenshotVariant.Light, "wallpaper", WARM_FILL)

    @Test
    fun wallpaperDark() = capture(ScreenshotVariant.Dark, "wallpaperDark", WARM_FILL)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        wallpaper: Wallpaper? = null,
    ) {
        val (state, typed) = STRIPS.getValue(strip)
        val text = ComposerText(typed)
        composeRule.setContent {
            ScreenshotTheme(variant) {
                OnWallpaper(wallpaper) {
                    ChatScreen(state = state, onEvent = {}, onBack = {}, composerText = text)
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, "$strip.$name"))
    }

    /** The chat over [wallpaper], in its colors; [content] as it is without one. */
    @Composable
    private fun OnWallpaper(
        wallpaper: Wallpaper?,
        content: @Composable () -> Unit,
    ) {
        if (wallpaper == null) return content()
        val conversation = ConversationWallpaper(account = AccountWallpapers(light = wallpaper, dark = wallpaper))
        CompositionLocalProvider(LocalConversationWallpaper provides conversation) {
            WallpaperColorsTheme(
                seed = conversation.forTheme(isDarkTheme()).seed,
                dispatcher = Dispatchers.Unconfined,
                content = content,
            )
        }
    }

    companion object {
        private val WARM_FILL = Wallpaper.Fill(1, persistentListOf(0xB4744B, 0xE8C9A0), rotationDegrees = 45)

        /** A reply in a group whose user sends as a channel, with a bot that takes commands. */
        private val replying: ChatUiState =
            SendAsPreviewData.groupChat.let { chat ->
                val composer = chat.composer as ComposerUiState.Available
                val bar = (ChatPreviewData.replying.composer as ComposerUiState.Available).bar
                chat.copy(composer = composer.copy(bar = bar, bot = ComposerBotButton.Commands))
            }

        private val STRIPS =
            mapOf(
                "reply" to (replying to FormattedText.Empty),
                "quote" to (ReplyPreviewData.quoting to FormattedText.Empty),
                "elsewhere" to (ReplyPreviewData.replyingElsewhere to FormattedText.Empty),
                "editText" to
                    (ChatPreviewData.editing to FormattedText(ChatPreviewData.EDITED_TEXT, persistentListOf())),
                "editPhoto" to (ReplyPreviewData.editingMedia to FormattedText.Empty),
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun strips(): List<Array<Any>> = STRIPS.keys.map { arrayOf(it) }
    }
}

/** A small phone's width, and only as tall as the bar and a few messages need. */
private const val SMALL_WINDOW = "w360dp-h560dp-xxhdpi"
