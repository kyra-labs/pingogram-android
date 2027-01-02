package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A row's preview accents (`docs/DESIGN_SYSTEM.md` §2.2 "Selected chat row"): typing in `primary`, "Draft:" in
 * `tertiary` and a failed message in `error` at rest, and no color of their own on a selected or open row's container,
 * nor on that of a row in the hand: the line's [RowInk] is `onSecondaryContainer` there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PreviewAccentsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `accents keep their roles at rest`() {
        val (colors, scheme) = accentColors { rememberRowInk() }

        assertEquals(listOf(scheme.primary, scheme.tertiary, scheme.error), colors)
    }

    @Test
    fun `accents turn onSecondaryContainer on a selected or open row`() {
        val (colors, scheme) = accentColors { rememberRowInk(isHighlighted = true) }

        assertEquals(List(ACCENTS) { scheme.onSecondaryContainer }, colors)
    }

    @Test
    fun `accents turn onSecondaryContainer with the container of a row in the hand`() {
        val (colors, scheme) =
            accentColors { rememberRowInk().also { ink -> SideEffect { ink.isOnContainer = true } } }

        assertEquals(List(ACCENTS) { scheme.onSecondaryContainer }, colors)
    }

    /** The accent of a typing, a draft's and a failed message's preview, with the scheme they were drawn in. */
    private fun accentColors(rowInk: @Composable () -> RowInk): Pair<List<Color>, ColorScheme> {
        var colors = emptyList<Color>()
        lateinit var scheme: ColorScheme
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                scheme = MaterialTheme.colorScheme
                val ink = rowInk()
                val typing = previewText(ChatPreview.Action(UiText.Plain("typing…")), false)
                val draft = previewText(ChatPreview.Draft(UiText.Plain("plans")), false)
                val failed = previewText(ChatPreview.Message(null, UiText.Plain("Hi")), true)
                // The typing text and the failed message are their previews' only spans; "Draft:" is the first.
                colors =
                    listOf(typing, draft, failed).map {
                        it
                            .shownIn(ink)
                            .spanStyles
                            .first()
                            .item.color
                            .takeOrElse { ink.text() }
                    }
            }
        }
        composeRule.waitForIdle()
        return colors to scheme
    }

    private companion object {
        const val ACCENTS = 3
    }
}
