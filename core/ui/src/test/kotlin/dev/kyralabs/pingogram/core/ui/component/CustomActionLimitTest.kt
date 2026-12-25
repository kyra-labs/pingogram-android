package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.ui.semantics.CustomAccessibilityAction
import org.junit.Assert.assertEquals
import org.junit.Test

/** A node's custom actions stay within what Compose takes ([customActionsWithinLimit]). */
class CustomActionLimitTest {
    private val before = actions("Reply", "Copy")
    private val after = actions("Select", "Message actions")
    private val showAll = action("All buttons")

    @Test
    fun `31 actions all show, without the list`() {
        assertEquals(
            listOf("Reply", "Copy") + buttons(27) + listOf("Select", "Message actions"),
            labels(buttons = 27),
        )
    }

    @Test
    fun `with 32 the first ones that fit show, then the list`() {
        val labels = labels(buttons = 28)

        assertEquals(
            listOf("Reply", "Copy") + buttons(26) + listOf("All buttons", "Select", "Message actions"),
            labels,
        )
        assertEquals(MAX_CUSTOM_ACTIONS, labels.size)
    }

    @Test
    fun `100 take no more room than 32`() {
        assertEquals(labels(buttons = 28), labels(buttons = 100))
    }

    @Test
    fun `never more than the limit, however many every node has`() {
        val many = buttons(40).map(::action)

        assertEquals(MAX_CUSTOM_ACTIONS, customActionsWithinLimit(many, many, after, showAll).size)
    }

    private fun labels(buttons: Int): List<String> =
        customActionsWithinLimit(before, buttons(buttons).map(::action), after, showAll).map { it.label }

    private fun buttons(count: Int) = (1..count).map { "Button $it" }

    private fun actions(vararg labels: String) = labels.map(::action)

    private fun action(label: String) = CustomAccessibilityAction(label) { true }
}
