package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.EXPANDED
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.NARROW
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * The attach menu's options (owner decision 2026-12-04): all in sight in centred rows of tiles of one width, with
 * no "More", on a narrow phone at 200% font scale as on a wide window.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = NARROW)
class AttachOptionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val picked = mutableListOf<AttachOption>()

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `every option shows on a narrow phone at 200 percent, with no More`() {
        setOptions()

        AttachOption.entries.forEach {
            composeRule.onNodeWithContentDescription(string(it.label)).assertIsDisplayed()
        }
        composeRule.onNodeWithContentDescription(string(R.string.chat_more_options)).assertDoesNotExist()
        composeRule.assertAccessible()
        composeRule.onNodeWithContentDescription(string(R.string.attach_checklist)).performClick()

        assertEquals(listOf(AttachOption.Checklist), picked)
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `the options are tiles of one width in rows centred in the sheet`() {
        setOptions()

        val tiles = AttachOption.entries.map { bounds(it) }
        val first = tiles.first()
        tiles.forEach { assertEquals((first.right - first.left).value, (it.right - it.left).value, PX) }
        val width = composeRule.onRoot().getBoundsInRoot().right
        tiles.groupBy { it.top.value.roundToInt() }.values.forEach { row ->
            val start = row.minOf { it.left }
            val end = width - row.maxOf { it.right }
            assertEquals(start.value, end.value, PX)
        }
    }

    @Test
    @Config(qualifiers = EXPANDED)
    fun `on a wide window the options share one row`() {
        setOptions()

        val tops = AttachOption.entries.map { bounds(it).top.value }
        tops.forEach { assertEquals(tops.first(), it, PX) }
    }

    private fun setOptions() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                AttachOptions(
                    options = AttachOption.entries.toImmutableList(),
                    onPick = { picked += it },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun bounds(option: AttachOption): DpRect =
        composeRule.onNodeWithContentDescription(string(option.label)).getBoundsInRoot()

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        /** A pixel at xxhdpi, in dp: bounds are rounded to pixels. */
        const val PX = 0.5f
    }
}
