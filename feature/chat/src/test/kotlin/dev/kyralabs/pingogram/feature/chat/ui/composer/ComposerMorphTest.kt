package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.RecompositionCounter
import dev.kyralabs.pingogram.feature.chat.ui.SendWait
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordModeUiState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/**
 * The microphone turning into send as typing starts (owner, after 2.2.0): the pill keeps its width in every frame of
 * the morph, the first letter recomposes only the button and the field, never the composer's row, and the morph
 * recomposes nothing between its start and end. A button shows in every frame, also as sending empties the field and
 * as a slow mode's wait comes and goes. Goldens of both states.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerMorphTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val counter = RecompositionCounter()
    private val text = ComposerText()
    private var shown by mutableStateOf(false)
    private var wait by mutableStateOf<SendWait?>(null)
    private var primary = Color.Unspecified

    private val composer =
        ComposerUiState.Available(
            canSchedule = true,
            attachOptions = persistentListOf(AttachOption.Gallery, AttachOption.Camera),
        )

    private fun setComposer() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                primary = MaterialTheme.colorScheme.primary
                if (shown) {
                    ChatBottomBar(
                        composer = composer,
                        text = text,
                        onSend = { text.state.edit { replace(0, length, "") } },
                        onFocusChanged = {},
                        recordMode = RecordModeUiState(wait = wait),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        counter.start()
        shown = true
        repeat(FRAMES) { frame() }
        counter.reset()
    }

    private fun typeFirstLetter() {
        text.state.edit { append("H") }
        Snapshot.sendApplyNotifications()
    }

    private fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun pillWidth(): Int =
        composeRule
            .onNodeWithTag(COMPOSER_FIELD_TEST_TAG)
            .fetchSemanticsNode()
            .boundsInRoot.width
            .toInt()

    private fun microphone() =
        composeRule.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.voice_record))

    private fun sendButton() = composeRule.onNodeWithTag(SEND_BUTTON_TEST_TAG)

    private fun waitButton() = composeRule.onNodeWithTag(SEND_WAIT_BUTTON_TEST_TAG)

    private fun SemanticsNodeInteraction.slot(): IntRect = fetchSemanticsNode().boundsInRoot.roundToIntRect()

    /** What the round button's [slot] shows now. */
    private fun face(slot: IntRect): Face {
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        // The button is round, so its slot's corner is the bar.
        val bar = pixels[slot.left, slot.top]
        val middle = slot.deflate(slot.width / 4)
        return Face(
            button = slot.pixels().count { (x, y) -> pixels[x, y].isOffBy(BUTTON_CONTRAST, bar) },
            icon = middle.pixels().count { (x, y) -> pixels[x, y].isOffBy(ICON_CONTRAST, primary) },
        )
    }

    private fun assertButtonAndIcon(frames: List<Face>) {
        val (button, icon) = frames.first()
        assertTrue("$frames", frames.all { it.button > button * WHOLE && it.icon > icon / 2 })
    }

    /** What [slot] shows before [change] and in every frame of the morph that follows. */
    private fun everyFrame(
        slot: IntRect,
        change: () -> Unit,
    ): List<Face> {
        val before = face(slot)
        change()
        return listOf(before) +
            List(FRAMES) {
                frame()
                face(slot)
            }
    }

    @Test
    fun `the pill keeps its width in every frame as the microphone turns into send`() {
        setComposer()
        val before = pillWidth()

        typeFirstLetter()
        val widths =
            List(FRAMES) {
                frame()
                pillWidth()
            }

        assertEquals("pill widths per frame: $widths", setOf(before), widths.toSet())
    }

    @Test
    fun `the first letter recomposes only the button and the field, and the morph no frame in between`() {
        setComposer()

        typeFirstLetter()
        repeat(FRAMES) { frame() }

        // Without the suffix Kotlin adds to functions that take inline classes ("ComposerField-E1AOrGg").
        val recomposed = counter.recomposedOwnFunctions.map { it.substringAfterLast('.').substringBefore('-') }.toSet()
        assertTrue("recomposed: $recomposed", recomposed.all { it in BUTTON_AND_FIELD })
        assertTrue("recomposed: ${counter.recomposedOwnFunctions}", "Composer" !in recomposed)
        val slot = counter.recomposedOwnFunctions.count { it.endsWith(".SendOrRecord") }
        assertTrue("SendOrRecord recomposed $slot times", slot <= MORPH_RECOMPOSITIONS)
    }

    @Test
    fun `the whole button and an icon show in every frame as the microphone turns into send`() {
        setComposer()

        val frames = everyFrame(microphone().slot(), ::typeFirstLetter)

        assertButtonAndIcon(frames)
        sendButton().assertExists()
    }

    @Test
    fun `the whole button and an icon show in every frame as sending empties the field`() {
        text.state.edit { append("H") }
        setComposer()

        val frames = everyFrame(sendButton().slot()) { sendButton().performClick() }

        assertButtonAndIcon(frames)
        microphone().assertExists()
    }

    @Test
    fun `a button shows in every frame as a slow mode's wait comes and goes`() {
        setComposer()
        val slot = microphone().slot()

        val coming = everyFrame(slot) { composeRule.runOnUiThread { wait = WAIT } }
        waitButton().assertExists()
        val going = everyFrame(slot) { composeRule.runOnUiThread { wait = null } }
        microphone().assertExists()

        // Two colors, so nothing lies behind them: midway both are small and see-through, but never gone.
        listOf(coming, going).forEach { frames ->
            assertTrue("$frames", frames.all { it.button > frames.first().button / 2 })
        }
    }

    @Test
    fun `empty, with the microphone`() = capture("empty")

    @Test
    fun `one letter, with send`() {
        text.state.edit { append("H") }
        capture("oneLetter")
    }

    private fun capture(name: String) {
        captureRoboImage(goldenPath(javaClass, name)) {
            PingogramTheme(dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    ChatBottomBar(composer = composer, text = text, onSend = {}, onFocusChanged = {})
                }
            }
        }
    }

    /** How many pixels of its slot the round button covers, and how many in its middle are its icon. */
    private data class Face(
        val button: Int,
        val icon: Int,
    )

    private companion object {
        const val FRAMES = 30

        /** How far a color channel is from the bar's where the button is, whose waiting container is quiet. */
        const val BUTTON_CONTRAST = 0.05f

        /** How far it is from the button's where its icon is; a pressed button's state layer stays below this. */
        const val ICON_CONTRAST = 0.15f

        /** How much of the resting button a whole one has at least: its icon is as light as the bar, so counts vary. */
        const val WHOLE = 0.9f

        val WAIT = SendWait(TestTimeSource().markNow() + 20.seconds, 30)

        fun IntRect.pixels(): List<Pair<Int, Int>> =
            (top until bottom).flatMap { y -> (left until right).map { it to y } }

        fun Color.isOffBy(
            contrast: Float,
            other: Color,
        ): Boolean = maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) > contrast

        /** The showing changing, then each button joining and leaving the composition as the morph starts and ends. */
        const val MORPH_RECOMPOSITIONS = 3

        /** The button's slot and buttons, the pill and its field, and what draws inside them. */
        val BUTTON_AND_FIELD =
            setOf(
                "ComposerAction",
                "SendOrRecord",
                "MorphLayer",
                "SendButton",
                "RecordButton",
                "ComposerPill",
                "ComposerField",
                // The field's decoration: the pill around the text.
                "Decoration",
                "ComposerPillRow",
                "Appearing",
                "AttachButton",
                "PanelButton",
            )
    }
}
