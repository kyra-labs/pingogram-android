package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The composer's link preview strip: what screen readers hear, its close button and its place in the bar. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerLinkStripTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var removed = 0

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { content() } }
    }

    private fun showStrip(strip: ComposerLinkStrip = STRIP) = show { ComposerLinkStripRow(strip, { removed++ }) }

    private fun string(
        id: Int,
        vararg args: Any,
    ) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun strip(name: String) =
        composeRule.onNodeWithContentDescription(string(R.string.composer_link_preview, name))

    private fun removeButton() = composeRule.onNodeWithContentDescription(string(R.string.composer_link_preview_remove))

    @Test
    fun `screen readers hear that it is a link preview, with the title`() {
        showStrip()

        strip(STRIP.title).assertIsDisplayed()
    }

    @Test
    fun `without a title screen readers hear the site`() {
        showStrip(STRIP.copy(title = ""))

        strip(STRIP.site).assertIsDisplayed()
    }

    @Test
    fun `the close button removes the preview and is accessible`() {
        showStrip()

        removeButton().performClick()

        assertEquals(1, removed)
        composeRule.assertAccessible()
    }

    @Test
    fun `the strip is not announced by itself`() {
        show { Bar() }

        val nodes = generateSequence(strip(STRIP.title).fetchSemanticsNode()) { it.parent }.toList()

        assertFalse(nodes.any { SemanticsProperties.LiveRegion in it.config })
    }

    @Test
    fun `the reply strip is above the link strip`() {
        show { Bar() }

        val reply = composeRule.onNodeWithText(SENDER).fetchSemanticsNode().boundsInRoot
        val link = strip(STRIP.title).fetchSemanticsNode().boundsInRoot

        assertTrue("reply $reply, link $link", reply.bottom <= link.top)
    }

    @Composable
    private fun Bar() {
        ChatBottomBar(
            composer =
                ComposerUiState.Available(
                    canSchedule = true,
                    bar = ComposerBar.Reply(1, UiText.Plain(SENDER), UiText.Plain("Is the meetup still on?")),
                    linkPreview = STRIP,
                ),
            text = ComposerText(),
            onSend = {},
            onFocusChanged = {},
        )
    }

    private companion object {
        const val SENDER = "Ada Lovelace"
        val STRIP = ComposerLinkStrip("Example", "How to bake bread at home, step by step")
    }
}
