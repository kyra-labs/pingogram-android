package dev.kyralabs.pingogram.feature.chat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.BubbleCorners
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaper
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.ThemePalette
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.model.WallpaperImage
import dev.kyralabs.pingogram.core.ui.illustration.LocalIllustrationStill
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.WallpaperColorsTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedMessagesScreen
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageContent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationWallpaper
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.LocalConversationWallpaper
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The pinned messages page next to the conversation (`docs/DESIGN_SYSTEM.md` §13.5 "Pinned messages page"), the same
 * bubbles on both, in each look the user can give them: a photo and a pattern wallpaper, each of the app's own
 * wallpapers, a basic color with wallpaper colors off, dark and AMOLED black, and Chat appearance's text size, corners
 * and tinted group bubbles (vivid in the others). Each case records `<case>.page` and `<case>.chat`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedPageLookScreenshotTest(
    private val case: Look,
) {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun page() =
        capture("page") {
            PinnedMessagesScreen(state = PAGE, onEvent = {}, onBack = {})
        }

    @Test
    fun chat() =
        capture("chat") {
            ChatScreen(state = CHAT, onEvent = {}, onBack = {})
        }

    @OptIn(ExperimentalRoborazziApi::class, ExperimentalCoilApi::class)
    private fun capture(
        screen: String,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            PingogramTheme(
                themeMode = case.themeMode,
                dynamicColor = false,
                palette = case.palette,
                amoled = case.amoled,
                chat = case.chat,
            ) {
                CompositionLocalProvider(
                    LocalIllustrationStill provides true,
                    // Coil shows the sample images at once, in place of TDLib's files.
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides SampleImages,
                    LocalConversationWallpaper provides case.wallpaper,
                ) {
                    // As both routes do: the chat's wallpaper colors around the screen.
                    val seed = case.wallpaper.forTheme(isDarkTheme()).seed
                    WallpaperColorsTheme(seed, dispatcher = Dispatchers.Unconfined, content = content)
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, "${case.name}.$screen"))
    }

    /** A look: the theme, Chat appearance and the chat's Telegram wallpaper, none by default. */
    class Look(
        val name: String,
        val themeMode: ThemeMode = ThemeMode.Light,
        val amoled: Boolean = false,
        val palette: ThemePalette = ThemePalette.Pingogram,
        val chat: ChatAppearance = ChatAppearance(),
        val wallpaper: ConversationWallpaper = ConversationWallpaper(),
    ) {
        override fun toString(): String = name
    }

    companion object {
        private const val SETTLED_MILLIS = 2_000L
        private const val PHOTO_FILE = 1
        private const val PATTERN_FILE = 2
        private const val PATTERN_INTENSITY = 50
        private const val SAMPLE_WIDTH = 270
        private const val SAMPLE_HEIGHT = 600
        private const val DOT_STEP = 30
        private const val DOT_RADIUS = 6f
        private const val SKY = 0xFF6FA8DC.toInt()
        private const val GROUND = 0xFFE6B87A.toInt()
        private const val LARGEST_TEXT = 1.3f

        private val PHOTO = Wallpaper.Photo(1, WallpaperImage(FileRef(PHOTO_FILE, 0)), isBlurred = false)
        private val PATTERN =
            Wallpaper.Pattern(2, WallpaperImage(FileRef(PATTERN_FILE, 0), isVector = true), PATTERN_INTENSITY, false)

        /**
         * The conversation's group sample, each sender's bubbles in a hue of their own so the group bubble colors show,
         * and the page with the same bubbles pinned.
         */
        private val CHAT =
            ChatPreviewData.groupChat.let { chat ->
                val content = chat.content as ChatContent.Content
                chat.copy(content = content.copy(items = content.items.withSenderHues()))
            }
        private val PAGE =
            (CHAT.content as ChatContent.Content).items.let { items ->
                PinnedPageUiState(
                    chatTitle = "Compose Developers",
                    total = items.count { it is ChatItem.Bubble },
                    content = PinnedPageContent.Content(items),
                    canUnpin = true,
                    groupMemberCount = CHAT.groupMemberCount,
                )
            }

        private fun ImmutableList<ChatItem>.withSenderHues(): ImmutableList<ChatItem> {
            val hues = filterIsInstance<ChatItem.Bubble>().map { it.senderId }.distinct()
            return map { item ->
                if (item is ChatItem.Bubble &&
                    !item.isOutgoing
                ) {
                    item.copy(senderHue = hues.indexOf(item.senderId))
                } else {
                    item
                }
            }.toImmutableList()
        }

        private fun wallpaper(shown: Wallpaper) = ConversationWallpaper(AccountWallpapers(light = shown, dark = shown))

        private val LOOKS =
            listOf(
                Look("photo", wallpaper = wallpaper(PHOTO)),
                Look("pattern", wallpaper = wallpaper(PATTERN)),
                Look("noWallpaper", chat = ChatAppearance(wallpaper = ChatWallpaper.None)),
                Look("gray", chat = ChatAppearance(wallpaper = ChatWallpaper.Neutral)),
                Look("mainColor", chat = ChatAppearance(wallpaper = ChatWallpaper.Primary)),
                Look("secondColor", chat = ChatAppearance(wallpaper = ChatWallpaper.Secondary)),
                Look("wallpaperColorsOff", palette = ThemePalette.Green),
                Look("darkPhoto", ThemeMode.Dark, wallpaper = wallpaper(PHOTO)),
                Look("amoledPhoto", ThemeMode.Dark, amoled = true, wallpaper = wallpaper(PHOTO)),
                Look(
                    "chatAppearance",
                    chat =
                        ChatAppearance(
                            textScale = LARGEST_TEXT,
                            bubbleCorners = BubbleCorners.Medium,
                            groupBubbles = GroupBubbles.Tinted,
                        ),
                ),
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun looks(): List<Array<Any>> = LOOKS.map { arrayOf(it) }

        /** A sky-like photo for [PHOTO_FILE], and a grid of dots as the pattern's mask for any other file. */
        @OptIn(ExperimentalCoilApi::class)
        private val SampleImages =
            AsyncImagePreviewHandler { request ->
                if ((request.data as TdlibFileImage).fileId == PHOTO_FILE) photo().asImage() else dots().asImage()
            }

        private fun photo() =
            Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888).also {
                val paint = Paint()
                paint.shader = LinearGradient(0f, 0f, 0f, SAMPLE_HEIGHT.toFloat(), SKY, GROUND, Shader.TileMode.CLAMP)
                Canvas(it).drawPaint(paint)
            }

        private fun dots() =
            Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ALPHA_8).also {
                val canvas = Canvas(it)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (x in 0 until SAMPLE_WIDTH step DOT_STEP) {
                    for (y in 0 until SAMPLE_HEIGHT step DOT_STEP) {
                        canvas.drawCircle(x.toFloat(), y.toFloat(), DOT_RADIUS, paint)
                    }
                }
            }
    }
}
