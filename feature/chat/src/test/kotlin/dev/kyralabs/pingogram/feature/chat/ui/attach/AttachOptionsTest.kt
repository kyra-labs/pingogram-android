package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.EXPANDED
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.NARROW
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `the options are tiles of one width in centred rows`() {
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

    @Test
    @Config(qualifiers = EXPANDED)
    fun `at every width the rows are as few as fit and of one length, only the last shorter`() {
        var width by mutableStateOf(BAR_WIDTHS.first().dp)
        setOptions { Modifier.width(width) }
        val count = AttachOption.entries.size

        val lengths =
            BAR_WIDTHS.associateWith { dp ->
                width = dp.dp
                composeRule.waitForIdle()
                val tiles = AttachOption.entries.map { bounds(it) }
                tiles.groupBy { it.top.value.roundToInt() }.toSortedMap().values.map { row ->
                    assertTrue("$dp dp: a row is wider than the bar", row.maxOf { it.right }.value <= dp + PX)
                    row.size
                }
            }

        // Three tiles fit 240 dp and all eight 700 dp; between, where four to seven fit, they make two rows of four.
        assertEquals(listOf(3, 3, 2), lengths[240])
        assertEquals(listOf(4, 4), lengths[320])
        assertEquals(listOf(4, 4), lengths[411])
        assertEquals(listOf(4, 4), lengths[480])
        assertEquals(listOf(4, 4), lengths[544])
        assertEquals(listOf(count), lengths[700])
    }

    @Test
    fun `the options stay in their order, row after row`() {
        setOptions()

        val tiles = AttachOption.entries.map { bounds(it) }
        tiles.zipWithNext { before, after ->
            assertTrue(after.top > before.top || (after.top == before.top && after.left > before.left))
        }
    }

    private fun setOptions(modifier: @Composable () -> Modifier = { Modifier.fillMaxWidth() }) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                AttachOptions(
                    options = AttachOption.entries.toImmutableList(),
                    onPick = { picked += it },
                    modifier = modifier(),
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

        /** Widths of the composer's bar, in dp, up to its widest and one beyond. */
        val BAR_WIDTHS = listOf(240, 320, 411, 480, 544, 700)
    }
}
