package dev.kyralabs.pingogram.feature.chats.ui.folder

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chats.ui.goldenPath
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The sheet of "Add to folder" (`docs/DESIGN_SYSTEM.md` §6): each folder is a checkbox to screen readers, takes a tap
 * only while it has room, and changes on the theme's springs, at once with reduced motion.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddToFolderSheetTest {
    private val durationScale =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private var choices by mutableStateOf(AddToFolderPreviewData.folders.toImmutableList())
    private val events = mutableListOf<AddToFolderEvent>()

    @Test
    fun `each folder is heard as a checkbox, and only one with room takes a tap`() {
        showSheet()

        folder("Work").assertIsOff().assertIsEnabled().performClick()
        folder("Family").assertIsOn().assertIsNotEnabled()
        folder("News").assertIsOff().assertIsNotEnabled()

        assertEquals(listOf(AddToFolderEvent.Choose(1)), events)
        composeRule.assertAccessible()
    }

    @Test
    fun `a folder that takes the chats turns checked in its place, over several frames`() {
        showSheet()
        val row = folder("Work").fetchSemanticsNode().id

        val animated = framesToSettle { choices = holdingAll("Work") }

        assertEquals(row, folder("Work").assertIsOn().fetchSemanticsNode().id)
        assertTrue("it took $animated frames", animated > 2)
    }

    @Test
    fun `with reduced motion a folder's row changes at once`() {
        durationScale.scaleFactor = 0f
        showSheet()

        val reduced = framesToSettle { choices = holdingAll("Work") }

        assertTrue("it took $reduced frames", reduced <= 1)
    }

    @Test
    fun sheetLight() = captureSheet("sheet", ScreenshotVariant.Light)

    @Test
    fun sheetDark() = captureSheet("sheet", ScreenshotVariant.Dark)

    @Test
    fun sheetAmoled() = captureSheet("sheet", ScreenshotVariant.Amoled)

    @Test
    fun sheetHighContrast() = captureSheet("sheet", ScreenshotVariant.HighContrast)

    @Test
    fun sheetRtl() = captureSheet("sheet", ScreenshotVariant.Rtl)

    @Test
    @Config(qualifiers = NARROW, fontScale = FONT_SCALE_200)
    fun sheetFontScale200() = captureSheet("sheet.fontScale200", ScreenshotVariant.Light)

    private fun folder(title: String) =
        composeRule.onNode(hasText(title) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))

    private fun holdingAll(title: String) =
        choices.map { if (it.title == title) it.copy(room = FolderRoom.Done) else it }.toImmutableList()

    /** How many frames after [change] the color of the first folder's row still changes; it must change at all. */
    private fun framesToSettle(change: () -> Unit): Int {
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        val before = rowColor()
        change()
        composeRule.waitForIdle()
        val seen =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                rowColor()
            }
        composeRule.mainClock.autoAdvance = true
        assertTrue("nothing changed", seen.last() != before)
        return seen.indexOfLast { it != seen.last() } + 1
    }

    /** The color of Work's row below its text, where only its container is. */
    private fun rowColor(): Color {
        val pixels = folder("Work").captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height - 2]
    }

    private fun captureSheet(
        name: String,
        variant: ScreenshotVariant,
    ) {
        showSheet(variant)
        composeRule.onRoot().captureRoboImage(goldenPath(javaClass, "$name.${variant.goldenName}"))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    private fun showSheet(variant: ScreenshotVariant = ScreenshotVariant.Light) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = BottomSheetDefaults.ExpandedShape,
                    color = BottomSheetDefaults.ContainerColor,
                ) {
                    Box(Modifier.padding(top = MaterialTheme.spacing.extraLarge)) {
                        AddToFolderContent(choices, onEvent = { events += it })
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        /** A narrow phone (`docs/TESTING.md`). */
        const val NARROW = "w360dp-h740dp-xxhdpi"

        /** Enough for every spring of the theme to come to rest. */
        const val FRAMES = 90
    }
}
