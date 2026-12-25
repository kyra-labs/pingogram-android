package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.rules.ActivityScenarioRule
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.ui.ChatUiState
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuRobot

/**
 * The conversation with the composer's bar as full as it gets: a reply strip, a link preview strip and the open attach
 * menu above the field's row. Bounds are in pixels of the root.
 */
internal class ComposerFullBarRobot(
    private val rule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
) {
    val menu = AttachMenuRobot(rule)

    val windowHeight: Int get() =
        rule
            .onRoot()
            .fetchSemanticsNode()
            .size.height

    /** The top bar centres its back button, and the test window has no status bar above it. */
    val topBarBottom: Float
        get() =
            rule
                .onNodeWithContentDescription("Back")
                .fetchSemanticsNode()
                .boundsInRoot.center.y * 2

    /** Puts both strips above the field, of a screen already shown. */
    fun addStrips() {
        menu.state = full
        rule.waitForIdle()
    }

    /** The screen with both strips and the menu open under them. */
    fun showFull() {
        menu.setScreen()
        addStrips()
        menu.open()
    }

    fun replyStrip(): Rect = union(rule.onNodeWithText(REPLIED), rule.onNodeWithContentDescription("Cancel reply"))

    fun linkStrip(): Rect =
        union(
            rule.onNodeWithContentDescription("Link preview, $TITLE"),
            rule.onNodeWithContentDescription("Remove link preview"),
        )

    /** The menu's viewport: what its options scroll in. */
    fun menuArea(): SemanticsNode =
        generateSequence(menu.option("Gallery").fetchSemanticsNode()) { it.parent }
            .first { SemanticsProperties.VerticalScrollAxisRange in it.config }

    fun menuScrollRange(): Float = menuArea().config[SemanticsProperties.VerticalScrollAxisRange].maxValue()

    /** Where the label under [option]'s button ends: the next thing below the button in its column. */
    fun labelBottom(option: String): Float {
        val button = menu.option(option).fetchSemanticsNode().wholeBounds()
        return menuArea()
            .children
            .map { it.wholeBounds() }
            .filter { it.top >= button.bottom && it.left < button.right && it.right > button.left }
            .minBy { it.top }
            .bottom
    }

    /** The emoji button, the text field, the attach button and the round button. */
    fun fieldRow(): List<SemanticsNodeInteraction> =
        listOf(
            rule.onNodeWithContentDescription("Emoji and stickers"),
            rule.onNode(hasSetTextAction()),
            menu.attach,
            rule.onNodeWithContentDescription("Record voice message"),
        )

    private fun union(
        first: SemanticsNodeInteraction,
        second: SemanticsNodeInteraction,
    ): Rect {
        val a = first.fetchSemanticsNode().boundsInRoot
        val b = second.fetchSemanticsNode().boundsInRoot
        return Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
    }

    private companion object {
        const val REPLIED = "Is the meetup still on?"
        const val TITLE = "How to bake bread at home, step by step"

        val full: ChatUiState =
            AttachMenuRobot.everyOption.let { state ->
                val composer = state.composer as ComposerUiState.Available
                state.copy(
                    composer =
                        composer.copy(
                            bar = ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain(REPLIED)),
                            linkPreview = ComposerLinkStrip("Example", TITLE),
                        ),
                )
            }
    }
}

/** Where the node is laid out, also the parts of it that are clipped away. */
internal fun SemanticsNode.wholeBounds(): Rect = Rect(positionInRoot, size.toSize())
