package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.feature.chat.ui.TallMessages.withNewest
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * The menu of a message that fits beside it (`docs/DESIGN_SYSTEM.md` §6 "Message actions"), at the bottom of the
 * window, where the menu below it does not: in every frame all of the copy moves, on the motion scheme's springs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class FittingMessageMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }

    @Test
    fun `it moves into view on the default spatial spring and back on the fast one`() {
        lateinit var motion: MotionScheme
        robot.setScreen(TallMessages.shortPost) { screen ->
            motion = MaterialTheme.motionScheme
            screen()
        }

        robot.hold(robot.rowBounds().center.y)
        val opening = robot.frames().map { it.text!! }
        robot.tapBeside()
        val closing = robot.frames().mapNotNull { it.text }

        val from = opening.first()
        val to = opening.last()
        assertTrue("Up from $from to $to", to < from)
        assertEquals(motion.defaultSpatialSpec<Float>().way(from, to, opening.size), opening.distinct())
        assertEquals(motion.fastSpatialSpec<Float>().way(to, from, closing.size), closing.distinct())
    }

    @Test
    fun `it goes back to where its row is by then`() {
        robot.setScreen(TallMessages.shortPost)
        val row = robot.rowTop()
        robot.hold(robot.rowBounds().center.y)
        val lifted = robot.frames().first().text!!

        // Where the chat is shorter than the screen, a message that arrives pushes the others up.
        robot.update { it.withNewest(ChatPreviewData.bubble(id = 41, "Hello", time = "9:31 AM")) }
        robot.frames()
        assertTrue("Pushed up", robot.rowTop() < row)
        robot.tapBeside()
        val closing = robot.frames().mapNotNull { it.text }

        assertEquals(lifted + robot.rowTop() - row, closing.last(), 1f)
    }

    /** The places on this spec's way from [start] to [end] in as many as [frames], in whole pixels. */
    private fun FiniteAnimationSpec<Float>.way(
        start: Float,
        end: Float,
        frames: Int,
    ): List<Float> {
        val animation = TargetBasedAnimation(this, Float.VectorConverter, initialValue = 0f, targetValue = 1f)
        return List(
            frames,
        ) { start + ((end - start) * animation.getValueFromNanos(it * FRAME)).roundToInt() }.distinct()
    }

    private companion object {
        /** A frame of the test's clock, in nanoseconds. */
        const val FRAME = 16_000_000L
    }
}
