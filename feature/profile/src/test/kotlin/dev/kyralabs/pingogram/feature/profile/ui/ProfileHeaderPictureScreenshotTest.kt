package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.createBitmap
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.feature.profile.chatinfo.preview.ChatInfoPreviewData
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The header of a profile, a group's and a channel's page with a picture, in light and dark: the photo's big size,
 * sharp and cut to the chat's shape. The picture is drawn here at the size each file has, so a small one shows blurred.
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

    private fun capture(
        name: String,
        header: ProfileHeader,
        variant: ScreenshotVariant,
    ) {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        composeRule.setContent {
            ScreenshotTheme(variant) {
                Box(Modifier.background(profilePageColor()).testTag(HEADER)) {
                    ProfileTopBar(
                        header = header.copy(photo = pictures.photo),
                        scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(HEADER)
            .captureRoboImage("src/test/snapshots/${javaClass.name}.$name.${variant.goldenName}.png")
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
