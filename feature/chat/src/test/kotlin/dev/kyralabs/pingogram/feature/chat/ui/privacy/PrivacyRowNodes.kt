package dev.kyralabs.pingogram.feature.chat.ui.privacy

import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import dev.kyralabs.pingogram.feature.chat.R

/** What a test reads of, and taps in, the single row of [PrivacyKindsRows]. */
internal class PrivacyRowNodes(
    private val composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
) {
    fun string(
        id: Int,
        vararg args: Any,
    ): String = composeRule.activity.getString(id, *args)

    fun row() = composeRule.onNodeWithTag(PRIVACY_ROW_TAG)

    fun text(value: String) = composeRule.onNodeWithText(value, substring = true, useUnmergedTree = true)

    fun described(value: String) =
        composeRule.onNodeWithContentDescription(value, substring = true, useUnmergedTree = true)

    fun description(): String = row().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    fun isHidden() = description() == string(R.string.chat_privacy_hidden, PrivacyKindsFixtures.SENDER)

    fun actionLabels(): List<String> =
        row()
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            .orEmpty()
            .map { it.label }

    /** The row's custom action [label], as screen readers choose it. */
    fun show(label: String) {
        val actions = row().fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnIdle { actions.first { it.label == label }.action() }
        composeRule.waitForIdle()
    }

    /** A finger's tap on [node], and what it starts, run to its end. */
    fun tap(node: SemanticsNodeInteraction) {
        node.performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
        composeRule.waitForIdle()
    }

    /** How many `TextureView`s the window has: a round video's surface is one. */
    fun textureViews(): List<TextureView> = textureViews(composeRule.activity.window.decorView)

    private fun textureViews(view: View): List<TextureView> =
        when (view) {
            is TextureView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { textureViews(view.getChildAt(it)) }
            else -> emptyList()
        }

    private companion object {
        const val SETTLE_MILLIS = 1_000L
    }
}
