package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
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
 * `tertiary` and a failed message in `error` at rest, all `onSecondaryContainer` on a selected or open row.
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
        val (colors, scheme) = accentColors(highlighted = false)

        assertEquals(listOf(scheme.primary, scheme.tertiary, scheme.error), colors)
    }

    @Test
    fun `accents turn onSecondaryContainer on a selected or open row`() {
        val (colors, scheme) = accentColors(highlighted = true)

        assertEquals(List(ACCENTS) { scheme.onSecondaryContainer }, colors)
    }

    /** The accent of a typing, a draft's and a failed message's preview, with the scheme they were drawn in. */
    private fun accentColors(highlighted: Boolean): Pair<List<Color>, ColorScheme> {
        var colors = emptyList<Color>()
        lateinit var scheme: ColorScheme
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                scheme = MaterialTheme.colorScheme
                val typing = previewText(ChatPreview.Action(UiText.Plain("typing…")), false, highlighted)
                val draft = previewText(ChatPreview.Draft(UiText.Plain("plans")), false, highlighted)
                val failed = previewText(ChatPreview.Message(null, UiText.Plain("Hi")), true, highlighted)
                // The typing text and the failed message are their previews' only spans; "Draft:" is the first.
                colors =
                    listOf(typing, draft, failed).map {
                        it.styled.spanStyles
                            .first()
                            .item.color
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
