package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.ui.component.PaneAsWindow
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.profile.chatinfo.preview.ChatInfoPreviewData
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The header of a profile, a group's and a channel's page with a picture, in light and dark: the photo's big size,
 * sharp and cut to the chat's shape; what a press does to that of a person and to a photo of the carousel; and a
 * person's as the page is pulled down. The picture is drawn here at the size each file has, so a small one shows
 * blurred.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfileHeaderPictureScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val pictures = HeaderPictures { _, side -> landscape(side) }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun personLight() = capture("person", ProfilePreviewData.content.header, ScreenshotVariant.Light)

    @Test
    fun personDark() = capture("person", ProfilePreviewData.content.header, ScreenshotVariant.Dark)

    @Test
    fun groupLight() = capture("group", ChatInfoPreviewData.group.header, ScreenshotVariant.Light)

    @Test
    fun groupDark() = capture("group", ChatInfoPreviewData.group.header, ScreenshotVariant.Dark)

    @Test
    fun channelLight() = capture("channel", ChatInfoPreviewData.channel.header, ScreenshotVariant.Light)

    @Test
    fun channelDark() = capture("channel", ChatInfoPreviewData.channel.header, ScreenshotVariant.Dark)

    @Test
    fun pressedLight() = capturePressed(ScreenshotVariant.Light)

    @Test
    fun pressedDark() = capturePressed(ScreenshotVariant.Dark)

    @Test
    fun pulledLight() = capturePulled("pulled.light", ScreenshotVariant.Light)

    @Test
    fun pulledDark() = capturePulled("pulled.dark", ScreenshotVariant.Dark)

    @Test
    fun pulledProfileColor() = capturePulled("pulled.profileColor", ScreenshotVariant.Light, profileColor = 5)

    @Test
    fun pageLight() = capturePage("page.light", ScreenshotVariant.Light)

    @Test
    fun pageDark() = capturePage("page.dark", ScreenshotVariant.Dark)

    @Test
    @Config(fontScale = 2f)
    fun pageFontScale200() = capturePage("page.fontScale200", ScreenshotVariant.Light)

    /** The extra pane beside a chat, whose status bar it shares: the scrim has the page's color there. */
    @Test
    @Config(qualifiers = EXPANDED)
    fun pageInPane() = capturePage("page.pane", ScreenshotVariant.Light, width = 412.dp)

    private fun capture(
        name: String,
        header: ProfileHeader,
        variant: ScreenshotVariant,
    ) {
        show(variant) { Header(header.copy(photo = pictures.photo)) }
        capture(name, variant)
    }

    /** The header's picture and the carousel's second photo, each with a finger on it. */
    private fun capturePressed(variant: ScreenshotVariant) {
        val photo = Photo(persistentListOf(PhotoSize("x", BIG_SIDE, BIG_SIDE, FileRef(HeaderPictures.BIG, 0))), null)
        val photos = ProfilePhotos((1L..4L).map { ProfilePhotoItem(it, photo) }.toImmutableList(), totalCount = 4)
        show(variant) {
            Column {
                Header(ProfilePreviewData.content.header.copy(photo = pictures.photo.copy(id = 1)), onOpenPhoto = {})
                ProfilePhotosCarousel(photos, {}, MaterialTheme.spacing.windowMarginCompact, onOpenPhoto = {})
            }
        }
        listOf("Profile photo of Ada Lovelace", "Profile photo 2 of 4").forEachIndexed { finger, picture ->
            composeRule.onNodeWithContentDescription(picture).performTouchInput { down(finger, center) }
            composeRule.mainClock.advanceTimeBy(SETTLED_MILLIS)
        }
        capture("pressed", variant)
    }

    /** The header pulled half way down the page, then all the way: its picture as wide as the page. */
    private fun capturePulled(
        name: String,
        variant: ScreenshotVariant,
        profileColor: Int = -1,
    ) {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        val emoji = if (profileColor < 0) 0 else PATTERN_EMOJI
        val header = ProfilePreviewData.content.header.copy(profileColor = profileColor, backgroundEmojiId = emoji)
        val page = HeaderPullPage(composeRule, header.copy(photo = pictures.photo.copy(id = 1)), variant)
        page.show()
        page.pullTo(HALF)
        captureNode(HeaderPullPage.PAGE, "$name.half")
        page.drag(page.pull.way * HALF)
        captureNode(HeaderPullPage.PAGE, "$name.open")
    }

    /** The whole page, pulled half open with a finger, and then open. */
    private fun capturePage(
        name: String,
        variant: ScreenshotVariant,
        width: Dp = Dp.Infinity,
    ) {
        val content = ProfilePreviewData.content
        show(variant) {
            PaneAsWindow(Modifier.widthIn(max = width)) {
                ProfileScreen(
                    state = content.copy(header = content.header.copy(photo = pictures.photo.copy(id = 1))),
                    media = ProfilePreviewData.media,
                    onEvent = {},
                    onMediaEvent = {},
                    onBack = {},
                    mediaActions = SharedMediaActions({ _, _ -> }, { _, _ -> }, {}),
                    onOpenPhoto = { _, _ -> },
                )
            }
        }
        val grid = composeRule.onNodeWithTag(PROFILE_GRID_TEST_TAG)
        val picture = composeRule.onNodeWithContentDescription("Profile photo of Ada Lovelace").fetchSemanticsNode()
        grid.performTouchInput {
            down(center)
            moveBy(Offset(0f, viewConfiguration.touchSlop))
            moveBy(Offset(0f, (this.width - picture.boundsInRoot.bottom) * HALF))
        }
        captureNode(HEADER, "$name.half")
        grid.performTouchInput {
            advanceEventTime(SETTLED_MILLIS)
            up()
        }
        captureNode(HEADER, "$name.open")
    }

    @Composable
    private fun Header(
        header: ProfileHeader,
        onOpenPhoto: ((Long) -> Unit)? = null,
    ) = ProfileTopBar(
        header = header,
        scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
        onBack = {},
        onOpenPhoto = onOpenPhoto,
    )

    private fun show(
        variant: ScreenshotVariant,
        content: @Composable () -> Unit,
    ) {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        composeRule.setContent {
            ScreenshotTheme(variant) { Box(Modifier.background(profilePageColor()).testTag(HEADER)) { content() } }
        }
        composeRule.waitForIdle()
    }

    private fun capture(
        name: String,
        variant: ScreenshotVariant,
    ) = captureNode(HEADER, "$name.${variant.goldenName}")

    private fun captureNode(
        tag: String,
        name: String,
    ) {
        composeRule.onNodeWithTag(tag).captureRoboImage("src/test/snapshots/${javaClass.name}.$name.png")
    }

    /** Hills under a low sun with a wood in front, [side] px wide, its thin trunks and rays there to show sharpness. */
    private fun landscape(side: Int): Bitmap {
        val bitmap = createBitmap(side, side)
        val canvas = Canvas(bitmap)
        canvas.scale(side.toFloat(), side.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(SKY)
        paint.color = SUN
        canvas.drawCircle(SUN_X, SUN_Y, SUN_RADIUS, paint)
        paint.strokeWidth = LINE
        repeat(RAYS) {
            canvas.save()
            canvas.rotate(it * FULL_TURN / RAYS, SUN_X, SUN_Y)
            canvas.drawLine(SUN_X, SUN_Y - SUN_RADIUS * RAY_START, SUN_X, SUN_Y - SUN_RADIUS * RAY_END, paint)
            canvas.restore()
        }
        paint.color = HILLS
        canvas.drawCircle(HILL_X, HILL_Y, HILL_RADIUS, paint)
        canvas.drawCircle(1f - HILL_X, HILL_Y + LINE * 2, HILL_RADIUS, paint)
        paint.color = TREES
        repeat(TREE_COUNT) { canvas.drawTree(it, paint) }
        return bitmap
    }

    /** Tree [index] of the wood along the bottom: three branches on a trunk one [LINE] wide. */
    private fun Canvas.drawTree(
        index: Int,
        paint: Paint,
    ) {
        val x = (index + HALF) / TREE_COUNT
        val top = TREE_TOP + (index % 3) * LINE * 3
        drawLine(x, top, x, 1f, paint)
        repeat(BRANCHES) { branch ->
            val y = top + branch * BRANCH_STEP
            val reach = (branch + 1) * LINE * 2
            val path = Path()
            path.moveTo(x, y)
            path.lineTo(x - reach, y + BRANCH_STEP)
            path.lineTo(x + reach, y + BRANCH_STEP)
            path.close()
            drawPath(path, paint)
        }
    }

    private companion object {
        const val HEADER = "header"
        const val BIG_SIDE = 640
        const val SETTLED_MILLIS = 1_000L

        // Test artwork, not theme colors.
        const val SKY = 0xFFFFD9A8.toInt()
        const val SUN = 0xFFD9480F.toInt()
        const val HILLS = 0xFF3B7A57.toInt()
        const val TREES = 0xFF12372A.toInt()

        // Shares of the picture's side.
        const val HALF = 0.5f
        const val LINE = 0.008f
        const val SUN_X = 0.5f
        const val SUN_Y = 0.36f
        const val SUN_RADIUS = 0.13f
        const val HILL_X = 0.2f
        const val HILL_Y = 1.02f
        const val HILL_RADIUS = 0.45f
        const val TREE_TOP = 0.66f
        const val BRANCH_STEP = 0.05f

        const val BRANCHES = 3
        const val TREE_COUNT = 15
        const val RAYS = 24
        const val RAY_START = 1.2f
        const val RAY_END = 1.8f
        const val FULL_TURN = 360f
    }
}
